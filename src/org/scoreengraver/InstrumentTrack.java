package org.scoreengraver;

import java.util.NavigableMap;
import java.util.TreeMap;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.Xml.*;

/** Native instrument changes cover every voice and staff of their part. */
final class InstrumentTrack {
    record Interval(int chromatic, int diatonic) {
        static final Interval UNISON = new Interval(0, 0);

        static Interval read(Element instrument) {
            return new Interval(number(instrument, "transposeChromatic", 0),
                    number(instrument, "transposeDiatonic", 0));
        }

        int fifths() { return 12 * diatonic - 7 * chromatic; }
    }

    private record Position(int bar, Time offset) implements Comparable<Position> {
        @Override public int compareTo(Position other) {
            int order = Integer.compare(bar, other.bar);
            return order == 0 ? offset.compareTo(other.offset) : order;
        }
    }

    record Instrument(Interval interval, DrumMap drums) {
        static final Instrument DEFAULT = new Instrument(Interval.UNISON, null);

        static Instrument read(Element instrument, boolean percussion) {
            if (percussion || number(instrument, "useDrumset", 0) != 0)
                return new Instrument(Interval.UNISON, new DrumMap(instrument));
            return new Instrument(Interval.read(instrument), null);
        }

        Interval displayed(boolean concert) { return concert ? Interval.UNISON : interval; }
    }

    private record Change(Instrument instrument, PartNames.Names names) {}
    private final TreeMap<Position, Change> changes = new TreeMap<>();

    void change(int bar, Time offset, Element item) {
        for (Element instrument : children(item, "Instrument"))
            changes.put(new Position(bar, offset), new Change(
                    Instrument.read(instrument, false), PartNames.Names.read(instrument)));
    }

    Instrument at(int bar, Time offset, Instrument initial) {
        var entry = changes.floorEntry(new Position(bar, offset));
        return entry == null ? initial : entry.getValue().instrument;
    }

    // System headers sample the active instrument at the first beat. Later
    // changes take effect at the next bar, with the latest change winning.
    NavigableMap<Integer, PartNames.Names> names() {
        var result = new TreeMap<Integer, PartNames.Names>();
        changes.forEach((position, change) -> {
            int first = position.bar + (position.offset.equals(Time.ZERO) ? 0 : 1);
            result.put(first, change.names);
        });
        return result;
    }
}
