package diplomacy.aiplayer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Ownership;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Proposal;
import diplomacy.model.SupportRequest;
import diplomacy.model.Territory;
import diplomacy.model.Unit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * How an AI Player reads the game: who is winning, where it could be attacked from, whom to
 * attack, and what that does to the deals it seeks and accepts.
 */
class StrategicAssessmentTest {
    private static final Power RED = new Power("Avaria", "red", false);
    private static final Power BLUE = new Power("Brennmark", "blue", false);
    private static final Power GOLD = new Power("Castellane", "gold", false);
    private static final Power GREEN = new Power("Estovia", "green", false);

    private static final PersonalityProfile DIPLOMAT = new PersonalityProfile("Diplomat", 0.3, 0.9, 0.15, 0.3);
    private static final PersonalityProfile WARMONGER = new PersonalityProfile("Warmonger", 0.9, 0.35, 0.5, 0.8);

    /** A small board put together by hand. */
    static final class Board {
        private final Map<String, TreeSet<String>> borders = new LinkedHashMap<>();
        private final List<String> centres = new ArrayList<>();
        private final List<Unit> units = new ArrayList<>();
        private final List<Ownership> owners = new ArrayList<>();

        /** Borders such as "a-b". */
        Board borders(String... pairs) {
            for (String pair : pairs) {
                String[] ends = pair.split("-");
                borders.computeIfAbsent(ends[0], k -> new TreeSet<>()).add(ends[1]);
                borders.computeIfAbsent(ends[1], k -> new TreeSet<>()).add(ends[0]);
            }
            return this;
        }

        /** A power's supply centres, or neutral ones if the power is null. They border nothing unless borders() says so. */
        Board centres(Power power, String... ids) {
            for (String id : ids) {
                borders.computeIfAbsent(id, k -> new TreeSet<>());
                centres.add(id);
                if (power != null) {
                    owners.add(new Ownership(id, power));
                }
            }
            return this;
        }

        Board unit(Power power, String id) {
            borders.computeIfAbsent(id, k -> new TreeSet<>());
            units.add(new Unit(power, id));
            return this;
        }

        MapSnapshot at(int turn) {
            List<Territory> territories = new ArrayList<>();
            for (Map.Entry<String, TreeSet<String>> entry : borders.entrySet()) {
                territories.add(new Territory(entry.getKey(), entry.getKey().toUpperCase(),
                    centres.contains(entry.getKey()), new ArrayList<>(entry.getValue())));
            }
            return new MapSnapshot(turn, territories, new ArrayList<>(units), new ArrayList<>(owners));
        }
    }

    private static Beliefs beliefs(Power self, MapSnapshot map, MapSnapshot before) {
        Beliefs beliefs = new Beliefs();
        beliefs.setSelf(self);
        beliefs.setMap(map);
        beliefs.setPreviousMap(before);
        beliefs.setPhase(Phase.NEGOTIATION);
        beliefs.setTurn(5);
        return beliefs;
    }

    private static TrustManager trust(Power self) {
        TrustManager trust = new TrustManager();
        trust.setSelf(self);
        return trust;
    }

    /** Twelve supply centres, so seven win: Blue has five, Red and Gold two each, Green one. */
    private static Board unevenBoard() {
        return new Board()
            .centres(RED, "r1", "r2").centres(BLUE, "b1", "b2", "b3", "b4", "b5")
            .centres(GOLD, "g1", "g2").centres(GREEN, "e1")
            .borders("n1-n2").centres(null, "n1", "n2")
            .unit(RED, "r1").unit(BLUE, "b1").unit(BLUE, "b2").unit(GOLD, "g1").unit(GREEN, "e1")
            .borders("r1-r2", "r2-x", "x-b1", "b1-b2", "b2-b3", "b3-b4", "b4-b5", "r1-g1", "g1-g2", "g2-e1");
    }

    // ----- who is winning -----

