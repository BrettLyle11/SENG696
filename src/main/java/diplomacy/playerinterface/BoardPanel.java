package diplomacy.playerinterface;

import diplomacy.model.Agreement;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderResult;
import diplomacy.model.OrderType;
import diplomacy.model.Outcome;
import diplomacy.model.Power;
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import diplomacy.model.Territory;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import diplomacy.model.UnitChange;
import diplomacy.nationpower.OrderValidator;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.ToolTipManager;

/**
 * Draws the board as a map (Class 07): every territory is a region in its owner's colour, with
 * a coastline around the land and a ridge wherever two regions touch but cannot be crossed.
 * Supply centres carry a star and units are shown as tokens.
 *
 * <p>In the order phase the human gives orders by dragging: a unit dragged onto a bordering
 * territory moves there or attacks it, and a unit dragged onto another unit supports it. On
 * top of the map the panel shows the orders being planned and what the last turn's orders did.
 *
 * <p>In the negotiation phase a right-click on another power's land opens a menu of what can
 * be proposed to that power. Asking for support from there lights up every territory the
 * power could support the human into; a click on one of them sends the request. The supports
 * agreed for the turn are marked on the map where they will count.
 *
 * <p>When the Game Master publishes a turn the panel plays it back before it shows the new
 * board: supports go out as shields, units slide to where they moved, units that were stopped
 * run into what stopped them and bounce back, and units that lost are knocked off the board.
 * TurnAnimation works out where everything is at each moment; a click on the map skips to the
 * end, and a button on the map plays the turn again.
 */
public class BoardPanel extends JPanel {
    private static final Color SEA = new Color(0xBBDBEB);
    private static final Color SHALLOWS = new Color(0xD9EDF6);
    private static final Color LAND = new Color(0xEFE8D3);
    private static final Color COAST = new Color(0x587A90);
    private static final Color FRONTIER = new Color(70, 62, 50, 135);
    private static final Color RIDGE = new Color(0x6B4F3A);
    private static final Color RIDGE_LIGHT = new Color(0xD2BE9F);
    private static final Color PLANNED = new Color(0x1A56C4);
    private static final Color SPOTLIGHT = new Color(0xC2185B);
    private static final Color FLASH = new Color(0xE65100);

