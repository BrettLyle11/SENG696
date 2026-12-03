package diplomacy.aiplayer;

import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderType;
import diplomacy.model.Power;
import diplomacy.model.SupportRequest;
import diplomacy.model.Territory;
import diplomacy.model.Unit;
import diplomacy.nationpower.OrderValidator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plans an AI Player's orders for a turn (Class 06; UC 02 step 9). It works in the three
 * steps of the Plan Orders task:
 *
 * <ol>
 * <li>assess() reads the board through the agent's beliefs, trust and commitments, and has
 *     the personality rank what is worth doing;
 * <li>weighPromises() decides, promise by promise, whether keeping it or breaking it pays;
 * <li>generateOrders() gives every unit exactly one order: the promises it keeps first, then
 *     the best remaining move or hold for each unit, then supports where they tip a fight.
 * </ol>
 *
 * The scores are rough expected gains: the chance an order works times what it would win.
 * Nothing here is random, so the same beliefs always give the same orders.
 */
public class OrderPlanner {
    /** A support has to gain at least this much over what the supporting unit would otherwise do. */
    private static final double WORTH_IT = 0.5;
    /** What each border is worth that brings a unit closer to where it could join another unit's attack. */
    private static final double STAGING = 2.5;
    /** Each turn running that a move has bounced, an unsupported repeat of it is thought this much less of. */
    private static final double PERSISTENCE = 0.6;
    /** A feigned pact is broken if attacking the partner gains at least this much. */
    private static final double FOLLOW_THROUGH = 1.0;
    /** What a support must gain before a power that is no ally is asked for it. */
    private static final double WORTH_ASKING = 2.0;
    /** What it must gain before an ally is asked, or anyone at all against the power that is winning. */
    private static final double WORTH_ASKING_AN_ALLY = 1.0;

    private List<Objective> objectives = new ArrayList<>();

    private final PersonalityProfile personality;
    private Beliefs beliefs;
    private TrustManager trust;
    private List<Commitment> commitments = new ArrayList<>();
    /** The reading of the whole game the plan is made from: who is winning, who threatens what, whom to attack. */
    private StrategicAssessment view;
    /** How many borders each territory is from the nearest supply centre worth taking. */
    private final Map<String, Integer> goalDistance = new HashMap<>();
    /** For each of this power's units, how many borders every territory is from a place to join an attack from. */
    private final Map<String, Map<String, Integer>> stagingDistance = new HashMap<>();
    /**
     * The powers this one has lulled with a pact it does not mean to keep. They are expected to
     * be off their guard: their units are not counted among those that might contest a move.
     */
    private final Set<Power> unwary = new HashSet<>();

    public OrderPlanner(PersonalityProfile personality) {
        this.personality = personality;
    }

    public List<Objective> getObjectives() {
        return objectives;
    }

    /** The reading of the game made by the last assess(). */
    public StrategicAssessment getAssessment() {
        return view;
    }

    // ----- step 1: assess the board -----

    public void assess(Beliefs beliefs, TrustManager trust, List<Commitment> commitments) {
        this.beliefs = beliefs;
        this.trust = trust;
        this.commitments = new ArrayList<>(commitments);
        this.view = new StrategicAssessment(beliefs, trust);
        unwary.clear();
        for (Commitment c : commitments) {
            if (c.isFeigned() && c.getAgreement().getKind() != Kind.SUPPORT) {
                unwary.add(c.getPartner());
            }
        }

        List<Territory> threats = new ArrayList<>();
        for (Territory t : beliefs.getThreats()) {
            if (threatCount(t.getId()) > 0) {
                threats.add(t);
            }
        }
        List<Territory> expansions = new ArrayList<>();
        for (Territory t : beliefs.getOpportunities()) {
            if (!isProtected(t.getId(), null)) {
                expansions.add(t);
            }
        }
        objectives = personality.rankObjectives(threats, expansions, possibleSupports());
        measureGoalDistances();
    }

    /** The supports this power's units could give one another this turn. */
    private List<Order> possibleSupports() {
        List<Order> supports = new ArrayList<>();
        for (Unit supporter : myUnits()) {
            String s = supporter.getTerritoryId();
            for (String m : ownUnitsNextTo(s)) {
                if (threatCount(m) > 0) {
                    supports.add(Order.supportHold(s, m));
                }
            }
            for (Unit mover : myUnits()) {
                String m = mover.getTerritoryId();
                for (String b : map().neighbours(m)) {
                    if (OrderValidator.canSupportMove(map(), s, m, b) && canEnter(b, null) && needsHelp(b)) {
                        supports.add(Order.supportMove(s, m, b));
                    }
                }
            }
        }
        return supports;
    }

    private void measureGoalDistances() {
        goalDistance.clear();
        Deque<String> queue = new ArrayDeque<>();
        for (Territory t : map().getTerritories()) {
            if (t.getIsSupplyCentre() && !self().equals(map().ownerOf(t.getId())) && !isProtected(t.getId(), null)) {
                goalDistance.put(t.getId(), 0);
                queue.add(t.getId());
            }
        }
        spread(goalDistance, queue);
        measureStagingDistances();
    }

