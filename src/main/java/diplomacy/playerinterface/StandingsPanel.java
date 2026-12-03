package diplomacy.playerinterface;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.UIManager;

/**
 * The standings under the map: one card per power with a bar that fills as the power nears the
 * number of supply centres that wins the game.
 */
final class StandingsPanel extends JComponent {
    private static final int MARGIN = 10;
    private static final int GAP = 8;
    private static final int CARD = 76;
    private static final Color TRACK = new Color(0xE2E2E2);
    private static final Color CARD_EDGE = new Color(0xCFCFCF);

    private final Font base = new JLabel().getFont();
    private List<Power> powers = new ArrayList<>();
    private Power self;
    private MapSnapshot board;
    /** Where the human stands with each power this turn: a short word and the colour to show it in. */
    private Map<Power, String> badges = new HashMap<>();
    private Map<Power, Color> badgeColours = new HashMap<>();
    private Map<Power, Relations.Record> records = new HashMap<>();

    StandingsPanel() {
        setOpaque(true);
    }

    /** Shows the standings on a board. */
    void show(List<Power> powers, Power self, MapSnapshot board) {
        this.powers = new ArrayList<>(powers);
        this.self = self;
        this.board = board;
        repaint();
    }

    /**
     * Shows where the human stands with each power: a badge such as ALLY or PACT for this turn,
     * and how the power has kept its agreements with the human so far.
     */
    void setRelations(Map<Power, String> badges, Map<Power, Color> badgeColours, Map<Power, Relations.Record> records) {
        this.badges = new HashMap<>(badges);
        this.badgeColours = new HashMap<>(badgeColours);
        this.records = new HashMap<>(records);
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(600, MARGIN + CARD + 24);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Color back = UIManager.getColor("Panel.background");
        g.setColor(back == null ? new Color(0xF0F0F0) : back);
        g.fillRect(0, 0, getWidth(), getHeight());
        if (board == null || powers.isEmpty()) {
            g.dispose();
            return;
        }
        int total = board.supplyCentreTotal();
        int target = total / 2 + 1;
        int count = powers.size();
        double width = (getWidth() - 2.0 * MARGIN - (count - 1.0) * GAP) / count;
        Font name = base.deriveFont(Font.BOLD, 12.5f);
        Font small = base.deriveFont(Font.PLAIN, 11f);

        for (int i = 0; i < count; i++) {
            Power power = powers.get(i);
            int centres = board.supplyCount(power);
            int units = board.unitsOf(power).size();
            int lands = board.territoriesOf(power).size();
            boolean out = centres == 0 && units == 0;
            boolean mine = power.equals(self);
            Color colour = out ? Palette.MUTED : Palette.of(power);
            double x = MARGIN + i * (width + GAP);
            double y = MARGIN - 2;

            Shape card = new RoundRectangle2D.Double(x, y, width, CARD, 10, 10);
            g.setColor(Color.WHITE);
            g.fill(card);
            Shape whole = g.getClip();
            g.clip(card);
            g.setColor(colour);
            g.fillRect((int) x, (int) y, 6, CARD);
            g.setClip(whole);
            g.setColor(mine ? colour : CARD_EDGE);
            g.setStroke(new BasicStroke(mine ? 2.2f : 1f));
            g.draw(card);

            int left = (int) x + 14;
            int right = (int) (x + width) - 9;

            // The count toward the target, right-aligned, and the name beside it.
            g.setFont(name);
            FontMetrics nm = g.getFontMetrics();
            String score = centres + " / " + target;
            g.setColor(out ? Palette.MUTED : Palette.INK);
            g.drawString(score, right - nm.stringWidth(score), (int) y + 17);
            String label = fit(nm, right - nm.stringWidth(score) - 8 - left,
                power.getName() + (mine ? " (you)" : ""), power.getName());
            g.drawString(label, left, (int) y + 17);

            // The bar: how far the power is toward winning.
            int barY = (int) y + 24;
            int barWidth = right - left;
            g.setColor(TRACK);
            g.fillRoundRect(left, barY, barWidth, 9, 9, 9);
            if (centres > 0) {
                int filled = (int) Math.round(barWidth * Math.min(1.0, centres / (double) target));
                g.setColor(colour);
                g.fillRoundRect(left, barY, Math.max(9, filled), 9, 9, 9);
            }

            g.setFont(small);
            FontMetrics sm = g.getFontMetrics();
            g.setColor(Palette.MUTED);
            String detail = out ? "eliminated" : fit(sm, barWidth,
                plural(units, "unit") + " · " + plural(lands, "territory", "territories"),
                plural(units, "unit") + " · " + lands + " terr.",
                units + " u · " + lands + " t");
            g.drawString(detail, left, (int) y + 48);

            // The last line: where the human stands with this power, and its record.
            int lineY = (int) y + 66;
            int textX = left;
            String badge = badges.get(power);
            if (badge != null && !mine) {
                Font tiny = base.deriveFont(Font.BOLD, 9.5f);
                g.setFont(tiny);
                FontMetrics bm = g.getFontMetrics();
                int badgeWidth = bm.stringWidth(badge) + 10;
                Color badgeColour = badgeColours.get(power);
                g.setColor(badgeColour == null ? Palette.MUTED : badgeColour);
                g.fillRoundRect(left, lineY - 11, badgeWidth, 14, 8, 8);
                g.setColor(Color.WHITE);
                g.drawString(badge, left + 5, lineY);
                textX = left + badgeWidth + 6;
            }
            Relations.Record record = records.get(power);
            g.setFont(small);
            g.setColor(Palette.MUTED);
            if (mine) {
                g.drawString("you", left, lineY);
            } else if (record != null && !record.isEmpty()) {
                int brokeIt = record.getBrokenByThem() + record.getBrokenByBoth();
                String kept = "kept " + record.getKept();
                g.drawString(fit(sm, right - textX, kept + " · ", kept + " ", ""), textX, lineY);
                int keptWidth = sm.stringWidth(fit(sm, right - textX, kept + " · ", kept + " ", ""));
                if (keptWidth > 0) {
                    g.setColor(brokeIt > 0 ? Palette.BAD : Palette.MUTED);
                    g.drawString(fit(sm, right - textX - keptWidth, "broke " + brokeIt, ""), textX + keptWidth, lineY);
                }
            } else if (badge == null) {
                g.drawString(fit(sm, right - textX, "no agreements yet", "no deals yet", ""), textX, lineY);
            }
        }

        g.setFont(small);
        g.setColor(Palette.MUTED);
        g.drawString(fit(g.getFontMetrics(), getWidth() - 2 * MARGIN,
            "The bars count supply centres (the starred territories). The first power to hold " + target + " of the "
                + total + " wins. Units are matched to supply centres after every third turn.",
            "First to " + target + " of the " + total + " supply centres wins. Units are adjusted every third turn.",
            "First to " + target + " of " + total + " supply centres wins."),
            MARGIN + 2, MARGIN + CARD + 14);
        g.dispose();
    }

    /** The first of the texts that fits the width; the last one if none does. */
    private static String fit(FontMetrics metrics, int width, String... texts) {
        for (String text : texts) {
            if (metrics.stringWidth(text) <= width) {
                return text;
            }
        }
        return texts[texts.length - 1];
    }

    private static String plural(int count, String one) {
        return plural(count, one, one + "s");
    }

    private static String plural(int count, String one, String many) {
        return count + " " + (count == 1 ? one : many);
    }
}
