package diplomacy.logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import diplomacy.model.Agreement;
import diplomacy.model.GameRecap;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderResult;
import diplomacy.model.Outcome;
import diplomacy.model.Ownership;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.RelationshipReport;
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import diplomacy.model.Territory;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The game log file of Section 8 and the kept-or-broken rules of Section 7. */
class LoggerRulesTest {
    private static final Power RED = new Power("Avaria", "red", true);
    private static final Power BLUE = new Power("Brennmark", "blue", false);
    private static final Power GOLD = new Power("Castellane", "gold", false);

    @TempDir
    Path directory;

    private GameLogStore store;
    private AgreementLog agreements;
    private BoardLog boards;
    private BreachEvaluator evaluator;

    /**
     * r1 - r2 - n - b2 - b1 in a line, with g next to r2 and n. Red holds r1 and r2, Blue b1 and b2,
     * Gold g; n is neutral. Every territory but n has a unit.
     */
    private static MapSnapshot board(int turn) {
        List<Territory> territories = Arrays.asList(
            new Territory("r1", "Redhome", true, Arrays.asList("r2")),
            new Territory("r2", "Redfront", false, Arrays.asList("r1", "n", "g")),
            new Territory("n", "Noland", true, Arrays.asList("r2", "b2", "g")),
            new Territory("b2", "Bluefront", false, Arrays.asList("n", "b1")),
            new Territory("b1", "Bluehome", true, Arrays.asList("b2")),
            new Territory("g", "Goldhome", true, Arrays.asList("r2", "n")));
        List<Unit> units = Arrays.asList(new Unit(RED, "r1"), new Unit(RED, "r2"), new Unit(BLUE, "b1"),
            new Unit(BLUE, "b2"), new Unit(GOLD, "g"));
        List<Ownership> ownership = Arrays.asList(new Ownership("r1", RED), new Ownership("r2", RED),
            new Ownership("b1", BLUE), new Ownership("b2", BLUE), new Ownership("g", GOLD));
        return new MapSnapshot(turn, new ArrayList<>(territories), new ArrayList<>(units), new ArrayList<>(ownership));
    }

    private static TurnResult turn(int turn, Order... orders) {
        List<OrderResult> results = new ArrayList<>();
        for (Order order : orders) {
            results.add(new OrderResult(order, Outcome.SUCCESS));
        }
        return new TurnResult(turn, results, new ArrayList<>());
    }

    @BeforeEach
    void openLog() {
        store = new GameLogStore();
        agreements = new AgreementLog(store);
        boards = new BoardLog(store, directory);
        evaluator = new BreachEvaluator(store);
        boards.onGameStart(board(0));
    }

    private Status judge(Agreement agreement, TurnResult results) {
        evaluator.evaluate(results.getTurn(), results, agreements.agreementsActive(results.getTurn()));
        return agreement.getStatus();
    }

    // ----- kept or broken -----

    @Test
    void aPactIsKeptWhenNeitherSideMovesOnTheOther() {
        Agreement pact = agreements.append(1, RED, BLUE, Kind.NON_AGGRESSION, null);
        assertEquals(Status.PENDING, pact.getStatus());
        // Both move into the neutral territory, which belongs to neither: that breaks nothing.
        assertEquals(Status.KEPT, judge(pact, turn(1, Order.move("r2", "n"), Order.move("b2", "n"))));
    }

    @Test
    void aPactIsBrokenByMovingIntoTheOtherPartysTerritory() {
        Agreement withGold = agreements.append(1, RED, GOLD, Kind.NON_AGGRESSION, null);
        Agreement withBlue = agreements.append(1, RED, BLUE, Kind.NON_AGGRESSION, null);
        // Gold orders its unit into Red's territory. The order alone is the breach, even though the move bounced.
        TurnResult results = new TurnResult(1, new ArrayList<>(Arrays.asList(
            new OrderResult(Order.move("g", "r2"), Outcome.BOUNCE),
            new OrderResult(Order.hold("r2"), Outcome.SUCCESS))), new ArrayList<>());

        evaluator.evaluate(1, results, agreements.agreementsActive(1));

        assertEquals(Status.BROKEN, withGold.getStatus());
        assertEquals(Status.KEPT, withBlue.getStatus(), "Gold moved on Red; Blue did nothing");
    }

