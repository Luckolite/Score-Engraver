package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.scoreengraver.Notation.Stem;
import static org.scoreengraver.Scene.*;

/** Solve the beam corridor between opposing stems as staff positions become final. */
final class CrossBeams {
    private record Key(int bar, Score.BeamLink link) {}
    private record Placed(int staff, double top, Stem stem) {}

    private static double limit(Stem stem, double beamSize, BeamShape shape) {
        int side = stem.direction();
        double reach = Math.max(1.85 * stem.size() + shape.depth(Notation.levels(stem), beamSize),
                StemAttachment.minimum(stem, true));
        return stem.edge(side) - side * reach;
    }

    static double previewTip(Stem stem, double top, double height) {
        return stem.direction() > 0 ? Math.min(stem.high() - 3 * stem.size(), top - 4)
                : Math.max(stem.low() + 3 * stem.size(), top + height + 4);
    }

    private final CrossMarks marks = new CrossMarks();
    private final CrossLocalSlurs slurs = new CrossLocalSlurs();

    void startRow(int staff, int index) { marks.startRow(staff, index); slurs.startRow(staff, index); }
    CrossLocalSlurs.Recorder slurRecorder(int staff, double factor) {
        return groups.isEmpty() ? null : slurs.recorder(staff, factor);
    }
    CrossMarks.Recorder markRecorder(int staff, int bar, double top, double factor) {
        return marks.recorder(staff, bar, top, factor);
    }

    private final Map<Key, List<Placed>> groups = new LinkedHashMap<>();

    void add(int bar, int staff, double top, Stem stem, double factor) {
        if (factor != 1) {
            top *= factor;
            stem = new Stem(stem.x() * factor, stem.high() * factor, stem.low() * factor,
                    stem.direction(), stem.size() * factor, stem.note(), stem.division(), stem.baseNote(),
                    stem.baseSize() * factor, stem.displacedRight(),
                    stem.authoredTip() == null ? null : stem.authoredTip() * factor, stem.attachments());
        }
        var key = new Key(bar, stem.note().style().bridge());
        groups.computeIfAbsent(key, k -> new ArrayList<>()).add(new Placed(staff, top, stem));
    }

    private record Limits(double above, double below) {
        double fit(double requested) { return Math.max(above, Math.min(below, requested)); }
    }
    private record Fit(List<Stem> stems, double slope, double above, double below, Double requested) {}

    // Project both stem-length bounds to the first stem's axis. During
    // spacing, only the preceding staves have their final positions.
    private static Fit fit(List<Placed> group, double[] tops, int positioned) {
        List<Stem> stems = new ArrayList<>(group.size());
        boolean authored = false;
        double commonTop = positioned == tops.length ? tops[group.get(0).staff] : 0;
        for (Placed p : group) {
            Stem s = p.stem;
            double dy = p.staff < positioned ? tops[p.staff] - p.top : 0;
            Double tip = s.authoredTip();
            if (positioned == tops.length && tip != null) {
                tip += p.top + dy - commonTop;
                authored = true;
            }
            stems.add(new Stem(s.x(), s.high() + dy, s.low() + dy, s.direction(), s.size(), s.note(), s.division(), s.baseNote(),
                    s.baseSize(), s.displacedRight(), tip, s.attachments()));
        }
        stems.sort(Comparator.comparingDouble(Stem::x));
        double start = stems.get(0).axis();
        BeamShape shape = stems.get(0).note().style().beamShape();
        double slope = shape.flat() ? 0 : fitSlope(stems);
        boolean alternating = TremoloLayout.alternating(stems);
        double half = alternating ? TremoloLayout.halfDepth(stems.get(0)) : 0;
        if (alternating) slope = TremoloLayout.slope(stems.get(0), stems.get(1), slope);
        double beamSize = stems.stream().mapToDouble(Stem::size).max().orElseThrow();
        Limits bounds = limits(stems, slope, start, alternating, half, beamSize, shape);
        Double requested = null;
        if (authored) {
            var preferred = StemTips.preferred(stems, commonTop, start, slope, 0);
            Limits alternate = limits(stems, preferred.slope(), start, alternating, half, beamSize, shape);
            if (alternate.above <= alternate.below) {
                slope = preferred.slope();
                bounds = alternate;
                requested = bounds.fit(preferred.baseline());
            }
        }
        return new Fit(stems, slope, bounds.above, bounds.below, requested);
    }

