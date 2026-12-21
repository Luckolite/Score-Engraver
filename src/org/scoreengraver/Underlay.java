package org.scoreengraver;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;

import static org.scoreengraver.HorizontalLayout.ClefSpace;
import static org.scoreengraver.HorizontalLayout.Column;
import static org.scoreengraver.HorizontalLayout.Space;
import static org.scoreengraver.Score.*;

/** Fits shared attack positions to rhythmic gaps, inline clefs and independent rows of text or diagrams. */
final class Underlay {
    private static final double GAP = .85;

    private record Row(int staff, LyricLayout.Lane lyric, boolean below) {}
    private record Mark(double left, double right, boolean extend, double overhang, double gap, boolean nativeHeader,
                        boolean immediate, boolean nativeLyric, Time forcedUntil) {
        Mark(double left, double right, boolean extend, double overhang, double gap, boolean nativeHeader) {
            this(left, right, extend, overhang, gap, nativeHeader, extend, false, null);
        }
        Mark(double left, double right, boolean extend) { this(left, right, extend, 0, GAP, false); }

        boolean canOverhang(Row row) {
            return nativeLyric || row.lyric != null && !immediate;
        }

        private static Time earlier(Time a, Time b) {
            if (a == null) return b;
            if (b == null) return a;
            return a.compareTo(b) <= 0 ? a : b;
        }
        Mark merge(Mark other) {
            return new Mark(Math.max(left, other.left), Math.max(right, other.right), extend || other.extend,
                    Math.min(overhang, other.overhang), Math.max(gap, other.gap), nativeHeader && other.nativeHeader,
                    immediate || other.immediate, nativeLyric && other.nativeLyric, earlier(forcedUntil, other.forcedUntil));
        }
    }

    // The planning grid includes minimum head clearance. On an expanded
    // line only the rhythmic part of a short interval should stretch.
    // Under compression, protect flags and tremolos when scaled spacing
    // would crowd the next attack. Preserve longer duration ratios.
    private record Gap(double planned, double pulse, double floor, double bearing) {
        Gap(double planned, double pulse, double floor) { this(planned, pulse, floor, 0); }
        double adjustment(double scale) {
            // The sign is already counted in the fixed part of the grid.
            // Reclaim only the space that the scaled beat can spare.
            if (bearing > 0) return Math.max(floor, pulse * scale - bearing) - planned * scale;
            return scale <= 1 ? Math.max(0, floor - planned * scale)
                    : Math.max(planned, pulse * scale) - planned * scale;
        }
    }

    static final class Builder {
        private final Map<Column, Gap> gaps = new HashMap<>();

        void shortGap(Column column, double planned, double pulse, double floor) {
            if (pulse < planned || floor > 0) gaps.put(column, new Gap(planned, Math.min(planned, pulse), floor));
        }

        void accidentalGap(Column column, double planned, double pulse, double floor, double bearing) {
            gaps.put(column, new Gap(planned, pulse, floor, bearing));
        }

        void protectedGap(Column column, double planned, double minimum) {
            gaps.put(column, new Gap(planned, planned, minimum));
        }

        private final Map<Column, Map<Row, Mark>> marks = new HashMap<>();

        void lyric(Column column, int staff, String voice, Lyric lyric, double factor) {
            lyric(column, staff, voice, lyric, factor, 0, .59);
        }

        void lyric(Column column, int staff, String voice, Lyric lyric, double factor, double headOffset, double headRadius) {
            lyric(column, staff, new LyricLayout.Lane(voice, lyric), lyric, factor, headOffset, headRadius);
        }

        void lyric(Column column, int staff, LyricLayout.Lane lane, Lyric lyric, double factor,
                   double headOffset, double headRadius) {
            lyric(column, staff, lane, lyric, factor, lyric.centerOffset(headOffset, headRadius));
        }

