package diplomacy.logger;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import diplomacy.model.Agreement;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.RelationshipReport;
import diplomacy.model.Status;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Holds the game log and keeps its JSON file up to date (Class 08; Section 8). The system has
 * no database: each game is one JSON document, written to game-&lt;startedAt&gt;.json, one file per
 * game.
 *
 * <p>flush() writes a temporary file and then renames it over the log, so a failed write
 * leaves the previous complete document in place and at most one turn is lost (UC 04
 * exception 3a).
 */
public class GameLogStore {
    private static final Logger LOG = Logger.getLogger(GameLogStore.class.getName());
    /** Writes optional slots only when they are set. */
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    /** Writes the document itself, where a null winner is shown as null. */
    private static final Gson WRITER = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().serializeNulls().create();

    private Path file;
    private GameLog log;

    /**
     * Opens a new, empty log. If path is a directory the file is named game-&lt;startedAt&gt;.json
     * inside it; otherwise path is the file itself.
     */
    public void open(Path path) {
        String startedAt = now();
        log = new GameLog();
        log.setStartedAt(startedAt);
        boolean namesAFile = path.getFileName() != null && path.getFileName().toString().endsWith(".json");
        // A colon cannot appear in a Windows file name, so the time is written with dashes there.
        file = namesAFile ? path : path.resolve("game-" + startedAt.replace(':', '-') + ".json");
    }

    /** True once a log has been opened. */
    public boolean isOpen() {
        return log != null;
    }

    public Path getFile() {
        return file;
    }

    /** Writes the game header and the initial board. */
    public void startGame(MapSnapshot map) {
        log.setInitialBoard(map);
        flush();
    }

    public void appendTurn(TurnRecord t) {
        log.getTurns().add(t);
        flush();
    }

    /** Adds an accepted agreement. It reaches the file with the next flush. */
    public void appendAgreement(Agreement a) {
        log.getAgreements().add(a);
    }

    public void setAgreementStatus(String id, Status status) {
        for (Agreement agreement : log.getAgreements()) {
            if (agreement.getId().equals(id)) {
                agreement.setStatus(status);
            }
        }
    }

    /** Marks an agreement broken, with who broke it (null if both did), how and in which phase. */
    public void markBroken(String id, Power by, String how, Phase in) {
        for (Agreement agreement : log.getAgreements()) {
            if (agreement.getId().equals(id)) {
                agreement.setStatus(Status.BROKEN);
                agreement.setBrokenBy(by);
                agreement.setNote(how);
                agreement.setBrokenIn(in);
            }
        }
    }

    /** Adds a relationship report. It reaches the file with the next flush. */
    public void appendReport(RelationshipReport r) {
        log.getReports().add(r);
    }

    /** Records the winner and marks the game finished. */
    public void finishGame(Power winner) {
        log.setWinner(winner);
        log.setFinished(true);
        flush();
    }

    /** Writes the whole document to a temporary file, then renames it over the log in one step. */
    public void flush() {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                WRITER.toJson(document(), writer);
            }
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "The game log could not be written to " + file
                + "; the last complete version is still there", e);
        }
    }

    /** The whole log, as the recap is built from it. */
    public GameLog readAll() {
        return log;
    }

    /** Reads a game log file back, for inspection. */
    public static GameLog load(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return GSON.fromJson(reader, GameLog.class);
        }
    }

    /** The document in the member order of Section 8, with a winner member even before there is one. */
    private JsonObject document() {
        JsonObject fields = GSON.toJsonTree(log).getAsJsonObject();
        JsonObject document = new JsonObject();
        for (Map.Entry<String, JsonElement> field : fields.entrySet()) {
            if (field.getKey().equals("finished") && !fields.has("winner")) {
                document.add("winner", JsonNull.INSTANCE);
            }
            document.add(field.getKey(), field.getValue());
        }
        return document;
    }

    static String now() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }
}
