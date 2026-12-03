package diplomacy.logger;

import diplomacy.model.MapSnapshot;
import diplomacy.model.OrderResult;
import java.util.ArrayList;
import java.util.List;

/** One turn in the game log: the board after the turn and what became of every order (Class 08). */
public class TurnRecord {
    private int turn;
    private String loggedAt;
    private MapSnapshot board;
    private List<OrderResult> results = new ArrayList<>();

    public TurnRecord() { }

    public TurnRecord(int turn, String loggedAt, MapSnapshot board, List<OrderResult> results) {
        this.turn = turn;
        this.loggedAt = loggedAt;
        this.board = board;
        this.results = results == null ? new ArrayList<>() : results;
    }

    public int getTurn() { return turn; }

    public String getLoggedAt() { return loggedAt; }

    public MapSnapshot getBoard() { return board; }

    public List<OrderResult> getResults() { return results; }
}
