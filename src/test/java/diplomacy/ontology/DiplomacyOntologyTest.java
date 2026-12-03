package diplomacy.ontology;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import diplomacy.gamemaster.GameSetup;
import diplomacy.model.Agreement;
import diplomacy.model.GameConfig;
import diplomacy.model.GameRecap;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderResult;
import diplomacy.model.Outcome;
import diplomacy.model.PersonalityAssignment;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.RelationshipReport;
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import diplomacy.model.TurnResult;
import diplomacy.model.UnitChange;
import jade.content.AgentAction;
import jade.content.ContentElement;
import jade.content.ContentManager;
import jade.content.Predicate;
import jade.content.abs.AbsConcept;
import jade.content.lang.sl.SLCodec;
import jade.content.onto.OntologyException;
import jade.content.onto.basic.Action;
import jade.core.AID;
import jade.lang.acl.ACLMessage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Every term of Section 5 survives a trip through the SL content language. */
class DiplomacyOntologyTest {
    private static final Power RED = new Power("Avaria", "red", true);
    private static final Power BLUE = new Power("Brennmark", "blue", false);

    private ContentManager content;

    @BeforeEach
    void setUp() {
        content = new ContentManager();
        content.registerLanguage(new SLCodec());
        content.registerOntology(DiplomacyOntology.getInstance());
    }

    private ACLMessage message() {
        ACLMessage m = new ACLMessage(ACLMessage.INFORM);
        m.setLanguage(new SLCodec().getName());
        m.setOntology(DiplomacyOntology.NAME);
        return m;
    }

    @SuppressWarnings("unchecked")
    private <T extends Predicate> T roundTrip(T predicate) throws Exception {
        ACLMessage m = message();
        content.fillContent(m, predicate);
        ContentElement back = content.extractContent(m);
        assertInstanceOf(predicate.getClass(), back, m.getContent());
        return (T) back;
    }

    @SuppressWarnings("unchecked")
    private <T extends AgentAction> T roundTripAction(T action) throws Exception {
        ACLMessage m = message();
        content.fillContent(m, new Action(new AID("gm@test-platform", AID.ISGUID), action));
        ContentElement back = content.extractContent(m);
        Object inner = ((Action) back).getAction();
        assertInstanceOf(action.getClass(), inner, m.getContent());
        return (T) inner;
    }

    private static MapSnapshot board() {
        List<PersonalityAssignment> none = new ArrayList<>();
        for (String name : Powers.names()) {
            if (!name.equals("Avaria")) {
                none.add(new PersonalityAssignment(name, "Diplomat"));
            }
        }
        return new GameSetup(new Random(7)).createBoard(new GameConfig(6, "Avaria", none, 20)).snapshot();
    }

    private static Agreement agreement(String id, Kind kind, Status status) {
        SupportRequest support = kind == Kind.SUPPORT ? new SupportRequest("bur", "mun", 3) : null;
        return new Agreement(id, 3, RED, BLUE, kind, support, status);
    }

    @Test
    void aWholeBoardRoundTrips() throws Exception {
        MapSnapshot board = board();
        PhaseStart back = roundTrip(new PhaseStart(Phase.NEGOTIATION, 1, board));

        assertEquals(Phase.NEGOTIATION, back.getPhase());
        assertEquals(1, back.getTurn());
        MapSnapshot copy = back.getBoard();
        assertEquals(45, copy.getTerritories().size());
        assertEquals(board.getUnits().size(), copy.getUnits().size());
        assertEquals(board.getOwnership().size(), copy.getOwnership().size());
        for (int i = 0; i < 45; i++) {
            assertEquals(board.getTerritories().get(i).getId(), copy.getTerritories().get(i).getId());
            assertEquals(board.getTerritories().get(i).getName(), copy.getTerritories().get(i).getName());
            assertEquals(board.getTerritories().get(i).getIsSupplyCentre(),
                copy.getTerritories().get(i).getIsSupplyCentre());
            assertEquals(board.getTerritories().get(i).getNeighbours(), copy.getTerritories().get(i).getNeighbours());
        }
        Power human = copy.unitsOf(RED).get(0).getPower();
        assertTrue(human.getIsHuman());
        assertEquals("red", human.getColour());
    }

