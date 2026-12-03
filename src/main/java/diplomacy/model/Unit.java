package diplomacy.model;

import jade.content.Concept;

/**
 * A power's piece on the board (Class 09). A territory holds at most one unit, so the
 * territory it stands in identifies it.
 */
public class Unit implements Concept {
    private Power power;
    private String territoryId;

    public Unit() { }

    public Unit(Power power, String territoryId) {
        this.power = power;
        this.territoryId = territoryId;
    }

    public Power getPower() { return power; }
    public void setPower(Power power) { this.power = power; }

    public String getTerritoryId() { return territoryId; }
    public void setTerritoryId(String territoryId) { this.territoryId = territoryId; }

    @Override
    public String toString() {
        return power + " unit in " + territoryId;
    }
}
