package diplomacy.playerinterface;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import diplomacy.gamemaster.GameMasterAgent;
import diplomacy.logger.GameLog;
import diplomacy.logger.GameLogStore;
import diplomacy.logger.LoggerAgent;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderType;
import diplomacy.model.Unit;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.wrapper.AgentContainer;
import java.awt.Component;
import java.awt.Container;
import java.awt.Frame;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Plays a short game through the real window: the real Player Interface agent, Game Master,
 * Logger and AI Players, with this test pressing the buttons a human would. It checks UC 03
 * from the setup screen to the recap and back, and saves a picture of each stage under
 * target/gui-shots.
 */
class GuiPlayTest {
    private static final Path LOGS = Paths.get("target", "test-logs-gui");
    private static final Path SHOTS = Paths.get("target", "gui-shots");
    private static final int TURN_LIMIT = 4;

    private static AgentContainer main;

    @BeforeAll
    static void startPlatform() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the window needs a display");
        // The window is built but not put on screen, unless the tests are run with -Dgui.test.visible=true.
        System.setProperty(GameWindow.VISIBLE, System.getProperty("gui.test.visible", "false"));
        Files.createDirectories(SHOTS);
        if (Files.isDirectory(LOGS)) {
            try (Stream<Path> old = Files.list(LOGS)) {
                for (Path file : old.collect(Collectors.toList())) {
                    Files.delete(file);
                }
            }
        }
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        jade.core.Runtime runtime = jade.core.Runtime.instance();
        Profile profile = new ProfileImpl();
        profile.setParameter(Profile.MAIN_HOST, "localhost");
        profile.setParameter(Profile.LOCAL_HOST, "localhost");
        profile.setParameter(Profile.LOCAL_PORT, String.valueOf(port));
        profile.setParameter(Profile.NO_MTP, "true");
        profile.setParameter(Profile.FILE_DIR, "target" + java.io.File.separator);
        main = runtime.createMainContainer(profile);
        main.createNewAgent("gm", GameMasterAgent.class.getName(), new Object[0]).start();
        main.createNewAgent("logger", LoggerAgent.class.getName(), new Object[] {LOGS.toString()}).start();

