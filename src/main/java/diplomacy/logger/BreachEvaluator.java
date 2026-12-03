package diplomacy.logger;

import diplomacy.model.Agreement;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderResult;
import diplomacy.model.OrderType;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.RelationshipReport;
import diplomacy.model.Status;
import diplomacy.model.Territory;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Judges every agreement of a turn against the orders that were actually given in it
 * (Class 08; UC 04 step 4; Section 7).
 *
 * <ul>
 * <li>A non-aggression pact or an alliance is broken by moving into, or supporting a move
 *     into, the other party's territory. Giving the order is the breach, whether or not the
 *     move succeeded.
 * <li>A support agreement is broken when the promised support is not given.
 * <li>An alliance is also broken when one ally agreed to support the other and then did not:
 *     a broken support agreement between the two allies in the same turn.
 * </ul>
 *
 * Every broken agreement is marked with who broke it and how, so the parties can be told. If
 * both parties broke a pact in the same turn, neither is named and the note tells of both.
 *
 * <p>An ally that refuses outright to give support breaks the alliance earlier, during the
 * negotiation phase; the AgreementLog records that when it happens. Such an alliance is not
 * judged again here, but it is listed as broken in the turn's reports.
 */
public class BreachEvaluator {
    private final GameLogStore store;

    public BreachEvaluator(GameLogStore store) {
        this.store = store;
    }

    /**
     * Marks each of the given agreements KEPT or BROKEN and writes one relationship report per
     * power to the log. Returns the reports, keyed by the power each one is for.
     */
    public Map<Power, RelationshipReport> evaluate(int turn, TurnResult results, List<Agreement> agreements) {
        MapSnapshot before = store.readAll().boardBefore(turn);

        // Support agreements first, because a broken one also breaks an alliance between the same two.
        for (Agreement agreement : agreements) {
            if (agreement.getKind() == Kind.SUPPORT) {
                if (supportGiven(agreement, results, before)) {
                    keep(agreement);
                } else {
                    breach(agreement, agreement.getTo(),
                        agreement.getTo().getName() + " did not order the support it promised");
                }
            }
        }
        for (Agreement agreement : agreements) {
            if (agreement.getKind() != Kind.SUPPORT) {
                judgePact(agreement, results, before, agreements);
            }
        }

        // An alliance already broken during negotiation, by an ally refusing support, was not
        // judged here, but it was broken in this turn and belongs in the turn's reports.
        List<Agreement> reported = new ArrayList<>(agreements);
        for (Agreement earlier : store.readAll().getAgreements()) {
            if (earlier.getTurn() == turn && earlier.wasBrokenInNegotiation() && !reported.contains(earlier)) {
                reported.add(earlier);
            }
        }

        Map<Power, RelationshipReport> reports = new LinkedHashMap<>();
        for (Power power : before.powers()) {
            reports.put(power, new RelationshipReport(turn, power));
        }
        for (Agreement agreement : reported) {
            for (Power party : new Power[] {agreement.getFrom(), agreement.getTo()}) {
                RelationshipReport report = reports.computeIfAbsent(party, p -> new RelationshipReport(turn, p));
                (agreement.getStatus() == Status.KEPT ? report.getKept() : report.getBroken()).add(agreement.copy());
            }
        }
        for (RelationshipReport report : reports.values()) {
            store.appendReport(report);
        }
        store.flush();
        return reports;
    }

    /** A pact or an alliance: broken by an attack from either side, and an alliance also by support promised and not given. */
    private void judgePact(Agreement agreement, TurnResult results, MapSnapshot before, List<Agreement> agreements) {
        Power one = agreement.getFrom();
        Power other = agreement.getTo();
        Order byOne = attackOn(one, other, results, before);
        Order byOther = attackOn(other, one, results, before);
        if (byOne != null && byOther != null) {
            breach(agreement, null, "both broke it: " + describe(one, byOne, before) + ", and "
                + describe(other, byOther, before));
        } else if (byOne != null) {
            breach(agreement, one, describe(one, byOne, before));
        } else if (byOther != null) {
            breach(agreement, other, describe(other, byOther, before));
        } else {
            Agreement denied = agreement.getKind() == Kind.ALLIANCE ? supportDenied(agreement, agreements) : null;
            if (denied != null) {
                breach(agreement, denied.getTo(), denied.getTo().getName()
                    + " did not order the support it promised its ally");
            } else {
                keep(agreement);
            }
        }
    }

    private void keep(Agreement agreement) {
        agreement.setStatus(Status.KEPT);
        store.setAgreementStatus(agreement.getId(), Status.KEPT);
    }

    /** Marks an agreement broken by the orders of its turn. by is null if both parties broke it. */
    private void breach(Agreement agreement, Power by, String how) {
        agreement.setStatus(Status.BROKEN);
        agreement.setBrokenBy(by);
        agreement.setNote(how);
        agreement.setBrokenIn(Phase.ORDER);
        store.markBroken(agreement.getId(), by, how, Phase.ORDER);
    }

    /** True if the power that promised support ordered one of its units to give exactly that support. */
    private static boolean supportGiven(Agreement agreement, TurnResult results, MapSnapshot before) {
        for (OrderResult result : results.getResults()) {
            Order order = result.getOrder();
            if (agreement.getTo().equals(issuer(order, before)) && agreement.getSupport() != null
                    && agreement.getSupport().isMetBy(order)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The order with which the aggressor moved into the victim's territory, or supported
     * anyone's move into it. Null if it gave no such order.
     */
    private static Order attackOn(Power aggressor, Power victim, TurnResult results, MapSnapshot before) {
        for (OrderResult result : results.getResults()) {
            Order order = result.getOrder();
            if (!aggressor.equals(issuer(order, before))) {
                continue;
            }
            boolean movesIn = order.getType() == OrderType.MOVE;
            boolean supportsMoveIn = order.getType() == OrderType.SUPPORT && !order.supportsHold();
            if ((movesIn || supportsMoveIn) && isTerritoryOf(victim, order.getTargetTerritoryId(), before)) {
                return order;
            }
        }
        return null;
    }

    /** For example "Avaria moved into Ironvale" or "Avaria supported a move into Ironvale". */
    private static String describe(Power aggressor, Order order, MapSnapshot before) {
        Territory target = before.territory(order.getTargetTerritoryId());
        String where = target == null ? order.getTargetTerritoryId() : target.getName();
        return aggressor.getName() + (order.getType() == OrderType.MOVE ? " moved into " : " supported a move into ")
            + where;
    }

    /** A support agreement between the two allies, made in the same turn, that was broken. Null if there is none. */
    private static Agreement supportDenied(Agreement alliance, List<Agreement> agreements) {
        for (Agreement other : agreements) {
            if (other.getKind() == Kind.SUPPORT && other.getStatus() == Status.BROKEN
                    && other.involves(alliance.getFrom()) && other.involves(alliance.getTo())) {
                return other;
            }
        }
        return null;
    }

    private static boolean isTerritoryOf(Power power, String territoryId, MapSnapshot before) {
        Unit unit = before.unitAt(territoryId);
        return power.equals(before.ownerOf(territoryId)) || (unit != null && power.equals(unit.getPower()));
    }

    /** The power whose unit was given an order: the owner of the unit that stood there before the turn. */
    private static Power issuer(Order order, MapSnapshot before) {
        Unit unit = before.unitAt(order.getUnitTerritoryId());
        return unit == null ? null : unit.getPower();
    }
}
