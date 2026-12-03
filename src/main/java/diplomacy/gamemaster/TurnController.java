package diplomacy.gamemaster;

import diplomacy.common.Broadcast;
import diplomacy.common.Messages;
import diplomacy.common.RequestInitiator;
import diplomacy.common.Stage;
import diplomacy.model.GameConfig;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.TurnResult;
import diplomacy.ontology.GameOver;
import diplomacy.ontology.LogBoard;
import diplomacy.ontology.LogGameOver;
import diplomacy.ontology.PhaseStart;
import diplomacy.ontology.TurnPublished;
import jade.content.AgentAction;
import jade.core.AID;
import jade.core.behaviours.FSMBehaviour;
import jade.core.behaviours.WakerBehaviour;
import jade.lang.acl.ACLMessage;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Moves a game through its phases (Class 05; UC 01 steps 7 to 16; MSC 10, 11 and 12).
 *
 * <pre>
 * WAIT_FOR_START -> NEGOTIATION -> ORDER -> ADJUDICATE -> [ADJUST_UNITS] -> CHECK_WINNER -> PUBLISH
 *                        ^                                                                    |
 *                        +------------------------ no winner ---------------------------------+
 *                                                                          winner -> GAME_OVER -> WAIT_FOR_START
 * </pre>
 *
 * The negotiation phase lasts until the human asks to advance, and the order phase until
 * every power has submitted its orders, so there are no timers. In PUBLISH the turn is logged
 * first and published only once the Logger has confirmed, so the Logger always holds a turn
 * before any power does.
 */
public class TurnController extends FSMBehaviour {
    private static final int NEXT = 0;
    private static final int ADJUST = 1;
    private static final int WINNER = 2;
    private static final long LOG_TIMEOUT = 5000;

    private TurnState state = TurnState.WAIT_FOR_START;
    private final Set<Power> submitted = new LinkedHashSet<>();

    private final GameMasterAgent gm;
    private final Adjudicator adjudicator = new Adjudicator();
    private final UnitAdjuster adjuster = new UnitAdjuster();
    private WinChecker winChecker;
    private final Map<TurnState, Stage> stages = new EnumMap<>(TurnState.class);

    /** The phase announcement still being acknowledged, if any. */
    private Broadcast announcement;
    private TurnResult results;
    private Power winner;

    public TurnController(GameMasterAgent gm) {
        super(gm);
        this.gm = gm;

        stage(TurnState.WAIT_FOR_START, () -> { });
        stage(TurnState.NEGOTIATION, () -> announce(Phase.NEGOTIATION));
        stage(TurnState.ORDER, () -> {
            submitted.clear();
            adjudicator.clear();
            announce(Phase.ORDER);
        });
        stage(TurnState.ADJUDICATE, this::adjudicate);
        stage(TurnState.ADJUST_UNITS, () -> {
            adjuster.adjust(gm.getTurn(), gm.getMap(), results);
            leave(TurnState.ADJUST_UNITS, NEXT);
        });
        stage(TurnState.CHECK_WINNER, () -> {
            winner = winChecker.check(gm.getTurn(), gm.getMap());
            leave(TurnState.CHECK_WINNER, NEXT);
        });
        stage(TurnState.PUBLISH, this::logTurn);
        stage(TurnState.GAME_OVER, () -> endGame(winner));

        registerDefaultTransition(TurnState.WAIT_FOR_START.name(), TurnState.NEGOTIATION.name());
        registerDefaultTransition(TurnState.NEGOTIATION.name(), TurnState.ORDER.name());
        registerDefaultTransition(TurnState.ORDER.name(), TurnState.ADJUDICATE.name());
        registerTransition(TurnState.ADJUDICATE.name(), TurnState.ADJUST_UNITS.name(), ADJUST);
        registerDefaultTransition(TurnState.ADJUDICATE.name(), TurnState.CHECK_WINNER.name());
        registerDefaultTransition(TurnState.ADJUST_UNITS.name(), TurnState.CHECK_WINNER.name());
        registerDefaultTransition(TurnState.CHECK_WINNER.name(), TurnState.PUBLISH.name());
        registerTransition(TurnState.PUBLISH.name(), TurnState.GAME_OVER.name(), WINNER);
        registerDefaultTransition(TurnState.PUBLISH.name(), TurnState.NEGOTIATION.name());
        registerDefaultTransition(TurnState.GAME_OVER.name(), TurnState.WAIT_FOR_START.name());
    }

    private void stage(final TurnState turnState, final Runnable onEnter) {
        Stage stage = new Stage(gm) {
            @Override
            protected void enter() {
                state = turnState;
                onEnter.run();
            }
        };
        stages.put(turnState, stage);
        if (turnState == TurnState.WAIT_FOR_START) {
            registerFirstState(stage, turnState.name());
        } else {
            registerState(stage, turnState.name());
        }
    }

    private void leave(TurnState turnState, int event) {
        stages.get(turnState).finish(event);
    }

    public TurnState getState() {
        return state;
    }

    Adjudicator getAdjudicator() {
        return adjudicator;
    }

    boolean hasSubmitted(Power power) {
        return submitted.contains(power);
    }

