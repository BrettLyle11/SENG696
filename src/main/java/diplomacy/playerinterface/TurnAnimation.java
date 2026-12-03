package diplomacy.playerinterface;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderResult;
import diplomacy.model.OrderType;
import diplomacy.model.Outcome;
import diplomacy.model.Power;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import diplomacy.model.UnitChange;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The playback of one turn on the map: what happened between the board the orders were given
 * on and the board they led to, as the human sees it when the Game Master publishes the turn.
 *
 * <p>It runs in four acts, and an act with nothing to show is left out:
 * <ol>
 * <li><b>Rally.</b> Every support goes out as a shield, from the unit that gives it to the unit
 *     it backs. A support that did not count breaks where it stands.
 * <li><b>March.</b> All the moves are made at once. A unit that gets in slides to its new
 *     territory, carrying its shields. A unit that is stopped runs into whatever stopped it
 *     and bounces back to where it came from.
 * <li><b>Aftermath.</b> A unit that lost its territory is knocked off the board, the shields
 *     are put away, and land that changed hands takes its new colour.
 * <li><b>Muster.</b> On a turn when the armies are adjusted, new units appear and disbanded
 *     ones leave.
 * </ol>
 *
 * <p>This class only works out where everything is at a given moment. BoardPanel draws it.
 */
final class TurnAnimation {
    /** How long each act lasts, in seconds. The board is shown as it was for a moment before the first. */
    static final double LEAD = 0.25;
    static final double RALLY = 0.8;
    static final double MARCH = 1.1;
    static final double AFTERMATH = 0.6;
    static final double MUSTER = 0.8;
    /** How far through the march a stopped unit hits what stopped it. */
    static final double IMPACT = 0.5;
    /** How long the flash of a clash lasts, in seconds. */
    private static final double FLASH = 0.35;
    /**
     * Where a unit carries its shields, in token radii from its middle: at its lower right,
     * its lower left, below it, then at its upper right and upper left.
     */
    private static final double[][] SLOTS = {{0.82, 0.62}, {-0.82, 0.62}, {0, 1.05}, {0.95, -0.5}, {-0.95, -0.5}};

    /** What a stopped unit ran into. */
    enum Clash {
        /** The unit it attacked was attacking it: they meet halfway. */
        HEAD_ON,
        /** A unit that stayed in the territory. */
        OCCUPIED,
        /** Nobody was standing there: it met another unit moving in. */
        CONTESTED
    }

    /** One unit and what the turn did to it. */
    static final class Piece {
        final Power power;
        /** Where the unit stood when the orders were given. For a new unit, where it appears. */
        final String from;
        /** Where it was ordered to move, or null if it was not ordered to move. */
        String to;
        /** It was ordered to move and got in. */
        boolean moved;
        /** It was ordered to move and was stopped. */
        boolean stopped;
        Clash clash = Clash.CONTESTED;
        /** It lost its territory and is off the board. */
        boolean destroyed;
        /** Where the unit that took its territory came from, if that is known. */
        String struckFrom;
        /** It was disbanded when the armies were adjusted. */
        boolean disbanded;
        /** It was added when the armies were adjusted. */
        boolean recruited;

        Piece(Power power, String from) {
            this.power = power;
            this.from = from;
        }

        /** The territory the unit is in once the moves have been made. */
        String endsAt() {
            return moved ? to : from;
        }
    }

    /** One support: the shield a unit sends to the unit it backs. */
    static final class Shield {
        final Piece bearer;
        final Piece backs;
        /** False for a support that added no strength: it was cut, or the unit it backed did something else. */
        final boolean counted;
        /** Which of the places round the backed unit this shield takes. */
        int slot;

        Shield(Piece bearer, Piece backs, boolean counted) {
            this.bearer = bearer;
            this.backs = backs;
            this.counted = counted;
        }
    }

    /** Where something is drawn at one moment, how large and how solid. */
    static final class Pose {
        double x;
        double y;
        double scale = 1;
        double alpha = 1;
        /** For a shield: it has broken. */
        boolean broken;

        Pose(double x, double y) {
            this.x = x;
            this.y = y;
        }
    }

    final MapSnapshot before;
    final MapSnapshot after;
    final List<Piece> pieces = new ArrayList<>();
    final List<Shield> shields = new ArrayList<>();
    // When each act ends, in seconds from the start.
    private final double rallyEnd;
    private final double marchEnd;
    private final double aftermathEnd;
    private final double end;
    private final boolean empty;

