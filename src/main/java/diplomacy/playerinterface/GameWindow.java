package diplomacy.playerinterface;

import diplomacy.model.Agreement;
import diplomacy.model.GameRecap;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Proposal;
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import diplomacy.model.TurnResult;
import diplomacy.nationpower.OrderValidator;
import jade.gui.GuiEvent;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;

/**
 * The human player's window (Class 07): the setup screen, and during a game the board with
 * the negotiation, orders and reports tabs beside it.
 *
 * <p>The window never calls the agent directly. Everything the human does is posted as a
 * jade.gui.GuiEvent, which the agent's GuiEventHandler turns into messages. In the other
 * direction the agent calls the show and render methods, which may be called from any thread
 * and do their work on the Swing thread.
 */
public class GameWindow extends JFrame {
    // The types of GuiEvent the window posts, with their parameters.
    /** The human clicked Start. Parameter: the GameConfig. */
    public static final int CONFIGURE = 1;
    /** The human composed a proposal. Parameter: a Proposal with to, kind and support set. */
    public static final int PROPOSE = 2;
    /** The human composed an inform. Parameters: the receiving Power, the subject, the claim. */
    public static final int INFORM = 3;
    /** The human answered an inbox entry. Parameters: the entry id, Boolean accept. */
    public static final int REPLY = 4;
    /** The human clicked End Negotiations. */
    public static final int END_NEGOTIATIONS = 5;
    /** The human submitted orders. Parameter: the List of Order. */
    public static final int SUBMIT_ORDERS = 6;
    /** The human dismissed the recap. */
    public static final int DISMISS_RECAP = 7;
    /** The human closed the window. */
    public static final int QUIT = 8;

    /** Set this system property to false to build the window without showing it, as the automated GUI test does. */
    public static final String VISIBLE = "diplomacy.window.visible";

    private static final String SETUP = "setup";
    private static final String GAME = "game";
    private static final String TABS = "tabs";
    private static final String REPORT = "report";
    private static final Color ALLY = new Color(0x1E8E3E);
    private static final Color PACT = new Color(0x2F6FD6);

    private final GameSetupPanel setupPanel;
    private final BoardPanel boardPanel;
    private final NegotiationInboxPanel inboxPanel;
    private final OrderPanel orderPanel;
    private final RecapPanel recapPanel;

