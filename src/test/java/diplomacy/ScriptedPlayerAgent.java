package diplomacy;

import diplomacy.common.AgentDirectory;
import diplomacy.common.Messages;
import diplomacy.common.RequestInitiator;
import diplomacy.model.Agreement;
import diplomacy.model.GameConfig;
import diplomacy.model.GameRecap;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.SupportRequest;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import diplomacy.nationpower.Brain;
import diplomacy.nationpower.GameStateRelay;
import diplomacy.nationpower.MessageExchange;
import diplomacy.nationpower.SubmitOrdersInitiator;
import diplomacy.ontology.Advance;
import diplomacy.ontology.ConfigError;
import diplomacy.ontology.FormAgreement;
import diplomacy.ontology.GameStarted;
import diplomacy.ontology.Recap;
import diplomacy.ontology.StartGame;
import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.WakerBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.ProposeInitiator;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Stands in for the human power in the end-to-end tests. It is built from the same
 * nationpower components as the real powers and plays by a fixed script: each turn it offers
 * every other power a non-aggression pact, accepts whatever it is offered, ends negotiations
 * after a short pause, and sends its units towards empty supply centres.
 *
 * <p>What happens to it is posted on EVENTS for the test to read.
 */
public class ScriptedPlayerAgent extends Agent implements Brain, SubmitOrdersInitiator.Listener {
    /** Marker events posted on EVENTS. */
    public static final String STARTED = "started";
    public static final String GAME_OVER = "game over";

    public static final BlockingQueue<Object> EVENTS = new LinkedBlockingQueue<>();
    /** Everything worth asserting on afterwards. */
    public static final List<String> TRACE = new ArrayList<>();
    public static volatile int reportsReceived;
    public static volatile int turnsPublished;
    public static volatile int proposalsReceived;
    public static volatile int agreementsMade;
    public static volatile int refusals;
    /** If set, the first order list of turn 2 is deliberately illegal, to exercise the refusal path. */
    public static volatile boolean cheatOnce;

    private static final long NEGOTIATION_TIME = 2200;

    private GameConfig cfg;
    private Power power;
    private MessageExchange exchange;
    private GameStateRelay relay;
    private AID gameMaster;
    private MapSnapshot board;

    @Override
    protected void setup() {
        cfg = (GameConfig) getArguments()[0];
        Messages.prepare(this);
        power = Powers.create(cfg.getHumanPower(), true);
        if (power == null) {
            power = new Power(String.valueOf(cfg.getHumanPower()), "grey", true);
        }
        AgentDirectory.register(this, AgentDirectory.NATION_POWER, power);
        exchange = new MessageExchange(this);
        exchange.setSelf(power);
        relay = new GameStateRelay(this, this);
        addBehaviour(relay);
        addBehaviour(new Inbox());
        addBehaviour(new RecapListener());
        // Give the Game Master and the Logger a moment to register before looking them up.
        addBehaviour(new WakerBehaviour(this, 1200) {
            @Override
            protected void onWake() {
                requestStart();
            }
        });
    }

    @Override
    protected void takeDown() {
        AgentDirectory.deregister(this);
    }

    private void requestStart() {
        gameMaster = AgentDirectory.find(this, AgentDirectory.GAME_MASTER);
        ACLMessage request = Messages.request(this, gameMaster, new StartGame(cfg),
            Messages.conversationId(Messages.START, this));
        addBehaviour(new RequestInitiator(this, request, 30000) {
            @Override
            protected void handleInform(ACLMessage inform) {
                super.handleInform(inform);
                GameStarted started = Messages.content(myAgent, inform, GameStarted.class);
                board = started.getBoard();
                TRACE.add("started with " + started.getPowers().size() + " powers");
                EVENTS.add(STARTED);
            }

            @Override
            protected void handleFailure(ACLMessage failure) {
                super.handleFailure(failure);
                ConfigError error = Messages.content(myAgent, failure, ConfigError.class);
                EVENTS.add(error != null ? error : new ConfigError("unreadable failure"));
            }

            @Override
            protected void onTimeout() {
                EVENTS.add(new ConfigError("the Game Master did not answer"));
            }
        });
    }

    // ----- Brain -----

    @Override
    public void onPhaseStart(Phase phase, final int turn, MapSnapshot map) {
        board = map;
        exchange.setPhase(phase, turn, map);
        TRACE.add("turn " + turn + " " + phase);
        if (phase == Phase.NEGOTIATION) {
            for (final Power other : new ArrayList<>(exchange.getPowers())) {
                propose(other, Kind.NON_AGGRESSION, null, turn);
            }
            addBehaviour(new WakerBehaviour(this, NEGOTIATION_TIME) {
                @Override
                protected void onWake() {
                    requestAdvance(turn);
                }
            });
        } else {
            List<Order> orders = planOrders();
            if (cheatOnce && turn == 2 && !orders.isEmpty()) {
                cheatOnce = false;
                // A move to a territory that does not border the unit: the Game Master must refuse it.
                String unit = orders.get(0).getUnitTerritoryId();
                orders.set(0, Order.move(unit, farFrom(unit)));
            }
            submit(turn, orders);
        }
    }

