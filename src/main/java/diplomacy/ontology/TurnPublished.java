package diplomacy.ontology;

import diplomacy.model.MapSnapshot;
import diplomacy.model.TurnResult;
import jade.content.Predicate;

/** The Game Master tells every power how the turn came out and the board that resulted. */
public class TurnPublished implements Predicate {
    private int turn;
    private MapSnapshot board;
    private TurnResult results;

    public TurnPublished() { }

    public TurnPublished(int turn, MapSnapshot board, TurnResult results) {
        this.turn = turn;
        this.board = board;
        this.results = results;
    }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public MapSnapshot getBoard() { return board; }
    public void setBoard(MapSnapshot board) { this.board = board; }

    public TurnResult getResults() { return results; }
    public void setResults(TurnResult results) { this.results = results; }
}
