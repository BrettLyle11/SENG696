package diplomacy.gamemaster;

import static diplomacy.gamemaster.Boards.BLUE;
import static diplomacy.gamemaster.Boards.GOLD;
import static diplomacy.gamemaster.Boards.RED;
import static diplomacy.gamemaster.Boards.board;
import static diplomacy.gamemaster.Boards.outcome;
import static diplomacy.gamemaster.Boards.play;
import static diplomacy.gamemaster.Boards.unit;
import static diplomacy.model.Order.hold;
import static diplomacy.model.Order.move;
import static diplomacy.model.Order.supportHold;
import static diplomacy.model.Order.supportMove;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import diplomacy.model.Outcome;
import diplomacy.model.TurnResult;
import org.junit.jupiter.api.Test;

/** The adjudication rules of Section 7, one small board per rule. */
class AdjudicatorTest {

    @Test
    void moveIntoEmptyTerritorySucceedsAndTakesIt() {
        MapModel map = board("b", "a-b");
        unit(map, RED, "a");

        TurnResult result = play(map, RED, move("a", "b"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertNull(map.unitAt("a"));
        assertEquals(RED, map.unitAt("b").getPower());
        assertEquals(RED, map.ownerOf("b"));
        assertEquals(RED, map.ownerOf("a"), "a territory stays with the last power to occupy it");
        assertEquals(1, result.getTurn());
        assertEquals(1, map.getTurn());
    }

    @Test
    void unitWithoutAnOrderHolds() {
        MapModel map = board("", "a-b");
        unit(map, RED, "a");

        TurnResult result = play(map);

        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertNotNull(map.unitAt("a"));
    }

    @Test
    void movesTiedForTheHighestStrengthAllFail() {
        MapModel map = board("", "a-c", "b-c");
        unit(map, RED, "a");
        unit(map, BLUE, "b");

        TurnResult result = play(map, RED, move("a", "c"), BLUE, move("b", "c"));

        assertEquals(Outcome.BOUNCE, outcome(result, "a"));
        assertEquals(Outcome.BOUNCE, outcome(result, "b"));
        assertNull(map.unitAt("c"));
        assertNull(map.ownerOf("c"));
        assertNotNull(map.unitAt("a"));
        assertNotNull(map.unitAt("b"));
    }

    @Test
    void supportedMoveBeatsUnsupportedMove() {
        MapModel map = board("", "a-c", "b-c", "s-c");
        unit(map, RED, "a");
        unit(map, RED, "s");
        unit(map, BLUE, "b");

        TurnResult result = play(map, RED, move("a", "c"), supportMove("s", "a", "c"), BLUE, move("b", "c"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(Outcome.SUCCESS, outcome(result, "s"));
        assertEquals(Outcome.BOUNCE, outcome(result, "b"));
        assertEquals(RED, map.unitAt("c").getPower());
    }

    @Test
    void moveIntoAUnitThatStaysNeedsMoreStrength() {
        MapModel map = board("", "a-b");
        unit(map, RED, "a");
        unit(map, BLUE, "b");

        TurnResult result = play(map, RED, move("a", "b"), BLUE, hold("b"));

        assertEquals(Outcome.BOUNCE, outcome(result, "a"));
        assertEquals(Outcome.SUCCESS, outcome(result, "b"));
        assertEquals(BLUE, map.unitAt("b").getPower());
    }

    @Test
    void unitThatLosesTheFightForItsTerritoryIsDestroyed() {
        MapModel map = board("b", "a-b", "s-b");
        unit(map, RED, "a");
        unit(map, RED, "s");
        unit(map, BLUE, "b");

        TurnResult result = play(map, RED, move("a", "b"), supportMove("s", "a", "b"), BLUE, hold("b"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(Outcome.DISLODGED, outcome(result, "b"));
        assertEquals(RED, map.unitAt("b").getPower());
        assertEquals(RED, map.ownerOf("b"));
        assertEquals(0, map.unitsOf(BLUE).size());
    }

    @Test
    void supportFromAnotherPowerCounts() {
        MapModel map = board("", "a-b", "s-b");
        unit(map, RED, "a");
        unit(map, GOLD, "s");
        unit(map, BLUE, "b");

        TurnResult result = play(map, RED, move("a", "b"), GOLD, supportMove("s", "a", "b"), BLUE, hold("b"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(Outcome.DISLODGED, outcome(result, "b"));
    }

    @Test
    void supportIsCutByAnAttackFromElsewhere() {
        MapModel map = board("", "a-b", "s-b", "s-x");
        unit(map, RED, "a");
        unit(map, RED, "s");
        unit(map, BLUE, "b");
        unit(map, BLUE, "x");

        TurnResult result = play(map, RED, move("a", "b"), supportMove("s", "a", "b"),
            BLUE, hold("b"), move("x", "s"));

        assertEquals(Outcome.VOID, outcome(result, "s"));
        assertEquals(Outcome.BOUNCE, outcome(result, "a"));
        assertEquals(Outcome.BOUNCE, outcome(result, "x"));
        assertEquals(BLUE, map.unitAt("b").getPower());
    }

    @Test
    void supportIsNotCutByAnAttackFromTheTerritoryItIsAimedAt() {
        MapModel map = board("", "a-b", "s-b");
        unit(map, RED, "a");
        unit(map, RED, "s");
        unit(map, BLUE, "b");

        // Blue's unit in b attacks the supporter; the support is aimed at b, so it still counts.
        TurnResult result = play(map, RED, move("a", "b"), supportMove("s", "a", "b"), BLUE, move("b", "s"));

        assertEquals(Outcome.SUCCESS, outcome(result, "s"));
        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(Outcome.DISLODGED, outcome(result, "b"));
        assertEquals(RED, map.unitAt("b").getPower());
    }

    @Test
    void aPowerCannotCutItsOwnSupport() {
        MapModel map = board("", "a-b", "s-b", "s-x");
        unit(map, RED, "a");
        unit(map, RED, "s");
        unit(map, RED, "x");
        unit(map, BLUE, "b");

        TurnResult result = play(map, RED, move("a", "b"), supportMove("s", "a", "b"), move("x", "s"),
            BLUE, hold("b"));

        assertEquals(Outcome.SUCCESS, outcome(result, "s"));
        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(Outcome.BOUNCE, outcome(result, "x"));
    }

    @Test
    void supportForAMoveTheUnitDoesNotMakeIsVoid() {
        MapModel map = board("", "a-b", "s-b", "a-c");
        unit(map, RED, "a");
        unit(map, RED, "s");

        TurnResult result = play(map, RED, move("a", "c"), supportMove("s", "a", "b"));

        assertEquals(Outcome.VOID, outcome(result, "s"));
        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
    }

    @Test
    void supportToHoldDefendsAgainstASupportedAttack() {
        MapModel map = board("", "a-b", "s-b", "b-d");
        unit(map, RED, "a");
        unit(map, RED, "s");
        unit(map, BLUE, "b");
        unit(map, BLUE, "d");

        TurnResult result = play(map, RED, move("a", "b"), supportMove("s", "a", "b"),
            BLUE, hold("b"), supportHold("d", "b"));

        assertEquals(Outcome.BOUNCE, outcome(result, "a"));
        assertEquals(Outcome.SUCCESS, outcome(result, "d"));
        assertEquals(BLUE, map.unitAt("b").getPower());
    }

    @Test
    void supportToHoldIsVoidIfTheUnitMovesAway() {
        MapModel map = board("", "a-b", "b-d", "b-e");
        unit(map, BLUE, "b");
        unit(map, BLUE, "d");

        TurnResult result = play(map, BLUE, move("b", "e"), supportHold("d", "b"));

        assertEquals(Outcome.VOID, outcome(result, "d"));
        assertEquals(Outcome.SUCCESS, outcome(result, "b"));
    }

    @Test
    void unitsMovingIntoEachOtherBothFailWhenEqual() {
        MapModel map = board("", "a-b");
        unit(map, RED, "a");
        unit(map, BLUE, "b");

        TurnResult result = play(map, RED, move("a", "b"), BLUE, move("b", "a"));

        assertEquals(Outcome.BOUNCE, outcome(result, "a"));
        assertEquals(Outcome.BOUNCE, outcome(result, "b"));
        assertEquals(RED, map.unitAt("a").getPower());
        assertEquals(BLUE, map.unitAt("b").getPower());
    }

    @Test
    void strongerUnitWinsAHeadToHeadFight() {
        MapModel map = board("", "a-b", "s-b");
        unit(map, RED, "a");
        unit(map, RED, "s");
        unit(map, BLUE, "b");

        TurnResult result = play(map, RED, move("a", "b"), supportMove("s", "a", "b"), BLUE, move("b", "a"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(Outcome.DISLODGED, outcome(result, "b"));
        assertEquals(RED, map.unitAt("b").getPower());
        assertNull(map.unitAt("a"));
    }

    @Test
    void unitFollowsAUnitThatMovesAway() {
        MapModel map = board("", "a-b", "b-c");
        unit(map, RED, "a");
        unit(map, BLUE, "b");

        TurnResult result = play(map, RED, move("a", "b"), BLUE, move("b", "c"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(Outcome.SUCCESS, outcome(result, "b"));
        assertEquals(RED, map.unitAt("b").getPower());
        assertEquals(BLUE, map.unitAt("c").getPower());
    }

    @Test
    void unitCannotFollowAUnitWhoseMoveFails() {
        MapModel map = board("", "a-b", "b-c", "c-d");
        unit(map, RED, "a");
        unit(map, BLUE, "b");
        unit(map, GOLD, "c");

        TurnResult result = play(map, RED, move("a", "b"), BLUE, move("b", "c"), GOLD, hold("c"));

        assertEquals(Outcome.BOUNCE, outcome(result, "b"));
        assertEquals(Outcome.BOUNCE, outcome(result, "a"));
    }

    @Test
    void threeUnitsCanRotate() {
        MapModel map = board("", "a-b", "b-c", "c-a");
        unit(map, RED, "a");
        unit(map, BLUE, "b");
        unit(map, GOLD, "c");

        TurnResult result = play(map, RED, move("a", "b"), BLUE, move("b", "c"), GOLD, move("c", "a"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(Outcome.SUCCESS, outcome(result, "b"));
        assertEquals(Outcome.SUCCESS, outcome(result, "c"));
        assertEquals(RED, map.unitAt("b").getPower());
        assertEquals(BLUE, map.unitAt("c").getPower());
        assertEquals(GOLD, map.unitAt("a").getPower());
    }

    @Test
    void aPowerCannotDislodgeItsOwnUnit() {
        MapModel map = board("", "a-b", "s-b");
        unit(map, RED, "a");
        unit(map, RED, "s");
        unit(map, RED, "b");

        TurnResult result = play(map, RED, move("a", "b"), supportMove("s", "a", "b"), hold("b"));

        assertEquals(Outcome.BOUNCE, outcome(result, "a"));
        assertEquals(Outcome.SUCCESS, outcome(result, "b"));
        assertEquals(3, map.unitsOf(RED).size());
    }

    @Test
    void aStandoffLeavesTheUnitInTheMiddleAlone() {
        MapModel map = board("", "a-c", "b-c");
        unit(map, RED, "a");
        unit(map, BLUE, "b");
        unit(map, GOLD, "c");

        TurnResult result = play(map, RED, move("a", "c"), BLUE, move("b", "c"), GOLD, hold("c"));

        assertEquals(Outcome.BOUNCE, outcome(result, "a"));
        assertEquals(Outcome.BOUNCE, outcome(result, "b"));
        assertEquals(Outcome.SUCCESS, outcome(result, "c"));
        assertEquals(GOLD, map.unitAt("c").getPower());
    }

    @Test
    void ordersForAnotherPowersUnitAreIgnored() {
        MapModel map = board("", "a-b");
        unit(map, RED, "a");

        TurnResult result = play(map, BLUE, move("a", "b"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(RED, map.unitAt("a").getPower(), "the unit held, because its own power gave no order");
    }

    // ----- attacking one territory from two sides -----

    @Test
    void twoUnitsOfOnePowerAttackingTheSameTerritoryCombineTheirStrength() {
        // a and c lie on either side of b and do not border each other.
        MapModel map = board("b", "a-b", "c-b");
        unit(map, RED, "a");
        unit(map, RED, "c");
        unit(map, BLUE, "b");

        TurnResult result = play(map, RED, move("a", "b"), move("c", "b"), BLUE, hold("b"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"), "the unit ordered first leads and moves in");
        assertEquals(Outcome.DISLODGED, outcome(result, "b"));
        assertEquals(supportMove("c", "a", "b"), result.resultFor("c").getOrder(), "the other unit acts as a support");
        assertEquals(Outcome.SUCCESS, outcome(result, "c"));
        assertEquals(RED, map.unitAt("b").getPower());
        assertNull(map.unitAt("a"));
        assertEquals(RED, map.unitAt("c").getPower(), "the supporting unit stays where it is");
        assertEquals(0, map.unitsOf(BLUE).size());
    }

    @Test
    void twoUnitsOfOnePowerMovingIntoAnEmptyTerritoryDoNotBounceEachOther() {
        MapModel map = board("", "a-b", "c-b");
        unit(map, RED, "a");
        unit(map, RED, "c");

        TurnResult result = play(map, RED, move("a", "b"), move("c", "b"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(RED, map.unitAt("b").getPower());
        assertNotNull(map.unitAt("c"));
        assertEquals(2, map.unitsOf(RED).size());
    }

    @Test
    void aJointAttackBeatsASingleRivalForAnEmptyTerritory() {
        MapModel map = board("", "a-b", "c-b", "d-b");
        unit(map, RED, "a");
        unit(map, RED, "c");
        unit(map, BLUE, "d");

        TurnResult result = play(map, RED, move("a", "b"), move("c", "b"), BLUE, move("d", "b"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(Outcome.BOUNCE, outcome(result, "d"));
        assertEquals(RED, map.unitAt("b").getPower());
    }

    @Test
    void threeUnitsOverwhelmASupportedDefender() {
        MapModel map = board("", "a-b", "c-b", "d-b", "e-b");
        unit(map, RED, "a");
        unit(map, RED, "c");
        unit(map, RED, "d");
        unit(map, BLUE, "b");
        unit(map, BLUE, "e");

        TurnResult result = play(map, RED, move("a", "b"), move("c", "b"), move("d", "b"),
            BLUE, hold("b"), supportHold("e", "b"));

        assertEquals(Outcome.SUCCESS, outcome(result, "a"), "strength 3 against a defence of 2");
        assertEquals(Outcome.DISLODGED, outcome(result, "b"));
    }

    @Test
    void theUnitOthersWereOrderedToSupportLeadsTheAttack() {
        MapModel map = board("", "a-b", "c-b", "s-b");
        unit(map, RED, "a");
        unit(map, RED, "c");
        unit(map, GOLD, "s");
        unit(map, BLUE, "b");

        // Gold was asked to support the unit in c, so c must be the one that moves in.
        TurnResult result = play(map, RED, move("a", "b"), move("c", "b"), GOLD, supportMove("s", "c", "b"),
            BLUE, hold("b"));

        assertEquals(move("c", "b"), result.resultFor("c").getOrder());
        assertEquals(Outcome.SUCCESS, outcome(result, "c"));
        assertEquals(supportMove("a", "c", "b"), result.resultFor("a").getOrder());
        assertEquals(Outcome.SUCCESS, outcome(result, "s"), "the support that was promised counts");
        assertEquals(RED, map.unitAt("b").getPower());
        assertNotNull(map.unitAt("a"));
        assertNull(map.unitAt("c"));
    }

    @Test
    void aJoiningUnitThatIsAttackedFromElsewhereAddsNothing() {
        MapModel map = board("", "a-b", "c-b", "x-c");
        unit(map, RED, "a");
        unit(map, RED, "c");
        unit(map, BLUE, "b");
        unit(map, BLUE, "x");

        // Like any support, the joining unit is cut by an attack from somewhere other than the target.
        TurnResult result = play(map, RED, move("a", "b"), move("c", "b"), BLUE, hold("b"), move("x", "c"));

        assertEquals(Outcome.VOID, outcome(result, "c"));
        assertEquals(Outcome.BOUNCE, outcome(result, "a"));
        assertEquals(Outcome.BOUNCE, outcome(result, "x"));
        assertEquals(BLUE, map.unitAt("b").getPower());
    }

    @Test
    void aUnitCanSupportAnAttackFromTheFarSideOfTheTarget() {
        MapModel map = board("", "a-b", "c-b");
        unit(map, RED, "a");
        unit(map, GOLD, "c");
        unit(map, BLUE, "b");

        // Gold's unit borders the territory attacked, though not the unit it supports.
        TurnResult result = play(map, RED, move("a", "b"), GOLD, supportMove("c", "a", "b"), BLUE, hold("b"));

        assertEquals(Outcome.SUCCESS, outcome(result, "c"));
        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(Outcome.DISLODGED, outcome(result, "b"));
    }

    @Test
    void aUnitBesideTheMoverButNotTheTargetCannotSupportTheMove() {
        MapModel map = board("", "a-b", "a-s");
        unit(map, RED, "a");
        unit(map, RED, "s");
        unit(map, BLUE, "b");

        // s stands next to the attacking unit but does not border b, where the fight is.
        TurnResult result = play(map, RED, move("a", "b"), supportMove("s", "a", "b"), BLUE, hold("b"));

        assertEquals(hold("s"), result.resultFor("s").getOrder(), "an order that is not legal becomes a hold");
        assertEquals(Outcome.BOUNCE, outcome(result, "a"), "the attack goes in alone and fails");
        assertEquals(BLUE, map.unitAt("b").getPower());
    }

    @Test
    void twoUnitsWithATerritoryBetweenThemCanBothSupportIntoIt() {
        // a, c and d all border b; none of them border each other.
        MapModel map = board("", "a-b", "c-b", "d-b");
        unit(map, RED, "a");
        unit(map, RED, "c");
        unit(map, RED, "d");
        unit(map, BLUE, "b");

        TurnResult result = play(map, RED, move("a", "b"), supportMove("c", "a", "b"), supportMove("d", "a", "b"),
            BLUE, hold("b"));

        assertEquals(Outcome.SUCCESS, outcome(result, "c"));
        assertEquals(Outcome.SUCCESS, outcome(result, "d"));
        assertEquals(Outcome.SUCCESS, outcome(result, "a"));
        assertEquals(Outcome.DISLODGED, outcome(result, "b"));
    }

    @Test
    void unitsOfDifferentPowersDoNotCombineByMovingTogether() {
        MapModel map = board("", "a-b", "c-b");
        unit(map, RED, "a");
        unit(map, GOLD, "c");
        unit(map, BLUE, "b");

        // Two powers must agree on a support; two moves into one territory compete.
        TurnResult result = play(map, RED, move("a", "b"), GOLD, move("c", "b"), BLUE, hold("b"));

        assertEquals(Outcome.BOUNCE, outcome(result, "a"));
        assertEquals(Outcome.BOUNCE, outcome(result, "c"));
        assertEquals(BLUE, map.unitAt("b").getPower());
    }
}
