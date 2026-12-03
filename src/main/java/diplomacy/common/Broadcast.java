package diplomacy.common;

import diplomacy.ontology.Ack;
import jade.content.Predicate;
import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.Behaviour;
import jade.core.behaviours.WakerBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sends a predicate to every receiver and resends it until each one has acknowledged
 * (Development Steps, item 2; Section 6). The input is a predicate every receiver must get and
 * the output is an Ack(id) from each of them. The WakerBehaviour inside resends, after
 * retryInterval, to the receivers that have not acknowledged, so no power misses a phase or a
 * result.
 */
public class Broadcast extends Behaviour {
    private final Predicate predicate;
    private final List<AID> receivers;
    private final Set<AID> acked = new HashSet<>();
    private WakerBehaviour retry;

    private final String id;
    private final long retryInterval;
    private final Runnable whenAcked;
    private final MessageTemplate ackTemplate;
    private boolean sent;
    private boolean cancelled;

    /**
     * @param id the broadcast's id, which is also the conversation id of the message and of its acks
     * @param whenAcked run once, on the agent's thread, when every receiver has acknowledged; may be null
     */
    public Broadcast(Agent a, Predicate predicate, List<AID> receivers, String id, long retryInterval,
                     Runnable whenAcked) {
        super(a);
        this.predicate = predicate;
        this.receivers = new ArrayList<>(receivers);
        this.id = id;
        this.retryInterval = retryInterval;
        this.whenAcked = whenAcked;
        this.ackTemplate = MessageTemplate.and(MessageTemplate.MatchPerformative(ACLMessage.INFORM),
            MessageTemplate.MatchConversationId(id));
    }

    public String getId() {
        return id;
    }

    @Override
    public void action() {
        if (!sent) {
            sent = true;
            sendTo(receivers);
            armRetry();
        }
        ACLMessage ack = myAgent.receive(ackTemplate);
        while (ack != null) {
            if (Messages.content(myAgent, ack, Ack.class) != null) {
                onAck(ack.getSender());
            }
            ack = myAgent.receive(ackTemplate);
        }
        if (!done()) {
            block();
        }
    }

    private void onAck(AID from) {
        if (receivers.contains(from)) {
            acked.add(from);
        }
    }

    @Override
    public boolean done() {
        return cancelled || acked.containsAll(receivers);
    }

    @Override
    public int onEnd() {
        disarm();
        if (!cancelled && whenAcked != null) {
            whenAcked.run();
        }
        return super.onEnd();
    }

    /** Stops resending and ends the broadcast without running whenAcked. Used when its phase is over. */
    public void cancel() {
        if (!done()) {
            cancelled = true;
            disarm();
            restart();
        }
    }

    private void sendTo(List<AID> targets) {
        if (targets.isEmpty()) {
            return;
        }
        ACLMessage m = Messages.inform(myAgent, null, predicate, id);
        for (AID target : targets) {
            m.addReceiver(target);
        }
        myAgent.send(m);
    }

    private void armRetry() {
        retry = new WakerBehaviour(myAgent, retryInterval) {
            @Override
            protected void onWake() {
                if (!Broadcast.this.done()) {
                    List<AID> missing = new ArrayList<>(receivers);
                    missing.removeAll(acked);
                    sendTo(missing);
                    armRetry();
                }
            }
        };
        myAgent.addBehaviour(retry);
    }

    private void disarm() {
        if (retry != null) {
            myAgent.removeBehaviour(retry);
            retry = null;
        }
    }
}
