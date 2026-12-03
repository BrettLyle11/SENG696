package diplomacy.ontology;

import jade.content.Predicate;

/** A power tells the sender of a broadcast that the broadcast reached it. id is the broadcast's id. */
public class Ack implements Predicate {
    private String id;

    public Ack() { }

    public Ack(String id) { this.id = id; }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
}
