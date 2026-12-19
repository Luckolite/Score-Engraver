package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import static org.scoreengraver.Score.*;

/** Decide a shared stem side before placing displaced heads, articulations and curves. */
final class BeamPlan {
    private record Lane(String voice, Time graceOnset) {}
    record Member(int group, int direction) {}
    private record Previous(Event event, Member member) {}

    private final Map<Lane, Previous> active = new HashMap<>();
    private int sequence;

    Member add(Event event, int direction, Bar bar) {
        var lane = new Lane(event.voice(), event.grace() ? event.onset() : null);
        Previous previous = active.get(lane);
        String beam = event.beams().isEmpty() ? "" : event.beams().get(0);
        boolean eligible = event.visible() && event.step() != null && event.value() >= 8
                && event.style().bridge() == null;
        boolean join = eligible && previous != null && !beam.equals("begin")
                && compatible(previous.event, event, bar);
        Member member = join ? previous.member : new Member(sequence++, direction);
        if (eligible && !beam.equals("end")) active.put(lane, new Previous(event, member));
        else active.remove(lane);
        return member;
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

    // An eighth rest can replace the first or last attack of a half-bar group.
    private static boolean regularEighths(Bar bar, Event middle, long start, int count) {
        Time half = new Time(1, 2);
        int found = 0;
        for (Event e : bar.events()) {
            if (!e.voice().equals(middle.voice()) || e.grace() || e.value() != 8
                    || e.style().mode() != BeamMode.AUTO || !e.beams().isEmpty() || !e.duration().equals(half)) continue;
            if (2 % e.onset().denominator() != 0) continue;
            long i = e.onset().numerator() * (2 / e.onset().denominator()) - start * 2;
            if (i >= 0 && i < count && (i == 0 || i == count - 1 || e.step() != null)) found |= 1 << i;
        }
        return found == (1 << count) - 1;
    }

    private static long beat(Time time, int unit, int pulse) {
        return Math.multiplyExact(time.numerator(), unit) / Math.multiplyExact(time.denominator(), 4L * pulse);
    }
}