    @Test
    void movingIntoAnEmptyTerritoryThePartnerControlsIsABreach() {
        // A game in which Blue controls the middle territory, though no unit stands in it.
        MapSnapshot start = board(0);
        List<Ownership> ownership = new ArrayList<>(start.getOwnership());
        ownership.add(new Ownership("n", BLUE));
        start.setOwnership(ownership);
        store = new GameLogStore();
        agreements = new AgreementLog(store);
        boards = new BoardLog(store, directory.resolve("second"));
        evaluator = new BreachEvaluator(store);
        boards.onGameStart(start);

        Agreement pact = agreements.append(1, BLUE, RED, Kind.NON_AGGRESSION, null);
        assertEquals(Status.BROKEN, judge(pact, turn(1, Order.move("r2", "n"))));
    }

    @Test
    void supportingAMoveIntoTheOtherPartysTerritoryBreaksAPactToo() {
        Agreement pact = agreements.append(1, RED, GOLD, Kind.NON_AGGRESSION, null);
        // Gold does not move on Red itself, but it supports a move into Red's territory.
        assertEquals(Status.BROKEN, judge(pact, turn(1, Order.supportMove("g", "n", "r2"))));
    }

    @Test
    void supportingAUnitThatHoldsBreaksNothing() {
        Agreement pact = agreements.append(1, RED, GOLD, Kind.NON_AGGRESSION, null);
        assertEquals(Status.KEPT, judge(pact, turn(1, Order.supportHold("g", "r2"))));
    }

    @Test
    void aSupportAgreementIsKeptOnlyIfThePromisedSupportIsOrdered() {
        // Red asks Gold to support its unit in r2 moving into n.
        Agreement kept = agreements.append(1, RED, GOLD, Kind.SUPPORT, new SupportRequest("r2", "n", 1));
        assertEquals(Status.KEPT, judge(kept, turn(1, Order.move("r2", "n"), Order.supportMove("g", "r2", "n"))));

        boards.append(1, board(1), turn(1));
        Agreement broken = agreements.append(2, RED, GOLD, Kind.SUPPORT, new SupportRequest("r2", "n", 2));
        assertEquals(Status.BROKEN, judge(broken, turn(2, Order.move("r2", "n"), Order.hold("g"))));
    }

    @Test
    void aSupportFromSomeoneElseDoesNotKeepThePromise() {
        Agreement promise = agreements.append(1, RED, GOLD, Kind.SUPPORT, new SupportRequest("r2", "n", 1));
        // Red's own unit in r1 cannot stand in for Gold.
        assertEquals(Status.BROKEN, judge(promise, turn(1, Order.move("r2", "n"), Order.supportMove("r1", "r2", "n"))));
    }

    @Test
    void anAllyThatDeniesPromisedSupportBreaksTheAllianceButNotAPact() {
        Agreement alliance = agreements.append(1, RED, GOLD, Kind.ALLIANCE, null);
        Agreement pact = agreements.append(1, GOLD, RED, Kind.NON_AGGRESSION, null);
        Agreement support = agreements.append(1, RED, GOLD, Kind.SUPPORT, new SupportRequest("r2", "n", 1));

        evaluator.evaluate(1, turn(1, Order.move("r2", "n"), Order.hold("g")), agreements.agreementsActive(1));

        assertEquals(Status.BROKEN, support.getStatus());
        assertEquals(Status.BROKEN, alliance.getStatus(), "an alliance implies support when asked");
        assertEquals(Status.KEPT, pact.getStatus(), "a non-aggression pact does not");
    }

    // ----- who broke it -----

    @Test
    void aBrokenPactNamesThePowerThatBrokeItAndHow() {
        Agreement pact = agreements.append(1, RED, GOLD, Kind.NON_AGGRESSION, null);
        judge(pact, turn(1, Order.move("g", "r2"), Order.hold("r2")));

        assertEquals(Status.BROKEN, pact.getStatus());
        assertEquals(GOLD, pact.getBrokenBy());
        assertEquals("Castellane moved into Redfront", pact.getNote());
        assertEquals(Phase.ORDER, pact.getBrokenIn());
        assertFalse(pact.wasBrokenInNegotiation());
    }

    @Test
    void supportingAnAttackIsNamedAsTheBreach() {
        Agreement pact = agreements.append(1, GOLD, RED, Kind.NON_AGGRESSION, null);
        judge(pact, turn(1, Order.supportMove("g", "n", "r2")));

        assertEquals(GOLD, pact.getBrokenBy(), "whoever proposed the pact, the one that attacked broke it");
        assertEquals("Castellane supported a move into Redfront", pact.getNote());
    }

