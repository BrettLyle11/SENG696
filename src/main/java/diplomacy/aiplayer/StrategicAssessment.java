package diplomacy.aiplayer;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import diplomacy.model.Territory;
import diplomacy.model.Unit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An AI Player's reading of the whole game, made afresh from its beliefs and trust whenever it
 * has to decide something (Class 06). It answers three questions, and the planner and the
 * negotiation behaviours act on the answers:
 *
 * <ul>
 * <li><b>Who is winning?</b> Every power gets a dominance from 0 to 1, from how near it is to
 *     the supply centres that win the game and how far ahead of the rest it is. A power that
 *     dominant, and ahead of this one, is the common enemy: the others stand together against
 *     it, stop making deals with it, and aim their attacks at it.
 * <li><b>Where could this power be attacked from?</b> For each other power: how many of its
 *     units stand next to this power's land, how many are within two borders, whether they are
 *     coming closer since last turn, and how many it could bring to bear on one territory. For
 *     each of this power's territories: who could attack it this turn and with what strength,
 *     what is on its way, and what there is to hold it with.
 * <li><b>Whom to attack?</b> The power whose land is most worth taking: the one that is
 *     winning, the one least trusted, the one with supply centres in reach.
 * </ul>
 *
 * It holds nothing between decisions and is never sent to anyone. explain() puts the reasoning
 * into words.
 */
public class StrategicAssessment {
    /** From this dominance on, a power that is ahead is treated as the common enemy. */
    static final double RUNAWAY = 0.2;
    /** A partner in a pact is taken at its word while trust in it is at least this. */
    private static final double TAKEN_AT_ITS_WORD = 0.3;
    /** How much more the land of a power is worth taking, at most, for that power being close to winning. */
    private static final double ON_THE_LEADER = 1.0;
    /** How much less the land of the other powers is worth taking, at most, while one power is running away. */
    private static final double OFF_THE_OTHERS = 0.5;

    /** What one other power means to this one right now. */
    public static final class Outlook {
        private final Power power;
        private int centres;
        private int units;
        private double dominance;
        private int adjacent;
        private int near;
        private int approaching;
        private int strike;
        private String strikeAt;
        private int prizes;
        private int openPrizes;
        private boolean partner;
        private double menace;
        private double appeal;

        Outlook(Power power) {
            this.power = power;
        }

        public Power getPower() { return power; }

        /** The supply centres it holds. */
        public int getCentres() { return centres; }

        public int getUnits() { return units; }

        /** How close it is to winning, from 0 to 1. */
        public double getDominance() { return dominance; }

        /** Its units standing next to, or in, this power's territory: they can strike this turn. */
        public int getAdjacent() { return adjacent; }

        /** Its units within two borders of this power's territory. */
        public int getNear() { return near; }

        /** How much closer its units have come since last turn, in borders, summed over them. Never negative. */
        public int getApproaching() { return approaching; }

        /** The most of its units that border a single territory of this power: the force of its strongest blow. */
        public int getStrike() { return strike; }

        /** Where that blow would fall, or null. */
        public String getStrikeAt() { return strikeAt; }

        /** Its supply centres that this power's units border. */
        public int getPrizes() { return prizes; }

        /** Those of them with no unit standing on them. */
        public int getOpenPrizes() { return openPrizes; }

        /** True if this power has a pact or an alliance with it this turn and still takes it at its word. */
        public boolean isPartner() { return partner; }

        /** How threatening it is to this power, from 0 to 1. */
        public double getMenace() { return menace; }

        /** How attractive it is as a target, from 0 to about 1. */
        public double getAppeal() { return appeal; }
    }

    /** How open one of this power's territories is to attack. */
    public static final class Exposure {
        private final String territory;
        private boolean centre;
        private boolean garrisoned;
        private final Map<Power, Integer> attackers = new LinkedHashMap<>();
        private int strongest;
        private Power strongestPower;
        private int total;
        private int closing;
        private int defenders;

        Exposure(String territory) {
            this.territory = territory;
        }

        public String getTerritory() { return territory; }

        public boolean isCentre() { return centre; }

        /** True if one of this power's units stands on it. */
        public boolean isGarrisoned() { return garrisoned; }

        /** The units that could attack it this turn, by power. Partners taken at their word are left out. */
        public Map<Power, Integer> getAttackers() { return attackers; }

