package diplomacy.model;

import jade.content.Concept;

/**
 * Which power controls a territory (Class 09). SL has no map type, so a board's ownership
 * map travels as a list of these entries.
 */
public class Ownership implements Concept {
    private String territoryId;
    private Power power;

    public Ownership() { }

    public Ownership(String territoryId, Power power) {
        this.territoryId = territoryId;
        this.power = power;
    }

    public String getTerritoryId() { return territoryId; }
    public void setTerritoryId(String territoryId) { this.territoryId = territoryId; }

    public Power getPower() { return power; }
    public void setPower(Power power) { this.power = power; }
}
