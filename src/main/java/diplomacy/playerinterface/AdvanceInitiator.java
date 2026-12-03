package diplomacy.playerinterface;

import diplomacy.common.Messages;
import diplomacy.common.RequestInitiator;
import diplomacy.model.Phase;
import diplomacy.ontology.Advance;
import diplomacy.ontology.NotAllowed;
import jade.core.AID;
import jade.lang.acl.ACLMessage;

/**
 * Asks the Game Master to end the negotiation phase when the human clicks End Negotiations
 * (MSC 10; UC 03 step 8). It resends, in the same conversation, until the Game Master
 * confirms with Advanced; a repeat is safe because the Game Master answers a turn it has
 * already advanced with Advanced again.
 */
public class AdvanceInitiator extends RequestInitiator {
    private static final long TIMEOUT = 3000;

    private final int turn;
    private final PlayerInterfaceAgent agent;
    private final AID gameMaster;
    private final String conversation;

    public AdvanceInitiator(PlayerInterfaceAgent agent, AID gameMaster, int turn) {
        this(agent, gameMaster, turn, Messages.conversationId(Messages.ADVANCE, agent));
    }

    private AdvanceInitiator(PlayerInterfaceAgent agent, AID gameMaster, int turn, String conversation) {
        super(agent, Messages.request(agent, gameMaster, new Advance(Phase.NEGOTIATION, turn), conversation), TIMEOUT);
        this.agent = agent;
        this.gameMaster = gameMaster;
        this.turn = turn;
        this.conversation = conversation;
    }

    @Override
    protected void handleInform(ACLMessage inform) {
        super.handleInform(inform);
        agent.getBrain().advanced(turn);
    }

    @Override
    protected void handleRefuse(ACLMessage refuse) {
        super.handleRefuse(refuse);
        NotAllowed reason = Messages.content(agent, refuse, NotAllowed.class);
        agent.getWindow().showProblem("The Game Master will not end the phase: "
            + (reason == null ? "no reason given" : reason.getReason()) + ".");
    }

    @Override
    protected void handleFailure(ACLMessage failure) {
        super.handleFailure(failure);
        resend();
    }

    @Override
    protected void onTimeout() {
        resend();
    }

    private void resend() {
        // Only while this turn's negotiation phase is still the current one for the human.
        if (agent.getRelay().getPhase() == Phase.NEGOTIATION && agent.getRelay().getTurn() == turn) {
            agent.addBehaviour(new AdvanceInitiator(agent, gameMaster, turn, conversation));
        }
    }
}
