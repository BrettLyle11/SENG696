package diplomacy.playerinterface;

import diplomacy.common.AgentDirectory;
import diplomacy.common.Messages;
import diplomacy.common.PersonalityFile;
import diplomacy.model.GameConfig;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.Proposal;
import diplomacy.nationpower.GameStateRelay;
import diplomacy.nationpower.MessageExchange;
import diplomacy.nationpower.OrderValidator;
import diplomacy.nationpower.SubmitOrdersInitiator;
import jade.content.lang.Codec;
import jade.content.onto.OntologyException;
import jade.content.onto.basic.Action;
import jade.core.AID;
import jade.core.Agent;
import jade.domain.FIPANames;
import jade.domain.JADEAgentManagement.JADEManagementOntology;
import jade.domain.JADEAgentManagement.ShutdownPlatform;
import jade.lang.acl.ACLMessage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * The Player Interface (UC 03, Class 07): the human player's agent. It turns what the human
 * does in the GameWindow into the same messages an AI Player sends, and shows everything the
 * Game Master and the Logger send back. It knows only what the human's power should know, and
 * it has no authority over the game: it is one more nation power, built on the same
 * nationpower components as the AI Players.
 *
 * <p>Agent arguments: an optional "exit" to end the Java process when the window is closed.
 */
public class PlayerInterfaceAgent extends Agent {
    static final Logger LOG = Logger.getLogger("diplomacy.playerinterface");

    private Power power;
    private GameWindow window;
    private GameStateView view;
    private NegotiationInbox inbox;
    private final Relations relations = new Relations();
    private MessageExchange exchange;
    private OrderValidator validator;

    private GuiEventHandler events;
    private GuiBrain brain;
    private GameStateRelay relay;
    private AID gameMaster;
    private GameConfig cfg;
    private boolean exitOnClose;
    /** The human's proposals still waiting for an answer, by proposal id. */
    private final Map<String, ProposalSender> waiting = new LinkedHashMap<>();

    @Override
    protected void setup() {
        Object[] args = getArguments();
        exitOnClose = args != null && args.length > 0 && "exit".equals(String.valueOf(args[0]));
        Messages.prepare(this);
        getContentManager().registerOntology(JADEManagementOntology.getInstance());
        AgentDirectory.register(this, AgentDirectory.NATION_POWER);

        view = new GameStateView();
        exchange = new MessageExchange(this);
        inbox = new NegotiationInbox(exchange);
        validator = new OrderValidator();
        events = new GuiEventHandler(this);
        window = GameWindow.open(events::post, PersonalityFile.names(), validator);
        brain = new GuiBrain(this, window, view, inbox);
        relay = new GameStateRelay(this, brain);

        addBehaviour(events);
        addBehaviour(relay);
        addBehaviour(new NegotiationInboxBehaviour(this));
        addBehaviour(new RecapListener(this));
    }

    @Override
    protected void takeDown() {
        AgentDirectory.deregister(this);
        if (window != null) {
            window.close();
        }
    }

    // ----- starting a game (UC 03 steps 1 to 3) -----

    /** The human clicked Start: take the chosen power and ask the Game Master to start the game. */
    void requestStart(GameConfig cfg) {
        Power chosen = Powers.create(cfg.getHumanPower(), true);
        if (chosen == null) {
            window.showSetup("'" + cfg.getHumanPower() + "' is not a power.");
            return;
        }
        gameMaster = AgentDirectory.find(this, AgentDirectory.GAME_MASTER);
        if (gameMaster == null) {
            window.showSetup("The Game Master agent is not running.");
            return;
        }
        this.cfg = cfg;
        this.power = chosen;
        exchange.setSelf(chosen);
        // From here on the other powers and the Logger can find this agent by its power.
        AgentDirectory.register(this, AgentDirectory.NATION_POWER, chosen);
        addBehaviour(new StartGameInitiator(this, gameMaster, cfg));
    }

    /** The game is set up: show the board, the human's own power and the standings. */
    void gameStarted(List<Power> powers, MapSnapshot board) {
        if (view.isStarted() || cfg == null) {
            return;
        }
        view.onGameStarted(powers, cfg.getTurnLimit(), board);
        relations.start(power, powers);
        window.showGame(power, powers, cfg.getTurnLimit(), board);
    }

    /** The game could not be started: back to the setup screen with the reason. */
    void setupFailed(String reason) {
        LOG.warning("The game could not be started: " + reason);
        leaveGame();
        window.showSetup(reason);
    }

    /** Gives up the power, so the agent is no longer listed as playing one. */
    void leaveGame() {
        if (power != null) {
            AgentDirectory.register(this, AgentDirectory.NATION_POWER);
        }
        dropWaitingProposals();
        exchange.reset();
        exchange.setSelf(null);
        power = null;
        cfg = null;
    }

    /** The human dismissed the recap: forget the game and return to the setup screen. */
    void dismissRecap() {
        view.reset();
        inbox.clear();
        relations.clear();
        window.showSetup(null);
    }

