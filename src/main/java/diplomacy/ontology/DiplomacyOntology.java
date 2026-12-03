package diplomacy.ontology;

import diplomacy.model.Agreement;
import diplomacy.model.GameConfig;
import diplomacy.model.GameRecap;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderResult;
import diplomacy.model.OrderType;
import diplomacy.model.Outcome;
import diplomacy.model.Ownership;
import diplomacy.model.PersonalityAssignment;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Proposal;
import diplomacy.model.RelationshipReport;
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import diplomacy.model.Territory;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import diplomacy.model.UnitChange;
import jade.content.onto.BasicOntology;
import jade.content.onto.CFReflectiveIntrospector;
import jade.content.onto.Ontology;
import jade.content.onto.OntologyException;
import jade.content.schema.AgentActionSchema;
import jade.content.schema.ConceptSchema;
import jade.content.schema.ObjectSchema;
import jade.content.schema.PredicateSchema;
import jade.content.schema.PrimitiveSchema;
import jade.content.schema.TermSchema;
import jade.content.schema.facets.PermittedValuesFacet;
import java.lang.reflect.Method;

/**
 * The single ontology of the project (Section 5 of the detailed design), used by the Game
 * Master, the Logger and the nation powers. It holds one schema for every concept, predicate
 * and agent action the agents exchange. What is internal to one agent, such as an AI
 * Player's trust and beliefs, is deliberately not in it.
 *
 * <p>SL has neither an enum nor a map type. Enumerations therefore travel as STRING slots
 * limited to their values by a PermittedValuesFacet, and Ownership and PersonalityAssignment
 * carry a map's entries as a list.
 */
public final class DiplomacyOntology extends Ontology {
    public static final String NAME = "diplomacy-ontology";

    // Concepts (Table 1)
    public static final String POWER = "Power";
    public static final String TERRITORY = "Territory";
    public static final String UNIT = "Unit";
    public static final String OWNERSHIP = "Ownership";
    public static final String MAP_SNAPSHOT = "MapSnapshot";
    public static final String ORDER = "Order";
    public static final String ORDER_RESULT = "OrderResult";
    public static final String UNIT_CHANGE = "UnitChange";
    public static final String TURN_RESULT = "TurnResult";
    public static final String SUPPORT_REQUEST = "SupportRequest";
    public static final String PROPOSAL = "Proposal";
    public static final String AGREEMENT = "Agreement";
    public static final String RELATIONSHIP_REPORT = "RelationshipReport";
    public static final String GAME_RECAP = "GameRecap";
    public static final String PERSONALITY_ASSIGNMENT = "PersonalityAssignment";
    public static final String GAME_CONFIG = "GameConfig";

    // Predicates (Table 2)
    public static final String GAME_STARTED = "GameStarted";
    public static final String CONFIG_ERROR = "ConfigError";
    public static final String READY = "Ready";
    public static final String FAILED = "Failed";
    public static final String PHASE_START = "PhaseStart";
    public static final String ACK = "Ack";
    public static final String ORDER_RECEIVED = "OrderReceived";
    public static final String ILLEGAL_ORDERS = "IllegalOrders";
    public static final String ADVANCED = "Advanced";
    public static final String NOT_ALLOWED = "NotAllowed";
    public static final String BOARD_LOGGED = "BoardLogged";
    public static final String TURN_PUBLISHED = "TurnPublished";
    public static final String AGREEMENT_REACHED = "AgreementReached";
    public static final String SUPPORT_REFUSED = "SupportRefused";
    public static final String AGREEMENT_BROKEN = "AgreementBroken";
    public static final String CLAIMS = "Claims";
    public static final String RELATIONSHIP_UPDATE = "RelationshipUpdate";
    public static final String GAME_OVER = "GameOver";
    public static final String GAME_OVER_LOGGED = "GameOverLogged";
    public static final String RECAP = "Recap";

    // Agent actions (Table 3)
    public static final String START_GAME = "StartGame";
    public static final String ASSIGN_POWER = "AssignPower";
    public static final String ADVANCE = "Advance";
    public static final String SUBMIT_ORDERS = "SubmitOrders";
    public static final String FORM_AGREEMENT = "FormAgreement";
    public static final String LOG_BOARD = "LogBoard";
    public static final String LOG_GAME_OVER = "LogGameOver";

    private static final int MANY = ObjectSchema.UNLIMITED;
    private static final int OPTIONAL = ObjectSchema.OPTIONAL;

    private static final Ontology INSTANCE = new DiplomacyOntology();

    public static Ontology getInstance() {
        return INSTANCE;
    }

