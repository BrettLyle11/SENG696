package diplomacy.gamemaster;

import diplomacy.model.Order;
import diplomacy.model.OrderResult;
import diplomacy.model.Outcome;
import diplomacy.model.Power;
import diplomacy.model.Territory;
import diplomacy.model.TurnResult;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Builds small hand-made boards for the rule tests. */
final class Boards {
    static final Power RED = new Power("Avaria", "red", true);
    static final Power BLUE = new Power("Brennmark", "blue", false);
    static final Power GOLD = new Power("Castellane", "gold", false);

    private Boards() { }

    /**
     * A board from a list of borders such as "a-b". Territories whose id is in supplyCentres
     * are supply centres.
     */
    static MapModel board(String supplyCentres, String... borders) {
        Map<String, TreeSet<String>> neighbours = new LinkedHashMap<>();
        for (String border : borders) {
            String[] ends = border.split("-");
            neighbours.computeIfAbsent(ends[0], k -> new TreeSet<>()).add(ends[1]);
            neighbours.computeIfAbsent(ends[1], k -> new TreeSet<>()).add(ends[0]);
        }
        List<String> centres = Arrays.asList(supplyCentres.split(","));
        MapModel map = new MapModel();
        for (Power power : Arrays.asList(RED, BLUE, GOLD)) {
            map.addPower(power);
        }
        for (Map.Entry<String, TreeSet<String>> entry : neighbours.entrySet()) {
            map.addTerritory(new Territory(entry.getKey(), entry.getKey().toUpperCase(),
                centres.contains(entry.getKey()), new ArrayList<>(entry.getValue())));
        }
        return map;
    }

    /** Places a unit and gives its power the territory, as if the unit had ended a turn there. */
    static void unit(MapModel map, Power power, String territory) {
        map.placeUnit(power, territory);
        map.setOwner(territory, power);
    }

    /** Adjudicates one turn in which each power gives the listed orders. */
    static TurnResult play(MapModel map, Object... powersAndOrders) {
        Adjudicator adjudicator = new Adjudicator();
        Map<Power, List<Order>> lists = new LinkedHashMap<>();
        Power current = null;
        for (Object item : powersAndOrders) {
            if (item instanceof Power) {
                current = (Power) item;
                lists.computeIfAbsent(current, k -> new ArrayList<>());
            } else {
                lists.get(current).add((Order) item);
            }
        }
        for (Map.Entry<Power, List<Order>> entry : lists.entrySet()) {
            adjudicator.onOrders(entry.getKey(), entry.getValue());
        }
        return adjudicator.adjudicate(map);
    }

    /** What became of the order given to the unit that stood in a territory. */
    static Outcome outcome(TurnResult result, String unitTerritory) {
        OrderResult found = result.resultFor(unitTerritory);
        return found == null ? null : found.getOutcome();
    }
}