    /**
     * @param before the board the orders were given on
     * @param after the board the Game Master published
     * @param results what became of every order, and the units added and removed
     */
    static TurnAnimation of(MapSnapshot before, MapSnapshot after, TurnResult results) {
        return new TurnAnimation(before, after, results);
    }

    private TurnAnimation(MapSnapshot before, MapSnapshot after, TurnResult results) {
        this.before = before;
        this.after = after;
        Map<String, Piece> standing = new LinkedHashMap<>();
        for (Unit unit : before.getUnits()) {
            standing.put(unit.getTerritoryId(), new Piece(unit.getPower(), unit.getTerritoryId()));
        }
        Map<String, Order> orders = new HashMap<>();
        for (OrderResult result : results.getResults()) {
            Order order = result.getOrder();
            Piece piece = standing.get(order.getUnitTerritoryId());
            if (piece == null) {
                continue;
            }
            orders.put(piece.from, order);
            piece.destroyed = result.getOutcome() == Outcome.DISLODGED;
            if (order.getType() == OrderType.MOVE && order.getTargetTerritoryId() != null) {
                piece.to = order.getTargetTerritoryId();
                piece.moved = result.getOutcome() == Outcome.SUCCESS;
                piece.stopped = !piece.moved;
            }
        }
        for (Piece piece : standing.values()) {
            Piece there = piece.to == null ? null : standing.get(piece.to);
            if (piece.stopped && there != null) {
                piece.clash = piece.from.equals(there.to) ? Clash.HEAD_ON : there.moved ? Clash.CONTESTED : Clash.OCCUPIED;
            }
            if (piece.moved && there != null && there.destroyed) {
                there.struckFrom = piece.from;
            }
        }
        Map<String, Integer> carried = new HashMap<>();
        for (OrderResult result : results.getResults()) {
            Order order = result.getOrder();
            Piece bearer = standing.get(order.getUnitTerritoryId());
            Piece backs = order.getSupportedTerritoryId() == null ? null : standing.get(order.getSupportedTerritoryId());
            if (order.getType() != OrderType.SUPPORT || bearer == null || backs == null) {
                continue;
            }
            // The outcome of a destroyed unit's order says only that it was destroyed.
            boolean counted = result.getOutcome() == Outcome.SUCCESS
                || (result.getOutcome() == Outcome.DISLODGED && counted(order, orders, before));
            Shield shield = new Shield(bearer, backs, counted);
            if (counted) {
                shield.slot = carried.merge(backs.from, 1, Integer::sum) - 1;
            }
            shields.add(shield);
        }
        pieces.addAll(standing.values());
        for (UnitChange change : results.getUnitChanges()) {
            String at = change.getTerritoryId();
            if (change.getAdded()) {
                Unit unit = after.unitAt(at);
                if (unit != null) {
                    Piece recruit = new Piece(unit.getPower(), at);
                    recruit.recruited = true;
                    pieces.add(recruit);
                }
            } else {
                for (Piece piece : standing.values()) {
                    if (!piece.destroyed && at.equals(piece.endsAt())) {
                        piece.disbanded = true;
                    }
                }
            }
        }

        boolean rally = !shields.isEmpty();
        boolean march = false;
        boolean losses = false;
        boolean muster = false;
        for (Piece piece : pieces) {
            march |= piece.to != null;
            losses |= piece.destroyed;
            muster |= piece.recruited || piece.disbanded;
        }
        empty = !(rally || march || losses || muster);
        rallyEnd = (empty ? 0 : LEAD) + (rally ? RALLY : 0);
        marchEnd = rallyEnd + (march ? MARCH : 0);
        aftermathEnd = marchEnd + (rally || march || losses ? AFTERMATH : 0);
        end = aftermathEnd + (muster ? MUSTER : 0);
    }

    /**
     * Whether the support of a unit that was destroyed counted all the same, by Section 7: the
     * supported unit did what was supported, and nobody but the unit the support was aimed at
     * attacked the supporter.
     */
    private static boolean counted(Order support, Map<String, Order> orders, MapSnapshot before) {
        Order backed = orders.get(support.getSupportedTerritoryId());
        if (backed == null) {
            return false;
        }
        boolean matches = support.supportsHold() ? backed.getType() != OrderType.MOVE
            : backed.getType() == OrderType.MOVE && support.getTargetTerritoryId().equals(backed.getTargetTerritoryId());
        String supporter = support.getUnitTerritoryId();
        String aimedAt = support.supportsHold() ? support.getSupportedTerritoryId() : support.getTargetTerritoryId();
        Unit own = before.unitAt(supporter);
        for (Order attack : orders.values()) {
            Unit attacker = before.unitAt(attack.getUnitTerritoryId());
            if (attack.getType() == OrderType.MOVE && supporter.equals(attack.getTargetTerritoryId())
                    && !attack.getUnitTerritoryId().equals(aimedAt) && attacker != null && own != null
                    && !attacker.getPower().equals(own.getPower())) {
                return false;
            }
        }
        return matches;
    }