    @Test
    void ordersAndResultsKeepTheirEnumerations() throws Exception {
        List<OrderResult> results = Arrays.asList(
            new OrderResult(Order.hold("par"), Outcome.SUCCESS),
            new OrderResult(Order.move("par", "bur"), Outcome.BOUNCE),
            new OrderResult(Order.supportMove("pic", "par", "bur"), Outcome.VOID),
            new OrderResult(Order.supportHold("gas", "par"), Outcome.DISLODGED));
        TurnResult turn = new TurnResult(4, new ArrayList<>(results),
            new ArrayList<>(Arrays.asList(new UnitChange("bre", true), new UnitChange("gas", false))));

        TurnPublished back = roundTrip(new TurnPublished(4, board(), turn));

        assertEquals(4, back.getResults().getResults().size());
        for (int i = 0; i < results.size(); i++) {
            assertEquals(results.get(i).getOrder(), back.getResults().getResults().get(i).getOrder());
            assertEquals(results.get(i).getOutcome(), back.getResults().getResults().get(i).getOutcome());
        }
        assertNull(back.getResults().getResults().get(0).getOrder().getTargetTerritoryId(), "optional slot left out");
        assertTrue(back.getResults().getUnitChanges().get(0).getAdded());
        assertFalse(back.getResults().getUnitChanges().get(1).getAdded());
    }

    @Test
    void emptyListsComeBackEmpty() throws Exception {
        TurnPublished back = roundTrip(new TurnPublished(1, board(), new TurnResult(1, null, null)));
        assertNotNull(back.getResults().getResults());
        assertTrue(back.getResults().getResults().isEmpty());
        assertTrue(back.getResults().getUnitChanges().isEmpty());

        RelationshipUpdate update = roundTrip(new RelationshipUpdate(2, null, null));
        assertTrue(update.getKept().isEmpty());
        assertTrue(update.getBroken().isEmpty());

        assertTrue(roundTrip(new IllegalOrders(2, null)).getOrders().isEmpty());
    }

    /**
     * SL writes a predicate's slots by position, so an empty list must still be written when
     * a later slot is not empty. A report with nothing kept and something broken is the case
     * that matters most.
     */
    @Test
    void anEmptyListMayBeFollowedByAFullOne() throws Exception {
        RelationshipUpdate onlyBroken = roundTrip(new RelationshipUpdate(4, null,
            new ArrayList<>(Arrays.asList(agreement("a9", Kind.NON_AGGRESSION, Status.BROKEN)))));
        assertTrue(onlyBroken.getKept().isEmpty());
        assertEquals(1, onlyBroken.getBroken().size());
        assertEquals("a9", onlyBroken.getBroken().get(0).getId());

        RelationshipUpdate onlyKept = roundTrip(new RelationshipUpdate(4,
            new ArrayList<>(Arrays.asList(agreement("a8", Kind.ALLIANCE, Status.KEPT))), null));
        assertEquals(1, onlyKept.getKept().size());
        assertTrue(onlyKept.getBroken().isEmpty());

        GameRecap recap = new GameRecap();
        recap.setReports(new ArrayList<>(Arrays.asList(new RelationshipReport(1, RED))));
        GameRecap back = roundTrip(new Recap(recap)).getRecap();
        assertNull(back.getWinner());
        assertTrue(back.getMapPerTurn().isEmpty());
        assertTrue(back.getAgreements().isEmpty());
        assertEquals(1, back.getReports().size());
        assertTrue(back.getReports().get(0).isEmpty());
    }

