package diplomacy.gamemaster;

import diplomacy.common.Messages;
import diplomacy.common.RequestInitiator;
import diplomacy.model.Power;
import diplomacy.ontology.AssignPower;
import diplomacy.ontology.Failed;
import jade.core.AID;
import jade.lang.acl.ACLMessage;

/**
 * Asks one AI Player to play a power with a named personality (MSC 09; UC 01 step 4). There is
 * one per AI power. The AI Player answers INFORM Ready(power), or FAILURE Failed(power,
 * reason) if it cannot take the power, in which case the Game Master aborts setup.
 */
public class AssignPowerInitiator extends RequestInitiator {
    private static final long TIMEOUT = 10000;

    private final Power power;
    private final String personality;
    private final StartGameResponder responder;

    public AssignPowerInitiator(GameMasterAgent gm, StartGameResponder responder, AID aiPlayer, Power power,
                                String personality) {
        super(gm, Messages.request(gm, aiPlayer, new AssignPower(power, personality),
            Messages.conversationId(Messages.ASSIGN, gm)), TIMEOUT);
        this.responder = responder;
        this.power = power;
        this.personality = personality;
    }

    @Override
    protected void handleInform(ACLMessage inform) {
        super.handleInform(inform);
        responder.ready(power);
    }

    @Override
    protected void handleFailure(ACLMessage failure) {
        super.handleFailure(failure);
        Failed failed = Messages.content(myAgent, failure, Failed.class);
        responder.fail(failed != null
            ? power.getName() + " could not play as '" + personality + "': " + failed.getReason()
            : "the AI Player for " + power.getName() + " could not be reached");
    }

    @Override
    protected void handleRefuse(ACLMessage refuse) {
        super.handleRefuse(refuse);
        responder.fail("the AI Player for " + power.getName() + " refused its power");
    }

    @Override
    protected void handleNotUnderstood(ACLMessage notUnderstood) {
        super.handleNotUnderstood(notUnderstood);
        responder.fail("the AI Player for " + power.getName() + " did not understand its assignment");
    }

    @Override
    protected void onTimeout() {
        responder.fail("the AI Player for " + power.getName() + " did not answer");
    }
}
