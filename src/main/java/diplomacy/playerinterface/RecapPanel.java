package diplomacy.playerinterface;

import diplomacy.model.Agreement;
import diplomacy.model.GameRecap;
import diplomacy.model.MapSnapshot;
import diplomacy.model.OrderResult;
import diplomacy.model.Outcome;
import diplomacy.model.Power;
import diplomacy.model.RelationshipReport;
import diplomacy.model.Status;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import diplomacy.model.UnitChange;
import jade.gui.GuiEvent;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Font;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTextPane;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

/**
 * The reports tab (Class 07; UC 03 steps 11, 12 and 15). During a game it keeps a running
 * account of what each order did and, after every turn, of which of the human's agreements
 * were kept and which were broken. When the game is over it shows the recap: the winner, the
 * board after every turn, every agreement and every relationship report.
 */
public class RecapPanel extends JPanel {
    private static final String LOG = "log";
    private static final String RECAP = "recap";

    private final GameWindow window;
    private final CardLayout cards = new CardLayout();
    private final JTextPane log = pane();
    private final JTextPane recapText = pane();
    private final JLabel winner = new JLabel(" ");
    private final JSlider turns = new JSlider(0, 0, 0);
    private final JLabel turnLabel = new JLabel("Board at the start");
    private GameRecap recap;

    public RecapPanel(final GameWindow window) {
        this.window = window;
        setLayout(cards);

        JPanel logCard = new JPanel(new BorderLayout());
        logCard.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JScrollPane logScroll = new JScrollPane(log);
        logScroll.setBorder(BorderFactory.createTitledBorder("Turn results and relationship reports"));
        logCard.add(logScroll, BorderLayout.CENTER);
        add(logCard, LOG);

        JPanel recapCard = new JPanel(new BorderLayout(0, 6));
        recapCard.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JPanel top = new JPanel(new BorderLayout(0, 4));
        winner.setFont(winner.getFont().deriveFont(Font.BOLD, 17f));
        top.add(winner, BorderLayout.NORTH);
        JPanel browse = new JPanel(new BorderLayout(6, 0));
        browse.setBorder(BorderFactory.createTitledBorder("Replay the board, turn by turn"));
        turns.setPaintTicks(true);
        turns.setSnapToTicks(true);
        turns.setMajorTickSpacing(1);
        browse.add(turns, BorderLayout.CENTER);
        browse.add(turnLabel, BorderLayout.SOUTH);
        top.add(browse, BorderLayout.CENTER);
        recapCard.add(top, BorderLayout.NORTH);
        JScrollPane recapScroll = new JScrollPane(recapText);
        recapScroll.setBorder(BorderFactory.createTitledBorder("Agreements and how they ended"));
        recapCard.add(recapScroll, BorderLayout.CENTER);
        JButton back = new JButton("Back to setup");
        back.setFont(back.getFont().deriveFont(Font.BOLD));
        JPanel south = new JPanel(new BorderLayout());
        south.add(back, BorderLayout.WEST);
        recapCard.add(south, BorderLayout.SOUTH);
        add(recapCard, RECAP);

        turns.addChangeListener(e -> showTurn(turns.getValue()));
        back.addActionListener(e -> window.postEvent(new GuiEvent(this, GameWindow.DISMISS_RECAP)));
    }

    /** Shows the recap of the finished game. */
    public void show(GameRecap recap) {
        this.recap = recap;
        Power won = recap.getWinner();
        winner.setText(won == null ? "Game over" : "<html>Game over &mdash; <font color='"
            + Palette.hex(Palette.of(won)) + "'>" + won.getName() + "</font> wins"
            + (won.getIsHuman() ? ". Well played!" : ".") + "</html>");

        int last = Math.max(0, recap.getMapPerTurn().size() - 1);
        // The slider is set in one step. Set in two, it would show the starting board for a moment
        // on the way, which would cut short the map's playback of the last turn.
        turns.getModel().setRangeProperties(last, 0, 0, last, false);
        showTurn(last);

        recapText.setText("");
        MapSnapshot board = recap.getMapPerTurn().isEmpty() ? null : recap.getMapPerTurn().get(last);
        if (board != null) {
            append(recapText, "Final standing\n", Palette.INK, true);
            for (Power power : window.powers()) {
                append(recapText, "  " + power.getName() + ": " + board.supplyCount(power) + " supply centres, "
                    + board.unitsOf(power).size() + " units, " + board.territoriesOf(power).size() + " territories\n",
                    Palette.of(power).darker(), power.equals(won));
            }
        }
        int kept = 0;
        int broken = 0;
        for (Agreement agreement : recap.getAgreements()) {
            kept += agreement.getStatus() == Status.KEPT ? 1 : 0;
            broken += agreement.getStatus() == Status.BROKEN ? 1 : 0;
        }
        append(recapText, "\nAgreements: " + recap.getAgreements().size() + " made, " + kept + " kept, " + broken
            + " broken\n", Palette.INK, true);
        int turn = -1;
        for (Agreement agreement : recap.getAgreements()) {
            if (agreement.getTurn() != turn) {
                turn = agreement.getTurn();
                append(recapText, "Turn " + turn + "\n", Palette.MUTED, true);
            }
            boolean wasBroken = agreement.getStatus() == Status.BROKEN;
            append(recapText, "  " + agreement.getStatus() + "  ", wasBroken ? Palette.BAD : Palette.GOOD, true);
            append(recapText, Describe.agreement(board, agreement, null) + "\n", Palette.INK, false);
        }
        if (recap.getAgreements().isEmpty()) {
            append(recapText, "  No agreements were made in this game.\n", Palette.MUTED, false);
        }
        append(recapText, "\nBroken promises, power by power\n", Palette.INK, true);
        boolean any = false;
        for (Power power : window.powers()) {
            int suffered = 0;
            for (RelationshipReport report : recap.getReports()) {
                if (power.equals(report.getPower())) {
                    suffered += report.getBroken().size();
                }
            }
            if (suffered > 0) {
                any = true;
                append(recapText, "  " + power.getName() + " was party to " + suffered + " broken agreement"
                    + (suffered == 1 ? "" : "s") + "\n", Palette.of(power).darker(), false);
            }
        }
        if (!any) {
            append(recapText, "  Every agreement was kept.\n", Palette.MUTED, false);
        }
        recapText.setCaretPosition(0);
        cards.show(this, RECAP);
    }

