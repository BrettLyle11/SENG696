package diplomacy.aiplayer;

import diplomacy.model.Kind;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Proposal;
import diplomacy.nationpower.MessageExchange;
import jade.lang.acl.ACLMessage;
import jade.proto.ProposeInitiator;
import java.util.Vector;

/**
 * Sends one proposal and waits for its reply (Class 06; MSC 10). There is one instance per
 * proposal. On acceptance it records the commitment, tells the Logger of the agreement, once
 * and naming both parties, and lets the ProposalInitiator know. On refusal it notes the
 * refusal against the other power's trust, and if it was an ally refusing support it tells the
 * Logger, because that breaks the alliance. If the negotiation phase ends first, the
 * ProposalInitiator removes it and the proposal is discarded.
 */
public class ReplyListener extends ProposeInitiator {
    private final Proposal proposal;
    private final ProposalInitiator initiator;
    private final AIPlayerAgent agent;

    public ReplyListener(AIPlayerAgent agent, ACLMessage propose, Proposal proposal, ProposalInitiator initiator) {
        super(agent, propose);
        this.agent = agent;
        this.proposal = proposal;
        this.initiator = initiator;
    }

    @Override
    protected void handleAcceptProposal(ACLMessage accept) {
        MessageExchange exchange = agent.getExchange();
        if (!agent.isPlaying() || exchange.getPhase() != Phase.NEGOTIATION) {
            return;
        }
        Power partner = proposal.getTo();
        int turn = exchange.getTurn();
        agent.getTrust().addCommitment(partner, proposal.getKind(), proposal.getSupport(), turn, true);
        agent.getTrust().notify(partner, true);
        exchange.logAgreement(turn, partner, proposal.getKind(), proposal.getSupport());
        initiator.answered(proposal, true);
    }

    @Override
    protected void handleRejectProposal(ACLMessage reject) {
        if (!agent.isPlaying()) {
            return;
        }
        Power partner = proposal.getTo();
        agent.getTrust().notify(partner, false);
        if (proposal.getKind() == Kind.SUPPORT) {
            // An ally that refuses support breaks the alliance. The Logger is told; it records the
            // breach and lets both sides know, and trust in the partner falls when that arrives.
            agent.getExchange().reportRefusal(partner, proposal.getSupport());
        }
        initiator.answered(proposal, false);
    }

    @Override
    protected void handleAllResponses(Vector responses) {
        // The single reply has already been handled above.
    }
}
