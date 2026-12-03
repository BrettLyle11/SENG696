package diplomacy.nationpower;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.Ownership;
import diplomacy.model.Power;
import diplomacy.model.Territory;
import diplomacy.model.Unit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which orders a unit may be given (Section 7). */
class OrderValidatorTest {
    private static final Power RED = new Power("Avaria", "red", true);
    private static final Power BLUE = new Power("Brennmark", "blue", false);

    private final OrderValidator validator = new OrderValidator();

    /** a - b - c - d in a line, plus e next to a. Red has units in a and b, Blue in c. */
    private static MapSnapshot board() {
        List<Territory> territories = Arrays.asList(
            new Territory("a", "Alpha", true, Arrays.asList("b", "e")),
            new Territory("b", "Beta", false, Arrays.asList("a", "c")),
            new Territory("c", "Gamma", true, Arrays.asList("b", "d")),
            new Territory("d", "Delta", false, Arrays.asList("c")),
            new Territory("e", "Epsilon", false, Arrays.asList("a")));
        List<Unit> units = Arrays.asList(new Unit(RED, "a"), new Unit(RED, "b"), new Unit(BLUE, "c"));
        List<Ownership> ownership = Arrays.asList(new Ownership("a", RED), new Ownership("b", RED),
            new Ownership("c", BLUE));
        return new MapSnapshot(0, new ArrayList<>(territories), new ArrayList<>(units), new ArrayList<>(ownership));
    }

    @Test
    void holdAndAdjacentMoveAreLegal() {
        MapSnapshot map = board();
        assertTrue(validator.isLegal(map.unitAt("a"), Order.hold("a"), map));
        assertTrue(validator.isLegal(map.unitAt("a"), Order.move("a", "e"), map));
        assertTrue(validator.isLegal(map.unitAt("b"), Order.move("b", "c"), map), "moving into a unit is an attack");
    }

    @Test
    void moveMustBeToABorderingTerritory() {
        MapSnapshot map = board();
        assertFalse(validator.isLegal(map.unitAt("a"), Order.move("a", "c"), map));
        assertFalse(validator.isLegal(map.unitAt("a"), Order.move("a", "nowhere"), map));
        assertFalse(validator.isLegal(map.unitAt("a"), Order.move("a", null), map));
    }

    @Test
    void supportToHoldNeedsAUnitInABorderingTerritory() {
        MapSnapshot map = board();
        assertTrue(validator.isLegal(map.unitAt("a"), Order.supportHold("a", "b"), map));
        assertTrue(validator.isLegal(map.unitAt("b"), Order.supportHold("b", "c"), map),
            "a unit may support another power's unit");
        assertFalse(validator.isLegal(map.unitAt("a"), Order.supportHold("a", "e"), map), "no unit in e");
        assertFalse(validator.isLegal(map.unitAt("a"), Order.supportHold("a", "c"), map), "c is not adjacent to a");
        assertFalse(validator.isLegal(map.unitAt("a"), Order.supportHold("a", "a"), map), "a unit cannot support itself");
    }

    @Test
    void aMoveIsSupportedFromBesideTheTerritoryItGoesInto() {
        MapSnapshot map = board();
        // The unit in a borders b, the territory moved into, though not c, where the moving unit stands.
        assertTrue(validator.isLegal(map.unitAt("a"), Order.supportMove("a", "c", "b"), map));
        assertTrue(OrderValidator.canSupportMove(map, "a", "c", "b"));
        // It borders neither c nor d, so it cannot support a move between them.
        assertFalse(validator.isLegal(map.unitAt("a"), Order.supportMove("a", "c", "d"), map));
        assertFalse(OrderValidator.canSupportMove(map, "a", "c", "d"));
    }

    @Test
    void standingNextToTheMovingUnitIsNotEnoughToSupportIt() {
        MapSnapshot map = board();
        // The unit in a is next to the unit in b, but does not border c, where that unit is going.
        assertFalse(validator.isLegal(map.unitAt("a"), Order.supportMove("a", "b", "c"), map));
        assertFalse(OrderValidator.canSupportMove(map, "a", "b", "c"));
        assertEquals("Alpha does not border Gamma, where the move goes",
            validator.problem(map.unitAt("a"), Order.supportMove("a", "b", "c"), map));
    }

    @Test
    void supportedMoveMustBeOneTheUnitCanMake() {
        MapSnapshot map = board();
        assertFalse(validator.isLegal(map.unitAt("a"), Order.supportMove("a", "b", "d"), map),
            "d does not border b");
        assertFalse(validator.isLegal(map.unitAt("a"), Order.supportMove("a", "b", "a"), map),
            "a unit cannot support a move into its own territory");
    }

    @Test
    void anOrderMustBeForTheUnitItIsGivenTo() {
        MapSnapshot map = board();
        assertFalse(validator.isLegal(map.unitAt("a"), Order.hold("b"), map));
        assertFalse(validator.isLegal(null, Order.hold("a"), map));
    }

    @Test
    void aCompleteLegalListHasNoProblems() {
        MapSnapshot map = board();
        List<Order> orders = Arrays.asList(Order.move("a", "e"), Order.supportHold("b", "a"));
        assertTrue(validator.validate(RED, orders, map).isEmpty());
        assertTrue(validator.validate(orders, map).isEmpty());
        assertTrue(validator.illegal(RED, orders, map).isEmpty());
    }

    @Test
    void problemsAreReportedOnePerLine() {
        MapSnapshot map = board();
        List<Order> orders = Arrays.asList(Order.move("a", "c"), Order.hold("c"));
        List<String> problems = validator.validate(RED, orders, map);
        // a's move is illegal, c is not Red's unit, and b has no order.
        assertEquals(3, problems.size(), problems.toString());
        assertEquals(2, validator.illegal(RED, orders, map).size());
    }

    @Test
    void aSecondOrderForTheSameUnitIsIllegal() {
        MapSnapshot map = board();
        List<Order> orders = Arrays.asList(Order.hold("a"), Order.move("a", "e"), Order.hold("b"));
        List<Order> illegal = validator.illegal(RED, orders, map);
        assertEquals(1, illegal.size());
        assertEquals(Order.move("a", "e"), illegal.get(0));
    }
}
