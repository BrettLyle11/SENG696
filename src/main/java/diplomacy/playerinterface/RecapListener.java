package diplomacy.playerinterface;

import diplomacy.common.Messages;
import diplomacy.ontology.Recap;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

/**
 * Picks up the recap the Logger sends when a game is over and has the window show it
 * (Class 07; MSC 12; UC 03 step 15). The recap goes to this agent alone.
 */
public class RecapListener extends CyclicBehaviour {
    private final MessageTemplate template = Messages.template(ACLMessage.INFORM, Messages.RECAP);
    private final PlayerInterfaceAgent agent;

    public RecapListener(PlayerInterfaceAgent agent) {
        super(agent);
        this.agent = agent;
    }

    @Override
    public void action() {
        ACLMessage inform = myAgent.receive(template);
        if (inform == null) {
            block();
            return;
        }
        Recap recap = Messages.content(myAgent, inform, Recap.class);
        if (recap != null && recap.getRecap() != null) {
            agent.getWindow().showRecap(recap.getRecap());
        }
    }
}