    @Test
    void aPactBothSidesBreakNamesNeitherAndTellsOfBoth() {
        Agreement pact = agreements.append(1, RED, GOLD, Kind.NON_AGGRESSION, null);
        judge(pact, turn(1, Order.move("r2", "g"), Order.move("g", "r2")));

        assertEquals(Status.BROKEN, pact.getStatus());
        assertNull(pact.getBrokenBy());
        assertEquals("both broke it: Avaria moved into Goldhome, and Castellane moved into Redfront", pact.getNote());
        assertEquals(Phase.ORDER, pact.getBrokenIn());
    }

    @Test
    void aSupportThatIsNotGivenIsBrokenByThePowerThatPromisedIt() {
        Agreement alliance = agreements.append(1, RED, GOLD, Kind.ALLIANCE, null);
        Agreement support = agreements.append(1, RED, GOLD, Kind.SUPPORT, new SupportRequest("r2", "n", 1));
        evaluator.evaluate(1, turn(1, Order.move("r2", "n"), Order.hold("g")), agreements.agreementsActive(1));

        assertEquals(GOLD, support.getBrokenBy());
        assertEquals("Castellane did not order the support it promised", support.getNote());
        assertEquals(GOLD, alliance.getBrokenBy(), "and with it the alliance");
        assertEquals("Castellane did not order the support it promised its ally", alliance.getNote());
    }

    @Test
    void aKeptAgreementNamesNobody() {
        Agreement pact = agreements.append(1, RED, GOLD, Kind.NON_AGGRESSION, null);
        judge(pact, turn(1, Order.hold("r2"), Order.hold("g")));

        assertEquals(Status.KEPT, pact.getStatus());
        assertNull(pact.getBrokenBy());
        assertNull(pact.getNote());
        assertNull(pact.getBrokenIn());
    }

    // ----- an ally that says no -----

    @Test
    void anAllyThatRefusesSupportBreaksTheAllianceAtOnce() {
        Agreement alliance = agreements.append(1, RED, GOLD, Kind.ALLIANCE, null);
        Agreement pact = agreements.append(1, GOLD, RED, Kind.NON_AGGRESSION, null);

        // Red asked Gold for support and Gold said no, while the turn was still being negotiated.
        Agreement broken = agreements.breakAlliance(1, RED, GOLD, "Castellane refused to support Avaria's unit");

        assertEquals(alliance, broken);
        assertEquals(Status.BROKEN, alliance.getStatus());
        assertEquals(GOLD, alliance.getBrokenBy(), "the one that refused broke it");
        assertEquals("Castellane refused to support Avaria's unit", alliance.getNote());
        assertTrue(alliance.wasBrokenInNegotiation());
        assertEquals(Status.PENDING, pact.getStatus(), "a non-aggression pact does not oblige anyone to give support");
        assertEquals(Arrays.asList(pact), agreements.agreementsActive(1), "the alliance is no longer waiting to be judged");
        assertEquals(Arrays.asList(alliance), agreements.brokenInNegotiation(1));
    }

    @Test
    void theAllianceIsBrokenWhicheverOfTheTwoProposedIt() {
        // Gold proposed the alliance, then asked Red for support, and Red said no.
        Agreement alliance = agreements.append(1, GOLD, RED, Kind.ALLIANCE, null);
        assertEquals(alliance, agreements.breakAlliance(1, GOLD, RED, "Avaria refused"));
        assertEquals(RED, alliance.getBrokenBy());
    }

    @Test
    void aRefusalBreaksNothingWithoutAnAllianceForThatTurn() {
        Agreement pact = agreements.append(1, RED, GOLD, Kind.NON_AGGRESSION, null);
        Agreement withBlue = agreements.append(1, RED, BLUE, Kind.ALLIANCE, null);

        assertNull(agreements.breakAlliance(1, RED, GOLD, "refused"), "Red and Gold have a pact, not an alliance");
        assertNull(agreements.breakAlliance(2, RED, BLUE, "refused"), "the alliance with Blue is for turn 1");
        assertEquals(Status.PENDING, pact.getStatus());
        assertEquals(Status.PENDING, withBlue.getStatus());

        // An alliance can only be broken once.
        assertEquals(withBlue, agreements.breakAlliance(1, BLUE, RED, "Avaria refused"));
        assertNull(agreements.breakAlliance(1, BLUE, RED, "Avaria refused again"));
        assertEquals("Avaria refused", withBlue.getNote());
    }

