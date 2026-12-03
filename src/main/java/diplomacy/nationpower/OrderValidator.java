package diplomacy.nationpower;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderType;
import diplomacy.model.Power;
import diplomacy.model.Territory;
import diplomacy.model.Unit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Checks orders against a board (Classes 06 and 07). A unit may hold, move to a bordering
 * territory, or give support into a bordering territory: to the unit holding there, or to a
 * unit moving into it. Support always goes to the territory where the fight is, so a unit that
 * supports a move must border the territory being moved into; standing next to the moving unit
 * is neither needed nor enough. Two units with a territory between them can therefore both
 * bear on that territory, which is what lets it be attacked from two sides.
 *
 * <p>A power uses it as a pre-check before it submits. The Game Master runs the same rules
 * against its own board, and its verdict is the one that counts.
 */
public class OrderValidator {

    /** True if the order is one the unit may be given on this board. */
    public boolean isLegal(Unit unit, Order order, MapSnapshot map) {
        return problem(unit, order, map) == null;
    }

    /** Why the order is not legal for the unit, or null if it is legal. */
    public String problem(Unit unit, Order order, MapSnapshot map) {
        if (unit == null || order == null || order.getType() == null) {
            return "there is no such unit or order";
        }
        String at = unit.getTerritoryId();
        if (!at.equals(order.getUnitTerritoryId())) {
            return "the order is for a different unit";
        }
        if (order.getType() == OrderType.HOLD) {
            return null;
        }
        if (order.getType() == OrderType.MOVE) {
            String target = order.getTargetTerritoryId();
            if (map.territory(target) == null) {
                return "a move needs a target territory";
            }
            return map.adjacent(at, target) ? null : name(map, target) + " does not border " + name(map, at);
        }
        String supported = order.getSupportedTerritoryId();
        if (map.territory(supported) == null) {
            return "a support needs the unit it supports";
        }
        if (supported.equals(at)) {
            return "a unit cannot support itself";
        }
        if (map.unitAt(supported) == null) {
            return "there is no unit in " + name(map, supported) + " to support";
        }
        if (order.supportsHold()) {
            return map.adjacent(at, supported) ? null
                : "the unit in " + name(map, supported) + " is not next to " + name(map, at);
        }
        String target = order.getTargetTerritoryId();
        if (map.territory(target) == null) {
            return name(map, target) + " is not a territory";
        }
        if (target.equals(at)) {
            return "a unit cannot support a move into its own territory";
        }
        if (!map.adjacent(supported, target)) {
            return name(map, target) + " does not border " + name(map, supported);
        }
        return map.adjacent(at, target) ? null
            : name(map, at) + " does not border " + name(map, target) + ", where the move goes";
    }

    /**
     * True if a unit standing in a territory could support the move from one territory into
     * another: it must border the territory moved into, and be neither there nor the mover.
     */
    public static boolean canSupportMove(MapSnapshot map, String supporter, String mover, String target) {
        return !supporter.equals(mover) && !supporter.equals(target) && map.adjacent(supporter, target);
    }

    /**
     * Checks an order list on its own terms: every order must be legal and for a different
     * unit, and the units must all belong to one power. Returns one line per problem.
     */
    public List<String> validate(List<Order> orders, MapSnapshot map) {
        Power power = null;
        for (Order order : orders) {
            Unit unit = map.unitAt(order.getUnitTerritoryId());
            if (unit != null) {
                power = unit.getPower();
                break;
            }
        }
        return validate(power, orders, map);
    }

    /**
     * Checks the order list of a known power: one legal order for each of its units and no
     * order for anything else. Returns one line per problem; an empty list means the orders
     * can be submitted.
     */
    public List<String> validate(Power power, List<Order> orders, MapSnapshot map) {
        List<String> problems = new ArrayList<>();
        Set<String> ordered = new HashSet<>();
        for (Order order : orders) {
            String at = order.getUnitTerritoryId();
            Unit unit = map.unitAt(at);
            if (unit == null || power == null || !unit.getPower().equals(power)) {
                problems.add((power == null ? "No power" : power.getName()) + " has no unit in " + name(map, at));
            } else if (!ordered.add(at)) {
                problems.add("The unit in " + name(map, at) + " has more than one order");
            } else {
                String problem = problem(unit, order, map);
                if (problem != null) {
                    problems.add("Unit in " + name(map, at) + ": " + problem);
                }
            }
        }
        if (power != null) {
            for (Unit unit : map.unitsOf(power)) {
                if (!ordered.contains(unit.getTerritoryId())) {
                    problems.add("The unit in " + name(map, unit.getTerritoryId()) + " has no order");
                }
            }
        }
        return problems;
    }

    /**
     * The orders in a power's list that cannot be accepted: illegal ones, repeats, and orders
     * for units the power does not have. This is the list the Game Master refuses with.
     */
    public List<Order> illegal(Power power, List<Order> orders, MapSnapshot map) {
        List<Order> illegal = new ArrayList<>();
        Set<String> ordered = new HashSet<>();
        for (Order order : orders) {
            Unit unit = map.unitAt(order.getUnitTerritoryId());
            if (unit == null || !unit.getPower().equals(power) || !ordered.add(order.getUnitTerritoryId())
                    || !isLegal(unit, order, map)) {
                illegal.add(order);
            }
        }
        return illegal;
    }

    private static String name(MapSnapshot map, String territoryId) {
        Territory territory = map.territory(territoryId);
        return territory == null ? String.valueOf(territoryId) : territory.getName();
    }
}
