package diplomacy.playerinterface;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderType;
import diplomacy.model.Power;
import diplomacy.model.Unit;
import diplomacy.nationpower.OrderValidator;
import diplomacy.playerinterface.NegotiationInboxPanel.Item;
import jade.gui.GuiEvent;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

/**
 * The orders tab (Class 07; UC 03 steps 9 and 10). There is one row per unit of the human's
 * power, and each unit gets exactly one order: hold, move to a bordering territory, or support
 * another unit. Orders are usually given by dragging units on the map, and each row follows
 * what was dragged; the lists in a row give the same orders without the mouse. Every order is
 * pre-checked as it is entered.
 */
public class OrderPanel extends JPanel {
    private static final String HOLD = "Hold";
    private static final String MOVE = "Move to";
    private static final String SUPPORT = "Support";
    private static final String HOLDING = "holding";

    private final GameWindow window;
    private final OrderValidator validator;
    private final JPanel list = new JPanel();
    private final List<Row> rows = new ArrayList<>();
    private final JLabel status = new JLabel(" ");

    private MapSnapshot map;
    private Power self;
    private Row selected;
    private boolean open;
    private boolean submitted;

    public OrderPanel(GameWindow window, OrderValidator validator) {
        this.window = window;
        this.validator = validator;
        setLayout(new BorderLayout(0, 6));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JLabel how = new JLabel("<html><div style='width:260px'><b>Drag your units on the map.</b> Onto a "
            + "neighbouring territory: move or attack. Onto one of your own units: support it. Two of your units "
            + "sent into the same territory attack it together. Units you leave alone hold.</div></html>");
        how.setBorder(BorderFactory.createEmptyBorder(0, 2, 6, 2));
        add(how, BorderLayout.NORTH);

        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        JPanel holder = new JPanel(new BorderLayout());
        holder.add(list, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(holder);
        scroll.setBorder(BorderFactory.createTitledBorder("One order for each of your units"));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);

        status.setForeground(Palette.MUTED);
        add(status, BorderLayout.SOUTH);
        setEnabled(false);
    }

    /** The orders as entered, one per unit. */
    public List<Order> readOrders() {
        List<Order> orders = new ArrayList<>();
        for (Row row : rows) {
            orders.add(row.order());
        }
        return orders;
    }

    /** Shows the problems the Game Master, or the pre-check, found; the human corrects and submits again. */
    public void markIllegal(List<String> problems) {
        StringBuilder text = new StringBuilder("<html><div style='width:260px'><b>These orders were not accepted:</b>");
        for (String problem : problems) {
            text.append("<br>&bull; ").append(Describe.html(problem));
        }
        status.setText(text.append("</div></html>").toString());
        status.setForeground(Palette.BAD);
        submitted = false;
        for (Row row : rows) {
            row.setEnabled(open);
        }
    }

    /** Opens or closes the tab for the order phase. */
    @Override
    public void setEnabled(boolean open) {
        super.setEnabled(open);
        this.open = open;
        for (Row row : rows) {
            row.setEnabled(open);
        }
        if (!open) {
            select(null);
        }
    }

    /** True while the human can still submit the orders of this turn. */
    boolean canSubmit() {
        return open && !submitted;
    }

    /** Posts the orders to the agent. The rows stay as they are until the Game Master has answered. */
    void submit() {
        if (!canSubmit()) {
            return;
        }
        submitted = true;
        status("Submitting...", Palette.MUTED);
        GuiEvent event = new GuiEvent(this, GameWindow.SUBMIT_ORDERS);
        event.addParameter(readOrders());
        window.postEvent(event);
    }

    /** Lays out one row per unit for the order phase that is starting. Every unit starts on hold. */
    void board(MapSnapshot map, Power self) {
        this.map = map;
        this.self = self;
        list.removeAll();
        rows.clear();
        selected = null;
        submitted = false;
        if (map != null && self != null) {
            for (Unit unit : map.unitsOf(self)) {
                Row row = new Row(unit);
                rows.add(row);
                list.add(row);
            }
        }
        status(map != null && rows.isEmpty() ? "You have no units this turn, so there is nothing to order." : " ",
            Palette.MUTED);
        list.revalidate();
        list.repaint();
        changed();
    }

