package diplomacy.model;

import jade.content.Concept;
import java.util.ArrayList;
import java.util.List;

/** The outcome of one turn: the result of every order and every unit change (Class 09). */
public class TurnResult implements Concept {
    private int turn;
    private List<OrderResult> results = new ArrayList<>();
    private List<UnitChange> unitChanges = new ArrayList<>();

    public TurnResult() { }

    public TurnResult(int turn, List<OrderResult> results, List<UnitChange> unitChanges) {
        this.turn = turn;
        setResults(results);
        setUnitChanges(unitChanges);
    }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public List<OrderResult> getResults() { return results; }
    public void setResults(List<OrderResult> results) {
        this.results = results == null ? new ArrayList<>() : results;
    }

    public List<UnitChange> getUnitChanges() { return unitChanges; }
    public void setUnitChanges(List<UnitChange> unitChanges) {
        this.unitChanges = unitChanges == null ? new ArrayList<>() : unitChanges;
    }

    /** The result of the order given to the unit that stood in this territory, or null. */
    public OrderResult resultFor(String unitTerritoryId) {
        for (OrderResult r : results) {
            if (r.getOrder().getUnitTerritoryId().equals(unitTerritoryId)) {
                return r;
            }
        }
        return null;
    }
}
