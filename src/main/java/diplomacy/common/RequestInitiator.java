package diplomacy.common;

import jade.core.Agent;
import jade.lang.acl.ACLMessage;
import jade.proto.AchieveREInitiator;
import java.util.Date;

/**
 * The initiator side of a FIPA Request conversation, as every request in the system uses
 * (Development Steps, item 4). It adds one thing to AchieveREInitiator: it notices when the
 * responder never answered before the reply-by date, and calls onTimeout() so the subclass can
 * resend or give up.
 */
public abstract class RequestInitiator extends AchieveREInitiator {
    private boolean answered;

    /**
     * @param timeoutMillis how long to wait for the responder before onTimeout() is called
     */
    protected RequestInitiator(Agent a, ACLMessage request, long timeoutMillis) {
        super(a, withDeadline(request, timeoutMillis));
    }

    private static ACLMessage withDeadline(ACLMessage request, long timeoutMillis) {
        request.setReplyByDate(new Date(System.currentTimeMillis() + timeoutMillis));
        return request;
    }

    /** Called when the conversation ended without any answer from the responder. */
    protected void onTimeout() { }

    @Override
    protected void handleInform(ACLMessage inform) {
        answered = true;
    }

    @Override
    protected void handleRefuse(ACLMessage refuse) {
        answered = true;
    }

    @Override
    protected void handleFailure(ACLMessage failure) {
        answered = true;
    }

    @Override
    protected void handleNotUnderstood(ACLMessage notUnderstood) {
        answered = true;
    }

    @Override
    public int onEnd() {
        if (!answered) {
            onTimeout();
        }
        return super.onEnd();
    }
}