        void lyric(Column column, int staff, LyricLayout.Lane lane, Lyric lyric, double factor, double centerOffset) {
            if (lyric.text().isEmpty()) return;
            boolean extend = switch (lyric.extension()) {
                case START, SINGLE, TIMED -> true;
                default -> false;
            };
            double half = lyric.halfWidth() * factor;
            double x = centerOffset * factor;
            double gap = lyric.position().wordGap(GAP);
            // Forced word connections reserve their minimum clearance before the next syllable.
            double minimum = extend ? lyric.melisma().minimumGap() : lyric.hyphen() ? lyric.dash().minimumGap() : 0;
            double extra = Math.max(0, minimum * factor - gap);
            // Native timed melismas may run below intermediate attacks. A forced line needs
            // clearance at the first attack beyond its endpoint, rather than the next attack.
            boolean forcedTimed = extend && lyric.melisma().nativeStyle() && lyric.melisma().force()
                    && lyric.extension() == Lyric.Extension.TIMED;
            Time forcedUntil = forcedTimed ? column.onset().plus(lyric.span()) : null;
            boolean immediate = extend && (lyric.melisma().nativeStyle()
                    ? lyric.melisma().force() && !forcedTimed : lyric.extension() == Lyric.Extension.SINGLE);
            add(column, new Row(staff, lane, false),
                    new Mark(Math.max(0, half - x), Math.max(0, half + x) + extra, extend, 0, gap, false, immediate,
                            lyric.position().wordGap() != null, forcedUntil));
        }

        void harmony(Column column, int staff, Direction direction, double factor) {
            if (direction.mark() == Score.Mark.HARMONY && direction.diagram() == null) {
                double width = HarmonyLayout.width(direction.value(), direction.stacks(), direction.style(), direction.harmonyStructure());
                if (width > 0) {
                    double left = direction.harmonyAlign().leftExtent(width);
                    double right = Math.max(0, width - left);
                    if (direction.harmonyStructure().absoluteComponents()) {
                        var reach = HarmonyLayout.absoluteReach(direction.value(), direction.stacks(), direction.style(),
                                direction.harmonyStructure(), left, right);
                        left = reach.left();
                        right = reach.right();
                    }
                    add(column, new Row(staff, null, direction.below()),
                            new Mark(left * factor, right * factor, false,
                                    direction.harmonyAlign() == HarmonyAlign.LEFT ? 0 : factor, chordGap(direction, factor),
                                    direction.harmonyStructure().baselines() != HarmonyStructure.Baselines.DEFAULT));
                }
                return;
            }
            var row = new Row(staff, null, direction.below());
            if (direction.diagram() == null) {
                add(column, row, FiguredBass.halfWidth(direction.value(), direction.figureStyle()) * factor, false);
            } else {
                var extent = direction.diagram().absoluteFingerReach(direction.diagram().reach(direction.value(), direction.stacks()));
                add(column, row, new Mark(extent.left() * factor, extent.right() * factor, false, 0, chordGap(direction, factor), false));
            }
        }

        private static double chordGap(Direction direction, double factor) {
            // Keep the normal optical text bearings while honoring the change
            // to the source's minimum distance between successive chord symbols.
            double delta = direction.harmonyStructure().minimumSpacing() - HarmonyStructure.DEFAULT_CHORD_SPACING;
            return Math.max(0, GAP + delta * factor);
        }

        private void add(Column column, Row row, double half, boolean extend) {
            add(column, row, new Mark(half, half, extend));
        }

        private void add(Column column, Row row, Mark mark) {
            marks.computeIfAbsent(column, ignored -> new HashMap<>()).merge(row, mark, Mark::merge);
        }

        Underlay build(NavigableMap<Column, Space> offsets, Space width) {
            return marks.isEmpty() && gaps.isEmpty() ? null : new Underlay(marks, offsets, width, Map.of(), gaps);
        }
    }

    /** Rightmost occupied positions, in system coordinates, for one justification pass. */
    static final class Cursor {
        private final Map<Row, Double> ends = new HashMap<>();
        private final double header;
        private final double nativeHeaderWidth;
        private final List<LyricLayout> lyrics;
        private double origin;
        private double terminalChordExtra, terminalChordAllowance;
        private double deferredLyricEnd = Double.NEGATIVE_INFINITY;

        Cursor(double header, List<LyricLayout> lyrics) { this(header, lyrics, header); }

        Cursor(double header, List<LyricLayout> lyrics, double nativeHeaderWidth) {
            this.header = header;
            this.lyrics = lyrics;
            this.nativeHeaderWidth = nativeHeaderWidth;
        }

        void advance(double width) {
            origin += width;
            terminalChordExtra = terminalChordAllowance = 0;
        }

        double terminalChordExtra() { return terminalChordExtra; }
        double terminalChordAllowance() { return terminalChordAllowance; }
        double trailingLyricPadding(double inset) { return Math.max(0, deferredLyricEnd + 1 + inset - origin); }

