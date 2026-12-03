package diplomacy.playerinterface;

import diplomacy.model.Kind;
import diplomacy.model.Phase;
import diplomacy.model.Proposal;
import diplomacy.nationpower.MessageExchange;
import jade.lang.acl.ACLMessage;
import jade.proto.ProposeInitiator;
import java.util.Vector;

/**
 * Sends one of the human's proposals and waits for its reply (Class 07; MSC 10; UC 03 steps 5
 * and 7). The proposal has already passed MessageExchange.validateOutgoing(). If the other
 * power accepts, the agent informs the Logger of the agreement, once and naming both parties,
 * because the human is the proposer. If an ally refuses a request for support, the Logger is
 * told of that too, because it breaks the alliance.
 */
public class ProposalSender extends ProposeInitiator {
    private final Proposal proposal;
    private final PlayerInterfaceAgent agent;

    public ProposalSender(PlayerInterfaceAgent agent, ACLMessage propose, Proposal proposal) {
        super(agent, propose);
        this.agent = agent;
        this.proposal = proposal;
    }

    @Override
    protected void handleAcceptProposal(ACLMessage accept) {
        MessageExchange exchange = agent.getExchange();
        if (exchange.getPhase() != Phase.NEGOTIATION) {
            return;
        }
        exchange.logAgreement(exchange.getTurn(), proposal.getTo(), proposal.getKind(), proposal.getSupport());
        agent.proposalAnswered(proposal, true);
    }

    @Override
    protected void handleRejectProposal(ACLMessage reject) {
        if (proposal.getKind() == Kind.SUPPORT) {
            // An ally that refuses support breaks the alliance. The Logger is told; it records the
            // breach and lets both sides know.
            agent.getExchange().reportRefusal(proposal.getTo(), proposal.getSupport());
        }
        agent.proposalAnswered(proposal, false);
    }

    @Override
    protected void handleAllResponses(Vector responses) {
        // The single reply has already been handled above.
    }
}