    private DiplomacyOntology() {
        super(NAME, BasicOntology.getInstance(), new EnumIntrospector());
        try {
            addConcepts();
            addPredicates();
            addAgentActions();
        } catch (OntologyException e) {
            throw new IllegalStateException("DiplomacyOntology is inconsistent", e);
        }
    }

    private void addConcepts() throws OntologyException {
        PrimitiveSchema string = string();
        PrimitiveSchema integer = integer();
        PrimitiveSchema bool = (PrimitiveSchema) getSchema(BasicOntology.BOOLEAN);

        ConceptSchema power = new ConceptSchema(POWER);
        add(power, Power.class);
        power.add("name", string);
        power.add("colour", string);
        power.add("isHuman", bool);

        ConceptSchema territory = new ConceptSchema(TERRITORY);
        add(territory, Territory.class);
        territory.add("id", string);
        territory.add("name", string);
        territory.add("isSupplyCentre", bool);
        many(territory, "neighbours", string);

        ConceptSchema unit = new ConceptSchema(UNIT);
        add(unit, Unit.class);
        unit.add("power", power);
        unit.add("territoryId", string);

        ConceptSchema ownership = new ConceptSchema(OWNERSHIP);
        add(ownership, Ownership.class);
        ownership.add("territoryId", string);
        ownership.add("power", power);

        ConceptSchema snapshot = new ConceptSchema(MAP_SNAPSHOT);
        add(snapshot, MapSnapshot.class);
        snapshot.add("turn", integer);
        many(snapshot, "territories", territory);
        many(snapshot, "units", unit);
        many(snapshot, "ownership", ownership);

        ConceptSchema order = new ConceptSchema(ORDER);
        add(order, Order.class);
        order.add("unitTerritoryId", string);
        enumSlot(order, "type", OrderType.values());
        order.add("targetTerritoryId", string, OPTIONAL);
        order.add("supportedTerritoryId", string, OPTIONAL);

        ConceptSchema orderResult = new ConceptSchema(ORDER_RESULT);
        add(orderResult, OrderResult.class);
        orderResult.add("order", order);
        enumSlot(orderResult, "outcome", Outcome.values());

        ConceptSchema unitChange = new ConceptSchema(UNIT_CHANGE);
        add(unitChange, UnitChange.class);
        unitChange.add("territoryId", string);
        unitChange.add("added", bool);

        ConceptSchema turnResult = new ConceptSchema(TURN_RESULT);
        add(turnResult, TurnResult.class);
        turnResult.add("turn", integer);
        many(turnResult, "results", orderResult);
        many(turnResult, "unitChanges", unitChange);

        ConceptSchema support = new ConceptSchema(SUPPORT_REQUEST);
        add(support, SupportRequest.class);
        support.add("moverTerritoryId", string);
        support.add("targetTerritoryId", string);
        support.add("turn", integer);

        ConceptSchema proposal = new ConceptSchema(PROPOSAL);
        add(proposal, Proposal.class);
        proposal.add("id", string);
        proposal.add("from", power);
        proposal.add("to", power);
        enumSlot(proposal, "kind", Kind.values());
        proposal.add("support", support, OPTIONAL);

        ConceptSchema agreement = new ConceptSchema(AGREEMENT);
        add(agreement, Agreement.class);
        agreement.add("id", string);
        agreement.add("turn", integer);
        agreement.add("from", power);
        agreement.add("to", power);
        enumSlot(agreement, "kind", Kind.values());
        agreement.add("support", support, OPTIONAL);
        enumSlot(agreement, "status", Status.values());
        agreement.add("brokenBy", power, OPTIONAL);
        agreement.add("note", string, OPTIONAL);
        agreement.add("brokenIn", string, OPTIONAL);
        agreement.addFacet("brokenIn", permitted(Phase.values()));

        ConceptSchema report = new ConceptSchema(RELATIONSHIP_REPORT);
        add(report, RelationshipReport.class);
        report.add("turn", integer);
        report.add("power", power);
        many(report, "kept", agreement);
        many(report, "broken", agreement);

        ConceptSchema recap = new ConceptSchema(GAME_RECAP);
        add(recap, GameRecap.class);
        recap.add("winner", power, OPTIONAL);
        many(recap, "mapPerTurn", snapshot);
        many(recap, "agreements", agreement);
        many(recap, "reports", report);

        ConceptSchema assignment = new ConceptSchema(PERSONALITY_ASSIGNMENT);
        add(assignment, PersonalityAssignment.class);
        assignment.add("powerName", string);
        assignment.add("personalityName", string);

        ConceptSchema config = new ConceptSchema(GAME_CONFIG);
        add(config, GameConfig.class);
        config.add("numPowers", integer);
        config.add("humanPower", string);
        config.add("turnLimit", integer);
        many(config, "personalities", assignment);
    }

