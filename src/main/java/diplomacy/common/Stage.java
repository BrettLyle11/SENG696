package diplomacy.common;

import jade.core.Agent;
import jade.core.behaviours.Behaviour;

/**
 * One state of an FSMBehaviour that is entered, waits for something to happen, and then
 * leaves with an event that selects the next transition. TurnController and
 * ProposalInitiator build their states from it.
 *
 * <p>enter() runs once each time the FSM arrives in the state. The state then blocks until
 * some other behaviour of the same agent calls finish(event). A Stage resets itself when it
 * ends, so the FSM can come back to it turn after turn.
 */
public abstract class Stage extends Behaviour {
    private boolean entered;
    private boolean complete;
    private int exit;

    protected Stage(Agent a) {
        super(a);
    }

    /** Runs once on arrival in the state. It may call finish() itself if there is nothing to wait for. */
    protected abstract void enter();

    /** Runs on every pass while the state is waiting, for example to check a deadline. */
    protected void waiting() { }

    /** True while the FSM is in this state and waiting. */
    public final boolean isActive() {
        return entered && !complete;
    }

    /** Leaves the state with the given transition event. Ignored unless the state is active. */
    public final void finish(int event) {
        if (isActive()) {
            exit = event;
            complete = true;
            restart();
        }
    }

    @Override
    public final void action() {
        if (!entered) {
            entered = true;
            complete = false;
            exit = 0;
            enter();
        }
        if (!complete) {
            waiting();
        }
        if (!complete) {
            block();
        }
    }

    @Override
    public final boolean done() {
        return complete;
    }

    @Override
    public final int onEnd() {
        entered = false;
        return exit;
    }

    @Override
    public void reset() {
        super.reset();
        entered = false;
        complete = false;
    }
}