    /**
     * Works out, for each unit, where it could go to join another unit's attack. A supply
     * centre that is defended or contested falls only to units that all border it, so the
     * places to make for are the empty territories around such a centre that another of this
     * power's units already borders. Of two units each facing a centre alone, only one sets
     * off to join the other, so they do not simply change places.
     */
    private void measureStagingDistances() {
        stagingDistance.clear();
        for (Unit unit : myUnits()) {
            String a = unit.getTerritoryId();
            boolean facingAPrize = false;
            for (String neighbour : map().neighbours(a)) {
                facingAPrize |= isContestedPrize(neighbour);
            }
            Map<String, Integer> distance = new HashMap<>();
            Deque<String> queue = new ArrayDeque<>();
            for (Territory t : map().getTerritories()) {
                String prize = t.getId();
                if (!isContestedPrize(prize) || map().adjacent(a, prize)) {
                    continue;
                }
                String partner = null;
                for (String other : ownUnitsNextTo(prize)) {
                    if (!other.equals(a) && (partner == null || other.compareTo(partner) < 0)) {
                        partner = other;
                    }
                }
                if (partner == null || (facingAPrize && a.compareTo(partner) < 0)) {
                    continue;
                }
                for (String place : map().neighbours(prize)) {
                    if (map().unitAt(place) == null && !distance.containsKey(place) && canEnter(place, null)) {
                        distance.put(place, 0);
                        queue.add(place);
                    }
                }
            }
            if (!distance.isEmpty()) {
                spread(distance, queue);
                stagingDistance.put(a, distance);
            }
        }
    }

    /** True for a supply centre worth taking that a single unit is unlikely to take alone. */
    private boolean isContestedPrize(String territory) {
        Integer distance = goalDistance.get(territory);
        return distance != null && distance == 0 && needsHelp(territory);
    }

    /** Fills in how many borders every territory is from the nearest of the starting ones. */
    private void spread(Map<String, Integer> distance, Deque<String> queue) {
        while (!queue.isEmpty()) {
            String at = queue.poll();
            for (String next : map().neighbours(at)) {
                if (!distance.containsKey(next)) {
                    distance.put(next, distance.get(at) + 1);
                    queue.add(next);
                }
            }
        }
    }

    // ----- step 2: weigh promises -----

    /**
     * Decides for each commitment whether to honour it: a promise is broken only if breaking
     * it gains more than the personality's breach cost for that partner.
     */
    public void weighPromises(List<Commitment> commitments) {
        for (Commitment c : commitments) {
            c.setHonour(true);
        }
        for (Commitment c : commitments) {
            if (c.getAgreement().getKind() != Kind.SUPPORT) {
                if (c.isFeigned()) {
                    // Made to be broken: it is kept only if there turns out to be nothing in breaking it.
                    c.setHonour(gainFromAttacking(c.getPartner(), false) < FOLLOW_THROUGH);
                } else {
                    double cost = personality.breachCost(c, trust.getTrust(c.getPartner()));
                    c.setHonour(gainFromAttacking(c.getPartner(), false) < cost);
                }
            }
        }
        for (Commitment c : commitments) {
            if (c.getAgreement().getKind() == Kind.SUPPORT && owesSupport(c)) {
                SupportRequest request = c.getAgreement().getSupport();
                c.setHonour(!c.isFeigned() && wouldGive(request, c.getPartner()));
                Commitment pact = c.isHonoured() ? pactWithOwnerOf(request) : null;
                if (pact != null) {
                    // Support owed to an ally goes into the land of a partner in a lesser pact: that pact gives way.
                    pact.setHonour(false);
                }
            }
        }
        for (Commitment c : commitments) {
            if (!c.isHonoured()) {
                trust.noteBrokenFaith(c.getPartner(), c.getTurn());
            }
        }
    }

    /**
     * True if this power would give the support asked for and keep the promise: it has a unit
     * free to give it, giving it does not turn it on a partner it would rather keep faith
     * with, and what that unit could do instead is not worth more than breaking the promise
     * costs this personality. Asked during negotiation it decides whether to say yes; asked in
     * the order phase it decides whether to keep its word. The answer is the same both times
     * unless something else was agreed in between.
     */
    public boolean wouldGive(SupportRequest request, Power asker) {
        return wouldGive(request, asker, pactOfKind(asker, Kind.ALLIANCE) != null);
    }

    private boolean wouldGive(SupportRequest request, Power asker, boolean ally) {
        double alternative = cheapestSupporterAlternative(request);
        if (alternative < 0 || againstAFriend(request, ally)) {
            return false;
        }
        double trusted = trust.getTrust(asker);
        double cost = personality.breachCost(Kind.SUPPORT, trusted);
        if (ally) {
            // Support promised to an ally and not given breaks the alliance too.
            cost = Math.max(cost, personality.breachCost(Kind.ALLIANCE, trusted));
        }
        return alternative - 1.0 < cost;
    }