    /**
     * Works out what a turn did from the boards on either side of it. The Game Master does not
     * publish the results of the turn that ends the game, only the final board, so for that turn
     * this is all there is to go on: a unit that is gone and a unit of the same power that has
     * turned up next door are taken to be one unit that moved. Moves that were stopped and
     * supports leave no trace on the board, so they are not shown.
     */
    static TurnResult infer(MapSnapshot before, MapSnapshot after) {
        List<OrderResult> results = new ArrayList<>();
        List<UnitChange> changes = new ArrayList<>();
        List<Unit> left = new ArrayList<>();
        for (Unit unit : before.getUnits()) {
            Unit now = after.unitAt(unit.getTerritoryId());
            if (now != null && now.getPower().equals(unit.getPower())) {
                results.add(new OrderResult(Order.hold(unit.getTerritoryId()), Outcome.SUCCESS));
            } else {
                left.add(unit);
            }
        }
        Set<String> arrivals = new LinkedHashSet<>();
        for (Unit unit : after.getUnits()) {
            Unit was = before.unitAt(unit.getTerritoryId());
            if (was == null || !was.getPower().equals(unit.getPower())) {
                arrivals.add(unit.getTerritoryId());
            }
        }
        // Pair each unit that left with an arrival of its power next door, so that as many as possible are paired.
        Map<String, Unit> arrived = new LinkedHashMap<>();
        for (Unit unit : left) {
            pair(unit, before, after, arrivals, arrived, new HashSet<>());
        }
        Set<String> paired = new HashSet<>();
        for (Map.Entry<String, Unit> move : arrived.entrySet()) {
            paired.add(move.getValue().getTerritoryId());
            results.add(new OrderResult(Order.move(move.getValue().getTerritoryId(), move.getKey()), Outcome.SUCCESS));
        }
        for (Unit unit : left) {
            String at = unit.getTerritoryId();
            if (paired.contains(at)) {
                continue;
            }
            // Another power's unit stands there now: it was beaten. Nobody does: it was disbanded.
            boolean beaten = after.unitAt(at) != null;
            results.add(new OrderResult(Order.hold(at), beaten ? Outcome.DISLODGED : Outcome.SUCCESS));
            if (!beaten) {
                changes.add(new UnitChange(at, false));
            }
        }
        for (String at : arrivals) {
            if (!arrived.containsKey(at)) {
                changes.add(new UnitChange(at, true));
            }
        }
        return new TurnResult(after.getTurn(), results, changes);
    }

    /** Finds an arrival for a unit that left, moving a unit already paired to another arrival if that frees one. */
    private static boolean pair(Unit unit, MapSnapshot before, MapSnapshot after, Set<String> arrivals,
                                Map<String, Unit> arrived, Set<String> tried) {
        for (String next : before.neighbours(unit.getTerritoryId())) {
            if (!arrivals.contains(next) || !after.unitAt(next).getPower().equals(unit.getPower()) || !tried.add(next)) {
                continue;
            }
            Unit other = arrived.get(next);
            if (other == null || pair(other, before, after, arrivals, arrived, tried)) {
                arrived.put(next, unit);
                return true;
            }
        }
        return false;
    }

    // ----- the film -----

    /** True if the turn changed nothing that can be shown: every unit held. */
    boolean isEmpty() {
        return empty;
    }

    /** How long the playback lasts, in seconds. */
    double length() {
        return end;
    }

    /** The moments the acts end at, for whoever wants a picture of one: rally, march, aftermath, muster. */
    double[] acts() {
        return new double[] {rallyEnd, marchEnd, aftermathEnd, end};
    }