        private double edge(Row row, Mark mark) {
            Double end = ends.get(row);
            // A centered chord may extend left over the previous barline. Keep
            // the gap to its previous neighbor and the edge of the system.
            if (mark.overhang > 0) {
                double allowance = mark.nativeHeader ? Math.max(mark.overhang, nativeHeaderWidth) : mark.overhang;
                return (end == null ? -allowance - mark.gap : end) - origin;
            }
            // Diagrams stay inside their own measure, even over a free lyric row.
            if (row.lyric == null) return end == null ? 0 : Math.max(0, end - origin);
            if (end != null) return end - origin;
            boolean continued = header > 0 && !lyrics.isEmpty() && lyrics.get(row.staff).continuesExtension(row.lyric);
            return -(continued ? 0 : header) - origin;
        }
    }

    private final Map<Column, Map<Row, Mark>> marks;
    private final NavigableMap<Column, Space> raw;
    private final Space width;
    private final Map<Time, ClefSpace> clefs;
    private final Map<Column, Gap> gaps;

    boolean hasMarks() { return !marks.isEmpty(); }

    // Bounds for the line solver when a gap can return space to the line.
    double bearings() {
        double sum = 0;
        for (Gap gap : gaps.values()) sum += gap.bearing;
        return sum;
    }

    double expansionCredit() {
        double credit = 0;
        for (Gap gap : gaps.values()) credit += gap.planned - gap.pulse;
        return credit;
    }

    static Underlay withClefs(Underlay words, NavigableMap<Column, Space> offsets, Space width,
                              Map<Time, ClefSpace> clefs) {
        return new Underlay(words == null ? Map.of() : words.marks, offsets, width, clefs,
                words == null ? Map.of() : words.gaps);
    }

    private Underlay(Map<Column, Map<Row, Mark>> marks, NavigableMap<Column, Space> raw, Space width,
                     Map<Time, ClefSpace> clefs, Map<Column, Gap> gaps) {
        this.gaps = gaps;
        this.clefs = clefs;
        this.marks = marks;
        this.raw = raw;
        this.width = width;
    }

    private record ForcedFence(Time until, Column start, double edge) {}

    /** Divide a native lyric-to-lyric reserve over intervening rhythmic springs.
     * The bounding lyric columns, total width and earlier mark constraints remain fixed. */
    private void spreadNativeLyricGap(Map<Column, Space> result, Map<Time, Space> changes,
                                      Column first, Column last, double padding) {
        if (padding <= 0 || first.grace() != 0 || last.grace() != 0) return;
        var between = raw.subMap(first, false, last, false);
        if (between.isEmpty()) return;
        // Moving an inline signature would change its separately authored position.
        for (Column column : raw.subMap(first, false, last, true).keySet())
            if (column.grace() != 0 || clefs.containsKey(column.onset())
                    || changes != null && changes.containsKey(column.onset())) return;
        double start = raw.get(first).rhythmic(), span = raw.get(last).rhythmic() - start;
        if (span <= 0) return;
        double prior = start;
        for (Space space : between.values()) {
            if (space.rhythmic() < prior || space.rhythmic() > start + span) return;
            prior = space.rhythmic();
        }
        for (var entry : between.entrySet()) {
            double fraction = Math.max(0, Math.min(1, (entry.getValue().rhythmic() - start) / span));
            result.computeIfPresent(entry.getKey(), (column, position) -> position.shift(padding * fraction));
        }
    }

    double fit(double scale, Cursor cursor, Map<Column, Space> result, Map<Time, Space> changes, double inset) {
        return fit(scale, cursor, result, changes, inset, false);
    }

