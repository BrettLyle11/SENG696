package diplomacy.model;

import jade.content.Concept;

/**
 * A nation in the game, played by the human or by an AI Player (Class 09).
 * Two Power objects are the same power when their names match, so a Power can key a map
 * whether it was built locally or decoded from a message.
 */
public class Power implements Concept {
    private String name;
    private String colour;
    private boolean isHuman;

    public Power() { }

    public Power(String name, String colour, boolean isHuman) {
        this.name = name;
        this.colour = colour;
        this.isHuman = isHuman;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getColour() { return colour; }
    public void setColour(String colour) { this.colour = colour; }

    public boolean getIsHuman() { return isHuman; }
    public void setIsHuman(boolean isHuman) { this.isHuman = isHuman; }

    @Override
    public boolean equals(Object o) {
        return o instanceof Power && name != null && name.equals(((Power) o).name);
    }

    @Override
    public int hashCode() {
        return name == null ? 0 : name.hashCode();
    }

    @Override
    public String toString() {
        return name;
    }
}
