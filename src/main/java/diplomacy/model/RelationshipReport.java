package diplomacy.model;

import jade.content.Concept;
import java.util.ArrayList;
import java.util.List;

/**
 * The agreements judged kept and broken in one turn, as the Logger records them for one
 * power (Class 09).
 */
public class RelationshipReport implements Concept {
    private int turn;
    private Power power;
    private List<Agreement> kept = new ArrayList<>();
    private List<Agreement> broken = new ArrayList<>();

    public RelationshipReport() { }

    public RelationshipReport(int turn, Power power) {
        this.turn = turn;
        this.power = power;
    }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public Power getPower() { return power; }
    public void setPower(Power power) { this.power = power; }

    public List<Agreement> getKept() { return kept; }
    public void setKept(List<Agreement> kept) {
        this.kept = kept == null ? new ArrayList<>() : kept;
    }

    public List<Agreement> getBroken() { return broken; }
    public void setBroken(List<Agreement> broken) {
        this.broken = broken == null ? new ArrayList<>() : broken;
    }

    /** True if no agreement of this power was judged in the turn. */
    public boolean isEmpty() {
        return kept.isEmpty() && broken.isEmpty();
    }
}
