package org.scoreengraver;

import java.util.ArrayList;
import java.math.BigInteger;
import java.util.List;

/** Page breaks operate on complete systems after all vertical collisions have been resolved. */
public final class Pagination {
    private static final double PREFERRED_GAP = 4;

    private Pagination() {}

    /** Prefer a shared rest at automatic turns when requested. */
    public enum Turns { SOURCE, RESTS }

    /** Controls how unused vertical space is shared after choosing page turns. */
    public enum Fill {
        /** Use the paper's spacing and spread limits. */
        SOURCE,
        /** Distribute the available height between systems, even on sparse pages. */
        JUSTIFY,
        /** Keep natural system gaps on every page. */
        RAGGED,
        /** Justify all pages except the last. */
        RAGGED_LAST,
        /** Justify earlier pages and carry their spacing onto a shorter final page. */
        BALANCED
    }

    /** Zero-based measure interval [first, end). Coordinates belong to this page. */
    public record Page(int first, int end, Scene scene) {}

    /** Source range of frame ink that can use the optional page-top clearance. */
    record FrameInk(int first, int end, double clearance) {
        FrameInk(int first, int end) { this(first, end, 0); }
    }

    record SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                     int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                     double above, double below, int flexibleGaps, boolean automaticBreak, int ordinaryStaves,
                     List<SystemLayout.Frame> localFrames, StaffSpacers.Edge edge, Paper area, FrameInk frameInk,
                     double placementGap, EnsembleSpacing.Profile ensemble, double lyricSpread) {
        SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                  int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                  double above, double below, int flexibleGaps, boolean automaticBreak, int ordinaryStaves,
                  List<SystemLayout.Frame> localFrames, StaffSpacers.Edge edge, Paper area, FrameInk frameInk,
                  double placementGap, EnsembleSpacing.Profile ensemble) {
            this(first, end, pageBreak, top, bottom, minimumGap, firstInk, endInk, firstAnchor, endAnchor,
                    visibleStaves, above, below, flexibleGaps, automaticBreak, ordinaryStaves, localFrames, edge, area,
                    frameInk, placementGap, ensemble, 0);
        }

        SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                  int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                  double above, double below, int flexibleGaps, boolean automaticBreak, int ordinaryStaves,
                  List<SystemLayout.Frame> localFrames, StaffSpacers.Edge edge, Paper area, FrameInk frameInk,
                  double placementGap) {
            this(first, end, pageBreak, top, bottom, minimumGap, firstInk, endInk, firstAnchor, endAnchor,
                    visibleStaves, above, below, flexibleGaps, automaticBreak, ordinaryStaves, localFrames, edge, area,
                    frameInk, placementGap, null);
        }

        SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                  int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                  double above, double below, int flexibleGaps, boolean automaticBreak, int ordinaryStaves,
                  List<SystemLayout.Frame> localFrames, StaffSpacers.Edge edge, Paper area, FrameInk frameInk) {
            this(first, end, pageBreak, top, bottom, minimumGap, firstInk, endInk, firstAnchor, endAnchor,
                    visibleStaves, above, below, flexibleGaps, automaticBreak, ordinaryStaves, localFrames, edge, area,
                    frameInk, minimumGap);
        }

        SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                  int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                  double above, double below, int flexibleGaps, boolean automaticBreak, int ordinaryStaves,
                  List<SystemLayout.Frame> localFrames, StaffSpacers.Edge edge, Paper area) {
            this(first, end, pageBreak, top, bottom, minimumGap, firstInk, endInk, firstAnchor, endAnchor,
                    visibleStaves, above, below, flexibleGaps, automaticBreak, ordinaryStaves, localFrames, edge, area, null);
        }

        SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                  int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                  double above, double below, int flexibleGaps, boolean automaticBreak, int ordinaryStaves,
                  List<SystemLayout.Frame> localFrames, StaffSpacers.Edge edge) {
            this(first, end, pageBreak, top, bottom, minimumGap, firstInk, endInk, firstAnchor, endAnchor,
                    visibleStaves, above, below, flexibleGaps, automaticBreak, ordinaryStaves, localFrames, edge, null);
        }
        SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                  int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                  double above, double below, int flexibleGaps, boolean automaticBreak, int ordinaryStaves,
                  List<SystemLayout.Frame> localFrames) {
            this(first, end, pageBreak, top, bottom, minimumGap, firstInk, endInk, firstAnchor, endAnchor,
                    visibleStaves, above, below, flexibleGaps, automaticBreak, ordinaryStaves, localFrames, StaffSpacers.Edge.NONE);
        }
        SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                  int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                  double above, double below, int flexibleGaps, boolean automaticBreak, int ordinaryStaves) {
            this(first, end, pageBreak, top, bottom, minimumGap, firstInk, endInk, firstAnchor, endAnchor,
                    visibleStaves, above, below, flexibleGaps, automaticBreak, ordinaryStaves, null);
        }

        SystemBox {
            if (localFrames != null) localFrames = List.copyOf(localFrames);
        }

        SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                  int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                  double above, double below, int flexibleGaps, boolean automaticBreak) {
            this(first, end, pageBreak, top, bottom, minimumGap, firstInk, endInk, firstAnchor, endAnchor,
                    visibleStaves, above, below, flexibleGaps, automaticBreak, 0);
        }
        SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                  int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                  double above, double below, int flexibleGaps) {
            this(first, end, pageBreak, top, bottom, minimumGap, firstInk, endInk, firstAnchor, endAnchor,
                    visibleStaves, above, below, flexibleGaps, false);
        }

        SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                  int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                  double above, double below) {
            this(first, end, pageBreak, top, bottom, minimumGap, firstInk, endInk, firstAnchor, endAnchor,
                    visibleStaves, above, below, 0);
        }
        // A generated physical turn after the local page uses the default sheet.
        // The first provisional layout may still have local-width rows until the turn is resolved.
        Paper sheet(Paper base, int parity) {
            return (area != null && base.localPages().containsKey(first) ? area : base).side(parity);
        }
        double layoutLeft(Paper base) { return (area == null ? base : area).left(); }
        double height() { return bottom - top; }
        boolean frameOnly() { return visibleStaves == 0; }

        double hardUpper() { return frameOnly() ? 0 : Math.max(0, edge.up() - above); }

        boolean modernOpeningFrame(SystemLayout hints) {
            if (frameOnly()) return false;
            var frames = localFrames == null ? hints.attachedFramesAt(first) : localFrames;
            return !frames.isEmpty() && frames.get(0).modernGaps();
        }

        double upperInset(Paper.VerticalSpacing spacing, SystemLayout hints) {
            if (frameOnly()) return 0;
            Double top = localFrames == null ? hints.at(first).top() : null;
            return Math.max(0, Math.max(edge.up(), top == null ? spacing.upper() : top) - above);
        }

        double generatedUpperInset(Paper.VerticalSpacing spacing, SystemLayout hints) {
            double inset = upperInset(spacing, hints);
            if (frameOnly() || first == 0 || spacing.continuationClearance() == null) return inset;
            var frames = localFrames == null ? hints.attachedFramesAt(first) : localFrames;
            if (!frames.isEmpty() || hints.at(first).top() != null) return inset;
            return Math.max(inset, Math.min(spacing.continuationClearance(), spacing.upper()));
        }

        double preferredInset(Paper.VerticalSpacing spacing, SystemLayout hints) {
            return preferredInset(spacing, hints, null);
        }

        double preferredInset(Paper.VerticalSpacing spacing, SystemLayout hints, Double runningHeader) {
            double measured = frameInk == null ? 0 : frameInk.clearance();
            double inset = Math.max(measured, sourceInset(spacing, hints, runningHeader != null));
            return runningHeader == null ? inset : Math.max(inset, runningHeader);
        }

        private double sourceInset(Paper.VerticalSpacing spacing, SystemLayout hints, boolean explicitHeader) {
            // A saved frame height is a preference for auto-sized text. Apply
            // it after choosing turns so it cannot displace a complete system.
            if (frameOnly()) return 0;
            var frames = localFrames == null ? hints.attachedFramesAt(first) : localFrames;
            if (frames.isEmpty()) {
                double inset = upperInset(spacing, hints);
                // Leave breathing room above projecting notes on continuation
                // pages when it fits, respecting explicit top distances.
                if (explicitHeader || first == 0 || localFrames == null && hints.at(first).top() != null) return inset;
                double clearance = spacing.continuationClearance() == null ? 1.5 : spacing.continuationClearance();
                return Math.max(inset, Math.min(clearance, spacing.upper()));
            }
            var last = frames.get(frames.size() - 1);
            double requested = last.nativeGaps() ? last.bottomGap() : spacing.upper();
            for (int i = 0; i < frames.size(); i++) {
                var frame = frames.get(i);
                requested += (i == 0 && frame.modernGaps() ? 0 : frame.topGap()) + frame.height();
                if (i + 1 < frames.size() && (frame.nativeGaps() || frame.interFrameGap() > 0))
                    requested += frame.gapToNext(frames.get(i + 1));
            }
            // A stale auto-size cache must not turn into a large empty header.
            double limit = last.separateGaps() ? Double.POSITIVE_INFINITY : spacing.upper() + spacing.fill();
            return Math.max(upperInset(spacing, hints), Math.min(limit, requested - above));
        }

        double lowerInset(Paper.VerticalSpacing spacing) {
            return frameOnly() ? 0 : Math.max(0, spacing.lower() - below);
        }

        Double distance(Paper.VerticalSpacing spacing, SystemLayout hints) {
            Double distance = localFrames == null ? hints.at(first).distance() : null;
            if (frameOnly()) return null;
            var frames = localFrames == null ? hints.attachedFramesAt(first) : localFrames;
            if (distance != null || frames.isEmpty()) return distance;
            var last = frames.get(frames.size() - 1);
            boolean separate = last.nativeGaps();
            double height = separate ? last.bottomGap() : spacing.lower() + spacing.upper();
            for (int i = 0; i < frames.size(); i++) {
                var frame = frames.get(i);
                height += frame.height() + (separate ? frame.topGap() : 0);
                if (i + 1 < frames.size() && (frame.nativeGaps() || frame.interFrameGap() > 0))
                    height += frame.gapToNext(frames.get(i + 1));
            }
            return height;
        }

        // A fixed spacer on the upper system takes precedence over either minimum spacer.
        private Double fixedGap(SystemBox previous) {
            return frameOnly() || previous.frameOnly() ? null : previous.edge.fixed();
        }

        private double spacerGap(SystemBox previous) {
            if (frameOnly() || previous.frameOnly()) return 0;
            return Math.max(edge.up(), previous.edge.down());
        }

        // Convert authored rule distances to distances between ink envelopes.
        double minimumGap(SystemBox previous) { return boundedGap(previous, minimumGap); }

        double placementGap(SystemBox previous) { return boundedGap(previous, placementGap); }

        private double boundedGap(SystemBox previous, double gap) {
            Double fixed = fixedGap(previous);
            double rules = fixed == null ? spacerGap(previous) : fixed;
            return rules == 0 ? gap : Math.max(gap, rules - previous.below - above);
        }

        private double ruleDistance(SystemBox previous, Paper.VerticalSpacing spacing, SystemLayout hints) {
            Double fixed = fixedGap(previous);
            if (fixed != null) return fixed;
            Double distance = distance(spacing, hints);
            return Math.max(spacerGap(previous), distance == null ? spacing.systemGap() : distance);
        }

        double requestedGap(SystemBox previous, Paper.VerticalSpacing spacing, SystemLayout hints) {
            return requestedGap(previous, spacing, hints, minimumGap(previous));
        }

        double requestedPlacementGap(SystemBox previous, Paper.VerticalSpacing spacing, SystemLayout hints) {
            return requestedGap(previous, spacing, hints, placementGap(previous));
        }

        private double requestedGap(SystemBox previous, Paper.VerticalSpacing spacing, SystemLayout hints, double gap) {
            return frameOnly() || previous.frameOnly() ? gap
                    : Math.max(gap, ruleDistance(previous, spacing, hints) - previous.below - above);
        }
    }

    record StaffAdjustment(double reduction, double ordinaryFloor, boolean measuredHeader, Paper.StaffSpacing spacingOverride, Double spreadLevel) {
        StaffAdjustment(double reduction, double ordinaryFloor, boolean measuredHeader, Paper.StaffSpacing spacingOverride) {
            this(reduction, ordinaryFloor, measuredHeader, spacingOverride, null);
        }
        StaffAdjustment(double reduction, double ordinaryFloor) { this(reduction, ordinaryFloor, false, null); }
        StaffAdjustment(double reduction, double ordinaryFloor, boolean measuredHeader) {
            this(reduction, ordinaryFloor, measuredHeader, null);
        }
    }

    // Divide the space between the outer rules by the relative weights of staff
    // and system gaps. Use the measured title and footer, including odd/even margins.
    static StaffAdjustment[] staffAdjustments(List<SystemBox> systems, Paper paper, SystemLayout hints, double defaultGap) {
        return staffAdjustments(systems, paper, hints, defaultGap, PageNumbers.NONE);
    }

    static StaffAdjustment[] staffAdjustments(List<SystemBox> systems, Paper paper, SystemLayout hints, double defaultGap, PageNumbers pageNumbers) {
        var spacing = paper.spacing();
        boolean writtenTurns = systems.stream().skip(1).anyMatch(SystemBox::pageBreak);
        boolean automaticEnsemble = !writtenTurns && writtenEnsemble(systems, spacing);
        boolean defaultEnsemble = automaticEnsemble && spacing.staves() == null;
        if (defaultEnsemble) spacing = EnsembleSpacing.geometry(spacing);
        if (!spacing.spread() || spacing.systemWeight() <= 1 || !writtenTurns && !automaticEnsemble) return null;
        StaffAdjustment[] adjustments = null;
        int page = 0;
        for (int start = 0; start < systems.size();) {
            page = Math.addExact(page, pageNumbers.blankBefore(systems.get(start).first));
            int end = writtenEnd(systems, start);
            var section = systems.subList(start, end);
            boolean generated = section.stream().anyMatch(SystemBox::automaticBreak);
            int staves = ordinaryStaves(section);
            boolean overflow = !generated && staves > 1 && ruleLimit(systems, start, end,
                    systems.get(start).sheet(paper, pageNumbers.side(page)).capacity(), spacing, hints, false) < end;
            Paper.StaffSpacing override = defaultEnsemble ? spacing.staves() : overflow && spacing.staves() == null
                    ? new Paper.StaffSpacing(6.5, 6.5, 3.5, .5) : null;
            var geometry = override == null ? spacing : new Paper.VerticalSpacing(spacing.upper(), spacing.lower(),
                    spacing.systemGap(), spacing.maxGap(), spacing.fill(), spacing.systemWeight(), override, spacing.spread(),
                    spacing.continuationClearance(), spacing.groupSpread());
            for (int first = start; first < end; page++) {
                double capacity = systems.get(first).sheet(paper, pageNumbers.side(page)).capacity();
                int stop = overflow ? ruleLimit(systems, first, end, capacity, geometry, hints, false) : end;
                var adjustment = staffAdjustment(systems, first, stop, capacity, geometry, hints, defaultGap,
                        generated || overflow, overflow && first > start && stop == end, override);
                if (automaticEnsemble) {
                    var spread = ensembleSpread(systems.subList(first, stop), capacity, geometry, hints);
                    if (spread != null) adjustment = spread;
                }
                if (adjustment != null) {
                    if (adjustments == null) adjustments = new StaffAdjustment[systems.size()];
                    java.util.Arrays.fill(adjustments, first, stop, adjustment);
                }
                first = stop;
            }
            start = end;
        }
        return adjustments;
    }

    private static StaffAdjustment staffAdjustment(List<SystemBox> systems, int first, int end, double available,
                                                   Paper.VerticalSpacing spacing, SystemLayout hints, double defaultGap,
                                                   boolean compactHeader, boolean sparseOverflow, Paper.StaffSpacing override) {
        int gaps = 0, flexible = 0;
        double reserved = 0;
        for (int i = first; i < end; i++) {
            var row = systems.get(i);
            gaps += Math.max(0, row.visibleStaves - 1);
            flexible += row.flexibleGaps;
            if (i > first) {
                var prior = systems.get(i - 1);
                reserved += prior.below + row.above + row.requestedGap(prior, spacing, hints);
            }
            available -= row.height() - row.above - row.below;
        }
        int boundaries = end - first - 1;
        if (boundaries == 0 || gaps == 0) {
            if (sparseOverflow && flexible > 0 && spacing.staves() != null) {
                var staff = spacing.staves();
                double floor = Math.min(staff.maximum(), staff.ordinary() + spacing.fill() / (gaps + 1));
                return new StaffAdjustment(0, floor, false, override);
            }
            return override == null ? null : new StaffAdjustment(0, 0, false, override);
        }
        var start = systems.get(first);
        var last = systems.get(end - 1);
        available -= start.above + start.preferredInset(spacing, hints) + last.below + last.lowerInset(spacing);
        // A short overflow page keeps the source's fill allowance per system.
        if (sparseOverflow && available > reserved)
            available = Math.max(reserved, available - spacing.fill() * (end - first));
        var adjustment = staffAdjustment(spacing, defaultGap, available, reserved, boundaries, gaps, flexible);
        if (adjustment == null && compactHeader && available < 0 && spacing.staves() != null) {
            var staff = spacing.staves();
            double reduction = Math.min(staff.ordinary(), staff.brace()) - staff.minimum();
            if (reduction > 0) adjustment = new StaffAdjustment(reduction, 0);
        }
        if (adjustment == null) return override == null ? null : new StaffAdjustment(0, 0, false, override);
        boolean measuredHeader = (compactHeader || spacing.staves() != null) && adjustment.reduction > 0;
        if (measuredHeader || override != null)
            return new StaffAdjustment(adjustment.reduction, adjustment.ordinaryFloor, measuredHeader, override);
        return adjustment;
    }

    private static StaffAdjustment staffAdjustment(Paper.VerticalSpacing spacing, double defaultGap,
                                                   double available, double reserved, int boundaries,
                                                   int gaps, int flexible) {
        var staff = spacing.staves();
        double ordinary = staff == null ? defaultGap : staff.ordinary();
        double weight = spacing.systemWeight() * boundaries;
        if (flexible > 0 && available > reserved && available > ordinary * weight) {
            // Braces and written distances retain their measured heights.
            // Give unbraced pairs one share and each system its source weight.
            double extra = Math.min((available - reserved) / flexible,
                    (available - ordinary * weight) / (flexible + weight));
            extra = Math.min(extra, spacing.fill());
            if (staff != null) extra = Math.min(extra, staff.maximum() - ordinary);
            return extra > 0 ? new StaffAdjustment(0, ordinary + extra) : null;
        }
        if (staff == null || available < 0) return null;
        // Restore nominal gaps before distributing them. The next layout
        // rechecks each skyline and reserves extra space for notation.
        double nominal = Math.min(staff.ordinary(), staff.brace());
        double budget = available + nominal * gaps;
        double target = Math.max(staff.minimum(), budget / (gaps + weight));
        double freed = Math.min((nominal - target) * gaps, spacing.maxGap() * boundaries - available);
        return freed > 0 ? new StaffAdjustment(freed / gaps, 0) : null;
    }

    // The source's page-fill allowance belongs to each visible staff.
    // Inner gaps get unit weight and system boundaries get the style's system weight.
    private static double ensembleLevel(Paper.VerticalSpacing spacing) {
        return Math.max(spacing.staves().minimum(), spacing.systemGap() / spacing.systemWeight());
    }

    private static double ensembleBudget(List<SystemBox> rows, Paper.VerticalSpacing spacing) {
        int staves = rows.stream().mapToInt(SystemBox::ordinaryStaves).sum();
        int inner = staves - rows.size(), boundaries = rows.size() - 1;
        int shares = staves;
        if (rows.get(0).first == 0 && rows.get(0).above > spacing.upper()) shares++;
        return ensembleLevel(spacing) * (inner + spacing.systemWeight() * boundaries) + spacing.fill() * shares;
    }

    private static StaffAdjustment ensembleSpread(List<SystemBox> rows, double capacity,
                                                  Paper.VerticalSpacing spacing, SystemLayout hints) {
        var staff = spacing.staves();
        int staves = rows.stream().mapToInt(SystemBox::ordinaryStaves).sum();
        int inner = staves - rows.size(), boundaries = rows.size() - 1;
        int flexible = rows.stream().mapToInt(SystemBox::flexibleGaps).sum();
        if (inner <= 0) return null;
        var first = rows.get(0);
        var last = rows.get(rows.size() - 1);
        double available = capacity - 4 * staves - first.above - first.preferredInset(spacing, hints)
                - last.below - last.lowerInset(spacing);
        double cap = ensembleBudget(rows, spacing);
        // Dense notation still uses the prior skyline-sensitive compression.
        if (available < cap) return null;
        double low = ensembleLevel(spacing), high = low + spacing.fill();
        double budget = Math.min(cap, available);
        for (int i = 0; i < 32; i++) {
            double level = (low + high) / 2;
            double total = Math.min(level, staff.maximum()) * flexible
                    + Math.min(level, staff.brace()) * (inner - flexible)
                    + Math.min(level * spacing.systemWeight(), spacing.maxGap()) * boundaries;
            if (total <= budget) low = level;
            else high = level;
        }
        double ordinary = Math.max(staff.minimum(), Math.min(low, staff.maximum()));
        double brace = Math.max(staff.minimum(), Math.min(low, staff.brace()));
        boolean measuredHeader = ordinary < staff.ordinary() || brace < staff.brace();
        return new StaffAdjustment(0, 0, measuredHeader,
                new Paper.StaffSpacing(ordinary, brace, staff.minimum(), staff.clearance(), staff.maximum()));
    }

    private record WrittenPage(int end, int gaps, double excess) {}

    private static int writtenEnd(List<SystemBox> systems, int first) {
        int end = first + 1;
        while (end < systems.size() && !systems.get(end).pageBreak) end++;
        return end;
    }

    private static WrittenPage measure(List<SystemBox> systems, int first, double capacity) {
        return measure(systems, first, writtenEnd(systems, first), capacity);
    }

    private static WrittenPage measure(List<SystemBox> systems, int first, int end, double capacity) {
        int i = first;
        int gaps = Math.max(0, systems.get(i).visibleStaves - 1);
        double used = systems.get(i++).height();
        while (i < end) {
            SystemBox row = systems.get(i++);
            gaps += Math.max(1, row.visibleStaves);
            used += row.height() + row.minimumGap(systems.get(i - 2));
        }
        return new WrittenPage(i, gaps, used - capacity);
    }

    static java.util.BitSet overfull(List<SystemBox> systems, Paper paper) {
        return overfull(systems, paper, PageNumbers.NONE);
    }

    static java.util.BitSet overfull(List<SystemBox> systems, Paper paper, PageNumbers pageNumbers) {
        var compact = new java.util.BitSet();
        if (systems.stream().skip(1).noneMatch(SystemBox::pageBreak)) return compact;
        for (int i = 0, page = 0; i < systems.size(); page++) {
            page = Math.addExact(page, pageNumbers.blankBefore(systems.get(i).first));
            var written = measure(systems, i, systems.get(i).sheet(paper, pageNumbers.side(page)).capacity());
            if (written.excess > 0) compact.set(i, written.end);
            i = written.end;
        }
        return compact;
    }

    // A written page can be just too tall even at the tightest system gaps.
    // Share the shortfall between staves and systems, using a second layout
    // pass only where the ink envelopes could plausibly absorb the difference.
    static double[] compression(List<SystemBox> systems, Paper paper, SystemLayout hints, double[] prior, PageNumbers pageNumbers) {
        if (systems.stream().skip(1).noneMatch(SystemBox::pageBreak)) return null;
        double[] result = null;
        int page = 0;
        for (int start = 0; start < systems.size();) {
            page = Math.addExact(page, pageNumbers.blankBefore(systems.get(start).first));
            int end = writtenEnd(systems, start);
            var rows = systems.subList(start, end);
            boolean overflow = ordinaryStaves(rows) > 1 && rows.stream().noneMatch(SystemBox::automaticBreak)
                    && ruleLimit(systems, start, end, systems.get(start).sheet(paper, pageNumbers.side(page)).capacity(), paper.spacing(), hints, false) < end;
            for (int first = start; first < end; page++) {
                double capacity = systems.get(first).sheet(paper, pageNumbers.side(page)).capacity();
                int stop = overflow ? ruleLimit(systems, first, end, capacity, paper.spacing(), hints, false) : end;
                var written = measure(systems, first, stop, capacity);
                double excess = written.excess;
                int gaps = written.gaps;
                if (gaps > 0 && excess > 0 && excess <= 1.5 * gaps) {
                    // Recheck the skyline after the first pass and assign the residual to system gaps.
                    double previous = prior == null ? 0 : prior[first];
                    if (prior == null || previous > 0 && previous < 1.5) {
                        int shares = prior == null ? gaps : Math.max(1, stop - first - 1);
                        double amount = Math.min(1.5, previous + excess / shares + .125);
                        if (result == null) result = prior == null ? new double[systems.size()] : prior.clone();
                        java.util.Arrays.fill(result, first, stop, amount);
                    }
                }
                first = stop;
            }
            start = end;
        }
        return result;
    }

    private record SystemGaps(double[] offsets, double common) {}

    // Equalize rule-to-rule distances. A tall mark can force a larger gap,
    // so reserve those gaps first and divide the rest among unconstrained pairs.
    private static SystemGaps ruleDistances(List<SystemBox> rows, double budget, Paper.VerticalSpacing spacing,
                                          SystemLayout hints, Fill fill, boolean lastPage, double priorGap,
                                          boolean automaticBook, boolean spreadOverflow, boolean automaticEnsemble) {
        double[] gaps = new double[rows.size() - 1];
        if (gaps.length == 0) return new SystemGaps(gaps, priorGap);
        double minimum = 0, requested = 0;
        double natural = spacing.systemGap();
        boolean solo = !automaticBook && ordinaryStaves(rows) == 1;
        for (int i = 0; i < gaps.length; i++) {
            SystemBox next = rows.get(i + 1);
            double padding = rows.get(i).below + next.above;
            budget += padding;
            gaps[i] = padding + next.placementGap(rows.get(i));
            minimum += gaps[i];
            Double distance = next.fixedGap(rows.get(i)) == null ? next.distance(spacing, hints) : null;
            if (distance != null) requested += Math.max(0, distance - gaps[i]);
            if (solo && distance == null && next.fixedGap(rows.get(i)) == null && next.spacerGap(rows.get(i)) == 0)
                natural = Math.max(natural, spacing.systemGap() + next.lyricSpread());
        }
        // Written distances are preferred minima. Relax only the excess over
        // the skyline floor when the available page height is insufficient.
        if (requested > 0) {
            double fraction = Math.min(1, Math.max(0, (budget - minimum) / requested));
            for (int i = 0; i < gaps.length; i++) {
                var next = rows.get(i + 1);
                Double distance = next.fixedGap(rows.get(i)) == null ? next.distance(spacing, hints) : null;
                if (distance != null) gaps[i] += fraction * Math.max(0, distance - gaps[i]);
            }
        }
        double limit = switch (fill) {
            case SOURCE -> spreadLimit(rows, spacing, automaticBook, lastPage, spreadOverflow, automaticEnsemble, budget, natural);
            case JUSTIFY -> Double.POSITIVE_INFINITY;
            case RAGGED -> spacing.systemGap();
            case BALANCED -> lastPage ? Math.max(spacing.systemGap(), priorGap) : Double.POSITIVE_INFINITY;
            case RAGGED_LAST -> lastPage ? spacing.systemGap() : Double.POSITIVE_INFINITY;
        };
        // In source mode a section heading has its own frame and borders.
        // Distribute surplus height only among ordinary system gaps.
        boolean framed = fill == Fill.SOURCE && !hints.frames().isEmpty();
        boolean savedPage = savedContinuationPage(rows, hints, fill);
        double[] floors = new double[gaps.length];
        int count = 0;
        for (int i = 0; i < gaps.length; i++) {
            if (rows.get(i + 1).fixedGap(rows.get(i)) != null || savedPage
                    || framed && (rows.get(i + 1).frameOnly()
                    || !hints.attachedFramesAt(rows.get(i + 1).first).isEmpty())) budget -= gaps[i];
            else floors[count++] = gaps[i];
        }
        double common = count == 0 ? 0 : ruleDistance(budget, limit, floors, count);
        for (int i = 0; i < gaps.length; i++) {
            if (rows.get(i + 1).fixedGap(rows.get(i)) == null && !savedPage
                    && (!framed || !rows.get(i + 1).frameOnly()
                    && hints.attachedFramesAt(rows.get(i + 1).first).isEmpty())) gaps[i] = Math.max(gaps[i], common);
            gaps[i] = gaps[i] - rows.get(i).below - rows.get(i + 1).above;
        }
        return new SystemGaps(gaps, common);
    }

    // A fully measured continuation page carries its own top and every
    // inter-system distance. Preserve those saved gaps in source mode, apart
    // from compression or the additional height required by colliding ink.
    private static boolean savedContinuationPage(List<SystemBox> rows, SystemLayout hints, Fill fill) {
        var opening = rows.get(0);
        var first = hints.systems().get(opening.first());
        if (fill != Fill.SOURCE || !opening.pageBreak() || opening.localFrames() != null
                || first == null || first.top() == null) return false;
        for (var row : rows.subList(1, rows.size())) {
            var written = hints.systems().get(row.first());
            if (row.localFrames() != null || written == null || written.distance() == null || written.distance() <= 0) return false;
        }
        return true;
    }

    private static double spreadLimit(List<SystemBox> rows, Paper.VerticalSpacing spacing,
                                      boolean automaticBook, boolean lastPage, boolean spreadOverflow, boolean automaticEnsemble, double availableGap, double natural) {
        // On a sparse page, limit expansion by the number of staff rows.
        // A title block contributes one additional share on the first page.
        double limit = spacing.maxGap();
        Double ensembleLevel = rows.get(0).ensemble() == null ? null : rows.get(0).ensemble().level();
        if (ensembleLevel != null)
            return Math.max(spacing.systemGap(), Math.min(limit, ensembleLevel * spacing.systemWeight()));
        if (automaticEnsemble && spacing.spread() && spacing.systemWeight() > 1) {
            double inner = rows.stream().mapToDouble(r ->
                    r.height() - r.above - r.below - 4 * r.ordinaryStaves).sum();
            double budget = ensembleBudget(rows, spacing) - inner;
            if (availableGap >= budget) {
                double levelCap = (ensembleLevel(spacing) + spacing.fill()) * spacing.systemWeight();
                return Math.max(spacing.systemGap(), Math.min(limit, Math.min(levelCap, budget / (rows.size() - 1))));
            }
        }
        // On freely paginated scores, an extra staff inside each system
        // should not buy another share of whitespace between systems.
        if (automaticBook && spacing.spread() && spacing.staves() == null)
            return Math.min(limit, spacing.systemGap() + spacing.fill());
        if (spacing.spread()) {
            int inner = rows.stream().mapToInt(row -> Math.max(0, row.visibleStaves - 1)).sum();
            int shares = rows.size();
            if (rows.get(0).first == 0 && rows.get(0).above > spacing.upper()) shares++;
            // Interior pages fill toward the lower border. On the final page
            // each inner gap already has its own share within the system,
            // so only the extra weight is available for stretching boundaries.
            double bonus = Math.max(0, spacing.systemWeight() - (lastPage ? 1 : 0));
            double weight = Math.min(spacing.systemWeight(), (double) shares / (rows.size() - 1))
                    + bonus * inner / rows.size();
            limit = Math.min(limit, natural + spacing.fill() * weight);
        }
        if (spreadOverflow) {
            double staffGap = rows.stream().mapToDouble(row ->
                    (row.height() - row.above - row.below - 4 * row.ordinaryStaves) / (row.ordinaryStaves - 1)).average().orElse(0);
            limit = Math.min(limit, Math.max(spacing.systemGap(), spacing.systemWeight() * staffGap));
        }
        return limit;
    }

    private static double ruleDistance(double budget, double limit, double[] floors, int count) {
        java.util.Arrays.sort(floors, 0, count);
        for (; count > 1; count--) {
            if (floors[count - 1] <= budget / count) return Math.min(limit, budget / count);
            budget -= floors[count - 1];
        }
        return Math.min(limit, budget);
    }

    private static int ordinaryStaves(List<SystemBox> rows) {
        int count = rows.get(0).ordinaryStaves;
        return rows.stream().allMatch(row -> row.ordinaryStaves == count) ? count : 0;
    }

    private static boolean writtenEnsemble(List<SystemBox> rows, Paper.VerticalSpacing spacing) {
        return rows.size() > 1 && ordinaryStaves(rows) > 1 && rows.stream().noneMatch(SystemBox::automaticBreak)
                && (spacing.staves() != null || rows.stream().allMatch(row -> row.ensemble() != null && row.area() == null));
    }

    private record NaturalSection(int start, int end, boolean ordinary) {}

    private static NaturalSection[] naturalSections(List<SystemBox> systems, boolean nativeSpacing) {
        var out = new NaturalSection[systems.size()];
        for (int first = 0; first < systems.size();) {
            int end = first + 1;
            boolean generated = systems.get(first).automaticBreak;
            int standard = systems.get(first).ordinaryStaves;
            while (end < systems.size() && !systems.get(end).pageBreak) {
                generated |= systems.get(end).automaticBreak;
                if (systems.get(end).ordinaryStaves != standard) standard = 0;
                end++;
            }
            if (nativeSpacing && generated)
                java.util.Arrays.fill(out, first, end, new NaturalSection(first, end, false));
            else if (standard > 0)
                java.util.Arrays.fill(out, first, end, new NaturalSection(first, end, true));
            first = end;
        }
        return out;
    }

    private static int naturalLimit(List<SystemBox> systems, int first, int end, double capacity,
                                    Paper.VerticalSpacing spacing, SystemLayout hints) {
        double used = systems.get(first).generatedUpperInset(spacing, hints);
        for (int i = first; i < end; i++) {
            var system = systems.get(i);
            used += system.height();
            if (i > first) used += system.requestedPlacementGap(systems.get(i - 1), spacing, hints);
            // Avoid a turn for a sub-quarter-space layout tolerance.
            if (used + system.lowerInset(spacing) > capacity + .25 && i > first) return i;
        }
        return end;
    }

    // Use physical rule spans and the minimum staff and system distances to
    // determine source overflow. The actual page turn also retains the ink-fit floor.
    static int ensembleTurnLimit(List<SystemBox> systems, int first, int end, double capacity,
                                 Paper.VerticalSpacing spacing, SystemLayout hints) {
        return ruleLimit(systems, first, end, capacity, spacing, hints, false);
    }

    private static int ruleLimit(List<SystemBox> systems, int first, int end, double capacity,
                                 Paper.VerticalSpacing spacing, SystemLayout hints, boolean inkFloor) {
        var opening = systems.get(first);
        boolean measuredFrame = opening.modernOpeningFrame(hints);
        double rules = Math.max(Math.max(spacing.upper(), opening.edge.up()), opening.above);
        double frameInset = measuredFrame ? Math.max(0, opening.above + opening.sourceInset(spacing, hints, false) - rules) : 0;
        double collision = 0;
        double ink = opening.hardUpper();
        for (int i = first; i < end; i++) {
            var row = systems.get(i);
            double staffGap = spacing.staves() == null ? 3.5 : spacing.staves().minimum();
            rules += row.ordinaryStaves == 1 ? row.height() - row.above - row.below
                    : 4 * row.ordinaryStaves + staffGap * (row.ordinaryStaves - 1);
            ink += row.height();
            if (i > first) {
                var prior = systems.get(i - 1);
                double distance = row.ruleDistance(prior, spacing, hints);
                if (measuredFrame && row.ordinaryStaves == 1 && prior.ordinaryStaves == 1)
                    collision = Math.max(collision, prior.below + row.above + row.minimumGap(prior) - distance);
                rules += distance;
                ink += row.minimumGap(prior);
            }
            // Account for the strongest skyline obstruction when a measured opening frame
            // competes for the remaining page height. Full ink envelopes are checked separately.
            double reserve = collision > 1e-6 ? frameInset + collision : 0;
            if (i > first && (rules + reserve + Math.max(spacing.lower(), row.below) > capacity + .25
                    || inkFloor && ink > capacity)) return i;
        }
        return end;
    }

    static List<Page> fit(Scene scene, List<SystemBox> systems, Paper paper, Numbering numbering) {
        return fit(scene, systems, paper, numbering, SystemLayout.EMPTY, Fill.SOURCE);
    }

    static List<Page> fit(Scene scene, List<SystemBox> systems, Paper paper, Numbering numbering,
                          SystemLayout hints, Fill fill) {
        return fit(scene, systems, paper, numbering, hints, fill, TurnWindows.NONE);
    }

    private record TurnPlan(int sideCount, int[][] next, int[] blanks, String[] labels,
                            boolean automatic, boolean automaticEnsemble, NaturalSection[] packingSections) {}

    private static TurnPlan plan(List<SystemBox> systems, Paper paper, PageNumbers pageNumbers,
                                 SystemLayout hints, Fill fill, TurnWindows windows) {
        int sideCount = paper.even() != null || systems.stream().anyMatch(box -> box.area() != null && box.area().even() != null) ? 2 : 1;
        int n = systems.size();
        int[] blanks = new int[n];
        String[] explicitLabels = new String[n];
        for (int i = 0; i < n; i++) {
            int measure = systems.get(i).first;
            boolean firstAtBoundary = i == 0 || systems.get(i - 1).first != measure;
            blanks[i] = firstAtBoundary ? pageNumbers.blankBefore(measure) : 0;
            explicitLabels[i] = firstAtBoundary ? pageNumbers.labelAt(measure) : "";
        }
        boolean automatic = systems.stream().skip(1).noneMatch(SystemBox::pageBreak);
        boolean automaticEnsemble = automatic && writtenEnsemble(systems, paper.spacing());
        NaturalSection[] packingSections = fill == Fill.SOURCE && (!automatic || automaticEnsemble)
                ? naturalSections(systems, paper.spacing().staves() != null) : new NaturalSection[n];
        boolean keeps = pageNumbers.hasKeeps();
        int[][] brokenKeeps = keeps ? new int[sideCount][n + 1] : null;
        int[][] next = new int[sideCount][n];
        double[][] best = new double[sideCount][n + 1];
        // A turn changes the available height on duplex paper. Keep both
        // alternatives until the complete path from the first page is known.
        for (int i = n - 1; i >= 0; i--) {
            for (int side = 0; side < sideCount; side++) {
                int musicSide = (side + blanks[i] % sideCount) % sideCount;
                int other = (musicSide + 1) % sideCount;
                Paper sheet = systems.get(i).sheet(paper, musicSide);
                double capacity = sheet.capacity();
                best[side][i] = Double.POSITIVE_INFINITY;
                if (keeps) brokenKeeps[side][i] = Integer.MAX_VALUE;
                var spacing = sheet.spacing();
                if (automaticEnsemble && spacing.staves() == null) spacing = EnsembleSpacing.geometry(spacing);
                double upper = systems.get(i).upperInset(spacing, hints);
                // Keep written turns, inserting an overflow page when generated systems or an
                // ordinary single-staff continuation exceed the natural rule-to-rule distance.
                NaturalSection section = packingSections[i];
                int limit = section == null ? 0 : section.ordinary
                        ? ruleLimit(systems, i, section.end, capacity, spacing, hints, false)
                        : naturalLimit(systems, i, section.end, capacity, spacing, hints);
                boolean overflow = section != null && limit < section.end;
                if (overflow && section.ordinary) {
                    limit = Math.min(limit, ruleLimit(systems, i, section.end, capacity, spacing, hints, true));
                    // A freely flowing final ensemble section can turn before consuming the page borders.
                    boolean freeEnsembleEnding = section.end == n && spacing.groupSpread() != null
                            && systems.get(i).ordinaryStaves > 1 && systems.get(i).ensemble() != null;
                    if (automatic || freeEnsembleEnding)
                        limit = Math.min(limit, naturalLimit(systems, i, section.end, capacity, spacing, hints));
                }
                double used = 0, minimum = 0, preferred = 0;
                for (int j = i; j < n; j++) {
                    if (overflow && j >= limit) break;
                    var box = systems.get(j);
                    if (j > i && box.pageBreak) break;
                    used += box.height();
                    if (j > i) {
                        var previous = systems.get(j - 1);
                        minimum += box.minimumGap(previous);
                        // Tall marks may interlock, but prefer some space between
                        // ink envelopes when choosing where to turn the page.
                        double gap = automatic ? box.requestedGap(previous, spacing, hints)
                                : box.minimumGap(previous);
                        preferred += Math.max(PREFERRED_GAP, gap);
                    }
                    if (used + minimum + systems.get(i).hardUpper() > capacity) break;
                    if (overflow && j + 1 < limit && (!keeps || !pageNumbers.keepBefore(systems.get(limit).first))) continue;
                    // Reserve the outer rule margins when choosing free turns. Written
                    // pages can still spend these margins to avoid an extra turn.
                    double borders = automatic ? upper + box.lowerInset(spacing) : 0;
                    double target = preferred + borders;
                    double available = capacity - used - target;
                    // Penalize large gaps and isolated final systems. A short last page
                    // is preferable to stretching the preceding pages excessively.
                    double spare = Math.max(0, available) / capacity;
                    double penalty = spare * spare * (j == n - 1 ? (automatic ? .15 : .65) : 1);
                    // Keep existing turns when the inter-system whitespace can absorb a small deficit.
                    if (available < 0 && target > minimum) {
                        double compression = -available / (target - minimum);
                        // On automatic pages the last bit of space protects
                        // the outer staff borders. Charge more as it runs out.
                        double weight = automatic ? 1.5 : .55;
                        if (borders > 0) weight = 1 + compression;
                        penalty += compression * compression * weight;
                    }
                    if (i == j && i > 0 && !box.pageBreak) penalty += .25;
                    if (automatic) {
                        // Leave more room toward the end without stranding a
                        // small group on a mostly empty final page.
                        if (j < n - 1) penalty += .5 * spare * spare * (n - 1 - j) / n;
                        else if (i > 0 && i != j) penalty += Math.max(0, spare - .5);
                    }
                    if (j + 1 < n && !systems.get(j + 1).pageBreak)
                        penalty -= windows.reward(box.end);
                    double cost = 1 + penalty + best[other][j + 1];
                    if (!Double.isFinite(cost)) continue;
                    int broken = keeps ? brokenKeeps[other][j + 1] : 0;
                    if (keeps && j + 1 < n && !systems.get(j + 1).pageBreak
                            && pageNumbers.keepBefore(systems.get(j + 1).first)) broken++;
                    int previous = keeps ? brokenKeeps[side][i] : 0;
                    if (broken < previous || broken == previous && cost <= best[side][i]) {
                        if (keeps) brokenKeeps[side][i] = broken;
                        best[side][i] = cost;
                        next[side][i] = j + 1;
                    }
                }
            }
            if (next[0][i] == 0 && next[sideCount - 1][i] == 0) {
                Paper local = systems.get(i).sheet(paper, 0);
                double capacity = Math.max(local.capacity(), systems.get(i).sheet(paper, sideCount - 1).capacity());
                if (systems.get(i).height() <= capacity)
                    throw new StaffFit.NoRoom("No feasible turns for alternating page margins");
                throw new StaffFit.NoRoom("System at measure " + (systems.get(i).first + 1)
                        + " needs page height of at least " + Math.ceil(systems.get(i).height() + local.height() - capacity));
            }
        }
        return new TurnPlan(sideCount, next, blanks, explicitLabels, automatic, automaticEnsemble, packingSections);
    }

    record SourceTurn(int first, int end, int page) {}

    static List<SourceTurn> sourceTurns(List<SystemBox> systems, Paper paper, Numbering numbering, SystemLayout hints) {
        return sourceTurns(systems, paper, numbering.pageNumbers(), hints);
    }

    static List<SourceTurn> sourceTurns(List<SystemBox> systems, Paper paper, PageNumbers pageNumbers, SystemLayout hints) {
        var plan = plan(systems, paper, pageNumbers, hints, Fill.SOURCE, TurnWindows.NONE);
        var turns = new ArrayList<SourceTurn>();
        int page = 0;
        for (int first = 0; first < systems.size();) {
            int end = plan.next[pageNumbers.side(page) % plan.sideCount][first];
            if (end <= first) throw new StaffFit.NoRoom("No feasible turns for alternating page margins");
            page = Math.addExact(page, plan.blanks[first]);
            turns.add(new SourceTurn(first, end, page));
            page = Math.addExact(page, 1);
            first = end;
        }
        return List.copyOf(turns);
    }

    static List<Page> fit(Scene scene, List<SystemBox> systems, Paper paper, Numbering numbering,
                          SystemLayout hints, Fill fill, TurnWindows windows) {
        var plan = plan(systems, paper, numbering.pageNumbers(), hints, fill, windows);
        int n = systems.size(), sideCount = plan.sideCount;
        PageNumbers pageNumbers = numbering.pageNumbers();
        int[][] next = plan.next;
        int[] blanks = plan.blanks;
        String[] explicitLabels = plan.labels;
        boolean automatic = plan.automatic, automaticEnsemble = plan.automaticEnsemble;
        var packingSections = plan.packingSections;
        int total = 0;
        for (int i = 0; i < n;) {
            int end = next[pageNumbers.side(total) % sideCount][i];
            total = Math.addExact(total, Math.addExact(1, blanks[i]));
            i = end;
            if (i == 0) throw new StaffFit.NoRoom("No feasible turns for alternating page margins");
        }
        List<Page> pages = new ArrayList<>(total);
        boolean drawDividers = hints.dividers().visible();
        double priorGap = 0;
        BigInteger logical = BigInteger.valueOf(pageNumbers.offset());
        for (int i = 0; i < n;) {
            int before = pageNumbers.side(pages.size()) % sideCount;
            int end = next[before][i];
            for (int blank = 0; blank < blanks[i]; blank++) {
                Paper sheet = paper.side(pageNumbers.side(pages.size()));
                var ink = new ArrayList<Scene.Ink>();
                logical = logical.add(BigInteger.ONE);
                numbering.page(ink, sheet, pages.size() + 1, total, logical.toString(), true, false);
                int measure = systems.get(i).first;
                pages.add(new Page(measure, measure, new Scene(sheet.width(), sheet.height(), ink, List.of())));
            }
            Paper sheet = systems.get(i).sheet(paper, pageNumbers.side(pages.size()));
            double capacity = sheet.capacity();
            String label = explicitLabels[i];
            boolean authoredLabel = !label.isEmpty();
            logical = logical.add(BigInteger.ONE);
            if (!authoredLabel) label = logical.toString();
            else try { logical = new BigInteger(label); } catch (NumberFormatException ignored) {}
            var rows = systems.subList(i, end);
            NaturalSection section = packingSections[i];
            boolean spreadOverflow = section != null && section.ordinary && rows.get(0).ordinaryStaves > 1
                    && ruleLimit(systems, section.start, section.end, capacity, sheet.spacing(), hints, false) < section.end;
            i = end;
            double music = rows.stream().mapToDouble(SystemBox::height).sum();
            double minimum = 0;
            for (int k = 1; k < rows.size(); k++) minimum += rows.get(k).placementGap(rows.get(k - 1));
            double spare = capacity - music;
            var spacing = sheet.spacing();
            if (automaticEnsemble && spacing.staves() == null) spacing = EnsembleSpacing.geometry(spacing);
            var running = numbering.nativePageClearance(sheet, pages.size() + 1, total, label);
            double upper = rows.get(0).preferredInset(spacing, hints, running.header());
            if (running.header() == null && section != null && !section.ordinary)
                upper = Math.max(upper, rows.get(0).generatedUpperInset(spacing, hints));
            double lower = rows.get(rows.size() - 1).lowerInset(spacing);
            if (running.footer() != null) lower = Math.max(lower, running.footer());
            // Use the page borders to protect a requested rule-to-rule gap.
            // If even that cannot fit, preserve ink clearance and written turns.
            for (int index = 1; index < rows.size(); index++) {
                var row = rows.get(index);
                if (spacing.staves() != null || automatic && hints.at(rows.get(0).first).top() == null)
                    minimum += row.requestedPlacementGap(rows.get(index - 1), spacing, hints) - row.placementGap(rows.get(index - 1));
            }
            double hardUpper = rows.get(0).hardUpper();
            double inset = upper + lower - hardUpper;
            double fraction = inset == 0 ? 0 : Math.max(0, Math.min(1, (spare - minimum - hardUpper) / inset));
            var gaps = ruleDistances(rows, spare - hardUpper - fraction * inset, spacing, hints, fill, end == n,
                    priorGap, automatic && total > 1, spreadOverflow, automaticEnsemble);
            priorGap = gaps.common();
            double y = sheet.top() + hardUpper + (upper - hardUpper) * fraction;
            var ink = new ArrayList<Scene.Ink>();
            var anchors = new ArrayList<Scene.Anchor>();
            SystemDividers.Bounds previousRules = null;
            for (int index = 0; index < rows.size(); index++) {
                var row = rows.get(index);
                if (index > 0) y += gaps.offsets()[index - 1];
                int op = ink.size(), note = anchors.size();
                ink.addAll(scene.ink().subList(row.firstInk, row.endInk));
                anchors.addAll(scene.anchors().subList(row.firstAnchor, row.endAnchor));
                StaffShift.move(ink.subList(op, ink.size()), anchors.subList(note, anchors.size()),
                        sheet.left() - row.layoutLeft(paper), y - row.top);
                if (index == 0 && row.frameInk != null) {
                    double clearance = Math.max(0, (upper - hardUpper) * fraction
                            - (running.header() == null ? 0 : running.header()));
                    var frame = row.frameInk;
                    StaffShift.move(ink.subList(op + frame.first - row.firstInk, op + frame.end - row.firstInk),
                            new ArrayList<>(), -clearance);
                }
                if (drawDividers) {
                    var rules = SystemDividers.bounds(ink.subList(op, ink.size()));
                    if (previousRules != null && rules != null)
                        hints.dividers().draw(ink, row.first, sheet, hints.at(row.first), previousRules, rules);
                    previousRules = rules;
                }
                y += row.height();
            }
            numbering.page(ink, sheet, pages.size() + 1, total, label, false, authoredLabel);
            pages.add(new Page(rows.get(0).first, rows.get(rows.size() - 1).end,
                    new Scene(sheet.width(), sheet.height(), ink, anchors)));
        }
        return List.copyOf(pages);
    }
}
