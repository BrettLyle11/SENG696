package diplomacy.logger;

import diplomacy.common.Messages;
import diplomacy.model.Power;
import diplomacy.model.RelationshipReport;
import diplomacy.model.TurnResult;
import diplomacy.ontology.BoardLogged;
import diplomacy.ontology.GameOverLogged;
import diplomacy.ontology.LogBoard;
import diplomacy.ontology.LogGameOver;
import jade.core.AID;
import jade.core.behaviours.WakerBehaviour;
import jade.domain.FIPAAgentManagement.FailureException;
import jade.domain.FIPAAgentManagement.NotUnderstoodException;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.AchieveREResponder;
import java.util.Map;

/**
 * Answers the Game Master's log requests (MSC 09, 11 and 12; UC 04 steps 1, 3, 4 and 6).
 *
 * <ul>
 * <li>LogBoard at turn 0 opens a new log file with the game header and the initial board.
 * <li>LogBoard for a later turn appends that turn's record. The Game Master waits for the
 *     BoardLogged confirmation before it publishes the turn, so the Logger always holds a turn
 *     before any power does. Once the turn has been published the Logger judges the turn's
 *     agreements and reports to every power.
 * <li>LogGameOver records the winner, marks the game finished, and starts the recap export.
 * </ul>
 */
public class TurnLogResponder extends AchieveREResponder {
    /**
     * How long after confirming a turn the Logger waits before judging its agreements. The
     * Game Master publishes a turn as soon as it has the confirmation, unless the game ended
     * with that turn, in which case its game-over request follows at once instead. Waiting
     * this long lets the Logger tell the two apart: a final turn is not published, and its
     * agreements are judged as part of the recap (UC 04 exception 4a).
     */
    static final long PUBLICATION_DELAY = 250;

    private final MessageTemplate template;
    private final LoggerAgent logger;
    /** The conversation that opened the current log, so a repeated request does not open another. */
    private String openedBy;

    public TurnLogResponder(LoggerAgent logger) {
        this(logger, Messages.requestTemplate(Messages.LOG, Messages.LOG_GAME_OVER));
    }

    private TurnLogResponder(LoggerAgent logger, MessageTemplate template) {
        super(logger, template);
        this.logger = logger;
        this.template = template;
    }

    public MessageTemplate getTemplate() {
        return template;
    }

    @Override
    protected ACLMessage handleRequest(ACLMessage request) throws NotUnderstoodException {
        Object content = Messages.content(logger, request);
        if (!(content instanceof LogBoard) && !(content instanceof LogGameOver)) {
            throw new NotUnderstoodException("the Logger records LogBoard and LogGameOver requests only");
        }
        // No AGREE: the confirmation follows at once.
        return null;
    }

    @Override
    protected ACLMessage prepareResultNotification(ACLMessage request, ACLMessage response) throws FailureException {
        Object content = Messages.content(logger, request);
        GameLogStore store = logger.getStore();

        if (content instanceof LogBoard) {
            LogBoard log = (LogBoard) content;
            if (log.getTurn() == 0) {
                if (!request.getConversationId().equals(openedBy)) {
                    openedBy = request.getConversationId();
                    logger.getBoards().onGameStart(log.getBoard());
                    logger.refreshPowers();
                    LoggerAgent.LOG.info("New game log " + store.getFile());
                }
            } else {
                requireOpenLog(store);
                boolean firstTime = store.readAll().turn(log.getTurn()) == null;
                logger.getBoards().append(log.getTurn(), log.getBoard(), log.getResults());
                if (firstTime && log.getResults() != null) {
                    reportOncePublished(log.getTurn(), log.getResults());
                }
            }
            return Messages.reply(logger, request, ACLMessage.INFORM, new BoardLogged(log.getTurn()));
        }

        LogGameOver over = (LogGameOver) content;
        requireOpenLog(store);
        boolean firstTime = !store.readAll().isFinished();
        logger.getBoards().onGameOver(over.getWinner(), over.getBoard());
        if (firstTime) {
            LoggerAgent.LOG.info("Game over logged: " + over.getWinner() + " wins");
            logger.addBehaviour(new RecapExport(logger, over.getWinner()));
        }
        return Messages.reply(logger, request, ACLMessage.INFORM, new GameOverLogged());
    }

    private static void requireOpenLog(GameLogStore store) throws FailureException {
        if (!store.isOpen()) {
            throw new FailureException("no game log is open");
        }
    }

    /**
     * UC 04 steps 4 and 5: once the turn is published, judge every agreement that was active in
     * it and tell every power which of its agreements were kept and which were broken.
     */
    private void reportOncePublished(final int turn, final TurnResult results) {
        logger.addBehaviour(new WakerBehaviour(logger, PUBLICATION_DELAY) {
            @Override
            protected void onWake() {
                GameLogStore store = logger.getStore();
                if (store.readAll().isFinished()) {
                    return;
                }
                Map<Power, RelationshipReport> reports = logger.getEvaluator().evaluate(turn, results,
                    logger.getAgreements().agreementsActive(turn));
                if (!logger.powers().keySet().containsAll(reports.keySet())) {
                    logger.refreshPowers();
                }
                for (Map.Entry<Power, AID> power : logger.powers().entrySet()) {
                    RelationshipReport report = reports.get(power.getKey());
                    logger.sendReport(power.getValue(),
                        report != null ? report : new RelationshipReport(turn, power.getKey()));
                }
            }
        });
    }
}