    /**
     * True if this power could be the ally a power is looking for: of the supports that power
     * can be seen to have a use for this turn, it would give every one. An alliance obliges
     * each ally to give the support the other asks for, and refusing ends it, so a power that
     * can see it would have to refuse does better not to enter the alliance at all. If the
     * other power has no visible use for support, there is nothing to refuse.
     */
    public boolean couldServe(Power ally) {
        for (SupportRequest request : foreseeableAsks(ally)) {
            if (!wouldGive(request, ally, true)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The supports a power might ask of this one as an ally this turn, as far as the board
     * shows: for its units moving on supply centres that this power's units border, and for
     * its units holding supply centres of its own that others could attack in strength.
     */
    private List<SupportRequest> foreseeableAsks(Power ally) {
        List<SupportRequest> asks = new ArrayList<>();
        for (Unit unit : map().unitsOf(ally)) {
            String a = unit.getTerritoryId();
            for (String b : map().neighbours(a)) {
                if (map().territory(b).getIsSupplyCentre() && !beliefs.belongsTo(ally, b) && !beliefs.isMine(b)
                        && !ableToSupport(a, b).isEmpty()) {
                    asks.add(new SupportRequest(a, b, beliefs.getTurn()));
                }
            }
            if (map().territory(a).getIsSupplyCentre() && ally.equals(map().ownerOf(a)) && !ownUnitsNextTo(a).isEmpty()) {
                int others = 0;
                for (String neighbour : map().neighbours(a)) {
                    Unit near = map().unitAt(neighbour);
                    others += near != null && !near.getPower().equals(ally) && !near.getPower().equals(self()) ? 1 : 0;
                }
                if (others >= 2) {
                    asks.add(new SupportRequest(a, a, beliefs.getTurn()));
                }
            }
        }
        return asks;
    }

    /**
     * True if the support asked for would go into this power's own land, or into the land of
     * a partner it would rather keep faith with than with the power asking. An alliance weighs
     * more than a non-aggression pact, so an ally's request can outweigh a pact with the power
     * to be attacked; nothing outweighs another alliance.
     */
    public boolean againstAFriend(SupportRequest request, Power asker) {
        return againstAFriend(request, pactOfKind(asker, Kind.ALLIANCE) != null);
    }

    private boolean againstAFriend(SupportRequest request, boolean askedByAnAlly) {
        if (request.isHold()) {
            return false;
        }
        Power owner = holderOf(request.getTargetTerritoryId());
        if (owner == null) {
            return false;
        }
        if (self().equals(owner) || pactOfKind(owner, Kind.ALLIANCE) != null) {
            return true;
        }
        Commitment pact = pactOfKind(owner, Kind.NON_AGGRESSION);
        if (pact == null) {
            return false;
        }
        Unit mover = map().unitAt(request.getMoverTerritoryId());
        return !askedByAnAlly || mover == null || personality.breachCost(pact, trust.getTrust(owner))
            >= personality.breachCost(Kind.ALLIANCE, trust.getTrust(mover.getPower()));
    }

    /**
     * The non-aggression pact that gives way when this power gives an ally the support asked
     * for: the one it has with whoever holds the territory the support goes into. Null if the
     * support harms no partner.
     */
    private Commitment pactWithOwnerOf(SupportRequest request) {
        Power owner = request.isHold() ? null : holderOf(request.getTargetTerritoryId());
        return owner == null ? null : pactOfKind(owner, Kind.NON_AGGRESSION);
    }

    /** The pact of a kind this power has with another this turn and still means to keep, or null. */
    private Commitment pactOfKind(Power partner, Kind kind) {
        for (Commitment c : commitments) {
            if (c.isHonoured() && c.getAgreement().getKind() == kind && c.getPartner().equals(partner)) {
                return c;
            }
        }
        return null;
    }

    /**
     * True if this power is arranging an attack on a power's land with someone else this turn:
     * it has asked for support for a move into it, or it has an ally whose support it means to
     * ask for one. Such a power is not promised peace in the same turn.
     */
    public boolean arrangingAttackOn(Power power) {
        Map<String, String> reserved = new HashMap<>();
        for (Commitment c : commitments) {
            SupportRequest asked = c.getAgreement().getSupport();
            if (c.getAgreement().getKind() == Kind.SUPPORT && asked != null && c.isHonoured() && !owesSupport(c)) {
                reserved.put(asked.getMoverTerritoryId(),
                    asked.isHold() ? asked.getMoverTerritoryId() : asked.getTargetTerritoryId());
                if (!asked.isHold() && power.equals(holderOf(asked.getTargetTerritoryId()))) {
                    return true;
                }
            }
        }
        for (Commitment c : commitments) {
            if (c.isHonoured() && c.getAgreement().getKind() == Kind.ALLIANCE && !c.getPartner().equals(power)) {
                SupportRequest wanted = supportFromAnAlly(c.getPartner(), reserved);
                if (wanted != null && !wanted.isHold() && power.equals(holderOf(wanted.getTargetTerritoryId()))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * True if being allied with a power would set this one between two allies: an ally it
     * already has can be seen to have a use for its support in an attack on that power.
     */
    public boolean conflictsWithAnAlly(Power candidate) {
        for (Commitment c : commitments) {
            if (!c.isHonoured() || c.getAgreement().getKind() != Kind.ALLIANCE || c.getPartner().equals(candidate)) {
                continue;
            }
            for (SupportRequest request : foreseeableAsks(c.getPartner())) {
                if (!request.isHold() && candidate.equals(holderOf(request.getTargetTerritoryId()))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The power whose unit stands in a territory, or failing that the power that controls it. Null if nobody. */
    Power holderOf(String territory) {
        Unit unit = map().unitAt(territory);
        return unit != null ? unit.getPower() : map().ownerOf(territory);
    }

    /**
     * The most this power could gain this turn by moving into a power's territory instead of
     * leaving that power alone: the best such move, less the best the same unit could do
     * elsewhere. It is what tempts a power to break a pact, and what a trick is played for.
     *
     * @param centresOnly true to count only moves onto that power's supply centres
     */
    private double gainFromAttacking(Power victim, boolean centresOnly) {
        double gain = 0.0;
        for (Unit unit : myUnits()) {
            String a = unit.getTerritoryId();
            double otherwise = holdScore(a);
            for (String b : map().neighbours(a)) {
                if (!beliefs.belongsTo(victim, b) && canEnter(b, null)) {
                    otherwise = Math.max(otherwise, moveScore(a, b, 0));
                }
            }
            for (String b : map().neighbours(a)) {
                Unit occupant = map().unitAt(b);
                if (!beliefs.belongsTo(victim, b) || (occupant != null && occupant.getPower().equals(self()))
                        || (centresOnly && !map().territory(b).getIsSupplyCentre())) {
                    continue;
                }
                int helpers = occupant != null && !ableToSupport(a, b).isEmpty() ? 1 : 0;
                gain = Math.max(gain, moveScore(a, b, helpers) - otherwise);
            }
        }
        return gain;
    }

    /**
     * The power worth tricking this turn, or null: the one whose supply centres this
     * personality would gain enough from attacking to make it a promise only to break it.
     * Called at the start of a negotiation phase, before anything has been agreed. A power
     * that was betrayed only lately is passed over, because it would not fall for it again.
     */
    public Power worthDeceiving() {
        Power victim = null;
        double most = 0.0;
        for (Power power : map().powers()) {
            if (power.equals(self()) || map().unitsOf(power).isEmpty()
                    || trust.brokeFaithRecently(power, beliefs.getTurn())) {
                continue;
            }
            // What there is to gain is judged as it would be with that power off its guard.
            boolean lulled = unwary.add(power);
            double gain = gainFromAttacking(power, true);
            if (lulled) {
                unwary.remove(power);
            }
            if (gain > most && personality.wouldFeign(gain)) {
                most = gain;
                victim = power;
            }
        }
        return victim;
    }

    /** True if the commitment is a promise by this power to support the partner's unit. */
    private boolean owesSupport(Commitment c) {
        SupportRequest request = c.getAgreement().getSupport();
        Unit mover = request == null ? null : map().unitAt(request.getMoverTerritoryId());
        return mover != null && mover.getPower().equals(c.getPartner());
    }

    /**
     * What the cheapest unit able to give a support would otherwise be worth this turn, or -1
     * if this power has no unit that could give it.
     */
    public double cheapestSupporterAlternative(SupportRequest request) {
        Set<String> taken = supportsOwed(request).keySet();
        double cheapest = -1.0;
        for (String s : supportersFor(request)) {
            if (taken.contains(s)) {
                continue;
            }
            double alternative = alternativeFor(s);
            if (cheapest < 0 || alternative < cheapest) {
                cheapest = alternative;
            }
        }
        return cheapest;
    }

    /**
     * What a unit would be worth this turn if it gave no support: its best move or hold, or
     * the move this power has asked another power to support, if it is the unit making it.
     */
    private double alternativeFor(String s) {
        double alternative = bestScore(s, null);
        for (Commitment c : commitments) {
            SupportRequest asked = c.getAgreement().getSupport();
            if (c.getAgreement().getKind() == Kind.SUPPORT && asked != null && c.isHonoured()
                    && s.equals(asked.getMoverTerritoryId()) && !owesSupport(c)) {
                alternative = Math.max(alternative,
                    asked.isHold() ? holdScore(s) : moveScore(s, asked.getTargetTerritoryId(), 1));
            }
        }
        return alternative;
    }

    /**
     * The supports this power has promised and means to give, each with the unit that will
     * give it: the cheapest unit able to and not already giving another. A unit can give only
     * one support, so this is also the list of units that are spoken for.
     *
     * @param except a request to leave out, so that it can be asked what would be free for it
     */
    private Map<String, Order> supportsOwed(SupportRequest except) {
        Map<String, Order> owed = new LinkedHashMap<>();
        for (Commitment c : commitments) {
            SupportRequest request = c.getAgreement().getSupport();
            if (c.getAgreement().getKind() != Kind.SUPPORT || request == null || !c.isHonoured()
                    || !owesSupport(c) || request.equals(except)) {
                continue;
            }
            String supporter = null;
            for (String s : supportersFor(request)) {
                if (!owed.containsKey(s) && (supporter == null || alternativeFor(s) < alternativeFor(supporter))) {
                    supporter = s;
                }
            }
            if (supporter != null) {
                String mover = request.getMoverTerritoryId();
                owed.put(supporter, request.isHold() ? Order.supportHold(supporter, mover)
                    : Order.supportMove(supporter, mover, request.getTargetTerritoryId()));
            }
        }
        return owed;
    }

    /** This power's units that could give the support a request asks for. */
    private List<String> supportersFor(SupportRequest request) {
        if (!request.isHold()) {
            return ableToSupport(request.getMoverTerritoryId(), request.getTargetTerritoryId());
        }
        List<String> able = new ArrayList<>();
        for (String s : ownUnitsNextTo(request.getMoverTerritoryId())) {
            able.add(s);
        }
        return able;
    }

    /** This power's units that could support a move: those that border the territory it goes into. */
    private List<String> ableToSupport(String mover, String target) {
        List<String> able = new ArrayList<>();
        for (Unit unit : myUnits()) {
            if (OrderValidator.canSupportMove(map(), unit.getTerritoryId(), mover, target)) {
                able.add(unit.getTerritoryId());
            }
        }
        return able;
    }

    // ----- step 3: generate orders -----

    /** One legal order for each of this power's units. A unit with nothing better to do holds. */
    public List<Order> generateOrders() {
        Map<String, Order> plan = new LinkedHashMap<>();
        Map<String, Double> scores = new HashMap<>();
        Set<String> locked = new HashSet<>();
        Set<String> targeted = new HashSet<>();

        keepPromises(plan, scores, locked, targeted);
        assignBestOrders(plan, scores, targeted);
        addSupports(plan, scores, locked, targeted);
        addHoldSupports(plan, scores, locked, targeted);

        List<Order> orders = new ArrayList<>();
        for (Unit unit : myUnits()) {
            Order order = plan.get(unit.getTerritoryId());
            orders.add(order != null ? order : Order.hold(unit.getTerritoryId()));
        }
        noteAssignments(orders);
        return orders;
    }

    /**
     * The promises this power means to keep come first, and the units that carry them out are
     * not reassigned. The supports it promised others come before the moves it asked others to
     * support: a promise given outranks a favour asked.
     */
    private void keepPromises(Map<String, Order> plan, Map<String, Double> scores, Set<String> locked,
                              Set<String> targeted) {
        for (Map.Entry<String, Order> support : supportsOwed(null).entrySet()) {
            plan.put(support.getKey(), support.getValue());
            scores.put(support.getKey(), 0.0);
            locked.add(support.getKey());
        }
        for (Commitment c : commitments) {
            SupportRequest request = c.getAgreement().getSupport();
            if (c.getAgreement().getKind() != Kind.SUPPORT || request == null || !c.isHonoured() || owesSupport(c)) {
                continue;
            }
            String mover = request.getMoverTerritoryId();
            Unit unit = map().unitAt(mover);
            // This power asked for the support, so it makes the move it asked support for.
            if (unit != null && unit.getPower().equals(self()) && !locked.contains(mover)
                    && (request.isHold() || !targeted.contains(request.getTargetTerritoryId()))) {
                plan.put(mover, request.isHold() ? Order.hold(mover) : Order.move(mover, request.getTargetTerritoryId()));
                scores.put(mover, request.isHold() ? holdScore(mover) : moveScore(mover, request.getTargetTerritoryId(), 1));
                locked.add(mover);
                if (!request.isHold()) {
                    targeted.add(request.getTargetTerritoryId());
                }
            }
        }
    }

    /** Every remaining unit takes its best move or hold, best orders first, without two units wanting one territory. */
    private void assignBestOrders(Map<String, Order> plan, Map<String, Double> scores, Set<String> targeted) {
        List<Order> options = new ArrayList<>();
        final Map<Order, Double> optionScore = new HashMap<>();
        for (Unit unit : myUnits()) {
            String a = unit.getTerritoryId();
            if (plan.containsKey(a)) {
                continue;
            }
            Order hold = Order.hold(a);
            options.add(hold);
            optionScore.put(hold, holdScore(a));
            for (String b : map().neighbours(a)) {
                if (canEnter(b, null)) {
                    Order move = Order.move(a, b);
                    options.add(move);
                    optionScore.put(move, moveScore(a, b, 0) + staging(a, b));
                }
            }
        }
        options.sort((x, y) -> {
            int byScore = Double.compare(optionScore.get(y), optionScore.get(x));
            return byScore != 0 ? byScore : x.toString().compareTo(y.toString());
        });
        for (Order option : options) {
            String a = option.getUnitTerritoryId();
            if (plan.containsKey(a)) {
                continue;
            }
            if (option.getType() == OrderType.MOVE) {
                String b = option.getTargetTerritoryId();
                if (targeted.contains(b)) {
                    continue;
                }
                Unit occupant = map().unitAt(b);
                if (occupant != null && occupant.getPower().equals(self())) {
                    // Only follow one of my own units if it is already set to move out.
                    Order ahead = plan.get(b);
                    if (ahead == null || ahead.getType() != OrderType.MOVE) {
                        continue;
                    }
                }
                targeted.add(b);
            }
            plan.put(a, option);
            scores.put(a, optionScore.get(option));
        }
    }

    /**
     * Turns units into supporters where that tips a fight: behind a move already planned, or
     * by sending a unit at a defended or contested prize with a second unit backing it.
     */
    private void addSupports(Map<String, Order> plan, Map<String, Double> scores, Set<String> locked,
                             Set<String> targeted) {
        for (int round = 0; round < 8; round++) {
            String bestMover = null;
            String bestTarget = null;
            String bestSupporter = null;
            double bestGain = WORTH_IT;

            for (Unit unit : myUnits()) {
                String a = unit.getTerritoryId();
                Order planned = plan.get(a);
                for (String b : map().neighbours(a)) {
                    boolean alreadyGoing = planned != null && planned.getType() == OrderType.MOVE
                        && b.equals(planned.getTargetTerritoryId());
                    if (!alreadyGoing && (locked.contains(a) || targeted.contains(b) || !canEnter(b, null)
                            || valueOf(b) < 3.0)) {
                        continue;
                    }
                    if (!needsHelp(b)) {
                        continue;
                    }
                    int have = supportsPlanned(plan, a, b);
                    if (have >= 2) {
                        continue;
                    }
                    for (String s : ableToSupport(a, b)) {
                        Order supporterPlan = plan.get(s);
                        if (locked.contains(s)
                                || (supporterPlan != null && supporterPlan.getType() == OrderType.SUPPORT)) {
                            continue;
                        }
                        double gain;
                        if (alreadyGoing) {
                            gain = (successChance(a, b, have + 1) - successChance(a, b, have)) * valueOf(b)
                                * supportBias(b) - scores.get(s);
                        } else {
                            gain = moveScore(a, b, 1) - scores.get(a) - scores.get(s);
                        }
                        if (gain > bestGain) {
                            bestGain = gain;
                            bestMover = a;
                            bestTarget = b;
                            bestSupporter = s;
                        }
                    }
                }
            }
            if (bestMover == null) {
                return;
            }
            release(plan, targeted, bestMover);
            plan.put(bestMover, Order.move(bestMover, bestTarget));
            scores.put(bestMover, moveScore(bestMover, bestTarget, supportsPlanned(plan, bestMover, bestTarget) + 1));
            targeted.add(bestTarget);
            locked.add(bestMover);
            release(plan, targeted, bestSupporter);
            plan.put(bestSupporter, Order.supportMove(bestSupporter, bestMover, bestTarget));
            scores.put(bestSupporter, 0.0);
            locked.add(bestSupporter);
        }
    }

    /**
     * A unit with little else to do backs a neighbouring unit that is holding a hard-pressed
     * supply centre. The centres in the most danger are seen to first.
     */
    private void addHoldSupports(Map<String, Order> plan, Map<String, Double> scores, Set<String> locked,
                                 Set<String> targeted) {
        List<Unit> units = myUnits();
        units.sort((x, y) -> Double.compare(riskIfHeld(y.getTerritoryId()), riskIfHeld(x.getTerritoryId())));
        for (Unit unit : units) {
            String h = unit.getTerritoryId();
            Order planned = plan.get(h);
            boolean staying = planned == null || planned.getType() != OrderType.MOVE;
            if (!staying || !map().territory(h).getIsSupplyCentre() || threatCount(h) < 2) {
                continue;
            }
            for (String s : ownUnitsNextTo(h)) {
                Order supporterPlan = plan.get(s);
                boolean free = !locked.contains(s) && (supporterPlan == null || supporterPlan.getType() != OrderType.SUPPORT);
                if (free && scores.getOrDefault(s, 0.0) < 0.5 * holdScore(h) * supportBias(h)) {
                    release(plan, targeted, s);
                    plan.put(s, Order.supportHold(s, h));
                    scores.put(s, 0.0);
                    locked.add(s);
                    break;
                }
            }
        }
    }

    private void release(Map<String, Order> plan, Set<String> targeted, String unitTerritory) {
        Order old = plan.get(unitTerritory);
        if (old != null && old.getType() == OrderType.MOVE) {
            targeted.remove(old.getTargetTerritoryId());
        }
    }

    private static int supportsPlanned(Map<String, Order> plan, String mover, String target) {
        int count = 0;
        for (Order order : plan.values()) {
            if (order.getType() == OrderType.SUPPORT && mover.equals(order.getSupportedTerritoryId())
                    && target.equals(order.getTargetTerritoryId())) {
                count++;
            }
        }
        return count;
    }

    /** Records on each objective which unit, if any, ended up pursuing it. */
    private void noteAssignments(List<Order> orders) {
        for (Order order : orders) {
            String where = order.getType() == OrderType.HOLD ? order.getUnitTerritoryId()
                : order.supportsHold() ? order.getSupportedTerritoryId() : order.getTargetTerritoryId();
            ObjectiveKind kind = order.getType() == OrderType.HOLD ? ObjectiveKind.DEFEND
                : order.getType() == OrderType.MOVE ? ObjectiveKind.EXPAND : ObjectiveKind.SUPPORT;
            for (Objective objective : objectives) {
                if (objective.getKind() == kind && objective.getTarget().equals(where) && objective.getUnit() == null) {
                    objective.setUnit(map().unitAt(order.getUnitTerritoryId()));
                    break;
                }
            }
        }
    }

    // ----- used during negotiation -----

    private static final Set<Power> NOBODY = java.util.Collections.emptySet();

    /** A support worth asking another power for, and what it would gain. */
    private static final class Ask {
        private SupportRequest request;
        private double gain;
    }

    /**
     * The support this power would most like from a partner this turn, where the partner has a
     * unit close enough to give it: backing for one of its units moving on a supply centre
     * that is defended or contested, or for one of its units holding a supply centre that
     * could be attacked in strength. Returns null if nothing is worth asking for.
     *
     * @param reserved the moves this power has already asked support for this turn, by the
     *     territory of the unit making them; nothing else is asked for those units
     */
    public SupportRequest suggestSupportRequest(Power partner, Map<String, String> reserved) {
        return ask(partner, null, WORTH_ASKING, reserved, NOBODY).request;
    }

    /**
     * The same, limited to attacks on one power's land. That is what a power asks of the
     * others when they stand together against whoever is winning, and it is worth asking for
     * even where the gain would otherwise be too small to bother a partner with.
     */
    public SupportRequest suggestSupportRequest(Power partner, Power against, Map<String, String> reserved) {
        return ask(partner, against, WORTH_ASKING_AN_ALLY, reserved, NOBODY).request;
    }

    /**
     * The support this power would ask of an ally. An ally owes support, so it is asked for
     * more readily than anyone else: a smaller gain is enough.
     */
    public SupportRequest supportFromAnAlly(Power ally, Map<String, String> reserved) {
        return ask(ally, null, WORTH_ASKING_AN_ALLY, reserved, NOBODY).request;
    }

    /**
     * What a power's support would gain this one this turn if the two were allies, or 0 if
     * there is nothing it would ask that power for. It is what makes an alliance worth having.
     *
     * @param peaceable the powers this one is about to offer a pact, or is waiting to hear
     *     from: help in holding a supply centre against them is not counted, because the pact
     *     is the first answer to that danger
     */
    public double helpFrom(Power power, Map<String, String> reserved, Set<Power> peaceable) {
        return ask(power, null, WORTH_ASKING_AN_ALLY, reserved, peaceable).gain;
    }

    private Ask ask(Power partner, Power against, double atLeast, Map<String, String> reserved, Set<Power> peaceable) {
        Ask best = new Ask();
        best.gain = atLeast;
        Set<String> supporting = supportsOwed(null).keySet();
        for (Unit unit : myUnits()) {
            String a = unit.getTerritoryId();
            if (supporting.contains(a)) {
                // The unit is promised to someone else's move, so it makes none of its own.
                continue;
            }
            String spokenFor = reserved.get(a);
            for (String b : map().neighbours(a)) {
                if ((spokenFor != null && !spokenFor.equals(b)) || !canEnter(b, null) || beliefs.belongsTo(partner, b)
                        || !map().territory(b).getIsSupplyCentre() || !needsHelp(b)
                        || (against != null && !beliefs.belongsTo(against, b))) {
                    continue;
                }
                boolean partnerCanHelp = false;
                for (Unit helper : map().unitsOf(partner)) {
                    partnerCanHelp |= OrderValidator.canSupportMove(map(), helper.getTerritoryId(), a, b);
                }
                if (!partnerCanHelp) {
                    continue;
                }
                // With a unit of its own to back the move, the partner's support is the second.
                int own = ableToSupport(a, b).isEmpty() ? 0 : 1;
                double gain = (successChance(a, b, own + 1) - successChance(a, b, own)) * valueOf(b);
                if (gain > best.gain) {
                    best.gain = gain;
                    best.request = new SupportRequest(a, b, beliefs.getTurn());
                }
            }
            if (against == null && (spokenFor == null || spokenFor.equals(a))) {
                double gain = gainFromHoldSupport(a, partner, peaceable);
                if (gain > best.gain) {
                    best.gain = gain;
                    best.request = new SupportRequest(a, a, beliefs.getTurn());
                }
            }
        }
        if (best.request == null) {
            best.gain = 0.0;
        }
        return best;
    }

    /**
     * What a partner's support would be worth to a unit holding where it stands: nothing,
     * unless it stands on a supply centre of this power's that could be attacked in strength,
     * the partner has a unit next to it, and the unit has nothing much better to do than hold.
     */
    private double gainFromHoldSupport(String a, Power partner, Set<Power> peaceable) {
        StrategicAssessment.Exposure exposure = view.exposure(a);
        if (exposure == null || !exposure.isCentre() || !self().equals(map().ownerOf(a))) {
            return 0.0;
        }
        // The danger that counts is from the others: the partner is not asked to guard against itself.
        exposure = exposure.without(partner);
        for (Power power : peaceable) {
            exposure = exposure.without(power);
        }
        if (!exposure.needsSupport()) {
            return 0.0;
        }
        boolean partnerCanHelp = false;
        for (Unit helper : map().unitsOf(partner)) {
            partnerCanHelp |= map().adjacent(helper.getTerritoryId(), a);
        }
        if (!partnerCanHelp || bestScore(a, null) > holdScore(a) + WORTH_IT) {
            return 0.0;
        }
        double value = objectiveValue(ObjectiveKind.DEFEND, a, (1.3 - personality.getAggression()) * 8.0);
        return (exposure.riskIfHeld() - exposure.riskIfHeldWith(1)) * value;
    }

    /** How attractive a power's territory is to this one right now, from 0 to 1: is one of its supply centres in reach? */
    public double prizeOffered(Power other) {
        double prize = 0.0;
        for (Unit unit : myUnits()) {
            for (String b : map().neighbours(unit.getTerritoryId())) {
                if (beliefs.belongsTo(other, b) && map().territory(b).getIsSupplyCentre()) {
                    prize = Math.max(prize, map().unitAt(b) == null ? 1.0 : 0.6);
                }
            }
        }
        return prize;
    }

    // ----- scoring -----

    /** The best this unit could do on its own this turn. Territories of exempt are open to it even under a pact. */
    private double bestScore(String a, Power exempt) {
        double best = holdScore(a);
        for (String b : map().neighbours(a)) {
            if (canEnter(b, exempt)) {
                best = Math.max(best, moveScore(a, b, 0));
            }
        }
        return best;
    }

    /**
     * What it is worth for a unit to stay where it is: the more, the likelier the territory
     * would be lost without it. A territory nobody can reach this turn is still worth
     * something to stay on if foreign units are on their way.
     */
    private double holdScore(String a) {
        boolean centre = map().territory(a).getIsSupplyCentre();
        double value = objectiveValue(ObjectiveKind.DEFEND, a, (1.3 - personality.getAggression()) * (centre ? 8.0 : 1.5));
        if (threatCount(a) == 0) {
            StrategicAssessment.Exposure exposure = view.exposure(a);
            return centre && exposure != null && exposure.getClosing() > 0 ? Math.max(0.2, 0.2 * value) : 0.2;
        }
        return value * Math.min(1.0, riskIfLeft(a) + 0.05);
    }

    private double moveScore(String a, String b, int supports) {
        double progress = approach(a, b) * (supports == 0 ? persistence(b) : 1.0);
        if (self().equals(map().ownerOf(b)) && map().unitAt(b) == null) {
            // Stepping back into this power's own empty territory keeps an attacker out, even
            // if the two only bounce off each other there. Its worth is in what it saves.
            return cover(b) + 0.5 * progress - leaveRisk(a);
        }
        return successChance(a, b, supports) * valueOf(b) + progress - leaveRisk(a);
    }

    /**
     * What standing in a territory at the end of the turn is worth. Land of the power that is
     * winning, and of the power this one has picked as its target, is worth more.
     */
    private double valueOf(String b) {
        Power owner = map().ownerOf(b);
        if (self().equals(owner)) {
            return 0.0;
        }
        boolean centre = map().territory(b).getIsSupplyCentre();
        double value = objectiveValue(ObjectiveKind.EXPAND, b,
            (0.6 + 0.8 * personality.getAggression()) * (centre ? 10.0 : 2.0));
        // Taking from a power this one distrusts is worth more than taking from one it trusts.
        return owner == null ? value : value * (0.7 + 0.6 * (1.0 - trust.getTrust(owner))) * view.focusOn(owner);
    }

    /** What it is worth to put a unit back on one of this power's own supply centres that stands empty and exposed. */
    private double cover(String b) {
        if (!map().territory(b).getIsSupplyCentre()) {
            return 0.0;
        }
        double value = objectiveValue(ObjectiveKind.DEFEND, b, (1.3 - personality.getAggression()) * 8.0);
        return value * riskIfLeft(b) * 0.9;
    }

    /** The chance that a territory is lost this turn although one of this power's units holds it. */
    private double riskIfHeld(String territory) {
        StrategicAssessment.Exposure exposure = view.exposure(territory);
        return exposure == null ? 0.0 : exposure.riskIfHeld();
    }

    /** The chance that one of this power's territories is lost this turn if no unit of its own ends the turn there. */
    private double riskIfLeft(String territory) {
        StrategicAssessment.Exposure exposure = view.exposure(territory);
        double risk = exposure == null ? 0.0 : exposure.riskIfLeft();
        // A warning from a power trusted well enough counts as one more unit bearing on it.
        return beliefs.isWarnedAbout(territory) ? Math.min(0.9, Math.max(risk, 0.6) + 0.15) : risk;
    }

    /** Two points for every border a move brings the unit closer to a supply centre worth taking. */
    private double approach(String a, String b) {
        Integer from = goalDistance.get(a);
        Integer to = goalDistance.get(b);
        return from == null || to == null ? 0.0 : 2.0 * (from - to);
    }

    /**
     * What a move is worth as preparation for an attack: something, if it brings the unit a
     * border closer to a place from which it could join another unit's attack.
     */
    private double staging(String a, String b) {
        Map<String, Integer> distance = stagingDistance.get(a);
        if (distance == null || map().unitAt(b) != null) {
            return 0.0;
        }
        Integer from = distance.get(a);
        Integer to = distance.get(b);
        return from != null && to != null && to < from ? STAGING : 0.0;
    }

    /** How far a move into a territory is discounted for having bounced there turn after turn. */
    private double persistence(String b) {
        return Math.pow(PERSISTENCE, beliefs.setbacksAt(b));
    }

    /**
     * What is put at risk by a unit walking off a supply centre: most if foreign units stand
     * next to it and could walk in at once, a little if they are only on their way.
     */
    private double leaveRisk(String a) {
        if (!map().territory(a).getIsSupplyCentre() || !self().equals(map().ownerOf(a))) {
            return 0.0;
        }
        double value = objectiveValue(ObjectiveKind.DEFEND, a, (1.3 - personality.getAggression()) * 8.0)
            * (1.0 - personality.getRiskTolerance());
        if (threatCount(a) == 0) {
            StrategicAssessment.Exposure exposure = view.exposure(a);
            return exposure != null && exposure.getClosing() > 0 ? value * 0.2 : 0.0;
        }
        return value * 0.8;
    }

    /**
     * A rough chance that a move with the given number of supports ends with the unit in the
     * target. An unsupported move that has bounced there before is given less of a chance each
     * time, so a unit does not go on repeating a move that keeps failing.
     */
    private double successChance(String a, String b, int supports) {
        Unit occupant = map().unitAt(b);
        if (occupant == null) {
            int rivals = rivalsFor(b);
            if (rivals == 0) {
                return 0.97;
            }
            double alone = rivals == 1 ? 0.55 : 0.35;
            return supports == 0 ? alone * persistence(b)
                : supports == 1 ? alone + 0.3 : Math.min(0.95, alone + 0.45);
        }
        if (occupant.getPower().equals(self())) {
            return 0.5 * persistence(b);
        }
        int defenders = 0;
        for (String neighbour : map().neighbours(b)) {
            Unit other = map().unitAt(neighbour);
            if (other != null && other.getPower().equals(occupant.getPower())) {
                defenders++;
            }
        }
        defenders = Math.min(defenders, 2);
        return supports == 0 ? 0.1 * persistence(b) : supports == 1 ? 0.7 - 0.2 * defenders : 0.92 - 0.15 * defenders;
    }

    /** How readily this personality gives support: the cautious back their neighbours more than the bold. */
    private double supportBias(String where) {
        return objectiveValue(ObjectiveKind.SUPPORT, where, 3.0 * (1.5 - personality.getRiskTolerance())) / 3.0;
    }

    private double objectiveValue(ObjectiveKind kind, String target, double otherwise) {
        for (Objective objective : objectives) {
            if (objective.getKind() == kind && objective.getTarget().equals(target)) {
                return objective.getValue();
            }
        }
        return otherwise;
    }

    // ----- reading the board -----

    private Power self() {
        return beliefs.getSelf();
    }

    private MapSnapshot map() {
        return beliefs.getMap();
    }

    private List<Unit> myUnits() {
        List<Unit> units = map().unitsOf(self());
        units.sort((a, b) -> a.getTerritoryId().compareTo(b.getTerritoryId()));
        return units;
    }

    private List<String> ownUnitsNextTo(String territory) {
        List<String> found = new ArrayList<>();
        for (String neighbour : map().neighbours(territory)) {
            Unit unit = map().unitAt(neighbour);
            if (unit != null && unit.getPower().equals(self())) {
                found.add(neighbour);
            }
        }
        return found;
    }

    /** True if the territory belongs to a partner in a pact this power means to honour. exempt is not counted. */
    private boolean isProtected(String territory, Power exempt) {
        for (Commitment c : commitments) {
            if (c.isHonoured() && c.getAgreement().getKind() != Kind.SUPPORT && !c.getPartner().equals(exempt)
                    && beliefs.belongsTo(c.getPartner(), territory)) {
                return true;
            }
        }
        return false;
    }

    /** True if a unit may be sent into the territory: anywhere but the land of a partner in a pact being kept. */
    private boolean canEnter(String b, Power exempt) {
        return map().territory(b) != null && !isProtected(b, exempt);
    }

    /** True if a move into the territory is likely to be opposed: a foreign unit is there or could move there. */
    private boolean needsHelp(String b) {
        Unit occupant = map().unitAt(b);
        if (occupant != null) {
            return !occupant.getPower().equals(self());
        }
        return rivalsFor(b) > 0;
    }

    /**
     * The foreign units that could move into a territory this turn. The units of a power that
     * has been lulled with a false pact are not expected to.
     */
    private int rivalsFor(String b) {
        int rivals = 0;
        for (Unit unit : beliefs.foreignUnitsNextTo(b)) {
            rivals += unwary.contains(unit.getPower()) ? 0 : 1;
        }
        return rivals;
    }

    /**
     * How many foreign units next to a territory might attack it. The units of a partner in a
     * pact do not count while this power still trusts that partner.
     */
    private int threatCount(String territory) {
        int count = beliefs.isWarnedAbout(territory) ? 1 : 0;
        for (Unit unit : beliefs.foreignUnitsNextTo(territory)) {
            boolean trustedPartner = trust.getTrust(unit.getPower()) >= 0.3 && hasPactWith(unit.getPower());
            if (!trustedPartner) {
                count++;
            }
        }
        return count;
    }

    private boolean hasPactWith(Power power) {
        for (Commitment c : commitments) {
            if (c.getAgreement().getKind() != Kind.SUPPORT && c.getPartner().equals(power)) {
                return true;
            }
        }
        return false;
    }
}
