package diplomacy.playerinterface;

import diplomacy.model.GameConfig;
import diplomacy.model.Order;
import diplomacy.model.Power;
import diplomacy.model.Proposal;
import jade.core.behaviours.CyclicBehaviour;
import jade.gui.GuiEvent;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Turns what the human does in the window into the agent's actions, and so into messages
 * (Class 07). The window posts GuiEvent objects from the Swing thread; this behaviour takes
 * them off a queue on the agent's own thread, so the window never calls the agent directly
 * and the agent's state is only ever touched by the agent.
 */
public class GuiEventHandler extends CyclicBehaviour {
    /** An event posted just as the behaviour goes to sleep is picked up within this many milliseconds. */
    private static final long POLL = 200;

    private final Queue<GuiEvent> queue = new ConcurrentLinkedQueue<>();
    private final PlayerInterfaceAgent agent;

    public GuiEventHandler(PlayerInterfaceAgent agent) {
        super(agent);
        this.agent = agent;
    }

    /** Called by the window, on the Swing thread. */
    public void post(GuiEvent event) {
        queue.add(event);
        restart();
    }

    @Override
    public void action() {
        GuiEvent event = queue.poll();
        if (event == null) {
            block(POLL);
            return;
        }
        switch (event.getType()) {
            case GameWindow.CONFIGURE:
                agent.requestStart((GameConfig) event.getParameter(0));
                break;
            case GameWindow.PROPOSE:
                agent.propose((Proposal) event.getParameter(0));
                break;
            case GameWindow.INFORM:
                agent.inform((Power) event.getParameter(0), (String) event.getParameter(1),
                    (String) event.getParameter(2));
                break;
            case GameWindow.REPLY:
                agent.answer((String) event.getParameter(0), (Boolean) event.getParameter(1));
                break;
            case GameWindow.END_NEGOTIATIONS:
                agent.endNegotiations();
                break;
            case GameWindow.SUBMIT_ORDERS:
                @SuppressWarnings("unchecked")
                List<Order> orders = (List<Order>) event.getParameter(0);
                agent.submitOrders(orders);
                break;
            case GameWindow.DISMISS_RECAP:
                agent.dismissRecap();
                break;
            case GameWindow.QUIT:
                agent.quit();
                break;
            default:
                PlayerInterfaceAgent.LOG.fine("Unknown GUI event " + event.getType());
        }
    }
}