    private static Limits limits(List<Stem> stems, double slope, double start, boolean alternating, double half,
                                 double beamSize, BeamShape shape) {
        double above = Double.NEGATIVE_INFINITY, below = Double.POSITIVE_INFINITY;
        for (Stem s : stems) {
            double edge = alternating ? s.edge(s.direction()) - s.direction()
                    * Math.max(1.85 * s.size() + half, StemAttachment.minimum(s, true)) : limit(s, beamSize, shape);
            double intercept = edge - slope * (s.axis() - start);
            if (s.direction() < 0) above = Math.max(above, intercept);
            else below = Math.min(below, intercept);
        }
        return new Limits(above, below);
    }

    private record PrintedInterval(Score.Time from, Score.Time to) {}

    private static List<List<Placed>> visibleGroups(List<Placed> source, StaffSections sections, int bar) {
        var visible = source;
        if (!source.stream().allMatch(p -> sections.printsAtEvent(p.staff, bar, p.stem.note().onset())))
            visible = source.stream().filter(p -> sections.printsAtEvent(p.staff, bar, p.stem.note().onset()))
                    .collect(JavaCompat.immutableList());
        if (visible.isEmpty()) return List.of();
        if (visible.stream().anyMatch(p -> !sections.timed(p.staff))) return List.of(visible);
        // A cross-staff beam can traverse a cutaway while another participating
        // staff still prints. Split only when none of its staves prints the interval.
        var staffs = new BitSet();
        for (Placed p : visible) staffs.set(p.staff);
        var runs = new ArrayList<PrintedInterval>();
        for (int staff = staffs.nextSetBit(0); staff >= 0; staff = staffs.nextSetBit(staff + 1))
            for (var run : sections.runs(staff, bar))
                if (run.display() == SystemLayout.StaffDisplay.SHOW) runs.add(new PrintedInterval(run.from(), run.to()));
        runs.sort(Comparator.comparing(PrintedInterval::from));
        var merged = new ArrayList<PrintedInterval>();
        for (var run : runs) {
            int last = merged.size() - 1;
            if (last < 0 || merged.get(last).to.compareTo(run.from) < 0) merged.add(run);
            else if (merged.get(last).to.compareTo(run.to) < 0)
                merged.set(last, new PrintedInterval(merged.get(last).from, run.to));
        }
        if (merged.size() <= 1) return List.of(visible);
        var groups = new java.util.TreeMap<Integer, List<Placed>>();
        for (Placed p : visible) {
            Score.Time time = p.stem.note().onset();
            for (int i = 0; i < merged.size(); i++) {
                var run = merged.get(i);
                if (time.compareTo(run.from) < 0 || time.compareTo(run.to) > 0) continue;
                groups.computeIfAbsent(i, key -> new ArrayList<>()).add(p);
                break;
            }
        }
        return List.copyOf(groups.values());
    }

    double clearance(int staff, double[] tops, StaffSections sections) {
        double extra = 0;
        for (var source : groups.entrySet()) {
            for (var group : visibleGroups(source.getValue(), sections, source.getKey().bar)) {
                if (group.get(0).staff >= staff || group.get(group.size() - 1).staff != staff) continue;
                Fit fit = fit(group, tops, staff);
                extra = Math.max(extra, fit.above - fit.below);
            }
        }
        return extra;
    }

