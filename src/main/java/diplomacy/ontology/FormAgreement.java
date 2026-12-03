package diplomacy.ontology;

import diplomacy.model.Kind;
import diplomacy.model.SupportRequest;
import jade.content.AgentAction;

/**
 * One power asks another to enter an agreement with it for the turn. Sent with PROPOSE, and
 * returned unchanged in the ACCEPT_PROPOSAL or REJECT_PROPOSAL. For SUPPORT the proposer asks
 * the receiver to support the move described by support.
 */
public class FormAgreement implements AgentAction {
    private Kind kind;
    private SupportRequest support;

    public FormAgreement() { }

    public FormAgreement(Kind kind, SupportRequest support) {
        this.kind = kind;
        this.support = support;
    }

    public Kind getKind() { return kind; }
    public void setKind(Kind kind) { this.kind = kind; }

    public SupportRequest getSupport() { return support; }
    public void setSupport(SupportRequest support) { this.support = support; }
}
