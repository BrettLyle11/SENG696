package diplomacy.ontology;

import diplomacy.model.Agreement;
import jade.content.Predicate;

/**
 * The Logger tells the two parties to an agreement that it was broken while the negotiation
 * phase was still going on, which happens when an ally refuses the support it was asked for.
 * The agreement carries who broke it and how. Agreements broken by a turn's orders are
 * reported after the turn instead, in a RelationshipUpdate.
 */
public class AgreementBroken implements Predicate {
    private Agreement agreement;

    public AgreementBroken() { }

    public AgreementBroken(Agreement agreement) {
        this.agreement = agreement;
    }

    public Agreement getAgreement() { return agreement; }
    public void setAgreement(Agreement agreement) { this.agreement = agreement; }
}
