package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** All staves in a measure share one rhythmic grid. */
public final class Layout {
    /** Approximate A4 width at a 7.4 mm staff height. */
    public static final double DEFAULT_WIDTH = 114;
    private final Paper paper;
    private final double staffDistance;
    private final List<Ink> ink = new ArrayList<>();
    private final List<Anchor> anchors = new ArrayList<>();
    private final Score score;
    private final double spacingExponent;
    private final RestGroups rests;
    private final StaffGroups.Columns groups;
    private final double labelShift;
    private final CrossBeams cross = new CrossBeams();
    private final Arpeggios arpeggios = new Arpeggios();
    private final List<Pagination.SystemBox> boxes = new ArrayList<>();

    public static List<Pagination.Page> pages(Score score, double width, double height) {
        return pages(score, new Paper(width, height, 4, 4, 6, 6, Paper.A4.spaceMm()));
    }

    public static List<Pagination.Page> pages(Score score, Paper paper) {
        return pages(score, paper, Pagination.Fill.SOURCE);
    }

    public static List<Pagination.Page> pages(Score score, Paper paper, Pagination.Fill fill) {
        return pages(score, paper, fill, Pagination.Turns.SOURCE);
    }

    public static List<Pagination.Page> pages(Score score, Paper paper, Pagination.Fill fill, Pagination.Turns turns) {
        var prepared = prepare(score, paper);
        return prepared.pages(fill, turns == Pagination.Turns.RESTS ? TurnWindows.measure(score) : TurnWindows.NONE);
    }

    record Prepared(Scene scene, List<Pagination.SystemBox> boxes, Paper paper, Numbering numbering, SystemLayout hints) {
        List<Pagination.Page> pages() { return pages(Pagination.Fill.SOURCE); }
        List<Pagination.Page> pages(Pagination.Fill fill) {
            return pages(fill, TurnWindows.NONE);
        }
        List<Pagination.Page> pages(Pagination.Fill fill, TurnWindows windows) {
            return Pagination.fit(scene, boxes, paper, numbering, hints, fill, windows);
        }
    }

    static Prepared prepare(Score score, Paper paper) {
        Layout layout = new Layout(score, 10, paper.systemArea());
        Scene scene = layout.systems(paper.width(), true, null, null);
        var adjustments = Pagination.staffAdjustments(layout.boxes, paper, score.systemLayout(), layout.staffDistance - 4);
        double[] compression = null;
        for (int pass = 0; pass < 2; pass++) {
            compression = Pagination.compression(layout.boxes, paper, compression);
            if (compression == null && (pass > 0 || adjustments == null)) break;
            layout = new Layout(score, 10, paper.systemArea());
            scene = layout.systems(paper.width(), true, compression, adjustments);
        }
        return new Prepared(scene, List.copyOf(layout.boxes), paper, score.numbering(), score.systemLayout());
    }

    private Layout(Score score, double staffDistance, Paper paper) {
        this.paper = paper;
        this.score = score;
        spacingExponent = Math.log(score.spacingRatio()) / Math.log(2);
        rests = new RestGroups(score);
        groups = new StaffGroups.Columns(score.groups(), score.staves().size());
        labelShift = groups.labelShift();
        this.staffDistance = staffDistance;
    }

    public static Scene engrave(Score score, double width) {
        return new Layout(score, 16, Paper.A4).systems(width, false, null, null);
    }

    record Column(Time onset, int grace) implements Comparable<Column> {
        Column(Event e) { this(e.onset(), e.graceIndex()); }
        static Column afterPause(Bar bar, Direction d) {
            int grace = d.eventIndex() < 0 ? 0 : bar.events().get(d.eventIndex()).graceIndex();
            return new Column(d.time(), grace + 1);
        }

        @Override public int compareTo(Column other) {
            int order = onset.compareTo(other.onset);
            if (order != 0) return order;
            return Integer.compare(grace == 0 ? Integer.MAX_VALUE : grace,
                    other.grace == 0 ? Integer.MAX_VALUE : other.grace);
        }
    }

    /** Only rhythmic gaps stretch during justification. Glyph bearings stay at print size. */
    record Space(double fixed, double rhythmic, double reserve, double graceReserve, double ledgerWeight) {
        Space(double fixed, double rhythmic, double reserve) { this(fixed, rhythmic, reserve, 0, 0); }
        Space shift(double extra) { return new Space(fixed + extra, rhythmic, reserve, graceReserve, ledgerWeight); }
        Space(double fixed, double rhythmic) { this(fixed, rhythmic, 0); }
        // Retain the original clearance for the final courtesy-clef check.
        Space compact() { return new Space(fixed + reserve, rhythmic - reserve, reserve, 0, ledgerWeight / LEDGER_BIAS); }
        // Keep the grace floor. Give shared ledger lines more of the spare
        // width under compression, with no change at either endpoint.
        double at(double scale) {
            return fixed + rhythmic * scale + (graceReserve + ledgerWeight * scale) * Math.max(0, 1 - scale);
        }
    }

    private record Grid(NavigableMap<Column, Space> offsets, List<List<Chord>> chords,
                        Map<Time, Space> changes, Map<Column, Double> pauseInsets,
                        Signatures.Boundary prefix, Space width, Time duration, Break before, Underlay words,
                        double minimumScale, double spacingCredit) {
        Grid withInlineClefs(Map<Time, ClefSpace> clefs) {
            var fit = Underlay.withClefs(words, offsets, width, clefs);
            return new Grid(offsets, chords, changes, pauseInsets, prefix, width, duration, before, fit,
                    minimumScale, spacingCredit);
        }

        Grid compact() {
            offsets.replaceAll((column, space) -> space.compact());
            changes.replaceAll((time, space) -> space.compact());
            // Compact lines have no text constraints and never expand short gaps.
            return new Grid(offsets, chords, changes, pauseInsets, prefix, width.compact(), duration, before, null, 0, spacingCredit);
        }

        // A final double rule already provides a visual stop. Keep the last
        // head's minimum clearance and any bearings for dots, flags or text.
        double finalTrim(double scale, double rule) {
            if (rule == 0 || offsets.size() < 2 || (words != null && words.hasMarks())) return 0;
            Space last = offsets.lastEntry().getValue();
            double free = BAR_PADDING + (width.rhythmic - last.rhythmic) * scale
                    - (width.reserve - last.reserve);
            return Math.max(0, Math.min(free, rule + BAR_PADDING * scale));
        }

        double breath(Column release, double scale, double span) {
            var next = offsets.ceilingEntry(release);
            double right = next == null ? span : next.getValue().at(scale);
            return right - pauseInsets.get(next == null ? new Column(release.onset, 0) : next.getKey());
        }

        double position(Time time, double scale, double span) {
            var column = new Column(time, 0);
            var before = offsets.floorEntry(column);
            var after = offsets.ceilingEntry(column);
            if (before == null) return after == null ? FIRST_ATTACK : after.getValue().at(scale);
            double x = before.getValue().at(scale);
            if (before.getKey().onset.equals(time)) return x;
            double start = before.getKey().onset.quarters();
            double end = after == null ? duration.quarters() : after.getKey().onset.quarters();
            double target = after == null ? span : after.getValue().at(scale);
            if (end <= start) return target;
            double ratio = Math.min(1, (time.quarters() - start) / (end - start));
            return x + ratio * (target - x);
        }
    }

