package diplomacy.playerinterface;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import diplomacy.gamemaster.Adjudicator;
import diplomacy.gamemaster.GameSetup;
import diplomacy.gamemaster.MapModel;
import diplomacy.model.GameConfig;
import diplomacy.model.GameRecap;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderResult;
import diplomacy.model.Outcome;
import diplomacy.model.PersonalityAssignment;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.Territory;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import diplomacy.model.UnitChange;
import diplomacy.nationpower.OrderValidator;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import javax.imageio.ImageIO;
import javax.swing.JSlider;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

/**
 * The playback of a turn on the map: units slide to where they moved, units that were stopped
 * bounce back, supports go out as shields, and units that lost are taken off the board. The
 * turns are resolved by the real Adjudicator, so the playback is checked against what the
 * Game Master would publish.
 */
class TurnPlaybackTest {
    private static final Power RED = new Power("Avaria", "red", true);
    private static final Power BLUE = new Power("Brennmark", "blue", false);
    private static final Power GOLD = new Power("Castellane", "gold", false);
    private static final Path SHOTS = Paths.get("target", "gui-shots");
    /** The radius of a token in the hand-made scenes. */
    private static final double TOKEN = 15;

    /**
     * A small board laid out by hand, 100 apart:
     * <pre>
     *   a - b - c - e
     *       |   |
     *   f - d   g
     * </pre>
     */
    private static final Map<String, double[]> PLACES = new HashMap<>();

    static {
        PLACES.put("a", new double[] {0, 0});
        PLACES.put("b", new double[] {100, 0});
        PLACES.put("c", new double[] {200, 0});
        PLACES.put("e", new double[] {300, 0});
        PLACES.put("f", new double[] {0, 100});
        PLACES.put("d", new double[] {100, 100});
        PLACES.put("g", new double[] {200, 100});
    }

    private static final Function<String, double[]> WHERE = PLACES::get;

    private MapModel model;
    private MapSnapshot before;
    private MapSnapshot after;
    private TurnResult results;
    private TurnAnimation film;

    // ----- the hand-made scenes -----

    @Test
    void aUnitThatMovesSlidesFromItsTerritoryToTheNext() {
        board();
        unit(RED, "a");
        play(RED, Order.move("a", "b"));
        TurnAnimation.Piece mover = piece("a");
        double[] acts = film.acts();

        assertTrue(mover.moved);
        assertAt(0, 0, film.pose(mover, 0, WHERE, TOKEN));
        TurnAnimation.Pose halfway = film.pose(mover, TurnAnimation.LEAD + TurnAnimation.MARCH / 2, WHERE, TOKEN);
        assertAt(50, 0, halfway);
        assertAt(100, 0, film.pose(mover, acts[1], WHERE, TOKEN));
        assertAt(100, 0, film.pose(mover, film.length(), WHERE, TOKEN));
        assertTrue(film.shields.isEmpty());
        assertTrue(film.flashes(acts[1], WHERE, TOKEN).isEmpty(), "nothing clashes when a unit walks into empty land");
    }

    @Test
    void aUnitThatIsStoppedRunsIntoTheDefenderAndBouncesBackHome() {
        board();
        unit(RED, "a");
        unit(BLUE, "b");
        play(RED, Order.move("a", "b"), BLUE, Order.hold("b"));
        TurnAnimation.Piece mover = piece("a");
        assertEquals(Outcome.BOUNCE, results.resultFor("a").getOutcome());
        assertTrue(mover.stopped);
        assertEquals(TurnAnimation.Clash.OCCUPIED, mover.clash);

        double start = TurnAnimation.LEAD;
        double impact = start + TurnAnimation.MARCH * TurnAnimation.IMPACT;
        TurnAnimation.Pose hit = film.pose(mover, impact, WHERE, TOKEN);
        // At the moment of impact the two tokens touch: their middles are two radii apart.
        assertEquals(100 - 2 * TOKEN, hit.x, 1.5);
        assertEquals(1, film.flashes(impact + 0.01, WHERE, TOKEN).size(), "the clash flashes");

        // Thrown back, it reaches home and bounces off it before it comes to rest.
        double firstLanding = impact + TurnAnimation.MARCH * (1 - TurnAnimation.IMPACT) / 2.75;
        double topOfBounce = impact + TurnAnimation.MARCH * (1 - TurnAnimation.IMPACT) * 1.5 / 2.75;
        assertEquals(0, film.pose(mover, firstLanding, WHERE, TOKEN).x, 0.5);
        assertTrue(film.pose(mover, topOfBounce, WHERE, TOKEN).x > 10, "it bounces up again after landing");
        assertAt(0, 0, film.pose(mover, start + TurnAnimation.MARCH, WHERE, TOKEN));
        // The defender never moves.
        assertAt(100, 0, film.pose(piece("b"), impact, WHERE, TOKEN));
    }

