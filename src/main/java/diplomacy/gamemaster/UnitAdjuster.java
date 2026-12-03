package diplomacy.gamemaster;

import diplomacy.model.Power;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import diplomacy.model.UnitChange;
import java.util.ArrayList;
import java.util.List;

/**
 * Every third turn, brings each power's units into line with the supply centres it controls
 * (Class 05; Section 7). Each supply centre is tied to one unit. A power with more supply
 * centres than units gets new units on its empty supply centres, the most recently taken
 * first. A power with more units than supply centres loses the surplus, so a power that has
 * lost every supply centre loses every unit and is out of the game.
 */
public class UnitAdjuster {
    /** Units are adjusted on every turn that is a multiple of this. */
    public static final int PERIOD = 3;

    public static boolean isDue(int turn) {
        return turn > 0 && turn % PERIOD == 0;
    }

    /** Adjusts every power's units on the board and records each change in the turn's results. */
    public void adjust(int turn, MapModel map, TurnResult results) {
        List<UnitChange> changes = new ArrayList<>(results.getUnitChanges());
        for (Power power : map.powers()) {
            int centres = map.supplyCount(power);
            List<Unit> units = map.unitsOf(power);
            if (units.size() < centres) {
                int missing = centres - units.size();
                for (String centre : map.supplyCentresOf(power)) {
                    if (missing == 0) {
                        break;
                    }
                    if (map.unitAt(centre) == null) {
                        map.placeUnit(power, centre);
                        changes.add(new UnitChange(centre, true));
                        missing--;
                    }
                }
            } else if (units.size() > centres) {
                List<String> own = map.supplyCentresOf(power);
                // Disband the units that are not guarding a supply centre first, the farthest from home first.
                units.sort((a, b) -> {
                    boolean aGuards = own.contains(a.getTerritoryId());
                    boolean bGuards = own.contains(b.getTerritoryId());
                    if (aGuards != bGuards) {
                        return aGuards ? 1 : -1;
                    }
                    int byDistance = Integer.compare(map.distance(b.getTerritoryId(), own),
                        map.distance(a.getTerritoryId(), own));
                    return byDistance != 0 ? byDistance : a.getTerritoryId().compareTo(b.getTerritoryId());
                });
                for (Unit surplus : units.subList(0, units.size() - centres)) {
                    map.removeUnit(surplus.getTerritoryId());
                    changes.add(new UnitChange(surplus.getTerritoryId(), false));
                }
            }
        }
        results.setUnitChanges(changes);
    }
}
