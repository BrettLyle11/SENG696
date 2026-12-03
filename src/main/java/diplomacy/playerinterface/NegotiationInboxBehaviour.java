package diplomacy.playerinterface;

import diplomacy.common.Messages;
import diplomacy.model.Phase;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

/**
 * Receives what other powers send the human during negotiation: proposals and informs
 * (Class 07; MSC 10; UC 03 step 4). Each message goes through
 * MessageExchange.deliverIncoming() first; what passes is filed in the inbox and shown, and
 * what does not, such as a proposal that arrives outside the negotiation phase, is discarded.
 */
public class NegotiationInboxBehaviour extends CyclicBehaviour {
    private final MessageTemplate template = MessageTemplate.or(
        Messages.template(ACLMessage.PROPOSE, Messages.PROPOSE),
        Messages.template(ACLMessage.INFORM, Messages.CLAIM));
    private final MessageTemplate lateReplies = MessageTemplate.or(
        MessageTemplate.MatchPerformative(ACLMessage.ACCEPT_PROPOSAL),
        MessageTemplate.MatchPerformative(ACLMessage.REJECT_PROPOSAL));
    private final PlayerInterfaceAgent agent;

    public NegotiationInboxBehaviour(PlayerInterfaceAgent agent) {
        super(agent);
        this.agent = agent;
    }

    @Override
    public void action() {
        if (agent.getExchange().getPhase() != Phase.NEGOTIATION) {
            // An answer that arrives after its negotiation phase is void: nobody is waiting for it.
            while (myAgent.receive(lateReplies) != null) {
                continue;
            }
        }
        ACLMessage m = myAgent.receive(template);
        if (m == null) {
            block();
            return;
        }
        if (agent.getPower() != null && agent.getExchange().deliverIncoming(m)) {
            agent.getBrain().onIncoming(m);
        }
    }
}
