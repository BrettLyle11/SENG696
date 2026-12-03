package diplomacy.aiplayer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import diplomacy.gamemaster.Adjudicator;
import diplomacy.gamemaster.GameSetup;
import diplomacy.gamemaster.MapModel;
import diplomacy.gamemaster.UnitAdjuster;
import diplomacy.model.GameConfig;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderType;
import diplomacy.model.PersonalityAssignment;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.SupportRequest;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import diplomacy.nationpower.OrderValidator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The AI Player's planning, played out without any messaging: six planners give orders, the
 * adjudicator resolves them, turn after turn.
 */
class OrderPlannerTest {
    private static final PersonalityProfile[] PROFILES = {
        new PersonalityProfile("Diplomat", 0.3, 0.9, 0.15, 0.3),
        new PersonalityProfile("Warmonger", 0.9, 0.35, 0.5, 0.8),
        new PersonalityProfile("Opportunist", 0.6, 0.2, 0.2, 0.6),
        new PersonalityProfile("Guardian", 0.15, 0.8, 0.15, 0.1),
        new PersonalityProfile("Loyalist", 0.5, 0.98, 0.25, 0.4),
        new PersonalityProfile("Gambler", 0.7, 0.5, 0.3, 0.95),
    };

    /** One power's private state, as an AIPlayerAgent holds it. */
    private static final class Mind {
        final Power power;
        final GameStateTracker tracker = new GameStateTracker();
        final TrustManager trust = new TrustManager();
        final OrderPlanner planner;

        Mind(Power power, PersonalityProfile profile) {
            this.power = power;
            this.planner = new OrderPlanner(profile);
            tracker.setSelf(power);
            trust.setSelf(power);
        }

        List<Order> plan(int turn, MapSnapshot board) {
            tracker.onPhaseStart(Phase.ORDER, turn, board);
            List<Commitment> commitments = trust.getActiveCommitments(turn);
            planner.assess(tracker.getBeliefs(), trust, commitments);
            if (!commitments.isEmpty()) {
                planner.weighPromises(commitments);
                planner.assess(tracker.getBeliefs(), trust, commitments);
            }
            return planner.generateOrders();
        }
    }

    private static MapModel board(long seed) {
        List<PersonalityAssignment> assignments = new ArrayList<>();
        for (String name : Powers.names()) {
            if (!name.equals("Avaria")) {
                assignments.add(new PersonalityAssignment(name, "Diplomat"));
            }
        }
        return new GameSetup(new Random(seed)).createBoard(new GameConfig(6, "Avaria", assignments, 30));
    }

    private static Map<Power, Mind> minds(MapModel board) {
        Map<Power, Mind> minds = new LinkedHashMap<>();
        int next = 0;
        for (Power power : board.powers()) {
            minds.put(power, new Mind(power, PROFILES[next++ % PROFILES.length]));
        }
        return minds;
    }

    /** Plays a game of AI Players only and returns the supply centre count of every power after each turn. */
    private static List<int[]> play(long seed, int turns, boolean print) {
        MapModel board = board(seed);
        Map<Power, Mind> minds = minds(board);
        OrderValidator validator = new OrderValidator();
        UnitAdjuster adjuster = new UnitAdjuster();
        List<int[]> history = new ArrayList<>();
        for (int turn = 1; turn <= turns; turn++) {
            MapSnapshot snapshot = board.snapshot();
            Adjudicator adjudicator = new Adjudicator();
            for (Mind mind : minds.values()) {
                List<Order> orders = mind.plan(turn, snapshot);
                List<String> problems = validator.validate(mind.power, orders, snapshot);
                assertTrue(problems.isEmpty(), "seed " + seed + " turn " + turn + " " + mind.power + ": " + problems);
                assertEquals(snapshot.unitsOf(mind.power).size(), orders.size(), "one order per unit");
                adjudicator.onOrders(mind.power, orders);
            }
            TurnResult result = adjudicator.adjudicate(board);
            if (UnitAdjuster.isDue(turn)) {
                adjuster.adjust(turn, board, result);
            }
            MapSnapshot after = board.snapshot();
            for (Mind mind : minds.values()) {
                mind.tracker.onTurnResult(turn, after, result);
            }
            int[] centres = new int[board.powers().size()];
            for (int i = 0; i < centres.length; i++) {
                centres[i] = board.supplyCount(board.powers().get(i));
            }
            history.add(centres);
            if (print) {
                StringBuilder line = new StringBuilder(String.format("seed %d turn %2d:", seed, turn));
                for (int i = 0; i < centres.length; i++) {
                    Power power = board.powers().get(i);
                    line.append(String.format("  %s %d/%d", power.getName().substring(0, 3), centres[i],
                        board.unitsOf(power).size()));
                }
                System.out.println(line);
            }
        }
        return history;
    }

    @Test
    void everyOrderListIsLegalAndComplete() {
        for (long seed = 0; seed < 40; seed++) {
            play(seed, 30, false);
        }
    }

    @Test
    void planningIsDeterministic() {
        List<int[]> first = play(11, 15, false);
        List<int[]> second = play(11, 15, false);
        for (int turn = 0; turn < first.size(); turn++) {
            assertEquals(java.util.Arrays.toString(first.get(turn)), java.util.Arrays.toString(second.get(turn)));
        }
    }