    /** Shared bearings and earliest release of the voices in one rhythmic column. */
    private static final class ColumnMetrics {
        double before, after;
        Time release;
        boolean dotted;
        private BitSet ledgers;

        // Each staff has two independent rows, one for each side.
        private void ledger(int row) {
            if (ledgers == null) ledgers = new BitSet();
            ledgers.set(row);
        }

        boolean sharesLedger(ColumnMetrics other) {
            return ledgers != null && other.ledgers != null && ledgers.intersects(other.ledgers);
        }

        int firstStaff = Integer.MAX_VALUE, lastStaff = -1;

        void include(int staff, Time end) {
            firstStaff = Math.min(firstStaff, staff);
            lastStaff = Math.max(lastStaff, staff);
            if (release == null || end.compareTo(release) < 0) release = end;
        }

        void reserveBefore(double width) { before = Math.max(before, width); }
        void reserveAfter(double width) { after = Math.max(after, width); }
    }

    private Grid grid(int bar) {
        if (rests.interior(bar))
            return new Grid(new TreeMap<>(), List.of(), Map.of(), Map.of(), Signatures.Boundary.EMPTY, new Space(0, 0), Time.ZERO, Break.AUTO, null, 0, 0);
        var columns = new TreeMap<Column, ColumnMetrics>();
        var rolled = new java.util.HashSet<Column>();
        var upFlags = new java.util.HashSet<Time>();
        var slides = new java.util.HashSet<Column>();
        var underlay = new Underlay.Builder();
        List<List<Chord>> plans = new ArrayList<>();
        var widths = new TreeMap<Time, Double>();
        Map<Column, Double> pauses = null;
        var prefix = Signatures.Boundary.at(score, bar, false);
        double stretch = 1, minimumWidth = 0, minimumScale = 0;
        Break before = Break.AUTO;
        Time duration = Time.ZERO;
        for (int staff = 0; staff < score.staves().size(); staff++) {
            Bar measure = score.staves().get(staff).get(bar);
            double size = Math.max(1, score.systemLayout().staffSize(staff, bar));
            if (measure.stretch() != 1) stretch = measure.stretch();
            before = before.combine(measure.before());
            for (var change : measure.signatures().tailMap(Time.ZERO, false).entrySet()) {
                Time time = change.getKey();
                widths.merge(time, inline(measure, time).width() * size, Math::max);
                columns.computeIfAbsent(new Column(time, 0), key -> new ColumnMetrics());
            }
            // Chord boxes share the same centered spacing constraints as syllables.
            for (Direction d : measure.directions()) {
                if (d.mark() == Mark.JUMP) minimumWidth = Math.max(minimumWidth, (Navigation.width(d) + .6) * size);
                if (d.mark() == Mark.BREATH) {
                    if (pauses == null) pauses = new TreeMap<>();
                    // The widest simultaneous mark reserves space once across the ensemble.
                    pauses.merge(Column.afterPause(measure, d), Breath.from(d).width * size, Math::max);
                }
                if (d.diagram() == null && d.mark() != Mark.FIGURED_BASS) continue;
                Column column = new Column(d.time(), 0);
                columns.computeIfAbsent(column, key -> new ColumnMetrics());
                underlay.harmony(column, staff, d, size);
            }
            if (measure.repeat() != null) {
                minimumWidth = Math.max(minimumWidth, 4.5 * size);
                if (measure.repeat().offset() > 0) before = before.combine(Break.KEEP);
                plans.add(List.of());
                Time length = measure.opening().meter().duration();
                if (length.compareTo(duration) > 0) duration = length;
                columns.computeIfAbsent(new Column(Time.ZERO, 0), key -> new ColumnMetrics());
                continue;
            }
            var chords = Chord.plan(measure, upFlags);
            plans.add(chords);
            for (Chord chord : chords) {
                Column column = new Column(chord.event());
                Time end = chord.event().onset().plus(chord.event().duration());
                ColumnMetrics metrics = columns.computeIfAbsent(column, key -> new ColumnMetrics());
                metrics.include(staff, end);
                if (end.compareTo(duration) > 0) duration = end;
                for (var head : chord.heads()) {
                    Event note = measure.events().get(head.index());
                    for (Lyric lyric : note.style().lyrics())
                        underlay.lyric(column, staff, note.voice(), lyric, size);
                    if (!measure.tab() && note.printedLedger()) {
                        if (head.y() <= measure.ruleInset() - 1) metrics.ledger(2 * staff);
                        if (head.y() >= 5 - measure.ruleInset()) metrics.ledger(2 * staff + 1);
                    }
                    if (note.printedDots() > 0) metrics.dotted = true;
                    if (!note.visible()) continue;
                    if (note.style().roll() != null) rolled.add(column);
                    if (!measure.tab()) for (String mark : note.marks()) {
                        var line = ChordLine.read(mark);
                        if (line == null) continue;
                        if (line.incoming()) metrics.reserveBefore(line.reserve(chord) * size);
                        else metrics.reserveAfter(line.reserve(chord) * size);
                    }
                    if (note.style().bend() != null)
                        metrics.reserveAfter((chord.after() + BendLayout.reserve(note, measure.tab())) * size);
                    for (Endpoint endpoint : note.style().endpoints()) {
                        if (endpoint.kind() == CurveKind.LET_RING) {
                            double extension = TieFit.RING_LENGTH + (chord.heads().size() > 1 ? .65 : 0);
                            metrics.reserveAfter((chord.after() + extension) * size);
                            continue;
                        }
                        if (endpoint.kind() == CurveKind.BEND) {
                            if (endpoint.start()) metrics.reserveAfter((chord.after() + 1.65) * size);
                            else if (note.onset().equals(Time.ZERO)) metrics.reserveBefore(1.5 * size);
                            continue;
                        }
                        if (!endpoint.kind().connectsHeads()) continue;
                        if (!endpoint.start()) {
                            if (note.onset().equals(Time.ZERO) && !note.grace())
                                metrics.reserveBefore((chord.before() + 1.5) * size);
                            continue;
                        }
                        slides.add(column);
                        double extra = note.grace() ? 1.15 : 0;
                        if (endpoint.slide().wavy()) extra = Math.max(extra, 1);
                        String label = endpoint.slide().label();
                        if (!label.isBlank()) extra = Math.max(extra, Math.min(12, TextMetrics.ems(label) * 1.45));
                        if (extra > 0) metrics.reserveAfter((chord.after() + extra) * size);
                    }
                }
                double extraBearing = (size - 1) * 1.1;
                metrics.reserveBefore(chord.before() * size + extraBearing);
                metrics.reserveAfter(chord.after() * size + extraBearing);
            }
        }
        if (score.systemLayout().sizeChange(bar)) before = before.combine(Break.SYSTEM);
        // Resolve each release against all voices, including grace notes at the same beat.
        Map<Column, Double> pauseWidths = pauses == null ? Map.of() : new TreeMap<>();
        Map<Column, Double> pauseInsets = pauses == null ? Map.of() : new TreeMap<>();
        if (pauses != null) for (var pause : pauses.entrySet()) {
            Time time = pause.getKey().onset;
            Column next = columns.ceilingKey(pause.getKey());
            if (next == null || !next.onset.equals(time)) {
                next = new Column(time, 0);
                if (time.compareTo(duration) < 0) columns.computeIfAbsent(next, key -> new ColumnMetrics());
            }
            pauseWidths.merge(next, pause.getValue(), Math::max);
        }
        NavigableMap<Column, Space> offsets = new TreeMap<>();
        Map<Time, Space> changes = new TreeMap<>();
        double fixed = FIRST_ATTACK, rhythmic = 0, reserve = 0, graceReserve = 0, ledgerWeight = 0, spacingCredit = 0;
        Column last = null;
        ColumnMetrics previous = null;
        for (var entry : columns.entrySet()) {
            Column current = entry.getKey();
            ColumnMetrics metrics = entry.getValue();
            if (last != null) {
                double span = current.onset.quarters() - last.onset.quarters();
                if (last.grace > 0) fixed += GRACE_GAP;
                else {
                    double pulse = pulse(span);
                    double gap = Math.max(1.7, pulse);
                    // A short note needs room for its head even in a tight
                    // system. Longer values can give up more of their width.
                    double minimum = minimumGap(gap, span, 1.45);
                    // When another voice enters before any note in this column
                    // ends, give it the elapsed fraction of the shortest note's
                    // width. A dot can share the gap with that other voice.
                    if (previous.release != null && current.onset.compareTo(previous.release) < 0) {
                        double length = previous.release.quarters() - last.onset.quarters();
                        gap = rhythm(length) * (span / length);
                        if (previous.dotted && metrics.release != null
                                && (previous.lastStaff < metrics.firstStaff || metrics.lastStaff < previous.firstStaff))
                            minimum -= .5 * Math.min(previous.after, Chord.DOT_ADVANCE);
                    }
                    if (upFlags.contains(last.onset)) {
                        // Allow the free flag, the next head and a narrow gap.
                        // The ordinary rhythmic spacing already covers most longer values.
                        double room = Chord.FLAG_GAP - previous.after - metrics.before;
                        minimum = Math.max(minimum, room);
                    }
                    // A clipped slide still needs a visible stroke between the
                    // head bearings. An upward flag projects beyond its head.
                    if (slides.contains(last))
                        minimum = Math.max(minimum, upFlags.contains(last.onset) ? 3.65 : 2.8);
                    double ideal = Math.max(minimum, gap * stretch);
                    double credit = sharedGap(ideal - minimum, span, previous.after, metrics.before);
                    double natural = ideal - credit;
                    if (current.grace > 0) {
                        // The first grace note leads into this beat. Share its fixed
                        // gap with the previous beat, retaining the full collision
                        // floor when a tight line switches to compact spacing.
                        double shared = Math.min(GRACE_GAP, natural - minimum);
                        fixed -= shared;
                        minimum += shared;
                        graceReserve += minimum;
                        spacingCredit += shared;
                    } else if (natural < 2.4 && previous.sharesLedger(metrics)) {
                        // Keep the weight within the scalable width in either mode.
                        ledgerWeight += Math.min(natural, LEDGER_BIAS * (natural - minimum));
                    }
                    // Free flags and slides need the full gap for their own ink.
                    if (span < .25 && current.grace == 0 && !upFlags.contains(last.onset) && !slides.contains(last))
                        underlay.shortGap(current, natural, Math.min(gap, pulse) * stretch);
                    spacingCredit += credit;
                    minimumScale = Math.max(minimumScale, minimum / natural);
                    reserve += minimum;
                    rhythmic += natural;
                }
            }
            // Fix the gap before grace notes, inline signatures and accidentals.
            // Store its centre relative to the next attack so lyric fitting and
            // system justification can move the column without losing the mark.
            Double pause = pauseWidths.get(current);
            if (pause != null) fixed += pause + .85;
            double boundary = fixed;
            Double change = widths.remove(current.onset);
            if (change != null) {
                changes.put(current.onset, new Space(fixed - .65, rhythmic, reserve, graceReserve, ledgerWeight));
                fixed += change;
            }
            if (rolled.contains(current)) {
                arpeggios.reserve(bar, current.onset, current.grace, metrics.before);
                fixed += Arpeggios.WIDTH;
            }
            fixed += metrics.before;
            if (pause != null) pauseInsets.put(current, fixed - boundary + pause / 2 + .95);
            offsets.put(current, new Space(fixed, rhythmic, reserve, graceReserve, ledgerWeight));
            fixed += metrics.after;
            previous = metrics;
            last = current;
        }
        for (var pause : pauseWidths.entrySet()) {
            if (pauseInsets.containsKey(pause.getKey())) continue;
            fixed += pause.getValue() + .85;
            pauseInsets.put(pause.getKey(), pause.getValue() / 2 + .55);
        }
        double remaining = last == null ? 0 : duration.quarters() - last.onset.quarters();
        double tail = last == null ? 1.25 : Math.max(1.2, rhythm(remaining) - BAR_PADDING);
        boolean silent = columns.size() <= 1 && plans.stream().flatMap(List::stream)
                .allMatch(c -> c.event().step() == null);
        double minimumTail = silent ? Math.min(tail, 2.35) : minimumGap(tail, remaining, 1.1);
        // The last system can give back the bar padding during final trimming.
        if (last != null && upFlags.contains(last.onset) && bar + 1 == score.staves().get(0).size())
            minimumTail = Math.max(minimumTail, Chord.STEM_OFFSET + Chord.FLAG_WIDTH + .2
                    - previous.after);
        double endGap = Math.max(minimumTail, tail * stretch);
        if (last != null) {
            double credit = sharedGap(endGap - minimumTail, remaining, previous.after, 0);
            endGap -= credit;
            spacingCredit += credit;
        }
        if (score.form().at(bar + 1) == Form.Rule.SINGLE) {
            // The single stroke is centered on the boundary. Its inner half
            // occupies some of the space after the last attack.
            endGap += Barlines.LIGHT / 2;
            spacingCredit -= Barlines.LIGHT / 2;
        }
        Space width = new Space(fixed + BAR_PADDING, rhythmic + endGap, reserve + minimumTail, graceReserve, ledgerWeight);
        int count = rests.count(bar);
        if (count > 0) {
            width = new Space(6, 4 + Math.min(8, Math.sqrt(count) * 3), 3);
            spacingCredit = 0;
        }
        // Short bars must still hold their repeat symbol or closing instruction.
        if (minimumWidth > width.fixed + width.reserve)
            width = width.shift(minimumWidth - width.reserve - width.fixed);
        return new Grid(offsets, plans, changes, pauseInsets, prefix, width, duration, before,
                underlay.build(offsets, width), minimumScale, spacingCredit);
    }