    @Test
    void anAllianceBrokenInNegotiationIsReportedWithTheTurnButNotJudgedAgain() {
        Agreement alliance = agreements.append(1, RED, GOLD, Kind.ALLIANCE, null);
        Agreement pact = agreements.append(1, RED, BLUE, Kind.NON_AGGRESSION, null);
        agreements.breakAlliance(1, RED, GOLD, "Castellane refused to support Avaria's unit in Redfront holding");

        // Nobody attacks anybody: judged on the orders alone, the alliance would have been kept.
        Map<Power, RelationshipReport> reports = evaluator.evaluate(1, turn(1, Order.hold("r2"), Order.hold("g")),
            agreements.agreementsActive(1));

        assertEquals(Status.BROKEN, alliance.getStatus());
        assertEquals(GOLD, alliance.getBrokenBy());
        assertEquals(Status.KEPT, pact.getStatus());
        assertEquals(1, reports.get(RED).getBroken().size());
        assertEquals(alliance.getId(), reports.get(RED).getBroken().get(0).getId());
        assertEquals("Castellane refused to support Avaria's unit in Redfront holding",
            reports.get(RED).getBroken().get(0).getNote(), "the report says how it was broken");
        assertEquals(1, reports.get(RED).getKept().size());
        assertEquals(1, reports.get(GOLD).getBroken().size());
        assertTrue(reports.get(BLUE).getBroken().isEmpty());
        assertTrue(store.readAll().hasReports(1));
    }