    private void addPredicates() throws OntologyException {
        PrimitiveSchema string = string();
        PrimitiveSchema integer = integer();
        ConceptSchema power = concept(POWER);
        ConceptSchema snapshot = concept(MAP_SNAPSHOT);
        ConceptSchema agreement = concept(AGREEMENT);

        PredicateSchema gameStarted = new PredicateSchema(GAME_STARTED);
        add(gameStarted, GameStarted.class);
        many(gameStarted, "powers", power);
        gameStarted.add("board", snapshot);

        PredicateSchema configError = new PredicateSchema(CONFIG_ERROR);
        add(configError, ConfigError.class);
        configError.add("reason", string);

        PredicateSchema ready = new PredicateSchema(READY);
        add(ready, Ready.class);
        ready.add("power", power);

        PredicateSchema failed = new PredicateSchema(FAILED);
        add(failed, Failed.class);
        failed.add("power", power);
        failed.add("reason", string);

        PredicateSchema phaseStart = new PredicateSchema(PHASE_START);
        add(phaseStart, PhaseStart.class);
        enumSlot(phaseStart, "phase", Phase.values());
        phaseStart.add("turn", integer);
        phaseStart.add("board", snapshot);

        PredicateSchema ack = new PredicateSchema(ACK);
        add(ack, Ack.class);
        ack.add("id", string);

        PredicateSchema orderReceived = new PredicateSchema(ORDER_RECEIVED);
        add(orderReceived, OrderReceived.class);
        orderReceived.add("turn", integer);
        orderReceived.add("power", power);

        PredicateSchema illegalOrders = new PredicateSchema(ILLEGAL_ORDERS);
        add(illegalOrders, IllegalOrders.class);
        illegalOrders.add("turn", integer);
        many(illegalOrders, "orders", concept(ORDER));

        PredicateSchema advanced = new PredicateSchema(ADVANCED);
        add(advanced, Advanced.class);
        advanced.add("turn", integer);

        PredicateSchema notAllowed = new PredicateSchema(NOT_ALLOWED);
        add(notAllowed, NotAllowed.class);
        notAllowed.add("reason", string);

        PredicateSchema boardLogged = new PredicateSchema(BOARD_LOGGED);
        add(boardLogged, BoardLogged.class);
        boardLogged.add("turn", integer);

        PredicateSchema turnPublished = new PredicateSchema(TURN_PUBLISHED);
        add(turnPublished, TurnPublished.class);
        turnPublished.add("turn", integer);
        turnPublished.add("board", snapshot);
        turnPublished.add("results", concept(TURN_RESULT));

        PredicateSchema agreementReached = new PredicateSchema(AGREEMENT_REACHED);
        add(agreementReached, AgreementReached.class);
        agreementReached.add("turn", integer);
        agreementReached.add("from", power);
        agreementReached.add("to", power);
        enumSlot(agreementReached, "kind", Kind.values());
        agreementReached.add("support", concept(SUPPORT_REQUEST), OPTIONAL);

        PredicateSchema supportRefused = new PredicateSchema(SUPPORT_REFUSED);
        add(supportRefused, SupportRefused.class);
        supportRefused.add("turn", integer);
        supportRefused.add("from", power);
        supportRefused.add("to", power);
        supportRefused.add("support", concept(SUPPORT_REQUEST));

        PredicateSchema agreementBroken = new PredicateSchema(AGREEMENT_BROKEN);
        add(agreementBroken, AgreementBroken.class);
        agreementBroken.add("agreement", agreement);

        PredicateSchema claims = new PredicateSchema(CLAIMS);
        add(claims, Claims.class);
        claims.add("subject", string);
        claims.add("claim", string);

        PredicateSchema update = new PredicateSchema(RELATIONSHIP_UPDATE);
        add(update, RelationshipUpdate.class);
        update.add("turn", integer);
        many(update, "kept", agreement);
        many(update, "broken", agreement);

        PredicateSchema gameOver = new PredicateSchema(GAME_OVER);
        add(gameOver, GameOver.class);
        gameOver.add("winner", power);
        gameOver.add("board", snapshot);

        add(new PredicateSchema(GAME_OVER_LOGGED), GameOverLogged.class);

        PredicateSchema recap = new PredicateSchema(RECAP);
        add(recap, Recap.class);
        recap.add("recap", concept(GAME_RECAP));
    }