    double obstacleClearance(int staff, double[] tops, StaffSections sections, double top, double needed,
                             List<Ink> ink, int first, int rowStart) {
        List<List<Placed>> relevant = new ArrayList<>();
        for (var source : groups.entrySet()) {
            for (var group : visibleGroups(source.getValue(), sections, source.getKey().bar)) {
                if (group.get(0).staff >= staff || group.get(group.size() - 1).staff != staff
                        || group.stream().anyMatch(p -> p.stem.authoredTip() != null)) continue;
                relevant.add(group);
            }
        }
        if (relevant.isEmpty()) return needed;
        List<BeamClearance> previous = obstacles(ink.subList(first, rowStart));
        List<BeamClearance> current = obstacles(ink.subList(rowStart, ink.size()));
        double shift = Math.max(0, needed);
        double[] predicted = tops.clone();
        if (overlapping(relevant)) {
            double parallel = parallelClearance(staff, predicted, top, shift, relevant, previous, current);
            if (Double.isFinite(parallel)) return parallel;
        }
        for (var group : relevant) {
            double initial = shift;
            for (int attempt = 0; attempt < 64; attempt++) {
                predicted[staff] = top + shift;
                Fit fit = fit(group, predicted, staff + 1);
                if (fit.above > fit.below) {
                    shift += Math.ceil(16 * (fit.above - fit.below)) / 16;
                    continue;
                }
                List<Stem> stems = fit.stems;
                if (!Double.isFinite(fit.above) || !Double.isFinite(fit.below) || TremoloLayout.alternating(stems)) break;
                double center = (fit.above + fit.below) / 2;
                double beamSize = stems.stream().mapToDouble(Stem::size).max().orElseThrow();
                BeamShape shape = stems.get(0).note().style().beamShape();
                var strips = new ArrayList<Ink>();
                Notation.drawBeams(strips, stems, 1, stems.get(0).axis(), fit.slope, center - shape.width(beamSize) / 2, beamSize);
                var boxes = new ArrayList<>(previous);
                for (BeamClearance box : current) boxes.add(box.moved(shift));
                BeamClearance.fitWithin(strips, boxes, 0, fit.above - center, fit.below - center);
                if (BeamClearance.clear(strips, boxes)) break;
                shift += .0625;
                if (shift - initial > 4) {
                    shift = initial;
                    break;
                }
            }
        }
        return Math.max(needed, shift);
    }

    private record Span(double first, double last) {}

    private static boolean overlapping(List<List<Placed>> groups) {
        double end = Double.NEGATIVE_INFINITY;
        List<Span> intervals = new ArrayList<>();
        for (var group : groups) {
            double first = group.stream().mapToDouble(p -> p.stem.axis()).min().orElseThrow();
            double last = group.stream().mapToDouble(p -> p.stem.axis()).max().orElseThrow();
            intervals.add(new Span(first, last));
        }
        intervals.sort(Comparator.comparingDouble(Span::first));
        for (Span span : intervals) {
            if (span.first < end) return true;
            end = Math.max(end, span.last);
        }
        return false;
    }

    // Other beam stacks occupy the same corridor. Allocate clearance for all
    // of them together, using the same group order as the final drawing.
    private static double parallelClearance(int staff, double[] tops, double top, double needed,
                                          List<List<Placed>> groups, List<BeamClearance> previous,
                                          List<BeamClearance> current) {
        for (int attempt = 0; attempt <= 192; attempt++) {
            double shift = needed + attempt / 16.0;
            tops[staff] = top + shift;
            List<BeamClearance> boxes = new ArrayList<>(previous);
            for (BeamClearance box : current) boxes.add(box.moved(shift));
            boolean fits = true;
            for (var group : groups) {
                Fit fit = fit(group, tops, staff + 1);
                if (fit.above > fit.below) {
                    fits = false;
                    break;
                }
                var stems = fit.stems;
                if (!Double.isFinite(fit.above) || !Double.isFinite(fit.below)
                        || TremoloLayout.alternating(stems)) continue;
                double center = (fit.above + fit.below) / 2;
                double beamSize = stems.stream().mapToDouble(Stem::size).max().orElseThrow();
                var shape = stems.get(0).note().style().beamShape();
                List<Ink> strips = new ArrayList<>();
                Notation.drawBeams(strips, stems, 1, stems.get(0).axis(), fit.slope,
                        center - shape.width(beamSize) / 2, beamSize);
                BeamClearance.fitWithin(strips, boxes, 0, fit.above - center, fit.below - center);
                if (!BeamClearance.clear(strips, boxes)) {
                    fits = false;
                    break;
                }
                for (Ink strip : strips)
                    if (strip instanceof Beam beam && beam.stroke() == Stroke.BEAM)
                        boxes.add(BeamClearance.beam(beam));
            }
            if (fits) return shift;
        }
        return Double.NaN;
    }

    private static List<BeamClearance> obstacles(List<Ink> ink) {
        List<BeamClearance> obstacles = new ArrayList<>();
        for (Ink op : ScaledObstacles.collect(ink)) {
            if (op instanceof Glyph glyph) {
                BeamClearance box = BeamClearance.bounds(glyph, true);
                if (box != null) obstacles.add(box);
            } else if (op instanceof Beam beam && beam.stroke() == Stroke.BEAM) obstacles.add(BeamClearance.beam(beam));
        }
        return obstacles;
    }

