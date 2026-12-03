package diplomacy.ontology;

import jade.content.Predicate;

/** The Logger tells the Game Master that it has recorded the turn. */
public class BoardLogged implements Predicate {
    private int turn;

    public BoardLogged() { }

    public BoardLogged(int turn) { this.turn = turn; }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }
}