    private static double fitUnderlay(List<Grid> grids, int first, int end, double scale,
                                      double header, List<LyricLayout> lanes, boolean apply, double share) {
        var cursor = new Underlay.Cursor(header, lanes);
        double padding = 0;
        for (int i = first; i < end; i++) {
            Grid grid = grids.get(i);
            if (grid.words == null) {
                cursor.advance(grid.width.at(scale));
                continue;
            }
            var offsets = apply ? new TreeMap<Column, Space>() : null;
            double extra = grid.words.fit(scale, cursor, offsets, apply ? grid.changes : null, i + 1 == end ? share : 0);
            padding += extra;
            if (apply) {
                Space width = grid.width.shift(extra);
                grids.set(i, new Grid(offsets, grid.chords, grid.changes, grid.pauseInsets, grid.prefix, width,
                        grid.duration, grid.before, null, 0, grid.spacingCredit));
            }
        }
        return padding;
    }

    private double justify(List<Grid> grids, int first, int end, SystemPlan plan,
                           double header, List<LyricLayout> lanes, double[] shared) {
        double target = plan.padding, fixed = 0, rhythmic = 0, graceReserve = 0, ledgerWeight = 0;
        double allowance = 0, expansionCredit = 0;
        boolean fitColumns = false;
        for (int i = first; i < end; i++) {
            Grid grid = grids.get(i);
            if (!grid.changes.isEmpty()) {
                var inline = inlineClefs(i, grid);
                if (!inline.isEmpty()) {
                    for (ClefSpace clef : inline.values()) allowance += clef.width;
                    grid = grid.withInlineClefs(inline);
                    grids.set(i, grid);
                }
            }
            if (grid.words != null) {
                fitColumns = true;
                expansionCredit += grid.words.expansionCredit();
            }
            target += grid.width.fixed + grid.width.rhythmic * plan.scale;
            graceReserve += grid.width.graceReserve;
            ledgerWeight += grid.width.ledgerWeight;
            fixed += grid.width.fixed;
            rhythmic += grid.width.rhythmic;
        }
        var clefs = new ArrayList<ClefSpace>();
        for (int i = first + 1; i <= end; i++) {
            var boundary = i == end ? plan.trailer : grids.get(i).prefix;
            if (boundary.clefSpace() <= 0) continue;
            var clef = clefSpace(grids.get(i - 1), i, boundary, i == end);
            if (clef == null) continue;
            allowance += clef.width;
            clefs.add(clef);
        }
        if (clefs.isEmpty() && !fitColumns && plan.scale >= 1) return plan.scale;
        if (clefs.isEmpty() && !fitColumns && ledgerWeight == 0) {
            if (graceReserve == 0) return plan.scale;
            if (target <= fixed + graceReserve) throw new StaffFit.NoRoom("Grace notes exceed system width");
            return (target - fixed - graceReserve) / (rhythmic - graceReserve);
        }
        Space line = new Space(fixed, rhythmic, 0, graceReserve, ledgerWeight);
        double low = 0, high = (target - fixed + allowance) / (rhythmic - expansionCredit);
        for (int step = 0; step < 30; step++) {
            double scale = (low + high) / 2;
            double used = line.at(scale);
            for (ClefSpace clef : clefs) {
                shared[clef.bar] = clef.shared(scale);
                used -= shared[clef.bar];
            }
            // Underlay padding never decreases between a chord and the end
            // of its measure. The unpadded clearance is a safe lower bound.
            if (fitColumns) used += fitUnderlay(grids, first, end, scale, header, lanes, false, shared[end - 1]);
            if (used > target) high = scale;
            else low = scale;
        }
        if (low == 0) throw new StaffFit.NoRoom(fitColumns ? "Text or signatures exceed system width"
                : "Grace notes exceed system width");
        for (ClefSpace clef : clefs) shared[clef.bar] = clef.shared(low);
        if (fitColumns) fitUnderlay(grids, first, end, low, header, lanes, true, shared[end - 1]);
        return low;
    }