    /** Shows the units of the turn while orders cannot be given yet, with a line saying why. */
    void waitFor(MapSnapshot map, Power self, String why) {
        board(map, self);
        setEnabled(false);
        status(why, Palette.MUTED);
    }

    /** A territory was clicked on the map: select the unit there, or send the selected unit to it. */
    void boardClicked(String territoryId) {
        if (!open || submitted || map == null) {
            return;
        }
        for (Row row : rows) {
            if (row.unit.getTerritoryId().equals(territoryId)) {
                select(row);
                return;
            }
        }
        if (selected != null && map.adjacent(selected.unit.getTerritoryId(), territoryId)) {
            selected.set(Order.move(selected.unit.getTerritoryId(), territoryId));
        }
    }

    /** A unit was given an order by dragging it on the map: the row of that unit takes the order. */
    void setOrder(Order order) {
        if (!open || submitted || order == null) {
            return;
        }
        for (Row row : rows) {
            if (row.unit.getTerritoryId().equals(order.getUnitTerritoryId())) {
                row.set(order);
                select(row);
                return;
            }
        }
    }

    /** The Game Master confirmed the orders. */
    void accepted() {
        for (Row row : rows) {
            row.setEnabled(false);
        }
        submitted = true;
        select(null);
        status("Orders submitted. Waiting for the other powers and the turn result.", Palette.GOOD);
    }

    private void status(String text, Color colour) {
        status.setText("<html><div style='width:260px'>" + Describe.html(text) + "</div></html>");
        status.setForeground(colour);
    }

    private void select(Row row) {
        if (selected != null) {
            selected.setBackground(null);
        }
        selected = row;
        if (row != null) {
            row.setBackground(new Color(0xFFF3C4));
        }
        window.unitSelected(row == null ? null : row.unit.getTerritoryId());
    }

    private void changed() {
        window.planChanged(readOrders());
    }

    /** The order controls of one unit. */
    private final class Row extends JPanel {
        final Unit unit;
        final JComboBox<String> type = new JComboBox<>(new String[] {HOLD, MOVE, SUPPORT});
        /** The target of a move, or the unit a support is for. */
        final JComboBox<Item> first = new JComboBox<>();
        /** For a support: whether the supported unit holds, or where it moves. */
        final JComboBox<Item> second = new JComboBox<>();
        final JLabel check = new JLabel(" ");
        private boolean filling;