    /** Starts the turn cycle of a game that has just been set up: turn 1, negotiation phase. */
    public void start(MapModel map, Map<Power, AID> powers, GameConfig cfg) {
        winChecker = new WinChecker(cfg.getTurnLimit());
        winner = null;
        results = null;
        gm.setTurn(1);
        GameMasterAgent.LOG.info("Game started with " + powers.size() + " powers, human power "
            + cfg.getHumanPower() + ", turn limit " + cfg.getTurnLimit());
        leave(TurnState.WAIT_FOR_START, NEXT);
    }

    /** The human asked to end the negotiation phase. Returns false if the request does not apply. */
    public boolean onAdvance(AID from) {
        if (state != TurnState.NEGOTIATION || !from.equals(gm.getHumanAID())) {
            return false;
        }
        leave(TurnState.NEGOTIATION, NEXT);
        return true;
    }

    /** A power's order list was accepted. The order phase ends once every power has submitted. */
    public void onOrdersReceived(Power power) {
        submitted.add(power);
        if (state == TurnState.ORDER && submitted.containsAll(gm.powers().keySet())) {
            leave(TurnState.ORDER, NEXT);
        }
    }

    private void announce(Phase phase) {
        stopAnnouncing();
        gm.setPhase(phase);
        GameMasterAgent.LOG.info("Turn " + gm.getTurn() + ": " + phase + " phase");
        announcement = gm.broadcast(new PhaseStart(phase, gm.getTurn(), gm.getMap().snapshot()));
    }

    private void stopAnnouncing() {
        if (announcement != null) {
            announcement.cancel();
            announcement = null;
        }
    }

    private void adjudicate() {
        stopAnnouncing();
        results = adjudicator.adjudicate(gm.getMap());
        leave(TurnState.ADJUDICATE, UnitAdjuster.isDue(gm.getTurn()) ? ADJUST : NEXT);
    }

    /** UC 01 step 13: ask the Logger to log the turn and wait for its confirmation. */
    private void logTurn() {
        final int turn = gm.getTurn();
        final MapSnapshot board = gm.getMap().snapshot();
        final TurnResult turnResults = results;
        gm.addBehaviour(new LogRequest(new LogBoard(turn, board, turnResults),
            Messages.conversationId(Messages.LOG, gm), () -> {
                if (state != TurnState.PUBLISH) {
                    return;
                }
                if (winner != null) {
                    // GameOver carries the final board, so this turn is not published.
                    leave(TurnState.PUBLISH, WINNER);
                } else {
                    publish(turn, board, turnResults);
                }
            }));
    }

    /** Publishes a turn to every power, collects their acks, then moves on to the next turn. */
    public void publish(final int turn, MapSnapshot map, TurnResult results) {
        gm.broadcast(new TurnPublished(turn, map, results), () -> {
            if (state == TurnState.PUBLISH) {
                gm.setTurn(turn + 1);
                leave(TurnState.PUBLISH, NEXT);
            }
        });
    }

    /** Has the Logger record the game over, then tells every power and returns to WAIT_FOR_START. */
    public void endGame(final Power winner) {
        final MapSnapshot board = gm.getMap().snapshot();
        GameMasterAgent.LOG.info("Game over after turn " + gm.getTurn() + ": " + winner + " wins");
        gm.addBehaviour(new LogRequest(new LogGameOver(winner, board),
            Messages.conversationId(Messages.LOG_GAME_OVER, gm), () -> {
                if (state == TurnState.GAME_OVER) {
                    gm.broadcast(new GameOver(winner, board), () -> {
                        gm.releaseGame();
                        leave(TurnState.GAME_OVER, NEXT);
                    });
                }
            }));
    }

    /**
     * A request to the Logger. The Game Master cannot go on without the Logger's confirmation,
     * so an unanswered request is sent again in the same conversation; the Logger answers a
     * repeat without recording anything twice.
     */
    private final class LogRequest extends RequestInitiator {
        private final AgentAction action;
        private final String conversation;
        private final Runnable whenLogged;

        LogRequest(AgentAction action, String conversation, Runnable whenLogged) {
            super(gm, Messages.request(gm, gm.getLoggerAID(), action, conversation), LOG_TIMEOUT);
            this.action = action;
            this.conversation = conversation;
            this.whenLogged = whenLogged;
        }

        @Override
        protected void handleInform(ACLMessage inform) {
            super.handleInform(inform);
            whenLogged.run();
        }

        @Override
        protected void handleRefuse(ACLMessage refuse) {
            super.handleRefuse(refuse);
            resendLater();
        }

        @Override
        protected void handleFailure(ACLMessage failure) {
            super.handleFailure(failure);
            resendLater();
        }

        @Override
        protected void onTimeout() {
            resendLater();
        }

        private void resendLater() {
            if (!gm.isGameRunning()) {
                return;
            }
            GameMasterAgent.LOG.warning("The Logger has not confirmed " + conversation + "; asking again");
            gm.addBehaviour(new WakerBehaviour(gm, gm.getRetryInterval()) {
                @Override
                protected void onWake() {
                    if (gm.isGameRunning()) {
                        gm.addBehaviour(new LogRequest(action, conversation, whenLogged));
                    }
                }
            });
        }
    }
}