    @Test
    void unitsAttackingEachOtherMeetHalfway() {
        board();
        unit(RED, "a");
        unit(BLUE, "b");
        play(RED, Order.move("a", "b"), BLUE, Order.move("b", "a"));
        double impact = TurnAnimation.LEAD + TurnAnimation.MARCH * TurnAnimation.IMPACT;
        TurnAnimation.Pose red = film.pose(piece("a"), impact, WHERE, TOKEN);
        TurnAnimation.Pose blue = film.pose(piece("b"), impact, WHERE, TOKEN);
        assertEquals(TurnAnimation.Clash.HEAD_ON, piece("a").clash);
        assertTrue(red.x < 50 && blue.x > 50, "neither passes the other");
        assertEquals(2 * TOKEN, blue.x - red.x, 2, "their tokens touch in the middle");
    }

    @Test
    void aSupportGoesOutAsAShieldAndTravelsWithTheUnitItBacks() {
        board();
        unit(RED, "a");
        unit(RED, "d");
        unit(BLUE, "b");
        play(RED, Order.move("a", "b"), Order.supportMove("d", "a", "b"), BLUE, Order.hold("b"));
        assertEquals(Outcome.SUCCESS, results.resultFor("a").getOutcome());
        assertEquals(Outcome.DISLODGED, results.resultFor("b").getOutcome());
        assertEquals(1, film.shields.size());
        TurnAnimation.Shield shield = film.shields.get(0);
        double[] acts = film.acts();

        assertTrue(shield.counted);
        assertEquals(RED, shield.bearer.power);
        assertNull(film.pose(shield, 0, WHERE, TOKEN), "no shield before the supports go out");
        // It leaves the supporter in d...
        TurnAnimation.Pose raised = film.pose(shield, TurnAnimation.LEAD + 0.1, WHERE, TOKEN);
        assertTrue(Math.hypot(raised.x - 100, raised.y - 100) < 1.5 * TOKEN, "the shield starts on the unit that gives it");
        // ...is with the attacker in a by the time the march starts...
        TurnAnimation.Pose carried = film.pose(shield, acts[0], WHERE, TOKEN);
        assertTrue(Math.hypot(carried.x, carried.y) < 1.5 * TOKEN, "the shield is on the unit it backs");
        assertFalse(carried.broken);
        // ...and goes into b with it.
        TurnAnimation.Pose arrived = film.pose(shield, acts[1], WHERE, TOKEN);
        assertTrue(Math.hypot(arrived.x - 100, arrived.y) < 1.5 * TOKEN, "the shield travels with the unit");
        assertNull(film.pose(shield, acts[2], WHERE, TOKEN), "the shields are put away once the fighting is over");
    }

    @Test
    void aUnitThatLosesItsTerritoryIsKnockedOffTheBoard() {
        board();
        unit(RED, "a");
        unit(RED, "d");
        unit(BLUE, "b");
        play(RED, Order.move("a", "b"), Order.supportMove("d", "a", "b"), BLUE, Order.hold("b"));
        TurnAnimation.Piece loser = piece("b");
        double[] acts = film.acts();

        assertTrue(loser.destroyed);
        assertEquals("a", loser.struckFrom);
        assertAt(100, 0, film.pose(loser, acts[0], WHERE, TOKEN));
        TurnAnimation.Pose going = film.pose(loser, acts[1] + TurnAnimation.AFTERMATH / 2, WHERE, TOKEN);
        assertTrue(going.x > 105, "it is shoved on the way the attack came, away from a");
        assertTrue(going.alpha < 0.6 && going.scale < 1);
        assertNull(film.pose(loser, acts[2], WHERE, TOKEN), "it is gone by the end of the aftermath");
        assertTrue(film.landShift(acts[0]) == 0 && film.landShift(acts[2]) == 1, "the land changes colour as it is taken");
    }