    private static final Stroke THIN = new BasicStroke(1.2f);
    private static final Stroke OUTLINE = new BasicStroke(1.7f);
    private static final Stroke COASTLINE = new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke SHORE = new BasicStroke(11f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke RIDGE_BODY = new BasicStroke(5.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke RIDGE_CREST = new BasicStroke(1.4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f,
        new float[] {3f, 5f}, 0f);
    private static final Stroke MARKED = new BasicStroke(3.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke ARROW = new BasicStroke(2.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke DASHED = new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f,
        new float[] {8f, 6f}, 0f);
    private static final Stroke DOTTED = new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f,
        new float[] {2f, 6f}, 0f);
    private static final int LEGEND_HEIGHT = 26;
    static final String PROPOSE_PACT = "Propose a non-aggression pact";
    static final String PROPOSE_ALLIANCE = "Propose an alliance";
    static final String ASK_FOR_SUPPORT = "Ask for support...";
    /** How far the mouse must travel, in pixels, before a press counts as a drag. */
    private static final int DRAG_THRESHOLD = 6;

    private MapSnapshot map;
    private Map<String, double[]> layout;
    private String layoutOf = "";
    private MapGeometry geometry;
    private String geometryOf = "";

    private Power self;
    private List<Order> planned = new ArrayList<>();
    private TurnResult results;
    private String selected;
    private Consumer<String> clickListener;

    // Giving orders by dragging.
    private boolean ordering;
    private Consumer<Order> orderListener;
    private String dragFrom;
    private Point pressedAt;
    private Point dragAt;
    private boolean dragging;

    // Negotiating on the map.
    private boolean negotiating;
    private int turn;
    private ProposalListener proposalListener;
    /** While the human picks where a power should support it: that power, and what can be asked for, by territory. */
    private Power pickFrom;
    private final Map<String, List<SupportRequest>> pickOptions = new LinkedHashMap<>();
    /** A move shown on the map because the human is looking at it in the inbox or composing it. */
    private SupportRequest spotlight;
    private Color spotlightColour = SPOTLIGHT;
    /** The supports agreed for this turn that the human is a party to. */
    private List<Agreement> promises = new ArrayList<>();
    private JPopupMenu lastMenu;

    // Playing back a turn.
    /** The last turn that was played back, kept so that it can be played again. */
    private TurnAnimation lastPlay;
    /** The turn being played back now, or null when the map shows the board as it is. */
    private TurnAnimation playing;
    private long playingSince;
    /** A moment of the playback that is held still, in seconds, for pictures and tests. Negative while the clock runs. */
    private double heldAt = -1;
    /** The moment of the playback the current repaint shows, in seconds. */
    private double frame;
    private final Timer clock = new Timer(15, event -> tick());

    /** What the map tells the window when the human makes a proposal on it. */
    interface ProposalListener {
        /** The human wants to propose this to a power. support is null except for a support request. */
        void propose(Power to, Kind kind, SupportRequest support);

        /** The human wants to write to a power in the compose form. */
        void write(Power to);
    }

    public BoardPanel() {
        setBackground(SEA);
        setPreferredSize(new Dimension(880, 580));
        ToolTipManager.sharedInstance().registerComponent(this);
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                press(e);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                drag(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                release(e);
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                if (pickFrom != null) {
                    return;
                }
                String id = territoryAt(e.getX(), e.getY());
                boolean grabbable = ordering && id != null && isOwnUnit(id);
                boolean button = overReplay(e.getPoint());
                setCursor(Cursor.getPredefinedCursor(grabbable || button ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        // Escape gives up picking a place to be supported in.
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "stop-picking");
        getActionMap().put("stop-picking", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                stopPicking();
            }
        });
    }

    // ----- what the window tells the panel -----

    /** Shows a board. */
    public void draw(MapSnapshot map) {
        if (playing != null && (map == null || map.getTurn() != playing.after.getTurn())) {
            // The playback leads up to one board; it has no business on another.
            stopPlaying();
        }
        this.map = map;
        if (map != null) {
            // The layout depends only on the borders, so it is worked out once per game.
            String key = key(map);
            if (!key.equals(layoutOf)) {
                layout = BoardLayout.compute(map);
                layoutOf = key;
                geometryOf = "";
            }
        }
        repaint();
    }

    /** Shows what each order of the last turn did, drawn over the board. Pass null to clear. */
    public void highlight(TurnResult results) {
        this.results = results;
        repaint();
    }

    /** The human's power: its units can be dragged and stand out from the others. */
    void setSelf(Power self) {
        this.self = self;
    }

    /** The orders being planned in the order panel, drawn as dashed arrows. */
    void setPlanned(List<Order> orders) {
        this.planned = orders == null ? new ArrayList<>() : new ArrayList<>(orders);
        repaint();
    }

    /** Marks one territory as selected, or none if null. */
    void setSelected(String territoryId) {
        this.selected = territoryId;
        repaint();
    }

    /** Who to tell when a territory is clicked. */
    void onClick(Consumer<String> listener) {
        this.clickListener = listener;
    }

    /** Who to tell when the human gives a unit an order by dragging it. */
    void onOrder(Consumer<Order> listener) {
        this.orderListener = listener;
    }

    /** Turns dragging on for the order phase and off again once the orders are in. */
    void setOrdering(boolean ordering) {
        this.ordering = ordering;
        if (ordering) {
            // Units are dragged on the board as it is, not on a film of how it came about.
            stopPlaying();
        }
        if (!ordering) {
            dragFrom = null;
            dragging = false;
            setCursor(Cursor.getDefaultCursor());
        }
        repaint();
    }

    /** Who to tell when the human makes a proposal on the map. */
    void onProposal(ProposalListener listener) {
        this.proposalListener = listener;
    }

    /** Turns proposing on the map on for a negotiation phase and off again when it ends. */
    void setNegotiating(boolean negotiating, int turn) {
        this.negotiating = negotiating;
        this.turn = turn;
        if (!negotiating) {
            stopPicking();
        }
        repaint();
    }

    /** The supports agreed for this turn that the human is a party to, marked on the map where they will count. */
    void setPromises(List<Agreement> agreements) {
        promises = new ArrayList<>();
        if (agreements != null) {
            for (Agreement agreement : agreements) {
                if (agreement.getKind() == Kind.SUPPORT && agreement.getSupport() != null
                        && agreement.getStatus() != Status.BROKEN) {
                    promises.add(agreement);
                }
            }
        }
        repaint();
    }

    /** Shows a move on the map, in a power's colour, while the human looks at it or composes it. Null clears it. */
    void setSpotlight(SupportRequest move, Power by) {
        spotlight = move;
        spotlightColour = by == null ? SPOTLIGHT : Palette.of(by).darker();
        repaint();
    }

    /** True while the human is choosing where a power should support it. */
    boolean isPicking() {
        return pickFrom != null;
    }

    /** The territories that are lit up for the human to choose from, with what a click on each would ask for. */
    Map<String, List<SupportRequest>> pickOptions() {
        return pickOptions;
    }

    /** Forgets the board, for a new game. */
    void clear() {
        map = null;
        results = null;
        planned = new ArrayList<>();
        promises = new ArrayList<>();
        spotlight = null;
        pickFrom = null;
        pickOptions.clear();
        negotiating = false;
        selected = null;
        layoutOf = "";
        geometryOf = "";
        dragFrom = null;
        dragging = false;
        stopPlaying();
        lastPlay = null;
        repaint();
    }

    // ----- playing back a turn -----

    /**
     * Plays back a turn that the Game Master has published: how the board the orders were given
     * on became the board that is shown now. Nothing moves on a panel that is not on the
     * screen, but the turn is kept all the same and can be played with replay().
     *
     * @param before the board the orders were given on
     * @param after the board the turn led to, which is the one being shown
     * @param results what became of every order, and the units added and removed
     */
    void play(MapSnapshot before, MapSnapshot after, TurnResult results) {
        stopPlaying();
        lastPlay = null;
        if (before != null && after != null && results != null) {
            TurnAnimation film = TurnAnimation.of(before, after, results);
            lastPlay = film.isEmpty() ? null : film;
        }
        if (lastPlay != null && isShowing()) {
            replay();
        }
        repaint();
    }

    /** Plays the last turn back again from the start. */
    void replay() {
        if (lastPlay == null) {
            return;
        }
        stopPicking();
        playing = lastPlay;
        heldAt = -1;
        playingSince = System.nanoTime();
        clock.start();
        repaint();
    }

    /** Shows one moment of the last turn's playback and stays on it, so that it can be looked at. */
    void freezeAt(double seconds) {
        clock.stop();
        playing = lastPlay;
        heldAt = playing == null ? -1 : Math.max(0, seconds);
        repaint();
    }

    /** True while a turn is being played back. */
    boolean isPlaying() {
        return playing != null;
    }

    /** The last turn that was played back, or null if there is none to play again. */
    TurnAnimation lastPlay() {
        return lastPlay;
    }

    /** Goes straight to the end of the playback: the board as it is now. */
    void stopPlaying() {
        clock.stop();
        heldAt = -1;
        if (playing != null) {
            playing = null;
            repaint();
        }
    }

    private void tick() {
        if (playing == null || moment() >= playing.length()) {
            stopPlaying();
        }
        repaint();
    }

    /** How far into the playback the map is, in seconds. */
    private double moment() {
        return heldAt >= 0 ? heldAt : (System.nanoTime() - playingSince) / 1e9;
    }

    /**
     * The last turn can be played again while the map still shows the board it led to and the
     * human is not in the middle of something else on the map.
     */
    private boolean canReplay() {
        return lastPlay != null && playing == null && map != null && map.getTurn() == lastPlay.after.getTurn()
            && !ordering && pickFrom == null;
    }

    private String replayLabel() {
        return "Replay turn " + lastPlay.after.getTurn();
    }

    /** Where the button that plays the last turn again is drawn, in the top right corner. Null when there is none. */
    Rectangle replayButton() {
        if (!canReplay() || getWidth() <= 0) {
            return null;
        }
        int width = getFontMetrics(getFont().deriveFont(Font.BOLD, 12.5f)).stringWidth(replayLabel()) + 42;
        return new Rectangle(getWidth() - width - 10, 8, width, 28);
    }

    private boolean overReplay(Point at) {
        Rectangle button = replayButton();
        return button != null && button.contains(at);
    }

    // ----- where things are -----

    /** Where a territory's unit is drawn, in the panel's coordinates. Null before the first board. */
    Point centreOf(String territoryId) {
        if (map == null || layout == null || getWidth() <= 0) {
            return null;
        }
        double[] at = anchor(territoryId);
        return at == null ? null : new Point((int) Math.round(at[0]), (int) Math.round(at[1]));
    }

    /** How many pairs of bordering territories do not touch on the drawing and are joined by a crossing instead. */
    int crossings() {
        return map == null || layout == null || getWidth() <= 0 ? 0 : geometry().crossings.size();
    }

    private static String key(MapSnapshot map) {
        StringBuilder key = new StringBuilder();
        for (Territory t : map.getTerritories()) {
            key.append(t.getId()).append(t.getNeighbours());
        }
        return key.toString();
    }

    // ----- geometry -----

    /** The map for the panel's current size. It is rebuilt only when the size or the game changes. */
    private MapGeometry geometry() {
        String key = layoutOf + "@" + getWidth() + "x" + getHeight();
        if (geometry == null || !key.equals(geometryOf)) {
            geometry = MapGeometry.build(map, layout, 0, 0, getWidth(), Math.max(60, getHeight() - LEGEND_HEIGHT));
            geometryOf = key;
        }
        return geometry;
    }

    private double tokenRadius() {
        return Math.max(10, Math.min(17, geometry().spacing * 0.17));
    }

    /** The middle of a territory's unit token. Supply centres leave room for their star above it. */
    private double[] anchor(String territoryId) {
        MapGeometry.Region region = geometry().regions.get(territoryId);
        if (region == null) {
            return null;
        }
        Territory t = map.territory(territoryId);
        double drop = t != null && t.getIsSupplyCentre() ? tokenRadius() * 0.35 : 0;
        return new double[] {region.x, region.y + drop};
    }

    private String territoryAt(int x, int y) {
        if (map == null || layout == null || getWidth() <= 0) {
            return null;
        }
        return geometry().regionAt(x, y);
    }

    private boolean isOwnUnit(String territoryId) {
        Unit unit = map.unitAt(territoryId);
        return unit != null && self != null && unit.getPower().equals(self);
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        if (overReplay(e.getPoint())) {
            return "Watch what last turn's orders did again";
        }
        String id = territoryAt(e.getX(), e.getY());
        if (id == null || dragging) {
            return null;
        }
        Territory t = map.territory(id);
        Power owner = map.ownerOf(id);
        Unit unit = map.unitAt(id);
        List<String> closed = new ArrayList<>();
        for (MapGeometry.Border border : geometry().borders) {
            if (border.b != null && !border.passable && (border.a.equals(id) || border.b.equals(id))) {
                closed.add(Describe.territory(map, border.a.equals(id) ? border.b : border.a));
            }
        }
        StringBuilder extra = new StringBuilder();
        if (pickFrom != null && pickOptions.containsKey(id)) {
            for (SupportRequest option : pickOptions.get(id)) {
                extra.append("<br><b>Click:</b> ask ").append(pickFrom.getName()).append(" to support ")
                    .append(Describe.html(Describe.support(map, option)));
            }
        }
        for (Agreement promise : promises) {
            SupportRequest support = promise.getSupport();
            String where = support.isHold() ? support.getMoverTerritoryId() : support.getTargetTerritoryId();
            if (where.equals(id)) {
                extra.append("<br><b>Promised:</b> ").append(Describe.html(promise.getTo().getName())).append(" supports ")
                    .append(Describe.html(Describe.support(map, support)));
            }
        }
        if (negotiating && pickFrom == null && owner != null && !owner.equals(self)) {
            extra.append("<br><i>Right-click to make ").append(Describe.html(owner.getName())).append(" a proposal</i>");
        }
        return "<html><b>" + t.getName() + "</b>" + (t.getIsSupplyCentre() ? " &mdash; supply centre" : "")
            + "<br>Controlled by: " + (owner == null ? "nobody" : owner.getName())
            + "<br>Unit: " + (unit == null ? "none" : unit.getPower().getName())
            + (closed.isEmpty() ? "" : "<br>No crossing to: " + String.join(", ", closed)) + extra + "</html>";
    }

    // ----- giving orders by dragging -----

    private void press(MouseEvent e) {
        if (playing != null) {
            // A click during the playback skips to the end of it and does nothing else.
            stopPlaying();
            return;
        }
        if (SwingUtilities.isLeftMouseButton(e) && overReplay(e.getPoint())) {
            replay();
            return;
        }
        String id = territoryAt(e.getX(), e.getY());
        if (pickFrom != null) {
            pick(id, e);
            return;
        }
        if (negotiating && SwingUtilities.isRightMouseButton(e)) {
            if (id != null) {
                offerProposals(id, e);
            }
            return;
        }
        if (id == null) {
            return;
        }
        if (clickListener != null) {
            clickListener.accept(id);
        }
        if (ordering && SwingUtilities.isLeftMouseButton(e) && isOwnUnit(id)) {
            dragFrom = id;
            pressedAt = e.getPoint();
            dragAt = e.getPoint();
            dragging = false;
        }
    }

    private void drag(MouseEvent e) {
        if (dragFrom == null) {
            return;
        }
        dragAt = e.getPoint();
        if (!dragging && pressedAt.distance(dragAt) >= DRAG_THRESHOLD) {
            dragging = true;
        }
        repaint();
    }

    private void release(MouseEvent e) {
        if (dragFrom == null) {
            return;
        }
        String from = dragFrom;
        boolean dropped = dragging;
        dragFrom = null;
        dragging = false;
        repaint();
        if (dropped) {
            drop(from, territoryAt(e.getX(), e.getY()), e);
        }
    }

    /** A unit was dragged from one territory and let go over another: work out the order that means. */
    private void drop(String from, String to, MouseEvent e) {
        if (to == null || orderListener == null) {
            return;
        }
        if (to.equals(from)) {
            orderListener.accept(Order.hold(from));
            return;
        }
        Unit there = map.unitAt(to);
        boolean borders = map.adjacent(from, to);
        if (there == null) {
            if (borders) {
                orderListener.accept(Order.move(from, to));
            }
            return;
        }
        boolean foreign = !there.getPower().equals(self);
        Order owed = owedSupport(from, to);
        if (owed != null && !e.isShiftDown()) {
            // The human promised to support this unit: dropping a unit on it gives that support.
            orderListener.accept(owed);
            return;
        }
        if (foreign && borders && !e.isShiftDown()) {
            // Dropping a unit on a foreign unit next to it is an attack.
            orderListener.accept(Order.move(from, to));
            return;
        }
        List<Order> supports = supportOptions(from, to);
        Order plannedMove = plannedOrderOf(to);
        if (!foreign && plannedMove != null && plannedMove.getType() == OrderType.MOVE) {
            // The unit dropped on is already set to move: support that move if this unit can.
            for (Order support : supports) {
                if (plannedMove.getTargetTerritoryId().equals(support.getTargetTerritoryId())) {
                    orderListener.accept(support);
                    return;
                }
            }
        }
        List<Order> choices = new ArrayList<>(supports);
        if (borders) {
            choices.add(Order.move(from, to));
        }
        if (choices.size() == 1) {
            orderListener.accept(choices.get(0));
        } else if (!choices.isEmpty()) {
            choose(choices, to, foreign, e);
        }
    }

    /** The supports a unit could give the unit standing in another territory, holding first. */
    private List<Order> supportOptions(String from, String to) {
        List<Order> options = new ArrayList<>();
        if (map.unitAt(to) == null || to.equals(from)) {
            return options;
        }
        if (map.adjacent(from, to)) {
            options.add(Order.supportHold(from, to));
        }
        for (String target : map.neighbours(to)) {
            if (OrderValidator.canSupportMove(map, from, to, target)) {
                options.add(Order.supportMove(from, to, target));
            }
        }
        return options;
    }

    /**
     * The support the human promised the unit standing in a territory, as an order for the unit
     * in another, if that unit is able to give it. Otherwise null.
     */
    private Order owedSupport(String from, String to) {
        for (Agreement promise : promises) {
            SupportRequest support = promise.getSupport();
            if (!promise.getTo().equals(self) || !support.getMoverTerritoryId().equals(to)) {
                continue;
            }
            if (support.isHold() && map.adjacent(from, to)) {
                return Order.supportHold(from, to);
            }
            if (!support.isHold() && OrderValidator.canSupportMove(map, from, to, support.getTargetTerritoryId())) {
                return Order.supportMove(from, to, support.getTargetTerritoryId());
            }
        }
        return null;
    }

    // ----- proposing on the map -----

    /** A right-click on another power's land in the negotiation phase: what would the human like to propose to it? */
    private void offerProposals(String id, MouseEvent e) {
        Power rival = Describe.holder(map, id);
        if (rival == null || rival.equals(self) || proposalListener == null) {
            return;
        }
        lastMenu = proposalMenu(rival);
        lastMenu.show(this, e.getX(), e.getY());
    }

    /** The menu of what the human can propose to a power: a pact, an alliance, a request for support, or a message. */
    JPopupMenu proposalMenu(final Power rival) {
        JPopupMenu menu = new JPopupMenu();
        JLabel title = new JLabel("<html>" + Describe.powerHtml(rival) + "</html>");
        title.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 10, 4, 10));
        menu.add(title);
        menu.addSeparator();
        JMenuItem pact = new JMenuItem(PROPOSE_PACT);
        pact.addActionListener(event -> proposalListener.propose(rival, Kind.NON_AGGRESSION, null));
        menu.add(pact);
        JMenuItem alliance = new JMenuItem(PROPOSE_ALLIANCE);
        alliance.addActionListener(event -> proposalListener.propose(rival, Kind.ALLIANCE, null));
        menu.add(alliance);
        final Map<String, List<SupportRequest>> options = supportsToAskOf(rival);
        JMenuItem support = new JMenuItem(options.isEmpty()
            ? "Ask for support (none of its units borders a place you could use it)" : ASK_FOR_SUPPORT);
        support.setEnabled(!options.isEmpty());
        support.addActionListener(event -> startPicking(rival, options));
        menu.add(support);
        menu.addSeparator();
        JMenuItem write = new JMenuItem("Tell " + rival.getName() + " something...");
        write.addActionListener(event -> proposalListener.write(rival));
        menu.add(write);
        return menu;
    }