        /** The most units a single power could bring against it: one attacks and the rest support. */
        public int getStrongest() { return strongest; }

        public Power getStrongestPower() { return strongestPower; }

        /** All the units that could attack it this turn, whoever they belong to. */
        public int getTotal() { return total; }

        /** Units two borders away, of powers that are coming closer: they could attack next turn. */
        public int getClosing() { return closing; }

        /** This power's other units that border it, and could support it or step in. */
        public int getDefenders() { return defenders; }

        /**
         * The same territory with one power's units left out of the attackers: how exposed it
         * would be if that power could be counted on.
         */
        public Exposure without(Power power) {
            Exposure rest = new Exposure(territory);
            rest.centre = centre;
            rest.garrisoned = garrisoned;
            rest.closing = closing;
            rest.defenders = defenders;
            for (Map.Entry<Power, Integer> entry : attackers.entrySet()) {
                if (!entry.getKey().equals(power)) {
                    rest.attackers.put(entry.getKey(), entry.getValue());
                    rest.total += entry.getValue();
                    if (entry.getValue() > rest.strongest) {
                        rest.strongest = entry.getValue();
                        rest.strongestPower = entry.getKey();
                    }
                }
            }
            return rest;
        }

        /** The chance of losing it this turn if no unit of this power ends the turn on it. */
        public double riskIfLeft() {
            if (total == 0) {
                return closing > 0 ? 0.1 : 0.0;
            }
            return Math.min(0.9, 0.6 + 0.15 * total);
        }

        /** The chance of losing it this turn although a unit of this power holds it. */
        public double riskIfHeld() {
            if (strongest >= 2) {
                // One power can attack with support, which a unit holding alone cannot withstand.
                return strongest > 1 + defenders ? 0.85 : defenders > 0 ? 0.45 : 0.75;
            }
            // Two powers would have to act together; one unit alone cannot dislodge a unit that holds.
            return total >= 2 ? 0.3 : total == 1 ? 0.05 : 0.0;
        }

        /**
         * The same chance if that many more units stood by to support the one holding it, for
         * example an ally's.
         */
        public double riskIfHeldWith(int more) {
            int backed = defenders + Math.max(0, more);
            if (strongest >= 2) {
                return strongest > 1 + backed ? 0.85 : backed > 0 ? 0.45 : 0.75;
            }
            return total >= 2 ? (more > 0 ? 0.1 : 0.3) : total == 1 ? 0.05 : 0.0;
        }

        /** True if a unit holding it needs another unit's support to be safe. */
        public boolean needsSupport() {
            return strongest >= 2 || total >= 2;
        }
    }

    private final Power self;
    private final MapSnapshot map;
    private final int winTarget;
    private final Map<Power, Outlook> outlooks = new LinkedHashMap<>();
    private final Map<String, Exposure> exposures = new LinkedHashMap<>();
    private int ownCentres;
    private double ownDominance;
    private Power leader;
    private Power commonEnemy;
    private Power target;

    /** Reads the game as the beliefs show it. trust says which powers are taken at their word this turn. */
    public StrategicAssessment(Beliefs beliefs, TrustManager trust) {
        this.self = beliefs.getSelf();
        this.map = beliefs.getMap();
        this.winTarget = map.supplyCentreTotal() / 2 + 1;
        this.ownCentres = map.supplyCount(self);
        for (Power power : map.powers()) {
            if (!power.equals(self)) {
                Outlook outlook = new Outlook(power);
                outlook.centres = map.supplyCount(power);
                outlook.units = map.unitsOf(power).size();
                outlook.partner = trust.hasPact(power, beliefs.getTurn()) && trust.getTrust(power) >= TAKEN_AT_ITS_WORD;
                outlooks.put(power, outlook);
            }
        }
        measureDominance();
        measureThreats(beliefs);
        measureExposure();
        chooseTarget(trust);
    }

    // ----- who is winning -----

    private void measureDominance() {
        List<Integer> counts = new ArrayList<>();
        counts.add(ownCentres);
        for (Outlook outlook : outlooks.values()) {
            counts.add(outlook.centres);
        }
        ownDominance = dominance(ownCentres, counts);
        Outlook first = null;
        for (Outlook outlook : outlooks.values()) {
            outlook.dominance = dominance(outlook.centres, counts);
            if (outlook.centres > 0 && (first == null || outlook.centres > first.centres)) {
                first = outlook;
            }
        }
        leader = first != null && first.centres >= ownCentres ? first.power : null;
        // The common enemy is the power furthest ahead, if it is ahead of this one and far enough to worry about.
        commonEnemy = first != null && first.centres >= ownCentres && first.dominance >= RUNAWAY ? first.power : null;
    }