    @Test
    void aSupportThatIsCutBreaksWhereItStands() {
        board();
        unit(RED, "a");
        unit(RED, "d");
        unit(BLUE, "b");
        unit(GOLD, "f");
        play(RED, Order.move("a", "b"), Order.supportMove("d", "a", "b"), BLUE, Order.hold("b"),
            GOLD, Order.move("f", "d"));
        assertEquals(Outcome.VOID, results.resultFor("d").getOutcome());
        TurnAnimation.Shield shield = film.shields.get(0);
        double[] acts = film.acts();

        assertFalse(shield.counted);
        TurnAnimation.Pose late = film.pose(shield, TurnAnimation.LEAD + TurnAnimation.RALLY * 0.5, WHERE, TOKEN);
        assertTrue(late.broken);
        assertTrue(Math.hypot(late.x - 100, late.y - 100) < 1.5 * TOKEN, "a broken shield never leaves its unit");
        assertNull(film.pose(shield, acts[0], WHERE, TOKEN));
        // Without the support the attack is one against one, and bounces.
        assertTrue(piece("a").stopped);
    }

    @Test
    void aTurnInWhichEveryUnitHoldsHasNothingToPlay() {
        board();
        unit(RED, "a");
        unit(BLUE, "c");
        play(RED, Order.hold("a"), BLUE, Order.hold("c"));
        assertTrue(film.isEmpty());
        assertEquals(0, film.length(), 1e-9);
    }

    @Test
    void newUnitsAppearAndDisbandedUnitsLeaveAfterTheMoves() {
        board();
        unit(RED, "a");
        unit(BLUE, "c");
        before = model.snapshot();
        Adjudicator adjudicator = new Adjudicator();
        adjudicator.onOrders(RED, Arrays.asList(Order.move("a", "b")));
        results = adjudicator.adjudicate(model);
        // The adjustment: Avaria is given a unit in d and Brennmark loses the one in c.
        model.placeUnit(RED, "d");
        model.removeUnit("c");
        results.setUnitChanges(Arrays.asList(new UnitChange("d", true), new UnitChange("c", false)));
        after = model.snapshot();
        film = TurnAnimation.of(before, after, results);
        double[] acts = film.acts();

        TurnAnimation.Piece recruit = null;
        for (TurnAnimation.Piece piece : film.pieces) {
            recruit = piece.recruited ? piece : recruit;
        }
        assertNotNull(recruit);
        assertEquals(RED, recruit.power);
        assertNull(film.pose(recruit, acts[2], WHERE, TOKEN), "a new unit is not there until the muster");
        TurnAnimation.Pose there = film.pose(recruit, film.length(), WHERE, TOKEN);
        assertAt(100, 100, there);
        assertEquals(1, there.scale, 1e-6);
        TurnAnimation.Piece disbanded = piece("c");
        assertTrue(disbanded.disbanded);
        assertEquals(1, film.pose(disbanded, acts[2], WHERE, TOKEN).alpha, 1e-6);
        assertNull(film.pose(disbanded, film.length(), WHERE, TOKEN));
        assertEquals(acts[2] + TurnAnimation.MUSTER, film.length(), 1e-9);
    }

    @Test
    void theLastTurnIsWorkedOutFromTheBoardsOnEitherSideOfIt() {
        // c and d both border b, but only c borders e. Units leave c and d and turn up in b and e:
        // the one from c must be the one in e, though b is nearer the front of its list.
        board();
        unit(RED, "c");
        unit(RED, "d");
        unit(BLUE, "a");
        unit(GOLD, "g");
        before = model.snapshot();
        Adjudicator adjudicator = new Adjudicator();
        adjudicator.onOrders(RED, Arrays.asList(Order.move("c", "e"), Order.move("d", "b")));
        adjudicator.onOrders(GOLD, Arrays.asList(Order.move("g", "c")));
        adjudicator.adjudicate(model);
        model.removeUnit("a");
        model.placeUnit(BLUE, "f");
        after = model.snapshot();

        TurnResult inferred = TurnAnimation.infer(before, after);
        assertEquals(after.getTurn(), inferred.getTurn());
        assertMoved(inferred, "c", "e");
        assertMoved(inferred, "d", "b");
        assertMoved(inferred, "g", "c");
        // Brennmark's unit in a is gone and nobody stands there; a unit of its turned up in f, which a does not border.
        List<String> changes = new ArrayList<>();
        for (UnitChange change : inferred.getUnitChanges()) {
            changes.add((change.getAdded() ? "+" : "-") + change.getTerritoryId());
        }
        assertEquals(Arrays.asList("-a", "+f"), changes);
        assertFalse(TurnAnimation.of(before, after, inferred).isEmpty());
    }