    /**
     * Everything the human could ask a power to support, by the territory the support would go
     * into: each of the human's units holding, if the power has a unit bordering it, and each
     * move one of them could make into a territory the power has a unit bordering. A power is
     * not asked to support a move into its own land.
     */
    Map<String, List<SupportRequest>> supportsToAskOf(Power rival) {
        Map<String, List<SupportRequest>> options = new LinkedHashMap<>();
        if (map == null || self == null) {
            return options;
        }
        for (Unit mine : map.unitsOf(self)) {
            String at = mine.getTerritoryId();
            for (Unit helper : map.unitsOf(rival)) {
                if (map.adjacent(helper.getTerritoryId(), at)) {
                    options.computeIfAbsent(at, k -> new ArrayList<>()).add(new SupportRequest(at, at, turn));
                    break;
                }
            }
            for (String target : map.neighbours(at)) {
                if (rival.equals(Describe.holder(map, target)) || rival.equals(map.ownerOf(target))) {
                    continue;
                }
                for (Unit helper : map.unitsOf(rival)) {
                    if (OrderValidator.canSupportMove(map, helper.getTerritoryId(), at, target)) {
                        options.computeIfAbsent(target, k -> new ArrayList<>()).add(new SupportRequest(at, target, turn));
                        break;
                    }
                }
            }
        }
        return options;
    }