    private void propose(final Power to, final Kind kind, final SupportRequest support, final int turn) {
        ACLMessage propose = exchange.propose(to, kind, support);
        if (!exchange.validateOutgoing(propose)) {
            TRACE.add("blocked: " + exchange.lastError());
            return;
        }
        addBehaviour(new ProposeInitiator(this, propose) {
            @Override
            protected void handleAcceptProposal(ACLMessage accept) {
                agreementsMade++;
                TRACE.add(to + " accepted " + kind);
                exchange.logAgreement(turn, to, kind, support);
            }

            @Override
            protected void handleRejectProposal(ACLMessage reject) {
                TRACE.add(to + " rejected " + kind);
            }
        });
    }

    private void requestAdvance(final int turn) {
        ACLMessage request = Messages.request(this, gameMaster, new Advance(Phase.NEGOTIATION, turn),
            Messages.conversationId(Messages.ADVANCE, this));
        addBehaviour(new RequestInitiator(this, request, 5000) {
            @Override
            protected void handleRefuse(ACLMessage refuse) {
                super.handleRefuse(refuse);
                TRACE.add("advance refused on turn " + turn);
            }
        });
    }

    /** Each unit moves to an adjacent empty supply centre it does not own, if there is one; otherwise it holds. */
    private List<Order> planOrders() {
        List<Order> orders = new ArrayList<>();
        List<String> taken = new ArrayList<>();
        for (Unit unit : board.unitsOf(power)) {
            String at = unit.getTerritoryId();
            Order order = Order.hold(at);
            for (String next : board.neighbours(at)) {
                if (board.territory(next).getIsSupplyCentre() && board.unitAt(next) == null
                        && !power.equals(board.ownerOf(next)) && !taken.contains(next)) {
                    order = Order.move(at, next);
                    taken.add(next);
                    break;
                }
            }
            orders.add(order);
        }
        return orders;
    }

    private String farFrom(String territory) {
        for (diplomacy.model.Territory t : board.getTerritories()) {
            if (!t.getId().equals(territory) && !board.adjacent(territory, t.getId())) {
                return t.getId();
            }
        }
        return territory;
    }

    private void submit(int turn, List<Order> orders) {
        addBehaviour(new SubmitOrdersInitiator(this, gameMaster, turn, orders, this));
    }

    @Override
    public void onPhaseEnd(Phase phase, int turn) {
        exchange.setPhase(null, turn, null);
    }

    @Override
    public void onTurnResult(int turn, MapSnapshot map, TurnResult results) {
        board = map;
        turnsPublished++;
        TRACE.add("turn " + turn + " published with " + results.getResults().size() + " results, "
            + results.getUnitChanges().size() + " unit changes");
    }

    @Override
    public void onGameOver(Power winner, MapSnapshot map) {
        board = map;
        TRACE.add("game over, winner " + winner);
        EVENTS.add(GAME_OVER);
        EVENTS.add(winner);
    }

    @Override
    public void onRelationshipUpdate(int turn, List<Agreement> kept, List<Agreement> broken) {
        reportsReceived++;
        TRACE.add("report for turn " + turn + ": " + kept.size() + " kept, " + broken.size() + " broken");
    }

    @Override
    public void onAgreementBroken(Agreement agreement) {
        exchange.allianceEnded(agreement.partnerOf(power));
        TRACE.add("broken during negotiation: " + agreement);
    }

    @Override
    public void onIncoming(ACLMessage m) {
        // not used: the Inbox below answers directly
    }

    // ----- SubmitOrdersInitiator.Listener -----

    @Override
    public void ordersAccepted(int turn) {
        TRACE.add("orders accepted for turn " + turn);
    }

    @Override
    public void ordersRefused(int turn, List<Order> illegal) {
        refusals++;
        TRACE.add("orders refused for turn " + turn + ": " + illegal);
        submit(turn, planOrders());
    }

    @Override
    public boolean stillOrdering(int turn) {
        return relay.getPhase() == Phase.ORDER && relay.getTurn() == turn;
    }

    /** Accepts every proposal that passes the message exchange. */
    private final class Inbox extends CyclicBehaviour {
        private final MessageTemplate template = MessageTemplate.or(
            Messages.template(ACLMessage.PROPOSE, Messages.PROPOSE),
            Messages.template(ACLMessage.INFORM, Messages.CLAIM));

        @Override
        public void action() {
            ACLMessage m = myAgent.receive(template);
            if (m == null) {
                block();
                return;
            }
            if (!exchange.deliverIncoming(m)) {
                TRACE.add("discarded a message from " + m.getSender().getLocalName());
                return;
            }
            if (m.getPerformative() == ACLMessage.PROPOSE) {
                proposalsReceived++;
                FormAgreement offer = exchange.agreementIn(m);
                TRACE.add(exchange.powerOf(m.getSender()) + " proposed " + offer.getKind());
                exchange.send(exchange.reply(m, true));
            } else {
                TRACE.add(exchange.powerOf(m.getSender()) + " claims: " + exchange.claimsIn(m).getSubject() + " "
                    + exchange.claimsIn(m).getClaim());
            }
        }
    }

    private final class RecapListener extends CyclicBehaviour {
        private final MessageTemplate template = Messages.template(ACLMessage.INFORM, Messages.RECAP);

        @Override
        public void action() {
            ACLMessage m = myAgent.receive(template);
            if (m == null) {
                block();
                return;
            }
            Recap recap = Messages.content(myAgent, m, Recap.class);
            GameRecap game = recap == null ? new GameRecap() : recap.getRecap();
            TRACE.add("recap with " + game.getMapPerTurn().size() + " boards");
            EVENTS.add(game);
        }
    }
}
