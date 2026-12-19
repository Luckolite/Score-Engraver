package org.scoreengraver;

import java.util.List;

/** Sounding time and written duration are independent, particularly for tuplets. */
public record Score(List<List<Bar>> staves) {
    public Score {
        staves = staves.stream().map(List::copyOf).toList();
        if (staves.isEmpty() || staves.get(0).isEmpty()
                || staves.stream().mapToInt(List::size).distinct().count() != 1)
            throw new IllegalArgumentException("Expected aligned, nonempty staves");
    }

    public record Time(long numerator, long denominator) implements Comparable<Time> {
        public static final Time ZERO = new Time(0, 1);

        public Time {
            if (denominator <= 0 || numerator == Long.MIN_VALUE) throw new IllegalArgumentException();
            long a = Math.abs(numerator), b = denominator;
            while (b != 0) {
                long remainder = a % b;
                a = b;
                b = remainder;
            }
            numerator /= a;
            denominator /= a;
        }

        public Time plus(Time t) {
            return new Time(Math.addExact(Math.multiplyExact(numerator, t.denominator),
                    Math.multiplyExact(t.numerator, denominator)), Math.multiplyExact(denominator, t.denominator));
        }

        @Override public int compareTo(Time t) {
            return Long.compare(Math.multiplyExact(numerator, t.denominator),
                    Math.multiplyExact(t.numerator, denominator));
        }

        public double quarters() { return (double) numerator / denominator; }
    }

    public record Bar(int bottomStep, int clefGlyph, int clefLine, int fifths, int beats,
                      int unit, boolean newSystem, List<Event> events) {
        public Bar { events = Accidentals.resolve(events, fifths); }
    }

    /** Step is diatonic from C0. A null step denotes a rest. */
    public record Event(Time onset, Time duration, String voice, Integer step, int alter,
                        String accidental, int value, int dots, int stem, boolean grace,
                        int graceIndex, boolean visible, List<String> beams, List<String> marks) {
        public Event {
            beams = List.copyOf(beams);
            marks = List.copyOf(marks);
        }
    }
}
