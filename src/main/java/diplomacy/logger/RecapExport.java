package diplomacy.logger;

import diplomacy.common.Messages;
import diplomacy.model.Agreement;
import diplomacy.model.GameRecap;
import diplomacy.model.Power;
import diplomacy.model.TurnResult;
import diplomacy.ontology.Recap;
import jade.core.AID;
import jade.core.behaviours.OneShotBehaviour;
import java.util.List;

/**
 * Exports the recap when a game is over (MSC 12; UC 04 step 7). Agreements made on the final
 * turn are still pending, because that turn was never published, so they are judged here
 * first. The recap is then built from the whole log and sent to the Player Interface alone, as
 * a one-way inform.
 */
public class RecapExport extends OneShotBehaviour {
    private final Power winner;
    private final LoggerAgent logger;

    public RecapExport(LoggerAgent logger, Power winner) {
        super(logger);
        this.logger = logger;
        this.winner = winner;
    }

    @Override
    public void action() {
        GameLogStore store = logger.getStore();
        List<TurnRecord> turns = store.readAll().getTurns();
        if (!turns.isEmpty()) {
            TurnRecord last = turns.get(turns.size() - 1);
            List<Agreement> pending = logger.getAgreements().agreementsActive(last.getTurn());
            // An alliance broken during the last negotiation phase still has to reach the turn's reports.
            boolean unreported = !store.readAll().hasReports(last.getTurn())
                && !logger.getAgreements().brokenInNegotiation(last.getTurn()).isEmpty();
            if (!pending.isEmpty() || unreported) {
                logger.getEvaluator().evaluate(last.getTurn(),
                    new TurnResult(last.getTurn(), last.getResults(), null), pending);
            }
        }
        GameRecap recap = logger.getExporter().build(winner);
        store.flush();

        AID human = logger.human();
        if (human == null) {
            logger.refreshPowers();
            human = logger.human();
        }
        if (human != null) {
            myAgent.send(Messages.inform(myAgent, human, new Recap(recap),
                Messages.conversationId(Messages.RECAP, myAgent)));
        } else {
            LoggerAgent.LOG.warning("No Player Interface to send the recap to; it is in " + store.getFile());
        }
    }
}
