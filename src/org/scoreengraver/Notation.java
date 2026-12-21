package org.scoreengraver;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import org.scoreengraver.BarlineGroups.Group;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

record Notation(List<Ink> ink, List<Anchor> anchors, int staff, int bar, double top, CrossBeams cross, TupletLayout tuplets, Curves curves,
                double factor, BarlineGroups joins, SystemLayout.StaffLines lines, StaffRules staffRules,
                TabDurations tabDurations) {
    record Stem(double x, double high, double low, int direction, double size, Event note, boolean division,
                Event baseNote, double baseSize, boolean displacedRight, Double authoredTip, List<StemAttachment> attachments,
                double staffScale) implements BeamPath.Attack {
        Stem(double x, double high, double low, int direction, double size, Event note, boolean division,
             Event baseNote, double baseSize, boolean displacedRight, Double authoredTip, List<StemAttachment> attachments) {
            this(x, high, low, direction, size, note, division, baseNote, baseSize, displacedRight, authoredTip, attachments, 1);
        }
        Stem(double x, double high, double low, int direction, double size, Event note, boolean division,
             Event baseNote, double baseSize, boolean displacedRight, Double authoredTip) {
            this(x, high, low, direction, size, note, division, baseNote, baseSize, displacedRight, authoredTip, List.of());
        }
        Stem(double x, double high, double low, int direction, double size, Event note, boolean division,
             Event baseNote, double baseSize, boolean displacedRight) {
            this(x, high, low, direction, size, note, division, baseNote, baseSize, displacedRight,
                    note.style().placement().stemTip());
        }
        Stem atStaff(StaffCoordinates coordinates) {
            if (coordinates.factor() == 1) return this;
            var tip = authoredTip == null ? null : coordinates.length(authoredTip);
            return new Stem(coordinates.x(x), coordinates.y(high), coordinates.y(low), direction, coordinates.length(size),
                    note, division, baseNote, coordinates.length(baseSize), displacedRight, tip, attachments,
                    staffScale * coordinates.factor());
        }
        double width() { return Chord.stemWidth(baseNote) * size; }
        double edge(int sign) { return sign > 0 ? high : low; }
        double base() {
            return edge(-direction) + baseNote.style().head().stemBase(direction) * baseSize;
        }
        boolean rest() { return note.step() == null; }
        double axis() { return rest() ? x : x + direction * Chord.stemOffset(baseNote) * size; }
        static double axis(double x, int direction, double size) { return x + direction * Chord.STEM_OFFSET * size; }
    }

    private record AutomaticRest(Chord chord, int first, int end, int anchor, double origin, double y, Glyph glyph,
                                 StaffCoordinates coordinates) {}

    private record InkScale(int from, int to, StaffCoordinates coordinates) {
        void apply(List<Ink> ink) {
            for (int i = from; i < to; i++) ink.set(i, coordinates.ink(ink.get(i)));
        }
    }

    void draw(Bar measure, List<Chord> chords, double center, double measureEnd, ToDoubleFunction<Event> position) {
        draw(measure, chords, center, measureEnd, position, List.of());
    }

    void draw(Bar measure, List<Chord> chords, double center, double measureEnd, ToDoubleFunction<Event> position,
              List<TimedStaffDisplay.Run> runs) {
        draw(measure, chords, center, measureEnd, position, runs, null);
    }

    void draw(Bar measure, List<Chord> chords, double center, double measureEnd, ToDoubleFunction<Event> position,
              List<TimedStaffDisplay.Run> runs, ToDoubleFunction<Event> localScale) {
        if (joins != null) chords = joins.align(bar, measure, chords, runs);
        int first = ink.size();
        List<Articulations> pending = new ArrayList<>();
        Map<Group, List<Stem>> groups = new LinkedHashMap<>();
        List<Stem> secondaryStems = null;
        // MusicXML can interleave voices or store them in separate blocks.
        Map<Time, List<Integer>> simultaneous = null;
        for (int i = 1; i < chords.size(); i++) {
            if (!chords.get(i).event().voice().equals(chords.get(0).event().voice())) {
                simultaneous = new java.util.HashMap<>();
                break;
            }
        }
        List<AutomaticRest> automaticRests = null;
        List<Stem> bridging = List.of();
        var ledgers = new LedgerLines();
        java.util.Set<Group> tabPairs = measure.tab() ? new java.util.HashSet<>() : java.util.Set.of();
        if (measure.tab()) {
            if (runs.isEmpty()) for (int group : TabRhythm.pairs(chords)) tabPairs.add(new Group(group, 0));
            else for (int i = 0; i < runs.size(); i++) {
                if (runs.get(i).display() != SystemLayout.StaffDisplay.SHOW) continue;
                final int run = i;
                var attacks = chords.stream().filter(c -> StaffSections.printedRun(runs, c.event().onset()) == run)
                        .collect(JavaCompat.immutableList());
                for (int group : TabRhythm.pairs(attacks)) tabPairs.add(new Group(group, run));
            }
        }
        var pairStarts = tabPairs.isEmpty() || localScale != null ? null : new java.util.HashMap<Group, TabRhythm.Attack>();
        var scaledPairs = tabPairs.isEmpty() || localScale == null ? null : new java.util.HashMap<Group, TabRhythm.PlacedAttack>();
        List<Ink> pairedInk = scaledPairs == null ? List.of() : new ArrayList<>();
        List<InkScale> scales = localScale == null ? List.of() : new ArrayList<>();
        int chordInk = ink.size();
        StaffCoordinates previous = StaffCoordinates.IDENTITY;
        for (Chord chord : chords) {
            if (previous.factor() != 1 && ink.size() > chordInk) scales.add(new InkScale(chordInk, ink.size(), previous));
            Event e = chord.event();
            double column = position.applyAsDouble(e);
            var coordinates = localScale == null ? StaffCoordinates.IDENTITY : new StaffCoordinates(
                    measure.centeredRest(e) ? center : column, top, localScale.applyAsDouble(e));
            chordInk = ink.size();
            previous = coordinates;
            Time printTime = !runs.isEmpty() || measure.hasLineProfiles() ? measure.printTime(e) : e.onset();
            int run = StaffSections.printedRun(runs, printTime);
            boolean printed = run >= 0;
            var key = new Group(chord.group(), run);
            List<Integer> stack = null;
            if (e.step() != null && !e.grace() && !measure.tab()) {
                if (simultaneous != null) stack = simultaneous.computeIfAbsent(e.onset(), k -> new ArrayList<>());
                else if (chord.heads().size() > 1) stack = new ArrayList<>(chord.heads().size());
            }
            Placement placement = e.style().placement();
            double x = chord.origin(column);
            double baseY = top + placement.chord().y();
            double high = baseY + chord.high(), low = baseY + chord.low();
            double size = chord.size();
            Event shaftNote = chord.stemNote(measure);
            double shaftWidth = Chord.stemWidth(shaftNote) * (measure.tab() ? 1 : size);
            double shaft = measure.tab() ? x : x + placement.stem().x()
                    + chord.direction() * Chord.stemOffset(shaftNote) * size;
            boolean hasShaft = e.stemmedValue() && !placement.stemless();
            Double authoredTip = placement.stemTip();
            LinkedHashSet<String> marks = null;
            HeadParentheses.Layout parentheses = null;
            if (!printed && tabDurations != null) tabDurations.restart();
            boolean durationRest = printed && tabDurations != null && tabDurations.draw(ink, e, x, center, top);
            for (Chord.Head h : chord.heads()) {
                Event note = measure.events().get(h.index());
                Offset head = note.style().placement().head();
                double y = baseY + h.y() + head.y();
                // Keep the onset on the shared grid while centering the printed measure rest.
                boolean fullRest = measure.centeredRest(note);
                double origin = (fullRest ? center : x) + head.x();
                double headX = origin + h.offset();
                anchors.add(coordinates.anchor(hasShaft ? new Anchor(staff, bar, h.index(), column, y, top, headX, chord.direction(),
                        1, shaft, shaftWidth) : new Anchor(staff, bar, h.index(), column, y, top, headX, chord.direction())));
                if (!printed) continue;
                // Only heads beyond a given ledger contribute to its span.
                // A displaced second on the staff must not extend the outer ledgers.
                Time time = note.onset();
                double ruleInset = measure.ruleInsetAt(time), lowerLedger = measure.firstLowerLedgerAt(time);
                if (!measure.lineRulesAt(time, staffRules).invisible() && !measure.tab() && note.printedLedger()
                        && (h.y() <= ruleInset - measure.ruleSpacing() + 1e-8 || h.y() >= lowerLedger - 1e-8)) {
                    double reach = (Chord.STANDARD_RADIUS + lines.extension() + Chord.extraRadius(note)) * note.headScale();
                    double axis = origin + h.offset();
                    for (int n = 1; ; n++) {
                        double line = ruleInset - n * measure.ruleSpacing();
                        if (line < h.y() - 1e-8) break;
                        ledgers.add(column, coordinates.x(axis - reach), coordinates.x(axis + reach), coordinates.y(line + baseY),
                                coordinates.length(note.headScale()), coordinates.factor());
                    }
                    for (int n = measure.linesAt(time); ; n++) {
                        double line = ruleInset + n * measure.ruleSpacing();
                        if (line > h.y() + 1e-8) break;
                        ledgers.add(column, coordinates.x(axis - reach), coordinates.x(axis + reach), coordinates.y(line + baseY),
                                coordinates.length(note.headScale()), coordinates.factor());
                    }
                }
                if (durationRest) continue;
                if (!note.visible()) {
                    if (!h.shared() && note.printedDots() > 0) dots(note, chord, h, origin, y);
                    continue;
                }
                if (authoredTip == null) authoredTip = note.style().placement().stemTip();
                for (Endpoint endpoint : note.style().endpoints())
                    if (endpoint.kind().connectsHeads()) curves.slideHead(bar, h.index(), x, chord, coordinates);
                // MusicXML can repeat a chord marking or attach it only to an inner note.
                if (!note.marks().isEmpty()) {
                    if (marks == null) marks = new LinkedHashSet<>();
                    marks.addAll(note.marks());
                }
                if (measure.tab() && note.step() != null)
                    curves.tabNumber(ink, bar, h.index(), origin, y, note);
                else {
                    int beforeHead = ink.size();
                    head(note, chord, h, origin, y, stack, measure);
                    if (simultaneous != null && !measure.tab() && note.step() == null && !fullRest
                            && !BeamPlan.markedRest(note) && note.style().placement().restStep() == null
                            && note.style().placement().head().y() == 0) {
                        for (int j = beforeHead; j < ink.size(); j++) {
                            if (ink.get(j) instanceof Glyph glyph && glyph.rest()) {
                                if (automaticRests == null) automaticRests = new ArrayList<>();
                                automaticRests.add(new AutomaticRest(chord, beforeHead, ink.size(), anchors.size() - 1,
                                        origin, y, glyph, coordinates));
                                break;
                            }
                        }
                    }
                    if (!h.shared() && note.step() != null && note.style().parentheses().present()) {
                        if (parentheses == null) parentheses = new HeadParentheses.Layout();
                        parentheses.add(note, chord, h, origin, y);
                    }
                }
                if (note.style().bend() != null)
                    BendLayout.place(ink, note, measure.tab(), origin + h.offset(), y, top);
            }
            if (!printed) continue;
            if (parentheses != null) parentheses.draw(ink, measure, chord, x, baseY);
            if (BeamPlan.markedRest(e) && !measure.tab()) {
                // A rest can bound a strip and reserve clearance without printing a shaft.
                var offset = placement.head();
                groups.computeIfAbsent(key, k -> new ArrayList<>()).add(new Stem(x + offset.x(),
                        high + offset.y(), low + offset.y(), chord.direction(), size, e, false, e, size, false).atStaff(coordinates));
            }
            if (e.step() == null || !Double.isFinite(high)) continue;
            var group = groups.computeIfAbsent(key, k -> new ArrayList<>());
            if (marks != null) pending.add(new Articulations(marks, coordinates.chord(chord), coordinates.x(x),
                    coordinates.y(high), coordinates.y(low), measure.tab(), coordinates.length(measure.ruleSpacing())));
            if (measure.tab()) {
                TabStyle tab = measure.tabStyle();
                var attachments = StemAttachment.from(marks);
                if (tabPairs.contains(key)) {
                    var attack = new TabRhythm.Attack(e, x, high, low, attachments);
                    double bottom = top + measure.heightAt(e.onset());
                    if (scaledPairs != null) {
                        var placed = new TabRhythm.PlacedAttack(attack, coordinates, bottom);
                        var start = scaledPairs.putIfAbsent(key, placed);
                        if (start != null) TabRhythm.pairScaled(pairedInk, tab, start, placed, top);
                    } else {
                        var start = pairStarts.putIfAbsent(key, attack);
                        if (start != null) TabRhythm.pair(ink, tab, start, attack, top, bottom);
                    }
                    continue;
                }
                boolean stemmed = !tab.stemless() && !placement.stemless() && e.value() > 1;
                if (stemmed || tab.stemsThrough() || e.style().tremolo() != null) {
                    int sign = tab.direction(e.stem());
                    double bottom = top + measure.heightAt(e.onset());
                    double base = tab.stemStart(top, bottom, high, low, sign);
                    if (TabRhythm.draw(ink, tab, e, sign, x, top, bottom, base, high, low, stemmed, attachments)) continue;
                    Stem rhythm = new Stem(x - sign * Chord.stemOffset(e), base, base, sign, 1, e,
                            Tuplets.division(measure, e), e, 0, false, authoredTip, attachments);
                    group.add(rhythm.atStaff(coordinates));
                }
                continue;
            }
            int direction = chord.direction();
            if (placement.stemless()) continue;
            if (!e.stemmedValue() && e.style().tremolo() == null && e.style().bridge() == null && group.isEmpty()
                    && (joins == null || !joins.includes(bar, key))) continue;
            Offset stemOffset = placement.stem();
            Stem stem = new Stem(x + stemOffset.x(), high + stemOffset.y(), low + stemOffset.y(),
                    direction, size, e, Tuplets.division(measure, e), shaftNote, shaftNote.headScale(), chord.right() > 0,
                    authoredTip == null ? null : authoredTip + measure.ruleInsetAt(e.onset()), StemAttachment.from(marks)).atStaff(coordinates);
            if (e.style().bridge() == null) group.add(stem);
            else {
                cross.add(bar, staff, top, stem, factor, localScale != null);
                if (bridging.isEmpty()) bridging = new ArrayList<>();
                bridging.add(stem);
            }
            if (e.stemmedValue() && chord.doubleStem(measure)) {
                int opposite = -direction;
                Chord.Head head = chord.stemHead(measure, opposite);
                Event other = measure.events().get(head.index());
                Offset shift = other.style().placement().head();
                double headX = x + head.offset() + shift.x();
                double headY = baseY + head.y() + shift.y();
                Stem twin = new Stem(headX, opposite < 0 ? headY : high, opposite > 0 ? headY : low,
                        opposite, size, e, false, other, other.headScale(), chord.right() > head.offset(), null);
                if (secondaryStems == null) secondaryStems = new ArrayList<>();
                secondaryStems.add(twin.atStaff(coordinates));
            }
        }
        if (previous.factor() != 1 && ink.size() > chordInk) scales.add(new InkScale(chordInk, ink.size(), previous));
        // Preserve each same-column head stack until all of its voices have been visited.
        for (var placement : scales) placement.apply(ink);
        ink.addAll(pairedInk);
        var signs = BeamClearance.collect(ink, first, simultaneous != null);
        List<Stem> adjustableFlags = List.of();
        if (simultaneous != null && !measure.tab()) {
            List<BeamClearance> futureFlags = new ArrayList<>(signs);
            adjustableFlags = new ArrayList<>();
            for (var entry : groups.entrySet()) {
                if (entry.getValue().size() != 1 || joins != null && joins.includes(bar, entry.getKey())) continue;
                Stem stem = entry.getValue().get(0);
                if (stem.rest() || stem.note().value() < 8) continue;
                var flag = flagGlyph(stem, stem.axis(), isolatedTip(measure, stem, top));
                futureFlags.add(BeamClearance.bounds(flag, true));
                if (stem.direction() > 0 && stem.authoredTip() == null && stem.attachments().isEmpty()
                        && !stem.note().grace() && stem.note().style().placement().stemExtension() == 0
                        && stem.note().style().tremolo() == null && !stem.note().style().slash())
                    adjustableFlags.add(stem);
            }
            if (secondaryStems != null) for (Stem stem : secondaryStems) {
                if (stem.note().value() >= 8) {
                    double tip = stem.edge(stem.direction()) - stem.direction() * stemLength(stem, false, top, measure);
                    futureFlags.add(BeamClearance.bounds(flagGlyph(stem, stem.axis(), tip), true));
                }
            }
            signs = futureFlags;
        }
        for (var entry : groups.entrySet()) {
            int before = ink.size();
            if (joins == null || !joins.collect(bar, entry.getKey(), entry.getValue(), signs, ink, top, measure))
                flush(ink, entry.getValue(), top, signs, measure);
            if (simultaneous != null && !measure.tab())
                for (int i = before; i < ink.size(); i++)
                    if (ink.get(i) instanceof Beam beam && beam.stroke() == Stroke.BEAM)
                        signs.add(BeamClearance.beam(beam));
        }
        if (secondaryStems != null) for (Stem stem : secondaryStems) {
            double tip = stem.edge(stem.direction()) - stem.direction() * stemLength(stem, false, top, measure);
            ink.add(Line.stem(stem.axis(), stem.base(), tip, stem.width(), stem.note()));
            if (stem.note().value() >= 8) flag(ink, stem, stem.axis(), tip);
        }
        ledgers.draw(ink, first, lines);
        FlagClearance.ledgerTails(ink, first, adjustableFlags);
        if (automaticRests != null) {
            List<Chord> adjusted = null;
            for (int i = automaticRests.size() - 1; i >= 0; i--) {
                AutomaticRest rest = automaticRests.get(i);
                var coordinates = rest.coordinates();
                var placedGlyph = (Glyph) coordinates.ink(rest.glyph());
                double dy = RestClearance.shift(ink, first, rest.first(), rest.end(), placedGlyph,
                        rest.chord().direction(), coordinates.length(measure.pitchedSpacing()), bridging);
                if (dy == 0) continue;
                double localDy = dy / coordinates.factor();
                var moved = rest.chord().moveRest(rest.chord().high() + localDy, measure.pitchedSpacing());
                if (adjusted == null) adjusted = new ArrayList<>(chords);
                adjusted.set(chords.indexOf(rest.chord()), moved);
                var anchor = anchors.get(rest.anchor());
                anchors.set(rest.anchor(), new Anchor(anchor.staff(), anchor.bar(), anchor.index(), anchor.x(),
                        anchor.y() + dy, anchor.top(), anchor.headX(), anchor.stem(), anchor.staffScale(),
                        anchor.stemX(), anchor.stemWidth()));
                int before = ink.size();
                head(moved.event(), moved, moved.heads().get(0), rest.origin(), rest.y() + localDy, null, measure);
                var replacement = new ArrayList<Ink>();
                for (int index = before; index < ink.size(); index++) replacement.add(coordinates.ink(ink.get(index)));
                ink.subList(before, ink.size()).clear();
                ink.subList(rest.first(), rest.end()).clear();
                ink.addAll(rest.first(), replacement);
            }
            if (adjusted != null) chords = adjusted;
        }
        var recorder = bridging.isEmpty() ? null : cross.markRecorder(staff, bar, top, factor);
        if (localScale != null) chords = chords.stream().map(chord -> new StaffCoordinates(position.applyAsDouble(chord.event()),
                top, localScale.applyAsDouble(chord.event())).chord(chord)).collect(JavaCompat.immutableList());
        for (var marks : pending) {
            Event event = marks.chord().event();
            double ratio = localScale == null ? 1 : localScale.applyAsDouble(event);
            marks.draw(ink, first, chords, top, measure.heightAt(event.onset()) * ratio, position, measureEnd, bridging, recorder);
        }
        tuplets.collect(measure, chords, position);
    }

    private void head(Event note, Chord chord, Chord.Head h, double origin, double y, List<Integer> stack, Bar measure) {
        double x = origin + h.offset(), size = note.headScale();
        int value = note.headValue();
        if (note.step() == null) {
            Time time = measure.hasLineProfiles() ? measure.printTime(note) : note.onset();
            double height = measure.hasLineProfiles() ? measure.heightAt(time) : measure.pitchedSpacing() == 1 ? 4 : measure.height();
            if (!measure.lineRulesAt(time, staffRules).invisible() && value <= 2 && (y < top || y > top + height)) {
                double reach = (Chord.STANDARD_RADIUS + lines.extension()) * size;
                ink.add(Line.ledger(x - reach, x + reach, y, lines.ledger() * size));
            }
            double radius = Chord.restOrigin(note);
            ink.add(new Glyph(note.restGlyph(), x - radius * size, y, size, note.style().colors().head()));
        } else {
            Notehead shape = note.style().head();
            if (!h.shared() && shape != Notehead.NONE) {
                double scale = shape.opticalScale(value) * size;
                Glyph glyph = new Glyph(shape.glyph(value, chord.direction()), x - note.printedHeadRadius() * size,
                        y, scale * note.headWidthFactor(), false, scale, note.style().colors().head(), note.style().headLabel());
                ink.add(stack == null ? glyph : Notehead.stack(ink, stack, glyph));
            }
            if (h.accidental() != 0)
                note.sign().draw(ink, origin + chord.left() + h.accidental(), y, size, note.style().colors().accidental(),
                        AccidentalSpacing.of(note));
        }
        if (!h.shared()) dots(note, chord, h, origin, y);
    }

    private void dots(Event note, Chord chord, Chord.Head h, double origin, double y) {
        double size = DotStyle.of(note).glyphScale(note);
        for (int i = 0; i < note.printedDots(); i++) {
            Offset offset = note.style().placement().dot(i);
            ink.add(new Glyph(0xe1e7, origin + h.dotX(chord, i) + offset.x(),
                    y + (h.dotY() - h.y()) + offset.y(), size, note.style().colors().dot(i)));
        }
    }

    static int levels(Stem stem) { return BeamPath.levels(stem); }

    /** Outward stems shorten towards the staff edge. Keep room for flags and inner beams. */
    private static double stemLength(Stem stem, boolean beamed, double top, Bar measure) {
        int sign = stem.direction;
        double localSpacing = measure == null ? 1 : measure.pitchedSpacing();
        double spacing = localSpacing * stem.staffScale();
        double outward = sign * (top + 2 * spacing - stem.edge(sign)) / spacing;
        double factor = Math.min(1, localSpacing);
        int flags = levels(stem);
        double length;
        // Free flags already extend outwards from the glyph origin. Only stacked beams
        // need additional stem length for every level on the notehead side.
        if (beamed || stem.note.grace() || stem.note.style().fret() != null) {
            length = 3.4 - Math.min(1.05, Math.max(0, outward) * .55);
            if (beamed) return Math.max(length, 2.35 + .75 * (flags - 1)) * stem.size * factor;
            if (flags > 0) length = Math.max(length, 3.4);
        } else {
            // Free stems shorten by a quarter space per step around the middle line.
            // Ledger notes pointing inward must reach at least that line.
            double minimum = flags > 0 ? 3.25 : 2.5;
            length = Math.max(-outward, Math.min(3.5, Math.max(minimum, 3 - .5 * outward)));
        }
        // A slash touches the stem a full space away from the centre.
        if (stem.baseNote.style().head() == Notehead.SLASH) length = Math.max(length, 3.5);
        if (flags > 0 && stem.note.style().parentheses().right())
            length = Math.max(length, Glyph.FLAG_REACH + 1);
        // Keep the base attached to the note. The flag follows the adjusted tip.
        double scaled = length * stem.size * factor;
        if (measure != null && localSpacing != 1 && measure.linesAt(stem.note.onset()) != 5)
            scaled = Math.max(scaled, sign * (stem.edge(sign) - top - measure.heightAt(stem.note.onset()) * stem.staffScale() / 2));
        if (stem.size / stem.staffScale() < 1 && !stem.note.grace()) scaled = Math.max(scaled, -outward * stem.staffScale());
        return Math.max(.5 * stem.size, scaled + stem.note.style().placement().stemExtension() * stem.staffScale());
    }

    static void flush(List<Ink> ink, List<Stem> group, double top) {
        flush(ink, group, top, List.of(), null);
    }

    static void flush(List<Ink> ink, List<Stem> group, double top, List<BeamClearance> signs, Bar measure) {
        if (group.isEmpty()) return;
        Stem first = group.get(0), last = group.get(group.size() - 1);
        int sign = first.direction;
        double start = first.axis();
        int a = 0, b = group.size() - 1;
        while (a <= b && group.get(a).rest()) a++;
        if (a > b) return;
        while (group.get(b).rest()) b--;
        Stem from = group.get(a), to = group.get(b);
        double slope = to.x == from.x ? 0 : Math.max(-.22, Math.min(.22,
                (to.edge(sign) - from.edge(sign)) * .5 / (to.x - from.x)));
        BeamShape shape = first.note.style().beamShape();
        if (shape.flat()) slope = 0;
        boolean pair = TremoloLayout.alternating(group);
        if (pair) slope = TremoloLayout.slope(first, last, slope);
        boolean standard = !pair && shape.heights() == null && conventionalBeam(group, measure, from);
        if (standard && slope != 0) {
            double outer = Math.min(sign * from.edge(sign), sign * to.edge(sign));
            for (int i = a + 1; i < b; i++) {
                Stem stem = group.get(i);
                if (!stem.rest() && sign * stem.edge(sign) <= outer + 1e-8) { slope = 0; break; }
            }
        }
        if (standard && slope != 0 && !shape.expanded() && !shape.wide()
                && shape.width(1) == .5 && shape.left() == 1 && shape.right() == 1) {
            double space = measure.pitchedSpacing() * from.staffScale();
            double span = last.axis() - first.axis() + (first.width() + last.width()) / 2;
            if (span > 0) {
                double maximum = maximumBeamTilt(span / space) * space / span;
                slope = Math.copySign(Math.min(Math.abs(slope), maximum), slope);
            }
        }
        double beamSize = first.size;
        int depth = 0;
        for (Stem s : group) {
            beamSize = Math.max(beamSize, s.size);
            if (!s.rest()) depth = Math.max(depth, levels(s));
        }
        double baseline = automaticBeamBaseline(group, top, measure, shape, beamSize, depth, pair, sign, start, slope);
        double inset = group.size() > 1 && !pair ? sign * shape.width(beamSize) / 2 : 0;
        var stemTips = shape.heights() == null ? StemTips.authored(group, top, start, slope, inset, sign) : null;
        if (stemTips != null) {
            slope = stemTips.slope();
            baseline = stemTips.baseline();
        }
        if (stemTips == null && standard && group.size() > 1 && !shape.expanded() && !shape.wide()) {
            double space = measure.pitchedSpacing() * from.staffScale();
            double inwardLimit = top + (2 + sign * (.25 - (depth > 2 ? .5 * (depth - 1) : 0))) * space - inset;
            double firstOffset = slope * (from.axis() - start), lastOffset = slope * (to.axis() - start);
            double inwardOffset = sign > 0 ? Math.max(firstOffset, lastOffset) : Math.min(firstOffset, lastOffset);
            double span = to.axis() - from.axis();
            // A beam crossing toward the middle of the staff flattens as the
            // number of adjacent strips increases, preserving the staff-rule gaps.
            double maxTilt = space * switch (depth) {
                case 1 -> .5;
                case 2 -> .25;
                case 3 -> .125;
                default -> 0;
            };
            if (span > 0 && sign * (baseline + inwardOffset - inwardLimit) > 0 && Math.abs(slope * span) > maxTilt) {
                slope = Math.copySign(maxTilt / span, slope);
                baseline = automaticBeamBaseline(group, top, measure, shape, beamSize, depth, pair, sign, start, slope);
                firstOffset = slope * (from.axis() - start);
                lastOffset = slope * (to.axis() - start);
                inwardOffset = sign > 0 ? Math.max(firstOffset, lastOffset) : Math.min(firstOffset, lastOffset);
            }
            baseline = sign > 0 ? Math.min(baseline, inwardLimit - inwardOffset) : Math.max(baseline, inwardLimit - inwardOffset);
            if (depth <= 3 && shape.width(1) == .5
                    && (Math.abs(slope) < 1e-9 || shape.left() == 1 && shape.right() == 1)) {
                Double preferred = preferredBeamBaseline(group, top, space, sign, depth, start, slope, inset);
                if (preferred != null) baseline = preferred;
            }
        }
        if (group.size() == 1 && measure != null && stemTips == null)
            baseline = graceFlagTip(measure, first, top, baseline);
        int firstStrip = ink.size();
        if (pair) {
            int strips = ink.size();
            TremoloLayout.pair(ink, first, last, baseline, slope);
            if (stemTips == null && !signs.isEmpty()) baseline += BeamClearance.fit(ink, signs, strips, sign);
        } else if (group.size() > 1) {
            var heights = shape.heights();
            double left = start - first.width() / 2, right = last.axis() + last.width() / 2;
            if (heights != null && right > left) {
                slope = (heights.end() - heights.start()) / (right - left);
                baseline = top + heights.start() + slope * (start - left) - sign * shape.width(beamSize) / 2;
            }
            int strips = ink.size();
            drawBeams(ink, group, sign, start, slope, baseline, beamSize);
            if (heights == null && stemTips == null && !signs.isEmpty()) {
                double inward = beamInwardLimit(group, baseline, slope, start, inset, measure, beamSize);
                baseline += BeamClearance.fit(ink, signs, strips, sign, inward);
            }
        }
        int endStrip = ink.size();
        // Bury the stem tips in the primary strip so sloping beams have clean corners.
        for (int i = 0; i < group.size(); i++) {
            Stem s = group.get(i);
            if (s.rest()) continue;
            double x = s.axis(), y = baseline + slope * (x - start);
            if (s.note.stemmedValue()) {
                double tip = shape.french() && !pair ? FrenchBeams.tip(ink, firstStrip, endStrip, s, y + inset) : y + inset;
                ink.add(Line.stem(x, s.base(), tip, s.width(), s.note));
                if (measure == null) StemAttachment.draw(ink, s, y + inset, group.size() > 1);
                else StemAttachment.draw(ink, s, y + inset, group.size() > 1, top + measure.ruleInsetAt(s.note.onset()) * s.staffScale(),
                        (measure.heightAt(s.note.onset()) - 2 * measure.ruleInsetAt(s.note.onset())) * s.staffScale(),
                        measure.ruleSpacing() * s.staffScale());
            }
            if (!pair) {
                if (measure != null && measure.tab())
                    TremoloLayout.tabSingle(ink, s.note, x, s.low(), y, sign, true, group.size() > 1, s.size);
                else TremoloLayout.single(ink, s, y, group.size() > 1);
            }
            if (measure != null && measure.tab()) TabRhythm.deferredDots(ink, measure.tabStyle(), s, group.size() == 1);
            if (group.size() == 1 && s.note.value() >= 8) flag(ink, s, x, y);
            if (i == 0 && s.note.style().slash()) {
                double center = y + sign * 1.1;
                ink.add(new Line(x - .55, center + .43, x + .75, center - .43, .13,
                        LineRole.PLAIN, StrokePattern.SOLID, s.note.style().colors().slash()));
            }
        }
        group.clear();
    }

    /** Maximum automatic visible beam tilt, in spaces, for its horizontal span. */
    static double maximumBeamTilt(double span) {
        if (span < 3) return .25;
        if (span < 5) return .5;
        if (span < 7) return .75;
        if (span < 10) return 1;
        if (span < 15) return 1.25;
        if (span < 20) return 1.5;
        return 1.75;
    }

    private static double automaticBeamBaseline(List<Stem> group, double top, Bar measure, BeamShape shape,
                                                double beamSize, int depth, boolean pair, int sign, double start, double slope) {
        Stem first = group.get(0);
        double baseline = sign * Double.POSITIVE_INFINITY;
        for (Stem s : group) {
            double length;
            if (s.rest()) {
                var rest = new Glyph(s.note.restGlyph(), 0, 0, s.size);
                length = rest.reach(-sign) + .35 * s.size + shape.depth(depth, beamSize);
            } else if (measure != null && measure.tab()) {
                length = TabRhythm.beamLength(measure, s, top, beamSize, levels(s), shape, group.size() > 1);
            } else {
                length = Math.max(stemLength(s, group.size() > 1, top, measure),
                        TremoloLayout.minimum(pair ? first : s, group.size() > 1, pair) * s.size);
                if (!pair && group.size() > 1 && (shape.expanded() || shape.wide()))
                    length = Math.max(length, 1.85 * s.size + shape.depth(levels(s), beamSize));
            }
            length = Math.max(length, StemAttachment.minimum(s, group.size() > 1));
            double ideal = s.edge(sign) - sign * length - slope * (s.axis() - start);
            baseline = sign > 0 ? Math.min(baseline, ideal) : Math.max(baseline, ideal);
        }
        return baseline;
    }

    private static Double preferredBeamBaseline(List<Stem> stems, double top, double space, int sign, int depth,
                                                double start, double slope, double inset) {
        // Measure in staff spaces facing the beam. Reflect downward stems around the middle line.
        double baseline = sign * Double.POSITIVE_INFINITY;
        double outermost = Double.POSITIVE_INFINITY;
        for (Stem stem : stems) {
            if (stem.rest() || stem.note.style().tremolo() != null || !stem.attachments().isEmpty()
                    || stem.note.style().placement().stemExtension() != 0) return null;
            double position = 2 + sign * ((stem.edge(sign) - top) / space - 2);
            double note = Math.rint(position * 2) / 2;
            if (Math.abs(position - note) > 1e-7) return null;
            outermost = Math.min(outermost, note);
            double length;
            if (depth == 1) {
                if (note >= 3) length = 3 + (note == Math.floor(note) ? 0 : .25);
                else length = note >= 1.5 ? 2.75 : 2.5;
            } else if (depth == 2) {
                length = 3 + (note >= 2.5 && note != Math.floor(note) ? .25 : 0);
            } else {
                length = note >= 1.5 ? 3.75 : 3.5;
            }
            double center = Math.min(note - length, depth == 3 ? 1.25 : 2.25);
            double ideal = top + (2 + sign * (center - 2)) * space - inset - slope * (stem.axis() - start);
            baseline = sign > 0 ? Math.min(baseline, ideal) : Math.max(baseline, ideal);
        }
        // Sloping beams pointing into the inner staff retain the natural
        // stem envelope. Flat-beam lengths overextend their interior tips.
        return Math.abs(slope) >= 1e-9 && outermost > 3 ? null : baseline;
    }

    private static boolean conventionalBeam(List<Stem> stems, Bar measure, Stem first) {
        if (measure == null || measure.tab() || first.note.grace()) return false;
        for (Stem stem : stems) {
            if (stem.rest()) continue;
            if (stem.note.grace() || stem.note.style().head() == Notehead.SLASH
                    || stem.size != stem.staffScale() || stem.staffScale() != first.staffScale()
                    || stem.direction() != first.direction() || measure.linesAt(stem.note.onset()) != 5
                    || measure.at(stem.note.onset()).clef().percussion()) return false;
        }
        return true;
    }

    private static double beamInwardLimit(List<Stem> stems, double baseline, double slope, double start,
                                          double inset, Bar measure, double beamSize) {
        double limit = Double.POSITIVE_INFINITY;
        double spacing = measure == null ? 1 : Math.min(1, measure.pitchedSpacing());
        for (Stem stem : stems) {
            if (stem.rest()) continue;
            int sign = stem.direction();
            double tip = baseline + slope * (stem.axis() - start) + inset;
            double minimum = (2.35 + .75 * Math.max(0, levels(stem) - 1)) * stem.size() * spacing;
            var shape = stem.note().style().beamShape();
            if (shape.expanded() || shape.wide()) minimum = Math.max(minimum, 1.85 * stem.size() + shape.depth(levels(stem), beamSize));
            minimum += Math.max(0, stem.note().style().placement().stemExtension()) * stem.staffScale();
            minimum = Math.max(minimum, StemAttachment.minimum(stem, true));
            limit = Math.min(limit, sign * (stem.edge(sign) - tip) - minimum);
        }
        return Double.isFinite(limit) ? Math.max(0, limit) : 0;
    }

    private static void flag(List<Ink> ink, Stem stem, double x, double y) {
        ink.add(flagGlyph(stem, x, y));
    }

    static Glyph isolatedFlag(Bar bar, Chord chord) {
        return isolatedFlag(bar, chord, false);
    }

    static Glyph isolatedFlag(Bar bar, Chord chord, boolean bridgeSingleton) {
        if (chord.event().value() < 8 || chord.event().style().bridge() != null && !bridgeSingleton) return null;
        Stem stem = previewStem(bar, chord);
        return stem == null ? null : flagGlyph(stem, stem.axis(), isolatedTip(bar, stem, 0));
    }

    static Line voiceShaft(Bar bar, Chord chord) {
        return voiceShaft(bar, chord, false);
    }

    static Line voiceShaft(Bar bar, Chord chord, boolean bridgeSingleton) {
        Stem stem = previewStem(bar, chord);
        if (stem != null && stem.note().style().bridge() != null && !bridgeSingleton) return crossShaft(stem, bar);
        return stem == null ? null : Line.stem(stem.axis(), stem.base(), isolatedTip(bar, stem, 0), stem.width(), stem.note());
    }

    private static Line crossShaft(Stem stem, Bar bar) {
        double tip = CrossBeams.previewTip(stem, 0, bar.heightAt(stem.note().onset()));
        return Line.stem(stem.axis(), stem.base(), tip, stem.width(), stem.note());
    }

    private static Stem previewStem(Bar bar, Chord chord) {
        Event event = chord.event();
        if (!event.visible() || !event.stemmedValue() || event.step() == null
                || event.style().placement().stemless()) return null;
        var placement = event.style().placement();
        var marks = new LinkedHashSet<String>();
        for (Chord.Head head : chord.heads()) marks.addAll(bar.events().get(head.index()).marks());
        double y = placement.chord().y() + placement.stem().y();
        Event base = chord.stemNote(bar);
        Double authored = placement.stemTip();
        return new Stem(chord.origin(0) + placement.stem().x(), y + chord.high(), y + chord.low(),
                chord.direction(), chord.size(), event, false, base, base.headScale(), chord.right() > 0,
                authored == null ? null : authored + bar.ruleInsetAt(event.onset()), StemAttachment.from(marks));
    }

    private static double isolatedTip(Bar bar, Stem stem, double top) {
        double length = Math.max(stemLength(stem, false, top, bar),
                Math.max(TremoloLayout.minimum(stem, false, false) * stem.size(), StemAttachment.minimum(stem, false)));
        double tip = stem.edge(stem.direction()) - stem.direction() * length;
        if (stem.authoredTip() == null) return graceFlagTip(bar, stem, top, tip);
        var preferred = StemTips.authored(List.of(stem), top, stem.axis(), 0, 0, stem.direction());
        return preferred == null ? tip : preferred.baseline();
    }

    /** A small flag on an outward grace stem must clear the note's own ledger rules. */
    private static double graceFlagTip(Bar bar, Stem stem, double top, double tip) {
        if (!stem.note().grace() || stem.note().value() < 8 || stem.direction() < 0 || bar.tab()
                || !stem.note().printedLedger() || stem.authoredTip() != null) return tip;
        Time time = stem.note().onset();
        double spacing = bar.ruleSpacing(), upper = top + bar.ruleInsetAt(time);
        double lower = top + bar.firstLowerLedgerAt(time);
        double rule;
        if (stem.high() <= upper - spacing) {
            rule = upper - Math.floor((upper - stem.high()) / spacing) * spacing;
        } else if (stem.low() >= lower) rule = lower;
        else return tip;
        var flag = flagGlyph(stem, stem.axis(), tip);
        // Only extend a free flag that would touch a ledger rule. The same
        // tip is used during voice planning and when the slash is drawn.
        if (tip + flag.reach(1) <= rule - .08) return tip;
        return Math.min(tip, rule - .14 - flag.reach(1));
    }

    private static Glyph flagGlyph(Stem stem, double x, double y) {
        int sign = stem.direction();
        int code = 0xe240 + 2 * (Integer.numberOfTrailingZeros(stem.note.value()) - 3) + (sign < 0 ? 1 : 0);
        // A flag curls towards the heads on the right of the shaft,
        // including displaced seconds on an up-stem chord.
        double height = stem.size;
        if (sign < 0 || stem.displacedRight) {
            double room = sign * (stem.edge(sign) - y) - .68 * stem.size;
            height = Math.max(.78 * stem.size, Math.min(stem.size, room / Glyph.FLAG_REACH));
        }
        return new Glyph(code, x - stem.width() / 2, y, stem.size, false, height, stem.note.style().colors().flag());
    }

    static void drawBeams(List<Ink> ink, List<Stem> group, int sign, double start, double slope, double baseline, double beamSize) {
        // Interior rests have no stem to attach a secondary hook to.
        List<Stem> attacks = null;
        int depth = 0;
        boolean colored = false;
        for (int i = 0; i < group.size(); i++) {
            Stem stem = group.get(i);
            colored |= !stem.note.style().beamShape().colors().isEmpty();
            if (stem.rest() && i > 0 && i + 1 < group.size()) {
                if (attacks == null) attacks = new ArrayList<>(group.subList(0, i));
                continue;
            }
            if (!stem.rest()) depth = Math.max(depth, levels(stem));
            if (attacks != null) attacks.add(stem);
        }
        if (attacks != null) group = attacks;
        Stem first = group.get(0), lastStem = group.get(group.size() - 1);
        BeamShape shape = first.note.style().beamShape();
        double left = first.axis() - first.width() / 2, right = lastStem.axis() + lastStem.width() / 2;
        double beamWidth = shape.width(beamSize);
        FeatheredBeam fan = FeatheredBeam.between(group, left, right);
        for (int level = 0; level < depth; level++) {
            for (int i = 0; i < group.size(); i++) {
                Stem s = group.get(i);
                if (level >= levels(s)) continue;
                double x = s.axis();
                String type = BeamPath.segment(group, i, level);
                if (s.rest() && type.endsWith("hook")) continue;
                int firstIndex = i, lastIndex = i;
                double end;
                if (type.equals("forward hook")) end = x - s.width() / 2 + shape.hookLength(s.size);
                else if (type.equals("backward hook")) end = x + s.width() / 2 - shape.hookLength(s.size);
                else if (type.equals("end") || i + 1 == group.size()) continue;
                else {
                    int j = i + 1;
                    while (j + 1 < group.size() && levels(group.get(j)) > level
                            && BeamPath.segment(group, j, level).equals("continue")) j++;
                    Stem last = group.get(j);
                    end = last.axis() + last.width() / 2;
                    lastIndex = j;
                    i = j - 1;
                }
                // Extend only the attached end of a hook. Keep the slope fixed at the stem axes.
                x += (type.equals("backward hook") ? .5 : -.5) * s.width();
                double y = baseline + slope * (x - start);
                int side = level == 0 ? sign : s.direction;
                double gap = side * level * shape.dimensions().gap() * beamSize;
                double base = y + (side == sign ? 0 : sign * beamWidth);
                FeatheredBeam profile = level == 0 ? null : fan;
                double edge = base + gap * (profile == null ? shape.growthAt(x, left, right) : profile.growthAt(x));
                double tip = base + gap * (profile == null ? shape.growthAt(end, left, right) : profile.growthAt(end))
                        + slope * (end - x);
                if (colored || profile != null) paintedBeam(ink, group, firstIndex, lastIndex, level, x, edge, end, tip,
                        side * beamWidth, shape.uniformColor(), profile, base, slope, gap);
                else ink.add(new Beam(x, edge, end, tip, side * beamWidth));
            }
        }
    }
    /** Explicit color changes belong to their stem junction, while an uncolored continuation inherits its strip. */
    private static void paintedBeam(List<Ink> ink, List<Stem> group, int first, int last, int level,
                                    double x, double y, double end, double tip, double thickness, int fallback,
                                    FeatheredBeam profile, double baseline, double slope, double gap) {
        int color = fallback;
        for (int i = first; i <= last; i++) {
            Integer authored = group.get(i).note.style().beamShape().levelColor(level);
            if (authored != null) { color = authored; break; }
        }
        double start = x, startY = y;
        for (int i = first + 1; i <= last; i++) {
            Integer next = group.get(i).note.style().beamShape().levelColor(level);
            double split = group.get(i).axis();
            if (next == null || next == color || split <= start || split >= end) continue;
            double at = profile == null ? y + (tip - y) * (split - x) / (end - x)
                    : baseline + slope * (split - x) + gap * profile.growthAt(split);
            emitStrip(ink, start, startY, split, at, thickness, color, profile, baseline, slope, gap, x);
            start = split;
            startY = at;
            color = next;
        }
        emitStrip(ink, start, startY, end, tip, thickness, color, profile, baseline, slope, gap, x);
    }

    private static void emitStrip(List<Ink> ink, double x, double y, double end, double tip, double thickness,
                                  int color, FeatheredBeam profile, double baseline, double slope, double gap, double origin) {
        if (profile != null) {
            var knots = profile.knots();
            int step = end > x ? 1 : -1;
            for (int i = step > 0 ? 1 : knots.size() - 2; i > 0 && i < knots.size() - 1; i += step) {
                double at = knots.get(i).x();
                if (step * (at - x) <= 0 || step * (end - at) <= 0) continue;
                double edge = baseline + slope * (at - origin) + gap * profile.growthAt(at);
                ink.add(new Beam(x, y, at, edge, thickness, Stroke.BEAM, color));
                x = at;
                y = edge;
            }
        }
        ink.add(new Beam(x, y, end, tip, thickness, Stroke.BEAM, color));
    }

}
