package diplomacy.aiplayer;

import diplomacy.model.Kind;
import diplomacy.model.Order;
import diplomacy.model.Unit;
import jade.core.behaviours.OneShotBehaviour;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

/**
 * Plans and submits an AI Player's orders, once per order phase (MSC 11; UC 02 steps 9 and
 * 10): the OrderPlanner assesses the board, weighs the promises made this turn and generates
 * one order per unit; the OrderValidator checks them locally; then they are submitted.
 */
public class OrderPlannerBehaviour extends OneShotBehaviour {
    private final int turn;
    private final AIPlayerAgent agent;
    private final AIBrain brain;

    public OrderPlannerBehaviour(AIPlayerAgent agent, AIBrain brain, int turn) {
        super(agent);
        this.agent = agent;
        this.brain = brain;
        this.turn = turn;
    }

    @Override
    public void action() {
        if (!agent.isPlaying() || !brain.stillOrdering(turn)) {
            return;
        }
        List<Order> orders;
        try {
            orders = plan();
            // The local check is advisory, and the Game Master has the last word.
            List<String> problems = agent.getValidator().validate(agent.getPower(), orders,
                agent.getTracker().getBeliefs().getMap());
            if (!problems.isEmpty()) {
                AIPlayerAgent.LOG.warning(agent.getLocalName() + " planned illegal orders " + problems + "; holding");
                orders = holdEverything();
            }
        } catch (RuntimeException e) {
            // The order phase ends only when every power has submitted, so a power that cannot
            // plan must still submit something. Holding is always legal.
            AIPlayerAgent.LOG.log(Level.WARNING, agent.getLocalName() + " could not plan its orders; holding", e);
            orders = holdEverything();
        }
        brain.submitting(orders);
        agent.submit(turn, orders);
    }

    private List<Order> plan() {
        List<Commitment> commitments = agent.getTrust().getActiveCommitments(turn);
        OrderPlanner planner = agent.getPlanner();
        planner.assess(agent.getTracker().getBeliefs(), agent.getTrust(), commitments);
        if (!commitments.isEmpty()) {
            planner.weighPromises(commitments);
            // Promises to be broken change which territories are off limits, so look again.
            planner.assess(agent.getTracker().getBeliefs(), agent.getTrust(), commitments);
            for (Commitment commitment : commitments) {
                if (!commitment.isHonoured()) {
                    Kind kind = commitment.getAgreement().getKind();
                    AIPlayerAgent.REASONING.fine(agent.getPower().getName() + ", turn " + turn + ": breaks its "
                        + (kind == Kind.SUPPORT ? "promise of support to " : kind.label() + " with ")
                        + commitment.getPartner().getName()
                        + (commitment.isFeigned() ? ", which it never meant to keep" : ", because breaking it pays"));
                }
            }
        }
        return planner.generateOrders();
    }

    private List<Order> holdEverything() {
        List<Order> orders = new ArrayList<>();
        for (Unit unit : agent.getTracker().getBeliefs().getMap().unitsOf(agent.getPower())) {
            orders.add(Order.hold(unit.getTerritoryId()));
        }
        return orders;
    }
}
