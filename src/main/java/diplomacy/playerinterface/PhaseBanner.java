package diplomacy.playerinterface;

import diplomacy.model.Power;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * The strip across the top of the game screen. It answers the three things the human needs to
 * know at any moment: who they are and which turn it is, where in the turn the game stands
 * (negotiate, give orders, results), and what to do next. The one large button is always the
 * way on to the next step: End Negotiations in the negotiation phase, Submit orders in the
 * order phase.
 */
final class PhaseBanner extends JPanel {
    /** The steps of a turn, in order. */
    private static final String[] STEPS = {"Negotiate", "Give orders", "Results"};

    private static final Color BACK = new Color(0x26292E);
    private static final Color ACCENT = new Color(0xFFC83D);
    private static final Color ACCENT_HOVER = new Color(0xFFD86B);
    private static final Color ACCENT_PRESSED = new Color(0xE0A91E);
    private static final Color INK = new Color(0x1E2023);
    private static final Color IDLE = new Color(0x3A3F47);
    private static final Color IDLE_TEXT = new Color(0xA4AAB3);
    private static final Color DONE = new Color(0x2F5D3C);
    private static final Color DONE_TEXT = new Color(0xCDEBD4);

    private final JLabel who = new JLabel(" ");
    private final JLabel turn = new JLabel(" ");
    private final JLabel hint = new JLabel(" ");
    private final Steps steps = new Steps();
    private final ActionButton action = new ActionButton();

