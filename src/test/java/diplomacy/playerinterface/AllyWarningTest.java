package diplomacy.playerinterface;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import diplomacy.nationpower.OrderValidator;
import jade.lang.acl.ACLMessage;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import javax.imageio.ImageIO;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

/**
 * What the human sees of the rule that an ally owes support: a warning on a request for
 * support from an ally, while it can still be answered, and a line in the inbox when an
 * alliance is broken that way. The window is built but never put on the screen.
 */
class AllyWarningTest {
    private static final String WARNING = "is your ally this turn";

    @Test
    void theInboxWarnsBeforeAnAllyIsRefusedAndSaysWhenTheAllianceIsBroken() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the window needs a display");
        System.setProperty(GameWindow.VISIBLE, "false");
        Files.createDirectories(Paths.get("target", "gui-shots"));

        List<PersonalityAssignment> personalities = new ArrayList<>();
        for (String name : Powers.names()) {
            if (!name.equals("Avaria")) {
                personalities.add(new PersonalityAssignment(name, "Diplomat"));
            }
        }
        MapSnapshot board = new GameSetup(new Random(3)).createBoard(new GameConfig(6, "Avaria", personalities, 20))
            .snapshot();
        Power self = Powers.create("Avaria", true);
        Power ally = Powers.create("Fjorland", false);
        Power stranger = Powers.create("Brennmark", false);

        final GameWindow window = GameWindow.open(e -> { }, Arrays.asList("Diplomat"), new OrderValidator());
        try {
            window.showGame(self, Powers.forGame("Avaria"), 20, board);
            window.render(board);
            window.showPhase(Phase.NEGOTIATION, 1);

            // Two powers ask for the same kind of thing: support for one of their units holding.
            String allyUnit = board.unitsOf(ally).get(0).getTerritoryId();
            String strangerUnit = board.unitsOf(stranger).get(0).getTerritoryId();
            window.showEntry(new InboxEntry("p1", new ACLMessage(ACLMessage.PROPOSE), ally, Kind.SUPPORT,
                new SupportRequest(allyUnit, allyUnit, 1), null, null, 1));
            window.showEntry(new InboxEntry("p2", new ACLMessage(ACLMessage.PROPOSE), stranger, Kind.SUPPORT,
                new SupportRequest(strangerUnit, strangerUnit, 1), null, null, 1));
            assertEquals(0, showing(window, WARNING).size(), "nobody is an ally yet, so nothing is at stake");

            // The human and Fjorland become allies while the request is still open.
            window.showAllies(new LinkedHashSet<>(Arrays.asList(ally)));
            List<String> warnings = showing(window, WARNING);
            assertEquals(1, warnings.size(), "only the ally's request carries the warning: " + warnings);
            assertTrue(warnings.get(0).contains("Fjorland " + WARNING), warnings.get(0));
            assertTrue(warnings.get(0).contains("Rejecting this request breaks the alliance"), warnings.get(0));
            shot(window, "8-request-from-an-ally");

            // The human rejects it. The warning goes with the buttons, and the Logger's notice follows.
            window.showReply("p1", false);
            assertEquals(0, showing(window, WARNING).size());
            Agreement alliance = new Agreement("a1", 1, ally, self, Kind.ALLIANCE, null, Status.BROKEN);
            alliance.setBrokenBy(self);
            alliance.setNote("Avaria refused to support Fjorland's unit holding");
            alliance.setBrokenIn(Phase.NEGOTIATION);
            window.showBroken(alliance);
            window.showAllies(Collections.emptySet());
            List<String> notices = showing(window, "is broken");
            assertEquals(1, notices.size());
            assertTrue(notices.get(0).contains(
                "Your alliance with Fjorland is broken: you refused the support Fjorland asked for."), notices.get(0));

            // The other way round: an ally refuses the human.
            Agreement second = new Agreement("a2", 1, self, stranger, Kind.ALLIANCE, null, Status.BROKEN);
            second.setBrokenBy(stranger);
            window.showBroken(second);
            notices = showing(window, "is broken");
            assertEquals(2, notices.size());
            assertTrue(notices.get(1).contains(
                "Your alliance with Brennmark is broken: Brennmark refused the support you asked for."), notices.get(1));
            shot(window, "9-alliance-broken");

            // The inbox shows one turn at a time: the next turn starts it afresh.
            window.showPhase(Phase.NEGOTIATION, 2);
            assertEquals(0, showing(window, "is broken").size(), "last turn's lines are gone");
            assertEquals(1, showing(window, "Turn 2: the negotiation phase is open").size());
        } finally {
            window.close();
        }
    }

    /** The texts of the labels on screen that contain a phrase. */
    private static List<String> showing(final GameWindow window, final String phrase) throws Exception {
        flush();
        final List<String> found = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> collect(window.getContentPane(), phrase, found));
        return found;
    }

    private static void collect(Container root, String phrase, List<String> found) {
        for (Component child : root.getComponents()) {
            if (!child.isVisible()) {
                continue;
            }
            if (child instanceof JLabel && ((JLabel) child).getText() != null
                    && ((JLabel) child).getText().contains(phrase)) {
                found.add(((JLabel) child).getText());
            }
            if (child instanceof Container) {
                collect((Container) child, phrase, found);
            }
        }
    }

    /** Lets the window finish what it was asked to do. */
    private static void flush() throws Exception {
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static void shot(final GameWindow window, final String name) throws Exception {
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