    // The fixed bearings already include accidentals and dots. Let them
    // occupy part of the flexible gap, retaining the full collision floor.
    // Intervals longer than a quarter can absorb more of the first dot.
    // Use the next attack on any staff, even when the dotted note sustains.
    private static double sharedGap(double flexible, double span, double trailing, double leading) {
        double share = span > 1 ? .75 : .5;
        return Math.min(flexible, .5 * leading + share * Math.min(Chord.DOT_ADVANCE, trailing));
    }

    // A flatter spacing curve gives brief notes more room at normal density.
    // Their glyphs still fit at the same minimum on a crowded written line.
    private static double minimumGap(double gap, double quarters, double bearing) {
        return quarters <= .25 ? bearing : Math.max(bearing, .55 * gap);
    }

    private static final double MIN_WRITTEN_SCALE = .68;
    private static final double LEDGER_BIAS = 3;
    private static final double GRACE_GAP = 2.05;
    private static final double FIRST_ATTACK = 1.6;
    private static final double BAR_PADDING = 1;
    private static final double QUARTER_SPACE = 4.8;
    private static final double RAGGED_SCALE = 3.5 / QUARTER_SPACE;

    private double rhythm(double quarters) {
        return Math.max(1.7, pulse(quarters));
    }

    private double pulse(double quarters) {
        // Anchor the quarter note. Each doubling multiplies its gap by the score's spacing ratio.
        return QUARTER_SPACE * Math.pow(quarters, spacingExponent);
    }

    private static Signatures inline(Bar bar, Time time) {
        return new Signatures(bar.signatures().lowerEntry(time).getValue(), bar.at(time),
                false, bar.height(), bar.tab());
    }

    private record SystemPlan(int end, double left, double header, double scale, double right, boolean compact,
                              double padding, Signatures.Boundary trailer) {}

    private static boolean changesClef(List<Bar> bars, int end) {
        return !bars.get(end - 1).closing().clef().equals(bars.get(end).opening().clef());
    }

    // A clef occupies only the staff that changes. Check its
    // clearance at the actual scale, including compressed ledger gaps.
    record ClefSpace(int bar, double width, Space end, List<Space> edges) {
        double shared(double scale) {
            double right = end.at(scale);
            double spare = width;
            for (Space edge : edges) spare = Math.min(spare, right - edge.at(scale));
            return Math.max(0, spare);
        }
    }

    // A voice on another staff can keep its rhythm through a clef change.
    // Never borrow the same space twice across successive signatures.
    private Map<Time, ClefSpace> inlineClefs(int index, Grid grid) {
        var result = new TreeMap<Time, ClefSpace>();
        Time from = Time.ZERO;
        for (var entry : grid.changes.entrySet()) {
            Time time = entry.getKey();
            var edges = new ArrayList<Space>();
            double width = 0;
            for (int staff = 0; staff < grid.chords.size(); staff++) {
                Bar bar = score.staves().get(staff).get(index);
                if (!bar.signatures().containsKey(time)) continue;
                Signatures change = inline(bar, time);
                if (change.current().clef().equals(change.previous().clef())
                        || !change.current().key().sameKey(change.previous().key())
                        || !change.current().meter().equals(change.previous().meter())) {
                    width = 0;
                    break;
                }
                double size = Math.max(1, score.systemLayout().staffSize(staff, index));
                width = Math.max(width, change.width() * size);
                for (Chord chord : grid.chords.get(staff)) {
                    Time onset = chord.event().onset();
                    if (onset.compareTo(from) < 0 || onset.compareTo(time) >= 0) continue;
                    Space pos = grid.offsets.get(new Column(chord.event()));
                    edges.add(pos.shift((chord.after() + 1.55) * size));
                }
            }
            if (width > 0 && !edges.isEmpty()) result.put(time, new ClefSpace(index, width, entry.getValue(), edges));
            from = time;
        }
        return result;
    }

