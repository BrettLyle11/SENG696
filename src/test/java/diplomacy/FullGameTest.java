package diplomacy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import diplomacy.gamemaster.GameMasterAgent;
import diplomacy.logger.GameLog;
import diplomacy.logger.GameLogStore;
import diplomacy.logger.LoggerAgent;
import diplomacy.logger.TurnRecord;
import diplomacy.model.Agreement;
import diplomacy.model.GameConfig;
import diplomacy.model.GameRecap;
import diplomacy.model.MapSnapshot;
import diplomacy.model.PersonalityAssignment;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.Status;
import diplomacy.ontology.ConfigError;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.wrapper.AgentContainer;
import jade.wrapper.AgentController;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

/**
 * Plays whole games on a real JADE platform: the Game Master, the Logger and five AI Players
 * exactly as shipped, with a scripted agent in the human's seat. This is the check that the
 * message sequence charts actually run end to end.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FullGameTest {
    private static final Path LOGS = Paths.get("target", "test-logs");
    private static final String[] PERSONALITIES = {"Diplomat", "Warmonger", "Opportunist", "Guardian", "Loyalist"};

    private static AgentContainer main;
    private static AgentContainer playerContainer;

    @BeforeAll
    static void startPlatform() throws Exception {
        if (Files.isDirectory(LOGS)) {
            try (Stream<Path> old = Files.list(LOGS)) {
                for (Path file : old.collect(Collectors.toList())) {
                    Files.delete(file);
                }
            }
        }
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        jade.core.Runtime runtime = jade.core.Runtime.instance();
        Profile profile = new ProfileImpl();
        profile.setParameter(Profile.MAIN_HOST, "localhost");
        profile.setParameter(Profile.LOCAL_HOST, "localhost");
        profile.setParameter(Profile.LOCAL_PORT, String.valueOf(port));
        profile.setParameter(Profile.NO_MTP, "true");
        profile.setParameter(Profile.FILE_DIR, "target" + java.io.File.separator);
        main = runtime.createMainContainer(profile);
        main.createNewAgent("gm", GameMasterAgent.class.getName(), new Object[] {"1500"}).start();
        main.createNewAgent("logger", LoggerAgent.class.getName(), new Object[] {LOGS.toString(), "1500"}).start();

        Profile second = new ProfileImpl(false);
        second.setParameter(Profile.MAIN_HOST, "localhost");
        second.setParameter(Profile.MAIN_PORT, String.valueOf(port));
        second.setParameter(Profile.LOCAL_HOST, "localhost");
        second.setParameter(Profile.CONTAINER_NAME, "Player");
        playerContainer = runtime.createAgentContainer(second);
    }

    @AfterAll
    static void stopPlatform() throws Exception {
        if (main != null) {
            main.getPlatformController().kill();
        }
    }

    private static GameConfig config(String human, int turnLimit, String... personalities) {
        List<PersonalityAssignment> assignments = new ArrayList<>();
        int next = 0;
        for (String name : Powers.names()) {
            if (!name.equals(human)) {
                assignments.add(new PersonalityAssignment(name, personalities[next++ % personalities.length]));
            }
        }
        return new GameConfig(Powers.COUNT, human, assignments, turnLimit);
    }

    /** Puts a scripted player in the human's seat, waits for the first event and returns it. */
    private static Object seat(String agentName, GameConfig cfg) throws Exception {
        ScriptedPlayerAgent.EVENTS.clear();
        ScriptedPlayerAgent.TRACE.clear();
        ScriptedPlayerAgent.reportsReceived = 0;
        ScriptedPlayerAgent.turnsPublished = 0;
        ScriptedPlayerAgent.proposalsReceived = 0;
        ScriptedPlayerAgent.agreementsMade = 0;
        ScriptedPlayerAgent.refusals = 0;
        AgentController player = playerContainer.createNewAgent(agentName, ScriptedPlayerAgent.class.getName(),
            new Object[] {cfg});
        player.start();
        Object first = ScriptedPlayerAgent.EVENTS.poll(60, TimeUnit.SECONDS);
        assertNotNull(first, "nothing happened: " + ScriptedPlayerAgent.TRACE);
        return first;
    }

    private static <T> T await(Class<T> type, long seconds) throws InterruptedException {
        long deadline = System.currentTimeMillis() + seconds * 1000;
        while (System.currentTimeMillis() < deadline) {
            Object event = ScriptedPlayerAgent.EVENTS.poll(1, TimeUnit.SECONDS);
            if (type.isInstance(event)) {
                return type.cast(event);
            }
        }
        throw new AssertionError("no " + type.getSimpleName() + " within " + seconds + " s. Trace:\n"
            + String.join("\n", ScriptedPlayerAgent.TRACE));
    }

    private static Path newestLog() throws IOException {
        try (Stream<Path> files = Files.list(LOGS)) {
            return files.filter(f -> f.getFileName().toString().endsWith(".json"))
                .max((a, b) -> a.getFileName().toString().compareTo(b.getFileName().toString())).orElse(null);
        }
    }

    @Test
    @Order(1)
    void anInvalidConfigurationIsRefusedWithAReason() throws Exception {
        GameConfig cfg = config("Avaria", 5, PERSONALITIES);
        cfg.setNumPowers(4);
        Object first = seat("player-invalid", cfg);
        ConfigError error = assertInstanceOf(ConfigError.class, first);
        assertTrue(error.getReason().contains("6"), error.getReason());
        playerContainer.getAgent("player-invalid").kill();
    }

    @Test
    @Order(2)
    void aMissingPersonalityAbortsSetup() throws Exception {
        Object first = seat("player-nopersonality", config("Avaria", 5, "Diplomat", "NoSuchPersonality"));
        ConfigError error = assertInstanceOf(ConfigError.class, first);
        assertTrue(error.getReason().contains("NoSuchPersonality"), error.getReason());
        playerContainer.getAgent("player-nopersonality").kill();
        Thread.sleep(500);
    }

    @Test
    @Order(3)
    void aWholeGameRunsToARecap() throws Exception {
        ScriptedPlayerAgent.cheatOnce = true;
        int turnLimit = 7;
        Object first = seat("player", config("Castellane", turnLimit, PERSONALITIES));
        assertEquals(ScriptedPlayerAgent.STARTED, first, "trace: " + ScriptedPlayerAgent.TRACE);

        Power winner = await(Power.class, 120);
        GameRecap recap = await(GameRecap.class, 20);
        String trace = String.join("\n", ScriptedPlayerAgent.TRACE);
        System.out.println("---- scripted player trace ----\n" + trace);

        // The game ran its turns. The last turn ends in GameOver instead of being published.
        int turnsPlayed = recap.getMapPerTurn().size() - 1;
        assertTrue(turnsPlayed >= 1 && turnsPlayed <= turnLimit, "turns played: " + turnsPlayed);
        assertEquals(turnsPlayed - 1, ScriptedPlayerAgent.turnsPublished, trace);
        assertEquals(turnsPlayed - 1, ScriptedPlayerAgent.reportsReceived, "one report per published turn\n" + trace);
        assertEquals(winner, recap.getWinner());
        assertEquals(1, ScriptedPlayerAgent.refusals, "the illegal order list of turn 2 was refused once\n" + trace);

        // Boards are in turn order and always 45 territories.
        for (int i = 0; i < recap.getMapPerTurn().size(); i++) {
            MapSnapshot board = recap.getMapPerTurn().get(i);
            assertEquals(i, board.getTurn());
            assertEquals(45, board.getTerritories().size());
        }
        // Units were adjusted to supply centres on turn 3 and turn 6.
        for (int turn : new int[] {3, 6}) {
            if (turn <= turnsPlayed) {
                MapSnapshot board = recap.getMapPerTurn().get(turn);
                for (Power power : board.powers()) {
                    assertEquals(board.supplyCount(power), board.unitsOf(power).size(),
                        power + " after the adjustment of turn " + turn);
                }
            }
        }
        // Negotiation happened, and every agreement was judged.
        assertTrue(ScriptedPlayerAgent.agreementsMade > 0, "no AI accepted a pact\n" + trace);
        assertFalse(recap.getAgreements().isEmpty());
        for (Agreement agreement : recap.getAgreements()) {
            assertNotEquals(Status.PENDING, agreement.getStatus(), agreement.toString());
        }

        // The log file holds the same game.
        Path file = newestLog();
        assertNotNull(file, "no log file in " + LOGS.toAbsolutePath());
        GameLog log = GameLogStore.load(file);
        assertTrue(log.isFinished());
        assertEquals(winner, log.getWinner());
        assertEquals(turnsPlayed, log.getTurns().size());
        assertEquals(45, log.getInitialBoard().getTerritories().size());
        for (TurnRecord record : log.getTurns()) {
            assertNotNull(record.getLoggedAt());
            assertFalse(record.getResults().isEmpty(), "turn " + record.getTurn() + " has no order results");
        }
        assertEquals(recap.getAgreements().size(), log.getAgreements().size());
        System.out.println("winner " + winner + " after " + turnsPlayed + " turns, " + log.getAgreements().size()
            + " agreements, log " + file);
        playerContainer.getAgent("player").kill();
        Thread.sleep(500);
    }

    @Test
    @Order(4)
    void aSecondGameStartsCleanWithAnotherHumanPower() throws Exception {
        Object first = seat("player-two", config("Estovia", 2, "Gambler", "Strategist"));
        assertEquals(ScriptedPlayerAgent.STARTED, first, "trace: " + ScriptedPlayerAgent.TRACE);
        Power winner = await(Power.class, 60);
        GameRecap recap = await(GameRecap.class, 20);
        assertEquals(winner, recap.getWinner());
        assertEquals(3, recap.getMapPerTurn().size(), "initial board plus two turns");
        assertEquals(6, recap.getMapPerTurn().get(0).powers().size());
        boolean humanIsEstovia = false;
        for (Power power : recap.getMapPerTurn().get(0).powers()) {
            humanIsEstovia |= power.getIsHuman() && power.getName().equals("Estovia");
        }
        assertTrue(humanIsEstovia);
        try (Stream<Path> files = Files.list(LOGS)) {
            assertEquals(2, files.filter(f -> f.getFileName().toString().endsWith(".json")).count(),
                "one log file per game");
        }
    }
}