    @Test
    void theOtherPredicatesRoundTrip() throws Exception {
        assertEquals(6, roundTrip(new GameStarted(Powers.forGame("Avaria"), board())).getPowers().size());
        assertEquals("a (bad) \"config\"", roundTrip(new ConfigError("a (bad) \"config\"")).getReason());
        assertEquals(BLUE, roundTrip(new Ready(BLUE)).getPower());
        assertEquals("no such personality", roundTrip(new Failed(BLUE, "no such personality")).getReason());
        assertEquals("phase-12-gm", roundTrip(new Ack("phase-12-gm")).getId());
        assertEquals(RED, roundTrip(new OrderReceived(3, RED)).getPower());
        assertEquals(Order.move("a", "b"),
            roundTrip(new IllegalOrders(3, new ArrayList<>(Arrays.asList(Order.move("a", "b"))))).getOrders().get(0));
        assertEquals(5, roundTrip(new Advanced(5)).getTurn());
        assertEquals("not your turn", roundTrip(new NotAllowed("not your turn")).getReason());
        assertEquals(9, roundTrip(new BoardLogged(9)).getTurn());
        assertEquals(RED, roundTrip(new GameOver(RED, board())).getWinner());
        assertNotNull(roundTrip(new GameOverLogged()));

        AgreementReached reached = roundTrip(
            new AgreementReached(3, RED, BLUE, Kind.SUPPORT, new SupportRequest("bur", "mun", 3)));
        assertEquals(Kind.SUPPORT, reached.getKind());
        assertEquals(new SupportRequest("bur", "mun", 3), reached.getSupport());
        assertNull(roundTrip(new AgreementReached(3, RED, BLUE, Kind.ALLIANCE, null)).getSupport());

        RelationshipUpdate update = roundTrip(new RelationshipUpdate(3,
            new ArrayList<>(Arrays.asList(agreement("a1", Kind.ALLIANCE, Status.KEPT))),
            new ArrayList<>(Arrays.asList(agreement("a2", Kind.SUPPORT, Status.BROKEN)))));
        assertEquals(Status.KEPT, update.getKept().get(0).getStatus());
        assertEquals(Status.BROKEN, update.getBroken().get(0).getStatus());
        assertEquals("mun", update.getBroken().get(0).getSupport().getTargetTerritoryId());
    }

    @Test
    void aRefusedSupportAndTheBrokenAllianceRoundTrip() throws Exception {
        SupportRefused refused = roundTrip(new SupportRefused(3, RED, BLUE, new SupportRequest("bur", "mun", 3)));
        assertEquals(3, refused.getTurn());
        assertEquals(RED, refused.getFrom());
        assertEquals(BLUE, refused.getTo());
        assertEquals(new SupportRequest("bur", "mun", 3), refused.getSupport());

        Agreement alliance = agreement("a4", Kind.ALLIANCE, Status.BROKEN);
        alliance.setBrokenBy(BLUE);
        alliance.setNote("Brennmark refused to support Avaria's unit in Burgundy moving into Munich");
        alliance.setBrokenIn(Phase.NEGOTIATION);
        Agreement back = roundTrip(new AgreementBroken(alliance)).getAgreement();
        assertEquals("a4", back.getId());
        assertEquals(Status.BROKEN, back.getStatus());
        assertEquals(BLUE, back.getBrokenBy());
        assertEquals("Brennmark refused to support Avaria's unit in Burgundy moving into Munich", back.getNote());
        assertEquals(Phase.NEGOTIATION, back.getBrokenIn());
        assertTrue(back.wasBrokenInNegotiation());

        // An agreement that carries none of this still travels.
        Agreement plain = roundTrip(new AgreementBroken(agreement("a5", Kind.ALLIANCE, Status.BROKEN))).getAgreement();
        assertNull(plain.getBrokenBy());
        assertNull(plain.getNote());
        assertNull(plain.getBrokenIn());
        assertFalse(plain.wasBrokenInNegotiation());

        // One broken by the orders of its turn says so, and may name nobody if both broke it.
        Agreement late = agreement("a6", Kind.NON_AGGRESSION, Status.BROKEN);
        late.setNote("both broke it");
        late.setBrokenIn(Phase.ORDER);
        Agreement lateBack = roundTrip(new RelationshipUpdate(3, null, new ArrayList<>(Arrays.asList(late))))
            .getBroken().get(0);
        assertEquals(Phase.ORDER, lateBack.getBrokenIn());
        assertNull(lateBack.getBrokenBy());
        assertFalse(lateBack.wasBrokenInNegotiation());
    }

