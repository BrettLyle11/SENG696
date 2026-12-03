package diplomacy.common;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Locates and reads personalities.json (Section 8), which the system reads and never writes.
 * The file maps each personality name to the four values of a PersonalityProfile. The setup
 * screen lists its names and an AI Player loads its own entry when it is assigned a power.
 */
public final class PersonalityFile {
    /** System property that overrides where the file is looked for. */
    public static final String PROPERTY = "diplomacy.personalities";
    public static final String DEFAULT_NAME = "personalities.json";

    private PersonalityFile() { }

    /** Where the personality profiles are read from. */
    public static Path path() {
        return Paths.get(System.getProperty(PROPERTY, DEFAULT_NAME));
    }

    /** The whole file as a JSON object. */
    public static JsonObject read() throws IOException {
        Path file = path();
        if (!Files.isReadable(file)) {
            throw new IOException("the personality profile file " + file.toAbsolutePath() + " is not readable");
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) {
                throw new IOException(file + " does not hold a JSON object");
            }
            return root.getAsJsonObject();
        } catch (JsonParseException e) {
            throw new IOException(file + " is not valid JSON: " + e.getMessage(), e);
        }
    }

    /** The personality names in the file, in file order. Empty if the file cannot be read. */
    public static List<String> names() {
        try {
            return new ArrayList<>(read().keySet());
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }
}
