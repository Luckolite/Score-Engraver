package org.scoreengraver;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import static org.scoreengraver.Score.*;

/** Decide a shared stem side before placing displaced heads, articulations and curves. */
final class BeamPlan {
    private static final Time EIGHTH = new Time(1, 2);
    private static final Time BEFORE_MIDDLE = new Time(3, 2);
    private static final Time AFTER_MIDDLE = new Time(5, 2);
    private record Lane(String voice, Time graceOnset, boolean afterGrace) {}
    /** Distinct half-space positions break a symmetric extremal-pitch tie. */
    static final class StaffPositions {
        private long[] lines = new long[4];
        private int count;
        private long sum;

        void add(long line) {
            for (int i = 0; i < count; i++) if (lines[i] == line) return;
            if (count == lines.length) lines = Arrays.copyOf(lines, count * 2);
            lines[count++] = line;
            sum += line;
        }

        void addAll(StaffPositions other) {
            for (int i = 0; i < other.count; i++) add(other.lines[i]);
        }

        boolean lowerHeavy() { return sum > 0; }
    }

    /** All attacks of a beam share one stem-side calculation before heads are laid out. */
    static final class Member {
        private final int group, fallback;
        private double above, below;
        private int authored, count, drumStem, voiceStem;
        private StaffPositions positions;

        Member(int group, int fallback) {
            this.group = group;
            this.fallback = fallback;
        }

        int group() { return group; }

        void include(double high, double low, StaffPositions positions, int authored, int drumStem, boolean balance, int voiceStem) {
            if (count++ == 0) this.drumStem = drumStem;
            if (this.authored == 0) this.authored = authored;
            if (this.voiceStem == 0) this.voiceStem = voiceStem;
            if (!balance) return;
            above = Math.max(above, -high);
            below = Math.max(below, low);
            if (this.positions == null) this.positions = positions;
            else this.positions.addAll(positions);
        }

        int direction() {
            if (authored != 0) return authored;
            // Any overlapping voice attack determines the single shared beam side.
            if (voiceStem != 0) return voiceStem;
            if (count > 1 && drumStem != 0) return drumStem;
            if (positions == null) return fallback;
            if (Math.abs(below - above) > 1e-8) return below > above ? 1 : -1;
            return positions.lowerHeavy() ? 1 : -1;
        }
    }

    private record Previous(Event event, Member member) {}

    private final Map<Lane, Previous> active = new HashMap<>();
    private int sequence;

    static boolean markedRest(Event event) {
        if (event.step() != null || !event.visible() || event.value() < 8) return false;
        return switch (event.style().mode()) {
            case START, JOIN, BREAK_SECONDARY, BREAK_TERTIARY -> true;
            case SINGLE -> false;
            case AUTO -> !event.beams().isEmpty();
        };
    }

    Member add(Event event, int direction, Bar bar) {
        var lane = new Lane(event.voice(), event.grace() ? event.onset() : null, event.style().afterGrace());
        if (event.style().placement().stemless()) {
            active.remove(lane);
            return new Member(sequence++, direction);
        }
        Previous previous = active.get(lane);
        // Native scores mark just the first chord. MusicXML marks both ends.
        // Never pair across a rest, a voice change, or a gap in musical time.
        var tremolo = event.style().tremolo();
        if (previous != null && startsPair(previous.event)) {
            active.remove(lane);
            Event start = previous.event;
            if (endsPair(start, event) && start.onset().plus(start.duration()).equals(event.onset()))
                return previous.member;
            previous = null;
        }
        if (tremolo != null && tremolo.kind() == Tremolo.Kind.STOP) {
            active.remove(lane);
            return new Member(sequence++, direction);
        }
        if (startsPair(event)) {
            Member member = new Member(sequence++, direction);
            active.put(lane, new Previous(event, member));
            return member;
        }
        String beam = event.beams().isEmpty() ? "" : event.beams().get(0);
        boolean rest = markedRest(event);
        boolean eligible = event.visible() && (event.step() != null || rest) && event.value() >= 8
                && event.style().bridge() == null;
        boolean join = eligible && previous != null && !beam.equals("begin")
                && compatible(previous.event, event, bar);
        if (!join && rest && event.stem() == 0) {
            // A leading rest borrows the following attack's stem side.
            for (Event next : bar.events()) {
                if (next.onset().compareTo(event.onset()) <= 0 || !next.voice().equals(event.voice())
                        || !next.visible() || next.grace() || next.step() == null) continue;
                if (next.stem() != 0) direction = next.stem();
                else if (!bar.tab()) direction = Chord.height(bar, next) >= 2 * bar.pitchedSpacing() ? 1 : -1;
                break;
            }
        }
        Member member = join ? previous.member : new Member(sequence++, direction);
        if (eligible && !beam.equals("end")) active.put(lane, new Previous(event, member));
        else active.remove(lane);
        return member;
    }

