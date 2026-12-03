package diplomacy.logger;

import diplomacy.model.Agreement;
import diplomacy.model.GameRecap;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import diplomacy.model.RelationshipReport;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the recap of a finished game from the whole log (Class 08; UC 04 step 7): the
 * winner, the board after every turn, every agreement with its final status and every
 * relationship report.
 */
public class RecapExporter {
    private final GameLogStore store;

    public RecapExporter(GameLogStore store) {
        this.store = store;
    }

    public GameRecap build(Power winner) {
        GameLog log = store.readAll();
        GameRecap recap = new GameRecap();
        recap.setWinner(winner);

        List<MapSnapshot> boards = new ArrayList<>();
        boards.add(log.getInitialBoard());
        for (TurnRecord record : log.getTurns()) {
            boards.add(record.getBoard());
        }
        recap.setMapPerTurn(boards);

        List<Agreement> agreements = new ArrayList<>();
        for (Agreement agreement : log.getAgreements()) {
            agreements.add(agreement.copy());
        }
        recap.setAgreements(agreements);

        // Only the reports that say something: a report with no agreements in it tells the reader nothing.
        List<RelationshipReport> reports = new ArrayList<>();
        for (RelationshipReport report : log.getReports()) {
            if (!report.isEmpty()) {
                reports.add(report);
            }
        }
        recap.setReports(reports);
        return recap;
    }
}
