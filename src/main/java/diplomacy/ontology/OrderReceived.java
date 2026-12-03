package diplomacy.ontology;

import diplomacy.model.Power;
import jade.content.Predicate;

/** The Game Master tells a power that its orders for the turn are accepted. */
public class OrderReceived implements Predicate {
    private int turn;
    private Power power;

    public OrderReceived() { }

    public OrderReceived(int turn, Power power) {
        this.turn = turn;
        this.power = power;
    }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public Power getPower() { return power; }
    public void setPower(Power power) { this.power = power; }
}
