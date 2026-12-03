package diplomacy.gamemaster;

import diplomacy.model.Power;
import java.util.ArrayList;
import java.util.List;

/**
 * Decides whether the game has a winner (Class 05; Section 7). A power wins by controlling
 * more than half of the supply centres. Otherwise the power with the most supply centres when
 * the turn limit is reached wins. A tie goes to the power with more territories, then the one
 * with more units, then the human player, and failing that the AI Player with the highest id.
 * So there is no such thing as a tie.
 */
public class WinChecker {
    private final int turnLimit;

    public WinChecker(int turnLimit) {
        this.turnLimit = turnLimit;
    }

    /** The winner after the given turn, or null if the game goes on. */
    public Power check(int turn, MapModel map) {
        int total = map.supplyCentres().size();
        for (Power power : map.powers()) {
            if (map.supplyCount(power) * 2 > total) {
                return power;
            }
        }
        if (turn < turnLimit) {
            return null;
        }
        int most = 0;
        for (Power power : map.powers()) {
            most = Math.max(most, map.supplyCount(power));
        }
        List<Power> tied = new ArrayList<>();
        for (Power power : map.powers()) {
            if (map.supplyCount(power) == most) {
                tied.add(power);
            }
        }
        return tied.size() == 1 ? tied.get(0) : tieBreak(tied, map);
    }

    private Power tieBreak(List<Power> tied, MapModel map) {
        int mostTerritories = 0;
        for (Power power : tied) {
            mostTerritories = Math.max(mostTerritories, map.territoryCount(power));
        }
        List<Power> left = new ArrayList<>();
        for (Power power : tied) {
            if (map.territoryCount(power) == mostTerritories) {
                left.add(power);
            }
        }
        int mostUnits = 0;
        for (Power power : left) {
            mostUnits = Math.max(mostUnits, map.unitsOf(power).size());
        }
        List<Power> last = new ArrayList<>();
        for (Power power : left) {
            if (map.unitsOf(power).size() == mostUnits) {
                last.add(power);
            }
        }
        Power winner = last.get(0);
        for (Power power : last) {
            if (power.getIsHuman()) {
                return power;
            }
            // An AI Player's id is ai-<power name>, so the highest id belongs to the last name.
            if (power.getName().compareTo(winner.getName()) > 0) {
                winner = power;
            }
        }
        return winner;
    }
}