    /**
     * Where a unit is at a moment, or null if it is not on the board then.
     *
     * @param t seconds from the start of the playback
     * @param places where each territory's unit is drawn
     * @param token the radius of a unit's token
     */
    Pose pose(Piece piece, double t, Function<String, double[]> places, double token) {
        double[] home = places.apply(piece.from);
        if (home == null) {
            return null;
        }
        Pose pose = new Pose(home[0], home[1]);
        if (piece.recruited) {
            double v = share(t, aftermathEnd, end);
            if (v <= 0) {
                return null;
            }
            pose.scale = overshoot(v);
            pose.alpha = Math.min(1, v * 4);
            return pose;
        }
        double[] target = piece.to == null ? null : places.apply(piece.to);
        if (target != null) {
            double u = share(t, rallyEnd, marchEnd);
            double along = piece.moved ? glide(u) : reach(piece, home, target, token) * charge(u);
            pose.x += (target[0] - home[0]) * along;
            pose.y += (target[1] - home[1]) * along;
        }
        if (piece.destroyed) {
            double v = share(t, struckAt(piece, places, token), aftermathEnd);
            if (v >= 1) {
                return null;
            }
            double[] struck = piece.struckFrom == null ? null : places.apply(piece.struckFrom);
            if (struck != null) {
                // Shoved on in the direction the blow came from.
                double length = Math.max(1e-6, Math.hypot(home[0] - struck[0], home[1] - struck[1]));
                double shove = settle(v) * token * 2.4;
                pose.x += (home[0] - struck[0]) / length * shove;
                pose.y += (home[1] - struck[1]) / length * shove;
            }
            pose.alpha = 1 - v;
            pose.scale = 1 - 0.45 * v;
        } else if (piece.disbanded) {
            double v = share(t, aftermathEnd, end);
            if (v >= 1) {
                return null;
            }
            pose.alpha = 1 - v;
            pose.scale = 1 - 0.6 * v;
        }
        return pose;
    }

    /** Where a shield is at a moment, or null if it is not shown then. */
    Pose pose(Shield shield, double t, Function<String, double[]> places, double token) {
        double[] from = places.apply(shield.bearer.from);
        double r = share(t, LEAD, rallyEnd);
        if (from == null || r <= 0) {
            return null;
        }
        if (!shield.counted) {
            // It is raised, breaks, and drops where the unit stands.
            if (r >= 1) {
                return null;
            }
            Pose pose = new Pose(from[0] + token * SLOTS[0][0], from[1] + token * SLOTS[0][1]);
            pose.scale = overshoot(Math.min(1, r / 0.25));
            pose.broken = r > 0.4;
            if (r > 0.4 && r < 0.55) {
                pose.x += Math.sin((r - 0.4) * 84) * token * 0.14;
            } else if (r >= 0.55) {
                double v = (r - 0.55) / 0.45;
                pose.y += v * v * token * 1.3;
                pose.alpha = 1 - v;
            }
            return pose;
        }
        Pose backed = pose(shield.backs, t, places, token);
        double put = 1 - share(t, marchEnd, marchEnd + (aftermathEnd - marchEnd) * 0.7);
        if (backed == null || put <= 0) {
            return null;
        }
        // Beyond the fifth, shields go round again a little further out.
        double[] slot = SLOTS[shield.slot % SLOTS.length];
        double ring = (1 + 0.45 * (shield.slot / SLOTS.length)) * token * backed.scale;
        double fly = glide(Math.max(0, (r - 0.2) / 0.8));
        // It is raised beside the unit that gives it, and flies to its place beside the unit it backs.
        double startX = from[0] + token * SLOTS[0][0];
        double startY = from[1] + token * SLOTS[0][1];
        Pose pose = new Pose(startX + (backed.x + slot[0] * ring - startX) * fly,
            startY + (backed.y + slot[1] * ring - startY) * fly);
        pose.scale = overshoot(Math.min(1, r / 0.25));
        pose.alpha = backed.alpha * put;
        return pose;
    }

