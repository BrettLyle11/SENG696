package diplomacy.playerinterface;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.TurnResult;
import java.util.ArrayList;
import java.util.List;

/**
 * The human power's view of the game (Class 07): its copy of the board, the phase and the
 * turn. It changes only through what the Game Master broadcasts, exactly like an AI Player's
 * beliefs, so the human knows nothing an autonomous power would not.
 */
public class GameStateView {
    private MapSnapshot board;
    private Phase phase;
    private int turn;

    private List<Power> powers = new ArrayList<>();
    private int turnLimit;
    private Power winner;
    private boolean started;

    /** The game is set up: its powers, its turn limit and its starting board. */
    public void onGameStarted(List<Power> powers, int turnLimit, MapSnapshot board) {
        this.powers = new ArrayList<>(powers);
        this.turnLimit = turnLimit;
        this.board = board;
        this.winner = null;
        this.started = true;
    }

    public void onPhaseStart(Phase phase, int turn, MapSnapshot map) {
        this.phase = phase;
        this.turn = turn;
        this.board = map;
    }

    public void onPhaseEnd() {
        this.phase = null;
    }

    public void onTurnResult(int turn, MapSnapshot map, TurnResult results) {
        this.board = map;
    }

    public void onGameOver(Power winner, MapSnapshot map) {
        this.winner = winner;
        this.board = map;
        this.phase = null;
    }

    /** Forgets the finished game. */
    public void reset() {
        board = null;
        phase = null;
        turn = 0;
        powers = new ArrayList<>();
        winner = null;
        started = false;
    }

    public MapSnapshot getBoard() { return board; }

    public Phase getPhase() { return phase; }

    public int getTurn() { return turn; }

    public List<Power> getPowers() { return powers; }

    public int getTurnLimit() { return turnLimit; }

    public Power getWinner() { return winner; }

    public boolean isStarted() { return started; }
}
