package diplomacy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import diplomacy.logger.GameLog;
import diplomacy.logger.GameLogStore;
import diplomacy.logger.LoggerAgent;
import diplomacy.model.Agreement;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Ownership;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import diplomacy.model.Territory;
import diplomacy.model.Unit;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.wrapper.AgentContainer;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * An alliance obliges each ally to give the other the support it asks for. This plays that out
 * between two powers and the real Logger, over real messages: the two ally, one asks the other
 * for support, the other says no, and the alliance must be recorded as broken by the one that
 * refused, with both of them told at once.
 */
class AllianceRefusalTest {
    private static final Path LOGS = Paths.get("target", "test-logs-alliance");
    private static final Power AVARIA = Powers.create("Avaria", true);
    private static final Power BRENNMARK = Powers.create("Brennmark", false);

    private static AgentContainer main;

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
        Profile profile = new ProfileImpl();
        profile.setParameter(Profile.MAIN_HOST, "localhost");
        profile.setParameter(Profile.LOCAL_HOST, "localhost");
        profile.setParameter(Profile.LOCAL_PORT, String.valueOf(port));
        profile.setParameter(Profile.NO_MTP, "true");
        profile.setParameter(Profile.FILE_DIR, "target" + java.io.File.separator);
        main = jade.core.Runtime.instance().createMainContainer(profile);
        main.createNewAgent("logger", LoggerAgent.class.getName(), new Object[] {LOGS.toString(), "1500"}).start();
    }

    @AfterAll
    static void stopPlatform() throws Exception {
        if (main != null) {
            main.getPlatformController().kill();
        }
    }

    /** Two territories side by side, each with one power's unit on it. */
    private static MapSnapshot board() {
        List<Territory> territories = Arrays.asList(
            new Territory("a", "Alpha", true, Arrays.asList("b")),
            new Territory("b", "Beta", true, Arrays.asList("a")));
        List<Unit> units = Arrays.asList(new Unit(AVARIA, "a"), new Unit(BRENNMARK, "b"));
        List<Ownership> ownership = Arrays.asList(new Ownership("a", AVARIA), new Ownership("b", BRENNMARK));
        return new MapSnapshot(0, new ArrayList<>(territories), new ArrayList<>(units), new ArrayList<>(ownership));
    }

    @Test
    void anAllyThatRefusesSupportBreaksTheAllianceAndBothSidesAreToldAtOnce() throws Exception {
        MapSnapshot board = board();
        // Avaria will ask Brennmark to support its unit holding in Alpha.
        SupportRequest request = new SupportRequest("a", "a", 1);
        main.createNewAgent("brennmark", AllyStubAgent.class.getName(),
            new Object[] {BRENNMARK, AVARIA, board, false, request, 1200L}).start();
        main.createNewAgent("avaria", AllyStubAgent.class.getName(),
            new Object[] {AVARIA, BRENNMARK, board, true, request, 2500L}).start();

        List<String> events = new ArrayList<>();
        long deadline = System.currentTimeMillis() + 25000;
        while (!(events.contains("broken: avaria") && events.contains("broken: brennmark"))
                && System.currentTimeMillis() < deadline) {
            String event = AllyStubAgent.EVENTS.poll(500, TimeUnit.MILLISECONDS);
            if (event != null) {
                events.add(event);
            }
        }
        assertTrue(events.contains("allied: true"), "the two should first have become allies: " + events);
        assertTrue(events.contains("refusal reported: true"), "the refusal should have been reported: " + events);
        assertTrue(events.contains("broken: avaria"), "the power that asked was not told: " + events);
        assertTrue(events.contains("broken: brennmark"), "the power that refused was not told: " + events);

        // Both got the same notice: the alliance, broken by the one that said no.
        for (String name : new String[] {"avaria", "brennmark"}) {
            Agreement notice = AllyStubAgent.BROKEN.get(name);
            assertNotNull(notice, name);
            assertEquals(Kind.ALLIANCE, notice.getKind());
            assertEquals(Status.BROKEN, notice.getStatus());
            assertEquals(BRENNMARK, notice.getBrokenBy());
            assertEquals("Brennmark refused to support Avaria's unit in Alpha holding", notice.getNote());
            assertTrue(notice.involves(AVARIA) && notice.involves(BRENNMARK));
            assertFalse(AllyStubAgent.STILL_ALLIED.get(name), name + " should no longer count the other as an ally");
        }

        // And the game log says so too.
        Path log;
        try (Stream<Path> files = Files.list(LOGS)) {
            log = files.filter(f -> f.getFileName().toString().endsWith(".json")).findFirst().orElse(null);
        }
        assertNotNull(log, "no game log was written");
        GameLog game = GameLogStore.load(log);
        assertEquals(1, game.getAgreements().size(), "the refused request itself is not an agreement");
        Agreement recorded = game.getAgreements().get(0);
        assertEquals(Kind.ALLIANCE, recorded.getKind());
        assertEquals(Status.BROKEN, recorded.getStatus());
        assertEquals(BRENNMARK, recorded.getBrokenBy());
        assertEquals("Brennmark refused to support Avaria's unit in Alpha holding", recorded.getNote());
    }
}
