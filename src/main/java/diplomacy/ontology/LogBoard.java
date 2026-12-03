package diplomacy.ontology;

import diplomacy.model.MapSnapshot;
import diplomacy.model.TurnResult;
import jade.content.AgentAction;

/**
 * The Game Master asks the Logger to record a turn's board and results. Answered with
 * BoardLogged. results is absent at turn 0.
 */
public class LogBoard implements AgentAction {
    private int turn;
    private MapSnapshot board;
    private TurnResult results;

    public LogBoard() { }

    public LogBoard(int turn, MapSnapshot board, TurnResult results) {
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
