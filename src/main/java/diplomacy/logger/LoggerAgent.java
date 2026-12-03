package diplomacy.logger;

import diplomacy.common.AgentDirectory;
import diplomacy.common.Broadcast;
import diplomacy.common.Messages;
import diplomacy.model.Agreement;
import diplomacy.model.Power;
import diplomacy.model.RelationshipReport;
import diplomacy.ontology.AgreementBroken;
import diplomacy.ontology.RelationshipUpdate;
import jade.core.AID;
import jade.core.Agent;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * The Logger (UC 04, Class 08). It records every accepted agreement and every turn's board
 * and results, judges each agreement against the turn it should have been honoured in, tells
 * every power which of its agreements were kept and which were broken, and sends the recap to
 * the human at game over. An alliance that is broken during negotiation, by an ally refusing
 * support, is recorded and reported to its two parties at once. There is one per platform,
 * registered as logger.
 *
 * <p>Agent arguments: the directory for the game log files (default "logs"), then an optional
 * retry interval in milliseconds for unacknowledged reports.
 */
public class LoggerAgent extends Agent {
    private static final long DEFAULT_RETRY_INTERVAL = 2000;
    static final Logger LOG = Logger.getLogger("diplomacy.logger");

    private AgreementLog agreements;
    private BoardLog boards;
    private BreachEvaluator evaluator;
    private RecapExporter exporter;
    private GameLogStore store;
    private final Map<Power, AID> powers = new LinkedHashMap<>();

    private long retryInterval = DEFAULT_RETRY_INTERVAL;

    @Override
    protected void setup() {
        Object[] args = getArguments();
        Path directory = Paths.get(args != null && args.length > 0 ? String.valueOf(args[0]) : "logs");
        if (args != null && args.length > 1) {
            try {
                retryInterval = Long.parseLong(String.valueOf(args[1]));
            } catch (NumberFormatException e) {
                LOG.warning("Ignoring retry interval '" + args[1] + "'; using " + retryInterval + " ms");
            }
        }
        Messages.prepare(this);
        AgentDirectory.register(this, AgentDirectory.LOGGER);

        store = new GameLogStore();
        agreements = new AgreementLog(store);
        boards = new BoardLog(store, directory);
        evaluator = new BreachEvaluator(store);
        exporter = new RecapExporter(store);

        addBehaviour(new AgreementListener(this));
        addBehaviour(new TurnLogResponder(this));
        LOG.info("Logger ready, writing game logs to " + directory.toAbsolutePath());
    }

    @Override
    protected void takeDown() {
        AgentDirectory.deregister(this);
    }

    /** Looks up which agent plays which power in the game now starting. */
    void refreshPowers() {
        powers.clear();
        powers.putAll(AgentDirectory.findPowers(this));
    }

    /** Tells one power which of its agreements were kept and broken, resending until it acknowledges. */
    void sendReport(AID to, RelationshipReport report) {
        RelationshipUpdate update = new RelationshipUpdate(report.getTurn(), report.getKept(), report.getBroken());
        addBehaviour(new Broadcast(this, update, Collections.singletonList(to),
            Messages.conversationId(Messages.REPORT, this), retryInterval, null));
    }

    /**
     * Tells the two parties to an agreement that it was broken during the negotiation phase,
     * resending until both acknowledge. The agreement names who broke it and how.
     */
    void sendBroken(Agreement agreement) {
        if (!powers.containsKey(agreement.getFrom()) || !powers.containsKey(agreement.getTo())) {
            refreshPowers();
        }
        List<AID> parties = new ArrayList<>();
        for (Power party : new Power[] {agreement.getFrom(), agreement.getTo()}) {
            AID agent = powers.get(party);
            if (agent != null) {
                parties.add(agent);
            }
        }
        if (!parties.isEmpty()) {
            addBehaviour(new Broadcast(this, new AgreementBroken(agreement.copy()), parties,
                Messages.conversationId(Messages.REPORT, this), retryInterval, null));
        }
    }

    /** The agent of the human power, or null. The recap goes to it alone. */
    AID human() {
        for (Map.Entry<Power, AID> entry : powers.entrySet()) {
            if (entry.getKey().getIsHuman()) {
                return entry.getValue();
            }
        }
        return null;
    }

    /** The power an agent plays, or null. */
    Power powerOf(AID agent) {
        for (Map.Entry<Power, AID> entry : powers.entrySet()) {
            if (entry.getValue().equals(agent)) {
                return entry.getKey();
            }
        }
        return null;
    }

    Map<Power, AID> powers() { return powers; }

    AgreementLog getAgreements() { return agreements; }

    BoardLog getBoards() { return boards; }

    BreachEvaluator getEvaluator() { return evaluator; }

    RecapExporter getExporter() { return exporter; }

    GameLogStore getStore() { return store; }
}
