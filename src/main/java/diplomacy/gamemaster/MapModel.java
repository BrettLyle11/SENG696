package diplomacy.gamemaster;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderResult;
import diplomacy.model.OrderType;
import diplomacy.model.Outcome;
import diplomacy.model.Ownership;
import diplomacy.model.Power;
import diplomacy.model.Territory;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The single authoritative board (Class 05). Only the Game Master holds one. Every other
 * agent works from the MapSnapshot copies it broadcasts, so no power can change the game
 * state.
 */
public class MapModel {
    private final Map<String, Territory> territories = new LinkedHashMap<>();
    private final Map<String, Set<String>> adjacency = new HashMap<>();
    private final Set<String> supplyCentres = new LinkedHashSet<>();
    private final Map<String, Unit> units = new LinkedHashMap<>();
    private final Map<String, Power> owner = new LinkedHashMap<>();

    /** The turn in which each territory came under its current owner; newest supply centres spawn first. */
    private final Map<String, Integer> ownedSince = new HashMap<>();
    private final List<Power> powers = new ArrayList<>();
    /** The last turn applied to this board; 0 for the starting position. */
    private int turn;

    // ----- building the board (GameSetup) -----

    public void addPower(Power power) {
        if (!powers.contains(power)) {
            powers.add(power);
        }
    }

    public void addTerritory(Territory territory) {
        territories.put(territory.getId(), territory);
        adjacency.put(territory.getId(), new LinkedHashSet<>(territory.getNeighbours()));
        if (territory.getIsSupplyCentre()) {
            supplyCentres.add(territory.getId());
        }
    }

    // ----- reading the board -----

    public List<Power> powers() {
        return Collections.unmodifiableList(powers);
    }

    public Set<String> territoryIds() {
        return Collections.unmodifiableSet(territories.keySet());
    }

    public Territory territory(String id) {
        return territories.get(id);
    }

    public Set<String> supplyCentres() {
        return Collections.unmodifiableSet(supplyCentres);
    }

    public boolean isSupplyCentre(String territoryId) {
        return supplyCentres.contains(territoryId);
    }

    /** The ids of the territories bordering t. */
    public Set<String> neighbours(String t) {
        Set<String> found = adjacency.get(t);
        return found == null ? Collections.emptySet() : Collections.unmodifiableSet(found);
    }

    public boolean adjacent(String a, String b) {
        return a != null && b != null && neighbours(a).contains(b);
    }

    public Unit unitAt(String territoryId) {
        return units.get(territoryId);
    }

    public Collection<Unit> units() {
        return Collections.unmodifiableCollection(units.values());
    }

    public List<Unit> unitsOf(Power p) {
        List<Unit> own = new ArrayList<>();
        for (Unit u : units.values()) {
            if (u.getPower().equals(p)) {
                own.add(u);
            }
        }
        return own;
    }

    public Power ownerOf(String territoryId) {
        return owner.get(territoryId);
    }

    /** How many supply centres p controls. */
    public int supplyCount(Power p) {
        int count = 0;
        for (String sc : supplyCentres) {
            if (p.equals(owner.get(sc))) {
                count++;
            }
        }
        return count;
    }

    /** How many territories p controls. */
    public int territoryCount(Power p) {
        int count = 0;
        for (Power o : owner.values()) {
            if (o.equals(p)) {
                count++;
            }
        }
        return count;
    }

    /** The supply centres p controls, most recently taken first. */
    public List<String> supplyCentresOf(Power p) {
        List<String> own = new ArrayList<>();
        for (String sc : supplyCentres) {
            if (p.equals(owner.get(sc))) {
                own.add(sc);
            }
        }
        own.sort((a, b) -> {
            int byRecency = Integer.compare(ownedSince.getOrDefault(b, 0), ownedSince.getOrDefault(a, 0));
            return byRecency != 0 ? byRecency : a.compareTo(b);
        });
        return own;
    }

    /** The number of borders crossed from a territory to the nearest of the targets, or MAX_VALUE if none is reachable. */
    public int distance(String from, Collection<String> targets) {
        if (targets.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        Map<String, Integer> seen = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>();
        seen.put(from, 0);
        queue.add(from);
        while (!queue.isEmpty()) {
            String current = queue.poll();
            if (targets.contains(current)) {
                return seen.get(current);
            }
            for (String next : neighbours(current)) {
                if (!seen.containsKey(next)) {
                    seen.put(next, seen.get(current) + 1);
                    queue.add(next);
                }
            }
        }
        return Integer.MAX_VALUE;
    }

    public int getTurn() {
        return turn;
    }

    // ----- changing the board (Game Master only) -----

    public void placeUnit(Power power, String territoryId) {
        units.put(territoryId, new Unit(power, territoryId));
    }

    public Unit removeUnit(String territoryId) {
        return units.remove(territoryId);
    }

    /** Puts a territory under a power, remembering the turn if it changed hands. */
    public void setOwner(String territoryId, Power power) {
        if (!power.equals(owner.get(territoryId))) {
            owner.put(territoryId, power);
            ownedSince.put(territoryId, turn);
        }
    }

    /**
     * Applies the order results of a turn: units that lost the fight for their territory are
     * destroyed, and every successful move is carried out. All moves happen at once, so units
     * may follow one another or rotate.
     */
    public void apply(TurnResult r) {
        turn = r.getTurn();
        for (OrderResult result : r.getResults()) {
            if (result.getOutcome() == Outcome.DISLODGED) {
                units.remove(result.getOrder().getUnitTerritoryId());
            }
        }
        Map<String, Unit> arriving = new LinkedHashMap<>();
        for (OrderResult result : r.getResults()) {
            Order order = result.getOrder();
            if (order.getType() == OrderType.MOVE && result.getOutcome() == Outcome.SUCCESS) {
                Unit moved = units.remove(order.getUnitTerritoryId());
                if (moved != null) {
                    arriving.put(order.getTargetTerritoryId(), moved);
                }
            }
        }
        for (Map.Entry<String, Unit> arrival : arriving.entrySet()) {
            placeUnit(arrival.getValue().getPower(), arrival.getKey());
        }
    }

    /** A copy of the whole board, safe to send to other agents. */
    public MapSnapshot snapshot() {
        List<Unit> unitCopies = new ArrayList<>();
        for (Unit u : units.values()) {
            unitCopies.add(new Unit(u.getPower(), u.getTerritoryId()));
        }
        List<Ownership> ownership = new ArrayList<>();
        for (String id : territories.keySet()) {
            Power p = owner.get(id);
            if (p != null) {
                ownership.add(new Ownership(id, p));
            }
        }
        return new MapSnapshot(turn, new ArrayList<>(territories.values()), unitCopies, ownership);
    }
}
