package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.scoreengraver.Score.*;

/** One written attack. Coordinates are relative to the rhythmic column and staff top. */
record Chord(Event event, List<Head> heads, int group, int direction, double size, double high, double low,
             double left, double right, double before, double after, double shift, double dotOrigin) {
    static final double STANDARD_RADIUS = Notehead.radius(Notehead.NORMAL.glyph(4));
    static final double STEM_WIDTH = StemWidths.STANDARD;
    static final double STEM_OFFSET = Notehead.NORMAL.printedRadius(4) - STEM_WIDTH / 2;
    // Stem left edge to outer flag contour, in staff spaces.
    static final double FLAG_WIDTH = 1.116;
    static final double DOT_ADVANCE = .55;
    static final double FLAG_GAP = 2.4;
    static final double SECOND_GAP = 2 * STEM_OFFSET;

    static double stemWidth(Event note) { return note.style().placement().stemWidth(); }

    static double stemOffset(Event note) { return stemOffset(note, stemWidth(note)); }

    private static double stemOffset(Event note, double width) {
        return note.printedHeadRadius() - width / 2;
    }

    // Extra half-width beyond the standard rest column, in staff spaces.
    static double restOrigin(Event e) { return e.headValue() == 0 ? .25 : .55 + restBearing(e); }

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
        return e.step() == null ? restBearing(e) : Math.max(0, e.inkHeadRadius() - STANDARD_RADIUS);
    }

    // A standard dotted attack already reserves the dot column. Only wider
    // heads (for example whole notes) need extra rhythmic space.
    static double dotReserve(Event e) {
        return e.step() == null ? restBearing(e) : Math.max(0, e.inkHeadRadius()
                - Notehead.NORMAL.printedRadius(4));
    }

    static double signClearance(Event e, double y, Bar bar) {
        Time time = e.onset();
        boolean ledger = y <= bar.ruleInsetAt(time) - bar.ruleSpacing() || y >= bar.firstLowerLedgerAt(time);
        AccidentalSpacing spacing = AccidentalSpacing.of(e);
        double ledgerExtra = spacing.authored() ? Math.max(0, spacing.ledgerGap() - spacing.noteGap()) : .2;
        return extraRadius(e) + (ledger && e.printedLedger() ? ledgerExtra : 0);
    }
    private record Attack(String voice, Time onset, int grace) {}
    private record AttackPlan(List<Integer> indices, Event event, BeamPlan.Member member, double size,
                              double high, double low, boolean contourChord) {}
    record Head(int index, double offset, double y, double accidental, double dotShift, double dotY, boolean shared) {
        double dotX(Chord chord, int number) {
            DotStyle style = DotStyle.of(chord.event);
            return chord.dotOrigin > 0 ? chord.dotOrigin + dotShift + number * style.advance() * chord.size
                    : chord.right + dotShift + (.95 + extraRadius(chord.event) + number * DOT_ADVANCE) * chord.size;
        }
    }

    double origin(double column) { return column + shift + event.style().placement().chord().x(); }

    Chord moveRest(double y, double spacing) {
        double dotY = event.style().placement().dotSide().row(y, spacing);
        var moved = heads.stream().map(h -> new Head(h.index, 0, y, 0, 0, dotY, false)).collect(JavaCompat.immutableList());
        return new Chord(event, moved, group, direction, size, y, y, left, right, before, after, shift, dotOrigin);
    }

    Chord displace(double dx, List<Integer> shared) {
        var moved = heads.stream().map(h -> new Head(h.index, h.offset, h.y, h.accidental,
                h.dotShift, h.dotY, dx == 0 && shared.contains(h.index))).collect(JavaCompat.immutableList());
        return new Chord(event, moved, group, direction, size, high, low, left, right, before, after + dx, dx, dotOrigin);
    }

    Chord withMarks(List<Head> updated, double leading, double trailing) {
        return new Chord(event, updated, group, direction, size, high, low, left, right,
                Math.max(before, leading), Math.max(after, trailing), shift, dotOrigin);
    }

    static List<Chord> plan(Bar bar) { return plan(bar, null); }

    static List<Chord> plan(Bar bar, Set<Time> upFlags) { return plan(bar, upFlags, null); }

    static List<Chord> plan(Bar bar, Set<Time> upFlags, Map<Integer, Integer> sides) {
        return plan(bar, upFlags, sides, List.of());
    }

    static List<Chord> plan(Bar bar, Set<Time> upFlags, Map<Integer, Integer> sides,
                            List<TimedStaffDisplay.Run> runs) {
        return plan(bar, upFlags, sides, runs, Set.of());
    }

    static List<Chord> plan(Bar bar, Set<Time> upFlags, Map<Integer, Integer> sides,
                            List<TimedStaffDisplay.Run> runs, Set<CrossBeamVisibility.Attack> bridgeFlags) {
        Map<Attack, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < bar.events().size(); i++) {
            Event e = bar.events().get(i);
            var attack = new Attack(e.voice(), e.onset(), e.graceIndex());
            groups.computeIfAbsent(attack, k -> new ArrayList<>()).add(i);
        }
        List<Chord> result = new ArrayList<>(groups.size());
        var plan = new BeamPlan();
        var voices = new VoicePlan(bar);
        List<AttackPlan> attacks = new ArrayList<>(groups.size());
        for (var indices : groups.values()) attacks.add(analyze(bar, indices, plan, voices));
        for (var attack : attacks) {
            int direction = attack.member.direction();
            if (sides != null) direction = sides.getOrDefault(attack.member.group(), direction);
            result.add(place(bar, attack, direction));
        }
        if (!bar.tab()) clearFlags(bar, result, upFlags, runs, bridgeFlags);
        voices.resolve(bar, result, runs, bridgeFlags);
        if (bar.tab()) TabRhythm.reserveDots(bar.tabStyle(), result);
        return result;
    }

    private record PrintedGroup(int beam, int run) {}

    /** Group size for each attack, with beam segments split at authored visibility transitions. */
    static int[] groupMembers(List<Chord> chords, List<TimedStaffDisplay.Run> runs) {
        int[] original = new int[chords.size()], members = new int[chords.size()];
        for (Chord chord : chords) original[chord.group]++;
        if (runs.isEmpty()) {
            for (int i = 0; i < chords.size(); i++) members[i] = original[chords.get(i).group];
            return members;
        }
        var printed = new LinkedHashMap<PrintedGroup, Integer>();
        int[] segments = new int[chords.size()];
        for (int i = 0; i < chords.size(); i++) {
            Chord chord = chords.get(i);
            int run = StaffSections.printedRun(runs, chord.event.onset());
            segments[i] = run;
            if (run >= 0) printed.merge(new PrintedGroup(chord.group, run), 1, Integer::sum);
        }
        for (int i = 0; i < chords.size(); i++) {
            int group = chords.get(i).group;
            // A hidden attack can still reserve its original space for print-spacing="yes".
            members[i] = segments[i] < 0 ? original[group] : printed.get(new PrintedGroup(group, segments[i]));
        }
        return members;
    }

    private static void clearFlags(Bar bar, List<Chord> chords, Set<Time> upFlags,
                                   List<TimedStaffDisplay.Run> runs, Set<CrossBeamVisibility.Attack> bridgeFlags) {
        int[] members = null;
        for (int i = 0; i < chords.size(); i++) {
            Chord chord = chords.get(i);
            Event e = chord.event;
            boolean bridgeFlag = !bridgeFlags.isEmpty() && e.style().bridge() != null && bridgeFlags.contains(CrossBeamVisibility.Attack.of(e));
            if (e.style().placement().stemless() || e.value() < 8 || e.step() == null
                    || e.style().bridge() != null && !bridgeFlag || !e.visible()) continue;
            boolean secondaryUp = chord.direction < 0 && chord.doubleStem(bar);
            if (chord.direction < 0 && !secondaryUp) continue;
            // The next attack can complete a beam even when this note has no beam tags.
            if (members == null) members = groupMembers(chords, runs);
            if (members[i] != 1 && !secondaryUp && !bridgeFlag) continue;
            if (upFlags != null && !e.grace()) upFlags.add(e.onset());
            if (chord.after > chord.right) chords.set(i, chord.clearFlag(bar));
        }
    }

    boolean doubleStem(Bar bar) {
        if (event.style().placement().doubleStem()) return true;
        if (heads.size() < 2) return false;
        for (Head head : heads) {
            Event note = bar.events().get(head.index);
            if (note.visible() && note.style().placement().doubleStem()) return true;
        }
        return false;
    }

    Head stemHead(Bar bar, int stemDirection) {
        int start = stemDirection == direction ? 0 : heads.size() - 1;
        int step = stemDirection == direction ? 1 : -1;
        for (int i = start; i >= 0 && i < heads.size(); i += step) {
            Head head = heads.get(i);
            if (bar.events().get(head.index).visible()) return head;
        }
        return null;
    }

    Event stemNote(Bar bar) {
        Head head = stemHead(bar, direction);
        return head == null ? event : bar.events().get(head.index);
    }

    private Chord clearFlag(Bar bar) {
        Event base = bar.events().get(stemHead(bar, 1).index);
        double edge = event.style().placement().stem().x()
                + (stemOffset(base) - stemWidth(base) / 2 + FLAG_WIDTH + .22) * size;
        if (direction < 0 && doubleStem(bar)) edge += stemHead(bar, 1).offset;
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
        Time time = bar.hasLineProfiles() ? bar.printTime(note) : note.onset();
        if (bar.tab()) {
            if (note.step() == null) return bar.heightAt(time) / 2;
            Fret fret = note.style().fret();
            if (fret == null || fret.string() > bar.tabLinesAt(time))
                throw new IllegalArgumentException("Missing or out-of-range TAB string");
            return bar.tabStyle().position(fret.string(), bar.tabLinesAt(time));
        }
        Integer fixed = note.style().placement().fixedLine();
        if (fixed != null) return bar.ruleInsetAt(time) + fixed * .5 * bar.pitchedSpacing();
        Integer step = note.step() == null ? note.style().placement().restStep() : note.step();
        if (step == null) {
            double middle = Math.ceil(bar.pitchedHeightAt(time) / 2.0) * bar.pitchedSpacing();
            return note.headValue() == 1 ? Math.max(0, middle - bar.pitchedSpacing()) : middle;
        }
        return (4 - .5 * (step - bar.at(note.onset()).clef().bottomStep())) * bar.pitchedSpacing();
    }

    static boolean splitUnison(Event a, Event b) {
        if (!b.visible() || a.step() == null || !a.step().equals(b.step())
                || a.style().unpitched() || b.style().unpitched()) return false;
        if (a.alteration() != b.alteration()) return true;
        if (a.style().head() == Notehead.NONE || b.style().head() == Notehead.NONE) return false;
        return a.style().head() != b.style().head() || a.headValue() != b.headValue()
                || a.style().colors().head() != b.style().colors().head()
                || !a.style().parentheses().equals(b.style().parentheses())
                || !java.util.Objects.equals(a.style().headLabel(), b.style().headLabel());
    }

    private static AttackPlan analyze(Bar bar, List<Integer> indices, BeamPlan plan, VoicePlan voices) {
        List<Event> notes = bar.events();
        Event first = notes.get(indices.get(0));
        double high = Double.POSITIVE_INFINITY, low = Double.NEGATIVE_INFINITY, size = 0;
        double pitchHigh = Double.POSITIVE_INFINITY, pitchLow = Double.NEGATIVE_INFINITY;
        double spacing = bar.pitchedSpacing(), middle = 2 * spacing;
        var positions = new BeamPlan.StaffPositions();
        int authored = 0;
        boolean contourChord = false;
        int drumStem = 0;
        double drumTop = Double.POSITIVE_INFINITY;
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
            if (e.step() != null) {
                double relative = y - middle;
                pitchHigh = Math.min(pitchHigh, relative);
                pitchLow = Math.max(pitchLow, relative);
                positions.add(Math.round(2 * relative / spacing));
                if (authored == 0) authored = e.stem();
                int preference = e.style().beamShape().drumStem();
                if (preference != 0 && y < drumTop) {
                    drumTop = y;
                    drumStem = preference;
                }
            }
        }
        boolean conventional = !bar.tab() && bar.linesAt(first.onset()) == 5 && first.step() != null;
        boolean middleNote = high == middle && low == middle
                && (first.value() == 2 || first.value() == 4 || first.style().headType().longStem()) && !bar.tab();
        double balance = high + low - 2 * middle;
        boolean up = first.grace() || (conventional ? balance > 1e-8 || Math.abs(balance) <= 1e-8 && positions.lowerHeavy()
                : !middleNote && balance >= 0);
        int preferred = bar.tab() ? bar.tabStyle().direction() : voices.direction(first, up ? 1 : -1);
        BeamPlan.Member member = plan.add(first, preferred, bar);
        var tremolo = first.style().tremolo();
        boolean pairedTremolo = tremolo != null && (tremolo.paired() || tremolo.kind() == Tremolo.Kind.STOP);
        if (!bar.tab() && (conventional || drumStem != 0) && !first.grace() && first.value() >= 8
                && first.style().bridge() == null && !pairedTremolo && Double.isFinite(pitchHigh))
            member.include(pitchHigh, pitchLow, positions, authored, drumStem, conventional, voices.side(first));
        if (size == 0) size = first.chordScale();
        return new AttackPlan(indices, first, member, size, high, low, contourChord);
    }

    private static Chord place(Bar bar, AttackPlan attack, int direction) {
        var indices = attack.indices;
        var notes = bar.events();
        Event first = attack.event;
        double size = attack.size, high = attack.high, low = attack.low;
        boolean contourChord = attack.contourChord;
        // Start at the stem base and alternate sides for each run of seconds.
        if (indices.size() > 1)
            indices.sort(Comparator.comparingDouble(i -> -direction * height(bar, notes.get(i))));
        List<Head> heads = new ArrayList<>(indices.size());
        var dots = new DotRows();
        boolean hasSigns = false;
        double previous = Double.NaN, left = 0, right = 0, after = 0;
        DotStyle dotStyle = DotStyle.of(first);
        boolean wideDots = false, hasDots = false;
        double labelBefore = 0, labelAfter = 0;
        double opening = 0, closing = 0, accidentalOffsetReserve = 0;
        boolean shifted = false;
        Event prior = null, base = null;
        for (int j = 0; j < indices.size(); j++) {
            int i = indices.get(j);
            Event note = notes.get(i);
            double y = height(bar, note);
            Placement placement = note.style().placement();
            if (!note.visible()) {
                double dotY = placement.dotSide().row(y, bar.pitchedSpacing());
                if (note.printedDots() > 0) {
                    hasDots = true;
                    double step = placement.dotSide().step(direction) * bar.pitchedSpacing();
                    dotY = dots.place(dotY + placement.headY(), .2 * DotStyle.of(note).glyphScale(note), step) - placement.headY();
                    if (!dotStyle.authored()) after = Math.max(after, size * (dotReserve(note) + DOT_ADVANCE * note.printedDots()));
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
            else shifted = !shifted && Math.abs(Math.abs(y - previous) - .5 * bar.pitchedSpacing()) < 1e-8;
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
            wideDots |= note.step() != null && (note.inkHeadRadius() > Notehead.NORMAL.inkRadius(4) + .02 || note.headScale() > 1.02);
            if (note.headWidthFactor() > 1) {
                double extra = (note.inkHeadRadius() - note.style().head().inkRadius(note.headValue())) * note.headScale();
                double center = offset + note.style().placement().headX();
                labelBefore = Math.max(labelBefore, extra - center);
                labelAfter = Math.max(labelAfter, extra + center);
            }
            hasSigns |= !bar.tab() && placement.fixedLine() == null && !note.accidental().isEmpty();
            double dotY = placement.dotSide().row(y, bar.pitchedSpacing());
            if (note.printedDots() > 0) {
                hasDots = true;
                double step = placement.dotSide().step(direction) * bar.pitchedSpacing();
                dotY = dots.place(dotY + placement.headY(), .2 * DotStyle.of(note).glyphScale(note), step) - placement.headY();
                if (!dotStyle.authored()) for (int dot = 0; dot < note.printedDots(); dot++)
                    after = Math.max(after, size * (dotReserve(note) + DOT_ADVANCE * (dot + 1)) + placement.dot(dot).x());
            }
            heads.add(new Head(i, offset, y, 0, 0, dotY, false));
        }
        // Final head centres are known now. Place the sign columns against
        // their combined left contour rather than only the head carrying each sign.
        double signWidth = 0;
        if (hasSigns) {
            var lanes = new Accidentals.Columns(AccidentalSpacing.of(first));
            List<AccidentalHeads.Obstacle> obstacles = List.of();
            for (Head head : heads) {
                Event note = notes.get(head.index);
                var placement = note.style().placement();
                var obstacle = AccidentalHeads.obstacle(note, direction, head.offset + placement.headX(),
                        head.y + placement.headY());
                if (obstacle != null) {
                    if (obstacles.isEmpty()) obstacles = new ArrayList<>();
                    obstacles.add(obstacle);
                }
            }
            for (int i = 0; i < heads.size(); i++) {
                Head head = heads.get(i);
                Event note = notes.get(head.index);
                var placement = note.style().placement();
                if (!note.visible() || placement.fixedLine() != null || note.accidental().isEmpty()) continue;
                double y = head.y + note.sign().offset().y();
                double clearance = AccidentalHeads.clearance(obstacles, note, y + placement.headY(),
                        left + placement.headX(), size, signClearance(note, head.y, bar));
                double sign = lanes.place(y, note.sign(), clearance) * size;
                accidentalOffsetReserve = Math.max(accidentalOffsetReserve, -note.sign().offset().x());
                heads.set(i, new Head(head.index, head.offset, head.y, sign, head.dotShift, head.dotY, head.shared));
            }
            signWidth = lanes.width() * size;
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
        double before = Math.max(-left + signWidth + opening + accidentalOffsetReserve, labelBefore + opening);
        double dotOrigin = 0;
        if (hasDots && (dotStyle.authored() || wideDots)) {
            double edge = 0;
            for (Head head : heads) {
                Event note = notes.get(head.index);
                if (!note.visible()) continue;
                double radius = note.step() == null ? DotStyle.restRight(note) : note.inkHeadRadius();
                edge = Math.max(edge, head.offset + radius * note.headScale());
            }
            dotOrigin = (edge == 0 ? STANDARD_RADIUS * size : edge) + dotStyle.gap() * size;
            if (!dotStyle.authored())
                dotOrigin = Math.max(dotOrigin, right + (.95 + extraRadius(first)) * size);
            for (var head : heads) {
                Event note = notes.get(head.index);
                for (int i = 0; i < note.printedDots(); i++)
                    after = Math.max(after, dotOrigin - right - STANDARD_RADIUS * size
                            + dotStyle.extent(i + 1, size, note.headScale()) + note.style().placement().dot(i).x());
            }
        }
        after += closing;
        return new Chord(first, heads, attack.member.group(), direction, size, high, low, left, right, before,
                Math.max(right + after, labelAfter + closing), 0, dotOrigin);
    }
    private static double headOffset(Event note, Event base, boolean opposite, int direction, double size) {
        // Whole notes have no shared stem and need the full head width.
        // Align mixed head widths to the same shaft, even on the normal side.
        double offset = !note.stemmedValue()
                ? (opposite ? 1.24 + 2 * extraRadius(note) : 0)
                : stemOffset(base) + (opposite ? 1 : -1) * stemOffset(note, stemWidth(base));
        offset *= direction * size;
        if (note.stemmedValue() && note.headScale() != size) {
            // Keep the outer edge of an individually reduced head on the common stem.
            offset += direction * (opposite ? -1 : 1) * (size - note.headScale())
                    * note.printedHeadRadius();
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
            cost += HeadContour.chordOverlap(code, scale * note.headWidthFactor(), scale, offset + note.style().placement().headX(),
                    y + note.style().placement().headY(), otherCode, otherScale * other.headWidthFactor(), otherScale,
                    head.offset + other.style().placement().headX(), head.y + other.style().placement().headY(), shaft);
        }
        return cost;
    }

}