    @Test
    void aUnitMissingFromTheLastBoardWhereAnotherNowStandsWasBeaten() {
        board();
        unit(RED, "a");
        unit(RED, "d");
        unit(BLUE, "b");
        play(RED, Order.move("a", "b"), Order.supportMove("d", "a", "b"), BLUE, Order.hold("b"));
        TurnResult inferred = TurnAnimation.infer(before, after);
        assertMoved(inferred, "a", "b");
        assertEquals(Outcome.DISLODGED, inferred.resultFor("b").getOutcome());
        assertTrue(inferred.getUnitChanges().isEmpty());
    }

    // ----- on the map -----

    @Test
    void theMapPlaysATurnBackAndCanPlayItAgain() throws Exception {
        final Scene scene = Scene.onTheRealMap();
        SwingUtilities.invokeAndWait(() -> {
            BoardPanel panel = new BoardPanel();
            panel.setSize(930, 620);
            panel.setSelf(scene.self);
            panel.draw(scene.after);
            panel.highlight(scene.results);
            assertNull(panel.replayButton(), "there is nothing to replay before a turn has been played");

            panel.play(scene.before, scene.after, scene.results);
            // The panel is not on the screen, so nothing moves by itself.
            assertFalse(panel.isPlaying());
            assertNotNull(panel.lastPlay());
            Rectangle button = panel.replayButton();
            assertNotNull(button, "the turn can be played again");

            press(panel, new Point(button.x + button.width / 2, button.y + button.height / 2));
            assertTrue(panel.isPlaying(), "a click on the button plays the turn again");
            assertNull(panel.replayButton(), "no replay button while the turn is playing");
            press(panel, new Point(400, 300));
            assertFalse(panel.isPlaying(), "a click on the map skips to the end");

            // Giving orders is done on the board as it is.
            panel.replay();
            panel.setOrdering(true);
            assertFalse(panel.isPlaying());
            assertNull(panel.replayButton());
            panel.setOrdering(false);

            // A different board has nothing to do with the turn that was played.
            panel.replay();
            panel.draw(scene.before);
            assertFalse(panel.isPlaying());
            assertNull(panel.replayButton());
            panel.draw(scene.after);
            assertNotNull(panel.replayButton());

            panel.clear();
            assertNull(panel.lastPlay());
        });
    }

