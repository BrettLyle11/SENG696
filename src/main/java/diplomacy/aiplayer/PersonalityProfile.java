package diplomacy.aiplayer;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonSyntaxException;
import diplomacy.common.PersonalityFile;
import diplomacy.model.Kind;
import diplomacy.model.Order;
import diplomacy.model.Power;
import diplomacy.model.Territory;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The personality an AI Player plays with (Class 06), fixed at game start. Its four values,
 * each from 0 to 1, come from personalities.json:
 *
 * <ul>
 * <li>aggression: how much it prefers taking territory to keeping the peace;
 * <li>loyalty: how much a promise is worth to it;
 * <li>acceptThreshold: how good an offer must look before it accepts;
 * <li>riskTolerance: how lightly it takes the chance that things go wrong.
 * </ul>
 *
 * A fifth trait follows from loyalty and has no entry of its own in the file: deceit, how
 * readily it makes a promise it means to break. A personality with a loyalty of a half or more
 * has none. Below that it grows, up to 1 for a personality with no loyalty at all.
 *
 * Every decision that differs between AI Players goes through one of the methods here.
 */
public class PersonalityProfile {
    /** What a trick must gain before even the most deceitful personality plays it. */
    private static final double FEINT_AT_LEAST = 3.0;
    /** How much more it must gain for a personality with almost no deceit. */
    private static final double FEINT_RELUCTANCE = 6.0;
    /** A power trusted less than this is not offered an alliance. */
    private static final double TRUST_FOR_AN_ALLIANCE = 0.35;

    private String name;
    private double aggression;
    private double loyalty;
    private double acceptThreshold;
    private double riskTolerance;

    public PersonalityProfile() { }

    public PersonalityProfile(String name, double aggression, double loyalty, double acceptThreshold,
                              double riskTolerance) {
        this.name = name;
        this.aggression = aggression;
        this.loyalty = loyalty;
        this.acceptThreshold = acceptThreshold;
        this.riskTolerance = riskTolerance;
    }

    /**
     * Loads the named personality from the profile file.
     *
     * @throws IOException if the file cannot be read or does not hold that personality
     */
    public static PersonalityProfile load(String name) throws IOException {
        JsonElement entry = PersonalityFile.read().get(name);
        if (entry == null || !entry.isJsonObject()) {
            throw new IOException("there is no personality '" + name + "' in " + PersonalityFile.path());
        }
        PersonalityProfile profile;
        try {
            profile = new Gson().fromJson(entry, PersonalityProfile.class);
        } catch (JsonSyntaxException e) {
            throw new IOException("the personality '" + name + "' is malformed: " + e.getMessage(), e);
        }
        profile.name = name;
        for (double value : new double[] {profile.aggression, profile.loyalty, profile.acceptThreshold,
            profile.riskTolerance}) {
            if (Double.isNaN(value) || value < 0 || value > 1) {
                throw new IOException("the values of personality '" + name + "' must lie between 0 and 1");
            }
        }
        return profile;
    }

    public String getName() { return name; }

    public double getAggression() { return aggression; }

    public double getLoyalty() { return loyalty; }

    public double getAcceptThreshold() { return acceptThreshold; }

    public double getRiskTolerance() { return riskTolerance; }

    /**
     * How readily this personality makes a promise only to break it, from 0 (never) to 1. It is
     * what loyalty leaves: nothing from a loyalty of a half upwards, and more the further
     * loyalty falls below that.
     */
    public double getDeceit() {
        return Math.max(0.0, Math.min(1.0, (0.5 - loyalty) / 0.5));
    }

    /**
     * True if this personality would trick a power for the given gain: offer it a pact, or
     * accept its offer, while meaning to attack it in the same turn. The gain is in the
     * planner's units, where taking a supply centre is worth about ten. The less deceitful the
     * personality, the more there must be to gain, and one without deceit never does it.
     */
    public boolean wouldFeign(double gain) {
        double deceit = getDeceit();
        return deceit > 0.0 && gain >= FEINT_AT_LEAST + FEINT_RELUCTANCE * (1.0 - deceit);
    }