    /**
     * How close a power with this many supply centres is to winning, from 0 to 1: either it
     * holds well over half of what it needs, or it is well ahead of the typical power.
     */
    private double dominance(int centres, List<Integer> all) {
        double half = winTarget / 2.0;
        double byShare = (centres - half) / half;
        List<Integer> sorted = new ArrayList<>(all);
        sorted.sort(null);
        double typical = sorted.get(sorted.size() / 2 - (sorted.size() % 2 == 0 ? 1 : 0));
        double byLead = (centres - typical - 2.0) / 4.0;
        return clamp(Math.max(byShare, byLead));
    }

    // ----- where the danger comes from -----

    private void measureThreats(Beliefs beliefs) {
        Map<String, Integer> distance = distanceToLandOf(self, map);
        MapSnapshot before = beliefs.getPreviousMap();
        Map<String, Integer> distanceBefore = before == null ? null : distanceToLandOf(self, before);
        for (Outlook outlook : outlooks.values()) {
            int pressure = 0;
            for (Unit unit : map.unitsOf(outlook.power)) {
                int away = distance.getOrDefault(unit.getTerritoryId(), 99);
                outlook.adjacent += away <= 1 ? 1 : 0;
                outlook.near += away <= 2 ? 1 : 0;
                pressure += closeness(away);
            }
            if (before != null) {
                int pressureBefore = 0;
                for (Unit unit : before.unitsOf(outlook.power)) {
                    pressureBefore += closeness(distanceBefore.getOrDefault(unit.getTerritoryId(), 99));
                }
                outlook.approaching = Math.max(0, pressure - pressureBefore);
            }
            for (Territory t : map.getTerritories()) {
                if (!t.getIsSupplyCentre() || !outlook.power.equals(owner(t.getId()))) {
                    continue;
                }
                if (bordersUnitOf(self, t.getId())) {
                    outlook.prizes++;
                    outlook.openPrizes += map.unitAt(t.getId()) == null ? 1 : 0;
                }
            }
        }
    }

    /** A unit counts for more the nearer it stands: 3 inside this power's land, 2 next to it, 1 two borders off. */
    private static int closeness(int away) {
        return Math.max(0, 3 - away);
    }

    private void measureExposure() {
        for (Territory t : map.getTerritories()) {
            String id = t.getId();
            if (!self.equals(map.ownerOf(id)) && !(map.unitAt(id) != null && self.equals(map.unitAt(id).getPower()))) {
                continue;
            }
            Exposure exposure = new Exposure(id);
            exposure.centre = t.getIsSupplyCentre();
            Unit standing = map.unitAt(id);
            exposure.garrisoned = standing != null && standing.getPower().equals(self);
            if (standing != null && !standing.getPower().equals(self)) {
                // A foreign unit already stands on it: it is under attack from within.
                count(exposure, standing.getPower());
            }
            for (String neighbour : map.neighbours(id)) {
                Unit unit = map.unitAt(neighbour);
                if (unit == null) {
                    continue;
                }
                if (unit.getPower().equals(self)) {
                    exposure.defenders++;
                } else {
                    count(exposure, unit.getPower());
                }
            }
            exposure.closing = closingOn(id);
            for (Map.Entry<Power, Integer> entry : exposure.attackers.entrySet()) {
                exposure.total += entry.getValue();
                if (entry.getValue() > exposure.strongest) {
                    exposure.strongest = entry.getValue();
                    exposure.strongestPower = entry.getKey();
                }
                Outlook outlook = outlooks.get(entry.getKey());
                if (outlook != null && entry.getValue() > outlook.strike) {
                    outlook.strike = entry.getValue();
                    outlook.strikeAt = id;
                }
            }
            exposures.put(id, exposure);
        }
        for (Outlook outlook : outlooks.values()) {
            // Units next door weigh most, then units nearby, units on the way, and a blow with support.
            outlook.menace = clamp(0.3 * outlook.adjacent + 0.22 * (outlook.near - outlook.adjacent)
                + 0.12 * outlook.approaching + 0.15 * Math.max(0, outlook.strike - 1));
        }
    }