    @Test
    void aPowerWellAheadIsTheCommonEnemyOfTheRest() {
        MapSnapshot map = unevenBoard().at(4);
        StrategicAssessment view = new StrategicAssessment(beliefs(RED, map, null), trust(RED));

        assertEquals(7, view.getWinTarget());
        assertEquals(BLUE, view.getLeader());
        assertEquals(BLUE, view.getCommonEnemy());
        assertTrue(view.isCommonEnemy(BLUE));
        assertTrue(view.dominance(BLUE) > 0.4, "five of the seven it needs: " + view.dominance(BLUE));
        assertEquals(0.0, view.dominance(GOLD), 1e-9);
        assertEquals(BLUE, view.getTarget(), "the power that is winning is the one to attack");
        assertTrue(view.focusOn(BLUE) > 1.4, "its land is worth more to take");
        assertTrue(view.focusOn(GOLD) < 1.0, "and fighting the others is worth less while it is ahead");
        assertTrue(view.explain().get(0).contains("Brennmark is winning with 5 of the 7"), view.explain().toString());
    }

    @Test
    void thePowerThatIsAheadHasNoCommonEnemyItself() {
        MapSnapshot map = unevenBoard().at(4);
        StrategicAssessment view = new StrategicAssessment(beliefs(BLUE, map, null), trust(BLUE));

        assertNull(view.getCommonEnemy());
        assertTrue(view.dominance(BLUE) > StrategicAssessment.RUNAWAY);
        assertEquals(1.0, view.focusOn(GOLD), 0.2);
        assertTrue(view.explain().get(0).contains("I am ahead"), view.explain().toString());
    }

    @Test
    void nobodyIsTheCommonEnemyWhileThePowersAreLevel() {
        MapSnapshot map = new Board()
            .centres(RED, "r1", "r2").centres(BLUE, "b1", "b2", "b3").centres(GOLD, "g1", "g2")
            .centres(null, "n1", "n2", "n3", "n4", "n5")
            .unit(RED, "r1").unit(BLUE, "b1").unit(GOLD, "g1")
            .borders("r1-r2", "r2-b1", "b1-b2", "b2-b3", "b3-g1", "g1-g2").at(2);
        StrategicAssessment view = new StrategicAssessment(beliefs(RED, map, null), trust(RED));

        assertNull(view.getCommonEnemy());
        assertEquals(BLUE, view.getLeader(), "Blue has the most, but not by enough to unite the others");
        assertEquals(1.0, view.focusOn(GOLD), 1e-9);
    }

    // ----- where the danger comes from -----

    /** Red's centre r1 with a unit on it; Blue has two units next to it and one two borders away. */
    private static Board besieged() {
        return new Board().centres(RED, "r1", "r2").centres(BLUE, "b9").centres(GOLD, "g9")
            .unit(RED, "r1").unit(BLUE, "a").unit(BLUE, "b").unit(BLUE, "far").unit(GOLD, "g9")
            .borders("r1-a", "r1-b", "r1-r2", "r1-mid", "mid-far", "far-b9", "r2-way", "way-off", "off-g9");
    }

