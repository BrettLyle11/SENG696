package diplomacy.aiplayer;

import diplomacy.model.Unit;

/**
 * Something an AI Player would like to achieve this turn, with how much its personality
 * values it (Class 06). target is the territory to defend, to expand into, or where a
 * supported action takes place. unit is filled in once the planner gives the objective to one
 * of its units.
 */
public class Objective {
    private final ObjectiveKind kind;
    private final String target;
    private Unit unit;
    private final double value;

    public Objective(ObjectiveKind kind, String target, Unit unit, double value) {
        this.kind = kind;
        this.target = target;
        this.unit = unit;
        this.value = value;
    }

    public ObjectiveKind getKind() { return kind; }

    public String getTarget() { return target; }

    public Unit getUnit() { return unit; }

    public void setUnit(Unit unit) { this.unit = unit; }

    public double getValue() { return value; }

    @Override
    public String toString() {
        return kind + " " + target + " (" + String.format("%.1f", value) + ")";
    }
}
