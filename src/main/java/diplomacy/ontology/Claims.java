package diplomacy.ontology;

import jade.content.Predicate;

/**
 * One power tells another something it claims about the subject. Nothing checks the claim, so
 * the receiver decides how far to believe it.
 */
public class Claims implements Predicate {
    private String subject;
    private String claim;

    public Claims() { }

    public Claims(String subject, String claim) {
        this.subject = subject;
        this.claim = claim;
    }

    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }

    public String getClaim() { return claim; }
    public void setClaim(String claim) { this.claim = claim; }
}
