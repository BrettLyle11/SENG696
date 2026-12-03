package diplomacy.gamemaster;

import diplomacy.common.Messages;
import diplomacy.model.Phase;
import diplomacy.ontology.Advance;
import diplomacy.ontology.Advanced;
import diplomacy.ontology.NotAllowed;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.AchieveREResponder;

/**
 * Answers the Player Interface's request to end the negotiation phase (MSC 10; UC 03 step 8).
 * If the sender is the human power and the turn is in its negotiation phase, the phase ends
 * and the answer is Advanced. A repeat for a turn that has already been advanced is answered
 * with Advanced again, so a lost reply is safe to resend. Anything else is refused with
 * NotAllowed(reason).
 */
public class AdvanceResponder extends AchieveREResponder {
    private final MessageTemplate template;
    private final GameMasterAgent gm;
    /** True if the request being handled repeats an advance that has already happened. */
    private boolean repeat;

    public AdvanceResponder(GameMasterAgent gm) {
        this(gm, Messages.requestTemplate(Messages.ADVANCE));
    }

    private AdvanceResponder(GameMasterAgent gm, MessageTemplate template) {
        super(gm, template);
        this.gm = gm;
        this.template = template;
    }

    public MessageTemplate getTemplate() {
        return template;
    }

    @Override
    protected ACLMessage handleRequest(ACLMessage request) {
        Advance advance = Messages.content(gm, request, Advance.class);
        if (advance == null) {
            return refuse(request, "the request holds no Advance action");
        }
        if (!gm.isGameRunning()) {
            return refuse(request, "no game is in progress");
        }
        if (!request.getSender().equals(gm.getHumanAID())) {
            return refuse(request, "only the human power can end the negotiation phase");
        }
        if (advance.getPhase() != Phase.NEGOTIATION) {
            return refuse(request, "only the negotiation phase can be ended");
        }
        TurnState state = gm.getController().getState();
        int turn = advance.getTurn();
        if (turn == gm.getTurn() && state == TurnState.NEGOTIATION) {
            repeat = false;
            return null;
        }
        if (turn < gm.getTurn() || (turn == gm.getTurn() && state != TurnState.WAIT_FOR_START)) {
            repeat = true;
            return null;
        }
        return refuse(request, "turn " + turn + " is not in its negotiation phase");
    }

    @Override
    protected ACLMessage prepareResultNotification(ACLMessage request, ACLMessage response) {
        Advance advance = Messages.content(gm, request, Advance.class);
        if (!repeat) {
            gm.getController().onAdvance(request.getSender());
        }
        return Messages.reply(gm, request, ACLMessage.INFORM, new Advanced(advance.getTurn()));
    }

    private ACLMessage refuse(ACLMessage request, String reason) {
        return Messages.reply(gm, request, ACLMessage.REFUSE, new NotAllowed(reason));
    }
}
