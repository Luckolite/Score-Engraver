package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.scoreengraver.Score.*;

/** One written attack. Coordinates are relative to the rhythmic column and staff top. */
record Chord(Event event, List<Head> heads, int group, int direction, double size, double high, double low,
             double left, double right, double before, double after, double shift) {
    static final double STANDARD_RADIUS = Notehead.radius(Notehead.NORMAL.glyph(4));
    static final double STEM_WIDTH = .12;
    static final double STEM_OFFSET = Notehead.NORMAL.printedRadius(4) - STEM_WIDTH / 2;
    // Stem left edge to outer flag contour, in staff spaces.
    static final double FLAG_WIDTH = 1.116;
    static final double DOT_ADVANCE = .55;
    static final double FLAG_GAP = 2.4;
    static final double SECOND_GAP = 2 * STEM_OFFSET;

    static double stemOffset(Event note) {
        return note.style().head().printedRadius(note.headValue()) - STEM_WIDTH / 2;
    }

    // Extra half-width beyond the standard rest column, in staff spaces.
    static double restBearing(Event e) {
        if (e.style().headType() == HeadType.MAXIMA) return .212;
        return switch (e.value()) {
            case 32 -> .176;
            case 64 -> .296;
            case 128 -> .42;
            case 256 -> .532;
            case 512 -> .658;
            case 1024 -> .786;
            default -> 0;
        };
    }

    static double extraRadius(Event e) {
        return e.step() == null ? restBearing(e) : Math.max(0, e.style().head().inkRadius(e.headValue()) - STANDARD_RADIUS);
    }

    // A standard dotted attack already reserves the dot column. Only wider
    // heads (for example whole notes) need extra rhythmic space.
    static double dotReserve(Event e) {
        return e.step() == null ? restBearing(e) : Math.max(0, e.style().head().inkRadius(e.headValue())
                - Notehead.NORMAL.printedRadius(4));
    }

    static double signClearance(Event e, double y, Bar bar) {
        boolean ledger = y <= bar.ruleInset() - 1 || y >= bar.firstLowerLedger();
        return extraRadius(e) + (ledger && e.printedLedger() ? .2 : 0);
    }
    private record Attack(String voice, Time onset, int grace) {}
    record Head(int index, double offset, double y, double accidental, double dotShift, double dotY, boolean shared) {
        double dotX(Chord chord, int number) {
            return chord.right + dotShift + (.95 + extraRadius(chord.event) + number * DOT_ADVANCE) * chord.size;
        }
    }

    double origin(double column) { return column + shift + event.style().placement().chord().x(); }

    Chord moveRest(double y) {
        double dotY = event.style().placement().dotSide().row(y);
        var moved = heads.stream().map(h -> new Head(h.index, 0, y, 0, 0, dotY, false)).toList();
        return new Chord(event, moved, group, direction, size, y, y, left, right, before, after, shift);
    }

    Chord displace(double dx, List<Integer> shared) {
        var moved = heads.stream().map(h -> new Head(h.index, h.offset, h.y, h.accidental,
                h.dotShift, h.dotY, dx == 0 && shared.contains(h.index))).toList();
        return new Chord(event, moved, group, direction, size, high, low, left, right, before, after + dx, dx);
    }

    Chord withMarks(List<Head> updated, double leading, double trailing) {
        return new Chord(event, updated, group, direction, size, high, low, left, right,
                Math.max(before, leading), Math.max(after, trailing), shift);
    }

    static List<Chord> plan(Bar bar) { return plan(bar, null); }

    static List<Chord> plan(Bar bar, Set<Time> upFlags) { return plan(bar, upFlags, null); }

    static List<Chord> plan(Bar bar, Set<Time> upFlags, Map<Integer, Integer> sides) {
        Map<Attack, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < bar.events().size(); i++) {
            Event e = bar.events().get(i);
            var attack = new Attack(e.voice(), e.onset(), e.graceIndex());
            groups.computeIfAbsent(attack, k -> new ArrayList<>()).add(i);
        }
        List<Chord> result = new ArrayList<>();
        var plan = new BeamPlan();
        var voices = new VoicePlan(bar);
        for (var indices : groups.values()) result.add(place(bar, indices, plan, voices, sides));
        if (!bar.tab()) clearFlags(bar, result, upFlags);
        voices.resolve(bar, result);
        return result;
    }

    private static void clearFlags(Bar bar, List<Chord> chords, Set<Time> upFlags) {
        int[] members = null;
        for (int i = 0; i < chords.size(); i++) {
            Chord chord = chords.get(i);
            Event e = chord.event;
            if (e.style().placement().stemless() || chord.direction < 0 || e.value() < 8 || e.step() == null || e.style().bridge() != null
                    || !e.visible()) continue;
            // The next attack can complete a beam even when this note has no beam tags.
            if (members == null) {
                members = new int[chords.size()];
                for (Chord other : chords) members[other.group]++;
            }
            if (members[chord.group] != 1) continue;
            if (upFlags != null && !e.grace()) upFlags.add(e.onset());
            if (chord.after > chord.right) chords.set(i, chord.clearFlag(bar));
        }
    }

    Event stemNote(Bar bar) {
        for (Head head : heads) {
            Event note = bar.events().get(head.index);
            if (note.visible()) return note;
        }
        return event;
    }

    private Chord clearFlag(Bar bar) {
        double edge = event.style().placement().stem().x()
                + (stemOffset(stemNote(bar)) - STEM_WIDTH / 2 + FLAG_WIDTH + .22) * size;
        double shiftDots = 0;
        for (Head h : heads) {
            Event note = bar.events().get(h.index);
            Placement p = note.style().placement();
            if (note.visible() && note.printedDots() > 0 && p.dots().isEmpty())
                shiftDots = Math.max(shiftDots, edge - p.head().x() - h.dotX(this, 0));
        }
        if (shiftDots == 0) return this;
        var moved = new ArrayList<Head>(heads.size());
        for (Head h : heads) {
            Event note = bar.events().get(h.index);
            moved.add(note.style().placement().dots().isEmpty()
                    ? new Head(h.index, h.offset, h.y, h.accidental, shiftDots, h.dotY, h.shared) : h);
        }
        return withMarks(moved, before, after + shiftDots);
    }

    static double height(Bar bar, Event note) {
        if (bar.tab()) {
            if (note.step() == null) return bar.height() / 2;
            Fret fret = note.style().fret();
            if (fret == null || fret.string() > bar.tabLines())
                throw new IllegalArgumentException("Missing or out-of-range TAB string");
            return bar.tabStyle().position(fret.string(), bar.tabLines());
        }
        Integer fixed = note.style().placement().fixedLine();
        if (fixed != null) return bar.ruleInset() + fixed * .5;
        Integer step = note.step() == null ? note.style().placement().restStep() : note.step();
        if (step == null) {
            double middle = Math.ceil(bar.height() / 2);
            return note.headValue() == 1 ? Math.max(0, middle - 1) : middle;
        }
        return 4 - .5 * (step - bar.at(note.onset()).clef().bottomStep());
    }

    static boolean splitUnison(Event a, Event b) {
        return b.visible() && a.step() != null && a.step().equals(b.step())
                && !a.style().unpitched() && !b.style().unpitched()
                && (a.alteration() != b.alteration()
                || !java.util.Objects.equals(a.style().headLabel(), b.style().headLabel()));
    }

    private static Chord place(Bar bar, List<Integer> indices, BeamPlan plan, VoicePlan voices,
                               Map<Integer, Integer> sides) {
        List<Event> notes = bar.events();
        Event first = notes.get(indices.get(0));
        double high = Double.POSITIVE_INFINITY, low = Double.NEGATIVE_INFINITY, size = 0;
        boolean contourChord = false;
        for (int i : indices) {
            Event e = notes.get(i);
            if (!e.visible()) continue;
            // The largest visible member determines the shared shaft and beam size.
            size = Math.max(size, e.chordScale());
            if (indices.size() > 1 && !contourChord)
                contourChord = HeadContour.glyph(e.style().head().glyph(e.headValue())) != null;
            if (!Double.isFinite(high)) first = e;
            // The stroke belongs to the chord even if only an inner MusicXML note carries it.
            else if (first.style().tremolo() == null && e.style().tremolo() != null)
                first = first.withTremolo(e.style().tremolo());
            double y = height(bar, e);
            high = Math.min(y, high);
            low = Math.max(y, low);
        }
        // At the middle line an isolated note with an unbeamed, unflagged stem points down.
        boolean middleNote = high == 2 && low == 2
                && (first.value() == 2 || first.value() == 4 || first.style().headType().longStem()) && !bar.tab();
        boolean up = first.grace() || !middleNote && high + low >= 4;
        int preferred = bar.tab() ? bar.tabStyle().direction() : voices.direction(first, up ? 1 : -1);
        BeamPlan.Member member = plan.add(first, preferred, bar);
        int direction = sides == null ? member.direction() : sides.getOrDefault(member.group(), member.direction());
        if (size == 0) size = first.chordScale();
        // Start at the stem base and alternate sides for each run of seconds.
        if (indices.size() > 1)
            indices.sort(Comparator.comparingDouble(i -> -direction * height(bar, notes.get(i))));
        List<Head> heads = new ArrayList<>(indices.size());
        var lanes = new Accidentals.Columns();
        var dots = new HashSet<Double>();
        double previous = Double.NaN, left = 0, right = 0, after = 0;
        double opening = 0, closing = 0, accidentalOffsetReserve = 0;
        boolean shifted = false;
        Event prior = null, base = null;
        for (int j = 0; j < indices.size(); j++) {
            int i = indices.get(j);
            Event note = notes.get(i);
            double y = height(bar, note);
            Placement placement = note.style().placement();
            if (!note.visible()) {
                double dotY = placement.dotSide().row(y);
                if (note.printedDots() > 0) {
                    while (!dots.add(dotY)) dotY += placement.dotSide().step(direction);
                    after = Math.max(after, size * (dotReserve(note) + DOT_ADVANCE * note.printedDots()));
                }
                heads.add(new Head(i, 0, y, 0, 0, dotY, false));
                continue;
            }
            var parentheses = note.style().parentheses();
            if (parentheses.left()) opening = Math.max(opening, HeadParentheses.PAD * note.headScale());
            if (parentheses.right()) closing = Math.max(closing, HeadParentheses.PAD * note.headScale());
            // An explicit side moves only this head, leaving adjacent seconds in their own lanes.
            // A chromatic unison in one chord straddles the stem. Place the
            // right head first so its sign occupies the nearest accidental lane.
            if (prior != null && splitUnison(prior, note)) shifted = direction < 0;
            else if (j + 1 < indices.size() && splitUnison(note, notes.get(indices.get(j + 1)))) shifted = direction > 0;
            else shifted = !shifted && Math.abs(y - previous) == .5;
            if (base == null) base = note;
            prior = note;
            boolean opposite = switch (placement.headSide()) {
                case AUTO -> shifted;
                case LEFT -> direction < 0;
                case RIGHT -> direction > 0;
            };
            previous = y;
            double offset = headOffset(note, base, opposite, direction, size);
            if (contourChord && placement.headSide() == HeadSide.AUTO && !heads.isEmpty()) {
                double shaft = base.style().placement().chord().x() + direction * stemOffset(base) * size;
                double cost = exceptionalCost(note, offset, y, heads, notes, direction, shaft);
                if (cost > 0) {
                    double alternative = headOffset(note, base, !opposite, direction, size);
                    if (exceptionalCost(note, alternative, y, heads, notes, direction, shaft) + .02 < cost) {
                        offset = alternative;
                        shifted = !opposite;
                    }
                }
            }
            left = Math.min(left, offset);
            right = Math.max(right, offset);
            double sign = bar.tab() || note.style().placement().fixedLine() != null || note.accidental().isEmpty()
                    ? 0 : lanes.place(y + note.sign().offset().y(), note.sign(), signClearance(note, y, bar)) * size;
            if (sign != 0) accidentalOffsetReserve = Math.max(accidentalOffsetReserve, -note.sign().offset().x());
            double dotY = placement.dotSide().row(y);
            if (note.printedDots() > 0) {
                int step = placement.dotSide().step(direction);
                while (!dots.add(dotY)) dotY += step;
                for (int dot = 0; dot < note.printedDots(); dot++)
                    after = Math.max(after, size * (dotReserve(note) + DOT_ADVANCE * (dot + 1)) + placement.dot(dot).x());
            }
            heads.add(new Head(i, offset, y, sign, 0, dotY, false));
        }
        if (first.step() == null && first.visible()) {
            double bearing = restBearing(first) * size;
            after = Math.max(after, bearing);
            left -= bearing;
        }
        if ((opening > 0 || closing > 0) && right > left) {
            // Allow nested parentheses on two individually marked seconds.
            if (opening > 0) opening += .5 * size;
            if (closing > 0) closing += .5 * size;
        }
        double before = -left + lanes.width() * size + opening + accidentalOffsetReserve;
        after += closing;
        return new Chord(first, heads, member.group(), direction, size, high, low, left, right, before, right + after, 0);
    }
    private static double headOffset(Event note, Event base, boolean opposite, int direction, double size) {
        // Whole notes have no shared stem and need the full head width.
        // Align mixed head widths to the same shaft, even on the normal side.
        double offset = !note.stemmedValue()
                ? (opposite ? 1.24 + 2 * extraRadius(note) : 0)
                : stemOffset(base) + (opposite ? 1 : -1) * stemOffset(note);
        offset *= direction * size;
        if (note.stemmedValue() && note.headScale() != size) {
            // Keep the outer edge of an individually reduced head on the common stem.
            offset += direction * (opposite ? -1 : 1) * (size - note.headScale())
                    * note.style().head().printedRadius(note.headValue());
        }
        return offset;
    }

    private static double exceptionalCost(Event note, double offset, double y, List<Head> heads,
                                          List<Event> notes, int direction, double shaft) {
        int code = note.style().head().glyph(note.headValue(), direction);
        double scale = note.headScale() * Notehead.opticalScaleForGlyph(code);
        double cost = 0;
        for (Head head : heads) {
            Event other = notes.get(head.index);
            if (!other.visible()) continue;
            int otherCode = other.style().head().glyph(other.headValue(), direction);
            double otherScale = other.headScale() * Notehead.opticalScaleForGlyph(otherCode);
            cost += HeadContour.chordOverlap(code, scale, offset + note.style().placement().headX(),
                    y + note.style().placement().headY(), otherCode, otherScale,
                    head.offset + other.style().placement().headX(), head.y + other.style().placement().headY(), shaft);
        }
        return cost;
    }

}
