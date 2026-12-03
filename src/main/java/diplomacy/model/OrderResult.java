package diplomacy.model;

import jade.content.Concept;

/** An order together with what became of it when the turn was adjudicated (Class 09). */
public class OrderResult implements Concept {
    private Order order;
    private Outcome outcome;

    public OrderResult() { }

    public OrderResult(Order order, Outcome outcome) {
        this.order = order;
        this.outcome = outcome;
    }

    public Order getOrder() { return order; }
    public void setOrder(Order order) { this.order = order; }

    public Outcome getOutcome() { return outcome; }
    public void setOutcome(Outcome outcome) { this.outcome = outcome; }

    @Override
    public String toString() {
        return order + ": " + outcome;
    }
}
