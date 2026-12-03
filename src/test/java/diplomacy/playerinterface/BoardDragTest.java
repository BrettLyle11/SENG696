package diplomacy.playerinterface;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import diplomacy.gamemaster.GameSetup;
import diplomacy.model.GameConfig;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderType;
import diplomacy.model.PersonalityAssignment;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.Territory;
import diplomacy.model.Unit;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Giving orders by dragging units on the map: what a drag from one territory to another means.
 * The panel is given a size and real mouse events, but is never put on the screen.
 */
class BoardDragTest {
    private static final Power SELF = Powers.create("Avaria", true);

    private MapSnapshot map;
    private BoardPanel panel;
    private final List<Order> given = new ArrayList<>();
    /** The human's two units. */
    private String first;
    private String second;

    @BeforeEach
    void drawABoard() {
        show(1);
    }

    private void show(long seed) {
        List<PersonalityAssignment> personalities = new ArrayList<>();
        for (String name : Powers.names()) {
            if (!name.equals(SELF.getName())) {
                personalities.add(new PersonalityAssignment(name, "Diplomat"));
            }
        }
        map = new GameSetup(new Random(seed)).createBoard(new GameConfig(6, SELF.getName(), personalities, 20))
            .snapshot();
        panel = new BoardPanel();
        panel.setSize(930, 620);
        panel.setSelf(SELF);
        panel.draw(map);
        panel.setOrdering(true);
        given.clear();
        panel.onOrder(given::add);
        List<Unit> units = map.unitsOf(SELF);
        first = units.get(0).getTerritoryId();
        second = units.get(1).getTerritoryId();
    }

    @Test
    void everyTerritoryIsFoundUnderItsOwnUnit() {
        // A drag starts and ends on the spot a unit is drawn at, so that spot must lie in its territory.
        final List<String> clicked = new ArrayList<>();
        panel.onClick(clicked::add);
        for (Territory territory : map.getTerritories()) {
            Point at = panel.centreOf(territory.getId());
            assertNotNull(at);
            clicked.clear();
            press(at);
            release(at);
            assertEquals(List.of(territory.getId()), clicked, "a click on the middle of " + territory.getName());
        }
    }

    @Test
    void draggingAUnitOntoAnEmptyNeighbourOrdersAMove() {
        String target = emptyNeighbour(first);
        drag(first, target);
        assertEquals(1, given.size());
        assertMove(given.get(0), first, target);
    }

    @Test
    void twoUnitsCanBeDraggedIntoTheSameTerritory() {
        String target = sharedEmptyNeighbour();
        drag(first, target);
        drag(second, target);
        assertEquals(2, given.size());
        assertMove(given.get(0), first, target);
        assertMove(given.get(1), second, target);
    }

    @Test
    void draggingAUnitOntoOneThatIsSetToMoveSupportsThatMove() {
        String target = sharedEmptyNeighbour();
        drag(first, target);
        // The window shows the board what has been planned so far.
        panel.setPlanned(given);
        drag(second, first);
        assertEquals(2, given.size());
        Order support = given.get(1);
        assertEquals(OrderType.SUPPORT, support.getType());
        assertEquals(second, support.getUnitTerritoryId());
        assertEquals(first, support.getSupportedTerritoryId());
        assertEquals(target, support.getTargetTerritoryId());
    }

    @Test
    void lettingAUnitGoWhereItStandsOrdersAHold() {
        Point at = panel.centreOf(first);
        press(at);
        move(new Point(at.x + 9, at.y));
        move(at);
        release(at);
        assertEquals(1, given.size());
        assertEquals(OrderType.HOLD, given.get(0).getType());
        assertEquals(first, given.get(0).getUnitTerritoryId());
    }

    @Test
    void aClickWithoutADragGivesNoOrder() {
        Point at = panel.centreOf(first);
        press(at);
        release(at);
        assertTrue(given.isEmpty());
    }

    @Test
    void aUnitCannotBeDraggedToATerritoryItDoesNotBorder() {
        String far = null;
        for (Territory territory : map.getTerritories()) {
            String id = territory.getId();
            if (!id.equals(first) && !map.adjacent(first, id) && map.unitAt(id) == null) {
                far = id;
            }
        }
        assertNotNull(far);
        drag(first, far);
        assertTrue(given.isEmpty());
    }

    @Test
    void onlyTheHumansOwnUnitsCanBeDragged() {
        Unit foreign = null;
        for (Unit unit : map.getUnits()) {
            if (!unit.getPower().equals(SELF)) {
                foreign = unit;
            }
        }
        assertNotNull(foreign);
        drag(foreign.getTerritoryId(), emptyNeighbour(foreign.getTerritoryId()));
        assertTrue(given.isEmpty());
    }

    @Test
    void nothingCanBeDraggedOutsideTheOrderPhase() {
        panel.setOrdering(false);
        drag(first, emptyNeighbour(first));
        assertTrue(given.isEmpty());
    }

    // ----- the board -----

    private String emptyNeighbour(String of) {
        for (String neighbour : map.neighbours(of)) {
            if (map.unitAt(neighbour) == null) {
                return neighbour;
            }
        }
        throw new AssertionError("no empty territory borders " + of);
    }

    /** An empty territory both units border, on the first generated board that has one. */
    private String sharedEmptyNeighbour() {
        for (long seed = 1; seed <= 40; seed++) {
            show(seed);
            for (String neighbour : map.neighbours(first)) {
                if (map.unitAt(neighbour) == null && map.adjacent(second, neighbour)) {
                    return neighbour;
                }
            }
        }
        throw new AssertionError("no board on which the two units border the same empty territory");
    }

    private static void assertMove(Order order, String from, String to) {
        assertEquals(OrderType.MOVE, order.getType());
        assertEquals(from, order.getUnitTerritoryId());
        assertEquals(to, order.getTargetTerritoryId());
    }

    // ----- the mouse -----

    private void drag(String from, String to) {
        Point start = panel.centreOf(from);
        Point end = panel.centreOf(to);
        press(start);
        move(new Point((start.x + end.x) / 2, (start.y + end.y) / 2));
        move(end);
        release(end);
    }

    private void press(Point at) {
        panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(),
            InputEvent.BUTTON1_DOWN_MASK, at.x, at.y, 1, false, MouseEvent.BUTTON1));
    }

    private void move(Point to) {
        panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_DRAGGED, System.currentTimeMillis(),
            InputEvent.BUTTON1_DOWN_MASK, to.x, to.y, 0, false, MouseEvent.NOBUTTON));
    }

    private void release(Point at) {
        panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0,
            at.x, at.y, 1, false, MouseEvent.BUTTON1));
    }
}
