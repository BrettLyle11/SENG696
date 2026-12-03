package diplomacy.aiplayer;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Territory;
import diplomacy.model.Unit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What an AI Player believes about the game (Class 06): its copy of the board, the phase and
 * turn, where it is threatened, where it could expand, and what other powers have claimed.
 * These are private to the agent. They are never sent to anyone.
 */
public class Beliefs {
    private Power self;
    private MapSnapshot map;
    /** The board one turn earlier, kept to see which way other powers' units are heading. Null in the first turn. */
    private MapSnapshot previousMap;
    private Phase phase;
    private int turn;
    private List<Territory> threats = new ArrayList<>();
    private List<Territory> opportunities = new ArrayList<>();
    private final List<Intel> intel = new ArrayList<>();
    /** For each territory, how many turns running this power's move into it has bounced. */
    private final Map<String, Integer> setbacks = new HashMap<>();

    public Power getSelf() { return self; }
    public void setSelf(Power self) { this.self = self; }

    public MapSnapshot getMap() { return map; }
    public void setMap(MapSnapshot map) { this.map = map; }

    public MapSnapshot getPreviousMap() { return previousMap; }
    public void setPreviousMap(MapSnapshot previousMap) { this.previousMap = previousMap; }

    public Phase getPhase() { return phase; }
    public void setPhase(Phase phase) { this.phase = phase; }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public List<Territory> getThreats() { return threats; }
    public void setThreats(List<Territory> threats) { this.threats = threats; }

    public List<Territory> getOpportunities() { return opportunities; }
    public void setOpportunities(List<Territory> opportunities) { this.opportunities = opportunities; }

    public List<Intel> getIntel() { return intel; }

    public Map<String, Integer> getSetbacks() { return setbacks; }

    /** How many turns running this power has tried to move into the territory and bounced. */
    public int setbacksAt(String territoryId) {
        return setbacks.getOrDefault(territoryId, 0);
    }

    // ----- questions about the board, as this power sees it -----

    /** True if this power controls the territory or has a unit standing in it. */
    public boolean isMine(String territoryId) {
        Unit unit = map.unitAt(territoryId);
        return self.equals(map.ownerOf(territoryId)) || (unit != null && self.equals(unit.getPower()));
    }

    /** True if the given power controls the territory or has a unit standing in it. */
    public boolean belongsTo(Power power, String territoryId) {
        Unit unit = map.unitAt(territoryId);
        return power.equals(map.ownerOf(territoryId)) || (unit != null && power.equals(unit.getPower()));
    }

    /** The units of other powers standing next to a territory. */
    public List<Unit> foreignUnitsNextTo(String territoryId) {
        List<Unit> found = new ArrayList<>();
        for (String neighbour : map.neighbours(territoryId)) {
            Unit unit = map.unitAt(neighbour);
            if (unit != null && !unit.getPower().equals(self)) {
                found.add(unit);
            }
        }
        return found;
    }

    /** How many of a power's units stand within two borders of this power's units and territories. */
    public int proximity(Power other) {
        Set<String> near = new HashSet<>();
        for (Territory t : map.getTerritories()) {
            if (isMine(t.getId())) {
                near.add(t.getId());
                for (String one : t.getNeighbours()) {
                    near.add(one);
                    near.addAll(map.neighbours(one));
                }
            }
        }
        int count = 0;
        for (Unit unit : map.unitsOf(other)) {
            if (near.contains(unit.getTerritoryId())) {
                count++;
            }
        }
        return count;
    }

    /** How many of a power's units stand right next to this power's units and territories. */
    public int pressureFrom(Power other) {
        Set<String> pressing = new HashSet<>();
        for (Territory t : map.getTerritories()) {
            if (isMine(t.getId())) {
                for (Unit unit : foreignUnitsNextTo(t.getId())) {
                    if (unit.getPower().equals(other)) {
                        pressing.add(unit.getTerritoryId());
                    }
                }
            }
        }
        return pressing.size();
    }

    /** True if some third power has units next to both this power and the given one. */
    public boolean sharesAnEnemyWith(Power other) {
        for (Power third : map.powers()) {
            if (!third.equals(self) && !third.equals(other) && pressureFrom(third) > 0) {
                for (Unit unit : map.unitsOf(third)) {
                    for (String neighbour : map.neighbours(unit.getTerritoryId())) {
                        if (belongsTo(other, neighbour)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** True if a warning from a power trusted well enough names the territory as about to be attacked. */
    public boolean isWarnedAbout(String territoryId) {
        Territory territory = map.territory(territoryId);
        if (territory == null) {
            return false;
        }
        for (Intel item : intel) {
            if (item.getWeight() >= 0.4 && item.isWarning() && item.names(territory.getName())) {
                return true;
            }
        }
        return false;
    }
}
