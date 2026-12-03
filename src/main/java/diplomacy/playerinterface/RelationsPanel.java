package diplomacy.playerinterface;

import diplomacy.model.Agreement;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderType;
import diplomacy.model.Power;
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import java.awt.BorderLayout;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * The human's agreements for the turn, always in view above the tabs: who is an ally, who is a
 * partner in a non-aggression pact, who has promised to support which of the human's units,
 * and what the human has promised in return. An agreement lasts for the turn it is made in,
 * so the list starts empty every turn. In the order phase it also says whether a promised
 * support has been ordered yet.
 */
final class RelationsPanel extends JPanel {
    private static final int TEXT_WIDTH = 262;
    private static final String WAITING = "#B26A00";

    private final JPanel list = new JPanel();
    private MapSnapshot map;
    private Power self;
    private List<Agreement> agreements = new ArrayList<>();
    private List<Order> planned = new ArrayList<>();
    private boolean ordering;

    RelationsPanel() {
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(6, 8, 0, 8),
            BorderFactory.createTitledBorder("Your agreements this turn")));
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setBorder(BorderFactory.createEmptyBorder(0, 4, 4, 4));
        add(list, BorderLayout.CENTER);
        rebuild();
    }

    /** Shows the agreements of the turn on a board. */
    void show(MapSnapshot map, Power self, List<Agreement> agreements) {
        this.map = map;
        this.self = self;
        this.agreements = new ArrayList<>(agreements);
        rebuild();
    }

    /** The orders the human has planned so far, and whether this is the order phase: promises can then be checked. */
    void setPlanned(List<Order> planned, boolean ordering) {
        this.planned = planned == null ? new ArrayList<>() : new ArrayList<>(planned);
        this.ordering = ordering;
        rebuild();
    }

    private void rebuild() {
        list.removeAll();
        if (self == null || agreements.isEmpty()) {
            JLabel none = line("<font color='" + Palette.hex(Palette.MUTED) + "'>None yet. An agreement lasts for the "
                + "turn it is made in.</font>");
            list.add(none);
        } else {
            // Alliances first, then pacts, then who supports whom.
            for (Kind kind : new Kind[] {Kind.ALLIANCE, Kind.NON_AGGRESSION, Kind.SUPPORT}) {
                for (Agreement agreement : agreements) {
                    if (agreement.getKind() == kind) {
                        list.add(line(describe(agreement)));
                    }
                }
            }
        }
        revalidate();
        repaint();
    }

    private String describe(Agreement agreement) {
        Power partner = agreement.partnerOf(self);
        String bullet = "<font color='" + Palette.hex(Palette.of(partner)) + "'>&#9632;</font> ";
        String text = Describe.standingHtml(map, agreement, self);
        if (agreement.getStatus() == Status.BROKEN) {
            return bullet + "<strike>" + text + "</strike> <font color='" + Palette.hex(Palette.BAD) + "'><b>broken</b>"
                + "</font>: " + Describe.breakerHtml(agreement, self);
        }
        if (agreement.getKind() == Kind.SUPPORT && agreement.getSupport() != null && ordering) {
            text += " " + progress(agreement);
        }
        return bullet + text;
    }

    /** In the order phase: whether the human has ordered what a support agreement needs of it. */
    private String progress(Agreement agreement) {
        SupportRequest support = agreement.getSupport();
        if (self.equals(agreement.getTo())) {
            // The human owes the support.
            for (Order order : planned) {
                if (support.isMetBy(order)) {
                    return good("ordered");
                }
            }
            return waiting("not ordered yet");
        }
        // The human asked for it: the support only helps if the unit does what it was asked support for.
        for (Order order : planned) {
            if (!support.getMoverTerritoryId().equals(order.getUnitTerritoryId())) {
                continue;
            }
            boolean asAsked = support.isHold() ? order.getType() != OrderType.MOVE
                : order.getType() == OrderType.MOVE && support.getTargetTerritoryId().equals(order.getTargetTerritoryId());
            return asAsked ? good("your unit is set to do this") : waiting("your unit is ordered elsewhere");
        }
        return "";
    }

    private static String good(String text) {
        return "<font color='" + Palette.hex(Palette.GOOD) + "'>(" + text + ")</font>";
    }

    private static String waiting(String text) {
        return "<font color='" + WAITING + "'>(" + text + ")</font>";
    }

    private static JLabel line(String html) {
        JLabel label = new JLabel("<html><div style='width:" + TEXT_WIDTH + "px'>" + html + "</div></html>");
        label.setBorder(BorderFactory.createEmptyBorder(1, 0, 2, 0));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }
}