    private ClefSpace clefSpace(Grid grid, int end, Signatures.Boundary trailer, boolean terminal) {
        if (!terminal && (trailer.entry() > 0 || score.form().at(end) != Form.Rule.SINGLE
                || score.form().forwards().contains(end))) return null;
        double width = trailer.clefSpace();
        if (width <= 0 || grid.offsets.isEmpty() || rests.count(end - 1) != 0 || rests.interior(end - 1))
            return null;
        double minimum = grid.width.reserve - grid.offsets.lastEntry().getValue().reserve;
        var edges = new ArrayList<Space>();
        for (int staff = 0; staff < grid.chords.size(); staff++) {
            var bars = score.staves().get(staff);
            boolean changed = terminal ? trailer.warnsClef(bars, end) : changesClef(bars, end);
            if (!changed) continue;
            for (Chord chord : grid.chords.get(staff)) {
                Space pos = grid.offsets.get(new Column(chord.event()));
                edges.add(pos.shift(chord.after() + BAR_PADDING + minimum));
            }
        }
        return new ClefSpace(end - 1, width, grid.width, edges);
    }

    /** Minimize uneven density across a passage, respecting all written breaks. */
    private SystemPlan[] planSystems(List<Grid> grids, double width, int[] crossings) {
        int count = grids.size();
        var plans = new SystemPlan[count];
        var costs = new double[count + 1];
        var splitKeeps = new int[count + 1];
        var trailers = new Signatures.Boundary[count + 1];
        for (int end = 1; end <= count; end++) trailers[end] = Signatures.Boundary.at(score, end, true);
        for (int first = count - 1; first >= 0; first--) {
            if (rests.interior(first)) continue;
            double header = 0, preferred = 0, minimumHeader = 0;
            for (int staff = 0; staff < score.staves().size(); staff++) {
                var signature = Signatures.start(score, staff, first);
                double factor = score.systemLayout().staffSize(staff, first);
                double measured = signature.width() * factor;
                header = Math.max(header, measured);
                preferred = Math.max(preferred, measured + signature.openingSpace() * factor);
                minimumHeader = Math.max(minimumHeader, measured - signature.openingInset() * factor);
            }
            var opening = grids.get(first).offsets;
            // Let leading symbols use the open space beside the signatures.
            // A repeat sign needs its own column before those symbols.
            var openingNote = opening.firstEntry();
            double lead = openingNote == null ? 0 : Math.max(0, openingNote.getValue().fixed - FIRST_ATTACK);
            if (openingNote != null && openingNote.getKey().grace > 0) lead += GRACE_GAP;
            if (Barlines.opening(score.form(), first) > 0) minimumHeader = header;
            double adjustment = Math.max(minimumHeader, preferred - lead) - header;
            var insets = score.systemLayout().at(first);
            double printable = width - paper.left() - paper.right() - insets.right();
            double left = paper.left() + Math.max(insets.left(), labelShift + score.names().indent(first, printable - labelShift));
            double capacity = width - left - paper.right() - insets.right() - header;
            double fixed = 0, rhythmic = 0, reserve = 0, spacingCredit = 0;
            Underlay.Cursor underlay = null;
            double padding = 0, leading = 0, minimumScale = 0;
            boolean isolated = true;
            boolean changedMeter = false;
            int paddedBars = 0, columns = 0;
            costs[first] = Double.POSITIVE_INFINITY;
            splitKeeps[first] = Integer.MAX_VALUE;
            for (int i = first; i < count; i++) {
                Grid next = grids.get(i);
                if (i != first && next.before.forced()) break;
                changedMeter |= next.prefix.time() > 0;
                columns += next.offsets.size();
                fixed += next.width.fixed + (i == first ? 0 : next.prefix.width())
                        + Barlines.opening(score.form(), i) + Barlines.closing(score.form(), i + 1);
                rhythmic += next.width.rhythmic;
                spacingCredit += next.spacingCredit;
                reserve += next.width.reserve;
                minimumScale = Math.max(minimumScale, next.minimumScale);
                // Cost the candidate as one line so a new verse can use space
                // before the barline without stealing it from a continuing word.
                if (next.words != null && next.words.hasMarks()) {
                    if (underlay == null) {
                        underlay = new Underlay.Cursor(0, List.of());
                        underlay.advance(leading);
                    }
                    double extra = next.words.fit(MIN_WRITTEN_SCALE, underlay, null, null, 0);
                    padding += extra;
                    fixed += extra;
                } else if (underlay == null) leading += next.width.at(MIN_WRITTEN_SCALE);
                else underlay.advance(next.width.at(MIN_WRITTEN_SCALE));
                if (rests.count(i) == 0) paddedBars++;
                isolated &= next.offsets.size() == 1 && rests.count(i) == 0;
                if (fixed >= capacity) break;
                int end = i + 1;
                if (rests.interior(end)) continue;
                var trailer = trailers[end];
                double available = capacity - trailer.before() - trailer.after();
                if (fixed >= available) continue;
                double scale = (available - fixed) / rhythmic;
                // Keep an authored final line under the same rules as earlier lines.
                boolean written = end < count ? grids.get(end).before.forced()
                        : grids.get(first).before.forced();
                // Only squeeze the part of each gap above its collision minimum.
                // Automatic lines retain some of that flexibility for visual separation.
                double flexible = rhythmic - reserve;
                double room = available - fixed - reserve;
                // Avoid crowding runs of short notes. A complete meter passage
                // can use more of the flexible space to keep its bars together.
                boolean completeMeter = changedMeter && trailer.time() > 0 && trailers[i].time() == 0;
                double fraction = rhythmic < columns * QUARTER_SPACE ? .30 : .20;
                double breathingRoom = completeMeter ? Math.max(.10 * flexible, .075 * reserve)
                        : Math.max(fraction * flexible, .15 * reserve);
                // A single bar cannot break any further. Protect its head
                // clearance even if no extra breathing room remains.
                boolean indivisible = i == first && scale < minimumScale;
                boolean compact = underlay == null && scale < Math.max(.83, minimumScale) && flexible > 0
                        && room >= (written || indivisible ? 0 : breathingRoom);
                if (i > first && !compact && scale < (written ? MIN_WRITTEN_SCALE : .83)) {
                    if (scale < MIN_WRITTEN_SCALE && fixed + reserve > capacity) break;
                    continue;
                }
                // Compare line densities before sharing space with neighboring
                // symbols so a run of accidentals still counts toward crowding.
                double spare = (available - fixed - rhythmic - spacingCredit) / available;
                double penalty = spare * spare * (spare < 0 ? 2 : 1);
                // If the written line fits at its minimum, splitting it
                // costs more than compressing even a long run of rests.
                if (compact) penalty = Math.min(penalty, .95);
                // Prefer opening a line with a new meter. A lone changed bar
                // followed by another warning meter crowds the end of a line.
                // Keep this preference weaker than adding a system.
                if (!written && i > first && trailer.time() > 0) {
                    // A meter boundary can absorb a little extra white space.
                    if (spare > 0) penalty *= .25;
                    penalty += trailers[i].time() > 0 ? .1 : -.1;
                }
                // A slightly loose final line is preferable to a crowded ending.
                if (end == count && !written) penalty *= spare > 0 ? .75 : 1.25;
                double trim = 0;
                if (end == count && scale > 1) {
                    // Include instrument labels and signatures in the occupied fraction.
                    // Exclude the header gap, bar-end padding and closing rule.
                    double occupied = left - paper.left() + header - Signatures.GAP + fixed - paddedBars * BAR_PADDING
                            - Barlines.closing(score.form(), end);
                    boolean singleAttacks = isolated && underlay == null;
                    double ragged = Math.max(RAGGED_SCALE, minimumScale);
                    occupied += singleAttacks ? reserve : rhythmic * ragged;
                    if (occupied < printable * score.lastSystemFillLimit()) {
                        // An isolated onset has no following attack to space against.
                        scale = singleAttacks ? Math.max(MIN_WRITTEN_SCALE, Math.min(1, rhythm(2) * paddedBars / rhythmic))
                                : ragged;
                        if (underlay == null) trim = next.finalTrim(scale, Barlines.closing(score.form(), end));
                    }
                }
                // When two lines fit similarly, prefer the end of a phrase. Cap the
                // cost so tied chords in a large ensemble cannot dominate spacing.
                if (!written) penalty += .01 * Math.min(3, crossings[end]);
                double cost = 1 + penalty + costs[end];
                // First minimize violations of explicit keeps. A run too wide for one
                // system can still split at its best feasible boundary.
                int splits = splitKeeps[end];
                if (end < count && grids.get(end).before == Break.KEEP) splits++;
                if (splits < splitKeeps[first] || splits == splitKeeps[first] && cost <= costs[first]) {
                    splitKeeps[first] = splits;
                    costs[first] = cost;
                    double right = left + header + fixed + rhythmic * scale - trim;
                    // Adjust only after choosing the break. Give unused header
                    // space back to the rhythmic gaps, keeping the right edge.
                    double floor = Math.max(minimumScale, MIN_WRITTEN_SCALE);
                    double surplus = compact ? room : Math.max(0, scale - floor) * rhythmic;
                    double extra = trim == 0 ? Math.min(adjustment, surplus) : 0;
                    if (compact) scale = (room - extra) / flexible;
                    else scale -= extra / rhythmic;
                    plans[first] = new SystemPlan(end, left, header + extra, scale, right, compact, padding, trailer);
                }
            }
            if (plans[first] == null) throw new StaffFit.NoRoom("Measure too wide for page");
        }
        return plans;
    }

