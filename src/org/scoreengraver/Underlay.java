package org.scoreengraver;

import java.util.HashMap;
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
    private record Mark(double left, double right, boolean extend, double overhang, double gap, boolean nativeHeader) {
        Mark(double left, double right, boolean extend) { this(left, right, extend, 0, GAP, false); }

        Mark merge(Mark other) {
            return new Mark(Math.max(left, other.left), Math.max(right, other.right), extend || other.extend,
                    Math.min(overhang, other.overhang), Math.max(gap, other.gap), nativeHeader && other.nativeHeader);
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
            if (lyric.text().isEmpty()) return;
            boolean extend = switch (lyric.extension()) {
                case START, SINGLE, TIMED -> true;
                default -> false;
            };
            double half = lyric.halfWidth() * factor;
            double x = lyric.centerOffset(headOffset, headRadius) * factor;
            double gap = lyric.position().wordGap(GAP);
            // Forced word connections reserve their minimum clearance before the next syllable.
            double minimum = extend ? lyric.melisma().minimumGap() : lyric.hyphen() ? lyric.dash().minimumGap() : 0;
            double extra = Math.max(0, minimum * factor - gap);
            add(column, new Row(staff, lane, false),
                    new Mark(Math.max(0, half - x), Math.max(0, half + x) + extra, extend, 0, gap, false));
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
            boolean continued = header > 0 && lyrics.get(row.staff).continuesExtension(row.lyric);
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

    double fit(double scale, Cursor cursor, Map<Column, Space> result, Map<Time, Space> changes, double inset) {
        double extra = 0, lastEdge = 0, lastOrdinaryEdge = 0, extension = Double.NEGATIVE_INFINITY;
        Time previous = null;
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
            extra = Math.max(extra, extension + GAP - x);
            extension = Double.NEGATIVE_INFINITY;
            var rows = marks.get(column);
            if (rows != null) {
                // Solve every constraint before publishing the shared note position.
                for (var row : rows.entrySet())
                    extra = Math.max(extra, cursor.edge(row.getKey(), row.getValue()) + row.getValue().left + row.getValue().gap - x);
                for (var row : rows.entrySet()) {
                    Mark mark = row.getValue();
                    double end = x + extra + mark.right;
                    lastEdge = Math.max(lastEdge, end);
                    if (!mark.nativeHeader) lastOrdinaryEdge = Math.max(lastOrdinaryEdge, end);
                    if (mark.extend) extension = Math.max(extension, end);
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
                if (row.getValue().extend) cursor.ends.put(row.getKey(), cursor.origin);
        }
        return extra;
    }

}
