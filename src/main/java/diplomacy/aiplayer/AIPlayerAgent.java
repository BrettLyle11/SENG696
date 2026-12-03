package diplomacy.aiplayer;

import diplomacy.common.AgentDirectory;
import diplomacy.common.Messages;
import diplomacy.model.Order;
import diplomacy.model.Power;
import diplomacy.nationpower.GameStateRelay;
import diplomacy.nationpower.MessageExchange;
import diplomacy.nationpower.OrderValidator;
import diplomacy.nationpower.SubmitOrdersInitiator;
import jade.core.AID;
import jade.core.Agent;
import java.util.List;
import java.util.logging.Logger;

/**
 * An AI Player (UC 02, Class 06). It plays one power autonomously from its own beliefs, trust
 * scores and commitments, with a personality fixed at game start. It reads no other power's
 * state, and it sends the same messages over the same protocols as the human power, so no
 * other agent needs a separate code path for it.
 *
 * <p>The Game Master creates one per AI power as ai-&lt;power&gt;. Between games the agent has no
 * power and waits for the next AssignPower.
 */
public class AIPlayerAgent extends Agent {
    static final Logger LOG = Logger.getLogger("diplomacy.aiplayer");
    /** Where each AI Player writes how it reads the game, turn by turn. Shown with --reasoning. */
    static final Logger REASONING = Logger.getLogger("diplomacy.reasoning");

    private Power power;
    private PersonalityProfile personality;
    private GameStateTracker tracker;
    private TrustManager trust;
    private OrderPlanner planner;
    private MessageExchange exchange;
    private OrderValidator validator;

    private AIBrain brain;
    private GameStateRelay relay;
    private ProposalInitiator initiator;
    private boolean initiatorAdded;
    private AID gameMaster;

    @Override
    protected void setup() {
        Messages.prepare(this);
        AgentDirectory.register(this, AgentDirectory.NATION_POWER);

        tracker = new GameStateTracker();
        trust = new TrustManager();
        exchange = new MessageExchange(this);
        validator = new OrderValidator();
        brain = new AIBrain(this);
        relay = new GameStateRelay(this, brain);
        initiator = new ProposalInitiator(this);

        addBehaviour(new AssignPowerResponder(this));
        addBehaviour(relay);
        addBehaviour(new ProposalEvaluator(this, initiator));
    }

    @Override
    protected void takeDown() {
        AgentDirectory.deregister(this);
    }

    /** Takes a power and a personality for a new game, forgetting any earlier one. */
    void joinGame(Power power, PersonalityProfile personality, AID gameMaster) {
        leaveGame();
        this.power = power;
        this.personality = personality;
        this.gameMaster = gameMaster;
        this.planner = new OrderPlanner(personality);
        tracker.setSelf(power);
        trust.setSelf(power);
        exchange.setSelf(power);
        // From here on the other powers and the Logger can find this agent by its power.
        AgentDirectory.register(this, AgentDirectory.NATION_POWER, power);
        LOG.info(getLocalName() + " plays " + power + " as " + personality);
    }

    /** Resets beliefs, trust and commitments and waits for a new game start (UC 02 step 14). */
    void leaveGame() {
        if (power != null) {
            AgentDirectory.register(this, AgentDirectory.NATION_POWER);
        }
        initiator.onPhaseEnd();
        tracker.reset();
        trust.reset();
        exchange.reset();
        exchange.setSelf(null);
        power = null;
        personality = null;
        planner = null;
    }

    /** Adds the proposal initiator the first time a negotiation phase is announced. */
    void startNegotiating(int turn) {
        if (!initiatorAdded) {
            initiatorAdded = true;
            addBehaviour(initiator);
        }
        initiator.onPhaseStart(turn);
    }

    /** Submits orders for the turn and waits for the Game Master to confirm receipt. */
    void submit(int turn, List<Order> orders) {
        addBehaviour(new SubmitOrdersInitiator(this, gameMaster, turn, orders, brain));
    }

    /**
     * The planner, brought up to date with the current beliefs, trust and commitments. It is
     * asked for only during negotiation. The first time in a turn, before anything has been
     * agreed, it also settles whom this AI Player means to trick this turn, if anyone.
     */
    OrderPlanner assessedPlanner() {
        int turn = tracker.getBeliefs().getTurn();
        planner.assess(tracker.getBeliefs(), trust, trust.getActiveCommitments(turn));
        if (!trust.hasChosenVictim(turn)) {
            trust.setVictim(turn, planner.worthDeceiving());
        }
        return planner;
    }

    /** True while the agent has a power and a board to reason about. */
    boolean isPlaying() {
        return power != null && tracker.getBeliefs().getMap() != null;
    }

    Power getPower() { return power; }

    PersonalityProfile getPersonality() { return personality; }

    GameStateTracker getTracker() { return tracker; }

    TrustManager getTrust() { return trust; }

    OrderPlanner getPlanner() { return planner; }

    MessageExchange getExchange() { return exchange; }

    OrderValidator getValidator() { return validator; }

    GameStateRelay getRelay() { return relay; }

    ProposalInitiator getInitiator() { return initiator; }
}