    private final Consumer<GuiEvent> sink;
    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);
    private final PhaseBanner banner = new PhaseBanner(this::nextStep);
    private final StandingsPanel standing = new StandingsPanel();
    private final JTabbedPane tabs = new JTabbedPane();
    private final RelationsPanel relationsPanel = new RelationsPanel();
    private final CardLayout rightCards = new CardLayout();
    private final JPanel right = new JPanel(rightCards);
    private final TurnReportPanel turnReport = new TurnReportPanel(this::dismissReport);

    // What the window currently shows. Touched on the Swing thread only.
    private Power self;
    private List<Power> powers = new ArrayList<>();
    private int turnLimit;
    private MapSnapshot map;
    /** The board the last turn's orders were given on. */
    private MapSnapshot before;
    private Phase phase;
    private int turn;
    private Power winner;
    private String waitingFor;
    /** True once the Game Master has the human's orders for the turn. */
    private boolean ordersIn;
    /** The human's agreements of the turn, how each power has kept its word so far, and who broke it last turn. */
    private List<Agreement> agreements = new ArrayList<>();
    private Map<Power, Relations.Record> records = new LinkedHashMap<>();
    private List<Power> lastBreakers = new ArrayList<>();

    /**
     * Creates the window on the Swing thread and shows the setup screen.
     *
     * @param sink where the window posts its events; in the game this is the agent's GuiEventHandler
     * @param personalities the personality names the human can give the AI powers
     */
    public static GameWindow open(final Consumer<GuiEvent> sink, final List<String> personalities,
                                  final OrderValidator validator) {
        final GameWindow[] created = new GameWindow[1];
        Runnable create = () -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException e) {
                // The default look and feel is fine.
            }
            created[0] = new GameWindow(sink, personalities, validator);
            if (Boolean.parseBoolean(System.getProperty(VISIBLE, "true"))) {
                created[0].setVisible(true);
            } else {
                // Laid out and ready to be painted, but never put on the screen.
                created[0].addNotify();
                created[0].validate();
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            create.run();
        } else {
            try {
                SwingUtilities.invokeAndWait(create);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted while opening the game window", e);
            } catch (InvocationTargetException e) {
                throw new IllegalStateException("the game window could not be opened", e.getCause());
            }
        }
        return created[0];
    }

    private GameWindow(Consumer<GuiEvent> sink, List<String> personalities, OrderValidator validator) {
        super("Diplomacy-Style Negotiation Game");
        this.sink = sink;
        setupPanel = new GameSetupPanel(this, personalities);
        boardPanel = new BoardPanel();
        inboxPanel = new NegotiationInboxPanel(this);
        orderPanel = new OrderPanel(this, validator);
        recapPanel = new RecapPanel(this);

        JPanel left = new JPanel(new BorderLayout());
        left.add(boardPanel, BorderLayout.CENTER);
        left.add(standing, BorderLayout.SOUTH);

        tabs.setFont(tabs.getFont().deriveFont(Font.BOLD, 13f));
        tabs.addTab("Negotiation", inboxPanel);
        tabs.addTab("Orders", orderPanel);
        tabs.addTab("Reports", recapPanel);
        // Beside the map: the turn's agreements, always in view, and under them either the tabs
        // or, until it is dismissed, the report on how last turn's agreements ended.
        right.add(tabs, TABS);
        right.add(turnReport, REPORT);
        JPanel side = new JPanel(new BorderLayout());
        side.add(relationsPanel, BorderLayout.NORTH);
        side.add(right, BorderLayout.CENTER);
        side.setPreferredSize(new Dimension(390, 600));
        side.setMinimumSize(new Dimension(360, 300));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, side);
        split.setResizeWeight(1.0);
        split.setBorder(null);

        JPanel game = new JPanel(new BorderLayout());
        game.add(banner, BorderLayout.NORTH);
        game.add(split, BorderLayout.CENTER);

        root.add(setupPanel, SETUP);
        root.add(game, GAME);
        setContentPane(root);

        // Orders are given on the map: by dragging a unit, or by clicking it and then its target.
        boardPanel.onClick(orderPanel::boardClicked);
        boardPanel.onOrder(orderPanel::setOrder);
        // Proposals can be made on the map too, with a right-click on another power's land.
        boardPanel.onProposal(new BoardPanel.ProposalListener() {
            @Override
            public void propose(Power to, Kind kind, SupportRequest support) {
                GuiEvent event = new GuiEvent(GameWindow.this, PROPOSE);
                event.addParameter(new Proposal(null, self, to, kind, support));
                postEvent(event);
                showTabs(inboxPanel);
            }

            @Override
            public void write(Power to) {
                inboxPanel.compose(to);
                showTabs(inboxPanel);
            }
        });
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                postEvent(new GuiEvent(GameWindow.this, QUIT));
                dispose();
            }
        });
        setSize(1340, 840);
        setMinimumSize(new Dimension(1080, 700));
        setLocationRelativeTo(null);
    }

    // ----- from the human to the agent -----

    /** Hands an event to the agent. This is the only way the window reaches it. */
    public void postEvent(GuiEvent e) {
        sink.accept(e);
    }

    // ----- from the agent to the human: callable from any thread -----

    /** Draws a board and brings the standings up to date. */
    public void render(final MapSnapshot map) {
        ui(() -> {
            if (this.map != null && map != null && this.map.getTurn() != map.getTurn()) {
                before = this.map;
            }
            this.map = map;
            boardPanel.draw(map);
            updateStanding(map);
        });
    }

    /** Shows the phase that has begun and opens the tab the human works in during it. */
    public void showPhase(final Phase phase, final int turn) {
        ui(() -> {
            this.phase = phase;
            this.turn = turn;
            waitingFor = null;
            ordersIn = false;
            if (phase == Phase.NEGOTIATION) {
                // The inbox starts empty every turn: it shows what is going on now.
                inboxPanel.clear();
                inboxPanel.board(map, self, others());
                inboxPanel.note("Turn " + turn + ": the negotiation phase is open. Write to a power below, or "
                    + "right-click its land on the map.");
                inboxPanel.setEnabled(true);
                orderPanel.waitFor(map, self, "You give your orders in the order phase, once negotiations have ended.");
                boardPanel.setPlanned(null);
                boardPanel.setNegotiating(true, turn);
                tabs.setSelectedComponent(inboxPanel);
            } else {
                inboxPanel.setEnabled(false);
                boardPanel.setNegotiating(false, turn);
                boardPanel.setSpotlight(null, null);
                boardPanel.highlight(null);
                orderPanel.board(map, self);
                orderPanel.setEnabled(true);
                showTabs(orderPanel);
            }
            updateHeader();
        });
    }

    /**
     * Shows what each order of the turn did: played back on the board, which then keeps the
     * outcome of every order marked on it, and in words on the reports tab.
     */
    public void showResults(final TurnResult results) {
        ui(() -> {
            boardPanel.setPlanned(null);
            boardPanel.setSelected(null);
            boardPanel.highlight(results);
            boardPanel.play(before, map, results);
            recapPanel.showResults(results, before, map);
        });
    }

    /**
     * Shows which of the human's agreements were kept and which were broken in a turn, and by
     * whom. The report takes the place of the tabs until the human dismisses it; it is also
     * added to the Reports tab, where it stays.
     *
     * @param records how each power has kept its agreements with the human so far, this turn included
     */
    public void showReport(final int turn, final List<Agreement> kept, final List<Agreement> broken,
                           final Map<Power, Relations.Record> records) {
        ui(() -> {
            recapPanel.showReport(kept, broken);
            if (self == null || winner != null || (kept.isEmpty() && broken.isEmpty())) {
                return;
            }
            turnReport.show(turn, before != null ? before : map, self, kept, broken, records);
            rightCards.show(right, REPORT);
        });
    }

    /**
     * Shows where the human stands with the other powers: this turn's agreements, each power's
     * record so far, and the powers that broke an agreement last turn. They appear above the
     * tabs, as badges under the map, and, for promised supports, on the map itself.
     */
    public void showRelations(final List<Agreement> current, final Map<Power, Relations.Record> records,
                              final List<Power> lastBreakers) {
        ui(() -> {
            this.agreements = new ArrayList<>(current);
            this.records = new LinkedHashMap<>(records);
            this.lastBreakers = new ArrayList<>(lastBreakers);
            relationsPanel.show(map, self, agreements);
            boardPanel.setPromises(agreements);
            updateBadges();
        });
    }

    /**
     * One of the human's agreements was broken during the negotiation phase: an ally refused
     * support, which ends the alliance at once. The inbox says so in red.
     */
    public void showBroken(final Agreement agreement) {
        ui(() -> {
            if (self != null && agreement.involves(self)) {
                inboxPanel.alert(Describe.broken(agreement, self));
            }
        });
    }

    /** The human's allies for the turn, so the inbox can warn before a request from one of them is rejected. */
    public void showAllies(final Set<Power> allies) {
        ui(() -> inboxPanel.setAllies(allies));
    }

    /** Shows the recap of the finished game. */
    public void showRecap(final GameRecap recap) {
        ui(() -> {
            recapPanel.show(recap);
            showTabs(recapPanel);
        });
    }

    /** Goes to the setup screen, with the reason if a game could not be started. */
    public void showSetup(final String error) {
        ui(() -> {
            setupPanel.showError(error);
            cards.show(root, SETUP);
        });
    }

    /** Goes to the game screen for a game that has just been set up. */
    public void showGame(final Power self, final List<Power> powers, final int turnLimit, final MapSnapshot board) {
        ui(() -> {
            this.self = self;
            this.powers = new ArrayList<>(powers);
            this.turnLimit = turnLimit;
            this.winner = null;
            this.phase = null;
            this.turn = 0;
            this.waitingFor = null;
            this.ordersIn = false;
            this.before = null;
            this.map = board;
            this.agreements = new ArrayList<>();
            this.records = new LinkedHashMap<>();
            this.lastBreakers = new ArrayList<>();
            boardPanel.clear();
            boardPanel.setSelf(self);
            boardPanel.draw(board);
            inboxPanel.clear();
            inboxPanel.setEnabled(false);
            orderPanel.board(null, self);
            orderPanel.setEnabled(false);
            recapPanel.clear();
            relationsPanel.show(board, self, agreements);
            relationsPanel.setPlanned(null, false);
            updateStanding(board);
            updateBadges();
            updateHeader();
            showTabs(inboxPanel);
            cards.show(root, GAME);
        });
    }

    /** Shows the final board's winner; the recap follows from the Logger. */
    public void showGameOver(final Power winner) {
        ui(() -> {
            this.winner = winner;
            this.phase = null;
            inboxPanel.setEnabled(false);
            orderPanel.setEnabled(false);
            boardPanel.setPlanned(null);
            boardPanel.setNegotiating(false, turn);
            boardPanel.setSpotlight(null, null);
            if (before != null && map != null && before.getTurn() == map.getTurn() - 1) {
                // The turn that ends the game is not published, only its board: play back what can be told from that.
                boardPanel.play(before, map, TurnAnimation.infer(before, map));
            }
            recapPanel.note("Game over: " + winner.getName() + " wins.");
            rightCards.show(right, TABS);
            updateHeader();
        });
    }

    /** Adds an incoming proposal or inform to the inbox. */
    public void showEntry(final InboxEntry entry) {
        ui(() -> inboxPanel.showEntry(entry));
    }

    /** Adds one of the human's own proposals to the inbox, waiting for its answer. */
    public void showSent(final Proposal proposal) {
        ui(() -> inboxPanel.sent(proposal));
    }

    /** Shows the answer to a proposal, whichever side gave it. */
    public void showReply(final String id, final boolean accepted) {
        ui(() -> inboxPanel.showReply(id, accepted));
    }

    /** Adds a plain line to the inbox. */
    public void showNote(final String text) {
        ui(() -> inboxPanel.note(text));
    }

    /** Tells the human why something they tried was not done. */
    public void showProblem(final String text) {
        ui(() -> {
            inboxPanel.status(text);
            updateHeader();
        });
    }

    /** The negotiation phase has closed; unanswered proposals are discarded. */
    public void negotiationClosed() {
        ui(() -> {
            inboxPanel.expire();
            inboxPanel.setEnabled(false);
            boardPanel.setNegotiating(false, turn);
            boardPanel.setSpotlight(null, null);
            updateHeader();
        });
    }

    /** The Game Master confirmed that the negotiation phase is ending. */
    public void negotiationsEnded() {
        ui(() -> {
            inboxPanel.setEnabled(false);
            boardPanel.setNegotiating(false, turn);
            boardPanel.setSpotlight(null, null);
            waitingFor = "Negotiations ended. Waiting for the order phase...";
            updateHeader();
        });
    }

    /** The Game Master accepted the human's orders. */
    public void ordersAccepted() {
        ui(() -> {
            orderPanel.accepted();
            ordersIn = true;
            waitingFor = "Your orders are in. Waiting for the other powers and the result of the turn...";
            updateHeader();
        });
    }

    /** The orders were not accepted; the human corrects them. */
    public void markIllegal(final List<String> problems) {
        ui(() -> {
            orderPanel.markIllegal(problems);
            tabs.setSelectedComponent(orderPanel);
            updateHeader();
        });
    }

    /** Closes the window without posting anything. */
    public void close() {
        ui(this::dispose);
    }

    // ----- what the panels ask of the window (Swing thread) -----

    Power self() { return self; }

    List<Power> powers() { return powers; }

    MapSnapshot board() { return map; }

    int turn() { return turn; }

    /** The order panel selected a unit. */
    void unitSelected(String territoryId) {
        boardPanel.setSelected(territoryId);
    }

    /** The orders being planned changed; the board shows them as dashed arrows. */
    void planChanged(List<Order> orders) {
        boardPanel.setPlanned(phase == Phase.ORDER ? orders : null);
        relationsPanel.setPlanned(orders, phase == Phase.ORDER && !ordersIn);
    }

    /** Shows a move on the map, in a power's colour, while the human looks at it or composes it. Null clears it. */
    void spotlight(SupportRequest move, Power by) {
        boardPanel.setSpotlight(phase == Phase.NEGOTIATION ? move : null, by);
    }

    /** The human dismissed the report on last turn's agreements: back to the tabs. */
    private void dismissReport() {
        rightCards.show(right, TABS);
    }

    /** Brings a tab to the front, and with it the tabs themselves if the turn report is covering them. */
    private void showTabs(java.awt.Component tab) {
        tabs.setSelectedComponent(tab);
        rightCards.show(right, TABS);
    }

    /**
     * Works out the word shown on each power's card under the map: ALLY or PACT for an
     * agreement standing this turn, or a warning for a power that has just broken one.
     */
    private void updateBadges() {
        Map<Power, String> badges = new LinkedHashMap<>();
        Map<Power, Color> colours = new LinkedHashMap<>();
        if (self != null) {
            for (Power breaker : lastBreakers) {
                badges.put(breaker, "BROKE ITS WORD");
                colours.put(breaker, Palette.BAD);
            }
            for (Kind kind : new Kind[] {Kind.NON_AGGRESSION, Kind.ALLIANCE}) {
                for (Agreement agreement : agreements) {
                    if (agreement.getKind() != kind || !agreement.involves(self)) {
                        continue;
                    }
                    Power partner = agreement.partnerOf(self);
                    boolean standing = agreement.getStatus() != Status.BROKEN;
                    badges.put(partner, !standing ? "ALLIANCE BROKEN" : kind == Kind.ALLIANCE ? "ALLY" : "PACT");
                    colours.put(partner, !standing ? Palette.BAD : kind == Kind.ALLIANCE ? ALLY : PACT);
                }
            }
        }
        standing.setRelations(badges, colours, records);
    }

    /** The recap is showing an earlier turn's board. */
    void replay(MapSnapshot earlier) {
        boardPanel.highlight(null);
        boardPanel.draw(earlier);
        updateStanding(earlier);
    }

    // ----- inside the window -----

    private List<Power> others() {
        List<Power> others = new ArrayList<>();
        for (Power power : powers) {
            if (!power.equals(self)) {
                others.add(power);
            }
        }
        return others;
    }

    /** The large button of the banner: on to the next step of the turn. */
    private void nextStep() {
        if (winner != null) {
            return;
        }
        if (phase == Phase.NEGOTIATION) {
            inboxPanel.endNegotiations();
        } else if (phase == Phase.ORDER) {
            orderPanel.submit();
        }
        updateHeader();
    }

    /**
     * Brings the banner up to date: the turn, the step of the turn, what the human should do
     * now, and what the large button does. Units can be dragged on the map exactly while orders
     * can still be submitted.
     */
    private void updateHeader() {
        String turnLine;
        String hint;
        int step;
        String action;
        boolean enabled = false;
        if (winner != null) {
            turnLine = "Turn <b>" + turn + "</b> of " + turnLimit;
            hint = "<b>Game over: " + winner.getName() + " wins.</b> The story of the game is in the Reports tab.";
            step = 3;
            action = "Game over";
        } else if (turn == 0 || phase == null) {
            turnLine = turnLimit + " turns";
            hint = "The game is starting...";
            step = -1;
            action = "Please wait";
        } else if (phase == Phase.NEGOTIATION) {
            turnLine = "Turn <b>" + turn + "</b> of " + turnLimit;
            hint = waitingFor != null ? waitingFor : "<b>Negotiation phase</b> &mdash; make your deals in the "
                + "Negotiation tab, then press End Negotiations.";
            step = 0;
            action = "End Negotiations";
            enabled = inboxPanel.canEnd();
        } else {
            turnLine = "Turn <b>" + turn + "</b> of " + turnLimit;
            hint = waitingFor != null ? waitingFor : "<b>Order phase</b> &mdash; drag each of your units on the map "
                + "to give it an order, then press Submit orders.";
            step = ordersIn ? 2 : 1;
            action = "Submit orders";
            enabled = orderPanel.canSubmit();
        }
        banner.show(self, turnLine, step, hint, action, enabled);
        boardPanel.setOrdering(winner == null && phase == Phase.ORDER && orderPanel.canSubmit());
    }

    private void updateStanding(MapSnapshot board) {
        standing.show(powers, self, board);
    }

    private static void ui(Runnable work) {
        if (SwingUtilities.isEventDispatchThread()) {
            work.run();
        } else {
            SwingUtilities.invokeLater(work);
        }
    }
}
