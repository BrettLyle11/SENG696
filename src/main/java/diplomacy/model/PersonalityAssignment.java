package diplomacy.model;

import jade.content.Concept;

/**
 * The personality, by name, that an AI power is to play with (Class 09). SL has no map type,
 * so a GameConfig carries its power-to-personality map as a list of these entries.
 */
public class PersonalityAssignment implements Concept {
    private String powerName;
    private String personalityName;

    public PersonalityAssignment() { }

    public PersonalityAssignment(String powerName, String personalityName) {
        this.powerName = powerName;
        this.personalityName = personalityName;
    }

    public String getPowerName() { return powerName; }
    public void setPowerName(String powerName) { this.powerName = powerName; }

    public String getPersonalityName() { return personalityName; }
    public void setPersonalityName(String personalityName) { this.personalityName = personalityName; }
}
