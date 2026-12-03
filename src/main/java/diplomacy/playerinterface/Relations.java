package diplomacy.playerinterface;

import diplomacy.model.Agreement;
import diplomacy.model.Kind;
import diplomacy.model.Power;
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the human stands with every other power (Class 07): the agreements made this turn,
 * and how each power has dealt with the human over the game so far. Like the rest of the
 * human's view, it is built only from what this power itself agreed to and what the Logger
 * reported to it, so it holds nothing an AI Player in the same seat would not know.
 */
final class Relations {
    /** How a power and the human have kept their agreements with each other so far. */
    static final class Record {
        private int kept;
        private int brokenByThem;
        private int brokenByMe;
        private int brokenByBoth;

        Record() { }

        private Record(Record other) {
            kept = other.kept;
            brokenByThem = other.brokenByThem;
            brokenByMe = other.brokenByMe;
            brokenByBoth = other.brokenByBoth;
        }

        /** Agreements with this power that were kept. */
        int getKept() { return kept; }

        /** Agreements this power broke. */
        int getBrokenByThem() { return brokenByThem; }

        /** Agreements with this power that the human broke. */
        int getBrokenByMe() { return brokenByMe; }

        /** Agreements both broke in the same turn. */
        int getBrokenByBoth() { return brokenByBoth; }

        boolean isEmpty() {
            return kept + brokenByThem + brokenByMe + brokenByBoth == 0;
        }
    }

    private Power self;
    private final List<Agreement> current = new ArrayList<>();
    private final Map<Power, Record> records = new LinkedHashMap<>();
    /** The powers that broke an agreement with the human in the turn last reported on. */
    private final List<Power> lastBreakers = new ArrayList<>();

    /** Starts afresh for a new game. */
    void start(Power self, List<Power> powers) {
        this.self = self;
        current.clear();
        records.clear();
        lastBreakers.clear();
        for (Power power : powers) {
            if (!power.equals(self)) {
                records.put(power, new Record());
            }
        }
    }

    /** A new turn's negotiations begin: agreements last one turn, so the list starts empty. */
    void newTurn() {
        current.clear();
    }

    /** The human and another power agreed on something. from is whoever proposed it. */
    void made(int turn, Power from, Power to, Kind kind, SupportRequest support) {
        current.add(new Agreement("r" + (current.size() + 1), turn, from, to, kind, support, Status.PENDING));
    }

    /** The Logger reported that an agreement was broken during negotiation: the matching one no longer stands. */
    void broken(Agreement notice) {
        if (self == null || !notice.involves(self)) {
            return;
        }
        Power partner = notice.partnerOf(self);
        for (Agreement agreement : current) {
            if (agreement.getKind() == notice.getKind() && agreement.involves(partner)
                    && agreement.getStatus() == Status.PENDING) {
                agreement.setStatus(Status.BROKEN);
                agreement.setBrokenBy(notice.getBrokenBy());
                agreement.setNote(notice.getNote());
                agreement.setBrokenIn(notice.getBrokenIn());
                return;
            }
        }
    }

    /** The Logger reported how a turn's agreements ended: each one goes on the record of the power it was with. */
    void reported(List<Agreement> kept, List<Agreement> broken) {
        lastBreakers.clear();
        if (self == null) {
            return;
        }
        for (Agreement agreement : kept) {
            if (agreement.involves(self)) {
                record(agreement.partnerOf(self)).kept++;
            }
        }
        for (Agreement agreement : broken) {
            if (!agreement.involves(self)) {
                continue;
            }
            Power partner = agreement.partnerOf(self);
            Power by = agreement.getBrokenBy();
            if (by == null) {
                record(partner).brokenByBoth++;
            } else if (by.equals(self)) {
                record(partner).brokenByMe++;
            } else {
                record(partner).brokenByThem++;
            }
            if (!self.equals(by) && !lastBreakers.contains(partner)) {
                lastBreakers.add(partner);
            }
        }
    }

    private Record record(Power power) {
        return records.computeIfAbsent(power, p -> new Record());
    }

    /** This turn's agreements, as copies. */
    List<Agreement> current() {
        List<Agreement> copies = new ArrayList<>();
        for (Agreement agreement : current) {
            copies.add(agreement.copy());
        }
        return copies;
    }

    /** Every other power's record so far, as copies. */
    Map<Power, Record> records() {
        Map<Power, Record> copies = new LinkedHashMap<>();
        for (Map.Entry<Power, Record> entry : records.entrySet()) {
            copies.put(entry.getKey(), new Record(entry.getValue()));
        }
        return copies;
    }

    /** The powers that broke an agreement with the human in the turn last reported on. */
    List<Power> lastBreakers() {
        return new ArrayList<>(lastBreakers);
    }

    /** Forgets the finished game. */
    void clear() {
        self = null;
        current.clear();
        records.clear();
        lastBreakers.clear();
    }
}
