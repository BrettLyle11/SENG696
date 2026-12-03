package diplomacy.gamemaster;

import diplomacy.model.Order;
import diplomacy.model.OrderResult;
import diplomacy.model.OrderType;
import diplomacy.model.Outcome;
import diplomacy.model.Power;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves all the orders of a turn at once, with no dice (Class 05; Section 7).
 *
 * <ul>
 * <li>Every unit has a strength of one and each support adds one more.
 * <li>Units of one power ordered into the same territory attack it together: one of them
 *     leads and the others act as supports for it, so they add their strength and stay where
 *     they are.
 * <li>A support is cut if the supporting unit is attacked from anywhere other than the
 *     territory the support is aimed at.
 * <li>The move with the highest strength into a territory goes in. Moves tied for the highest
 *     strength all fail and their units stay where they are.
 * <li>A move into a territory whose unit stays succeeds only if it is stronger than that
 *     unit. Two units moving into each other's territories fight head to head.
 * <li>A unit that loses the fight for its territory is destroyed. A power cannot dislodge
 *     its own unit or cut its own support.
 * </ul>
 */
public class Adjudicator {
    private final Map<Power, List<Order>> orders = new LinkedHashMap<>();

    // The working state of one adjudication.
    private MapModel map;
    /** The order of every unit on the board, keyed by the territory the unit stands in. */
    private final Map<String, Order> orderAt = new LinkedHashMap<>();
    /** The supports that count, keyed by what they add strength to. */
    private final Map<String, Integer> supportFor = new HashMap<>();
    /** The territories of the supporting units whose support counted. */
    private final Set<String> countedSupports = new HashSet<>();
    /** Whether each move succeeded, keyed by the territory it starts from. Absent while undecided. */
    private final Map<String, Boolean> moved = new HashMap<>();
    /** The territories of the units that lost the fight for their territory. */
    private final Set<String> dislodged = new HashSet<>();

    /** Stores a power's order list for the turn. The Game Master has already checked that it is legal. */
    public void onOrders(Power p, List<Order> list) {
        orders.put(p, new ArrayList<>(list));
    }

    /** Forgets the orders collected so far. */
    public void clear() {
        orders.clear();
    }

    /**
     * Resolves the collected orders against the board, applies the moves, removals and
     * ownership changes to it, and returns what became of every order.
     */
    public TurnResult adjudicate(MapModel map) {
        this.map = map;
        collect();
        joinAttacks();
        countSupports();
        resolve();
        removeLosers();
        TurnResult result = new TurnResult(map.getTurn() + 1, outcomes(), new ArrayList<>());
        map.apply(result);
        updateOwnership();
        orders.clear();
        return result;
    }

    /** Gives every unit exactly one order: the one its power submitted, or a hold. */
    private void collect() {
        orderAt.clear();
        for (Map.Entry<Power, List<Order>> submitted : orders.entrySet()) {
            for (Order order : submitted.getValue()) {
                Unit unit = map.unitAt(order.getUnitTerritoryId());
                if (unit != null && unit.getPower().equals(submitted.getKey())
                        && !orderAt.containsKey(order.getUnitTerritoryId())) {
                    orderAt.put(order.getUnitTerritoryId(),
                        isLegal(order) ? order : Order.hold(order.getUnitTerritoryId()));
                }
            }
        }
        for (Unit unit : map.units()) {
            if (!orderAt.containsKey(unit.getTerritoryId())) {
                orderAt.put(unit.getTerritoryId(), Order.hold(unit.getTerritoryId()));
            }
        }
    }

    private boolean isLegal(Order order) {
        String at = order.getUnitTerritoryId();
        if (order.getType() == OrderType.MOVE) {
            return map.adjacent(at, order.getTargetTerritoryId());
        }
        if (order.getType() == OrderType.SUPPORT) {
            String supported = order.getSupportedTerritoryId();
            String target = order.getTargetTerritoryId();
            if (supported == null || supported.equals(at) || map.unitAt(supported) == null) {
                return false;
            }
            if (order.supportsHold()) {
                return map.adjacent(at, supported);
            }
            // A move is supported from a territory that borders the one being moved into. The
            // supporting unit does not have to stand next to the moving unit.
            return map.adjacent(supported, target) && map.adjacent(at, target);
        }
        return order.getType() == OrderType.HOLD;
    }

