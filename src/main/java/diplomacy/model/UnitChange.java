package diplomacy.model;

import jade.content.Concept;

/**
 * A unit added to a territory, or removed from it, when units are adjusted to supply centres
 * (Class 09). added is false for a removal.
 */
public class UnitChange implements Concept {
    private String territoryId;
    private boolean added;

    public UnitChange() { }

    public UnitChange(String territoryId, boolean added) {
        this.territoryId = territoryId;
        this.added = added;
    }

    public String getTerritoryId() { return territoryId; }
    public void setTerritoryId(String territoryId) { this.territoryId = territoryId; }

    public boolean getAdded() { return added; }
    public void setAdded(boolean added) { this.added = added; }
}
