package diplomacy.logger;

import diplomacy.model.Agreement;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import diplomacy.model.RelationshipReport;
import java.util.ArrayList;
import java.util.List;

/**
 * One whole game as the Logger holds it, and the structure of the JSON file it is written to
 * (Class 08; Section 8): the initial board, one record per turn, every accepted agreement
 * with its status, the relationship reports and the winner.
 */
public class GameLog {
    private String startedAt;
    private MapSnapshot initialBoard;
    private List<TurnRecord> turns = new ArrayList<>();
    private List<Agreement> agreements = new ArrayList<>();
    private List<RelationshipReport> reports = new ArrayList<>();
    /** Null until the game is finished. */
    private Power winner;
    private boolean finished;

    public String getStartedAt() { return startedAt; }
    void setStartedAt(String startedAt) { this.startedAt = startedAt; }

    public MapSnapshot getInitialBoard() { return initialBoard; }
    void setInitialBoard(MapSnapshot initialBoard) { this.initialBoard = initialBoard; }

    public List<TurnRecord> getTurns() { return turns; }

    public List<Agreement> getAgreements() { return agreements; }

    public List<RelationshipReport> getReports() { return reports; }

    public Power getWinner() { return winner; }
    void setWinner(Power winner) { this.winner = winner; }

    public boolean isFinished() { return finished; }
    void setFinished(boolean finished) { this.finished = finished; }

    /** The record of a turn, or null if that turn has not been logged. */
    public TurnRecord turn(int turn) {
        for (TurnRecord record : turns) {
            if (record.getTurn() == turn) {
                return record;
            }
        }
        return null;
    }

    /** True once the relationship reports of a turn have been written. */
    public boolean hasReports(int turn) {
        for (RelationshipReport report : reports) {
            if (report.getTurn() == turn) {
                return true;
            }
        }
        return false;
    }

    /** The board as it stood when a turn's orders were given: the board of the turn before, or the initial board. */
    public MapSnapshot boardBefore(int turn) {
        MapSnapshot board = initialBoard;
        for (TurnRecord record : turns) {
            if (record.getTurn() < turn) {
                board = record.getBoard();
            }
        }
        return board;
    }
}