        Profile second = new ProfileImpl(false);
        second.setParameter(Profile.MAIN_HOST, "localhost");
        second.setParameter(Profile.MAIN_PORT, String.valueOf(port));
        second.setParameter(Profile.LOCAL_HOST, "localhost");
        second.setParameter(Profile.CONTAINER_NAME, "Player");
        AgentContainer player = runtime.createAgentContainer(second);
        player.createNewAgent("player", PlayerInterfaceAgent.class.getName(), new Object[0]).start();
    }

    @AfterAll
    static void stopPlatform() throws Exception {
        if (main != null) {
            main.getPlatformController().kill();
        }
    }

    @Test
    void aGameCanBePlayedThroughTheWindow() throws Exception {
        final GameWindow window = awaitValue(() -> {
            for (Frame frame : Frame.getFrames()) {
                if (frame instanceof GameWindow) {
                    return (GameWindow) frame;
                }
            }
            return null;
        }, 20, "the game window");
        Thread.sleep(1500);
        shot(window, "1-setup");

        // UC 03 step 1: choose the settings and click Start.
        onSwing(() -> {
            all(window, JSpinner.class).get(0).setValue(TURN_LIMIT);
            return null;
        });
        click(window, "Start game");

        int proposalsSent = 0;
        int accepted = 0;
        int jointAttacks = 0;
        int reportsDismissed = 0;
        int playbacks = 0;
        for (int turn = 1; turn <= TURN_LIMIT; turn++) {
            // Steps 3 and 4: the board is shown and the negotiation phase opens the inbox.
            awaitLabel(window, "Negotiation phase", 30);
            assertEquals(turn, (int) onSwing(window::turn));
            if (turn == 1) {
                assertEquals(45, onSwing(() -> window.board().getTerritories().size()).intValue());
                shot(window, "2-negotiation-open");
            } else {
                // The turn just published is played back on the map: it leads up to the board now shown.
                final TurnAnimation film = onSwing(() -> all(window, BoardPanel.class).get(0).lastPlay());
                if (film != null) {
                    assertEquals(turn - 1, film.after.getTurn());
                    assertEquals(turn - 2, film.before.getTurn());
                    playbacks++;
                }
                // The report on last turn's agreements covers the tabs until it is dismissed.
                reportsDismissed += dismissReport(window, turn == 2 ? "4a-turn-report" : null) ? 1 : 0;
            }
            // Step 5: compose a proposal. The first message type is the non-aggression pact.
            for (int receiver = 0; receiver < 5; receiver++) {
                final int index = receiver;
                onSwing(() -> {
                    receiverChoice(window).setSelectedIndex(index);
                    return null;
                });
                click(window, "Send");
                proposalsSent++;
            }
            if (turn == 1) {
                // An inform is one-way: it is sent and noted in the inbox.
                choose(window, 1, 3);
                click(window, "Send");
                awaitLabel(window, "You told", 10);
                // Exception 5a: a message that cannot be sent is blocked, and the human is told why.
                // Nobody stands next to our units on turn 1, so nobody can be asked for support.
                choose(window, 1, 2);
                click(window, "Send");
                awaitLabel(window, "Not sent", 10);
                choose(window, 1, 0);
            }
            // Give the AI Players a moment to answer and to make their own offers.
            Thread.sleep(2600);
            // Step 6: accept whatever has been offered.
            accepted += clickAll(window, "Accept");
            Thread.sleep(300);
            if (turn == 2) {
                shot(window, "4-negotiation-turn-2");
            }
            // Step 8: end negotiations.
            click(window, "End Negotiations");

            // Step 9: the order phase opens the order panel, one row per unit.
            awaitLabel(window, "Order phase", 30);
            Thread.sleep(300);
            final MapSnapshot board = onSwing(window::board);
            final List<Unit> units = board.unitsOf(onSwing(window::self));
            // Send the first unit into an empty bordering territory, and with it a second unit
            // that borders the same territory if there is one: the two attack it together.
            final String first = units.isEmpty() ? null : units.get(0).getTerritoryId();
            String into = null;
            String with = null;
            if (first != null) {
                for (String neighbour : board.neighbours(first)) {
                    if (board.unitAt(neighbour) != null) {
                        continue;
                    }
                    if (into == null) {
                        into = neighbour;
                    }
                    for (Unit other : units.subList(1, units.size())) {
                        if (with == null && board.adjacent(other.getTerritoryId(), neighbour)) {
                            into = neighbour;
                            with = other.getTerritoryId();
                        }
                    }
                }
            }
            if (into != null) {
                final String target = into;
                final String partner = turn % 2 == 1 ? with : null;
                if (turn % 2 == 1) {
                    // On the map, by dragging the units, as a human would.
                    drag(window, first, target, turn == 1 ? "3a-dragging-a-unit" : null);
                    if (partner != null) {
                        drag(window, partner, target, null);
                        jointAttacks++;
                    }
                } else {
                    // Or without dragging: click the unit, then click where it goes.
                    onSwing(() -> {
                        OrderPanel orders = all(window, OrderPanel.class).get(0);
                        orders.boardClicked(first);
                        orders.boardClicked(target);
                        return null;
                    });
                }
                List<Order> planned = onSwing(() -> all(window, OrderPanel.class).get(0).readOrders());
                assertTrue(orders(planned, first, target), "the first unit should be set to move: " + planned);
                assertTrue(partner == null || orders(planned, partner, target),
                    "the second unit should be set to move into the same territory: " + planned);
            }
            if (turn == 1) {
                shot(window, "3-orders");
            }
            // Step 10: submit.
            click(window, "Submit orders");
            if (turn < TURN_LIMIT) {
                awaitLabel(window, "Turn <b>" + (turn + 1) + "</b>", 30);
            }
        }

        // Steps 14 and 15: the final board, the winner, then the recap.
        awaitLabel(window, "Game over", 30);
        awaitButton(window, "Back to setup", 30);
        Thread.sleep(500);
        shot(window, "5-recap");
        onSwing(() -> {
            displayed(window, JSlider.class).get(0).setValue(1);
            return null;
        });
        shot(window, "6-recap-replay-turn-1");

        assertTrue(proposalsSent > 0);
        assertTrue(playbacks > 0, "no turn was played back on the map");
        // The last turn's results are not published; its playback is worked out from the final board.
        final TurnAnimation last = onSwing(() -> all(window, BoardPanel.class).get(0).lastPlay());
        assertTrue(last == null || last.after.getTurn() == TURN_LIMIT);
        System.out.println("GUI game: " + proposalsSent + " proposals sent, " + accepted + " offers accepted, "
            + jointAttacks + " joint attacks ordered by dragging, " + reportsDismissed + " turn reports dismissed, "
            + playbacks + " turns played back on the map");

        // The log file of the game is complete.
        Path log;
        try (Stream<Path> files = Files.list(LOGS)) {
            log = files.filter(f -> f.getFileName().toString().endsWith(".json")).findFirst().orElse(null);
        }
        assertNotNull(log, "no game log was written");
        GameLog game = GameLogStore.load(log);
        assertTrue(game.isFinished());
        assertNotNull(game.getWinner());
        assertEquals(TURN_LIMIT, game.getTurns().size());
        assertFalse(game.getAgreements().isEmpty(), "the human's accepted proposals should be logged");

        // Dismissing the recap returns to the setup screen, ready for another game.
        click(window, "Back to setup");
        awaitButton(window, "Start game", 10);
        shot(window, "7-back-to-setup");

        // And another game starts cleanly from there.
        click(window, "Start game");
        awaitLabel(window, "Negotiation phase", 30);
        assertEquals(1, (int) onSwing(window::turn));
    }

    // ----- pressing buttons and reading the screen -----

    /**
     * Drags a unit across the map from its territory to another, with the mouse events a real
     * drag makes. If a name is given, a picture is taken while the unit is in the air.
     */
    private static void drag(final GameWindow window, final String from, final String to, String pictureName)
            throws Exception {
        final int held = InputEvent.BUTTON1_DOWN_MASK;
        final BoardPanel board = all(window, BoardPanel.class).get(0);
        final Point end = onSwing(() -> {
            Point start = board.centreOf(from);
            Point target = board.centreOf(to);
            assertNotNull(start, "the map is not drawn yet");
            assertNotNull(target, "the map is not drawn yet");
            long now = System.currentTimeMillis();
            board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_PRESSED, now, held, start.x, start.y, 1, false,
                MouseEvent.BUTTON1));
            board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_DRAGGED, now + 20, held,
                (start.x + target.x) / 2, (start.y + target.y) / 2, 0, false, MouseEvent.NOBUTTON));
            board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_DRAGGED, now + 40, held,
                target.x - 14, target.y - 10, 0, false, MouseEvent.NOBUTTON));
            return target;
        });
        if (pictureName != null) {
            shot(window, pictureName);
        }
        onSwing(() -> {
            board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0,
                end.x, end.y, 1, false, MouseEvent.BUTTON1));
            return null;
        });
    }

    /**
     * Waits a moment for the report on last turn's agreements and dismisses it, as a human
     * would. Returns false if no report came, which is the case when the human had no
     * agreements last turn.
     */
    private static boolean dismissReport(final GameWindow window, String pictureName) throws Exception {
        long deadline = System.currentTimeMillis() + 4000;
        while (System.currentTimeMillis() < deadline) {
            JButton dismiss = onSwing(() -> {
                for (JButton button : displayed(window, JButton.class)) {
                    if (TurnReportPanel.DISMISS.equals(button.getText())) {
                        return button;
                    }
                }
                return null;
            });
            if (dismiss != null) {
                if (pictureName != null) {
                    shot(window, pictureName);
                }
                final JButton button = dismiss;
                onSwing(() -> {
                    button.doClick(0);
                    return null;
                });
                return true;
            }
            Thread.sleep(100);
        }
        return false;
    }

    /** True if the orders send the unit in one territory into another. */
    private static boolean orders(List<Order> orders, String from, String to) {
        for (Order order : orders) {
            if (order.getType() == OrderType.MOVE && from.equals(order.getUnitTerritoryId())
                    && to.equals(order.getTargetTerritoryId())) {
                return true;
            }
        }
        return false;
    }

    private static JComboBox<?> receiverChoice(GameWindow window) {
        // The first drop-down list of the negotiation tab is "To".
        return all(all(window, NegotiationInboxPanel.class).get(0), JComboBox.class).get(0);
    }

    /** Picks an entry of one of the drop-down lists of the negotiation tab: 0 is "To", 1 is "Message". */
    private static void choose(final GameWindow window, final int list, final int entry) throws Exception {
        onSwing(() -> {
            all(all(window, NegotiationInboxPanel.class).get(0), JComboBox.class).get(list).setSelectedIndex(entry);
            return null;
        });
    }

    private static void click(final GameWindow window, final String text) throws Exception {
        final JButton button = awaitButton(window, text, 15);
        onSwing(() -> {
            button.doClick(0);
            return null;
        });
    }

    private static int clickAll(final GameWindow window, final String text) throws Exception {
        return onSwing(() -> {
            int clicked = 0;
            for (JButton button : displayed(window, JButton.class)) {
                if (text.equals(button.getText()) && button.isEnabled()) {
                    button.doClick(0);
                    clicked++;
                }
            }
            return clicked;
        });
    }

    private static JButton awaitButton(final GameWindow window, final String text, int seconds) throws Exception {
        return awaitValue(() -> onSwing(() -> {
            for (JButton button : displayed(window, JButton.class)) {
                if (text.equals(button.getText()) && button.isEnabled()) {
                    return button;
                }
            }
            return null;
        }), seconds, "an enabled button '" + text + "'");
    }

    private static void awaitLabel(final GameWindow window, final String text, int seconds) throws Exception {
        awaitValue(() -> onSwing(() -> {
            for (JLabel label : displayed(window, JLabel.class)) {
                if (label.getText() != null && label.getText().contains(text)) {
                    return label;
                }
            }
            return null;
        }), seconds, "a label containing '" + text + "'");
    }

    private static <T> T awaitValue(Callable<T> source, int seconds, String what) throws Exception {
        long deadline = System.currentTimeMillis() + seconds * 1000L;
        while (System.currentTimeMillis() < deadline) {
            T value = source.call();
            if (value != null) {
                return value;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("timed out waiting for " + what);
    }

    private static <T> T onSwing(final Callable<T> work) throws Exception {
        final AtomicReference<T> result = new AtomicReference<>();
        final AtomicReference<Exception> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Exception e) {
                failure.set(e);
            }
        });
        if (failure.get() != null) {
            throw failure.get();
        }
        return result.get();
    }

    /** Every component of a type under a container, shown or not. */
    private static <T extends Component> List<T> all(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        collect(root, type, found, false);
        return found;
    }

    /** The components of a type that are on the card and the tab currently showing. */
    private static <T extends Component> List<T> displayed(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        collect(root, type, found, true);
        return found;
    }

    private static <T extends Component> void collect(Container root, Class<T> type, List<T> found, boolean shownOnly) {
        for (Component child : root.getComponents()) {
            if (shownOnly && !child.isVisible()) {
                continue;
            }
            if (type.isInstance(child)) {
                found.add(type.cast(child));
            }
            if (child instanceof Container && !(child instanceof AbstractButton)) {
                collect((Container) child, type, found, shownOnly);
            }
        }
    }

    private static void shot(final GameWindow window, final String name) throws Exception {
        onSwing(() -> {
            Container content = window.getContentPane();
            // A window that is not on screen is not laid out again by itself when its content changes.
            content.validate();
            BufferedImage image = new BufferedImage(content.getWidth(), content.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            // Draw text the way the screen does, so that the picture shows what a player sees.
            Object hints = Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
            if (hints instanceof Map) {
                g.addRenderingHints((Map<?, ?>) hints);
            }
            content.printAll(g);
            g.dispose();
            ImageIO.write(image, "png", new File(SHOTS.toFile(), name + ".png"));
            return null;
        });
    }
}
