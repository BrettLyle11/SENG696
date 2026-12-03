package diplomacy.model;

import jade.content.Concept;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The whole board at one turn: its territories, the units on them and who controls what
 * (Class 09). A snapshot is a copy: the Game Master holds the only authoritative board and
 * every power works from the snapshots it broadcasts.
 */
public class MapSnapshot implements Concept {
    private int turn;
    private List<Territory> territories = new ArrayList<>();
    private List<Unit> units = new ArrayList<>();
    private List<Ownership> ownership = new ArrayList<>();

    // Lookup tables built on first use. They are not slots, so they are neither sent nor logged.
    private transient Map<String, Territory> territoryIndex;
    private transient Map<String, Unit> unitIndex;
    private transient Map<String, Power> ownerIndex;

    public MapSnapshot() { }

    public MapSnapshot(int turn, List<Territory> territories, List<Unit> units, List<Ownership> ownership) {
        this.turn = turn;
        setTerritories(territories);
        setUnits(units);
        setOwnership(ownership);
    }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public List<Territory> getTerritories() { return territories; }
    public void setTerritories(List<Territory> territories) {
        this.territories = territories == null ? new ArrayList<>() : territories;
        this.territoryIndex = null;
    }

    public List<Unit> getUnits() { return units; }
    public void setUnits(List<Unit> units) {
        this.units = units == null ? new ArrayList<>() : units;
        this.unitIndex = null;
    }

    public List<Ownership> getOwnership() { return ownership; }
    public void setOwnership(List<Ownership> ownership) {
        this.ownership = ownership == null ? new ArrayList<>() : ownership;
        this.ownerIndex = null;
    }

    // ----- queries used by every agent; none of them is an ontology slot -----

    /** The territory with this id, or null. */
    public Territory territory(String id) {
        if (territoryIndex == null) {
            Map<String, Territory> index = new HashMap<>();
            for (Territory t : territories) {
                index.put(t.getId(), t);
            }
            territoryIndex = index;
        }
        return id == null ? null : territoryIndex.get(id);
    }

    /** The unit standing in this territory, or null. */
    public Unit unitAt(String territoryId) {
        if (unitIndex == null) {
            Map<String, Unit> index = new HashMap<>();
            for (Unit u : units) {
                index.put(u.getTerritoryId(), u);
            }
            unitIndex = index;
        }
        return territoryId == null ? null : unitIndex.get(territoryId);
    }

    /** The power that controls this territory, or null if nobody has occupied it yet. */
    public Power ownerOf(String territoryId) {
        if (ownerIndex == null) {
            Map<String, Power> index = new HashMap<>();
            for (Ownership o : ownership) {
                index.put(o.getTerritoryId(), o.getPower());
            }
            ownerIndex = index;
        }
        return territoryId == null ? null : ownerIndex.get(territoryId);
    }

    /** The ids of the territories bordering this one. */
    public List<String> neighbours(String territoryId) {
        Territory t = territory(territoryId);
        return t == null ? new ArrayList<>() : t.getNeighbours();
    }

    /** True if the two territories border each other. */
    public boolean adjacent(String a, String b) {
        Territory t = territory(a);
        return t != null && b != null && t.borders(b);
    }

    /** Every unit of this power. */
    public List<Unit> unitsOf(Power power) {
        List<Unit> own = new ArrayList<>();
        for (Unit u : units) {
            if (u.getPower().equals(power)) {
                own.add(u);
            }
        }
        return own;
    }

    /** The ids of the territories this power controls. */
    public List<String> territoriesOf(Power power) {
        List<String> ids = new ArrayList<>();
        for (Ownership o : ownership) {
            if (o.getPower().equals(power)) {
                ids.add(o.getTerritoryId());
            }
        }
        return ids;
    }

    /** How many supply centres this power controls. */
    public int supplyCount(Power power) {
        int count = 0;
        for (Ownership o : ownership) {
            Territory t = territory(o.getTerritoryId());
            if (o.getPower().equals(power) && t != null && t.getIsSupplyCentre()) {
                count++;
            }
        }
        return count;
    }

    /** How many supply centres the board has. */
    public int supplyCentreTotal() {
        int count = 0;
        for (Territory t : territories) {
            if (t.getIsSupplyCentre()) {
                count++;
            }
        }
        return count;
    }

    /** Every power that still has a unit or a territory on this board. */
    public Set<Power> powers() {
        Set<Power> powers = new LinkedHashSet<>();
        for (Ownership o : ownership) {
            powers.add(o.getPower());
        }
        for (Unit u : units) {
            powers.add(u.getPower());
        }
        return powers;
    }
}