    CrossMarks.Extent draw(List<Ink> ink, double[] tops, StaffSections sections) {
        int crossStart = ink.size();
        if (groups.isEmpty()) {
            slurs.reset();
            return marks.place(ink, crossStart, tops, sections);
        }
        List<BeamClearance> obstacles = obstacles(ink);
        for (var source : groups.entrySet()) {
            for (var group : visibleGroups(source.getValue(), sections, source.getKey().bar)) {
                drawGroup(ink, tops, obstacles, group);
            }
        }
        groups.clear();
        var curveExtent = slurs.place(ink, crossStart, tops);
        var markExtent = marks.place(ink, crossStart, tops, sections);
        return new CrossMarks.Extent(Math.min(curveExtent.top(), markExtent.top()),
                Math.max(curveExtent.bottom(), markExtent.bottom()));
    }

    private static void drawGroup(List<Ink> ink, double[] tops, List<BeamClearance> obstacles, List<Placed> group) {
        Fit fit = fit(group, tops, tops.length);
        List<Stem> stems = fit.stems;
        double start = stems.get(0).axis();
        double slope = fit.slope;
        // A TAB staff can render its own rhythm or suppress stems entirely.
        if (!Double.isFinite(fit.above) || !Double.isFinite(fit.below)) {
            Notation.flush(ink, stems, tops[group.get(0).staff]);
            return;
        }
        double center = fit.requested == null ? (fit.above + fit.below) / 2 : fit.requested;
        if (TremoloLayout.alternating(stems)) {
            TremoloLayout.betweenStaves(ink, stems, center, slope);
            return;
        }
        int first = ink.size();
        double beamSize = stems.stream().mapToDouble(Stem::size).max().orElseThrow();
        BeamShape shape = stems.get(0).note().style().beamShape();
        Notation.drawBeams(ink, stems, 1, start, slope, center - shape.width(beamSize) / 2, beamSize);
        int end = ink.size();
        if (fit.requested == null)
            center += BeamClearance.fitWithin(ink, obstacles, first, fit.above - center, fit.below - center);
        for (int i = first; i < end; i++)
            if (ink.get(i) instanceof Beam beam && beam.stroke() == Stroke.BEAM) obstacles.add(BeamClearance.beam(beam));
        for (Stem s : stems) {
            double x = s.axis(), tip = center + slope * (x - start);
            // Secondary beams may run past the primary on the opposite
            // side of a stem. Extend to the last strip crossing this axis.
            for (int i = first; i < end; i++) {
                if (!(ink.get(i) instanceof Beam beam) || x < Math.min(beam.x(), beam.endX())
                        || x > Math.max(beam.x(), beam.endX())) continue;
                double mid = beam.yAt(x) + beam.thickness() / 2;
                tip = s.direction() > 0 ? Math.min(tip, mid) : Math.max(tip, mid);
            }
            double shaftTip = shape.french() ? FrenchBeams.tip(ink, first, end, s, tip) : tip;
            ink.add(Line.stem(x, s.base(), shaftTip, s.width(), s.note()));
            StemAttachment.draw(ink, s, tip, true);
        }
    }

    private static double fitSlope(List<Stem> stems) {
        Stem first = stems.get(0);
        double width = stems.get(stems.size() - 1).axis() - first.axis();
        if (width <= 0) return 0;
        double rise;
        if (stems.size() == 2) {
            // With one attack per staff the pitch interval includes the
            // staff gap. Use a gentle incline in quarter-space increments.
            double steps = Math.max(1, Math.round(width / 2.5));
            rise = -first.direction() * Math.min(1.5, steps / 4);
        } else {
            // Compare pitches within each hand, independent of staff spacing.
            double a = contour(stems, 1), b = contour(stems, -1);
            if (a * b < 0) return 0;
            double motion = Math.abs(a) < Math.abs(b) ? a : b;
            if (motion == 0) motion = a + b;
            rise = Math.copySign(Math.min(1.5, Math.abs(motion) / 2), motion);
        }
        return Math.copySign(Math.min(.22, Math.abs(rise) / width), rise);
    }

    private static double contour(List<Stem> stems, int side) {
        double first = Double.NaN, last = 0;
        for (Stem s : stems) if (s.direction() == side) {
            last = s.edge(side);
            if (Double.isNaN(first)) first = last;
        }
        return Double.isNaN(first) ? 0 : last - first;
    }
}