    /** A partner taken at its word is not counted among the attackers. */
    private void count(Exposure exposure, Power power) {
        Outlook outlook = outlooks.get(power);
        if (outlook == null || !outlook.partner) {
            exposure.attackers.merge(power, 1, Integer::sum);
        }
    }

    /** The units exactly two borders from a territory that belong to powers coming closer and not taken at their word. */
    private int closingOn(String id) {
        int closing = 0;
        for (Unit unit : map.getUnits()) {
            Outlook outlook = outlooks.get(unit.getPower());
            String at = unit.getTerritoryId();
            if (outlook == null || outlook.partner || outlook.approaching == 0 || at.equals(id) || map.adjacent(at, id)) {
                continue;
            }
            for (String between : map.neighbours(at)) {
                if (map.adjacent(between, id)) {
                    closing++;
                    break;
                }
            }
        }
        return closing;
    }

    // ----- whom to attack -----

    private void chooseTarget(TrustManager trust) {
        Outlook best = null;
        for (Outlook outlook : outlooks.values()) {
            if (outlook.centres == 0 && outlook.units == 0) {
                continue;
            }
            outlook.appeal = 0.5 * outlook.dominance + 0.3 * (1.0 - trust.getTrust(outlook.power))
                + 0.2 * Math.min(1.0, outlook.prizes / 2.0) + (outlook.openPrizes > 0 ? 0.1 : 0.0)
                + 0.1 * outlook.menace - (outlook.partner ? 0.5 : 0.0);
            if (best == null || outlook.appeal > best.appeal) {
                best = outlook;
            }
        }
        target = best == null || best.partner ? null : best.power;
    }

    // ----- what it found -----

    /** The number of supply centres that wins the game. */
    public int getWinTarget() { return winTarget; }

    /** How this power looks at another, or null for itself or a power not in the game. */
    public Outlook outlook(Power power) {
        return outlooks.get(power);
    }

    public List<Outlook> getOutlooks() {
        return new ArrayList<>(outlooks.values());
    }

    /** How close a power is to winning, from 0 to 1. This power's own dominance is known too. */
    public double dominance(Power power) {
        if (self.equals(power)) {
            return ownDominance;
        }
        Outlook outlook = outlooks.get(power);
        return outlook == null ? 0.0 : outlook.dominance;
    }

    /** How threatening a power is to this one, from 0 to 1. */
    public double menace(Power power) {
        Outlook outlook = outlooks.get(power);
        return outlook == null ? 0.0 : outlook.menace;
    }

    /** The other power with the most supply centres, if it has at least as many as this one. Otherwise null. */
    public Power getLeader() { return leader; }

    /**
     * The power that is running away with the game: ahead of this one, and dominant enough
     * that the rest must stop it together. Null while nobody is.
     */
    public Power getCommonEnemy() { return commonEnemy; }

    /** True if the power is the one the others should stand together against. */
    public boolean isCommonEnemy(Power power) {
        return commonEnemy != null && commonEnemy.equals(power);
    }

    /** The power this one would rather attack, or null if it would rather attack nobody in particular. */
    public Power getTarget() { return target; }

    /**
     * How much more, or less, a territory is worth taking for belonging to this power. Land of
     * a power that is winning is worth more, as is land of the chosen target. And while one
     * power is running away with the game, land of the others is worth less: fighting them
     * only helps the leader.
     */
    public double focusOn(Power owner) {
        if (owner == null || owner.equals(self)) {
            return 1.0;
        }
        double focus = 1.0 + ON_THE_LEADER * dominance(owner) + (owner.equals(target) ? 0.15 : 0.0);
        if (commonEnemy != null && !owner.equals(commonEnemy)) {
            focus *= 1.0 - OFF_THE_OTHERS * dominance(commonEnemy);
        }
        return focus;
    }

    /** How open one of this power's territories is to attack, or null if the territory is not this power's. */
    public Exposure exposure(String territory) {
        return exposures.get(territory);
    }

    /** This power's territories that could be attacked this turn or the next, the most endangered first. */
    public List<Exposure> exposed() {
        List<Exposure> exposed = new ArrayList<>();
        for (Exposure exposure : exposures.values()) {
            if (exposure.total > 0 || exposure.closing > 0) {
                exposed.add(exposure);
            }
        }
        exposed.sort((a, b) -> Double.compare(urgency(b), urgency(a)));
        return exposed;
    }

