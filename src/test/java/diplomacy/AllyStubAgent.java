package diplomacy;

import diplomacy.common.AgentDirectory;
import diplomacy.common.Messages;
import diplomacy.common.RequestInitiator;
import diplomacy.model.Agreement;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.SupportRequest;
import diplomacy.model.TurnResult;
import diplomacy.nationpower.Brain;
import diplomacy.nationpower.GameStateRelay;
import diplomacy.nationpower.MessageExchange;
import diplomacy.ontology.FormAgreement;
import diplomacy.ontology.LogBoard;
import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.WakerBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.ProposeInitiator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * One of two powers in the test of an ally refusing support. Both are built from the same
 * nationpower components as the real powers. Each accepts an alliance when it is offered one
 * and refuses to give support. The one that asks opens a game log, offers the other an
 * alliance and, once allied, asks it for support.
 *
 * <p>Agent arguments: this power, the other power, the board, whether this one asks, the
 * support it asks for, and how long to wait before starting, in milliseconds.
 */
public class AllyStubAgent extends Agent implements Brain {
    public static final BlockingQueue<String> EVENTS = new LinkedBlockingQueue<>();
    /** The notice each agent got from the Logger, by the agent's local name. */
    public static final Map<String, Agreement> BROKEN = new ConcurrentHashMap<>();
    /** Whether each agent still counted the other as an ally after the notice. */
    public static final Map<String, Boolean> STILL_ALLIED = new ConcurrentHashMap<>();

    private Power self;
    private Power other;
    private MapSnapshot board;
    private boolean asks;
    private SupportRequest request;
    private MessageExchange exchange;

    @Override
    protected void setup() {
        Object[] args = getArguments();
        self = (Power) args[0];
        other = (Power) args[1];
        board = (MapSnapshot) args[2];
        asks = (Boolean) args[3];
        request = (SupportRequest) args[4];
        long delay = (Long) args[5];

        Messages.prepare(this);
        AgentDirectory.register(this, AgentDirectory.NATION_POWER, self);
        exchange = new MessageExchange(this);
        exchange.setSelf(self);
        addBehaviour(new GameStateRelay(this, this));
        addBehaviour(new Inbox());
        addBehaviour(new WakerBehaviour(this, delay) {
            @Override
            protected void onWake() {
                if (asks) {
                    openLogThenNegotiate();
                } else {
                    exchange.setPhase(Phase.NEGOTIATION, 1, board);
                }
            }
        });
    }

    @Override
    protected void takeDown() {
        AgentDirectory.deregister(this);
    }

    /** Stands in for the Game Master just long enough to have the Logger open a log for turn 1. */
    private void openLogThenNegotiate() {
        AID logger = AgentDirectory.find(this, AgentDirectory.LOGGER);
        ACLMessage open = Messages.request(this, logger, new LogBoard(0, board, null),
            Messages.conversationId(Messages.LOG, this));
        addBehaviour(new RequestInitiator(this, open, 10000) {
            @Override
            protected void handleInform(ACLMessage inform) {
                super.handleInform(inform);
                exchange.setPhase(Phase.NEGOTIATION, 1, board);
                propose(Kind.ALLIANCE, null);
            }

            @Override
            protected void onTimeout() {
                EVENTS.add("the Logger did not open a log");
            }
        });
    }

    private void propose(final Kind kind, final SupportRequest support) {
        ACLMessage propose = exchange.propose(other, kind, support);
        if (!exchange.validateOutgoing(propose)) {
            EVENTS.add("blocked: " + exchange.lastError());
            return;
        }
        addBehaviour(new ProposeInitiator(this, propose) {
            @Override
            protected void handleAcceptProposal(ACLMessage accept) {
                exchange.logAgreement(1, other, kind, support);
                if (kind == Kind.ALLIANCE) {
                    EVENTS.add("allied: " + exchange.isAlly(other));
                    propose(Kind.SUPPORT, request);
                }
            }

            @Override
            protected void handleRejectProposal(ACLMessage reject) {
                EVENTS.add("refusal reported: " + exchange.reportRefusal(other, support));
            }
        });
    }

    /** Accepts an alliance and refuses everything else. */
    private final class Inbox extends CyclicBehaviour {
        private final MessageTemplate template = Messages.template(ACLMessage.PROPOSE, Messages.PROPOSE);

        @Override
        public void action() {
            ACLMessage m = myAgent.receive(template);
            if (m == null) {
                block();
                return;
            }
            if (!exchange.deliverIncoming(m)) {
                EVENTS.add(getLocalName() + " discarded a proposal");
                return;
            }
            FormAgreement offer = exchange.agreementIn(m);
            exchange.send(exchange.reply(m, offer.getKind() == Kind.ALLIANCE));
        }
    }

    // ----- Brain -----

    @Override
    public void onAgreementBroken(Agreement agreement) {
        exchange.allianceEnded(agreement.partnerOf(self));
        BROKEN.put(getLocalName(), agreement);
        STILL_ALLIED.put(getLocalName(), exchange.isAlly(other));
        EVENTS.add("broken: " + getLocalName());
    }

    @Override
    public void onPhaseStart(Phase phase, int turn, MapSnapshot map) { }

    @Override
    public void onPhaseEnd(Phase phase, int turn) { }

    @Override
    public void onTurnResult(int turn, MapSnapshot map, TurnResult results) { }

    @Override
    public void onGameOver(Power winner, MapSnapshot map) { }

    @Override
    public void onRelationshipUpdate(int turn, List<Agreement> kept, List<Agreement> broken) { }

    @Override
    public void onIncoming(ACLMessage m) { }
}