    @Test
    void theLogFileRecordsWhoRefusedAndWhat() throws Exception {
        agreements.append(1, RED, GOLD, Kind.ALLIANCE, null);
        agreements.append(1, RED, BLUE, Kind.NON_AGGRESSION, null);
        agreements.breakAlliance(1, RED, GOLD, "Castellane refused to support Avaria's unit in Redfront holding");

        JsonObject document = JsonParser.parseString(
            new String(Files.readAllBytes(store.getFile()), StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject alliance = document.getAsJsonArray("agreements").get(0).getAsJsonObject();
        assertEquals("BROKEN", alliance.get("status").getAsString());
        assertEquals("Castellane", alliance.getAsJsonObject("brokenBy").get("name").getAsString());
        assertEquals("Castellane refused to support Avaria's unit in Redfront holding", alliance.get("note").getAsString());
        JsonObject pact = document.getAsJsonArray("agreements").get(1).getAsJsonObject();
        assertFalse(pact.has("brokenBy"), "an agreement that was not broken this way has no such members");
        assertFalse(pact.has("note"));

        // And it reads back.
        Agreement loaded = GameLogStore.load(store.getFile()).getAgreements().get(0);
        assertEquals(GOLD, loaded.getBrokenBy());
        assertTrue(loaded.wasBrokenInNegotiation());
    }

    @Test
    void everyPowerGetsAReportAndBothPartiesSeeABreach() {
        agreements.append(1, RED, GOLD, Kind.NON_AGGRESSION, null);
        agreements.append(1, RED, BLUE, Kind.NON_AGGRESSION, null);
        Map<Power, RelationshipReport> reports = evaluator.evaluate(1,
            turn(1, Order.supportMove("g", "n", "r2")), agreements.agreementsActive(1));

        assertEquals(3, reports.size());
        assertEquals(1, reports.get(RED).getBroken().size());
        assertEquals(1, reports.get(RED).getKept().size());
        assertEquals(1, reports.get(GOLD).getBroken().size());
        assertTrue(reports.get(GOLD).getKept().isEmpty());
        assertEquals(1, reports.get(BLUE).getKept().size());
        assertTrue(reports.get(BLUE).getBroken().isEmpty());
        assertEquals(3, store.readAll().getReports().size());
        assertTrue(agreements.agreementsActive(1).isEmpty(), "judged agreements are no longer pending");
    }

    @Test
    void theSameAgreementIsLoggedOnlyOnce() {
        Agreement first = agreements.append(1, RED, BLUE, Kind.ALLIANCE, null);
        Agreement again = agreements.append(1, RED, BLUE, Kind.ALLIANCE, null);
        assertEquals(first.getId(), again.getId());
        assertEquals(1, store.readAll().getAgreements().size());
        assertEquals(2, agreements.append(2, RED, BLUE, Kind.ALLIANCE, null).getTurn());
        assertEquals(2, store.readAll().getAgreements().size());
    }

    // ----- the file -----

    @Test
    void theLogFileHasTheStructureOfTheDataSpecification() throws Exception {
        Agreement support = agreements.append(1, RED, GOLD, Kind.SUPPORT, new SupportRequest("r2", "n", 1));
        TurnResult results = turn(1, Order.move("r2", "n"), Order.supportMove("g", "r2", "n"), Order.hold("r1"));
        boards.append(1, board(1), results);
        evaluator.evaluate(1, results, agreements.agreementsActive(1));

        Path file = store.getFile();
        assertTrue(file.getFileName().toString().matches("game-\\d{4}-\\d{2}-\\d{2}T\\d{2}-\\d{2}-\\d{2}Z\\.json"),
            file.getFileName().toString());
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        JsonObject document = JsonParser.parseString(text).getAsJsonObject();

        assertEquals(Arrays.asList("startedAt", "initialBoard", "turns", "agreements", "reports", "winner", "finished"),
            new ArrayList<>(document.keySet()));
        assertTrue(document.get("winner").isJsonNull(), "winner is null until the game is finished");
        assertFalse(document.get("finished").getAsBoolean());
        assertEquals(0, document.getAsJsonObject("initialBoard").get("turn").getAsInt());
        assertEquals(Arrays.asList("turn", "territories", "units", "ownership"),
            new ArrayList<>(document.getAsJsonObject("initialBoard").keySet()));

        JsonObject turn = document.getAsJsonArray("turns").get(0).getAsJsonObject();
        assertEquals(Arrays.asList("turn", "loggedAt", "board", "results"), new ArrayList<>(turn.keySet()));
        JsonObject move = turn.getAsJsonArray("results").get(0).getAsJsonObject();
        assertEquals("MOVE", move.getAsJsonObject("order").get("type").getAsString());
        assertEquals("SUCCESS", move.get("outcome").getAsString());
        assertFalse(move.getAsJsonObject("order").has("supportedTerritoryId"), "optional slots are left out");
        JsonObject hold = turn.getAsJsonArray("results").get(2).getAsJsonObject();
        assertEquals(Arrays.asList("unitTerritoryId", "type"), new ArrayList<>(hold.getAsJsonObject("order").keySet()));

        JsonObject logged = document.getAsJsonArray("agreements").get(0).getAsJsonObject();
        assertEquals(Arrays.asList("id", "turn", "from", "to", "kind", "support", "status"),
            new ArrayList<>(logged.keySet()));
        assertEquals(support.getId(), logged.get("id").getAsString());
        assertEquals("KEPT", logged.get("status").getAsString());
        assertEquals(Arrays.asList("name", "colour", "isHuman"), new ArrayList<>(logged.getAsJsonObject("from").keySet()));
        assertTrue(logged.getAsJsonObject("from").get("isHuman").getAsBoolean());

        JsonObject report = document.getAsJsonArray("reports").get(0).getAsJsonObject();
        assertEquals(Arrays.asList("turn", "power", "kept", "broken"), new ArrayList<>(report.keySet()));
    }

    @Test
    void finishingTheGameRecordsTheWinnerAndLeavesNoTemporaryFile() throws Exception {
        boards.append(1, board(1), turn(1, Order.hold("r1")));
        boards.onGameOver(BLUE, board(1));

        GameLog back = GameLogStore.load(store.getFile());
        assertTrue(back.isFinished());
        assertEquals(BLUE, back.getWinner());
        assertEquals(1, back.getTurns().size());
        assertNotNull(back.getTurns().get(0).getLoggedAt());
        assertEquals(6, back.getInitialBoard().getTerritories().size());
        try (Stream<Path> files = Files.list(directory)) {
            List<String> names = files.map(f -> f.getFileName().toString()).collect(Collectors.toList());
            assertEquals(1, names.size(), names.toString());
        }
    }

    @Test
    void aTurnIsRecordedOnceHoweverOftenItIsSent() {
        TurnResult results = turn(1, Order.hold("r1"));
        boards.append(1, board(1), results);
        boards.append(1, board(1), results);
        assertEquals(1, store.readAll().getTurns().size());
        assertEquals(2, boards.boards().size(), "the initial board and turn 1");
        assertNull(store.readAll().turn(2));
    }

    @Test
    void theRecapIsBuiltFromTheWholeLog() {
        Agreement pact = agreements.append(1, RED, BLUE, Kind.NON_AGGRESSION, null);
        TurnResult results = turn(1, Order.hold("r1"));
        boards.append(1, board(1), results);
        evaluator.evaluate(1, results, agreements.agreementsActive(1));
        boards.onGameOver(RED, board(1));

        GameRecap recap = new RecapExporter(store).build(RED);

        assertEquals(RED, recap.getWinner());
        assertEquals(2, recap.getMapPerTurn().size());
        assertEquals(1, recap.getAgreements().size());
        assertEquals(Status.KEPT, recap.getAgreements().get(0).getStatus());
        assertEquals(pact.getId(), recap.getAgreements().get(0).getId());
        // Only the reports that say something: Red's and Blue's, not Gold's empty one.
        assertEquals(2, recap.getReports().size());
    }
}
