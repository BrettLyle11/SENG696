package diplomacy.ontology;

import diplomacy.model.Order;
import jade.content.Predicate;
import java.util.ArrayList;
import java.util.List;

/** The Game Master tells a power which of its orders are illegal, so the list is not accepted. Sent with REFUSE. */
public class IllegalOrders implements Predicate {
    private int turn;
    private List<Order> orders = new ArrayList<>();

    public IllegalOrders() { }

    public IllegalOrders(int turn, List<Order> orders) {
        this.turn = turn;
        setOrders(orders);
    }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public List<Order> getOrders() { return orders; }
    public void setOrders(List<Order> orders) { this.orders = orders == null ? new ArrayList<>() : orders; }
}