    /** Adds the Logger's report for a turn: which of the human's agreements were kept and which were broken. */
    public void showReport(List<Agreement> kept, List<Agreement> broken) {
        if (kept.isEmpty() && broken.isEmpty()) {
            return;
        }
        int turn = kept.isEmpty() ? broken.get(0).getTurn() : kept.get(0).getTurn();
        append(log, "Turn " + turn + ": your agreements\n", Palette.INK, true);
        MapSnapshot board = window.board();
        for (Agreement agreement : kept) {
            append(log, "  KEPT  ", Palette.GOOD, true);
            append(log, Describe.agreement(board, agreement, window.self()) + "\n", Palette.INK, false);
        }
        for (Agreement agreement : broken) {
            append(log, "  BROKEN  ", Palette.BAD, true);
            append(log, Describe.agreement(board, agreement, window.self()) + "\n", Palette.INK, false);
        }
        append(log, "\n", Palette.INK, false);
    }

    /** Adds what each order of a turn did. before is the board the orders were given on. */
    void showResults(TurnResult results, MapSnapshot before, MapSnapshot after) {
        append(log, "Turn " + results.getTurn() + ": results\n", Palette.INK, true);
        for (Power power : window.powers()) {
            boolean named = false;
            for (OrderResult result : results.getResults()) {
                Unit unit = before == null ? null : before.unitAt(result.getOrder().getUnitTerritoryId());
                if (unit == null || !unit.getPower().equals(power)) {
                    continue;
                }
                if (!named) {
                    named = true;
                    append(log, "  " + power.getName() + (power.equals(window.self()) ? " (you)" : "") + "\n",
                        Palette.of(power).darker(), true);
                }
                boolean good = result.getOutcome() == Outcome.SUCCESS;
                append(log, "    " + Describe.order(before, result.getOrder()) + ": ", Palette.INK, false);
                append(log, Describe.outcome(result.getOutcome()) + "\n", good ? Palette.GOOD : Palette.BAD, false);
            }
        }
        for (UnitChange change : results.getUnitChanges()) {
            Unit unit = change.getAdded() ? (after == null ? null : after.unitAt(change.getTerritoryId()))
                : (before == null ? null : before.unitAt(change.getTerritoryId()));
            String who = unit == null ? "" : " (" + unit.getPower().getName() + ")";
            append(log, "  " + (change.getAdded() ? "New unit in " : "Unit disbanded in ")
                + Describe.territory(after, change.getTerritoryId()) + who + "\n",
                change.getAdded() ? Palette.GOOD : Palette.BAD, false);
        }
        append(log, "\n", Palette.INK, false);
    }

    /** Adds a plain line, such as the end of the game. */
    void note(String text) {
        append(log, text + "\n\n", Palette.INK, true);
    }

    /** Empties the tab for a new game. */
    void clear() {
        recap = null;
        log.setText("");
        recapText.setText("");
        cards.show(this, LOG);
    }

    private void showTurn(int index) {
        if (recap == null || index < 0 || index >= recap.getMapPerTurn().size()) {
            return;
        }
        turnLabel.setText(index == 0 ? "Board at the start" : "Board after turn " + index);
        window.replay(recap.getMapPerTurn().get(index));
    }

    private static JTextPane pane() {
        JTextPane pane = new JTextPane();
        pane.setEditable(false);
        return pane;
    }

    private static void append(JTextPane pane, String text, Color colour, boolean bold) {
        StyledDocument document = pane.getStyledDocument();
        SimpleAttributeSet style = new SimpleAttributeSet();
        StyleConstants.setForeground(style, colour);
        StyleConstants.setBold(style, bold);
        try {
            document.insertString(document.getLength(), text, style);
            pane.setCaretPosition(document.getLength());
        } catch (BadLocationException e) {
            throw new IllegalStateException(e);
        }
    }
}