    private void addAgentActions() throws OntologyException {
        PrimitiveSchema string = string();
        PrimitiveSchema integer = integer();
        ConceptSchema power = concept(POWER);
        ConceptSchema snapshot = concept(MAP_SNAPSHOT);

        AgentActionSchema startGame = new AgentActionSchema(START_GAME);
        add(startGame, StartGame.class);
        startGame.add("cfg", concept(GAME_CONFIG));

        AgentActionSchema assignPower = new AgentActionSchema(ASSIGN_POWER);
        add(assignPower, AssignPower.class);
        assignPower.add("power", power);
        assignPower.add("personality", string);

        AgentActionSchema advance = new AgentActionSchema(ADVANCE);
        add(advance, Advance.class);
        enumSlot(advance, "phase", Phase.values());
        advance.add("turn", integer);

        AgentActionSchema submitOrders = new AgentActionSchema(SUBMIT_ORDERS);
        add(submitOrders, SubmitOrders.class);
        submitOrders.add("turn", integer);
        many(submitOrders, "orders", concept(ORDER));

        AgentActionSchema formAgreement = new AgentActionSchema(FORM_AGREEMENT);
        add(formAgreement, FormAgreement.class);
        enumSlot(formAgreement, "kind", Kind.values());
        formAgreement.add("support", concept(SUPPORT_REQUEST), OPTIONAL);

        AgentActionSchema logBoard = new AgentActionSchema(LOG_BOARD);
        add(logBoard, LogBoard.class);
        logBoard.add("turn", integer);
        logBoard.add("board", snapshot);
        logBoard.add("results", concept(TURN_RESULT), OPTIONAL);

        AgentActionSchema logGameOver = new AgentActionSchema(LOG_GAME_OVER);
        add(logGameOver, LogGameOver.class);
        logGameOver.add("winner", power);
        logGameOver.add("board", snapshot);
    }

    private PrimitiveSchema string() throws OntologyException {
        return (PrimitiveSchema) getSchema(BasicOntology.STRING);
    }

    private PrimitiveSchema integer() throws OntologyException {
        return (PrimitiveSchema) getSchema(BasicOntology.INTEGER);
    }

    private ConceptSchema concept(String name) throws OntologyException {
        return (ConceptSchema) getSchema(name);
    }

    /**
     * Adds a 0..n slot. The list is always sent, as an empty sequence when it has no elements:
     * SL writes a predicate's slots by position, so a slot left out could not be followed by
     * one that is present.
     */
    private static void many(ConceptSchema schema, String slot, TermSchema element) {
        schema.add(slot, element, 0, MANY, BasicOntology.SEQUENCE, ObjectSchema.MANDATORY);
    }

    private static void many(PredicateSchema schema, String slot, TermSchema element) {
        schema.add(slot, element, 0, MANY, BasicOntology.SEQUENCE, ObjectSchema.MANDATORY);
    }

    /** Adds a STRING slot that may only hold the names of the given enumeration's values. */
    private void enumSlot(ConceptSchema schema, String slot, Enum<?>[] values) throws OntologyException {
        schema.add(slot, string());
        schema.addFacet(slot, permitted(values));
    }

    /** The same for a predicate; ConceptSchema and PredicateSchema share no public supertype for it. */
    private void enumSlot(PredicateSchema schema, String slot, Enum<?>[] values) throws OntologyException {
        schema.add(slot, string());
        schema.addFacet(slot, permitted(values));
    }

    private static PermittedValuesFacet permitted(Enum<?>[] values) {
        Object[] names = new Object[values.length];
        for (int i = 0; i < values.length; i++) {
            names[i] = values[i].name();
        }
        return new PermittedValuesFacet(names);
    }

    /**
     * The introspector that moves values between the Java beans and their schemas. It uses
     * java.util lists for the 0..n slots and, on top of that, maps a Java enum onto the STRING
     * slot that carries it, so the beans can keep typed fields such as Order.type.
     */
    static final class EnumIntrospector extends CFReflectiveIntrospector {
        @Override
        protected Object invokeAccessorMethod(Method method, Object obj) throws OntologyException {
            Object value = super.invokeAccessorMethod(method, obj);
            return value instanceof Enum ? ((Enum<?>) value).name() : value;
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        protected void invokeSetterMethod(Method method, Object obj, Object value) throws OntologyException {
            Class<?> parameter = method.getParameterTypes()[0];
            if (parameter.isEnum() && value instanceof String) {
                try {
                    value = Enum.valueOf((Class<Enum>) parameter, (String) value);
                } catch (IllegalArgumentException e) {
                    throw new OntologyException(value + " is not a value of " + parameter.getSimpleName());
                }
            }
            super.invokeSetterMethod(method, obj, value);
        }
    }
}
