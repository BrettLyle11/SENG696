package diplomacy.ontology;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import jade.content.Predicate;
import java.util.ArrayList;
import java.util.List;

/** The Game Master tells the Player Interface that the game is set up, with its powers and its starting board. */
public class GameStarted implements Predicate {
    private List<Power> powers = new ArrayList<>();
    private MapSnapshot board;

    public GameStarted() { }

    public GameStarted(List<Power> powers, MapSnapshot board) {
        setPowers(powers);
        this.board = board;
    }

    public List<Power> getPowers() { return powers; }
    public void setPowers(List<Power> powers) { this.powers = powers == null ? new ArrayList<>() : powers; }

    public MapSnapshot getBoard() { return board; }
    public void setBoard(MapSnapshot board) { this.board = board; }
}