    /** @param onAction what the large button does; the window decides by the phase */
    PhaseBanner(final Runnable onAction) {
        super(new BorderLayout(22, 0));
        setBackground(BACK);
        setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));

        who.setForeground(new Color(0xC9CED6));
        who.setFont(who.getFont().deriveFont(Font.PLAIN, 13f));
        turn.setForeground(Color.WHITE);
        turn.setFont(turn.getFont().deriveFont(Font.PLAIN, 19f));
        JPanel left = column(who, Box.createVerticalStrut(3), turn);
        left.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 8));
        add(left, BorderLayout.WEST);

        hint.setForeground(Color.WHITE);
        hint.setFont(hint.getFont().deriveFont(Font.PLAIN, 14f));
        add(column(steps, Box.createVerticalStrut(7), hint), BorderLayout.CENTER);

        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        right.add(action);
        add(right, BorderLayout.EAST);
        action.addActionListener(e -> onAction.run());
    }

    private static JPanel column(Component... parts) {
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        for (Component part : parts) {
            if (part instanceof JComponent) {
                ((JComponent) part).setAlignmentX(Component.LEFT_ALIGNMENT);
            }
            column.add(part);
        }
        return column;
    }

    /**
     * Brings the banner up to date.
     *
     * @param self the human's power
     * @param turnHtml the turn line, without the html tags around it
     * @param step the step of the turn that is going on, counted from 0; -1 before the first
     *     turn, and the number of steps once the game is over
     * @param hintHtml what the human should do now, without the html tags around it
     * @param actionText what the large button says
     * @param actionEnabled whether the large button can be pressed now
     */
    void show(Power self, String turnHtml, int step, String hintHtml, String actionText, boolean actionEnabled) {
        if (self == null) {
            who.setText(" ");
        } else {
            who.setText("<html>You are <font color='" + Palette.hex(Palette.mix(Palette.of(self), Color.WHITE, 0.3))
                + "'>&#9632; <b>" + self.getName() + "</b></font></html>");
        }
        turn.setText("<html>" + turnHtml + "</html>");
        hint.setText("<html>" + hintHtml + "</html>");
        steps.step = step;
        steps.repaint();
        action.setText(actionText);
        action.setEnabled(actionEnabled);
        action.setCursor(Cursor.getPredefinedCursor(actionEnabled ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
    }

    /** The steps of a turn as a row of pills: done, going on now, still to come. */
    private static final class Steps extends JComponent {
        private static final int HEIGHT = 28;
        private static final int BADGE = 18;
        int step = -1;

        Steps() {
            setFont(new JLabel().getFont().deriveFont(Font.BOLD, 13f));
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics metrics = getFontMetrics(getFont());
            int width = 0;
            for (String name : STEPS) {
                width += pill(metrics, name) + 26;
            }
            return new Dimension(width, HEIGHT);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, HEIGHT);
        }

        private static int pill(FontMetrics metrics, String name) {
            return 8 + BADGE + 7 + metrics.stringWidth(name) + 14;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(getFont());
            FontMetrics metrics = g.getFontMetrics();
            int baseline = (HEIGHT + metrics.getAscent() - metrics.getDescent()) / 2;
            int x = 0;
            for (int i = 0; i < STEPS.length; i++) {
                boolean now = i == step;
                boolean done = i < step;
                int width = pill(metrics, STEPS[i]);
                g.setColor(now ? ACCENT : done ? DONE : IDLE);
                g.fillRoundRect(x, 0, width, HEIGHT, HEIGHT, HEIGHT);

                // The badge: the number of the step, or a tick once it is done.
                int bx = x + 8;
                int by = (HEIGHT - BADGE) / 2;
                g.setColor(now ? INK : done ? DONE_TEXT : IDLE_TEXT);
                g.fillOval(bx, by, BADGE, BADGE);
                g.setColor(now ? ACCENT : done ? DONE : IDLE);
                if (done) {
                    g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.drawLine(bx + 5, by + 9, bx + 8, by + 12);
                    g.drawLine(bx + 8, by + 12, bx + 13, by + 6);
                } else {
                    String number = String.valueOf(i + 1);
                    Font small = getFont().deriveFont(11.5f);
                    g.setFont(small);
                    FontMetrics sm = g.getFontMetrics();
                    g.drawString(number, bx + (BADGE - sm.stringWidth(number)) / 2f,
                        by + (BADGE + sm.getAscent() - sm.getDescent()) / 2f);
                    g.setFont(getFont());
                }

                g.setColor(now ? INK : done ? DONE_TEXT : IDLE_TEXT);
                g.drawString(STEPS[i], bx + BADGE + 7, baseline);
                x += width;
                if (i < STEPS.length - 1) {
                    g.setColor(IDLE_TEXT);
                    g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    int cx = x + 13;
                    int cy = HEIGHT / 2;
                    g.drawLine(cx - 3, cy - 5, cx + 2, cy);
                    g.drawLine(cx + 2, cy, cx - 3, cy + 5);
                    x += 26;
                }
            }
            g.dispose();
        }
    }

    /** The one large button: painted by hand so that it stands out the same on every look and feel. */
    private static final class ActionButton extends JButton {
        ActionButton() {
            super(" ");
            setFont(getFont().deriveFont(Font.BOLD, 15f));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(218, 48);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            ButtonModel model = getModel();
            boolean enabled = isEnabled();
            g.setColor(!enabled ? IDLE : model.isPressed() ? ACCENT_PRESSED : model.isRollover() ? ACCENT_HOVER : ACCENT);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);

            g.setColor(enabled ? INK : IDLE_TEXT);
            g.setFont(getFont());
            FontMetrics metrics = g.getFontMetrics();
            String text = getText() == null ? "" : getText();
            int arrow = enabled ? 18 : 0;
            int x = (getWidth() - metrics.stringWidth(text) - arrow) / 2;
            int baseline = (getHeight() + metrics.getAscent() - metrics.getDescent()) / 2;
            g.drawString(text, x, baseline);
            if (enabled) {
                // An arrow after the words: this button leads on to the next step.
                int ax = x + metrics.stringWidth(text) + 9;
                int ay = getHeight() / 2;
                g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawLine(ax, ay - 5, ax + 5, ay);
                g.drawLine(ax + 5, ay, ax, ay + 5);
            }
            g.dispose();
        }
    }
}