    @Test
    void claimsCarryFreeTextUnchanged() throws Exception {
        for (String text : Arrays.asList("is planning to attack you", "42", "true", "(sequence a b)", "it's :odd #1",
                "Estovia will move on Kingsbarrow next turn!")) {
            Claims back = roundTrip(new Claims("Drakmoor", text));
            assertEquals("Drakmoor", back.getSubject());
            assertEquals(text, back.getClaim());
        }
    }

    @Test
    void theRecapRoundTrips() throws Exception {
        GameRecap recap = new GameRecap();
        recap.setWinner(BLUE);
        recap.setMapPerTurn(new ArrayList<>(Arrays.asList(board(), board())));
        recap.setAgreements(new ArrayList<>(Arrays.asList(agreement("a1", Kind.NON_AGGRESSION, Status.KEPT))));
        RelationshipReport report = new RelationshipReport(3, RED);
        report.getBroken().add(agreement("a2", Kind.SUPPORT, Status.BROKEN));
        recap.setReports(new ArrayList<>(Arrays.asList(report)));

        GameRecap back = roundTrip(new Recap(recap)).getRecap();

        assertEquals(BLUE, back.getWinner());
        assertEquals(2, back.getMapPerTurn().size());
        assertEquals(Kind.NON_AGGRESSION, back.getAgreements().get(0).getKind());
        assertEquals(RED, back.getReports().get(0).getPower());
        assertEquals(1, back.getReports().get(0).getBroken().size());
        assertTrue(back.getReports().get(0).getKept().isEmpty());
    }

    @Test
    void theAgentActionsRoundTrip() throws Exception {
        List<PersonalityAssignment> personalities = new ArrayList<>(
            Arrays.asList(new PersonalityAssignment("Brennmark", "Diplomat")));
        GameConfig cfg = roundTripAction(new StartGame(new GameConfig(6, "Avaria", personalities, 25))).getCfg();
        assertEquals(6, cfg.getNumPowers());
        assertEquals("Avaria", cfg.getHumanPower());
        assertEquals(25, cfg.getTurnLimit());
        assertEquals("Diplomat", cfg.personalityOf("Brennmark"));

        AssignPower assign = roundTripAction(new AssignPower(BLUE, "Warmonger"));
        assertEquals(BLUE, assign.getPower());
        assertEquals("Warmonger", assign.getPersonality());

        Advance advance = roundTripAction(new Advance(Phase.NEGOTIATION, 4));
        assertEquals(Phase.NEGOTIATION, advance.getPhase());
        assertEquals(4, advance.getTurn());

        SubmitOrders submit = roundTripAction(
            new SubmitOrders(2, new ArrayList<>(Arrays.asList(Order.hold("a"), Order.supportMove("b", "a", "c")))));
        assertEquals(2, submit.getOrders().size());
        assertEquals(Order.supportMove("b", "a", "c"), submit.getOrders().get(1));
        assertTrue(roundTripAction(new SubmitOrders(2, null)).getOrders().isEmpty(), "a power with no units");

        FormAgreement form = roundTripAction(new FormAgreement(Kind.SUPPORT, new SupportRequest("a", "b", 2)));
        assertEquals(Kind.SUPPORT, form.getKind());
        assertEquals(2, form.getSupport().getTurn());
        assertNull(roundTripAction(new FormAgreement(Kind.NON_AGGRESSION, null)).getSupport());

        LogBoard initial = roundTripAction(new LogBoard(0, board(), null));
        assertNull(initial.getResults(), "results are absent at turn 0");
        assertEquals(45, initial.getBoard().getTerritories().size());
        assertNotNull(roundTripAction(new LogBoard(1, board(), new TurnResult(1, null, null))).getResults());

        assertEquals(RED, roundTripAction(new LogGameOver(RED, board())).getWinner());
    }

    @Test
    void anEnumerationSlotOnlyTakesItsOwnValues() {
        AbsConcept order = new AbsConcept(DiplomacyOntology.ORDER);
        order.set("unitTerritoryId", "par");
        order.set("type", "RETREAT");
        assertThrows(OntologyException.class, () -> DiplomacyOntology.getInstance().toObject(order));
    }
}
