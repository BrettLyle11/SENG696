package diplomacy.ontology;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Phase;
import jade.content.Predicate;

/** The Game Master tells every power that a phase of a turn has begun, and the board it begins with. */
public class PhaseStart implements Predicate {
    private Phase phase;
    private int turn;
    private MapSnapshot board;

    public PhaseStart() { }

    public PhaseStart(Phase phase, int turn, MapSnapshot board) {
        this.phase = phase;
        this.turn = turn;
        this.board = board;
    }

    public Phase getPhase() { return phase; }
    public void setPhase(Phase phase) { this.phase = phase; }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public MapSnapshot getBoard() { return board; }
    public void setBoard(MapSnapshot board) { this.board = board; }
}
