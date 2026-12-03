package diplomacy.playerinterface;

import diplomacy.model.Agreement;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderType;
import diplomacy.model.Outcome;
import diplomacy.model.Power;
import diplomacy.model.SupportRequest;
import diplomacy.model.Territory;

/** Puts the game's objects into words for the human. */
final class Describe {
    private Describe() { }

    /** A territory's name, or its id if the board does not know it. */
    static String territory(MapSnapshot map, String id) {
        Territory territory = map == null ? null : map.territory(id);
        return territory == null ? String.valueOf(id) : territory.getName();
    }

    /** For example "Kingsbarrow moves to Redcairn". */
    static String order(MapSnapshot map, Order order) {
        String unit = territory(map, order.getUnitTerritoryId());
        if (order.getType() == OrderType.MOVE) {
            return unit + " moves to " + territory(map, order.getTargetTerritoryId());
        }
        if (order.getType() == OrderType.SUPPORT) {
            String supported = territory(map, order.getSupportedTerritoryId());
            return order.supportsHold() ? unit + " supports " + supported + " holding"
                : unit + " supports " + supported + " moving to " + territory(map, order.getTargetTerritoryId());
        }
        return unit + " holds";
    }

    static String outcome(Outcome outcome) {
        switch (outcome) {
            case SUCCESS: return "succeeded";
            case BOUNCE: return "bounced";
            case DISLODGED: return "unit destroyed";
            default: return "support did not count";
        }
    }

    /** For example "moving into Redcairn" or "holding". */
    static String support(MapSnapshot map, SupportRequest support) {
        String mover = territory(map, support.getMoverTerritoryId());
        return support.isHold() ? "the unit in " + mover + " holding"
            : "the unit in " + mover + " moving into " + territory(map, support.getTargetTerritoryId());
    }

    /** What a proposal from another power asks of the human. */
    static String incoming(MapSnapshot map, Power from, Kind kind, SupportRequest support) {
        if (kind == Kind.SUPPORT && support != null) {
            return from.getName() + " asks you to support " + support(map, support) + ".";
        }
        return from.getName() + " proposes " + article(kind) + " " + kind.label() + " for this turn.";
    }

    /** What a proposal of the human's asks of another power. */
    static String outgoing(MapSnapshot map, Power to, Kind kind, SupportRequest support) {
        if (kind == Kind.SUPPORT && support != null) {
            return "You asked " + to.getName() + " to support " + support(map, support) + ".";
        }
        return "You proposed " + article(kind) + " " + kind.label() + " to " + to.getName() + ".";
    }

    /** An agreement as one of its parties sees it. */
    static String agreement(MapSnapshot map, Agreement agreement, Power self) {
        boolean mine = self != null && agreement.involves(self);
        String parties = mine ? "with " + agreement.partnerOf(self).getName()
            : "between " + agreement.getFrom().getName() + " and " + agreement.getTo().getName();
        // An agreement broken during negotiation carries the reason; it is shown with it.
        String why = agreement.getNote() == null ? "" : " (" + agreement.getNote() + ")";
        if (agreement.getKind() == Kind.SUPPORT && agreement.getSupport() != null) {
            return "Support " + parties + ": " + agreement.getTo().getName() + " to support "
                + support(map, agreement.getSupport()) + why;
        }
        String label = agreement.getKind().label();
        return Character.toUpperCase(label.charAt(0)) + label.substring(1) + " " + parties + why;
    }

    /** Tells the human that one of their agreements was broken during negotiation, and by whom. */
    static String broken(Agreement agreement, Power self) {
        String partner = agreement.partnerOf(self).getName();
        boolean byMe = self.equals(agreement.getBrokenBy());
        return "Your " + agreement.getKind().label() + " with " + partner + " is broken: "
            + (byMe ? "you refused the support " + partner + " asked for."
                : partner + " refused the support you asked for.")
            + " Neither of you is bound by it any longer.";
    }

    /** Warns the human what rejecting an ally's request for support costs. */
    static String refusalWarning(Power ally) {
        return ally.getName() + " is your ally this turn. Rejecting this request breaks the alliance.";
    }

    private static String article(Kind kind) {
        return kind == Kind.ALLIANCE ? "an" : "a";
    }

    // ----- the same in colour: every power in its own colour, every place in the colour of whoever holds it -----

    /** An order as HTML, with every place in the colour of whoever holds it. */
    static String orderHtml(MapSnapshot map, Order order) {
        String unit = placeHtml(map, order.getUnitTerritoryId());
        if (order.getType() == OrderType.MOVE) {
            return unit + " moves to " + placeHtml(map, order.getTargetTerritoryId());
        }
        if (order.getType() == OrderType.SUPPORT) {
            String supported = placeHtml(map, order.getSupportedTerritoryId());
            return order.supportsHold() ? unit + " supports " + supported + " holding"
                : unit + " supports " + supported + " moving to " + placeHtml(map, order.getTargetTerritoryId());
        }
        return unit + " holds";
    }

    /** A power's name in its colour, as HTML. */
    static String powerHtml(Power power) {
        return "<b><font color='" + Palette.hex(Palette.ink(power)) + "'>" + html(power.getName()) + "</font></b>";
    }