    private void measure(Bar bar, Grid grid, double scale, double origin, double span,
                         int staff, int i, double top, LyricLayout lyrics, Expressions marks, TupletLayout tuplets,
                         Barlines barlines, Curves curves, double factor) {
        int noteStart = anchors.size();
        if (bar.repeat() != null) {
            MeasureRepeats.draw(ink, anchors, bar, staff, i, top, origin / factor, span / factor,
                    barlines.center(i + 1, false) / factor);
        } else {
            new Notation(ink, anchors, staff, i, top, cross, tuplets, curves, factor).draw(bar, grid.chords.get(staff),
                    (origin + span / 2) / factor, (origin + span) / factor,
                    event -> (origin + grid.offsets.get(new Column(event)).at(scale)) / factor);
        }
        var notes = anchors.subList(noteStart, anchors.size());
        if (bar.repeat() == null) lyrics.measure(bar, notes, grid.duration);
        for (Direction d : bar.directions()) {
            double at = (origin + grid.position(d.time(), scale, span)) / factor;
            if (d.mark() == Mark.OCTAVE_END && d.time().equals(Time.ZERO)) {
                // Stop inside the previous bar, before any courtesy clef or repeat sign.
                double previous = origin - Barlines.opening(score.form(), i) - grid.prefix.width()
                        - Barlines.closing(score.form(), i);
                at = previous / factor - .45;
            } else if (d.mark() == Mark.JUMP && (d.time().equals(Time.ZERO) || d.time().compareTo(grid.duration) >= 0)) {
                at = barlines.center(i + 1, false) / factor;
            } else if (d.mark() == Mark.SIGN && d.time().equals(Time.ZERO)) {
                at = barlines.center(i, true) / factor;
            } else if (d.mark() == Mark.BREATH) {
                at = (origin + grid.breath(Column.afterPause(bar, d), scale, span)) / factor;
            } else if (d.mark() == Mark.LEFT_FERMATA || d.mark() == Mark.RIGHT_FERMATA) {
                boolean opening = d.mark() == Mark.LEFT_FERMATA;
                at = barlines.center(opening ? i : i + 1, opening) / factor;
            } else if (d.mark() == Mark.FERMATA && d.eventIndex() < 0) {
                // Native fermatas precede the event at the cursor. A full rest
                // has a printed centre independent of its playback column.
                for (Anchor anchor : notes) {
                    Event event = bar.events().get(anchor.index());
                    if (event.visible() && !event.grace() && event.onset().equals(d.time())) {
                        at = anchor.headX();
                        break;
                    }
                }
            } else if (d.eventIndex() >= 0 && d.extension() != null && d.extension().action().closes()) {
                // A MusicXML wavy-line stop includes the note it is attached to.
                var event = bar.events().get(d.eventIndex());
                at = (origin + grid.position(event.onset().plus(event.duration()), scale, span)) / factor;
            } else if (d.eventIndex() >= 0) {
                for (Anchor anchor : notes) {
                    if (anchor.index() != d.eventIndex()) continue;
                    at = anchor.headX();
                    break;
                }
            }
            barlines.direction(marks, d, at, i, staff, score, factor);
        }
    }

    private Expressions.Extent finishSection(List<Bar> bars, int first, int end,
                                              double left, double right, double top, double width,
                                              int inkStart, int anchorStart, TupletLayout tuplets,
                                              Expressions marks, LyricLayout lyrics, Curves curves) {
        Bar start = bars.get(first);
        tuplets.draw(ink, inkStart, top, start.height(), left, right);
        var line = new Curves.SystemLine(left, right, top, start.height(), start.ruleSpacing(),
                anchors.subList(anchorStart, anchors.size()), new ArrayList<>(ink.subList(inkStart, ink.size())));
        curves.draw(line, first, end, ink, marks);
        // Closing directions at the next downbeat belong to the previous fragment.
        if (end < bars.size()) {
            for (Direction d : bars.get(end).directions())
                if (d.time().equals(Time.ZERO) && (d.mark() == Mark.STOP || d.mark() == Mark.OCTAVE_END
                        || d.eventIndex() < 0 && d.extension() != null
                        && d.extension().action().closes()))
                    marks.add(d, right - .45);
        }
        var extent = marks.finish(ink, inkStart, left, right, top, start.height(), width);
        return lyrics.draw(ink, extent, left, right);
    }

