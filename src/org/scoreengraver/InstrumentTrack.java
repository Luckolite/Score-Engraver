package org.scoreengraver;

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

    private final TreeMap<Position, Interval> changes = new TreeMap<>();

    void change(int bar, Time offset, Element item) {
        for (Element instrument : children(item, "Instrument"))
            changes.put(new Position(bar, offset), Interval.read(instrument));
    }

    Interval at(int bar, Time offset, Interval initial) {
        var entry = changes.floorEntry(new Position(bar, offset));
        return entry == null ? initial : entry.getValue();
    }
}