    @Test
    void unitsNextDoorAreCountedPowerByPowerAndTerritoryByTerritory() {
        StrategicAssessment view = new StrategicAssessment(beliefs(RED, besieged().at(3), null), trust(RED));

        StrategicAssessment.Outlook blue = view.outlook(BLUE);
        assertEquals(2, blue.getAdjacent());
        assertEquals(3, blue.getNear(), "the third unit is two borders away");
        assertEquals(2, blue.getStrike(), "two of its units bear on one territory");
        assertEquals("r1", blue.getStrikeAt());
        assertTrue(blue.getMenace() > view.menace(GOLD), "Gold is nowhere near");
        assertEquals(0.0, view.menace(GOLD), 1e-9);

        StrategicAssessment.Exposure r1 = view.exposure("r1");
        assertNotNull(r1);
        assertTrue(r1.isCentre());
        assertTrue(r1.isGarrisoned());
        assertEquals(2, r1.getTotal());
        assertEquals(2, r1.getStrongest());
        assertEquals(BLUE, r1.getStrongestPower());
        assertEquals(0, r1.getDefenders());
        assertTrue(r1.needsSupport(), "one power can attack with support, so the unit holding needs support too");
        assertTrue(r1.riskIfHeld() > 0.7, "a unit holding alone against a supported attack is likely to fall");
        assertTrue(r1.riskIfLeft() > r1.riskIfHeld(), "an empty territory is lost for certain");
        assertEquals("r1", view.exposed().get(0).getTerritory());

        StrategicAssessment.Exposure r2 = view.exposure("r2");
        assertEquals(0, r2.getTotal(), "nobody borders r2");
        assertEquals(0.0, r2.riskIfHeld(), 1e-9);
        assertNull(view.exposure("a"), "a territory that is not this power's has no exposure");
    }

    @Test
    void aUnitInSupportMakesAHeldTerritorySafer() {
        MapSnapshot lone = besieged().at(3);
        MapSnapshot backed = besieged().unit(RED, "r2").at(3);

        double alone = new StrategicAssessment(beliefs(RED, lone, null), trust(RED)).exposure("r1").riskIfHeld();
        StrategicAssessment.Exposure r1 = new StrategicAssessment(beliefs(RED, backed, null), trust(RED)).exposure("r1");

        assertEquals(1, r1.getDefenders());
        assertTrue(r1.riskIfHeld() < alone, "two against two holds; one against two does not");
    }

    @Test
    void twoPowersWithOneUnitEachAreLessOfADangerThanOnePowerWithTwo() {
        MapSnapshot split = new Board().centres(RED, "r1").centres(BLUE, "b9").centres(GOLD, "g9")
            .unit(RED, "r1").unit(BLUE, "a").unit(GOLD, "b").borders("r1-a", "r1-b", "a-b9", "b-g9").at(3);
        StrategicAssessment.Exposure r1 = new StrategicAssessment(beliefs(RED, split, null), trust(RED)).exposure("r1");

        assertEquals(2, r1.getTotal());
        assertEquals(1, r1.getStrongest(), "neither can attack with support of its own");
        assertTrue(r1.riskIfHeld() < 0.5, "they would have to act together");
        assertTrue(r1.needsSupport(), "which they might, so support is still worth giving");
    }

    @Test
    void aPartnerTakenAtItsWordIsNotCountedAsAnAttacker() {
        TrustManager trust = trust(RED);
        trust.addCommitment(BLUE, Kind.NON_AGGRESSION, null, 5, true);
        StrategicAssessment view = new StrategicAssessment(beliefs(RED, besieged().at(3), null), trust);

        assertTrue(view.outlook(BLUE).isPartner());
        assertEquals(0, view.exposure("r1").getTotal());
        assertEquals(0.0, view.exposure("r1").riskIfHeld(), 1e-9);
        assertEquals(2, view.outlook(BLUE).getAdjacent(), "its units are still where they are");
        assertFalse(BLUE.equals(view.getTarget()), "and a partner is not the target");
    }

    @Test
    void unitsComingCloserAreNoticedBeforeTheyArrive() {
        // Last turn Blue's unit stood three borders from Red's centre; now it stands two away.
        MapSnapshot before = new Board().centres(RED, "r1").centres(BLUE, "b9")
            .unit(RED, "r1").unit(BLUE, "three").borders("r1-one", "one-two", "two-three", "three-b9").at(2);
        MapSnapshot now = new Board().centres(RED, "r1").centres(BLUE, "b9")
            .unit(RED, "r1").unit(BLUE, "two").borders("r1-one", "one-two", "two-three", "three-b9").at(3);

        StrategicAssessment still = new StrategicAssessment(beliefs(RED, now, now), trust(RED));
        StrategicAssessment closing = new StrategicAssessment(beliefs(RED, now, before), trust(RED));

        assertEquals(0, still.outlook(BLUE).getApproaching());
        assertEquals(0, still.exposure("r1").getClosing());
        assertTrue(closing.outlook(BLUE).getApproaching() > 0);
        assertEquals(1, closing.exposure("r1").getClosing(), "one unit could attack next turn");
        assertEquals(0, closing.exposure("r1").getTotal(), "nobody can attack this turn");
        assertTrue(closing.exposure("r1").riskIfLeft() > 0, "so leaving the centre empty is already a risk");
        assertTrue(closing.menace(BLUE) > still.menace(BLUE));
    }

