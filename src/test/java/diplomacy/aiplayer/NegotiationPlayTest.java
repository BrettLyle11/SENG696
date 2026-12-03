package diplomacy.aiplayer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Whole games of AI Players negotiating and giving orders, played around a Table without any
 * messaging and counted. They show what the negotiation rules add up to over a game: that
 * alliances are made for the sake of a support and followed by the request for it, that
 * support asked for is mostly agreed and support agreed is given, and that deceitful
 * personalities make promises they do not mean to keep while the others never do.
 */
class NegotiationPlayTest {
    static final PersonalityProfile DIPLOMAT = new PersonalityProfile("Diplomat", 0.3, 0.9, 0.15, 0.3);
    static final PersonalityProfile WARMONGER = new PersonalityProfile("Warmonger", 0.9, 0.35, 0.5, 0.8);
    static final PersonalityProfile OPPORTUNIST = new PersonalityProfile("Opportunist", 0.6, 0.2, 0.2, 0.6);
    static final PersonalityProfile GUARDIAN = new PersonalityProfile("Guardian", 0.15, 0.8, 0.15, 0.1);
    static final PersonalityProfile LOYALIST = new PersonalityProfile("Loyalist", 0.5, 0.98, 0.25, 0.4);
    static final PersonalityProfile GAMBLER = new PersonalityProfile("Gambler", 0.7, 0.5, 0.3, 0.95);
    static final PersonalityProfile SCHEMER = new PersonalityProfile("Schemer", 0.6, 0.05, 0.15, 0.6);

    /** The five personalities a game starts with by default, and one more. */
    static final PersonalityProfile[] MIXED = {DIPLOMAT, WARMONGER, OPPORTUNIST, GUARDIAN, LOYALIST, GAMBLER};
    static final PersonalityProfile[] WITH_A_SCHEMER = {DIPLOMAT, WARMONGER, SCHEMER, GUARDIAN, LOYALIST, GAMBLER};
    /** Personalities with a loyalty of a half or more: none of them has any deceit. */
    static final PersonalityProfile[] HONEST = {DIPLOMAT, GUARDIAN, LOYALIST, GAMBLER, DIPLOMAT, LOYALIST};

    /** How many games each count is taken over. Run with -Dnegotiation.games=40 for steadier figures. */
    private static final int GAMES = Integer.getInteger("negotiation.games", 16);
    private static final int TURNS = 20;

    static Table.Tally play(PersonalityProfile[] profiles, int games) {
        Table.Tally tally = new Table.Tally();
        for (long seed = 0; seed < games; seed++) {
            new Table(seed, profiles, tally).play(TURNS);
        }
        return tally;
    }

    @Test
    void alliancesAreMadeForASupportAndFollowedByTheRequestForIt() {
        Table.Tally tally = play(MIXED, GAMES);
        System.out.println("Mixed personalities: " + tally);

        assertTrue(tally.alliancesMade >= 5 * GAMES, "alliances should be a regular thing: " + tally);
        assertTrue(tally.alliancesWithARequest >= 0.9 * tally.alliancesMade,
            "nearly every alliance should be followed by a request for support: " + tally);
    }

    @Test
    void supportIsAskedForOftenAndWhatIsPromisedIsGiven() {
        Table.Tally tally = play(MIXED, GAMES);

        assertTrue(tally.supportAsked >= 15 * GAMES, "support should be asked for most turns: " + tally);
        assertTrue(tally.supportAgreed >= 0.5 * tally.supportAsked, "and agreed more often than not: " + tally);
        // What is promised and not given is, almost all of it, promised to trick.
        assertTrue(tally.supportGiven >= 0.85 * tally.supportAgreed, "and given once it is agreed: " + tally);
        assertTrue(tally.refusedByAnAlly <= 0.25 * tally.alliancesMade, "allies should seldom have to refuse: " + tally);
    }

    @Test
    void deceitfulPersonalitiesMakePromisesToBreakThem() {
        Table.Tally mixed = play(MIXED, GAMES);
        assertTrue(mixed.feigned >= 2 * GAMES, "the Opportunist and the Warmonger should play tricks: " + mixed);
        assertTrue(mixed.feignedAndBroken >= 0.9 * mixed.feigned, "and go through with them: " + mixed);

        Table.Tally schemer = play(WITH_A_SCHEMER, GAMES);
        System.out.println("With a Schemer: " + schemer);
        assertTrue(schemer.feigned >= 2 * GAMES, "so should the Schemer: " + schemer);
    }

    @Test
    void personalitiesWithoutDeceitNeverMakeAFalsePromise() {
        Table.Tally tally = play(HONEST, GAMES);
        System.out.println("Honest personalities: " + tally);

        assertEquals(0, tally.feigned, tally.toString());
        assertTrue(tally.alliancesWithARequest >= 0.9 * tally.alliancesMade, tally.toString());
        assertTrue(tally.supportGiven >= 0.9 * tally.supportAgreed, tally.toString());
    }

    @Test
    void negotiationIsDeterministic() {
        assertEquals(play(MIXED, 3).toString(), play(MIXED, 3).toString());
    }
}
