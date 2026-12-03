package diplomacy.ontology;

import diplomacy.model.Power;
import jade.content.AgentAction;

/** The Game Master asks an AI Player to play a power with the named personality. Answered with Ready or Failed. */
public class AssignPower implements AgentAction {
    private Power power;
    private String personality;

    public AssignPower() { }

    public AssignPower(Power power, String personality) {
        this.power = power;
        this.personality = personality;
    }

    public Power getPower() { return power; }
    public void setPower(Power power) { this.power = power; }

    public String getPersonality() { return personality; }
    public void setPersonality(String personality) { this.personality = personality; }
}