    private static double urgency(Exposure exposure) {
        double risk = exposure.garrisoned ? Math.max(exposure.riskIfHeld(), 0.3 * exposure.riskIfLeft())
            : exposure.riskIfLeft();
        return risk * (exposure.centre ? 4.0 : 1.0);
    }

    /** The reasoning in words, one finding per line, for the log. */
    public List<String> explain() {
        List<String> lines = new ArrayList<>();
        if (commonEnemy != null) {
            Outlook enemy = outlooks.get(commonEnemy);
            lines.add(commonEnemy.getName() + " is winning with " + enemy.centres + " of the " + winTarget
                + " supply centres it needs: stand with the others against it, and make no deals with it");
        } else if (ownDominance >= RUNAWAY && (leader == null || outlooks.get(leader).centres < ownCentres)) {
            lines.add("I am ahead with " + ownCentres + " of " + winTarget + " supply centres: expect the others to unite");
        } else {
            lines.add("nobody is running away with the game yet");
        }
        Outlook worst = null;
        for (Outlook outlook : outlooks.values()) {
            if (outlook.menace > 0 && (worst == null || outlook.menace > worst.menace)) {
                worst = outlook;
            }
        }
        if (worst != null) {
            lines.add("most dangerous neighbour: " + worst.power.getName() + " (" + worst.adjacent + " unit"
                + (worst.adjacent == 1 ? "" : "s") + " next to my land, " + worst.near + " within two borders"
                + (worst.approaching > 0 ? ", coming closer" : "")
                + (worst.strike >= 2 ? ", could attack " + name(worst.strikeAt) + " with " + worst.strike : "")
                + (worst.partner ? "; we have a pact" : "") + ")");
        } else {
            lines.add("no foreign unit is near my land");
        }
        List<Exposure> exposed = exposed();
        if (!exposed.isEmpty()) {
            Exposure first = exposed.get(0);
            lines.add("most at risk: " + name(first.territory) + (first.centre ? ", a supply centre" : "") + " ("
                + first.total + " unit" + (first.total == 1 ? "" : "s") + " could attack it"
                + (first.closing > 0 ? ", " + first.closing + " more on the way" : "")
                + (first.garrisoned ? ", held with " + first.defenders + " in support" : ", nobody on it") + ")");
        }
        if (target != null) {
            Outlook aim = outlooks.get(target);
            lines.add("target: " + target.getName() + " (" + (target.equals(commonEnemy) ? "it is winning; " : "")
                + aim.prizes + " of its supply centres in reach" + (aim.openPrizes > 0 ? ", " + aim.openPrizes + " undefended" : "")
                + ")");
        } else {
            lines.add("no target: nobody stands out to attack");
        }
        return lines;
    }

    // ----- reading the board -----

    private Power owner(String territory) {
        Unit unit = map.unitAt(territory);
        Power owner = map.ownerOf(territory);
        return owner != null ? owner : unit == null ? null : unit.getPower();
    }

    private boolean bordersUnitOf(Power power, String territory) {
        for (String neighbour : map.neighbours(territory)) {
            Unit unit = map.unitAt(neighbour);
            if (unit != null && unit.getPower().equals(power)) {
                return true;
            }
        }
        return false;
    }

    private String name(String territory) {
        Territory t = territory == null ? null : map.territory(territory);
        return t == null ? String.valueOf(territory) : t.getName();
    }

    /** How many borders every territory is from the nearest territory a power controls or has a unit in. */
    private static Map<String, Integer> distanceToLandOf(Power power, MapSnapshot board) {
        Map<String, Integer> distance = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>();
        for (Territory t : board.getTerritories()) {
            Unit unit = board.unitAt(t.getId());
            if (power.equals(board.ownerOf(t.getId())) || (unit != null && power.equals(unit.getPower()))) {
                distance.put(t.getId(), 0);
                queue.add(t.getId());
            }
        }
        while (!queue.isEmpty()) {
            String at = queue.poll();
            for (String next : board.neighbours(at)) {
                if (!distance.containsKey(next)) {
                    distance.put(next, distance.get(at) + 1);
                    queue.add(next);
                }
            }
        }
        return distance;
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