    /**
     * Units of one power ordered into the same territory attack it together. One of them leads
     * the attack: the one that other units were ordered to support or, failing that, the one
     * ordered first. Each of the others gives its strength to the leader as a support does, and
     * its order is recorded as that support.
     */
    private void joinAttacks() {
        Map<String, List<String>> attacks = new LinkedHashMap<>();
        for (Map.Entry<String, Order> entry : orderAt.entrySet()) {
            Order order = entry.getValue();
            if (order.getType() == OrderType.MOVE) {
                String key = order.getTargetTerritoryId() + "|" + map.unitAt(entry.getKey()).getPower().getName();
                attacks.computeIfAbsent(key, k -> new ArrayList<>()).add(entry.getKey());
            }
        }
        for (List<String> attackers : attacks.values()) {
            if (attackers.size() < 2) {
                continue;
            }
            String target = orderAt.get(attackers.get(0)).getTargetTerritoryId();
            String leader = attackers.get(0);
            int most = supportsOrderedFor(leader, target);
            for (String attacker : attackers) {
                int ordered = supportsOrderedFor(attacker, target);
                if (ordered > most) {
                    most = ordered;
                    leader = attacker;
                }
            }
            for (String attacker : attackers) {
                if (!attacker.equals(leader)) {
                    orderAt.put(attacker, Order.supportMove(attacker, leader, target));
                }
            }
        }
    }

    /** How many units were ordered to support the move from one territory into another. */
    private int supportsOrderedFor(String mover, String target) {
        int count = 0;
        for (Order order : orderAt.values()) {
            if (order.getType() == OrderType.SUPPORT && !order.supportsHold()
                    && mover.equals(order.getSupportedTerritoryId()) && target.equals(order.getTargetTerritoryId())) {
                count++;
            }
        }
        return count;
    }

    /** Works out which supports count: the supported unit must do what was supported, and the support must not be cut. */
    private void countSupports() {
        supportFor.clear();
        countedSupports.clear();
        for (Map.Entry<String, Order> entry : orderAt.entrySet()) {
            Order support = entry.getValue();
            if (support.getType() != OrderType.SUPPORT) {
                continue;
            }
            String supporter = entry.getKey();
            Order supported = orderAt.get(support.getSupportedTerritoryId());
            boolean matches;
            String aimedAt;
            String adds;
            if (support.supportsHold()) {
                matches = supported.getType() != OrderType.MOVE;
                aimedAt = support.getSupportedTerritoryId();
                adds = holdKey(support.getSupportedTerritoryId());
            } else {
                matches = supported.getType() == OrderType.MOVE
                    && support.getTargetTerritoryId().equals(supported.getTargetTerritoryId());
                aimedAt = support.getTargetTerritoryId();
                adds = moveKey(support.getSupportedTerritoryId(), support.getTargetTerritoryId());
            }
            if (matches && !isCut(supporter, aimedAt)) {
                countedSupports.add(supporter);
                supportFor.merge(adds, 1, Integer::sum);
            }
        }
    }

    /** A support is cut by an attack on the supporter from anywhere other than where the support is aimed. */
    private boolean isCut(String supporter, String aimedAt) {
        for (Map.Entry<String, Order> entry : orderAt.entrySet()) {
            Order attack = entry.getValue();
            if (attack.getType() == OrderType.MOVE && supporter.equals(attack.getTargetTerritoryId())
                    && !entry.getKey().equals(aimedAt) && !samePower(entry.getKey(), supporter)) {
                return true;
            }
        }
        return false;
    }

    /** One for the unit itself, plus one for every support that counts. */
    private int strength(Order move) {
        return 1 + supportFor.getOrDefault(moveKey(move.getUnitTerritoryId(), move.getTargetTerritoryId()), 0);
    }

    /** The strength a unit defends its territory with. A unit that tried to leave gets no support for staying. */
    private int holdStrength(String territory) {
        return orderAt.get(territory).getType() == OrderType.MOVE
            ? 1 : 1 + supportFor.getOrDefault(holdKey(territory), 0);
    }