    // ----- negotiating (UC 03 steps 5 to 8) -----

    /** Sends one of the human's proposals, if the message exchange lets it through. */
    void propose(Proposal proposal) {
        ACLMessage propose = exchange.propose(proposal.getTo(), proposal.getKind(), proposal.getSupport());
        if (!exchange.validateOutgoing(propose)) {
            window.showProblem("Not sent: " + exchange.lastError() + ".");
            return;
        }
        proposal.setFrom(power);
        proposal.setId(propose.getConversationId());
        ProposalSender sender = new ProposalSender(this, propose, proposal);
        waiting.put(proposal.getId(), sender);
        addBehaviour(sender);
        window.showSent(proposal);
        window.showProblem(null);
    }

    /** The other power answered one of the human's proposals. */
    void proposalAnswered(Proposal proposal, boolean accepted) {
        if (waiting.remove(proposal.getId()) != null) {
            if (accepted) {
                relations.made(relay.getTurn(), power, proposal.getTo(), proposal.getKind(), proposal.getSupport());
            }
            window.showReply(proposal.getId(), accepted);
            showAllies();
        }
    }

    /**
     * Tells the window who the human's allies are for the turn, so it can warn before a
     * request for support from one of them is rejected: that would break the alliance.
     */
    void showAllies() {
        window.showAllies(new LinkedHashSet<>(exchange.getAllies()));
        window.showRelations(relations.current(), relations.records(), relations.lastBreakers());
    }

    /** Sends an inform: one way, with no reply. */
    void inform(Power to, String subject, String claim) {
        if (exchange.send(exchange.claim(to, subject, claim))) {
            window.showNote("You told " + to.getName() + " about " + subject + ": \"" + claim + "\"");
            window.showProblem(null);
        } else {
            window.showProblem("Not sent: " + exchange.lastError() + ".");
        }
    }

    /** Answers a proposal in the inbox, replying on the stored message. */
    void answer(String entryId, boolean accept) {
        InboxEntry entry = inbox.find(entryId);
        ACLMessage reply = inbox.reply(entryId, accept);
        if (reply == null) {
            return;
        }
        if (exchange.send(reply)) {
            if (accept) {
                relations.made(relay.getTurn(), entry.getFrom(), power, entry.getKind(), entry.getSupport());
            }
            window.showReply(entryId, accept);
            showAllies();
        } else {
            window.showProblem("Not sent: " + exchange.lastError() + ".");
        }
    }

    /** The human clicked End Negotiations: ask the Game Master to advance, resending until it confirms. */
    void endNegotiations() {
        if (relay.getPhase() != Phase.NEGOTIATION) {
            window.showProblem("The negotiation phase is not open.");
            return;
        }
        addBehaviour(new AdvanceInitiator(this, gameMaster, relay.getTurn()));
    }

    /** Proposals of the human's that were not answered in time are dropped with the phase. */
    void dropWaitingProposals() {
        for (ProposalSender sender : waiting.values()) {
            removeBehaviour(sender);
        }
        waiting.clear();
    }

    // ----- ordering (UC 03 steps 9 and 10) -----

    /** Pre-checks the human's orders and submits them; problems go back to the order panel instead. */
    void submitOrders(List<Order> orders) {
        if (relay.getPhase() != Phase.ORDER || power == null) {
            return;
        }
        List<String> problems = validator.validate(power, orders, relay.getMap());
        if (!problems.isEmpty()) {
            window.markIllegal(problems);
            return;
        }
        addBehaviour(new SubmitOrdersInitiator(this, gameMaster, relay.getTurn(), new ArrayList<>(orders), brain));
    }

    // ----- leaving -----

    /** The human closed the window: shut the whole platform down. */
    void quit() {
        try {
            ACLMessage request = new ACLMessage(ACLMessage.REQUEST);
            request.addReceiver(getAMS());
            request.setLanguage(FIPANames.ContentLanguage.FIPA_SL);
            request.setOntology(JADEManagementOntology.NAME);
            getContentManager().fillContent(request, new Action(getAMS(), new ShutdownPlatform()));
            send(request);
        } catch (Codec.CodecException | OntologyException e) {
            LOG.warning("Could not ask the platform to shut down: " + e.getMessage());
        }
        if (exitOnClose) {
            // Should the platform not come down by itself, do not leave a process without a window behind.
            Thread exit = new Thread(() -> {
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                System.exit(0);
            }, "exit-after-close");
            exit.setDaemon(true);
            exit.start();
        }
    }

    Power getPower() { return power; }

    GameWindow getWindow() { return window; }

    GameStateView getView() { return view; }

    NegotiationInbox getInbox() { return inbox; }

    Relations getRelations() { return relations; }

    MessageExchange getExchange() { return exchange; }

    GameStateRelay getRelay() { return relay; }

    GuiBrain getBrain() { return brain; }
}
