package diplomacy.ontology;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import jade.content.Predicate;

/** The Game Master tells every power that the game has ended, with its winner and the final board. */
public class GameOver implements Predicate {
    private Power winner;
    private MapSnapshot board;

    public GameOver() { }

    public GameOver(Power winner, MapSnapshot board) {
        this.winner = winner;
        this.board = board;
    }

    public Power getWinner() { return winner; }
    public void setWinner(Power winner) { this.winner = winner; }

    public MapSnapshot getBoard() { return board; }
    public void setBoard(MapSnapshot board) { this.board = board; }
}
