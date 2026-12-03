package diplomacy.ontology;

import diplomacy.model.Power;
import jade.content.Predicate;

/** An AI Player tells the Game Master that it could not take its power, and why. Sent with FAILURE. */
public class Failed implements Predicate {
    private Power power;
    private String reason;

    public Failed() { }

    public Failed(Power power, String reason) {
        this.power = power;
        this.reason = reason;
    }

    public Power getPower() { return power; }
    public void setPower(Power power) { this.power = power; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