    /** Lights up every territory a power could support the human into, and waits for a click on one. */
    void startPicking(Power rival, Map<String, List<SupportRequest>> options) {
        pickFrom = rival;
        pickOptions.clear();
        pickOptions.putAll(options);
        setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        repaint();
    }

    private void stopPicking() {
        if (pickFrom != null) {
            pickFrom = null;
            pickOptions.clear();
            setCursor(Cursor.getDefaultCursor());
            repaint();
        }
    }

    /** A click while picking: on a lit territory it asks for the support there; anywhere else it gives up. */
    private void pick(String id, MouseEvent e) {
        final Power rival = pickFrom;
        List<SupportRequest> options = id == null || !SwingUtilities.isLeftMouseButton(e) ? null : pickOptions.get(id);
        if (options == null || options.isEmpty()) {
            stopPicking();
            return;
        }
        if (options.size() == 1) {
            SupportRequest only = options.get(0);
            stopPicking();
            proposalListener.propose(rival, Kind.SUPPORT, only);
            return;
        }
        // More than one of the human's units could be the one supported there.
        JPopupMenu menu = new JPopupMenu();
        for (final SupportRequest option : new ArrayList<>(options)) {
            JMenuItem item = new JMenuItem("Support for " + Describe.support(map, option));
            item.addActionListener(event -> {
                stopPicking();
                proposalListener.propose(rival, Kind.SUPPORT, option);
            });
            menu.add(item);
        }
        lastMenu = menu;
        menu.show(this, e.getX(), e.getY());
    }

    /** The menu last opened on the map, so a test can press its entries. */
    JPopupMenu lastMenu() {
        return lastMenu;
    }

    private Order plannedOrderOf(String territoryId) {
        for (Order order : planned) {
            if (order.getUnitTerritoryId().equals(territoryId)) {
                return order;
            }
        }
        return null;
    }

    /** Lets the human pick between the orders a drop could mean. */
    private void choose(List<Order> choices, String to, boolean foreign, MouseEvent e) {
        JPopupMenu menu = new JPopupMenu();
        String name = Describe.territory(map, to);
        for (final Order choice : choices) {
            String label;
            if (choice.getType() == OrderType.MOVE) {
                label = foreign ? "Attack " + name : "Move to " + name + " (if your unit there leaves)";
            } else if (choice.supportsHold()) {
                label = "Support the unit in " + name + " holding";
            } else {
                label = "Support its move to " + Describe.territory(map, choice.getTargetTerritoryId());
            }
            JMenuItem item = new JMenuItem(label);
            item.addActionListener(event -> orderListener.accept(choice));
            menu.add(item);
        }
        menu.show(this, e.getX(), e.getY());
    }

