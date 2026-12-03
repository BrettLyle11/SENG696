package diplomacy;

import diplomacy.common.PersonalityFile;
import diplomacy.gamemaster.GameMasterAgent;
import diplomacy.logger.LoggerAgent;
import diplomacy.playerinterface.PlayerInterfaceAgent;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.wrapper.AgentContainer;
import jade.wrapper.StaleProxyException;
import java.io.IOException;
import java.net.ServerSocket;
import java.util.logging.ConsoleHandler;
import java.util.logging.Formatter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Launches the game (Development Steps, item 8). It starts the JADE main container with the
 * gm and logger agents, and a second container with the player agent. The Game Master creates
 * the AI Players itself when a game starts.
 *
 * <pre>
 * Options:
 *   --port N              the port of the JADE platform (default 1099, or a free one if that is taken)
 *   --logs DIR            where the game log files are written (default "logs")
 *   --personalities FILE  the personality profile file (default "personalities.json")
 *   --jade-gui            also open JADE's own management console, with its sniffer and introspector
 *   --quiet               hide the progress messages of the game's own agents
 *   --reasoning           print how each AI Player reads the game at the start of every turn
 * </pre>
 */
public final class Main {
    private static final int DEFAULT_PORT = 1099;
    /**
     * The parent of every logger of the game's agents. It is held here because java.util.logging
     * keeps loggers only weakly, and a level set on a logger that is then collected is lost.
     */
    private static final Logger GAME_LOG = Logger.getLogger("diplomacy");
    /** Where the AI Players write down their reasoning. Held here for the same reason. */
    private static final Logger REASONING_LOG = Logger.getLogger("diplomacy.reasoning");

    private Main() { }

    public static void main(String[] args) throws StaleProxyException {
        int port = DEFAULT_PORT;
        boolean portGiven = false;
        String logs = "logs";
        boolean jadeGui = false;
        boolean quiet = false;
        boolean reasoning = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--port":
                    port = Integer.parseInt(value(args, ++i, "--port"));
                    portGiven = true;
                    break;
                case "--logs":
                    logs = value(args, ++i, "--logs");
                    break;
                case "--personalities":
                    System.setProperty(PersonalityFile.PROPERTY, value(args, ++i, "--personalities"));
                    break;
                case "--jade-gui":
                    jadeGui = true;
                    break;
                case "--quiet":
                    quiet = true;
                    break;
                case "--reasoning":
                    reasoning = true;
                    break;
                default:
                    System.err.println("Unknown option " + args[i]
                        + ". Options: --port N, --logs DIR, --personalities FILE, --jade-gui, --quiet, --reasoning");
                    System.exit(2);
            }
        }
        if (!portGiven && !isFree(port)) {
            port = freePort();
        }
        configureLogging(quiet, reasoning);

        jade.core.Runtime runtime = jade.core.Runtime.instance();
        runtime.setCloseVM(true);

        Profile server = new ProfileImpl();
        server.setParameter(Profile.MAIN_HOST, "localhost");
        server.setParameter(Profile.LOCAL_HOST, "localhost");
        server.setParameter(Profile.LOCAL_PORT, String.valueOf(port));
        server.setParameter(Profile.GUI, String.valueOf(jadeGui));
        // The game runs on one platform, so the transport for talking to other platforms stays off.
        server.setParameter(Profile.NO_MTP, "true");
        // JADE writes a description of the platform to a file; keep it out of the game's folder.
        server.setParameter(Profile.FILE_DIR, System.getProperty("java.io.tmpdir") + java.io.File.separator);
        AgentContainer gameServer = runtime.createMainContainer(server);
        gameServer.createNewAgent("gm", GameMasterAgent.class.getName(), new Object[0]).start();
        gameServer.createNewAgent("logger", LoggerAgent.class.getName(), new Object[] {logs}).start();

        Profile client = new ProfileImpl(false);
        client.setParameter(Profile.MAIN_HOST, "localhost");
        client.setParameter(Profile.MAIN_PORT, String.valueOf(port));
        client.setParameter(Profile.LOCAL_HOST, "localhost");
        client.setParameter(Profile.CONTAINER_NAME, "Player");
        AgentContainer player = runtime.createAgentContainer(client);
        player.createNewAgent("player", PlayerInterfaceAgent.class.getName(), new Object[] {"exit"}).start();
    }

    private static String value(String[] args, int index, String option) {
        if (index >= args.length) {
            System.err.println(option + " needs a value");
            System.exit(2);
        }
        return args[index];
    }

    private static boolean isFree(int port) {
        try (ServerSocket socket = new ServerSocket(port)) {
            return socket.getLocalPort() == port;
        } catch (IOException e) {
            return false;
        }
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            return DEFAULT_PORT;
        }
    }

    /** One line per message for the game's own agents, and only warnings from the JADE platform. */
    private static void configureLogging(boolean quiet, boolean reasoning) {
        Logger root = Logger.getLogger("");
        for (java.util.logging.Handler handler : root.getHandlers()) {
            root.removeHandler(handler);
        }
        ConsoleHandler console = new ConsoleHandler();
        console.setLevel(Level.ALL);
        console.setFormatter(new Formatter() {
            @Override
            public String format(LogRecord record) {
                String name = record.getLoggerName() == null ? "" : record.getLoggerName();
                String source = name.startsWith("diplomacy.") ? name.substring("diplomacy.".length()) : name;
                return "[" + source + "] " + formatMessage(record) + System.lineSeparator();
            }
        });
        root.addHandler(console);
        root.setLevel(Level.WARNING);
        GAME_LOG.setLevel(quiet ? Level.WARNING : Level.INFO);
        // The reasoning is written at a finer level than the progress messages, so it shows only when asked for.
        REASONING_LOG.setLevel(reasoning ? Level.FINE : Level.INFO);
    }
}
