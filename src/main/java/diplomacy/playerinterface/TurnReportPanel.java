package diplomacy.playerinterface;

import diplomacy.model.Agreement;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

/**
 * The report on a turn's agreements, shown in place of the tabs when the Logger's report
 * arrives and kept there until the human dismisses it. It says which agreements were kept,
 * which were broken and by whom, and how every power has kept its word over the game so far.
 */
final class TurnReportPanel extends JPanel {
    /** What the button that dismisses the report says. */
    static final String DISMISS = "Continue";

    private static final int TEXT_WIDTH = 258;
    private static final Color BROKEN_BACK = new Color(0xFDECEA);
    private static final Color KEPT_BACK = new Color(0xEAF6EC);

    private final JLabel title = new JLabel(" ");
    private final JLabel summary = new JLabel(" ");
    private final JPanel body = new JPanel();
    private final JButton dismiss = new JButton(DISMISS);

    TurnReportPanel(final Runnable onDismiss) {
        setLayout(new BorderLayout(0, 6));
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        title.setFont(title.getFont().deriveFont(Font.BOLD, 16f));
        summary.setForeground(Palette.MUTED);
        JPanel top = new JPanel(new BorderLayout(0, 2));
        top.add(title, BorderLayout.NORTH);
        top.add(summary, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBackground(Color.WHITE);
        JPanel holder = new JPanel(new BorderLayout());
        holder.setBackground(Color.WHITE);
        holder.add(body, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(holder);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);

        dismiss.setFont(dismiss.getFont().deriveFont(Font.BOLD, 14f));
        dismiss.setPreferredSize(new Dimension(120, 36));
        dismiss.addActionListener(e -> onDismiss.run());
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(dismiss, BorderLayout.EAST);
        JLabel hint = new JLabel("The Reports tab keeps every turn's report.");
        hint.setForeground(Palette.MUTED);
        bottom.add(hint, BorderLayout.WEST);
        add(bottom, BorderLayout.SOUTH);
    }

    /**
     * Fills in the report on one turn.
     *
     * @param board the board the turn was played on, for the names and colours of its places
     * @param records how each power has kept its agreements with the human so far, this turn included
     */
    void show(int turn, MapSnapshot board, Power self, List<Agreement> kept, List<Agreement> broken,
              Map<Power, Relations.Record> records) {
        title.setText("Turn " + turn + ": how your agreements ended");
        summary.setText(kept.size() + " kept, " + broken.size() + " broken");
        body.removeAll();

        // The worst news first: what others broke, then what both broke, then what the human broke.
        List<Agreement> ordered = new ArrayList<>();
        for (int pass = 0; pass < 3; pass++) {
            for (Agreement agreement : broken) {
                Power by = agreement.getBrokenBy();
                int rank = by == null ? 1 : by.equals(self) ? 2 : 0;
                if (rank == pass) {
                    ordered.add(agreement);
                }
            }
        }
        if (!ordered.isEmpty()) {
            body.add(heading("Broken", Palette.BAD));
            for (Agreement agreement : ordered) {
                Power by = agreement.getBrokenBy();
                Color edge = by == null || by.equals(self) ? Palette.BAD : Palette.of(by);
                String why = agreement.getNote() == null ? "" : "<br><font color='" + Palette.hex(Palette.MUTED) + "'>"
                    + Describe.html(sentence(agreement.getNote())) + "</font>";
                body.add(entry(Describe.endedHtml(board, agreement, self, false) + "." + why, edge, BROKEN_BACK));
            }
        }
        if (!kept.isEmpty()) {
            body.add(heading("Kept", Palette.GOOD));
            for (Agreement agreement : kept) {
                body.add(entry(Describe.endedHtml(board, agreement, self, true) + ".", Palette.GOOD, KEPT_BACK));
            }
        }

        body.add(heading("The record so far", Palette.INK));
        StringBuilder table = new StringBuilder("<html><table cellspacing='0' cellpadding='3'>");
        for (Map.Entry<Power, Relations.Record> row : records.entrySet()) {
            Relations.Record record = row.getValue();
            table.append("<tr><td>").append(Describe.powerHtml(row.getKey())).append("</td>");
            if (record.isEmpty()) {
                table.append("<td colspan='3'><font color='").append(Palette.hex(Palette.MUTED))
                    .append("'>no agreements with you yet</font></td>");
            } else {
                int theirs = record.getBrokenByThem() + record.getBrokenByBoth();
                int mine = record.getBrokenByMe() + record.getBrokenByBoth();
                table.append("<td><font color='").append(Palette.hex(Palette.GOOD)).append("'>kept ")
                    .append(record.getKept()).append("</font></td><td>")
                    .append(theirs > 0 ? "<b><font color='" + Palette.hex(Palette.BAD) + "'>broke " + theirs + "</font></b>"
                        : "<font color='" + Palette.hex(Palette.MUTED) + "'>broke 0</font>")
                    .append("</td><td><font color='").append(Palette.hex(Palette.MUTED)).append("'>you broke ")
                    .append(mine).append("</font></td>");
            }
            table.append("</tr>");
        }
        JLabel record = new JLabel(table.append("</table></html>").toString());
        record.setBorder(BorderFactory.createEmptyBorder(0, 6, 8, 6));
        record.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(record);

        body.revalidate();
        body.repaint();
    }

    private static String sentence(String note) {
        String text = Character.toUpperCase(note.charAt(0)) + note.substring(1);
        return text.endsWith(".") ? text : text + ".";
    }

    private static JLabel heading(String text, Color colour) {
        JLabel label = new JLabel(text);
        label.setFont(label.getFont().deriveFont(Font.BOLD, 13f));
        label.setForeground(colour);
        label.setBorder(BorderFactory.createEmptyBorder(8, 6, 3, 6));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    /** One agreement: a coloured edge, a tinted background and what became of it. */
    private static JPanel entry(String html, Color edge, Color back) {
        JPanel row = new JPanel(new BorderLayout());
        row.setBackground(back);
        row.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 3, 0, Color.WHITE),
            BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 5, 0, 0, edge),
                BorderFactory.createEmptyBorder(6, 7, 6, 5))));
        row.add(new JLabel("<html><div style='width:" + TEXT_WIDTH + "px'>" + html + "</div></html>"), BorderLayout.CENTER);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        return row;
    }
}
