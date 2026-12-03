package diplomacy.model;

import jade.content.Concept;
import java.util.ArrayList;
import java.util.List;

/** The settings the human chooses for a new game (Class 09). */
public class GameConfig implements Concept {
    private int numPowers;
    private String humanPower;
    private List<PersonalityAssignment> personalities = new ArrayList<>();
    private int turnLimit;

    public GameConfig() { }

    public GameConfig(int numPowers, String humanPower, List<PersonalityAssignment> personalities, int turnLimit) {
        this.numPowers = numPowers;
        this.humanPower = humanPower;
        setPersonalities(personalities);
        this.turnLimit = turnLimit;
    }

    public int getNumPowers() { return numPowers; }
    public void setNumPowers(int numPowers) { this.numPowers = numPowers; }

    public String getHumanPower() { return humanPower; }
    public void setHumanPower(String humanPower) { this.humanPower = humanPower; }

    public List<PersonalityAssignment> getPersonalities() { return personalities; }
    public void setPersonalities(List<PersonalityAssignment> personalities) {
        this.personalities = personalities == null ? new ArrayList<>() : personalities;
    }

    public int getTurnLimit() { return turnLimit; }
    public void setTurnLimit(int turnLimit) { this.turnLimit = turnLimit; }

    /** The personality assigned to a power, or null if the config names none for it. */
    public String personalityOf(String powerName) {
        for (PersonalityAssignment a : personalities) {
            if (a.getPowerName() != null && a.getPowerName().equals(powerName)) {
                return a.getPersonalityName();
            }
        }
        return null;
    }
}