    @Test
    void theNeutralSupplyCentresAreTakenEarly() {
        int claimed = 0;
        int games = 20;
        for (long seed = 100; seed < 100 + games; seed++) {
            List<int[]> history = play(seed, 6, false);
            int owned = 0;
            for (int centres : history.get(history.size() - 1)) {
                owned += centres;
            }
            claimed += owned;
        }
        // 12 home centres plus 9 neutral ones: by turn 6 nearly all should have an owner.
        assertTrue(claimed >= games * 19, "only " + claimed + " of " + games * 21 + " supply centres owned by turn 6");
    }

    @Test
    void gamesDoNotStallOnceTheNeutralCentresAreGone() {
        int gamesWithConquest = 0;
        int games = 20;
        for (long seed = 200; seed < 200 + games; seed++) {
            List<int[]> history = play(seed, 30, seed < 203);
            int[] early = history.get(8);
            int[] late = history.get(history.size() - 1);
            boolean changed = false;
            for (int i = 0; i < early.length; i++) {
                changed |= early[i] != late[i];
            }
            gamesWithConquest += changed ? 1 : 0;
        }
        assertTrue(gamesWithConquest >= games * 3 / 4, "supply centres changed hands after turn 9 in only "
            + gamesWithConquest + " of " + games + " games");
    }

    @Test
    void aKeptPactKeepsUnitsOutOfThePartnersTerritory() {
        MapModel board = board(5);
        MapSnapshot snapshot = board.snapshot();
        Power self = board.powers().get(0);
        // A completely loyal personality, with a pact with every other power, must not attack anyone.
        Mind mind = new Mind(self, new PersonalityProfile("Loyalist", 0.5, 1.0, 0.2, 0.9));
        for (int turn = 1; turn <= 12; turn++) {
            for (Power other : board.powers()) {
                if (!other.equals(self)) {
                    mind.trust.addCommitment(other, Kind.NON_AGGRESSION, null, turn, true);
                }
            }
            List<Order> orders = mind.plan(turn, snapshot);
            for (Order order : orders) {
                if (order.getType() == OrderType.MOVE) {
                    Power owner = snapshot.ownerOf(order.getTargetTerritoryId());
                    Unit there = snapshot.unitAt(order.getTargetTerritoryId());
                    assertTrue(owner == null || owner.equals(self), "moved into " + owner + "'s territory");
                    assertTrue(there == null || there.getPower().equals(self), "moved onto " + there);
                }
            }
            Adjudicator adjudicator = new Adjudicator();
            adjudicator.onOrders(self, orders);
            adjudicator.adjudicate(board);
            snapshot = board.snapshot();
        }
    }

    @Test
    void aDisloyalPowerBreaksAPactWhenASupplyCentreLiesOpen() {
        PersonalityProfile loyal = new PersonalityProfile("Loyalist", 0.5, 0.98, 0.25, 0.4);
        PersonalityProfile disloyal = new PersonalityProfile("Opportunist", 0.6, 0.2, 0.2, 0.6);
        Commitment pact = new TrustManager().addCommitment(Boards.OTHER, Kind.NON_AGGRESSION, null, 1, true);
        // Taking an open supply centre is worth about ten to the planner.
        assertTrue(loyal.breachCost(pact, 0.5) > 12.0, "a loyal power does not sell a pact for one supply centre");
        assertTrue(disloyal.breachCost(pact, 0.5) < 6.0, "a disloyal power does");
        assertTrue(loyal.breachCost(pact, 0.9) > loyal.breachCost(pact, 0.1), "trust makes a promise dearer");
    }

    /** A stand-in partner for tests that need one. */
    private static final class Boards {
        static final Power OTHER = new Power("Brennmark", "blue", false);
    }

    @Test
    void aPromisedSupportIsGivenWhenThePromiseIsKept() {
        MapModel board = board(5);
        MapSnapshot snapshot = board.snapshot();
        Power self = board.powers().get(0);
        Power partner = board.powers().get(1);
        // Put one of the partner's units where it can move into a territory that one of ours
        // borders, and promise to support that move. Our unit need not stand next to the partner's.
        Unit mine = snapshot.unitsOf(self).get(0);
        String beside = null;
        String target = null;
        for (String into : snapshot.neighbours(mine.getTerritoryId())) {
            if (target == null && snapshot.unitAt(into) == null && snapshot.ownerOf(into) == null) {
                for (String from : snapshot.neighbours(into)) {
                    if (!from.equals(mine.getTerritoryId()) && snapshot.unitAt(from) == null) {
                        beside = from;
                        target = into;
                        break;
                    }
                }
            }
        }
        assertFalse(beside == null, "the test board has no room for the partner's unit");
        board.placeUnit(partner, beside);
        snapshot = board.snapshot();

        Mind mind = new Mind(self, new PersonalityProfile("Loyalist", 0.5, 1.0, 0.2, 0.4));
        mind.trust.addCommitment(partner, Kind.SUPPORT, new SupportRequest(beside, target, 1), 1, false);
        List<Order> orders = mind.plan(1, snapshot);

        boolean supported = false;
        for (Order order : orders) {
            supported |= new SupportRequest(beside, target, 1).isMetBy(order);
        }
        assertTrue(supported, "the promised support is missing from " + orders);
    }
}
