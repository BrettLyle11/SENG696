package diplomacy.playerinterface;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import diplomacy.gamemaster.GameSetup;
import diplomacy.model.Agreement;
import diplomacy.model.GameConfig;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.PersonalityAssignment;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.Proposal;
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import diplomacy.model.Unit;
import diplomacy.nationpower.OrderValidator;
import jade.gui.GuiEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What the human sees of its relations with the other powers: the turn's agreements beside the
 * map, the report on how last turn's agreements ended, and proposals made on the map itself.
 * The window is built but never put on the screen.
 */
class RelationsScreenTest {
    private static final Power SELF = Powers.create("Avaria", true);
    private static final Power FJORLAND = Powers.create("Fjorland", false);
    private static final Power BRENNMARK = Powers.create("Brennmark", false);
    private static final Power DRAKMOOR = Powers.create("Drakmoor", false);

    private final List<GuiEvent> events = new CopyOnWriteArrayList<>();
    private GameWindow window;
    private MapSnapshot board;
    private Relations relations;

    @BeforeEach
    void openAGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the window needs a display");
        System.setProperty(GameWindow.VISIBLE, "false");
        Files.createDirectories(Paths.get("target", "gui-shots"));
        List<PersonalityAssignment> personalities = new ArrayList<>();
        for (String name : Powers.names()) {
            if (!name.equals("Avaria")) {
                personalities.add(new PersonalityAssignment(name, "Diplomat"));
            }
        }
        board = new GameSetup(new Random(3)).createBoard(new GameConfig(6, "Avaria", personalities, 20)).snapshot();
        window = GameWindow.open(events::add, Arrays.asList("Diplomat"), new OrderValidator());
        window.showGame(SELF, Powers.forGame("Avaria"), 20, board);
        window.render(board);
        window.showPhase(Phase.NEGOTIATION, 2);
        relations = new Relations();
        relations.start(SELF, Powers.forGame("Avaria"));
    }

    @AfterEach
    void close() {
        if (window != null) {
            window.close();
        }
    }

    private String myUnit(int index) {
        return board.unitsOf(SELF).get(index).getTerritoryId();
    }

    private String emptyNeighbour(String of) {
        for (String neighbour : board.neighbours(of)) {
            if (board.unitAt(neighbour) == null) {
                return neighbour;
            }
        }
        throw new AssertionError("no empty territory borders " + of);
    }

    @Test
    void theTurnsAgreementsAreAlwaysInView() throws Exception {
        assertEquals(1, showing("None yet").size(), "a turn starts without agreements");

        String mine = myUnit(0);
        String target = emptyNeighbour(mine);
        String theirs = board.unitsOf(DRAKMOOR).get(0).getTerritoryId();
        relations.made(2, SELF, FJORLAND, Kind.ALLIANCE, null);
        relations.made(2, BRENNMARK, SELF, Kind.NON_AGGRESSION, null);
        relations.made(2, SELF, FJORLAND, Kind.SUPPORT, new SupportRequest(mine, target, 2));
        relations.made(2, DRAKMOOR, SELF, Kind.SUPPORT, new SupportRequest(theirs, theirs, 2));
        window.showRelations(relations.current(), relations.records(), relations.lastBreakers());

        assertEquals(0, showing("None yet").size());
        assertEquals(1, showing("Alliance</b> with").size());
        assertEquals(1, showing("Non-aggression pact</b> with").size());
        List<String> promised = showing("will <b>support your unit</b>");
        assertEquals(1, promised.size());
        assertTrue(promised.get(0).contains("Fjorland"), promised.get(0));
        assertTrue(promised.get(0).contains(board.territory(target).getName()), "the place is named: " + promised.get(0));
        assertEquals(1, showing("You promised to <b>support</b>").size());
        shot("10-agreements-this-turn");

        // An alliance broken during negotiation is struck out, with who broke it.
        Agreement notice = new Agreement("a1", 2, SELF, FJORLAND, Kind.ALLIANCE, null, Status.BROKEN);
        notice.setBrokenBy(FJORLAND);
        notice.setBrokenIn(Phase.NEGOTIATION);
        relations.broken(notice);
        window.showRelations(relations.current(), relations.records(), relations.lastBreakers());
        List<String> broken = showing("<strike>");
        assertEquals(1, broken.size());
        assertTrue(broken.get(0).contains("broke it"), broken.get(0));

        // The next turn starts clean.
        relations.newTurn();
        window.showRelations(relations.current(), relations.records(), relations.lastBreakers());
        assertEquals(1, showing("None yet").size());
    }

    @Test
    void theReportOnLastTurnSaysWhoBrokeWhatAndHasToBeDismissed() throws Exception {
        Agreement kept = new Agreement("a1", 1, SELF, FJORLAND, Kind.NON_AGGRESSION, null, Status.KEPT);
        Agreement betrayed = new Agreement("a2", 1, BRENNMARK, SELF, Kind.ALLIANCE, null, Status.BROKEN);
        betrayed.setBrokenBy(BRENNMARK);
        betrayed.setNote("Brennmark moved into " + board.territory(myUnit(0)).getName());
        betrayed.setBrokenIn(Phase.ORDER);
        Agreement mine = new Agreement("a3", 1, SELF, DRAKMOOR, Kind.NON_AGGRESSION, null, Status.BROKEN);
        mine.setBrokenBy(SELF);
        mine.setNote("Avaria moved into Drakmoor's land");
        mine.setBrokenIn(Phase.ORDER);
        List<Agreement> keptOnes = new ArrayList<>(Arrays.asList(kept));
        List<Agreement> brokenOnes = new ArrayList<>(Arrays.asList(betrayed, mine));

        assertTrue(displayed(JButton.class, "Send") != null, "the tabs are showing before the report comes");
        relations.reported(keptOnes, brokenOnes);
        window.showReport(1, keptOnes, brokenOnes, relations.records());
        window.showRelations(relations.current(), relations.records(), relations.lastBreakers());

        // The report covers the tabs until it is dismissed.
        assertNotNull(displayed(JButton.class, TurnReportPanel.DISMISS), "the report should be showing");
        assertTrue(displayed(JButton.class, "Send") == null, "the tabs are covered while the report shows");
        assertEquals(1, showing("how your agreements ended").size());
        assertEquals(1, showing("1 kept, 2 broken").size());
        List<String> theirs = showing("<b>broke</b> your <b>alliance</b>");
        assertEquals(1, theirs.size());
        assertTrue(theirs.get(0).contains("Brennmark"), theirs.get(0));
        assertTrue(theirs.get(0).contains("Brennmark moved into"), "the report says how: " + theirs.get(0));
        assertEquals(1, showing("<b>You broke</b>").size());
        assertEquals(1, showing("was kept").size());
        // The record so far names every power, with its kept and broken agreements.
        List<String> record = showing("you broke");
        assertEquals(1, record.size());
        assertTrue(record.get(0).contains("broke 1"), record.get(0));
        assertTrue(record.get(0).contains("kept 1"), record.get(0));
        assertTrue(record.get(0).contains("you broke 1"), record.get(0));
        assertTrue(record.get(0).contains("no agreements with you yet"), record.get(0));
        shot("11-turn-report");

        click(TurnReportPanel.DISMISS);
        assertTrue(displayed(JButton.class, TurnReportPanel.DISMISS) == null, "the report is gone once dismissed");
        assertNotNull(displayed(JButton.class, "Send"), "and the tabs are back");

        // The record is kept: one more betrayal by the same power adds to its count.
        assertEquals(1, relations.records().get(BRENNMARK).getBrokenByThem());
        assertEquals(1, relations.records().get(DRAKMOOR).getBrokenByMe());
        assertEquals(1, relations.records().get(FJORLAND).getKept());
        assertEquals(Arrays.asList(BRENNMARK), relations.lastBreakers());
    }

    @Test
    void aTurnWithNoAgreementsBringsNoReport() throws Exception {
        window.showReport(1, new ArrayList<>(), new ArrayList<>(), relations.records());
        assertTrue(displayed(JButton.class, TurnReportPanel.DISMISS) == null);
        assertNotNull(displayed(JButton.class, "Send"));
    }

    @Test
    void aProposalCanBeMadeOnTheMap() throws Exception {
        final BoardPanel map = all(window, BoardPanel.class).get(0);
        final JPopupMenu[] menu = new JPopupMenu[1];
        SwingUtilities.invokeAndWait(() -> menu[0] = map.proposalMenu(FJORLAND));
        press(menu[0], BoardPanel.PROPOSE_ALLIANCE);
        Proposal alliance = lastProposal();
        assertEquals(Kind.ALLIANCE, alliance.getKind());
        assertEquals(FJORLAND, alliance.getTo());
        assertEquals(SELF, alliance.getFrom());

        press(menu[0], BoardPanel.PROPOSE_PACT);
        assertEquals(Kind.NON_AGGRESSION, lastProposal().getKind());
    }

    @Test
    void askingForSupportLightsUpThePlacesItCouldGoTo() throws Exception {
        final BoardPanel map = all(window, BoardPanel.class).get(0);
        // Find a power that could support the human somewhere on this board.
        Power helper = null;
        Map<String, List<SupportRequest>> options = Collections.emptyMap();
        for (Power power : Powers.forGame("Avaria")) {
            if (!power.equals(SELF) && !map.supportsToAskOf(power).isEmpty()) {
                helper = power;
                options = map.supportsToAskOf(power);
                break;
            }
        }
        if (helper == null) {
            // Nobody stands close enough on the opening board, so move a foreign unit next to one of ours.
            String mine = myUnit(0);
            String beside = emptyNeighbour(mine);
            List<Unit> units = new ArrayList<>(board.getUnits());
            Unit moved = board.unitsOf(FJORLAND).get(0);
            units.remove(moved);
            units.add(new Unit(FJORLAND, beside));
            board = new MapSnapshot(board.getTurn(), board.getTerritories(), units, board.getOwnership());
            window.render(board);
            window.showPhase(Phase.NEGOTIATION, 2);
            flush();
            helper = FJORLAND;
            options = map.supportsToAskOf(FJORLAND);
        }
        assertFalse(options.isEmpty(), "there should be something to ask " + helper + " for");
        for (Map.Entry<String, List<SupportRequest>> option : options.entrySet()) {
            for (SupportRequest request : option.getValue()) {
                // Every option is a move of one of our units, or its hold, that the power borders.
                assertEquals(SELF, board.unitAt(request.getMoverTerritoryId()).getPower());
                assertEquals(option.getKey(), request.isHold() ? request.getMoverTerritoryId()
                    : request.getTargetTerritoryId());
                boolean reachable = false;
                for (Unit unit : board.unitsOf(helper)) {
                    reachable |= board.adjacent(unit.getTerritoryId(), option.getKey());
                }
                assertTrue(reachable, helper + " has no unit bordering " + option.getKey());
            }
        }

        final Power from = helper;
        final Map<String, List<SupportRequest>> lit = options;
        SwingUtilities.invokeAndWait(() -> map.startPicking(from, lit));
        assertTrue(map.isPicking());
        shot("12-asking-for-support");

        // A click on a lit territory with one possible request sends that request.
        String chosen = null;
        for (Map.Entry<String, List<SupportRequest>> option : options.entrySet()) {
            if (option.getValue().size() == 1) {
                chosen = option.getKey();
                break;
            }
        }
        assertNotNull(chosen, "no lit territory with a single request: " + options);
        final SupportRequest expected = options.get(chosen).get(0);
        final String target = chosen;
        SwingUtilities.invokeAndWait(() -> {
            Point at = map.centreOf(target);
            map.dispatchEvent(new MouseEvent(map, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(),
                InputEvent.BUTTON1_DOWN_MASK, at.x, at.y, 1, false, MouseEvent.BUTTON1));
        });
        assertFalse(map.isPicking(), "picking ends once a place is chosen");
        Proposal sent = lastProposal();
        assertEquals(Kind.SUPPORT, sent.getKind());
        assertEquals(helper, sent.getTo());
        assertEquals(expected, sent.getSupport());
    }

    // ----- reading the screen -----

    private Proposal lastProposal() throws Exception {
        flush();
        GuiEvent last = null;
        for (GuiEvent event : events) {
            if (event.getType() == GameWindow.PROPOSE) {
                last = event;
            }
        }
        assertNotNull(last, "no proposal was posted");
        return (Proposal) last.getParameter(0);
    }

    private static void press(final JPopupMenu menu, final String text) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (Component item : menu.getComponents()) {
                if (item instanceof JMenuItem && text.equals(((JMenuItem) item).getText())) {
                    ((JMenuItem) item).doClick(0);
                    return;
                }
            }
            throw new AssertionError("no menu entry '" + text + "'");
        });
    }

    private void click(final String text) throws Exception {
        final JButton button = displayed(JButton.class, text);
        assertNotNull(button, "no button '" + text + "' on screen");
        SwingUtilities.invokeAndWait(() -> button.doClick(0));
        flush();
    }

    /** The texts of the labels on screen that contain a phrase. */
    private List<String> showing(final String phrase) throws Exception {
        flush();
        final List<String> found = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            for (JLabel label : collect(window.getContentPane(), JLabel.class, true, new ArrayList<>())) {
                if (label.getText() != null && label.getText().contains(phrase)) {
                    found.add(label.getText());
                }
            }
        });
        return found;
    }

    /** The component of a type with this text that is on screen, or null. */
    private <T extends AbstractButton> T displayed(final Class<T> type, final String text) throws Exception {
        flush();
        final List<T> found = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            for (T button : collect(window.getContentPane(), type, true, new ArrayList<>())) {
                if (text.equals(button.getText())) {
                    found.add(button);
                }
            }
        });
        return found.isEmpty() ? null : found.get(0);
    }

    private static <T extends Component> List<T> all(Container root, Class<T> type) {
        return collect(root, type, false, new ArrayList<>());
    }

    private static <T extends Component> List<T> collect(Container root, Class<T> type, boolean shownOnly, List<T> found) {
        for (Component child : root.getComponents()) {
            if (shownOnly && !child.isVisible()) {
                continue;
            }
            if (type.isInstance(child)) {
                found.add(type.cast(child));
            }
            if (child instanceof Container && !(child instanceof AbstractButton)) {
                collect((Container) child, type, shownOnly, found);
            }
        }
        return found;
    }

    private static void flush() throws Exception {
        SwingUtilities.invokeAndWait(() -> { });
    }

    private void shot(final String name) throws Exception {
        flush();
        SwingUtilities.invokeAndWait(() -> {
            Container content = window.getContentPane();
            content.validate();
            BufferedImage image = new BufferedImage(content.getWidth(), content.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            Object hints = Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
            if (hints instanceof Map) {
                g.addRenderingHints((Map<?, ?>) hints);
            }
            content.printAll(g);
            g.dispose();
            try {
                ImageIO.write(image, "png", new File(Paths.get("target", "gui-shots").toFile(), name + ".png"));
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        });
    }
}
