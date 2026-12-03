package diplomacy.playerinterface;

import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import diplomacy.model.Proposal;
import diplomacy.model.SupportRequest;
import diplomacy.model.Unit;
import jade.gui.GuiEvent;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

/**
 * The negotiation tab (Class 07; UC 03 steps 4 to 8). The upper part is the inbox: what other
 * powers have proposed or claimed, with Accept and Reject on each open proposal, and the
 * answers to the human's own proposals. The lower part composes a message from the fixed set:
 * propose an alliance, propose a non-aggression pact, request support, or inform. The phase is
 * closed with the End Negotiations button at the top of the window.
 *
 * <p>An alliance obliges each ally to give the support the other asks for. A request for
 * support from an ally therefore carries a warning that rejecting it breaks the alliance, and
 * when an alliance is broken that way, by either side, the inbox says so in red.
 */
public class NegotiationInboxPanel extends JPanel {
    private static final String ALLIANCE = "Propose an alliance";
    private static final String PACT = "Propose a non-aggression pact";
    private static final String SUPPORT = "Request support";
    private static final String INFORM = "Inform";
    private static final String HOLDING = "(holding its territory)";
    private static final int TEXT_WIDTH = 250;

    private final GameWindow window;
    private final JPanel feed = new JPanel();
    private final JScrollPane scroll;
    /** The rows that can still change, by the id of their proposal. */
    private final Map<String, Row> rows = new LinkedHashMap<>();

    private final JComboBox<Power> to = new JComboBox<>();
    private final JComboBox<String> message = new JComboBox<>(new String[] {PACT, ALLIANCE, SUPPORT, INFORM});
    private final JLabel moverLabel = new JLabel("My unit in");
    private final JComboBox<Item> mover = new JComboBox<>();
    private final JLabel targetLabel = new JLabel("moving into");
    private final JComboBox<Item> target = new JComboBox<>();
    private final JLabel subjectLabel = new JLabel("About");
    private final JComboBox<String> subject = new JComboBox<>();
    private final JLabel claimLabel = new JLabel("I claim it");
    private final JComboBox<String> claim = new JComboBox<>(new String[] {
        "is planning to attack you", "broke an agreement with me", "is moving on your supply centres",
        "can be trusted", "is no threat to you"});
    private final JButton send = new JButton("Send");
    private final JLabel status = new JLabel(" ");

    private MapSnapshot map;
    private Power self;
    /** The human's allies for the turn being negotiated. */
    private Set<Power> allies = new LinkedHashSet<>();
    private boolean open;
    /** True once the human has asked to end the phase and the Game Master has not yet answered. */
    private boolean ending;

    public NegotiationInboxPanel(GameWindow window) {
        this.window = window;
        setLayout(new BorderLayout(0, 6));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        feed.setLayout(new BoxLayout(feed, BoxLayout.Y_AXIS));
        feed.setBackground(Color.WHITE);
        JPanel feedHolder = new JPanel(new BorderLayout());
        feedHolder.setBackground(Color.WHITE);
        feedHolder.add(feed, BorderLayout.NORTH);
        scroll = new JScrollPane(feedHolder);
        scroll.setBorder(BorderFactory.createTitledBorder("Inbox"));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);
        add(compose(), BorderLayout.SOUTH);

