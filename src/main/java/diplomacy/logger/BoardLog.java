package diplomacy.logger;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import diplomacy.model.TurnResult;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The boards and results of a game, turn by turn (Class 08; UC 04 steps 1, 3 and 6).
 */
public class BoardLog {
    private final GameLogStore store;
    private final Path directory;

    /**
     * @param directory where the game log files are written, one per game
     */
    public BoardLog(GameLogStore store, Path directory) {
        this.store = store;
        this.directory = directory;
    }

    /** Opens a new log file for a game and writes the game header and the initial board. */
    public void onGameStart(MapSnapshot map) {
        store.open(directory);
        store.startGame(map);
    }

    /**
     * Appends the record of a turn: the board after it and every order result. Turn 0 is the
     * initial board, which onGameStart() has already written. A turn that is already recorded
     * is left as it is, so a repeated log request is harmless.
     */
    public void append(int turn, MapSnapshot map, TurnResult results) {
        if (turn == 0 || store.readAll().turn(turn) != null) {
            return;
        }
        store.appendTurn(new TurnRecord(turn, GameLogStore.now(), map,
            results == null ? new ArrayList<>() : results.getResults()));
    }

    /** Records the winner and marks the game finished. */
    public void onGameOver(Power winner, MapSnapshot map) {
        if (!store.readAll().isFinished()) {
            store.finishGame(winner);
        }
    }

    /** The board at the start and after every turn, in order. */
    public List<MapSnapshot> boards() {
        List<MapSnapshot> boards = new ArrayList<>();
        GameLog log = store.readAll();
        boards.add(log.getInitialBoard());
        for (TurnRecord record : log.getTurns()) {
            boards.add(record.getBoard());
        }
        return boards;
    }
}
