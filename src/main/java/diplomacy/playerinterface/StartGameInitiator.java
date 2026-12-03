package diplomacy.playerinterface;

import diplomacy.common.Messages;
import diplomacy.common.RequestInitiator;
import diplomacy.model.GameConfig;
import diplomacy.ontology.ConfigError;
import diplomacy.ontology.GameStarted;
import diplomacy.ontology.StartGame;
import jade.core.AID;
import jade.lang.acl.ACLMessage;

/**
 * Asks the Game Master to start a game with the human's configuration (MSC 09; UC 03 steps 2
 * and 3). The answer is INFORM GameStarted, on which the board is shown, or FAILURE
 * ConfigError, on which the human stays on the setup screen with the reason. If the Game
 * Master does not respond the request is sent once more, in the same conversation, before
 * giving up.
 */
public class StartGameInitiator extends RequestInitiator {
    private static final long TIMEOUT = 20000;
    private static final int ATTEMPTS = 2;

    private final GameConfig cfg;
    private final PlayerInterfaceAgent agent;
    private final AID gameMaster;
    private final String conversation;
    private final int attempt;

    public StartGameInitiator(PlayerInterfaceAgent agent, AID gameMaster, GameConfig cfg) {
        this(agent, gameMaster, cfg, Messages.conversationId(Messages.START, agent), 1);
    }

    private StartGameInitiator(PlayerInterfaceAgent agent, AID gameMaster, GameConfig cfg, String conversation,
                               int attempt) {
        super(agent, Messages.request(agent, gameMaster, new StartGame(cfg), conversation), TIMEOUT);
        this.agent = agent;
        this.gameMaster = gameMaster;
        this.cfg = cfg;
        this.conversation = conversation;
        this.attempt = attempt;
    }

    @Override
    protected void handleInform(ACLMessage inform) {
        super.handleInform(inform);
        GameStarted started = Messages.content(agent, inform, GameStarted.class);
        if (started == null) {
            agent.setupFailed("the Game Master's confirmation could not be read");
        } else {
            agent.gameStarted(started.getPowers(), started.getBoard());
        }
    }

    @Override
    protected void handleFailure(ACLMessage failure) {
        super.handleFailure(failure);
        ConfigError error = Messages.content(agent, failure, ConfigError.class);
        agent.setupFailed(error != null ? error.getReason() : "the Game Master could not be reached");
    }

    @Override
    protected void handleRefuse(ACLMessage refuse) {
        super.handleRefuse(refuse);
        agent.setupFailed("the Game Master refused to start a game");
    }

    @Override
    protected void handleNotUnderstood(ACLMessage notUnderstood) {
        super.handleNotUnderstood(notUnderstood);
        agent.setupFailed("the Game Master did not understand the request");
    }

    @Override
    protected void onTimeout() {
        if (attempt < ATTEMPTS) {
            agent.addBehaviour(new StartGameInitiator(agent, gameMaster, cfg, conversation, attempt + 1));
        } else {
            agent.setupFailed("the Game Master does not respond");
        }
    }
}