    /**
     * Turns what the planner sees on the board into objectives, each with the value this
     * personality puts on it, best first. Each list arrives with its most pressing entry
     * first. An aggressive personality values expansion; a cautious one values defence and
     * support.
     */
    public List<Objective> rankObjectives(List<Territory> threats, List<Territory> expansions, List<Order> supportable) {
        List<Objective> objectives = new ArrayList<>();
        for (int i = 0; i < threats.size(); i++) {
            Territory t = threats.get(i);
            double urgency = 1.0 - 0.3 * i / threats.size();
            objectives.add(new Objective(ObjectiveKind.DEFEND, t.getId(), null,
                (1.3 - aggression) * (t.getIsSupplyCentre() ? 8.0 : 1.5) * urgency));
        }
        for (int i = 0; i < expansions.size(); i++) {
            Territory t = expansions.get(i);
            double appeal = 1.0 - 0.2 * i / expansions.size();
            objectives.add(new Objective(ObjectiveKind.EXPAND, t.getId(), null,
                (0.6 + 0.8 * aggression) * (t.getIsSupplyCentre() ? 10.0 : 2.0) * appeal));
        }
        for (Order support : supportable) {
            String where = support.supportsHold() ? support.getSupportedTerritoryId() : support.getTargetTerritoryId();
            objectives.add(new Objective(ObjectiveKind.SUPPORT, where, null, 3.0 * (1.5 - riskTolerance)));
        }
        objectives.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        return objectives;
    }

    /**
     * Scores an offer from what it would gain, what it would risk and how far the proposer is
     * trusted. The offer is accepted if the score reaches acceptThreshold.
     *
     * @param gain from 0 to 1
     * @param risk from 0 to 1
     * @param trust in the proposer, from 0 to 1
     */
    public double weigh(double gain, double risk, double trust) {
        return gain * (0.4 + 0.6 * trust) - risk * (1.0 - riskTolerance);
    }

    /**
     * What breaking a promise costs this personality, in the same units as the planner's
     * gains, where taking a supply centre is worth about ten. A promise is broken only if
     * breaking it gains more than this. The cost grows with loyalty and with trust in the
     * partner, and an alliance weighs more than a pact. So a loyal power keeps its word even
     * when a supply centre lies open, while a disloyal one breaks it for much less, and any
     * power is quicker to betray a partner it has stopped trusting.
     */
    public double breachCost(Commitment c, double trust) {
        return breachCost(c.getAgreement().getKind(), trust);
    }

    /** The same, for a promise of the given kind. */
    public double breachCost(Kind kind, double trust) {
        double weight = kind == Kind.ALLIANCE ? 1.4 : kind == Kind.NON_AGGRESSION ? 1.0 : 0.8;
        return 0.5 + loyalty * (8.0 + 16.0 * trust) * weight;
    }

    /**
     * Decides what, if anything, to propose to another power: an alliance, a non-aggression
     * pact, or nothing (null). Support requests are chosen separately, once a pact is in place.
     *
     * <p>An alliance is for doing something together. It is proposed to a power whose support
     * this one has a use for this very turn, in an attack or in holding a supply centre, and
     * the request for that support follows as soon as the alliance is made. Without such a use
     * an alliance is not proposed at all.
     *
     * <p>A non-aggression pact is for being left alone. Three things make one worth seeking.
     * The power is trusted. It is a danger: the more of its units stand next to this power's
     * land, are near it or are coming closer, the more there is to gain from peace with it. Or
     * a third power is winning, in which case the rest stand together: they seek each other
     * out, and offer the leader itself nothing.
     *
     * @param trust in that power, from 0 to 1
     * @param threats this power's threatened territories
     * @param view this power's reading of the game
     * @param help what that power's support would gain this one this turn, in the planner's
     *     units, or 0 if there is nothing worth asking it for
     */
    public Kind chooseProposal(Power p, Beliefs beliefs, double trust, List<Territory> threats,
                               StrategicAssessment view, double help) {
        StrategicAssessment.Outlook outlook = view.outlook(p);
        if (outlook == null || beliefs.getMap().unitsOf(p).isEmpty() || trust < 0.2 || view.isCommonEnemy(p)) {
            return null;
        }
        if (help > 0.0 && trust >= TRUST_FOR_AN_ALLIANCE) {
            return Kind.ALLIANCE;
        }
        Power enemy = view.getCommonEnemy();
        double alarm = enemy == null ? 0.0 : view.dominance(enemy);
        if (outlook.getNear() == 0 && enemy == null) {
            // A power that is nowhere near is neither a danger nor of any use.
            return null;
        }
        boolean stronger = outlook.getCentres() > beliefs.getMap().supplyCount(beliefs.getSelf());
        double desire = (1.0 - aggression) * 0.45 + outlook.getMenace() * 0.6 + (trust - 0.5) * 0.6
            + (stronger ? 0.1 : 0.0) + (threats.isEmpty() ? 0.0 : 0.05) + (enemy == null ? 0.0 : 0.2 + 0.4 * alarm);
        return desire < 0.3 ? null : Kind.NON_AGGRESSION;
    }

    @Override
    public String toString() {
        return name;
    }
}