    /** Decides which moves succeed. */
    private void resolve() {
        moved.clear();
        List<Order> moves = new ArrayList<>();
        Map<String, List<Order>> into = new LinkedHashMap<>();
        for (Order order : orderAt.values()) {
            if (order.getType() == OrderType.MOVE) {
                moves.add(order);
                into.computeIfAbsent(order.getTargetTerritoryId(), k -> new ArrayList<>()).add(order);
            }
        }
        // Only the single strongest move into a territory can go in. A tie at the top stops them all.
        for (List<Order> contenders : into.values()) {
            int best = 0;
            for (Order move : contenders) {
                best = Math.max(best, strength(move));
            }
            int atBest = 0;
            for (Order move : contenders) {
                if (strength(move) == best) {
                    atBest++;
                }
            }
            for (Order move : contenders) {
                if (strength(move) < best || atBest > 1) {
                    moved.put(move.getUnitTerritoryId(), false);
                }
            }
        }
        // Two units moving into each other's territories: the weaker fails, and a tie stops both.
        for (Order move : moves) {
            Order opposite = orderAt.get(move.getTargetTerritoryId());
            if (opposite != null && opposite.getType() == OrderType.MOVE
                    && move.getUnitTerritoryId().equals(opposite.getTargetTerritoryId())
                    && strength(move) <= strength(opposite)) {
                moved.put(move.getUnitTerritoryId(), false);
            }
        }
        // A move into an occupied territory waits until it is known whether the unit there leaves.
        while (true) {
            boolean progress = false;
            Order waiting = null;
            for (Order move : moves) {
                String from = move.getUnitTerritoryId();
                String to = move.getTargetTerritoryId();
                if (moved.containsKey(from)) {
                    continue;
                }
                Boolean outcome;
                if (map.unitAt(to) == null) {
                    outcome = true;
                } else if (orderAt.get(to).getType() != OrderType.MOVE) {
                    outcome = !samePower(from, to) && strength(move) > holdStrength(to);
                } else if (moved.containsKey(to)) {
                    outcome = moved.get(to) || (!samePower(from, to) && strength(move) > holdStrength(to));
                } else {
                    outcome = null;
                }
                if (outcome == null) {
                    waiting = move;
                } else {
                    moved.put(from, outcome);
                    progress = true;
                }
            }
            if (waiting == null) {
                break;
            }
            if (!progress) {
                // Every move still waiting follows a unit that is itself waiting, so they form a
                // ring of units rotating into each other's places. All of them go through.
                List<String> chain = new ArrayList<>();
                String at = waiting.getUnitTerritoryId();
                while (!chain.contains(at)) {
                    chain.add(at);
                    at = orderAt.get(at).getTargetTerritoryId();
                }
                for (String territory : chain.subList(chain.indexOf(at), chain.size())) {
                    moved.put(territory, true);
                }
            }
        }
    }

    /** Finds the units that lost the fight for their territory: another unit moved in and they did not get away. */
    private void removeLosers() {
        dislodged.clear();
        for (Map.Entry<String, Order> entry : orderAt.entrySet()) {
            Order move = entry.getValue();
            if (move.getType() != OrderType.MOVE || !moved.get(entry.getKey())) {
                continue;
            }
            String to = move.getTargetTerritoryId();
            if (map.unitAt(to) != null && !leaves(to)) {
                dislodged.add(to);
            }
        }
    }

    private boolean leaves(String territory) {
        return orderAt.get(territory).getType() == OrderType.MOVE && moved.get(territory);
    }

    private List<OrderResult> outcomes() {
        List<OrderResult> results = new ArrayList<>();
        for (Map.Entry<String, Order> entry : orderAt.entrySet()) {
            String at = entry.getKey();
            Order order = entry.getValue();
            Outcome outcome;
            if (dislodged.contains(at)) {
                outcome = Outcome.DISLODGED;
            } else if (order.getType() == OrderType.MOVE) {
                outcome = moved.get(at) ? Outcome.SUCCESS : Outcome.BOUNCE;
            } else if (order.getType() == OrderType.SUPPORT) {
                outcome = countedSupports.contains(at) ? Outcome.SUCCESS : Outcome.VOID;
            } else {
                outcome = Outcome.SUCCESS;
            }
            results.add(new OrderResult(order, outcome));
        }
        return results;
    }

    /** A power controls a territory once one of its units ends a turn there. */
    private void updateOwnership() {
        for (Unit unit : new ArrayList<>(map.units())) {
            map.setOwner(unit.getTerritoryId(), unit.getPower());
        }
    }

    private boolean samePower(String territoryA, String territoryB) {
        Unit a = map.unitAt(territoryA);
        Unit b = map.unitAt(territoryB);
        return a != null && b != null && a.getPower().equals(b.getPower());
    }

    private static String moveKey(String from, String to) {
        return from + ">" + to;
    }

    private static String holdKey(String territory) {
        return territory + "=";
    }
}
