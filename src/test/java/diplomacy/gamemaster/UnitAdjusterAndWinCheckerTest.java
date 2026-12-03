package diplomacy.gamemaster;

import static diplomacy.gamemaster.Boards.BLUE;
import static diplomacy.gamemaster.Boards.GOLD;
import static diplomacy.gamemaster.Boards.RED;
import static diplomacy.gamemaster.Boards.board;
import static diplomacy.gamemaster.Boards.play;
import static diplomacy.gamemaster.Boards.unit;
import static diplomacy.model.Order.move;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import diplomacy.model.TurnResult;
import diplomacy.model.UnitChange;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

/** Unit adjustment every third turn and the win condition (Section 7). */
class UnitAdjusterAndWinCheckerTest {

    private static TurnResult emptyTurn(int turn) {
        return new TurnResult(turn, new ArrayList<>(), new ArrayList<>());
    }

    @Test
    void adjustmentIsDueEveryThirdTurn() {
        assertFalse(UnitAdjuster.isDue(1));
        assertFalse(UnitAdjuster.isDue(2));
        assertTrue(UnitAdjuster.isDue(3));
        assertFalse(UnitAdjuster.isDue(4));
        assertTrue(UnitAdjuster.isDue(6));
    }

    @Test
    void emptySupplyCentreSpawnsAUnit() {
        MapModel map = board("a,b", "a-b", "b-c");
        unit(map, RED, "a");
        map.setOwner("b", RED);

        TurnResult results = emptyTurn(3);
        new UnitAdjuster().adjust(3, map, results);

        assertNotNull(map.unitAt("b"));
        assertEquals(2, map.unitsOf(RED).size());
        assertEquals(1, results.getUnitChanges().size());
        UnitChange change = results.getUnitChanges().get(0);
        assertEquals("b", change.getTerritoryId());
        assertTrue(change.getAdded());
    }

    @Test
    void powerWithSupplyCentresAndNoUnitsGetsThemAllBack() {
        MapModel map = board("a,b,c", "a-b", "b-c");
        map.setOwner("a", RED);
        map.setOwner("b", RED);
        map.setOwner("c", RED);

        new UnitAdjuster().adjust(3, map, emptyTurn(3));

        assertEquals(3, map.unitsOf(RED).size());
    }

    @Test
    void newUnitAppearsOnTheMostRecentlyTakenSupplyCentre() {
        MapModel map = board("a,b,c", "a-b", "b-c", "c-d", "d-e");
        unit(map, RED, "a");
        map.setOwner("b", RED);
        // Red takes c on turn 1, then walks on to d and e, leaving b and c empty.
        map.removeUnit("a");
        unit(map, RED, "b");
        play(map, RED, move("b", "c"));
        play(map, RED, move("c", "d"));
        play(map, RED, move("d", "e"));
        map.removeUnit("e");
        unit(map, RED, "a");
        // Red now has three supply centres and one unit, which stands on a: two units are due.
        TurnResult results = emptyTurn(3);
        new UnitAdjuster().adjust(3, map, results);

        assertEquals("c", results.getUnitChanges().get(0).getTerritoryId(), "c was taken last, so it spawns first");
        assertEquals("b", results.getUnitChanges().get(1).getTerritoryId());
        assertEquals(3, map.unitsOf(RED).size());
    }

    @Test
    void powerThatLostItsSupplyCentresLosesItsUnits() {
        MapModel map = board("a", "a-b", "b-c", "c-d");
        unit(map, BLUE, "a");
        map.placeUnit(RED, "b");
        map.placeUnit(RED, "c");
        map.placeUnit(RED, "d");

        TurnResult results = emptyTurn(3);
        new UnitAdjuster().adjust(3, map, results);

        assertEquals(0, map.unitsOf(RED).size(), "no supply centres, so every unit is removed");
        assertEquals(1, map.unitsOf(BLUE).size());
        assertEquals(3, results.getUnitChanges().size());
        for (UnitChange change : results.getUnitChanges()) {
            assertFalse(change.getAdded());
        }
    }

    @Test
    void surplusUnitFarthestFromHomeIsRemovedFirst() {
        MapModel map = board("a", "a-b", "b-c", "c-d");
        unit(map, RED, "a");
        map.placeUnit(RED, "b");
        map.placeUnit(RED, "d");

        new UnitAdjuster().adjust(3, map, emptyTurn(3));

        assertNotNull(map.unitAt("a"), "the unit guarding the supply centre stays");
        assertNull(map.unitAt("d"));
        assertNull(map.unitAt("b"));
    }

    @Test
    void majorityOfSupplyCentresWinsAtOnce() {
        MapModel map = board("a,b,c", "a-b", "b-c");
        unit(map, RED, "a");
        unit(map, RED, "b");
        unit(map, BLUE, "c");

        assertEquals(RED, new WinChecker(20).check(1, map));
    }

    @Test
    void exactlyHalfIsNotAMajority() {
        MapModel map = board("a,b,c,d", "a-b", "b-c", "c-d");
        unit(map, RED, "a");
        unit(map, RED, "b");
        unit(map, BLUE, "c");
        unit(map, BLUE, "d");

        assertNull(new WinChecker(20).check(5, map));
    }

    @Test
    void mostSupplyCentresWinsAtTheTurnLimit() {
        MapModel map = board("a,b,c,d,e", "a-b", "b-c", "c-d", "d-e");
        unit(map, RED, "a");
        unit(map, RED, "b");
        unit(map, BLUE, "c");

        WinChecker checker = new WinChecker(10);
        assertNull(checker.check(9, map));
        assertEquals(RED, checker.check(10, map));
    }

    @Test
    void tieGoesToThePowerWithMoreTerritories() {
        MapModel map = board("a,c", "a-b", "b-c", "c-d", "d-e");
        unit(map, BLUE, "a");
        unit(map, GOLD, "c");
        map.setOwner("d", GOLD);

        assertEquals(GOLD, new WinChecker(1).check(1, map));
    }

    @Test
    void thenToThePowerWithMoreUnits() {
        MapModel map = board("a,c", "a-b", "b-c", "c-d", "d-e");
        unit(map, BLUE, "a");
        unit(map, GOLD, "c");
        map.setOwner("b", BLUE);
        map.setOwner("d", GOLD);
        map.placeUnit(BLUE, "b");

        assertEquals(BLUE, new WinChecker(1).check(1, map));
    }

    @Test
    void thenToTheHumanPlayer() {
        MapModel map = board("a,c", "a-b", "b-c");
        unit(map, RED, "a");
        unit(map, GOLD, "c");

        assertEquals(RED, new WinChecker(1).check(1, map), "Avaria is the human power in these tests");
    }

    @Test
    void andOtherwiseToTheAiPlayerWithTheHighestId() {
        MapModel map = board("a,c", "a-b", "b-c");
        unit(map, BLUE, "a");
        unit(map, GOLD, "c");

        assertEquals(GOLD, new WinChecker(1).check(1, map), "ai-castellane sorts after ai-brennmark");
    }
}
