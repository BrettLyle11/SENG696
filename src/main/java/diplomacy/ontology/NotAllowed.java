package diplomacy.ontology;

import jade.content.Predicate;

/** The Game Master tells whoever asked why it will not end the negotiation phase. Sent with REFUSE. */
public class NotAllowed implements Predicate {
    private String reason;

    public NotAllowed() { }

    public NotAllowed(String reason) { this.reason = reason; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