        claim.setEditable(true);
        // Every power and every place in the lists is shown in its colour.
        to.setRenderer(new Swatches());
        mover.setRenderer(new Swatches());
        target.setRenderer(new Swatches());
        message.addActionListener(e -> showFields());
        mover.addActionListener(e -> fillTargets());
        target.addActionListener(e -> showComposedMove());
        send.addActionListener(e -> send());
        showFields();
        setEnabled(false);
    }

    private JPanel compose() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("Compose"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 4, 2, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        Object[][] lines = {{new JLabel("To"), to}, {new JLabel("Message"), message}, {moverLabel, mover},
            {targetLabel, target}, {subjectLabel, subject}, {claimLabel, claim}};
        for (int i = 0; i < lines.length; i++) {
            c.gridy = i;
            c.gridx = 0;
            c.weightx = 0;
            form.add((Component) lines[i][0], c);
            c.gridx = 1;
            c.weightx = 1;
            form.add((Component) lines[i][1], c);
        }
        c.gridy = lines.length;
        c.gridx = 0;
        c.gridwidth = 2;
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 4));
        send.setFont(send.getFont().deriveFont(Font.BOLD));
        buttons.add(send);
        form.add(buttons, c);
        c.gridy++;
        status.setForeground(Palette.MUTED);
        form.add(status, c);
        return form;
    }

    // ----- what the agent shows -----

    /** Adds an incoming proposal or inform to the inbox. */
    public void showEntry(final InboxEntry e) {
        if (e.isProposal()) {
            final Row row = addRow(Describe.incomingHtml(map, e.getFrom(), e.getKind(), e.getSupport()),
                Palette.of(e.getFrom()));
            showOnMapWhileOver(row, e.getSupport(), e.getFrom());
            JButton accept = new JButton("Accept");
            JButton reject = new JButton("Reject");
            accept.addActionListener(event -> reply(e.getId(), true));
            reject.addActionListener(event -> reply(e.getId(), false));
            row.buttons.add(accept);
            row.buttons.add(reject);
            row.incoming = true;
            if (e.getKind() == Kind.SUPPORT) {
                // Saying no to an ally breaks the alliance, so the human is warned before answering.
                row.asksSupport = e.getFrom();
                row.warn(allies.contains(e.getFrom()));
            }
            rows.put(e.getId(), row);
        } else {
            addRow(Describe.powerHtml(e.getFrom()) + " tells you about " + subjectHtml(e.getSubject()) + ": \""
                + Describe.html(e.getClaim()) + "\"", Palette.of(e.getFrom()));
        }
        refresh();
    }

    /** Shows the answer to a proposal: the human's answer to an incoming one, or another power's to the human's. */
    public void showReply(String id, boolean accepted) {
        Row row = rows.remove(id);
        if (row == null) {
            return;
        }
        row.buttons.removeAll();
        row.warn(false);
        String who = row.incoming ? "You " : "They ";
        row.outcome.setText(who + (accepted ? "accepted." : "rejected."));
        row.outcome.setForeground(accepted ? Palette.GOOD : Palette.BAD);
        refresh();
    }

    /**
     * The human's allies for the turn. A request for support from one of them carries a
     * warning for as long as it is unanswered, because rejecting it breaks the alliance.
     */
    void setAllies(Set<Power> allies) {
        this.allies = new LinkedHashSet<>(allies);
        for (Row row : rows.values()) {
            if (row.asksSupport != null) {
                row.warn(this.allies.contains(row.asksSupport));
            }
        }
        refresh();
    }

    /** Adds a line that must not be missed, such as an alliance being broken. */
    void alert(String text) {
        Row row = addRow(Describe.html(text), Palette.BAD);
        row.text.setForeground(Palette.BAD);
        row.text.setFont(row.text.getFont().deriveFont(Font.BOLD));
        row.setBackground(new Color(0xFDECEA));
        refresh();
    }

    /** Opens or closes the tab for the negotiation phase. */
    @Override
    public void setEnabled(boolean open) {
        super.setEnabled(open);
        this.open = open;
        this.ending = false;
        for (Component c : new Component[] {to, message, mover, target, subject, claim, send}) {
            c.setEnabled(open);
        }
        for (Row row : rows.values()) {
            for (Component button : row.buttons.getComponents()) {
                button.setEnabled(open);
            }
        }
        if (open) {
            status.setText(" ");
        }
    }

    // ----- what the window tells the panel -----

    /** Brings the choices up to date with the board of the new phase. */
    void board(MapSnapshot map, Power self, List<Power> others) {
        this.map = map;
        this.self = self;
        Object chosen = to.getSelectedItem();
        to.setModel(new DefaultComboBoxModel<>(others.toArray(new Power[0])));
        if (chosen != null) {
            to.setSelectedItem(chosen);
        }
        Object about = subject.getSelectedItem();
        DefaultComboBoxModel<String> subjects = new DefaultComboBoxModel<>();
        for (Power other : others) {
            subjects.addElement(other.getName());
        }
        subject.setModel(subjects);
        if (about != null) {
            subject.setSelectedItem(about);
        }
        DefaultComboBoxModel<Item> units = new DefaultComboBoxModel<>();
        if (map != null && self != null) {
            for (Unit unit : map.unitsOf(self)) {
                units.addElement(new Item(unit.getTerritoryId(), Describe.territory(map, unit.getTerritoryId()),
                    Palette.wash(self), Palette.ink(self)));
            }
        }
        mover.setModel(units);
        fillTargets();
    }

    /** Adds a plain line to the inbox, such as the start of a phase. */
    void note(String text) {
        addRow(Describe.html(text), Palette.MUTED).text.setForeground(Palette.MUTED);
        refresh();
    }

    /** Sets the compose form up for writing to a power, as when the human picks one on the map. */
    void compose(Power receiver) {
        to.setSelectedItem(receiver);
    }

    /** Adds one of the human's own proposals, which waits for its answer. */
    void sent(Proposal proposal) {
        Row row = addRow(Describe.outgoingHtml(map, proposal.getTo(), proposal.getKind(), proposal.getSupport()),
            self == null ? Palette.MUTED : Palette.of(self));
        showOnMapWhileOver(row, proposal.getSupport(), self);
        row.outcome.setText("Waiting for an answer...");
        rows.put(proposal.getId(), row);
        refresh();
    }

    /** The negotiation phase is over: whatever is still unanswered is discarded. */
    void expire() {
        for (Row row : rows.values()) {
            row.buttons.removeAll();
            row.warn(false);
            row.outcome.setText(row.incoming ? "Not answered; discarded." : "No answer; discarded.");
            row.outcome.setForeground(Palette.MUTED);
        }
        rows.clear();
        refresh();
    }

    /** Shows why a message was not sent, or what the panel is waiting for. */
    void status(String text) {
        status.setText(text == null || text.isEmpty() ? " " : "<html><div style='width:" + (TEXT_WIDTH + 10)
            + "px'>" + Describe.html(text) + "</div></html>");
        if (text != null && !text.isEmpty()) {
            // Something did not go through, a refused end of phase included: the human may try again.
            ending = false;
        }
    }

    /** True while the human can end the negotiation phase. */
    boolean canEnd() {
        return open && !ending;
    }

    /** The human is done negotiating: asks the agent to end the phase. */
    void endNegotiations() {
        if (!canEnd()) {
            return;
        }
        ending = true;
        status.setText("Ending negotiations...");
        window.postEvent(new GuiEvent(this, GameWindow.END_NEGOTIATIONS));
    }

    void clear() {
        feed.removeAll();
        rows.clear();
        allies.clear();
        status.setText(" ");
        refresh();
    }

    // ----- inside the panel -----

    private void reply(String id, boolean accept) {
        GuiEvent event = new GuiEvent(this, GameWindow.REPLY);
        event.addParameter(id);
        event.addParameter(accept);
        window.postEvent(event);
    }

    private void send() {
        Power receiver = (Power) to.getSelectedItem();
        if (receiver == null) {
            status("Choose a power to send to.");
            return;
        }
        String kind = (String) message.getSelectedItem();
        if (INFORM.equals(kind)) {
            Object about = subject.getSelectedItem();
            Object text = claim.getEditor().getItem();
            GuiEvent event = new GuiEvent(this, GameWindow.INFORM);
            event.addParameter(receiver);
            event.addParameter(about == null ? "" : about.toString());
            event.addParameter(text == null ? "" : text.toString().trim());
            window.postEvent(event);
            return;
        }
        SupportRequest support = null;
        Kind agreement = ALLIANCE.equals(kind) ? Kind.ALLIANCE : PACT.equals(kind) ? Kind.NON_AGGRESSION : Kind.SUPPORT;
        if (agreement == Kind.SUPPORT) {
            Item from = (Item) mover.getSelectedItem();
            Item into = (Item) target.getSelectedItem();
            if (from == null || into == null) {
                status("You have no unit to ask support for.");
                return;
            }
            support = new SupportRequest(from.id, into.id, window.turn());
        }
        GuiEvent event = new GuiEvent(this, GameWindow.PROPOSE);
        event.addParameter(new Proposal(null, self, receiver, agreement, support));
        window.postEvent(event);
    }

    private void showFields() {
        String kind = (String) message.getSelectedItem();
        boolean support = SUPPORT.equals(kind);
        boolean inform = INFORM.equals(kind);
        for (Component c : new Component[] {moverLabel, mover, targetLabel, target}) {
            c.setVisible(support);
        }
        for (Component c : new Component[] {subjectLabel, subject, claimLabel, claim}) {
            c.setVisible(inform);
        }
        revalidate();
        showComposedMove();
    }

    private void fillTargets() {
        DefaultComboBoxModel<Item> targets = new DefaultComboBoxModel<>();
        Item from = (Item) mover.getSelectedItem();
        if (from != null && map != null) {
            List<String> neighbours = new ArrayList<>(map.neighbours(from.id));
            for (String neighbour : neighbours) {
                targets.addElement(new Item(neighbour, Describe.territory(map, neighbour),
                    Palette.wash(Describe.holder(map, neighbour)), Palette.ink(Describe.holder(map, neighbour))));
            }
            targets.addElement(new Item(from.id, HOLDING, Palette.wash(self), Palette.ink(self)));
        }
        target.setModel(targets);
        showComposedMove();
    }

    /**
     * While the human composes a request for support, the move it is about is shown on the map.
     * Anything else being composed shows nothing.
     */
    private void showComposedMove() {
        Item from = (Item) mover.getSelectedItem();
        Item into = (Item) target.getSelectedItem();
        boolean support = open && SUPPORT.equals(message.getSelectedItem()) && from != null && into != null;
        window.spotlight(support ? new SupportRequest(from.id, into.id, window.turn()) : null, self);
    }

    /** While the mouse is over a row that is about a move, the move is shown on the map in the mover's colour. */
    private void showOnMapWhileOver(final Row row, final SupportRequest move, final Power by) {
        if (move == null) {
            return;
        }
        row.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {
                window.spotlight(move, by);
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {
                // Moving onto a button inside the row is not leaving it.
                if (!row.contains(e.getPoint())) {
                    showComposedMove();
                }
            }
        });
    }

    /** What an inform is about: a power's name in its colour if it names one, otherwise as written. */
    private String subjectHtml(String about) {
        for (int i = 0; i < to.getItemCount(); i++) {
            if (to.getItemAt(i).getName().equalsIgnoreCase(about)) {
                return Describe.powerHtml(to.getItemAt(i));
            }
        }
        return "<b>" + Describe.html(about) + "</b>";
    }

    private Row addRow(String text, Color accent) {
        Row row = new Row(text, accent);
        feed.add(row);
        return row;
    }

    private void refresh() {
        feed.revalidate();
        feed.repaint();
        SwingUtilities.invokeLater(() -> {
            JScrollBar bar = scroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }

    /** One line of the inbox: a coloured edge, the text as HTML, and under it either buttons or an outcome. */
    private static final class Row extends JPanel {
        final JLabel text;
        final JLabel warning = new JLabel();
        final JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        final JLabel outcome = new JLabel();
        boolean incoming;
        /** For a request for support: the power that asks. Otherwise null. */
        Power asksSupport;

        Row(String message, Color accent) {
            setLayout(new BorderLayout(6, 2));
            setBackground(Color.WHITE);
            setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(0xE6E6E6)),
                BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 4, 0, 0, accent),
                    BorderFactory.createEmptyBorder(5, 6, 5, 4))));
            text = new JLabel("<html><div style='width:" + TEXT_WIDTH + "px'>" + message + "</div></html>");
            add(text, BorderLayout.CENTER);
            JPanel below = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            below.setOpaque(false);
            buttons.setOpaque(false);
            outcome.setFont(outcome.getFont().deriveFont(Font.ITALIC));
            outcome.setForeground(Palette.MUTED);
            below.add(buttons);
            below.add(outcome);
            warning.setForeground(Palette.BAD);
            warning.setVisible(false);
            JPanel south = new JPanel(new BorderLayout(0, 3));
            south.setOpaque(false);
            south.add(warning, BorderLayout.NORTH);
            south.add(below, BorderLayout.CENTER);
            add(south, BorderLayout.SOUTH);
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        /** Shows or hides the warning that rejecting this request breaks an alliance. */
        void warn(boolean show) {
            if (show && asksSupport != null) {
                warning.setText("<html><div style='width:" + TEXT_WIDTH + "px'><b>"
                    + Describe.html(Describe.refusalWarning(asksSupport)) + "</b></div></html>");
            }
            warning.setVisible(show && asksSupport != null);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    }

    /** Draws the powers and places in a drop-down list with a patch of their colour beside the name. */
    static final class Swatches extends javax.swing.DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index,
                                                      boolean selected, boolean focused) {
            super.getListCellRendererComponent(list, value, index, selected, focused);
            Color patch = null;
            if (value instanceof Power) {
                patch = Palette.of((Power) value);
                setText(((Power) value).getName());
            } else if (value instanceof Item) {
                patch = ((Item) value).ink;
            }
            setIcon(patch == null ? null : new Patch(patch));
            setIconTextGap(6);
            return this;
        }
    }

    /** A small square of colour. */
    private static final class Patch implements javax.swing.Icon {
        private final Color colour;

        Patch(Color colour) {
            this.colour = colour;
        }

        @Override
        public void paintIcon(Component c, java.awt.Graphics g, int x, int y) {
            g.setColor(colour);
            g.fillRoundRect(x, y + 1, 10, 10, 3, 3);
        }

        @Override
        public int getIconWidth() {
            return 10;
        }

        @Override
        public int getIconHeight() {
            return 12;
        }
    }

    /** A territory in a drop-down list: shown by name in the colour of whoever holds it, sent by id. */
    static final class Item {
        final String id;
        final String label;
        /** The colours to mark the name with, or null for none. */
        final Color wash;
        final Color ink;

        Item(String id, String label) {
            this(id, label, null, null);
        }

        Item(String id, String label, Color wash, Color ink) {
            this.id = id;
            this.label = label;
            this.wash = wash;
            this.ink = ink;
        }

        @Override
        public String toString() {
            return label;
        }
    }
}
