package diplomacy.ontology;

import diplomacy.model.Order;
import jade.content.AgentAction;
import java.util.ArrayList;
import java.util.List;

/**
 * A power asks the Game Master to take its orders for the turn, one for each of its units.
 * Answered with OrderReceived or IllegalOrders.
 */
public class SubmitOrders implements AgentAction {
    private int turn;
    private List<Order> orders = new ArrayList<>();

    public SubmitOrders() { }

    public SubmitOrders(int turn, List<Order> orders) {
        this.turn = turn;
        setOrders(orders);
    }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public List<Order> getOrders() { return orders; }
    public void setOrders(List<Order> orders) { this.orders = orders == null ? new ArrayList<>() : orders; }
}