    // ----- painting -----

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        if (map == null || layout == null || getWidth() <= 0) {
            g.setColor(Palette.MUTED);
            g.drawString("The map appears here when a game starts.", 24, 36);
            g.dispose();
            return;
        }
        MapGeometry geo = geometry();
        double token = tokenRadius();
        frame = playing == null ? 0 : moment();
        paintLand(g, geo);
        paintBorders(g, geo);
        paintMarks(g, geo);
        paintTerritories(g, geo, token);
        if (playing != null) {
            // The film of last turn is shown on its own, without this turn's promises and plans over it.
            paintPlayback(g, token);
        } else {
            paintUnits(g, token);
            if (results != null) {
                paintResults(g, token);
            }
            paintPromises(g, token);
            paintPlanned(g, token);
            if (spotlight != null) {
                paintSpotlight(g, geo, token);
            }
        }
        if (dragging && dragFrom != null) {
            paintDrag(g, token);
        }
        if (pickFrom != null) {
            paintPickBanner(g);
        }
        Rectangle button = replayButton();
        if (button != null) {
            paintReplay(g, button);
        }
        paintLegend(g);
        g.dispose();
    }

    private void paintLand(Graphics2D g, MapGeometry geo) {
        // A pale band of shallow water follows the coast.
        g.setColor(SHALLOWS);
        g.setStroke(SHORE);
        for (MapGeometry.Border border : geo.borders) {
            if (border.b == null) {
                g.draw(border.line);
            }
        }
        for (MapGeometry.Region region : geo.regions.values()) {
            g.setColor(landColour(region.id));
            g.fill(region.outline);
        }
    }

    /**
     * The colour of a territory's land: a pale version of its owner's. While a turn is played
     * back, land that changed hands goes from the old owner's colour to the new owner's.
     */
    private Color landColour(String id) {
        if (playing == null) {
            return land(map.ownerOf(id));
        }
        Color was = land(playing.before.ownerOf(id));
        Color now = land(playing.after.ownerOf(id));
        return was.equals(now) ? now : Palette.mix(was, now, playing.landShift(frame));
    }

    private static Color land(Power owner) {
        return owner == null ? LAND : Palette.mix(Palette.of(owner), Color.WHITE, 0.55);
    }

    /** Who a territory is shown as belonging to: during a playback, the old owner until the land has changed colour. */
    private Power shownOwner(String id) {
        if (playing == null) {
            return map.ownerOf(id);
        }
        return playing.landShift(frame) < 0.5 ? playing.before.ownerOf(id) : playing.after.ownerOf(id);
    }

    private void paintBorders(Graphics2D g, MapGeometry geo) {
        for (MapGeometry.Border border : geo.borders) {
            if (border.b == null) {
                g.setColor(COAST);
                g.setStroke(COASTLINE);
                g.draw(border.line);
            } else if (border.passable) {
                g.setColor(FRONTIER);
                g.setStroke(THIN);
                g.draw(border.line);
            }
        }
        // Ridges go on top: a border that cannot be crossed has to be impossible to miss.
        for (MapGeometry.Border border : geo.borders) {
            if (border.b != null && !border.passable) {
                g.setColor(RIDGE);
                g.setStroke(RIDGE_BODY);
                g.draw(border.line);
                g.setColor(RIDGE_LIGHT);
                g.setStroke(RIDGE_CREST);
                g.draw(border.line);
            }
        }
        // Bordering territories that do not touch on the drawing are joined by a marked crossing.
        for (String[] crossing : geo.crossings) {
            double[] a = anchor(crossing[0]);
            double[] b = anchor(crossing[1]);
            if (a != null && b != null) {
                g.setColor(Color.WHITE);
                g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Double(a[0], a[1], b[0], b[1]));
                g.setColor(FRONTIER);
                g.setStroke(DASHED);
                g.draw(new Line2D.Double(a[0], a[1], b[0], b[1]));
            }
        }
    }

    /** The selection, and while a unit is being dragged, the places it could be dropped. */
    private void paintMarks(Graphics2D g, MapGeometry geo) {
        if (dragging && dragFrom != null) {
            Set<String> reachable = new LinkedHashSet<>(map.neighbours(dragFrom));
            String over = dragAt == null ? null : territoryAt(dragAt.x, dragAt.y);
            for (MapGeometry.Region region : geo.regions.values()) {
                if (region.id.equals(dragFrom)) {
                    continue;
                }
                boolean canSupport = !supportOptions(dragFrom, region.id).isEmpty();
                boolean occupied = map.unitAt(region.id) != null;
                // Green: the unit can move there or attack it. Blue: it can support the unit there.
                boolean moveTarget = reachable.contains(region.id) && (!occupied || !isOwnUnit(region.id));
                if (!moveTarget && !canSupport) {
                    continue;
                }
                Color colour = moveTarget ? Palette.GOOD : PLANNED;
                g.setColor(new Color(colour.getRed(), colour.getGreen(), colour.getBlue(),
                    region.id.equals(over) ? 110 : 45));
                g.fill(region.outline);
                g.setColor(colour);
                g.setStroke(MARKED);
                g.draw(region.outline);
            }
        }
        if (pickFrom != null) {
            // The places a power could support the human into, in that power's colour.
            Color colour = Palette.of(pickFrom);
            for (String id : pickOptions.keySet()) {
                MapGeometry.Region region = geo.regions.get(id);
                if (region != null) {
                    g.setColor(new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), 95));
                    g.fill(region.outline);
                    g.setColor(colour.darker());
                    g.setStroke(MARKED);
                    g.draw(region.outline);
                }
            }
        }
        MapGeometry.Region chosen = selected == null ? null : geo.regions.get(selected);
        if (chosen != null) {
            g.setColor(Palette.SELECTION);
            g.setStroke(MARKED);
            g.draw(chosen.outline);
        }
    }

    private void paintTerritories(Graphics2D g, MapGeometry geo, double token) {
        Font label = getFont().deriveFont(Font.PLAIN, (float) Math.max(10.5, token * 0.72));
        g.setFont(label);
        FontMetrics metrics = g.getFontMetrics();
        for (Territory t : map.getTerritories()) {
            MapGeometry.Region region = geo.regions.get(t.getId());
            double[] at = anchor(t.getId());
            if (region == null || at == null) {
                continue;
            }
            if (t.getIsSupplyCentre()) {
                Power owner = shownOwner(t.getId());
                Path2D star = star(region.x, at[1] - token * 1.55, token * 0.62);
                g.setColor(owner == null ? Color.WHITE : Palette.of(owner).darker());
                g.fill(star);
                g.setColor(owner == null ? Palette.INK : Color.WHITE);
                g.setStroke(THIN);
                g.draw(star);
            }
            String name = t.getName();
            float x = (float) (region.x - metrics.stringWidth(name) / 2.0);
            float y = (float) (at[1] + token + metrics.getAscent() + 2);
            haloText(g, name, x, y);
        }
    }

    private void paintUnits(Graphics2D g, double token) {
        Font initial = getFont().deriveFont(Font.BOLD, (float) (token * 1.05));
        for (Unit unit : map.getUnits()) {
            if (dragging && unit.getTerritoryId().equals(dragFrom)) {
                continue;
            }
            double[] at = anchor(unit.getTerritoryId());
            if (at != null) {
                paintToken(g, unit.getPower(), at[0], at[1], token, initial, 255);
            }
        }
    }

    /**
     * One moment of a turn being played back: every unit where the turn has taken it so far,
     * the shields of the supports, and a flash wherever units have just clashed.
     */
    private void paintPlayback(Graphics2D g, double token) {
        Function<String, double[]> places = this::anchor;
        double mustering = playing.muster(frame);
        // Units on their way off the board are drawn first, so that the unit taking their place
        // is drawn over them, and units on the move are drawn over those standing still.
        for (int layer = 0; layer < 3; layer++) {
            for (TurnAnimation.Piece piece : playing.pieces) {
                int its = piece.destroyed || piece.disbanded ? 0 : piece.to == null ? 1 : 2;
                TurnAnimation.Pose pose = its == layer ? playing.pose(piece, frame, places, token) : null;
                if (pose == null) {
                    continue;
                }
                if ((piece.recruited || piece.disbanded) && mustering > 0 && mustering < 1) {
                    // A ring opens round a unit that joins and closes on one that leaves.
                    double radius = token * (piece.recruited ? 1 + 1.3 * mustering : 2.3 - 1.3 * mustering);
                    g.setColor(see(piece.recruited ? Palette.GOOD : Palette.BAD, 1 - mustering));
                    g.setStroke(MARKED);
                    g.draw(new Ellipse2D.Double(pose.x - radius, pose.y - radius, 2 * radius, 2 * radius));
                }
                double radius = token * pose.scale;
                paintToken(g, piece.power, pose.x, pose.y, radius,
                    getFont().deriveFont(Font.BOLD, (float) Math.max(1, radius * 1.05)),
                    (int) Math.round(255 * Math.max(0, Math.min(1, pose.alpha))));
            }
        }
        for (TurnAnimation.Shield shield : playing.shields) {
            TurnAnimation.Pose pose = playing.pose(shield, frame, places, token);
            if (pose != null) {
                Color colour = Palette.of(shield.bearer.power);
                paintShield(g, pose.broken ? Palette.mix(colour, Palette.MUTED, 0.7) : Palette.mix(colour, Color.BLACK, 0.15),
                    pose.x, pose.y, token * 0.72 * pose.scale, pose.alpha, pose.broken);
            }
        }
        for (double[] flash : playing.flashes(frame, places, token)) {
            paintFlash(g, flash[0], flash[1], flash[2], token);
        }
    }

    /**
     * A support is drawn as a shield: with a plus on it, for the strength it adds, or cracked
     * from top to bottom if it added none.
     *
     * @param size half the height of the shield
     * @param opacity from 0, invisible, to 1, solid
     */
    private static void paintShield(Graphics2D g, Color colour, double x, double y, double size, double opacity,
                                    boolean broken) {
        if (size < 0.5 || opacity <= 0) {
            return;
        }
        Path2D outline = shield(x, y, size);
        g.setColor(see(Color.BLACK, 0.22 * opacity));
        g.fill(shield(x + 1.2, y + 1.8, size));
        g.setColor(see(colour, opacity));
        g.fill(outline);
        g.setStroke(new BasicStroke((float) Math.max(1.1, size * 0.17), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(see(Color.WHITE, opacity));
        g.draw(outline);
        if (broken) {
            Path2D crack = new Path2D.Double();
            crack.moveTo(x - size * 0.12, y - size);
            crack.lineTo(x + size * 0.22, y - size * 0.4);
            crack.lineTo(x - size * 0.24, y + size * 0.05);
            crack.lineTo(x + size * 0.1, y + size * 0.55);
            crack.lineTo(x, y + size);
            g.setColor(see(Palette.INK, opacity));
            g.draw(crack);
        } else {
            double middle = y - size * 0.14;
            double arm = size * 0.42;
            g.draw(new Line2D.Double(x - arm, middle, x + arm, middle));
            g.draw(new Line2D.Double(x, middle - arm, x, middle + arm));
        }
    }

    /** The outline of a shield round a point: flat across the top and drawn in to a point at the bottom. */
    private static Path2D shield(double x, double y, double size) {
        double half = size * 0.84;
        Path2D shield = new Path2D.Double();
        shield.moveTo(x - half, y - size);
        shield.lineTo(x + half, y - size);
        shield.lineTo(x + half, y - size * 0.1);
        shield.curveTo(x + half, y + size * 0.5, x + half * 0.5, y + size * 0.82, x, y + size);
        shield.curveTo(x - half * 0.5, y + size * 0.82, x - half, y + size * 0.5, x - half, y - size * 0.1);
        shield.closePath();
        return shield;
    }

    /**
     * The flash where units clash: a ring of short rays that spreads and fades.
     *
     * @param age how far through its flash it is, from 0 to 1
     */
    private static void paintFlash(Graphics2D g, double x, double y, double age, double token) {
        double inner = token * (0.3 + 0.55 * age);
        double outer = token * (0.7 + 0.95 * age);
        for (int pass = 0; pass < 2; pass++) {
            // White underneath, so that the rays show on any colour of land.
            g.setStroke(new BasicStroke(pass == 0 ? 4.4f : 2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(see(pass == 0 ? Color.WHITE : FLASH, 1 - age));
            for (int ray = 0; ray < 8; ray++) {
                double angle = Math.PI / 8 + ray * Math.PI / 4;
                g.draw(new Line2D.Double(x + Math.cos(angle) * inner, y + Math.sin(angle) * inner,
                    x + Math.cos(angle) * outer, y + Math.sin(angle) * outer));
            }
        }
    }

    /** A colour made see-through: opacity runs from 0, invisible, to 1, solid. */
    private static Color see(Color colour, double opacity) {
        return new Color(colour.getRed(), colour.getGreen(), colour.getBlue(),
            (int) Math.round(255 * Math.max(0, Math.min(1, opacity))));
    }

    /** The button in the corner of the map that plays the last turn again. */
    private void paintReplay(Graphics2D g, Rectangle at) {
        g.setColor(new Color(30, 32, 35, 220));
        g.fill(new RoundRectangle2D.Double(at.x, at.y, at.width, at.height, 14, 14));
        g.setColor(Color.WHITE);
        double middle = at.y + at.height / 2.0;
        Path2D arrow = new Path2D.Double();
        arrow.moveTo(at.x + 14, middle - 6);
        arrow.lineTo(at.x + 24, middle);
        arrow.lineTo(at.x + 14, middle + 6);
        arrow.closePath();
        g.fill(arrow);
        g.setFont(getFont().deriveFont(Font.BOLD, 12.5f));
        FontMetrics metrics = g.getFontMetrics();
        g.drawString(replayLabel(), at.x + 31, (float) (middle + (metrics.getAscent() - metrics.getDescent()) / 2.0));
    }

    private void paintToken(Graphics2D g, Power power, double x, double y, double token, Font initial, int alpha) {
        boolean own = power.equals(self);
        Color colour = Palette.of(power);
        g.setColor(new Color(0, 0, 0, alpha / 5));
        g.fill(new Ellipse2D.Double(x - token + 1.5, y - token + 2.5, 2 * token, 2 * token));
        g.setColor(new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), alpha));
        Ellipse2D disc = new Ellipse2D.Double(x - token, y - token, 2 * token, 2 * token);
        g.fill(disc);
        g.setStroke(own ? new BasicStroke(2.6f) : OUTLINE);
        g.setColor(new Color(255, 255, 255, alpha));
        g.draw(disc);
        if (own) {
            // The human's own units get a second, dark ring so they can be told apart at a glance.
            g.setStroke(THIN);
            g.setColor(new Color(40, 40, 40, alpha));
            g.draw(new Ellipse2D.Double(x - token - 2, y - token - 2, 2 * token + 4, 2 * token + 4));
        }
        g.setFont(initial);
        FontMetrics metrics = g.getFontMetrics();
        String letter = power.getName().substring(0, 1);
        g.setColor(new Color(255, 255, 255, alpha));
        g.drawString(letter, (float) (x - metrics.stringWidth(letter) / 2.0),
            (float) (y + (metrics.getAscent() - metrics.getDescent()) / 2.0));
    }

    /** What last turn's orders did: green for a move that went through, red for one that bounced or a unit destroyed. */
    private void paintResults(Graphics2D g, double token) {
        for (OrderResult result : results.getResults()) {
            Order order = result.getOrder();
            double[] from = anchor(order.getUnitTerritoryId());
            if (from == null) {
                continue;
            }
            if (order.getType() == OrderType.MOVE) {
                double[] to = anchor(order.getTargetTerritoryId());
                if (to == null) {
                    continue;
                }
                boolean moved = result.getOutcome() == Outcome.SUCCESS;
                g.setColor(moved ? Palette.GOOD : Palette.BAD);
                g.setStroke(ARROW);
                if (moved) {
                    arrow(g, from, to, token, 1.0);
                } else {
                    double[] stop = arrow(g, from, to, token, 0.55);
                    cross(g, stop[0], stop[1], 5);
                }
            } else if (order.getType() == OrderType.SUPPORT) {
                boolean failed = result.getOutcome() == Outcome.VOID;
                g.setColor(failed ? Palette.BAD : Palette.GOOD);
                supportLine(g, order, from, token, failed);
            }
            if (result.getOutcome() == Outcome.DISLODGED) {
                g.setColor(Palette.BAD);
                g.setStroke(ARROW);
                cross(g, from[0] + token * 0.9, from[1] - token * 0.9, 6);
            }
        }
        g.setStroke(ARROW);
        for (UnitChange change : results.getUnitChanges()) {
            double[] p = anchor(change.getTerritoryId());
            if (p != null) {
                g.setColor(change.getAdded() ? Palette.GOOD : Palette.BAD);
                double x = p[0] - token * 1.3;
                double y = p[1] - token * 0.9;
                g.draw(new Line2D.Double(x - 5, y, x + 5, y));
                if (change.getAdded()) {
                    g.draw(new Line2D.Double(x, y - 5, x, y + 5));
                }
            }
        }
    }

    /**
     * Marks the supports agreed for this turn: a thin line along the move that is supported,
     * and at the place the support goes into a badge with a plus and the initial of the power
     * that promised it.
     */
    private void paintPromises(Graphics2D g, double token) {
        Map<String, Integer> stacked = new HashMap<>();
        Font small = getFont().deriveFont(Font.BOLD, 10.5f);
        for (Agreement promise : promises) {
            SupportRequest support = promise.getSupport();
            Power supporter = promise.getTo();
            double[] from = anchor(support.getMoverTerritoryId());
            String where = support.isHold() ? support.getMoverTerritoryId() : support.getTargetTerritoryId();
            double[] at = anchor(where);
            if (from == null || at == null) {
                continue;
            }
            Color colour = Palette.of(supporter);
            if (!support.isHold()) {
                g.setColor(new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), 200));
                g.setStroke(DOTTED);
                line(g, from, at, token, 1.0);
            }
            int nth = stacked.merge(where, 1, Integer::sum) - 1;
            double x = at[0] - token * 1.5 - nth * 21;
            double y = at[1] - token * 0.75;
            RoundRectangle2D badge = new RoundRectangle2D.Double(x - 12, y - 9, 24, 18, 9, 9);
            g.setColor(colour);
            g.fill(badge);
            g.setColor(Color.WHITE);
            g.setStroke(THIN);
            g.draw(badge);
            g.setFont(small);
            String text = "+" + supporter.getName().substring(0, 1);
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(text, (float) (x - metrics.stringWidth(text) / 2.0), (float) (y + 4));
        }
    }

    /** Shows the move the human is looking at or composing: its two territories outlined and an arrow between them. */
    private void paintSpotlight(Graphics2D g, MapGeometry geo, double token) {
        MapGeometry.Region start = geo.regions.get(spotlight.getMoverTerritoryId());
        MapGeometry.Region end = spotlight.isHold() ? null : geo.regions.get(spotlight.getTargetTerritoryId());
        g.setColor(spotlightColour);
        g.setStroke(MARKED);
        if (start != null) {
            g.draw(start.outline);
        }
        if (end != null) {
            g.draw(end.outline);
            double[] from = anchor(spotlight.getMoverTerritoryId());
            double[] to = anchor(spotlight.getTargetTerritoryId());
            if (from != null && to != null) {
                g.setStroke(ARROW);
                arrow(g, from, to, token, 1.0);
            }
        }
    }

    /** Says what the lit territories are for, across the top of the map. */
    private void paintPickBanner(Graphics2D g) {
        String text = "Where should " + pickFrom.getName() + " support you? Click a lit territory. "
            + "Right-click or Esc to cancel.";
        g.setFont(getFont().deriveFont(Font.BOLD, 13f));
        FontMetrics metrics = g.getFontMetrics();
        int width = metrics.stringWidth(text) + 28;
        int x = Math.max(6, (getWidth() - width) / 2);
        g.setColor(new Color(30, 32, 35, 225));
        g.fill(new RoundRectangle2D.Double(x, 8, width, 30, 14, 14));
        g.setColor(Color.WHITE);
        g.drawString(text, x + 14, 8 + (30 + metrics.getAscent() - metrics.getDescent()) / 2);
    }

    private void paintPlanned(Graphics2D g, double token) {
        Map<String, Integer> force = new HashMap<>();
        g.setColor(PLANNED);
        for (Order order : planned) {
            double[] from = anchor(order.getUnitTerritoryId());
            if (from == null) {
                continue;
            }
            if (order.getType() == OrderType.MOVE) {
                double[] to = anchor(order.getTargetTerritoryId());
                if (to != null) {
                    g.setStroke(DASHED);
                    arrow(g, from, to, token, 1.0);
                    force.merge(order.getTargetTerritoryId(), 1, Integer::sum);
                }
            } else if (order.getType() == OrderType.SUPPORT) {
                supportLine(g, order, from, token, false);
                if (!order.supportsHold()) {
                    force.merge(order.getTargetTerritoryId(), 1, Integer::sum);
                }
            }
        }
        // Where several of the human's units bear on one territory, show their combined strength.
        Font bold = getFont().deriveFont(Font.BOLD, 11.5f);
        for (Map.Entry<String, Integer> entry : force.entrySet()) {
            double[] at = anchor(entry.getKey());
            if (entry.getValue() < 2 || at == null) {
                continue;
            }
            double x = at[0] + token * 1.45;
            double y = at[1] - token * 0.7;
            g.setColor(PLANNED);
            g.fill(new RoundRectangle2D.Double(x - 12, y - 9, 24, 18, 9, 9));
            g.setColor(Color.WHITE);
            g.setFont(bold);
            String text = "x" + entry.getValue();
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(text, (float) (x - metrics.stringWidth(text) / 2.0), (float) (y + 4));
        }
    }

    /**
     * A support is a dotted line to where it adds strength, the unit it holds with or the
     * territory attacked, ending in a shield. The shield is cracked if the support added none.
     */
    private void supportLine(Graphics2D g, Order order, double[] from, double token, boolean failed) {
        double[] to = anchor(order.supportsHold() ? order.getSupportedTerritoryId() : order.getTargetTerritoryId());
        if (to == null) {
            return;
        }
        Color colour = g.getColor();
        g.setStroke(DOTTED);
        double[] end = line(g, from, to, token, 1.0);
        paintShield(g, colour, end[0], end[1], 7.5, 1, failed);
        g.setColor(colour);
    }

    private void paintDrag(Graphics2D g, double token) {
        double[] from = anchor(dragFrom);
        Unit unit = map.unitAt(dragFrom);
        if (from == null || unit == null || dragAt == null) {
            return;
        }
        g.setColor(PLANNED);
        g.setStroke(DASHED);
        g.draw(new Line2D.Double(from[0], from[1], dragAt.x, dragAt.y));
        g.setColor(new Color(255, 255, 255, 130));
        g.setStroke(OUTLINE);
        g.draw(new Ellipse2D.Double(from[0] - token, from[1] - token, 2 * token, 2 * token));
        paintToken(g, unit.getPower(), dragAt.x, dragAt.y, token, getFont().deriveFont(Font.BOLD, (float) (token * 1.05)),
            215);
    }

    /** Draws an arrow between two tokens, stopping short of both, and returns where its head is. */
    private static double[] arrow(Graphics2D g, double[] from, double[] to, double token, double share) {
        double[] end = line(g, from, to, token, share);
        double dx = to[0] - from[0];
        double dy = to[1] - from[1];
        double length = Math.max(Math.hypot(dx, dy), 1e-6);
        double ux = dx / length;
        double uy = dy / length;
        Path2D head = new Path2D.Double();
        double headLength = 10;
        double headWidth = 5.5;
        head.moveTo(end[0] + ux * 3, end[1] + uy * 3);
        head.lineTo(end[0] - ux * headLength - uy * headWidth, end[1] - uy * headLength + ux * headWidth);
        head.lineTo(end[0] - ux * headLength + uy * headWidth, end[1] - uy * headLength - ux * headWidth);
        head.closePath();
        Stroke stroke = g.getStroke();
        g.setStroke(THIN);
        g.fill(head);
        g.draw(head);
        g.setStroke(stroke);
        return end;
    }

    private static double[] line(Graphics2D g, double[] from, double[] to, double token, double share) {
        double dx = to[0] - from[0];
        double dy = to[1] - from[1];
        double length = Math.max(Math.hypot(dx, dy), 1e-6);
        double ux = dx / length;
        double uy = dy / length;
        double startX = from[0] + ux * token * 1.15;
        double startY = from[1] + uy * token * 1.15;
        double reach = Math.max(4, (length - token * 2.5) * share);
        double endX = startX + ux * reach;
        double endY = startY + uy * reach;
        g.draw(new Line2D.Double(startX, startY, endX, endY));
        return new double[] {endX, endY};
    }

    private static void cross(Graphics2D g, double x, double y, double size) {
        g.draw(new Line2D.Double(x - size, y - size, x + size, y + size));
        g.draw(new Line2D.Double(x - size, y + size, x + size, y - size));
    }

    private static Path2D star(double x, double y, double radius) {
        Path2D star = new Path2D.Double();
        for (int point = 0; point < 10; point++) {
            double angle = -Math.PI / 2 + point * Math.PI / 5;
            double r = point % 2 == 0 ? radius : radius * 0.45;
            if (point == 0) {
                star.moveTo(x + r * Math.cos(angle), y + r * Math.sin(angle));
            } else {
                star.lineTo(x + r * Math.cos(angle), y + r * Math.sin(angle));
            }
        }
        star.closePath();
        return star;
    }

    /** Writes text with a pale edge round it, so it reads on any colour of land. */
    private static void haloText(Graphics2D g, String text, float x, float y) {
        g.setColor(new Color(255, 255, 255, 170));
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (dx != 0 || dy != 0) {
                    g.drawString(text, x + dx, y + dy);
                }
            }
        }
        g.setColor(Palette.INK);
        g.drawString(text, x, y);
    }

    private void paintLegend(Graphics2D g) {
        int top = getHeight() - LEGEND_HEIGHT;
        double middle = top + LEGEND_HEIGHT / 2.0;
        g.setColor(new Color(255, 255, 255, 215));
        g.fillRect(0, top, getWidth(), LEGEND_HEIGHT);
        g.setColor(new Color(0, 0, 0, 40));
        g.drawLine(0, top, getWidth(), top);
        g.setFont(getFont().deriveFont(Font.PLAIN, 12f));
        FontMetrics metrics = g.getFontMetrics();
        int baseline = top + (LEGEND_HEIGHT + metrics.getAscent() - metrics.getDescent()) / 2;
        int x = 14;

        Path2D star = star(x + 6, middle, 7);
        g.setColor(Color.WHITE);
        g.fill(star);
        g.setColor(Palette.INK);
        g.setStroke(THIN);
        g.draw(star);
        x = legendText(g, "supply centre", x + 18, baseline, metrics);

        g.setColor(RIDGE);
        g.setStroke(RIDGE_BODY);
        g.draw(new Line2D.Double(x, middle, x + 22, middle));
        g.setColor(RIDGE_LIGHT);
        g.setStroke(RIDGE_CREST);
        g.draw(new Line2D.Double(x, middle, x + 22, middle));
        x = legendText(g, "ridge: no crossing", x + 30, baseline, metrics);

        if (!promises.isEmpty()) {
            g.setColor(Palette.MUTED);
            g.fill(new RoundRectangle2D.Double(x, middle - 8, 22, 16, 8, 8));
            g.setColor(Color.WHITE);
            g.setFont(getFont().deriveFont(Font.BOLD, 10.5f));
            g.drawString("+", x + 8, baseline);
            g.setFont(getFont().deriveFont(Font.PLAIN, 12f));
            x = legendText(g, "support promised here", x + 28, baseline, metrics);
        }
        if (playing != null) {
            paintShield(g, Palette.MUTED, x + 7, middle, 7.5, 1, false);
            g.setFont(getFont().deriveFont(Font.BOLD, 12f));
            legendText(g, "Turn " + playing.after.getTurn() + " as it happened: a shield is a support. Click the map to skip.",
                x + 22, baseline, metrics);
        } else if (ordering) {
            g.setColor(PLANNED);
            g.setStroke(DASHED);
            g.draw(new Line2D.Double(x, middle, x + 24, middle));
            legendText(g, "your orders: drag a unit to give one", x + 32, baseline, metrics);
        } else {
            if (results != null) {
                g.setColor(Palette.GOOD);
                g.setStroke(ARROW);
                g.draw(new Line2D.Double(x, middle, x + 14, middle));
                g.setColor(Palette.BAD);
                g.draw(new Line2D.Double(x + 18, middle, x + 32, middle));
                paintShield(g, Palette.GOOD, x + 43, middle, 7, 1, false);
                x = legendText(g, "last turn: moved / stopped / support", x + 56, baseline, metrics);
            }
            if (negotiating) {
                legendText(g, "right-click a rival's land to make it a proposal", x, baseline, metrics);
            }
        }
    }

    private static int legendText(Graphics2D g, String text, int x, int baseline, FontMetrics metrics) {
        g.setColor(Palette.INK);
        g.drawString(text, x, baseline);
        return x + metrics.stringWidth(text) + 26;
    }
}