    static boolean endsPair(Event start, Event event) {
        var mark = event.style().tremolo();
        return event.visible() && event.step() != null && event.style().bridge() == null
                && (mark == null ? start.style().tremolo().kind() == Tremolo.Kind.PAIR
                        : mark.kind() == Tremolo.Kind.STOP);
    }

    private static boolean startsPair(Event event) {
        var tremolo = event.style().tremolo();
        return tremolo != null && tremolo.paired() && event.visible()
                && event.style().bridge() == null && event.step() != null;
    }

    private static boolean compatible(Event a, Event b, Bar bar) {
        if (a.style().mode() == BeamMode.SINGLE) return false;
        switch (b.style().mode()) {
            case START, SINGLE -> { return false; }
            case JOIN, BREAK_SECONDARY, BREAK_TERTIARY -> { return true; }
            default -> { }
        }
        if (a.style().mode() != BeamMode.AUTO) return true;
        if (!a.beams().isEmpty() || !b.beams().isEmpty())
            return !a.beams().isEmpty() && !b.beams().isEmpty();
        if (!a.onset().plus(a.duration()).equals(b.onset())) return false;
        Meter meter = bar.at(a.onset()).meter();
        if (!meter.equals(bar.at(b.onset()).meter())) return false;
        // A compact tuplet can straddle a beat inside a larger subdivision.
        // Preserve its beam after checking explicit breaks and written beam tags.
        for (Tuplet span : bar.tuplets())
            if (span.contains(a) && span.contains(b) && span.end().compareTo(span.start().plus(new Time(1, 1))) <= 0)
                return true;
        if (!meter.groups().isEmpty()) {
            long first = beat(a.onset(), meter.unit(), 1), next = beat(b.onset(), meter.unit(), 1);
            int boundary = 0;
            for (int group : meter.groups()) {
                boundary += group;
                if (first < boundary) return next < boundary;
            }
            return false;
        }
        // Paired dotted eighths can carry a syncopation across the half-bar.
        if (meter.beats() == 4 && meter.unit() == 4 && a.value() == 8 && b.value() == 8
                && a.dots() == 1 && b.dots() == 1 && a.onset().equals(BEFORE_MIDDLE)
                && b.onset().equals(new Time(9, 4))) return true;
        // A sustained attack crossing the pulse leaves no chord on which to break the beam.
        if (meter.beats() == 4 && meter.unit() == 4 && a.value() == 8 && b.onset().denominator() != 1
                && beat(a.onset(), 4, 2) == beat(b.onset(), 4, 2)) return true;
        if (meter.unit() == 4 && a.value() == 8 && b.value() == 8 && b.onset().denominator() == 1) {
            long quarter = b.onset().numerator();
            if (meter.beats() == 4 && quarter % 2 == 1 && regularEighths(bar, b, quarter - 1, 4)) return true;
            // Five quarter beats conventionally divide into a long pulse and a short one.
            if (meter.beats() == 5 && quarter != 3
                    && regularEighths(bar, b, quarter < 3 ? 0 : 3, quarter < 3 ? 6 : 4)) return true;
        }
        int pulse = meter.beats() % 3 == 0 && meter.unit() >= 8 ? 3 : 1;
        return beat(a.onset(), meter.unit(), pulse) == beat(b.onset(), meter.unit(), pulse);
    }

    // A rest may bookend the group. In common time a syncopation
    // spanning the half-bar boundary also occupies its outer eighth.
    private static boolean regularEighths(Bar bar, Event middle, long start, int count) {
        int found = 0;
        for (Event e : bar.events()) {
            if (!e.voice().equals(middle.voice()) || e.grace()) continue;
            if (count == 4 && e.duration().compareTo(EIGHTH) > 0) {
                if (start == 0 && e.onset().equals(BEFORE_MIDDLE)) found |= 1 << 3;
                if (start == 2 && e.onset().plus(e.duration()).equals(AFTER_MIDDLE)) found |= 1;
                continue;
            }
            if (e.value() != 8 || e.style().mode() != BeamMode.AUTO
                    || !e.beams().isEmpty() || !e.duration().equals(EIGHTH)) continue;
            if (2 % e.onset().denominator() != 0) continue;
            long i = e.onset().numerator() * (2 / e.onset().denominator()) - start * 2;
            if (i >= 0 && i < count && (i == 0 || i == count - 1 || e.step() != null)) found |= 1 << i;
        }
        return found == (1 << count) - 1;
    }

    private static long beat(Time time, int unit, int pulse) {
        try {
            return Math.multiplyExact(time.numerator(), unit) / Math.multiplyExact(time.denominator(), 4L * pulse);
        } catch (ArithmeticException overflow) {
            return JavaCompat.longExact(BigInteger.valueOf(time.numerator()).multiply(BigInteger.valueOf(unit))
                    .divide(BigInteger.valueOf(time.denominator()).multiply(BigInteger.valueOf(4L * pulse))));
        }
    }
}
