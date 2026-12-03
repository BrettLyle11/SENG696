package diplomacy.gamemaster;

import diplomacy.common.AgentDirectory;
import diplomacy.common.Broadcast;
import diplomacy.common.Messages;
import diplomacy.model.GameConfig;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.ontology.GameOver;
import diplomacy.ontology.PhaseStart;
import diplomacy.ontology.TurnPublished;
import jade.content.Predicate;
import jade.core.AID;
import jade.core.Agent;
import jade.wrapper.AgentContainer;
import jade.wrapper.ControllerException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * The Game Master (UC 01, Class 05). It holds the authoritative board, is the first point of
 * contact for the Player Interface, keeps the turn cycle going and adjudicates the results.
 * There is one per platform, registered with the Directory Facilitator as game-master.
 *
 * <p>Agent arguments: an optional retry interval in milliseconds for unacknowledged broadcasts.
 */
public class GameMasterAgent extends Agent {
    /** The class the AI Players are created from. Named rather than imported: the Game Master only ever talks to them. */
    private static final String AI_PLAYER_CLASS = "diplomacy.aiplayer.AIPlayerAgent";
    private static final long DEFAULT_RETRY_INTERVAL = 2000;
    static final Logger LOG = Logger.getLogger("diplomacy.gamemaster");

    private MapModel map;
    private GameConfig cfg;
    private int turn;
    private Phase phase;
    private final Map<Power, AID> powers = new LinkedHashMap<>();
    private AID humanAID;
    private AID loggerAID;
    private long retryInterval = DEFAULT_RETRY_INTERVAL;

    private TurnController controller;

    @Override
    protected void setup() {
        Object[] args = getArguments();
        if (args != null && args.length > 0) {
            try {
                retryInterval = Long.parseLong(String.valueOf(args[0]));
            } catch (NumberFormatException e) {
                LOG.warning("Ignoring retry interval '" + args[0] + "'; using " + retryInterval + " ms");
            }
        }
        Messages.prepare(this);
        AgentDirectory.register(this, AgentDirectory.GAME_MASTER);

        controller = new TurnController(this);
        addBehaviour(controller);
        addBehaviour(new StartGameResponder(this));
        addBehaviour(new AdvanceResponder(this));
        addBehaviour(new OrderCollector(this));
        LOG.info("Game Master ready, waiting for a game start");
    }

    @Override
    protected void takeDown() {
        AgentDirectory.deregister(this);
    }

    /** Sends a predicate to every power and resends it until each one has acknowledged. */
    public Broadcast broadcast(Predicate p) {
        return broadcast(p, null);
    }

    /** The same, running whenAcked once every power has acknowledged. */
    Broadcast broadcast(Predicate p, Runnable whenAcked) {
        String kind = p instanceof PhaseStart ? Messages.PHASE
            : p instanceof TurnPublished ? Messages.RESULT
            : p instanceof GameOver ? Messages.GAME_OVER : "broadcast";
        Broadcast broadcast = new Broadcast(this, p, new ArrayList<>(powers.values()),
            Messages.conversationId(kind, this), retryInterval, whenAcked);
        addBehaviour(broadcast);
        return broadcast;
    }

    /**
     * Makes sure an AI Player agent exists for every AI power of the game, creating the
     * missing ones through this agent's ContainerController, and asks each to take its power
     * with an AssignPowerInitiator. The human power is mapped to the Player Interface.
     */
    public void createPowers(GameConfig cfg, StartGameResponder responder) throws ControllerException {
        Map<Power, String> personalities = new GameSetup().assignPowers(cfg);
        AgentContainer container = getContainerController();
        for (Power power : map.powers()) {
            if (power.getIsHuman()) {
                powers.put(power, humanAID);
                continue;
            }
            String name = "ai-" + power.getName().toLowerCase(Locale.ROOT);
            try {
                container.getAgent(name);
            } catch (ControllerException notCreatedYet) {
                container.createNewAgent(name, AI_PLAYER_CLASS, new Object[0]).start();
            }
            AID ai = new AID(name, AID.ISLOCALNAME);
            powers.put(power, ai);
            addBehaviour(new AssignPowerInitiator(this, responder, ai, power, personalities.get(power)));
        }
    }

    /** Takes on a validated configuration and its freshly generated board. */
    void beginSetup(GameConfig cfg, MapModel map, AID human, AID logger) {
        this.cfg = cfg;
        this.map = map;
        this.humanAID = human;
        this.loggerAID = logger;
        this.powers.clear();
        this.turn = 0;
        this.phase = null;
    }

    /** Abandons a setup that failed: the AI Players created for it are removed and the board is dropped. */
    void abortSetup() {
        for (Map.Entry<Power, AID> entry : powers.entrySet()) {
            if (!entry.getKey().getIsHuman()) {
                try {
                    getContainerController().getAgent(entry.getValue().getLocalName()).kill();
                } catch (ControllerException alreadyGone) {
                    // nothing to remove
                }
            }
        }
        releaseGame();
    }

    /** Lets go of the finished game, so the Game Master is back to waiting for a start. */
    void releaseGame() {
        map = null;
        cfg = null;
        powers.clear();
        turn = 0;
        phase = null;
    }

    boolean isGameRunning() {
        return map != null;
    }

    /** The power an agent plays in the current game, or null. */
    Power powerOf(AID agent) {
        for (Map.Entry<Power, AID> entry : powers.entrySet()) {
            if (entry.getValue().equals(agent)) {
                return entry.getKey();
            }
        }
        return null;
    }

    MapModel getMap() { return map; }

    GameConfig getCfg() { return cfg; }

    int getTurn() { return turn; }

    void setTurn(int turn) { this.turn = turn; }

    Phase getPhase() { return phase; }

    void setPhase(Phase phase) { this.phase = phase; }

    Map<Power, AID> powers() { return Collections.unmodifiableMap(powers); }

    AID getHumanAID() { return humanAID; }

    AID getLoggerAID() { return loggerAID; }

    long getRetryInterval() { return retryInterval; }

    TurnController getController() { return controller; }
}
