package diplomacy.ontology;

import diplomacy.model.Agreement;
import jade.content.Predicate;
import java.util.ArrayList;
import java.util.List;

/** The Logger tells a power which of its agreements were kept and which were broken in the turn. */
public class RelationshipUpdate implements Predicate {
    private int turn;
    private List<Agreement> kept = new ArrayList<>();
    private List<Agreement> broken = new ArrayList<>();

    public RelationshipUpdate() { }

    public RelationshipUpdate(int turn, List<Agreement> kept, List<Agreement> broken) {
        this.turn = turn;
        setKept(kept);
        setBroken(broken);
    }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public List<Agreement> getKept() { return kept; }
    public void setKept(List<Agreement> kept) { this.kept = kept == null ? new ArrayList<>() : kept; }

    public List<Agreement> getBroken() { return broken; }
    public void setBroken(List<Agreement> broken) { this.broken = broken == null ? new ArrayList<>() : broken; }
}