    // ----- what it does to the deals -----

    @Test
    void theOthersSeekEachOtherOutAndOfferTheLeaderNothing() {
        MapSnapshot map = unevenBoard().at(4);
        Beliefs beliefs = beliefs(RED, map, null);
        StrategicAssessment view = new StrategicAssessment(beliefs, trust(RED));
        List<Territory> noThreats = new ArrayList<>();

        assertNull(DIPLOMAT.chooseProposal(BLUE, beliefs, 0.5, noThreats, view, 0.0), "no deal with the power that is winning");
        // Green is far from Red, and would not be approached but for the leader.
        assertEquals(0, view.outlook(GREEN).getNear());
        assertEquals(Kind.NON_AGGRESSION, DIPLOMAT.chooseProposal(GREEN, beliefs, 0.5, noThreats, view, 0.0),
            "against a leader the others make peace among themselves");
        assertEquals(Kind.ALLIANCE, DIPLOMAT.chooseProposal(GREEN, beliefs, 0.5, noThreats, view, 2.0),
            "and an alliance where one has a use for the other's support");
        assertNotNull(WARMONGER.chooseProposal(GOLD, beliefs, 0.5, noThreats, view, 0.0), "even the warlike stand together");
        assertNull(DIPLOMAT.chooseProposal(GREEN, beliefs, 0.1, noThreats, view, 0.0), "but not with a power it does not trust");
    }

    @Test
    void aPowerWithSeveralUnitsNearbyIsMoreLikelyToBeOfferedADeal() {
        // Nobody is winning here. Blue has one unit two borders away, or two units next door.
        MapSnapshot one = new Board().centres(RED, "r1", "r2").centres(BLUE, "b8", "b9").centres(null, "n1", "n2", "n3", "n4")
            .unit(RED, "r1").unit(BLUE, "two").borders("r1-one", "one-two", "two-b9", "b8-b9", "r1-r2").at(2);
        MapSnapshot several = new Board().centres(RED, "r1", "r2").centres(BLUE, "b8", "b9")
            .centres(null, "n1", "n2", "n3", "n4")
            .unit(RED, "r1").unit(BLUE, "a").unit(BLUE, "b").borders("r1-a", "r1-b", "a-b9", "b-b8", "r1-r2").at(2);
        List<Territory> noThreats = new ArrayList<>();

        Beliefs far = beliefs(RED, one, null);
        Beliefs close = beliefs(RED, several, null);
        assertNull(WARMONGER.chooseProposal(BLUE, far, 0.5, noThreats, new StrategicAssessment(far, trust(RED)), 0.0),
            "one unit in the distance is not worth a warlike power's peace");
        assertEquals(Kind.NON_AGGRESSION,
            WARMONGER.chooseProposal(BLUE, close, 0.5, noThreats, new StrategicAssessment(close, trust(RED)), 0.0),
            "two units at the border are");
    }