    @Test
    void theTurnThatEndsTheGameIsPlayedBackAndTheRecapDoesNotCutItShort() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the window needs a display");
        System.setProperty(GameWindow.VISIBLE, "false");
        final Scene scene = Scene.onTheRealMap();
        final GameWindow window = GameWindow.open(event -> { }, Arrays.asList("Diplomat"), new OrderValidator());
        try {
            window.showGame(scene.self, Powers.forGame("Avaria"), 20, scene.before);
            window.render(scene.before);
            window.showPhase(Phase.ORDER, 1);
            // The game ends: the final board arrives, without the results of the turn.
            window.render(scene.after);
            window.showGameOver(scene.self);
            SwingUtilities.invokeAndWait(() -> {
                BoardPanel map = find(window, BoardPanel.class);
                TurnAnimation film = map.lastPlay();
                assertNotNull(film, "the last turn is played back from the two boards");
                assertEquals(scene.before.getTurn(), film.before.getTurn());
                assertEquals(scene.after.getTurn(), film.after.getTurn());
                boolean moved = false;
                boolean destroyed = false;
                boolean recruited = false;
                for (TurnAnimation.Piece piece : film.pieces) {
                    moved |= piece.moved;
                    destroyed |= piece.destroyed;
                    recruited |= piece.recruited;
                }
                assertTrue(moved && destroyed && recruited, "moves, losses and new units are told from the boards");
                // The window is not on the screen, so the playback is started by hand.
                map.replay();
            });
            // The Logger's recap follows at once and sets its slider to the last turn.
            GameRecap recap = new GameRecap();
            recap.setWinner(scene.self);
            recap.setMapPerTurn(Arrays.asList(scene.before, scene.after));
            recap.setAgreements(new ArrayList<>());
            recap.setReports(new ArrayList<>());
            window.showRecap(recap);
            SwingUtilities.invokeAndWait(() -> {
                BoardPanel map = find(window, BoardPanel.class);
                assertTrue(map.isPlaying(), "the recap must not cut the playback of the last turn short");
                // Looking at an earlier board does end it.
                find(window, JSlider.class).setValue(0);
                assertFalse(map.isPlaying());
                assertNull(map.replayButton());
                find(window, JSlider.class).setValue(1);
                assertNotNull(map.replayButton(), "back on the last board, the last turn can be played again");
            });
        } finally {
            window.close();
        }
    }

    @Test
    void picturesOfATurnBeingPlayedBack() throws Exception {
        final Scene scene = Scene.onTheRealMap();
        Files.createDirectories(SHOTS);
        final List<BufferedImage> frames = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            BoardPanel panel = new BoardPanel();
            panel.setSize(930, 620);
            panel.setSelf(scene.self);
            panel.draw(scene.after);
            panel.highlight(scene.results);
            panel.play(scene.before, scene.after, scene.results);
            double[] acts = panel.lastPlay().acts();
            double marchStart = acts[0];
            double[] moments = {
                0,
                TurnAnimation.LEAD + TurnAnimation.RALLY * 0.45,
                acts[0],
                marchStart + TurnAnimation.MARCH * 0.3,
                marchStart + TurnAnimation.MARCH * (TurnAnimation.IMPACT + 0.06),
                marchStart + TurnAnimation.MARCH * 0.78,
                acts[1] + TurnAnimation.AFTERMATH * 0.4,
                acts[2] + TurnAnimation.MUSTER * 0.45,
            };
            for (double moment : moments) {
                panel.freezeAt(moment);
                assertTrue(panel.isPlaying());
                frames.add(picture(panel));
            }
            panel.stopPlaying();
            frames.add(picture(panel));
        });
        String[] names = {"start", "shields-going-out", "shields-in-place", "marching", "impact", "bouncing-back",
            "aftermath", "muster", "done"};
        for (int i = 0; i < frames.size(); i++) {
            ImageIO.write(frames.get(i), "png", new File(SHOTS.toFile(), "13-playback-" + (i + 1) + "-" + names[i] + ".png"));
        }
        // Every moment looks different from the one before it: something is moving all the way through.
        for (int i = 1; i < frames.size(); i++) {
            assertTrue(differ(frames.get(i - 1), frames.get(i)), names[i] + " looks the same as " + names[i - 1]);
        }
    }

    // ----- helpers -----

    private void board() {
        String[] borders = {"a-b", "b-c", "c-e", "b-d", "c-g", "f-d"};
        Map<String, List<String>> neighbours = new LinkedHashMap<>();
        for (String id : new String[] {"a", "b", "c", "d", "e", "f", "g"}) {
            neighbours.put(id, new ArrayList<>());
        }
        for (String border : borders) {
            String[] ends = border.split("-");
            neighbours.get(ends[0]).add(ends[1]);
            neighbours.get(ends[1]).add(ends[0]);
        }
        model = new MapModel();
        for (Power power : Arrays.asList(RED, BLUE, GOLD)) {
            model.addPower(power);
        }
        for (Map.Entry<String, List<String>> entry : neighbours.entrySet()) {
            model.addTerritory(new Territory(entry.getKey(), entry.getKey().toUpperCase(), false, entry.getValue()));
        }
    }

    private void unit(Power power, String territory) {
        model.placeUnit(power, territory);
        model.setOwner(territory, power);
    }

    /** Has the Adjudicator resolve a turn in which each power gives the orders listed after it. */
    private void play(Object... powersAndOrders) {
        before = model.snapshot();
        results = adjudicate(model, powersAndOrders);
        after = model.snapshot();
        film = TurnAnimation.of(before, after, results);
    }

    private static TurnResult adjudicate(MapModel model, Object... powersAndOrders) {
        Adjudicator adjudicator = new Adjudicator();
        Map<Power, List<Order>> lists = new LinkedHashMap<>();
        Power current = null;
        for (Object item : powersAndOrders) {
            if (item instanceof Power) {
                current = (Power) item;
                lists.computeIfAbsent(current, k -> new ArrayList<>());
            } else {
                lists.get(current).add((Order) item);
            }
        }
        for (Map.Entry<Power, List<Order>> entry : lists.entrySet()) {
            adjudicator.onOrders(entry.getKey(), entry.getValue());
        }
        return adjudicator.adjudicate(model);
    }

    /** The unit that stood in a territory when the orders were given. */
    private TurnAnimation.Piece piece(String from) {
        for (TurnAnimation.Piece piece : film.pieces) {
            if (piece.from.equals(from) && !piece.recruited) {
                return piece;
            }
        }
        throw new AssertionError("no unit stood in " + from);
    }

    private static void assertAt(double x, double y, TurnAnimation.Pose pose) {
        assertNotNull(pose);
        assertEquals(x, pose.x, 0.5);
        assertEquals(y, pose.y, 0.5);
    }

    private static void assertMoved(TurnResult results, String from, String to) {
        OrderResult result = results.resultFor(from);
        assertNotNull(result, "no result for the unit in " + from);
        assertEquals(Order.move(from, to), result.getOrder());
        assertEquals(Outcome.SUCCESS, result.getOutcome());
    }

    private static void press(BoardPanel panel, Point at) {
        panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(),
            InputEvent.BUTTON1_DOWN_MASK, at.x, at.y, 1, false, MouseEvent.BUTTON1));
        panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0,
            at.x, at.y, 1, false, MouseEvent.BUTTON1));
    }

    /** The first component of a type inside a window. */
    private static <T extends Component> T find(Container root, Class<T> type) {
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof Container) {
                T found = find((Container) child, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static BufferedImage picture(BoardPanel panel) {
        BufferedImage image = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        panel.paint(g);
        g.dispose();
        return image;
    }

    private static boolean differ(BufferedImage a, BufferedImage b) {
        for (int x = 0; x < a.getWidth(); x++) {
            for (int y = 0; y < a.getHeight(); y++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * A turn on the game's own map with a bit of everything in it: a supported attack that takes
     * a territory, two units stopping each other at an empty one, a support that is cut, an
     * attack that bounces off a defender, two units attacking each other, a plain move, and an
     * adjustment of the armies.
     */
    private static final class Scene {
        Power self;
        MapSnapshot before;
        MapSnapshot after;
        TurnResult results;

        static Scene onTheRealMap() {
            for (long seed = 1; seed <= 40; seed++) {
                Scene scene = tryOn(seed);
                if (scene != null) {
                    return scene;
                }
            }
            throw new AssertionError("no board had room for the scene");
        }

        private static Scene tryOn(long seed) {
            List<Power> powers = Powers.forGame("Avaria");
            List<PersonalityAssignment> personalities = new ArrayList<>();
            for (Power power : powers) {
                if (!power.getIsHuman()) {
                    personalities.add(new PersonalityAssignment(power.getName(), "Diplomat"));
                }
            }
            MapModel model = new GameSetup(new Random(seed)).createBoard(new GameConfig(powers.size(), "Avaria",
                personalities, 20));
            for (Unit unit : new ArrayList<>(model.units())) {
                model.removeUnit(unit.getTerritoryId());
            }
            Power self = powers.get(0);
            Power second = powers.get(1);
            Power third = powers.get(2);
            Power fourth = powers.get(3);
            Power fifth = powers.get(4);
            Set<String> used = new HashSet<>();
            List<String> ids = new ArrayList<>(model.territoryIds());

            // A supported attack: self moves x into t, where the second power holds, with support from s.
            String[] attack = star(model, ids, used, 2);
            // A stand-off: the third and fourth powers both move into the empty e.
            String[] standOff = attack == null ? null : star(model, ids, used, 2);
            // A cut support: the fifth power attacks t2 from m with support from s2, which the third power attacks from c.
            String[] cut = standOff == null ? null : cutSupport(model, ids, used);
            // Head on: the second and fourth powers attack each other.
            String[] headOn = cut == null ? null : star(model, ids, used, 1);
            // A plain move by self, into empty land.
            String[] stroll = headOn == null ? null : star(model, ids, used, 1);
            // Somewhere for a new unit.
            String[] spare = stroll == null ? null : star(model, ids, used, 0);
            if (spare == null) {
                return null;
            }
            place(model, self, attack[1]);
            place(model, self, attack[2]);
            place(model, second, attack[0]);
            place(model, third, standOff[1]);
            place(model, fourth, standOff[2]);
            place(model, second, cut[0]);
            place(model, fifth, cut[1]);
            place(model, fifth, cut[2]);
            place(model, third, cut[3]);
            place(model, second, headOn[0]);
            place(model, fourth, headOn[1]);
            place(model, self, stroll[0]);

            Scene scene = new Scene();
            scene.self = self;
            scene.before = model.snapshot();
            scene.results = adjudicate(model,
                self, Order.move(attack[1], attack[0]), Order.supportMove(attack[2], attack[1], attack[0]),
                Order.move(stroll[0], stroll[1]),
                second, Order.hold(attack[0]), Order.hold(cut[0]), Order.move(headOn[0], headOn[1]),
                third, Order.move(standOff[1], standOff[0]), Order.move(cut[3], cut[2]),
                fourth, Order.move(standOff[2], standOff[0]), Order.move(headOn[1], headOn[0]),
                fifth, Order.move(cut[1], cut[0]), Order.supportMove(cut[2], cut[1], cut[0]));
            // The armies are adjusted: self gains a unit, and the third power loses one.
            model.placeUnit(self, spare[0]);
            model.removeUnit(standOff[1]);
            scene.results.setUnitChanges(Arrays.asList(new UnitChange(spare[0], true), new UnitChange(standOff[1], false)));
            scene.after = model.snapshot();

            assertEquals(Outcome.SUCCESS, scene.results.resultFor(attack[1]).getOutcome());
            assertEquals(Outcome.SUCCESS, scene.results.resultFor(attack[2]).getOutcome());
            assertEquals(Outcome.DISLODGED, scene.results.resultFor(attack[0]).getOutcome());
            assertEquals(Outcome.BOUNCE, scene.results.resultFor(standOff[1]).getOutcome());
            assertEquals(Outcome.BOUNCE, scene.results.resultFor(standOff[2]).getOutcome());
            assertEquals(Outcome.BOUNCE, scene.results.resultFor(cut[1]).getOutcome());
            assertEquals(Outcome.VOID, scene.results.resultFor(cut[2]).getOutcome());
            assertEquals(Outcome.BOUNCE, scene.results.resultFor(cut[3]).getOutcome());
            assertEquals(Outcome.BOUNCE, scene.results.resultFor(headOn[0]).getOutcome());
            assertEquals(Outcome.BOUNCE, scene.results.resultFor(headOn[1]).getOutcome());
            assertEquals(Outcome.SUCCESS, scene.results.resultFor(stroll[0]).getOutcome());
            return scene;
        }

        private static void place(MapModel model, Power power, String territory) {
            model.placeUnit(power, territory);
            model.setOwner(territory, power);
        }

        /** A territory nobody is using with that many neighbours nobody is using: the territory first, then the neighbours. */
        private static String[] star(MapModel model, List<String> ids, Set<String> used, int arms) {
            for (String middle : ids) {
                if (used.contains(middle)) {
                    continue;
                }
                List<String> found = new ArrayList<>();
                found.add(middle);
                for (String next : model.neighbours(middle)) {
                    if (!used.contains(next) && found.size() <= arms) {
                        found.add(next);
                    }
                }
                if (found.size() == arms + 1) {
                    used.addAll(found);
                    return found.toArray(new String[0]);
                }
            }
            return null;
        }

        /** A target, a mover and a supporter that both border it, and a unit that borders the supporter but is not the target. */
        private static String[] cutSupport(MapModel model, List<String> ids, Set<String> used) {
            for (String target : ids) {
                for (String mover : model.neighbours(target)) {
                    for (String supporter : model.neighbours(target)) {
                        for (String cutter : model.neighbours(supporter)) {
                            Set<String> four = new HashSet<>(Arrays.asList(target, mover, supporter, cutter));
                            if (four.size() == 4 && !used.contains(target) && !used.contains(mover)
                                    && !used.contains(supporter) && !used.contains(cutter)) {
                                used.addAll(four);
                                return new String[] {target, mover, supporter, cutter};
                            }
                        }
                    }
                }
            }
            return null;
        }
    }
}
