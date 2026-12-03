package diplomacy.gamemaster;

import diplomacy.common.AgentDirectory;
import diplomacy.common.Messages;
import diplomacy.common.RequestInitiator;
import diplomacy.model.GameConfig;
import diplomacy.model.Power;
import diplomacy.ontology.ConfigError;
import diplomacy.ontology.GameStarted;
import diplomacy.ontology.LogBoard;
import diplomacy.ontology.StartGame;
import jade.core.AID;
import jade.core.behaviours.Behaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.AchieveREResponder;
import jade.wrapper.ControllerException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * Answers the Player Interface's StartGame request (MSC 09; UC 01 steps 1 to 6).
 *
 * <p>handleRequest() validates the configuration, generates the board and asks every AI
 * Player to take its power. The result cannot be given straight away, so the responder then
 * waits until every AI Player is ready and the Logger holds the initial board. Only then does
 * prepareResultNotification() confirm GameStarted and hand the game to the TurnController.
 * An invalid configuration, an AI Player that cannot take its power, or a Logger that does
 * not answer all end in FAILURE ConfigError(reason), and the human stays on the setup screen.
 */
public class StartGameResponder extends AchieveREResponder {
    private static final long LOG_TIMEOUT = 10000;

    private final MessageTemplate template;
    private final GameMasterAgent gm;
    private final GameSetup setup = new GameSetup();
    private final AwaitSetup await = new AwaitSetup();

    private final Set<Power> notReady = new HashSet<>();
    private String failure;
    private boolean logRequested;
    private boolean logged;
    /** The conversation of the game now running, so a resent StartGame can be answered again. */
    private String runningConversation;

    public StartGameResponder(GameMasterAgent gm) {
        this(gm, Messages.requestTemplate(Messages.START));
    }

    private StartGameResponder(GameMasterAgent gm, MessageTemplate template) {
        super(gm, template);
        this.gm = gm;
        this.template = template;
        registerPrepareResultNotification(await);
    }

    public MessageTemplate getTemplate() {
        return template;
    }

    @Override
    protected ACLMessage handleRequest(ACLMessage request) {
        StartGame start = Messages.content(gm, request, StartGame.class);
        if (start == null || start.getCfg() == null) {
            return failure(request, "the request holds no game configuration");
        }
        if (gm.isGameRunning()) {
            if (request.getConversationId() != null && request.getConversationId().equals(runningConversation)) {
                // The first reply was lost and the Player Interface asked again: confirm the same game.
                return Messages.reply(gm, request, ACLMessage.INFORM,
                    new GameStarted(new ArrayList<>(gm.powers().keySet()), gm.getMap().snapshot()));
            }
            return failure(request, "a game is already in progress");
        }
        GameConfig cfg = start.getCfg();
        if (!setup.validate(cfg)) {
            return failure(request, setup.getError());
        }
        AID logger = AgentDirectory.find(gm, AgentDirectory.LOGGER);
        if (logger == null) {
            return failure(request, "the Logger agent is not available");
        }

        failure = null;
        logRequested = false;
        logged = false;
        runningConversation = request.getConversationId();
        gm.beginSetup(cfg, setup.createBoard(cfg), request.getSender(), logger);
        notReady.clear();
        for (Power power : gm.getMap().powers()) {
            if (!power.getIsHuman()) {
                notReady.add(power);
            }
        }
        try {
            gm.createPowers(cfg, this);
        } catch (ControllerException e) {
            gm.abortSetup();
            return failure(request, "the AI Players could not be created: " + e.getMessage());
        }
        // No AGREE: the answer is the GameStarted or ConfigError that follows once setup is complete.
        return null;
    }

    @Override
    protected ACLMessage prepareResultNotification(ACLMessage request, ACLMessage response) {
        if (failure != null) {
            GameMasterAgent.LOG.warning("Game setup aborted: " + failure);
            gm.abortSetup();
            runningConversation = null;
            return failure(request, failure);
        }
        ACLMessage started = Messages.reply(gm, request, ACLMessage.INFORM,
            new GameStarted(new ArrayList<>(gm.powers().keySet()), gm.getMap().snapshot()));
        gm.getController().start(gm.getMap(), gm.powers(), gm.getCfg());
        return started;
    }

    /** An AI Player confirmed that it has taken its power. */
    void ready(Power power) {
        notReady.remove(power);
        await.restart();
    }

    /** Setup cannot be completed, for the given reason. */
    void fail(String reason) {
        if (failure == null) {
            failure = reason;
        }
        await.restart();
    }

    private ACLMessage failure(ACLMessage request, String reason) {
        return Messages.reply(gm, request, ACLMessage.FAILURE, new ConfigError(reason));
    }

    /**
     * The state the responder waits in between accepting a StartGame and answering it: first
     * for every AI Player to be ready, then for the Logger to confirm the initial board.
     */
    private final class AwaitSetup extends Behaviour {
        private boolean finished;

        @Override
        public void action() {
            if (failure == null && notReady.isEmpty() && !logRequested) {
                // UC 01 step 5: the Logger must hold turn 0 before any power does.
                logRequested = true;
                gm.addBehaviour(new InitialBoardLog());
            }
            if (failure != null || logged) {
                ACLMessage request = (ACLMessage) getDataStore().get(REQUEST_KEY);
                getDataStore().put(RESULT_NOTIFICATION_KEY, prepareResultNotification(request, null));
                finished = true;
            } else {
                block();
            }
        }

        @Override
        public boolean done() {
            return finished;
        }

        @Override
        public void reset() {
            super.reset();
            finished = false;
        }
    }

    /** REQUEST LogBoard(0, board, none), answered with BoardLogged(0). */
    private final class InitialBoardLog extends RequestInitiator {
        InitialBoardLog() {
            super(gm, Messages.request(gm, gm.getLoggerAID(), new LogBoard(0, gm.getMap().snapshot(), null),
                Messages.conversationId(Messages.LOG, gm)), LOG_TIMEOUT);
        }

        @Override
        protected void handleInform(ACLMessage inform) {
            super.handleInform(inform);
            logged = true;
            await.restart();
        }

        @Override
        protected void handleRefuse(ACLMessage refuse) {
            super.handleRefuse(refuse);
            fail("the Logger refused to record the initial board");
        }

        @Override
        protected void handleFailure(ACLMessage failureMessage) {
            super.handleFailure(failureMessage);
            fail("the Logger could not record the initial board");
        }

        @Override
        protected void onTimeout() {
            fail("the Logger did not confirm the initial board");
        }
    }
}