    @Test
    void anOfferIsWorthMoreFromAThreateningNeighbourAndLessFromTheLeader() {
        MapSnapshot quiet = new Board().centres(RED, "r1", "r2").centres(BLUE, "b8", "b9").centres(null, "n1", "n2", "n3", "n4")
            .unit(RED, "r1").unit(BLUE, "two").borders("r1-one", "one-two", "two-b9", "b8-b9", "r1-r2").at(2);
        MapSnapshot pressed = new Board().centres(RED, "r1", "r2").centres(BLUE, "b8", "b9")
            .centres(null, "n1", "n2", "n3", "n4")
            .unit(RED, "r1").unit(BLUE, "a").unit(BLUE, "b").borders("r1-a", "r1-b", "a-b9", "b-b8", "r1-r2").at(2);

        double fromAfar = score(new Proposal("p", BLUE, RED, Kind.NON_AGGRESSION, null), quiet);
        double fromNextDoor = score(new Proposal("p", BLUE, RED, Kind.NON_AGGRESSION, null), pressed);
        assertTrue(fromNextDoor > fromAfar, fromNextDoor + " should beat " + fromAfar);

        // With Blue running away with the game, its own offer is worth less than Gold's.
        MapSnapshot uneven = unevenBoard().at(4);
        double fromLeader = score(new Proposal("p", BLUE, RED, Kind.NON_AGGRESSION, null), uneven);
        double fromAnother = score(new Proposal("p", GOLD, RED, Kind.NON_AGGRESSION, null), uneven);
        assertTrue(fromAnother > fromLeader + 0.2, fromAnother + " should clearly beat " + fromLeader);
    }

    @Test
    void helpingAnAttackOnTheLeaderIsWorthMoreThanHelpingAnyOther() {
        // Gold asks Red to support a move from g1: into Blue's land at x, or into Green's at y. Red borders both.
        Board board = new Board()
            .centres(RED, "r1", "r2").centres(BLUE, "b1", "b2", "b3", "b4", "b5")
            .centres(GOLD, "g1", "g2").centres(GREEN, "e1", "y").centres(null, "n1")
            .unit(RED, "r1").unit(BLUE, "b1").unit(GOLD, "g1").unit(GREEN, "e1")
            .borders("g1-b5", "r1-b5", "g1-y", "r1-y", "r1-r2", "g1-g2", "b1-b2", "b2-b3", "b3-b4", "b4-b5", "e1-y");
        MapSnapshot map = board.at(4);

        double againstLeader = score(new Proposal("p", GOLD, RED, Kind.SUPPORT, new SupportRequest("g1", "b5", 5)), map);
        double againstAnother = score(new Proposal("p", GOLD, RED, Kind.SUPPORT, new SupportRequest("g1", "y", 5)), map);
        assertTrue(againstLeader > againstAnother + 0.1, againstLeader + " should clearly beat " + againstAnother);
    }

    private static double score(Proposal proposal, MapSnapshot map) {
        Beliefs beliefs = beliefs(RED, map, null);
        TrustManager trust = trust(RED);
        OrderPlanner planner = new OrderPlanner(DIPLOMAT);
        planner.assess(beliefs, trust, new ArrayList<>());
        return ProposalEvaluator.score(proposal, RED, beliefs, trust, planner, DIPLOMAT, 5);
    }

    @Test
    void thePlannerPutsAUnitBackOnAnEmptySupplyCentreThatIsExposed() {
        // Red's centre r2 stands empty with a Blue unit next to it; Red's only unit is one border away, on plain land.
        MapSnapshot map = new Board().centres(RED, "r2").centres(BLUE, "b9").centres(null, "n1", "n2", "n3")
            .unit(RED, "r1").unit(BLUE, "a").borders("r1-r2", "r2-a", "a-b9").at(3);
        Beliefs beliefs = beliefs(RED, map, null);
        beliefs.setPhase(Phase.ORDER);
        PersonalityProfile guardian = new PersonalityProfile("Guardian", 0.15, 0.8, 0.15, 0.1);
        OrderPlanner planner = new OrderPlanner(guardian);
        planner.assess(beliefs, trust(RED), new ArrayList<>());

        assertEquals(Arrays.asList(diplomacy.model.Order.move("r1", "r2")), planner.generateOrders(),
            "the unit goes home to keep the attacker out");
    }
}