    /**
     * The clashes flashing at a moment. Each is given as x, y and how far through its flash it
     * is, from 0 to 1: one where every stopped unit hit what stopped it, and one on every unit
     * that lost its territory.
     */
    List<double[]> flashes(double t, Function<String, double[]> places, double token) {
        List<double[]> flashes = new ArrayList<>();
        for (Piece piece : pieces) {
            double[] home = places.apply(piece.from);
            double[] target = piece.to == null ? null : places.apply(piece.to);
            if (piece.stopped && home != null && target != null) {
                double age = (t - (rallyEnd + (marchEnd - rallyEnd) * IMPACT)) / FLASH;
                if (age >= 0 && age < 1) {
                    // At the front of the unit's token, where it touches what it ran into.
                    double length = Math.max(1e-6, Math.hypot(target[0] - home[0], target[1] - home[1]));
                    double along = reach(piece, home, target, token) + token / length;
                    flashes.add(new double[] {home[0] + (target[0] - home[0]) * along,
                        home[1] + (target[1] - home[1]) * along, age});
                }
            }
            if (piece.destroyed && home != null) {
                double age = (t - struckAt(piece, places, token)) / FLASH;
                if (age >= 0 && age < 1) {
                    flashes.add(new double[] {home[0], home[1], age});
                }
            }
        }
        return flashes;
    }

    /** How far the land has gone from its old owners' colours to its new owners', from 0 to 1. */
    double landShift(double t) {
        return glide(share(t, marchEnd - (marchEnd - rallyEnd) * 0.2, aftermathEnd));
    }

    /** How far through the muster the playback is, from 0 to 1. */
    double muster(double t) {
        return share(t, aftermathEnd, end);
    }

    /** How far towards its target a stopped unit gets, as a share of the way: until its token touches what stops it. */
    private static double reach(Piece piece, double[] home, double[] target, double token) {
        double length = Math.max(1e-6, Math.hypot(target[0] - home[0], target[1] - home[1]));
        double stop;
        if (piece.clash == Clash.HEAD_ON) {
            stop = length / 2 - token * 1.02;
        } else if (piece.clash == Clash.OCCUPIED) {
            stop = length - token * 2.05;
        } else {
            stop = length - token * 1.05;
        }
        return Math.max(0.2, Math.min(1, stop / length));
    }

    /**
     * The moment a unit that lost its territory is struck: when the token of the unit taking
     * the territory reaches its own. A unit that was itself stopped is home again by then.
     */
    private double struckAt(Piece piece, Function<String, double[]> places, double token) {
        double u = 0.62;
        double[] home = places.apply(piece.from);
        double[] struck = piece.struckFrom == null ? null : places.apply(piece.struckFrom);
        if (home != null && struck != null) {
            double length = Math.max(1e-6, Math.hypot(home[0] - struck[0], home[1] - struck[1]));
            double touching = Math.max(0, Math.min(1, 1 - 2 * token / length));
            // The moment the glide of the attacking unit has covered that share of the way.
            u = touching >= 0.5 ? 1 - Math.sqrt((1 - touching) / 2) : Math.sqrt(touching / 2);
        }
        if (piece.stopped) {
            u = Math.max(u, IMPACT + (1 - IMPACT) * 0.4);
        }
        return rallyEnd + (marchEnd - rallyEnd) * u;
    }

    // ----- how things move -----

    /** How far through a stretch of time a moment is, from 0 to 1. */
    private static double share(double t, double from, double to) {
        if (to <= from) {
            return t >= to ? 1 : 0;
        }
        return Math.max(0, Math.min(1, (t - from) / (to - from)));
    }

    /** Sets off gently and comes to rest gently. */
    private static double glide(double u) {
        return u < 0.5 ? 2 * u * u : 1 - 2 * (1 - u) * (1 - u);
    }

    /** Starts fast and comes to rest gently. */
    private static double settle(double u) {
        return 1 - (1 - u) * (1 - u);
    }

    /** Grows a little past full size and comes back to it. */
    private static double overshoot(double u) {
        double back = 1.70158;
        double v = u - 1;
        return 1 + (back + 1) * v * v * v + back * v * v;
    }

    /**
     * A stopped unit's way out and back, as a share of how far it gets: it charges, picking up
     * speed, hits at IMPACT, and is thrown back to where it started, where it bounces to rest.
     */
    static double charge(double u) {
        if (u <= IMPACT) {
            double v = u / IMPACT;
            return v * v;
        }
        return 1 - bounce((u - IMPACT) / (1 - IMPACT));
    }

    /** The fall of a dropped ball: down to 1, then three bounces off it, each smaller than the last. */
    private static double bounce(double v) {
        double n = 7.5625;
        double d = 2.75;
        if (v < 1 / d) {
            return n * v * v;
        } else if (v < 2 / d) {
            v -= 1.5 / d;
            return n * v * v + 0.75;
        } else if (v < 2.5 / d) {
            v -= 2.25 / d;
            return n * v * v + 0.9375;
        }
        v -= 2.625 / d;
        return n * v * v + 0.984375;
    }
}