    /** A territory's name as HTML, marked in the colour of the power that holds it; neutral land is marked in sand. */
    static String placeHtml(MapSnapshot map, String id) {
        Power holder = holder(map, id);
        return "<span style='background-color:" + Palette.hex(Palette.wash(holder)) + "'><b><font color='"
            + Palette.hex(Palette.ink(holder)) + "'>&nbsp;" + html(territory(map, id)) + "&nbsp;</font></b></span>";
    }

    /** The power with a unit in a territory, or else the power that controls it. Null for empty neutral land. */
    static Power holder(MapSnapshot map, String id) {
        if (map == null || id == null) {
            return null;
        }
        return map.unitAt(id) != null ? map.unitAt(id).getPower() : map.ownerOf(id);
    }

    /** For example "the unit in Palewater moving into Ravensreach", as HTML. */
    static String supportHtml(MapSnapshot map, SupportRequest support) {
        String mover = placeHtml(map, support.getMoverTerritoryId());
        return support.isHold() ? "the unit in " + mover + " holding"
            : "the unit in " + mover + " moving into " + placeHtml(map, support.getTargetTerritoryId());
    }

    /** What a proposal from another power asks of the human, as HTML. */
    static String incomingHtml(MapSnapshot map, Power from, Kind kind, SupportRequest support) {
        if (kind == Kind.SUPPORT && support != null) {
            return powerHtml(from) + " asks you to support " + supportHtml(map, support) + ".";
        }
        return powerHtml(from) + " proposes " + article(kind) + " <b>" + kind.label() + "</b> for this turn.";
    }

    /** What a proposal of the human's asks of another power, as HTML. */
    static String outgoingHtml(MapSnapshot map, Power to, Kind kind, SupportRequest support) {
        if (kind == Kind.SUPPORT && support != null) {
            return "You asked " + powerHtml(to) + " to support " + supportHtml(map, support) + ".";
        }
        return "You proposed " + article(kind) + " <b>" + kind.label() + "</b> to " + powerHtml(to) + ".";
    }

    /** One of the human's standing agreements, as HTML: who it is with and, for a support, who helps whom where. */
    static String standingHtml(MapSnapshot map, Agreement agreement, Power self) {
        Power partner = agreement.partnerOf(self);
        if (agreement.getKind() == Kind.SUPPORT && agreement.getSupport() != null) {
            SupportRequest support = agreement.getSupport();
            String move = support.isHold() ? "holding in " + placeHtml(map, support.getMoverTerritoryId())
                : "moving from " + placeHtml(map, support.getMoverTerritoryId()) + " into "
                    + placeHtml(map, support.getTargetTerritoryId());
            return self.equals(agreement.getFrom())
                ? powerHtml(partner) + " will <b>support your unit</b> " + move
                : "You promised to <b>support</b> " + powerHtml(partner) + "'s unit " + move;
        }
        String label = agreement.getKind().label();
        return "<b>" + Character.toUpperCase(label.charAt(0)) + label.substring(1) + "</b> with " + powerHtml(partner);
    }

    /** How one of the human's agreements ended, kept or broken, as HTML, for the report on the turn. */
    static String endedHtml(MapSnapshot map, Agreement agreement, Power self, boolean kept) {
        Power partner = agreement.partnerOf(self);
        if (agreement.getKind() == Kind.SUPPORT && agreement.getSupport() != null) {
            SupportRequest support = agreement.getSupport();
            String move = support.isHold() ? "holding in " + placeHtml(map, support.getMoverTerritoryId())
                : "moving from " + placeHtml(map, support.getMoverTerritoryId()) + " into "
                    + placeHtml(map, support.getTargetTerritoryId());
            boolean owedToMe = self.equals(agreement.getFrom());
            if (kept) {
                return owedToMe ? powerHtml(partner) + " supported your unit " + move + ", as promised"
                    : "You supported " + powerHtml(partner) + "'s unit " + move + ", as promised";
            }
            return owedToMe ? powerHtml(partner) + " <b>did not give</b> the support it promised your unit " + move
                : "<b>You did not give</b> the support you promised " + powerHtml(partner) + "'s unit " + move;
        }
        String what = "<b>" + agreement.getKind().label() + "</b> with " + powerHtml(partner);
        if (kept) {
            return "Your " + what + " was kept";
        }
        Power by = agreement.getBrokenBy();
        return by == null ? "You and " + powerHtml(partner) + " both broke your <b>" + agreement.getKind().label() + "</b>"
            : by.equals(self) ? "<b>You broke</b> your " + what
            : powerHtml(by) + " <b>broke</b> your <b>" + agreement.getKind().label() + "</b>";
    }

    /** Who broke an agreement of the human's, as HTML: "Brennmark broke it", "You broke it", "Both of you broke it". */
    static String breakerHtml(Agreement agreement, Power self) {
        Power by = agreement.getBrokenBy();
        if (by == null) {
            return "Both of you broke it";
        }
        return by.equals(self) ? "<b>You</b> broke it" : powerHtml(by) + " <b>broke it</b>";
    }

    /** Escapes text for use inside an HTML label. */
    static String html(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
