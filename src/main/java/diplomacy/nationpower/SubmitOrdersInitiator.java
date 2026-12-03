package diplomacy.nationpower;

import diplomacy.common.Messages;
import diplomacy.common.RequestInitiator;
import diplomacy.model.Order;
import diplomacy.ontology.IllegalOrders;
import diplomacy.ontology.SubmitOrders;
import jade.core.AID;
import jade.core.Agent;
import jade.lang.acl.ACLMessage;
import java.util.ArrayList;
import java.util.List;

/**
 * Submits a power's orders for the turn and waits for the Game Master to confirm receipt
 * (MSC 11; Classes 06 and 07). The Game Master answers INFORM OrderReceived, or REFUSE
 * IllegalOrders naming the orders it will not take. If no answer comes the same list is sent
 * again in the same conversation; the Game Master confirms a repeat without counting it twice.
 */
public class SubmitOrdersInitiator extends RequestInitiator {
    /** What the power does with the Game Master's answer. The AI regenerates; the human corrects. */
    public interface Listener {
        /** The Game Master accepted the orders. */
        void ordersAccepted(int turn);

        /** The Game Master refused the list because of these orders. */
        void ordersRefused(int turn, List<Order> illegal);

        /** True while the power is still in the order phase of this turn, so an unanswered list is worth resending. */
        boolean stillOrdering(int turn);
    }

    private static final long TIMEOUT = 4000;

    private final int turn;
    private final List<Order> orders;
    private final AID gameMaster;
    private final Listener listener;
    private final String conversation;

    public SubmitOrdersInitiator(Agent a, AID gameMaster, int turn, List<Order> orders, Listener listener) {
        this(a, gameMaster, turn, orders, listener, Messages.conversationId(Messages.ORDERS, a));
    }

    private SubmitOrdersInitiator(Agent a, AID gameMaster, int turn, List<Order> orders, Listener listener,
                                  String conversation) {
        super(a, Messages.request(a, gameMaster, new SubmitOrders(turn, new ArrayList<>(orders)), conversation),
            TIMEOUT);
        this.gameMaster = gameMaster;
        this.turn = turn;
        this.orders = new ArrayList<>(orders);
        this.listener = listener;
        this.conversation = conversation;
    }

    @Override
    protected void handleInform(ACLMessage inform) {
        super.handleInform(inform);
        listener.ordersAccepted(turn);
    }

    @Override
    protected void handleRefuse(ACLMessage refuse) {
        super.handleRefuse(refuse);
        IllegalOrders illegal = Messages.content(myAgent, refuse, IllegalOrders.class);
        // A refusal for another turn means this list arrived out of phase and is simply void.
        if (illegal != null && illegal.getTurn() == turn && listener.stillOrdering(turn)) {
            listener.ordersRefused(turn, illegal.getOrders());
        }
    }

    @Override
    protected void handleFailure(ACLMessage failure) {
        super.handleFailure(failure);
        resend();
    }

    @Override
    protected void onTimeout() {
        resend();
    }

    private void resend() {
        if (listener.stillOrdering(turn)) {
            myAgent.addBehaviour(new SubmitOrdersInitiator(myAgent, gameMaster, turn, orders, listener, conversation));
        }
    }
}