    private Scene systems(double width, boolean paged, double[] compression, Pagination.StaffAdjustment[] adjustments) {
        if (!Double.isFinite(width) || width < 30) throw new StaffFit.NoRoom("Page too narrow");
        List<Grid> grids = new ArrayList<>();
        for (int i = 0; i < score.staves().get(0).size(); i++) grids.add(grid(i));
        // With written turns, give spare height to the space between systems.
        // Automatic pagination uses the roomier clearance when costing page breaks.
        boolean fixedPages = paged && paper.spacing().staves() == null
                && grids.stream().skip(1).anyMatch(grid -> grid.before == Break.PAGE);
        var bridges = new CrossSlurs(score);
        var curves = bridges.local;
        SystemPlan[] plans = planSystems(grids, width, bridges.crossings(grids.size()));
        double[] shared = new double[grids.size()];
        var heading = new Heading(score.credits(), paper, width);
        var lyrics = score.staves().stream().map(LyricLayout::new).toList();
        double y = 10, previousBottom = 0, previousRule = 0;
        Skyline previous = null;
        int count = score.staves().size();
        List<Expressions> expressions = new ArrayList<>();
        for (int i = 0; i < count; i++) expressions.add(new Expressions());
        for (int first = 0; first < grids.size();) {
            int firstInk = ink.size(), firstAnchor = anchors.size();
            double inkTop = y, minimumGap = 0;
            int flexibleGaps = 0;
            var adjustment = adjustments == null ? null : adjustments[boxes.size()];
            double tighten = compression == null ? 0 : compression[boxes.size()];
            SystemPlan plan = plans[first];
            int end = plan.end;
            if (plan.compact) {
                for (int i = first; i < end; i++)
                    if (!rests.interior(i)) grids.set(i, grids.get(i).compact());
            }
            double left = plan.left, header = plan.header;
            double scale = justify(grids, first, end, plan, header, lyrics, shared);
            var visible = score.visibility().select(score, first, end, curves, expressions, lyrics);
            var required = new java.util.BitSet(count);
            bridges.show(required, first, end);
            visible.or(required);
            var sections = new StaffSections(score, first, end, visible, required);
            var opening = sections.opening();
            var occupied = (java.util.BitSet) visible.clone();
            boolean authored = score.visibility() == StaffVisibility.AUTHORED;
            if (authored) {
                for (int staff = 0; staff < count; staff++) {
                    if (score.systemLayout().display(staff, first, end) == SystemLayout.StaffDisplay.CUTAWAY)
                        occupied.set(staff);
                }
            }
            if (occupied.isEmpty()) occupied.set(0);
            int leading = occupied.nextSetBit(0);
            double[] tops = new double[count], bottoms = new double[count];
            var barlines = new Barlines(score.form(), first, end, left + header, plan.trailer.doubleRule());
            double ruleEnd = plan.right + plan.trailer.before();
            double staffEnd = ruleEnd + plan.trailer.after();
            double bottomLine = y;
            for (int staff = 0; staff < count; staff++) {
                double top = occupied.get(staff) || staff < leading ? y : tops[occupied.previousSetBit(staff)];
                int rowStart = ink.size();
                bridges.startRow(staff, rowStart);
                var bars = score.staves().get(staff);
                Bar start = bars.get(first);
                double factor = score.systemLayout().staffSize(staff, first);
                double clearance = 2 - tighten;
                if (staff > leading && occupied.get(staff)) {
                    Double gap = score.systemLayout().staffGap(first, staff);
                    int above = occupied.previousSetBit(staff - 1);
                    var spacing = paper.spacing().staves();
                    boolean braced = score.braced(above, staff);
                    boolean flexible = gap == null && !braced;
                    if (flexible) flexibleGaps++;
                    if (gap != null) gap -= tighten;
                    else if (spacing != null) {
                        double reduction = adjustment == null ? 0 : adjustment.reduction();
                        gap = spacing.gap(braced, Math.max(tighten, reduction));
                        // The header reserves two spaces above and below each staff.
                        // Narrow pairs can use this padding up to the ink clearance floor.
                        clearance = Math.max(spacing.clearance(), Math.min(clearance, gap - 2 * Expressions.HEADER_PADDING));
                    }
                    if (flexible && adjustment != null && adjustment.ordinaryFloor() > 0)
                        gap = Math.max(gap == null ? 0 : gap, adjustment.ordinaryFloor());
                    var prior = score.staves().get(above).get(first);
                    double inset = start.ruleInset() * factor + prior.ruleInset() * score.systemLayout().staffSize(above, first);
                    var spacers = score.systemLayout().spacers();
                    if (!spacers.isEmpty()) {
                        double base = gap == null ? top - bottoms[above] + inset : gap;
                        var adjusted = spacers.gap(above, staff, first, end, base);
                        if (adjusted != null) {
                            gap = adjusted;
                            clearance = Math.max(.5, Math.min(clearance, gap - 2 * Expressions.HEADER_PADDING));
                        }
                    }
                    if (gap != null) top = bottoms[above] + gap - inset;
                }
                top /= factor;
                int anchorStart = anchors.size();
                double right = plan.right + (plan.trailer.warnsClef(bars, end) ? 0 : plan.trailer.clefSpace());
                Expressions marks = expressions.get(staff);
                String number = staff == leading ? score.numbering().system(first) : "";
                double numberWidth = 1.5 * TextMetrics.ems(number);
                if (!number.isEmpty()) marks.reserveNumber(left, numberWidth, top, factor);
                double x = left + header;
                var extent = new Expressions.Extent(top - Expressions.HEADER_PADDING,
                        top + start.height() + Expressions.HEADER_PADDING, new Skyline(width / factor, top, top + start.height()));
                for (int section = first; section < end;) {
                    int stop = sections.runEnd(staff, section);
                    boolean printed = sections.prints(staff, section);
                    double lineStart = section == first ? left : x;
                    double sectionLeft = section == first ? left + header : x;
                    int sectionInk = ink.size(), sectionAnchor = anchors.size();
                    for (int i = 0; i < start.lines(); i++) {
                        double line = top + start.ruleInset() + i * start.ruleSpacing();
                        ink.add(new Line(lineStart / factor, line, staffEnd / factor, line, .11));
                    }
                    if (section == first) Signatures.start(score, staff, first).draw(ink, left / factor, top);
                    int inkStart = ink.size();
                    if (stop == end) plan.trailer.warning(ink, bars, end, plan.right, top, factor);
                    var tuplets = new TupletLayout();
                    for (int i = section; i < stop; i++) {
                        Grid grid = grids.get(i);
                        if (i != first && grid.prefix != Signatures.Boundary.EMPTY) {
                            if (StaffSections.reentry(score, staff, i) && !sections.prints(staff, i - 1))
                                grid.prefix.reentry(ink, bars, i, x, top, factor);
                            else grid.prefix.interior(ink, bars, i, x, barlines.closingWidthAfterClef(i), top, factor);
                            x += grid.prefix.width();
                            if (i == section) sectionLeft = x;
                        }
                        x += Barlines.opening(score.form(), i);
                        for (Time time : bars.get(i).signatures().tailMap(Time.ZERO, false).keySet())
                            inline(bars.get(i), time).draw(ink, (x + grid.changes.get(time).at(scale)) / factor, top);
                        double origin = x;
                        double span = grid.width.at(scale);
                        if (i + 1 == end)
                            span = right - x - Barlines.closing(score.form(), end);
                        int restCount = rests.count(i);
                        int next = i + Math.max(1, restCount);
                        x += span + Barlines.closing(score.form(), next);
                        if (next < end && shared[i] > 0) {
                            // Move the boundary on every staff. Only the staff
                            // printing the clef loses usable measure width.
                            x -= shared[i];
                            if (changesClef(bars, next)) span -= shared[i];
                        }
                        if (staff == leading) barlines.set(next, next == end ? ruleEnd : x,
                                next == end ? Signatures.Boundary.EMPTY : grids.get(next).prefix);
                        if (restCount > 0) {
                            rests.draw(ink, anchors, bars, staff, i, origin / factor, top, span / factor);
                            for (Direction d : bars.get(i).directions())
                                barlines.direction(marks, d, origin / factor + 1.4, i, staff, score, factor);
                            i += restCount - 1;
                        } else {
                            measure(bars.get(i), grid, scale, origin, span, staff, i, top, lyrics.get(staff), marks,
                                    tuplets, barlines, curves.get(staff), factor);
                        }
                    }
                    if (stop < end) {
                        for (int i = 0; i < start.lines(); i++) {
                            Line rule = (Line) ink.get(sectionInk + i);
                            ink.set(sectionInk + i, new Line(rule.x(), rule.y(), x / factor, rule.endY(), rule.thickness()));
                        }
                    }
                    if (printed || authored) {
                        var fragment = finishSection(bars, section, stop, sectionLeft / factor, (stop == end ? right : x) / factor,
                                top, width / factor, inkStart, sectionAnchor, tuplets, marks, lyrics.get(staff), curves.get(staff));
                        if (printed && section == first && stop == end) extent = fragment;
                        else if (printed) {
                            extent.skyline().merge(fragment.skyline());
                            extent = new Expressions.Extent(Math.min(extent.top(), fragment.top()),
                                    Math.max(extent.bottom(), fragment.bottom()), extent.skyline());
                        }
                    }
                    if (!printed) ink.subList(sectionInk, ink.size()).clear();
                    section = stop;
                }
                if (factor != 1) {
                    var row = ink.subList(rowStart, ink.size());
                    if (!row.isEmpty()) {
                        var scaled = new Scaled(0, 0, factor, row);
                        row.clear();
                        ink.add(scaled);
                    }
                    anchors.subList(anchorStart, anchors.size()).replaceAll(a -> new Anchor(a.staff(), a.bar(), a.index(),
                            a.x() * factor, a.y() * factor, a.top() * factor, a.headX() * factor, a.stem(), factor));
                    extent.skyline().scale(factor);
                    extent = new Expressions.Extent(extent.top() * factor, extent.bottom() * factor, extent.skyline());
                    top *= factor;
                }
                if (!occupied.get(staff)) continue;
                Skyline skyline = extent.skyline();
                double edge = extent.top();
                if (staff == leading) {
                    if (!number.isEmpty()) {
                        ink.add(new Caption(Credits.Role.MEASURE, number, left, top - 1.6, 1.5, Align.LEFT));
                        edge = Math.min(edge, top - 3);
                        skyline.include(left, left + numberWidth, top - 3, top);
                    }
                    double beforeEnding = edge;
                    edge = barlines.endings(ink, edge);
                    if (edge < beforeEnding) skyline.include(0, width, edge, top);
                    var frames = score.systemLayout().framesAt(first);
                    if (!frames.isEmpty()) {
                        edge = Heading.frames(ink, frames, edge, paper, width, first == 0 ? score.credits() : List.of());
                        skyline.include(0, width, edge, top);
                    } else if (first == 0) edge = heading.above(ink, edge);
                    if (previous != null) {
                        double extra = previous.separation(skyline) - (edge - previousBottom);
                        // Adjacent envelopes can interlock wherever their ink clears.
                        double padding = previousBottom - previousRule + top - edge;
                        minimumGap = Math.max(7 - tighten - padding, Math.max(.65, 1.5 - tighten) - extra);
                    }
                }
                double needed;
                if (staff == leading) needed = previousBottom + 4 - edge;
                else if (fixedPages) needed = previous.staffShift(skyline, tighten);
                else needed = clearance - previous.separation(skyline);
                // On compressed pages even sixteenth-space rounding can add a page.
                // Keep exact clearance when moving the complete staff and its anchors.
                needed = Math.max(needed, cross.clearance(staff, tops, sections));
                double shift = Math.max(0, tighten > 0 ? needed : Math.ceil(16 * needed) / 16);
                if (shift > 0) {
                    StaffShift.move(ink.subList(rowStart, ink.size()), anchors.subList(staff == leading ? firstAnchor : anchorStart, anchors.size()), shift);
                    top += shift;
                }
                if (staff == leading) {
                    inkTop = edge + shift;
                }
                bottomLine = top + start.height() * factor;
                tops[staff] = top;
                bottoms[staff] = bottomLine;
                skyline.move(shift);
                previous = skyline;
                previousBottom = extent.bottom() + shift;
                y = top + staffDistance - tighten;
            }
            bridges.startRow(count, ink.size());
            cross.draw(ink, tops, sections);
            int beforeSlurs = ink.size();
            bridges.draw(score, first, end, left + header, plan.right, tops,
                    anchors.subList(firstAnchor, anchors.size()), ink);
            for (int i = beforeSlurs; i < ink.size(); i++) {
                Curve curve = (Curve) ink.get(i);
                for (int j = 0; j <= 16; j++) {
                    double at = curve.yAt(j / 16.0);
                    inkTop = Math.min(inkTop, at - curve.thickness());
                    previousBottom = Math.max(previousBottom, at + curve.thickness());
                }
            }
            arpeggios.draw(score, anchors.subList(firstAnchor, anchors.size()), first, end, ink, sections);
            // Keep the five-line coordinate grid for note placement, even on
            // reduced drum staves. Barline ends follow the visible rules.
            for (int staff = 0; staff < count; staff++) {
                double inset = Math.min(1, score.staves().get(staff).get(first).ruleInset())
                        * score.systemLayout().staffSize(staff, first);
                tops[staff] += inset;
                bottoms[staff] -= inset;
            }
            barlines.draw(ink, tops, bottoms, score, occupied, sections);
            double labelEdge = left - labelShift;
            score.names().draw(ink, first, labelEdge, labelEdge - paper.left(), tops, bottoms, opening);
            groups.draw(ink, left, tops, bottoms, opening);
            // A cutaway gap interrupts the opening rule. Collapsed staves
            // occupy no slot, so the rule continues across their neighbors.
            int run = -1, lastPrinted = -1;
            for (int staff = occupied.nextSetBit(0); staff >= 0; staff = occupied.nextSetBit(staff + 1)) {
                if (opening.get(staff)) {
                    if (run < 0) run = staff;
                    lastPrinted = staff;
                } else if (run >= 0) {
                    ink.add(new Line(left, tops[run], left, bottoms[lastPrinted], .16));
                    run = -1;
                }
            }
            if (run >= 0) ink.add(new Line(left, tops[run], left, bottoms[lastPrinted], .16));
            if (end == grids.size()) {
                previousBottom = Heading.trailing(ink, score.systemLayout().framesAt(end), previousBottom, paper, width);
                if (!(paged && score.numbering().running().suppliesRights()))
                    previousBottom = heading.below(ink, previousBottom);
            }
            boxes.add(new Pagination.SystemBox(first, end, grids.get(first).before == Break.PAGE,
                    inkTop, previousBottom, minimumGap, firstInk, ink.size(), firstAnchor, anchors.size(), occupied.cardinality(),
                    tops[leading] - inkTop, previousBottom - bottoms[occupied.length() - 1], flexibleGaps));
            previousRule = bottomLine;
            y = bottomLine + 16;
            first = end;
        }
        return new Scene(width, Math.max(y - 6, previousBottom + 4), ink, anchors);
    }

}
