package diplomacy.ontology;

import diplomacy.model.Power;
import jade.content.Predicate;

/** An AI Player tells the Game Master that it has taken its power and loaded its personality. */
public class Ready implements Predicate {
    private Power power;

    public Ready() { }

    public Ready(Power power) { this.power = power; }

    public Power getPower() { return power; }
    public void setPower(Power power) { this.power = power; }
}