    double fit(double scale, Cursor cursor, Map<Column, Space> result, Map<Time, Space> changes, double inset,
               boolean permitCrossBar) {
        double extra = 0, lastEdge = 0, lastOrdinaryEdge = 0, extension = Double.NEGATIVE_INFINITY;
        double nextAttackFence = Double.NEGATIVE_INFINITY;
        Time previous = null;
        Column lastMarked = null;
        List<ForcedFence> forced = null;
        for (var entry : raw.entrySet()) {
            Column column = entry.getKey();
            Space pos = entry.getValue();
            Gap gap = gaps.get(column);
            if (gap != null) extra += gap.adjustment(scale);
            if (!column.onset().equals(previous)) {
                // Move the sign and its following attacks together, once per
                // onset even when grace notes precede the main chord.
                ClefSpace clef = clefs.get(column.onset());
                if (clef != null) extra -= clef.shared(scale);
                if (changes != null) {
                    Space change = changes.get(column.onset());
                    if (change != null) changes.put(column.onset(), change.shift(extra));
                }
            }
            double x = pos.at(scale);
            extra = Math.max(extra, nextAttackFence + GAP - x);
            extension = nextAttackFence = Double.NEGATIVE_INFINITY;
            double beforeForced = extra;
            Column forcedStart = null;
            if (forced != null) for (var pending = forced.iterator(); pending.hasNext();) {
                var fence = pending.next();
                if (column.onset().compareTo(fence.until) <= 0) continue;
                double required = fence.edge + GAP - x;
                if (required > extra) {
                    extra = required;
                    forcedStart = fence.start;
                }
                pending.remove();
            }
            if (forcedStart != null && forcedStart.equals(lastMarked) && result != null)
                spreadNativeLyricGap(result, changes, forcedStart, column, extra - beforeForced);
            var rows = marks.get(column);
            if (rows != null) {
                // Solve every constraint before publishing the shared note position.
                double before = extra;
                Column spreadStart = null;
                for (var row : rows.entrySet()) {
                    double required = cursor.edge(row.getKey(), row.getValue()) + row.getValue().left + row.getValue().gap - x;
                    if (required > extra) {
                        extra = required;
                        spreadStart = null;
                        if (row.getValue().nativeLyric) {
                            if (lastMarked != null && marks.get(lastMarked).containsKey(row.getKey())
                                    && marks.get(lastMarked).get(row.getKey()).nativeLyric) spreadStart = lastMarked;
                            else if (lastMarked == null && cursor.ends.containsKey(row.getKey())) spreadStart = raw.firstKey();
                        }
                    }
                }
                if (spreadStart != null && spreadStart.compareTo(column) < 0 && result != null)
                    spreadNativeLyricGap(result, changes, spreadStart, column, extra - before);
                lastMarked = column;
                for (var row : rows.entrySet()) {
                    Mark mark = row.getValue();
                    double end = x + extra + mark.right;
                    if (permitCrossBar && mark.canOverhang(row.getKey())) {
                        // Syllables can overhang a barline beneath the next notes.
                        // Its row edge remains live, and the system end still protects the text.
                        cursor.deferredLyricEnd = Math.max(cursor.deferredLyricEnd, cursor.origin + end);
                    } else {
                        lastEdge = Math.max(lastEdge, end);
                        if (!mark.nativeHeader) lastOrdinaryEdge = Math.max(lastOrdinaryEdge, end);
                        if (mark.extend) extension = Math.max(extension, end);
                    }
                    if (mark.immediate) nextAttackFence = Math.max(nextAttackFence, end);
                    if (mark.forcedUntil != null) {
                        if (forced == null) forced = new ArrayList<>();
                        forced.add(new ForcedFence(mark.forcedUntil, column, end));
                    }
                    cursor.ends.put(row.getKey(), cursor.origin + end);
                }
            }
            if (result != null) result.put(column, pos.shift(extra));
            previous = column.onset();
        }
        // Text must still clear the warning even if another staff uses its space.
        double ordinaryFence = Math.max(lastOrdinaryEdge + 1, extension + 2) + inset;
        double ordinary = Math.max(extra, ordinaryFence - width.at(scale));
        extra = Math.max(extra, Math.max(lastEdge + 1, extension + 2) + inset - width.at(scale));
        double measuredWidth = width.at(scale) + extra;
        cursor.advance(measuredWidth);
        // A ragged final system may leave this text beyond the final barline,
        // while all rhythmic anchors and other underlay still fit the staff.
        if (lastEdge > lastOrdinaryEdge) {
            cursor.terminalChordExtra = Math.max(0, extra - ordinary);
            cursor.terminalChordAllowance = Math.max(0, measuredWidth - ordinaryFence);
        }
        // A final extender needs the barline clear for its continuation.
        if (extension > 0) {
            for (var row : marks.get(raw.lastKey()).entrySet())
                if (row.getValue().extend && !(permitCrossBar && row.getValue().canOverhang(row.getKey())))
                    cursor.ends.put(row.getKey(), cursor.origin);
        }
        return extra;
    }

}
