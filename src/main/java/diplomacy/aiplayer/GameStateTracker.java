package diplomacy.aiplayer;

import diplomacy.model.Agreement;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderResult;
import diplomacy.model.OrderType;
import diplomacy.model.Outcome;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Territory;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps an AI Player's beliefs current (Class 06; UC 02 steps 11 and 12). It takes in every
 * phase start, turn result and relationship report, and from the board works out where the
 * power is threatened and where it could expand. It reads nothing but what the Game Master
 * and the Logger send to this power.
 */
public class GameStateTracker {
    private final Beliefs beliefs = new Beliefs();
    /** The powers that moved against this power in the last turn, with how many orders did so. */
    private final Map<Power, Integer> aggressors = new LinkedHashMap<>();
    /** The powers that broke an agreement with this power in the last report. */
    private final List<Power> betrayers = new ArrayList<>();
    private int lastReportTurn;

    public Beliefs getBeliefs() {
        return beliefs;
    }

    public void setSelf(Power self) {
        beliefs.setSelf(self);
    }

    public void onPhaseStart(Phase phase, int turn, MapSnapshot map) {
        beliefs.setPhase(phase);
        beliefs.setTurn(turn);
        beliefs.setMap(map);
        if (phase == Phase.NEGOTIATION) {
            // A claim is about the turn it was made in, so last turn's intel is dropped.
            beliefs.getIntel().clear();
        }
        refresh();
    }

    /** Takes in a published turn: who moved against this power, then the new board. */
    public void onTurnResult(int turn, MapSnapshot map, TurnResult results) {
        aggressors.clear();
        MapSnapshot before = beliefs.getMap();
        if (before != null && results != null) {
            Set<String> bounced = new HashSet<>();
            for (OrderResult result : results.getResults()) {
                Order order = result.getOrder();
                Unit unit = before.unitAt(order.getUnitTerritoryId());
                boolean movesIn = order.getType() == OrderType.MOVE
                    || (order.getType() == OrderType.SUPPORT && !order.supportsHold());
                if (unit != null && !unit.getPower().equals(beliefs.getSelf()) && movesIn
                        && beliefs.isMine(order.getTargetTerritoryId())) {
                    aggressors.merge(unit.getPower(), 1, Integer::sum);
                }
                if (unit != null && unit.getPower().equals(beliefs.getSelf()) && order.getType() == OrderType.MOVE
                        && result.getOutcome() == Outcome.BOUNCE) {
                    bounced.add(order.getTargetTerritoryId());
                }
            }
            rememberSetbacks(bounced);
        }
        // The board the turn was played on is kept, to see which way units moved.
        beliefs.setPreviousMap(before);
        beliefs.setMap(map);
        refresh();
    }

    /**
     * Counts, for each territory, the turns running in which this power's move into it bounced.
     * A turn without a bounce there takes one off the count, so an old failure is forgotten in
     * time but a standoff that is only paused is not.
     */
    private void rememberSetbacks(Set<String> bounced) {
        Map<String, Integer> setbacks = beliefs.getSetbacks();
        for (Iterator<Map.Entry<String, Integer>> it = setbacks.entrySet().iterator(); it.hasNext();) {
            Map.Entry<String, Integer> entry = it.next();
            if (!bounced.contains(entry.getKey())) {
                if (entry.getValue() <= 1) {
                    it.remove();
                } else {
                    entry.setValue(entry.getValue() - 1);
                }
            }
        }
        for (String territory : bounced) {
            setbacks.merge(territory, 1, Integer::sum);
        }
    }

    public void onRelationshipReport(int turn, List<Agreement> kept, List<Agreement> broken) {
        lastReportTurn = Math.max(lastReportTurn, turn);
    }

    /** The powers that moved against this power in the last turn. */
    public Map<Power, Integer> aggressors() {
        return aggressors;
    }

    /** The powers this AI Player still means to warn others about. Emptied once the warnings are sent. */
    public List<Power> betrayers() {
        return betrayers;
    }

    /** The last turn the Logger has reported on. */
    public int lastReportTurn() {
        return lastReportTurn;
    }

    /**
     * This power's territories that a foreign unit could move into next turn, the most
     * exposed first: supply centres before plain territories, then by how many units are near.
     */
    public List<Territory> findThreats() {
        MapSnapshot map = beliefs.getMap();
        List<Territory> threats = new ArrayList<>();
        final Map<String, Integer> severity = new LinkedHashMap<>();
        for (Territory t : map.getTerritories()) {
            if (beliefs.isMine(t.getId())) {
                int near = beliefs.foreignUnitsNextTo(t.getId()).size() + (beliefs.isWarnedAbout(t.getId()) ? 1 : 0);
                if (near > 0) {
                    threats.add(t);
                    severity.put(t.getId(), near + (t.getIsSupplyCentre() ? 10 : 0));
                }
            }
        }
        threats.sort((a, b) -> Integer.compare(severity.get(b.getId()), severity.get(a.getId())));
        return threats;
    }

    /**
     * The territories next to this power's units that it does not control, the most
     * attractive first: supply centres before plain territories, empty before defended.
     */
    public List<Territory> findOpportunities() {
        MapSnapshot map = beliefs.getMap();
        List<Territory> opportunities = new ArrayList<>();
        final Map<String, Integer> appeal = new LinkedHashMap<>();
        for (Unit unit : map.unitsOf(beliefs.getSelf())) {
            for (String neighbour : map.neighbours(unit.getTerritoryId())) {
                Territory t = map.territory(neighbour);
                if (t != null && !beliefs.getSelf().equals(map.ownerOf(neighbour)) && !appeal.containsKey(neighbour)) {
                    Unit occupant = map.unitAt(neighbour);
                    if (occupant != null && occupant.getPower().equals(beliefs.getSelf())) {
                        continue;
                    }
                    opportunities.add(t);
                    appeal.put(neighbour, (t.getIsSupplyCentre() ? 10 : 0) + (occupant == null ? 2 : 0)
                        + (map.ownerOf(neighbour) == null ? 1 : 0));
                }
            }
        }
        opportunities.sort((a, b) -> Integer.compare(appeal.get(b.getId()), appeal.get(a.getId())));
        return opportunities;
    }

    /** Forgets everything, ready for a new game. */
    public void reset() {
        beliefs.setSelf(null);
        beliefs.setMap(null);
        beliefs.setPreviousMap(null);
        beliefs.setPhase(null);
        beliefs.setTurn(0);
        beliefs.setThreats(new ArrayList<>());
        beliefs.setOpportunities(new ArrayList<>());
        beliefs.getIntel().clear();
        beliefs.getSetbacks().clear();
        aggressors.clear();
        betrayers.clear();
        lastReportTurn = 0;
    }

    private void refresh() {
        if (beliefs.getSelf() != null && beliefs.getMap() != null) {
            beliefs.setThreats(findThreats());
            beliefs.setOpportunities(findOpportunities());
        }
    }
}