        Row(Unit unit) {
            this.unit = unit;
            setLayout(new GridBagLayout());
            setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(0xDDDDDD)),
                BorderFactory.createEmptyBorder(6, 4, 6, 4)));
            GridBagConstraints c = new GridBagConstraints();
            c.insets = new Insets(1, 3, 1, 3);
            c.anchor = GridBagConstraints.WEST;
            c.gridx = 0;
            c.gridy = 0;
            c.gridwidth = 3;
            JLabel name = new JLabel("Unit in " + Describe.territory(map, unit.getTerritoryId())
                + (map.territory(unit.getTerritoryId()).getIsSupplyCentre() ? "  (supply centre)" : ""));
            name.setFont(name.getFont().deriveFont(Font.BOLD));
            add(name, c);

            c.gridy = 1;
            c.gridwidth = 1;
            type.setPrototypeDisplayValue("Support    ");
            first.setRenderer(new NegotiationInboxPanel.Swatches());
            second.setRenderer(new NegotiationInboxPanel.Swatches());
            add(type, c);
            c.gridx = 1;
            add(first, c);
            c.gridx = 2;
            c.weightx = 1;
            add(second, c);

            c.gridx = 0;
            c.gridy = 2;
            c.gridwidth = 3;
            check.setFont(check.getFont().deriveFont(11f));
            add(check, c);

            type.addActionListener(e -> {
                if (!filling) {
                    fillFirst();
                    update();
                }
            });
            first.addActionListener(e -> {
                if (!filling) {
                    fillSecond();
                    update();
                }
            });
            second.addActionListener(e -> {
                if (!filling) {
                    update();
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (open && !submitted) {
                        select(Row.this);
                    }
                }
            });
            fillFirst();
            validateOrder();
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            type.setEnabled(enabled);
            first.setEnabled(enabled);
            second.setEnabled(enabled);
        }

        /** The order these controls describe. */
        Order order() {
            String at = unit.getTerritoryId();
            Item a = (Item) first.getSelectedItem();
            Item b = (Item) second.getSelectedItem();
            Object kind = type.getSelectedItem();
            if (MOVE.equals(kind)) {
                return Order.move(at, a == null ? null : a.id);
            }
            if (SUPPORT.equals(kind)) {
                if (a == null) {
                    return Order.supportHold(at, null);
                }
                return b == null || b.id.equals(a.id) ? Order.supportHold(at, a.id) : Order.supportMove(at, a.id, b.id);
            }
            return Order.hold(at);
        }

        /** Sets the controls to an order given some other way, such as by dragging on the map. */
        void set(Order order) {
            filling = true;
            type.setSelectedItem(order.getType() == OrderType.MOVE ? MOVE
                : order.getType() == OrderType.SUPPORT ? SUPPORT : HOLD);
            filling = false;
            fillFirst();
            if (order.getType() == OrderType.MOVE) {
                pick(first, order.getTargetTerritoryId());
            } else if (order.getType() == OrderType.SUPPORT) {
                pick(first, order.getSupportedTerritoryId());
                fillSecond();
                pick(second, order.supportsHold() ? order.getSupportedTerritoryId() : order.getTargetTerritoryId());
            }
            update();
        }

        private void pick(JComboBox<Item> choices, String id) {
            filling = true;
            for (int i = 0; i < choices.getItemCount(); i++) {
                if (choices.getItemAt(i).id.equals(id)) {
                    choices.setSelectedIndex(i);
                }
            }
            filling = false;
        }

        /** Where the unit can move, or which units it could support. */
        private void fillFirst() {
            filling = true;
            DefaultComboBoxModel<Item> choices = new DefaultComboBoxModel<>();
            Object kind = type.getSelectedItem();
            String at = unit.getTerritoryId();
            if (MOVE.equals(kind)) {
                for (String neighbour : map.neighbours(at)) {
                    choices.addElement(place(neighbour, Describe.territory(map, neighbour)));
                }
            } else if (SUPPORT.equals(kind)) {
                for (Unit other : map.getUnits()) {
                    if (!other.getTerritoryId().equals(at) && !supportsFor(other.getTerritoryId()).isEmpty()) {
                        choices.addElement(place(other.getTerritoryId(), Describe.territory(map,
                            other.getTerritoryId()) + " (" + other.getPower().getName() + ")"));
                    }
                }
            }
            first.setModel(choices);
            first.setVisible(!HOLD.equals(kind));
            filling = false;
            fillSecond();
        }

        /** What the supported unit may be doing: holding, or moving somewhere this unit can support it into. */
        private void fillSecond() {
            filling = true;
            DefaultComboBoxModel<Item> choices = new DefaultComboBoxModel<>();
            Item supported = (Item) first.getSelectedItem();
            boolean support = SUPPORT.equals(type.getSelectedItem());
            if (support && supported != null) {
                for (Item choice : supportsFor(supported.id)) {
                    choices.addElement(choice);
                }
            }
            second.setModel(choices);
            second.setVisible(support);
            filling = false;
            revalidate();
        }

        /**
         * The ways this unit could support the unit in another territory: holding, if the two
         * border each other, and moving into any territory this unit can support a move into.
         */
        private List<Item> supportsFor(String supported) {
            List<Item> choices = new ArrayList<>();
            String at = unit.getTerritoryId();
            if (map.adjacent(at, supported)) {
                choices.add(new Item(supported, HOLDING));
            }
            for (String target : map.neighbours(supported)) {
                if (OrderValidator.canSupportMove(map, at, supported, target)) {
                    choices.add(place(target, "to " + Describe.territory(map, target)));
                }
            }
            return choices;
        }

        private void update() {
            validateOrder();
            changed();
        }

        /** A territory for a drop-down list, with the colour of whoever holds it. */
        private Item place(String id, String label) {
            Power holder = Describe.holder(map, id);
            return new Item(id, label, Palette.wash(holder), Palette.ink(holder));
        }

        /** The pre-check: says at once whether this order would be accepted. */
        private void validateOrder() {
            String problem = validator.problem(unit, order(), map);
            check.setText(problem == null ? "<html>✓ " + Describe.orderHtml(map, order()) + "</html>"
                : "✗ " + problem);
            check.setForeground(problem == null ? Palette.GOOD : Palette.BAD);
        }
    }
}
