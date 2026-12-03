package diplomacy.ontology;

import diplomacy.model.GameRecap;
import jade.content.Predicate;

/** The Logger gives the Player Interface the recap of the finished game. */
public class Recap implements Predicate {
    private GameRecap recap;

    public Recap() { }

    public Recap(GameRecap recap) { this.recap = recap; }

    public GameRecap getRecap() { return recap; }
    public void setRecap(GameRecap recap) { this.recap = recap; }
}
