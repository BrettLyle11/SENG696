package diplomacy.aiplayer;

import diplomacy.model.Agreement;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.TurnResult;
import diplomacy.nationpower.Brain;
import diplomacy.nationpower.SubmitOrdersInitiator;
import jade.lang.acl.ACLMessage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * The brain of an AI Player (Class 06): it routes each event from the nationpower components
 * to the knowledge and decision components of the agent. The human power has the GuiBrain in
 * its place.
 */
public class AIBrain implements Brain, SubmitOrdersInitiator.Listener {
    private final AIPlayerAgent agent;
    /** The orders last submitted, kept so the illegal ones can be replaced if the Game Master refuses the list. */
    private List<Order> submitted = new ArrayList<>();

    public AIBrain(AIPlayerAgent agent) {
        this.agent = agent;
    }

    @Override
    public void onPhaseStart(Phase phase, int turn, MapSnapshot map) {
        if (agent.getPower() == null) {
            return;
        }
        agent.getTracker().onPhaseStart(phase, turn, map);
        agent.getExchange().setPhase(phase, turn, map);
        if (phase == Phase.NEGOTIATION) {
            explainReasoning(turn);
            agent.startNegotiating(turn);
        } else {
            agent.addBehaviour(new OrderPlannerBehaviour(agent, this, turn));
        }
    }

    /**
     * Writes down, at the start of a turn, how this AI Player reads the game: who is winning,
     * where it is in danger and whom it means to attack. It goes to the reasoning log, which
     * is shown when the game is started with --reasoning.
     */
    private void explainReasoning(int turn) {
        if (!AIPlayerAgent.REASONING.isLoggable(Level.FINE) || !agent.isPlaying()
                || agent.getTracker().getBeliefs().getMap().unitsOf(agent.getPower()).isEmpty()) {
            return;
        }
        try {
            StringBuilder text = new StringBuilder(agent.getPower().getName() + " (" + agent.getPersonality()
                + "), turn " + turn + ":");
            for (String line : agent.assessedPlanner().getAssessment().explain()) {
                text.append(System.lineSeparator()).append("    ").append(line);
            }
            Power victim = agent.getTrust().getVictim(turn);
            if (victim != null) {
                text.append(System.lineSeparator()).append("    trick: offer ").append(victim.getName())
                    .append(" peace, accept whatever it offers, and attack it all the same");
            }
            AIPlayerAgent.REASONING.fine(text.toString());
        } catch (RuntimeException e) {
            // Explaining is a courtesy; it must never get in the way of playing.
            AIPlayerAgent.LOG.log(Level.FINE, agent.getLocalName() + " could not explain its reasoning", e);
        }
    }

    @Override
    public void onPhaseEnd(Phase phase, int turn) {
        agent.getExchange().setPhase(null, turn, null);
        if (phase == Phase.NEGOTIATION) {
            // Proposals still unanswered are discarded with the phase.
            agent.getInitiator().onPhaseEnd();
        }
    }

    @Override
    public void onTurnResult(int turn, MapSnapshot map, TurnResult results) {
        if (agent.getPower() == null) {
            return;
        }
        agent.getTracker().onTurnResult(turn, map, results);
        for (Map.Entry<Power, Integer> aggressor : agent.getTracker().aggressors().entrySet()) {
            agent.getTrust().onHostility(aggressor.getKey(), aggressor.getValue());
        }
    }

    @Override
    public void onRelationshipUpdate(int turn, List<Agreement> kept, List<Agreement> broken) {
        if (agent.getPower() == null) {
            return;
        }
        List<Power> betrayers = agent.getTrust().onAgreementEvaluated(turn, kept, broken);
        agent.getTracker().onRelationshipReport(turn, kept, broken);
        for (Power betrayer : betrayers) {
            if (!agent.getTracker().betrayers().contains(betrayer)) {
                agent.getTracker().betrayers().add(betrayer);
            }
        }
        agent.getInitiator().newInfo();
    }

    /**
     * An alliance of this power's ended during negotiation because one ally refused the other
     * support. Neither side is bound by it any longer, and the one that was refused remembers
     * who let it down.
     */
    @Override
    public void onAgreementBroken(Agreement agreement) {
        Power self = agent.getPower();
        if (self == null || !agreement.involves(self)) {
            return;
        }
        Power partner = agreement.partnerOf(self);
        agent.getExchange().allianceEnded(partner);
        boolean betrayed = agent.getTrust().onBrokenInNegotiation(agreement);
        if (betrayed && !agent.getTracker().betrayers().contains(partner)) {
            agent.getTracker().betrayers().add(partner);
        }
        AIPlayerAgent.LOG.fine(agent.getLocalName() + ": " + agreement);
        agent.getInitiator().newInfo();
    }

    @Override
    public void onGameOver(Power winner, MapSnapshot map) {
        AIPlayerAgent.LOG.fine(agent.getLocalName() + " leaves the game; winner " + winner);
        submitted = new ArrayList<>();
        agent.leaveGame();
    }

    @Override
    public void onIncoming(ACLMessage m) {
        agent.getInitiator().newInfo();
    }

    /** Remembers the orders being submitted. */
    void submitting(List<Order> orders) {
        submitted = new ArrayList<>(orders);
    }

    @Override
    public void ordersAccepted(int turn) {
        // Nothing more to do until the turn is published.
    }

    /**
     * The Game Master refused the list (UC 02 exception 10a). The local check is only
     * advisory, so the illegal orders are replaced by holds, which are always legal, and the
     * list is submitted again.
     */
    @Override
    public void ordersRefused(int turn, List<Order> illegal) {
        List<Order> corrected = new ArrayList<>();
        for (Order order : submitted) {
            corrected.add(illegal.contains(order) ? Order.hold(order.getUnitTerritoryId()) : order);
        }
        AIPlayerAgent.LOG.warning(agent.getLocalName() + " had orders refused, resubmitting: " + illegal);
        submitting(corrected);
        agent.submit(turn, corrected);
    }

    @Override
    public boolean stillOrdering(int turn) {
        return agent.getPower() != null && agent.getRelay().getPhase() == Phase.ORDER
            && agent.getRelay().getTurn() == turn;
    }
}
