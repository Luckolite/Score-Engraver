package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Native vertical spreading over the staves and group boundaries actually printed on a page. */
final class EnsembleSpacing {
    record Gap(double weight, boolean braced, double measured) {
        double desired(Paper.VerticalSpacing spacing, double level) {
            var staff = spacing.staves();
            double limit = braced ? Math.max(staff.minimum(), Math.min(staff.maximum(), spacing.groupSpread().braceMaximum())) : staff.maximum() * weight;
            return Math.max(staff.minimum(), Math.min(limit, level * weight));
        }

        double normalized() {
            // A measured collision can exceed a brace's preferred spread maximum.
            return measured / weight;
        }
    }

    record Profile(int staves, boolean hidden, int groups, List<Gap> gaps, Double level) {
        Profile { gaps = List.copyOf(gaps); }
    }

    private EnsembleSpacing() {}

    static Paper.VerticalSpacing geometry(Paper.VerticalSpacing spacing) {
        if (spacing.groupSpread() != null) return spacing;
        if (spacing.staves() != null) return null;
        return new Paper.VerticalSpacing(spacing.upper(), spacing.lower(), spacing.systemGap(), spacing.maxGap(),
                spacing.fill(), spacing.systemWeight(), new Paper.StaffSpacing(6.5, 6.5, 3.5, .5, 20),
                spacing.spread(), spacing.continuationClearance(), Paper.GroupSpread.DEFAULT);
    }

    private static Gap profileGap(Score score, int above, int below, Paper.VerticalSpacing spacing, double measured) {
        if (score.braced(above, below)) return new Gap(1, true, measured);
        var weights = spacing.groupSpread();
        Double weight = null;
        for (var group : score.groups()) {
            boolean upper = group.first() <= above && above <= group.last();
            boolean lower = group.first() <= below && below <= group.last();
            if (upper == lower) continue;
            double factor = switch (group.join()) {
                case BRACKET, SQUARE -> weights.bracket();
                case BRACE -> weights.brace();
                default -> 1;
            };
            weight = weight == null ? factor : Math.max(weight, factor);
        }
        return new Gap(weight == null ? 1 : weight, false, measured);
    }

    static double gap(Score score, int above, int below, Paper.VerticalSpacing spacing, double level) {
        var geometry = geometry(spacing);
        return profileGap(score, above, below, geometry, 0).desired(geometry, level);
    }

    static Profile profile(Score score, BitSet occupied, int first, int end, boolean sourcePaper,
                           double[] tops, double[] bottoms, Double level) {
        var authored = score.paper().spacing();
        var spacing = geometry(authored);
        var hints = score.systemLayout();
        boolean writtenPiano = score.staves().size() == 2 && score.braced(0, 1)
                && score.staves().get(0).stream().skip(1).anyMatch(bar -> bar.before() == Score.Break.PAGE);
        if (!sourcePaper || spacing == null || score.staves().size() < 3 && !writtenPiano
                || authored.groupSpread() == null && score.groups().isEmpty()
                || !hints.gaps().isEmpty() || hints.hasStaffSizes() || !hints.spacers().isEmpty()) return null;
        if (authored.groupSpread() == null && hints.systems().values().stream()
                .anyMatch(insets -> insets.distance() != null || insets.top() != null)) return null;
        var gaps = new ArrayList<Gap>();
        int above = -1;
        for (int staff = occupied.nextSetBit(0); staff >= 0; staff = occupied.nextSetBit(staff + 1)) {
            if (score.staves().get(staff).subList(first, end).stream().anyMatch(bar -> bar.lines() != 5 || bar.tab()
                    || bar.ruleSpacing() != 1)) return null;
            if (above >= 0) gaps.add(profileGap(score, above, staff, spacing, tops[staff] - bottoms[above]));
            above = staff;
        }
        return new Profile(occupied.cardinality(), occupied.cardinality() < score.staves().size(), score.groups().size(), gaps, level);
    }

    private static boolean eligible(List<Pagination.SystemBox> rows, Paper paper, SystemLayout hints) {
        return eligible(rows, paper, hints, false);
    }

    private static boolean eligible(List<Pagination.SystemBox> rows, Paper paper, SystemLayout hints, boolean fixedNative) {
        var spacing = geometry(paper.spacing());
        if (spacing == null || !spacing.spread() || rows.isEmpty()
                || rows.stream().anyMatch(r -> r.ensemble() == null || r.area() != null
                        || (!fixedNative || rows.size() > 1) && r.automaticBreak())) return false;
        if (!fixedNative && paper.spacing().groupSpread() != null && rows.stream().noneMatch(r -> r.ensemble().hidden())) return false;
        if (paper.spacing().groupSpread() == null && rows.stream().anyMatch(r -> r.ordinaryStaves() == 0
                || !fixedNative && r.ensemble().groups() < 2)) return false;
        for (int i = 1; i < rows.size(); i++) {
            var row = rows.get(i);
            if (hints.at(row.first()).distance() != null || !hints.attachedFramesAt(row.first()).isEmpty()) return false;
        }
        return true;
    }

    private static int sectionEnd(List<Pagination.SystemBox> rows, int start) {
        int end = start + 1;
        while (end < rows.size() && !rows.get(end).pageBreak()) end++;
        return end;
    }

    record Partition(int first, int end, int page, boolean requireSpareHeight) {
        Partition(int first, int end, int page) { this(first, end, page, false); }
    }

    private static List<Partition> partitions(List<Pagination.SystemBox> rows, Paper paper, SystemLayout hints,
                                              PageNumbers pageNumbers) {
        var result = new ArrayList<Partition>();
        boolean sourceOverflow = paper.spacing().groupSpread() == null;
        if (sourceOverflow) {
            for (int start = 0; start < rows.size();) {
                int end = sectionEnd(rows, start);
                if (!eligible(rows.subList(start, end), paper, hints)) return List.of();
                start = end;
            }
        }
        int page = 0;
        for (int start = 0; start < rows.size();) {
            int end = sectionEnd(rows, start);
            page = Math.addExact(page, pageNumbers.blankBefore(rows.get(start).first()));
            if (eligible(rows.subList(start, end), paper, hints)) {
                for (int first = start; first < end; page++) {
                    int stop = sourceOverflow ? Pagination.ensembleTurnLimit(rows, first, end,
                            paper.side(pageNumbers.side(page)).capacity(), geometry(paper.spacing()), hints) : end;
                    result.add(new Partition(first, stop, page));
                    first = stop;
                }
            } else page++;
            start = end;
        }
        return result;
    }

    static boolean fixedEligible(List<Pagination.SystemBox> rows, Paper paper) {
        boolean source = paper.spacing().groupSpread() != null || paper.spacing().staves() == null
                && rows.stream().skip(1).anyMatch(Pagination.SystemBox::pageBreak)
                && pianoPair(rows);
        return source && rows.size() > 1
                && rows.stream().allMatch(r -> r.ordinaryStaves() > 1
                        && r.ensemble() != null && r.ensemble().level() == null);
    }

    private static boolean pianoPair(List<Pagination.SystemBox> rows) {
        return rows.stream().allMatch(r -> r.ensemble() != null && r.ensemble().staves() == 2
                && !r.ensemble().hidden() && r.ensemble().gaps().get(0).braced());
    }

    static List<Partition> fixedPlan(List<Pagination.SystemBox> rows, List<Pagination.SourceTurn> turns,
                                     Paper paper, SystemLayout hints) {
        if (!fixedEligible(rows, paper)) return List.of();
        var result = new ArrayList<Partition>();
        boolean generated = rows.stream().anyMatch(Pagination.SystemBox::automaticBreak);
        boolean sparsePiano = pianoPair(rows);
        int priorCount = 0;
        for (var turn : turns) {
            var section = rows.subList(turn.first(), turn.end());
            // A generated continuation of a written page may leave one system
            // on its own sheet. Retain the existing plan for its fuller neighbours.
            boolean sparseContinuation = section.size() == 1 && section.get(0).automaticBreak()
                    && (turn.end() == rows.size() || rows.get(turn.end()).pageBreak());
            // For a piano pair, only an ending with genuine spare page height
            // needs the extra weighted source spread.
            if ((!generated || sparseContinuation) && (!sparsePiano || turn.end() == rows.size())
                    && eligible(section, paper, hints, true))
                result.add(new Partition(turn.first(), turn.end(), turn.page(), sparsePiano && section.size() >= priorCount));
            priorCount = section.size();
        }
        return result;
    }

    private static boolean xmlAutomatic(List<Pagination.SystemBox> rows, Paper paper, SystemLayout hints) {
        return paper.spacing().groupSpread() == null && paper.spacing().staves() == null
                && rows.size() > 1 && rows.stream().skip(1).noneMatch(Pagination.SystemBox::pageBreak)
                && rows.stream().allMatch(r -> r.ordinaryStaves() > 1)
                && eligible(rows, paper, hints, true);
    }

    static Pagination.StaffAdjustment[] measurements(List<Pagination.SystemBox> rows, Paper paper, SystemLayout hints,
                                                     PageNumbers pageNumbers, Pagination.StaffAdjustment[] prior) {
        if (xmlAutomatic(rows, paper, hints))
            return measurements(rows, paper, List.of(new Partition(0, rows.size(), 0)), prior);
        if (rows.stream().skip(1).noneMatch(Pagination.SystemBox::pageBreak)) return null;
        return measurements(rows, paper, partitions(rows, paper, hints, pageNumbers), prior);
    }

    static Pagination.StaffAdjustment[] measurements(List<Pagination.SystemBox> rows, Paper paper,
                                                     List<Partition> sections, Pagination.StaffAdjustment[] prior) {
        if (sections.isEmpty()) return null;
        var spacing = geometry(paper.spacing());
        var result = prior == null ? new Pagination.StaffAdjustment[rows.size()] : prior.clone();
        var override = paper.spacing().groupSpread() == null ? spacing.staves() : null;
        var minimum = new Pagination.StaffAdjustment(0, 0, true, override, spacing.staves().minimum());
        for (var section : sections) java.util.Arrays.fill(result, section.first, section.end, minimum);
        return result;
    }

    static Pagination.StaffAdjustment[] adjustments(List<Pagination.SystemBox> rows, Paper paper, SystemLayout hints,
                                                    PageNumbers pageNumbers, Pagination.StaffAdjustment[] prior) {
        if (xmlAutomatic(rows, paper, hints)) {
            var source = Pagination.sourceTurns(rows, paper, pageNumbers, hints);
            var plan = source.stream().map(turn -> new Partition(turn.first(), turn.end(), turn.page()))
                    .collect(JavaCompat.immutableList());
            return adjustments(rows, paper, hints, pageNumbers, plan, prior);
        }
        return adjustments(rows, paper, hints, pageNumbers, partitions(rows, paper, hints, pageNumbers), prior);
    }

    static Pagination.StaffAdjustment[] adjustments(List<Pagination.SystemBox> rows, Paper paper, SystemLayout hints,
                                                    PageNumbers pageNumbers, List<Partition> plan,
                                                    Pagination.StaffAdjustment[] prior) {
        Pagination.StaffAdjustment[] result = null;
        var spacing = geometry(paper.spacing());
        for (var partition : plan) {
            var section = rows.subList(partition.first, partition.end);
            if (section.get(0).ensemble().level() == null) continue;
            Double level = fit(section, paper.side(pageNumbers.side(partition.page)), hints, partition.requireSpareHeight());
            if (level != null) {
                if (result == null) result = prior == null ? new Pagination.StaffAdjustment[rows.size()] : prior.clone();
                var spread = new Pagination.StaffAdjustment(0, 0, true, spacing.staves(), level);
                java.util.Arrays.fill(result, partition.first, partition.end, spread);
            }
        }
        return result;
    }

    private static double systemMinimum(Pagination.SystemBox previous, Pagination.SystemBox next, Paper.VerticalSpacing spacing,
                                        SystemLayout hints) {
        return next.requestedPlacementGap(previous, spacing, hints) + previous.below() + next.above();
    }

    private static double cost(List<Pagination.SystemBox> rows, Paper.VerticalSpacing spacing, SystemLayout hints, double level) {
        double cost = 0;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            for (Gap gap : row.ensemble().gaps()) cost += Math.max(gap.measured, gap.desired(spacing, level));
            if (i > 0) cost += Math.max(systemMinimum(rows.get(i - 1), row, spacing, hints),
                    Math.min(spacing.maxGap(), level * spacing.systemWeight()));
        }
        return cost;
    }

    private static Double fit(List<Pagination.SystemBox> rows, Paper paper, SystemLayout hints, boolean requireSpareHeight) {
        var spacing = geometry(paper.spacing());
        double level = spacing.staves().minimum();
        double braceCap = Math.max(spacing.staves().minimum(),
                Math.min(spacing.staves().maximum(), spacing.groupSpread().braceMaximum()));
        double firstBeyondCap = Double.POSITIVE_INFINITY;
        boolean braced = false;
        int staves = 0;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            staves += row.ensemble().staves();
            for (Gap gap : row.ensemble().gaps()) {
                braced |= gap.braced();
                double normalized = gap.normalized();
                level = Math.max(level, normalized);
                if (normalized > braceCap) firstBeyondCap = Math.min(firstBeyondCap, normalized);
            }
            if (i > 0) {
                double normalized = systemMinimum(rows.get(i - 1), row, spacing, hints) / spacing.systemWeight();
                level = Math.max(level, normalized);
                if (normalized > braceCap) firstBeyondCap = Math.min(firstBeyondCap, normalized);
            }
        }
        var first = rows.get(0);
        var last = rows.get(rows.size() - 1);
        double available = paper.capacity() - 4 * staves - first.above() - first.preferredInset(spacing, hints)
                - last.below() - last.lowerInset(spacing);
        double minimum = cost(rows, spacing, hints, spacing.staves().minimum());
        if (available < minimum - .25) return null;
        int shares = staves + (first.first() == 0 && first.above() > spacing.upper() ? 1 : 0);
        // Once a brace reaches its cap, further shared spreading starts at the first
        // normalized collision floor above that cap. Larger local gaps still retain
        // their own ink clearance in cost(). Dense pages already constrained by the
        // physical sheet keep the same fitting interval.
        if (paper.spacing().groupSpread() != null && braced && Double.isFinite(firstBeyondCap)) {
            double cappedBudget = cost(rows, spacing, hints, firstBeyondCap) + spacing.fill() * shares;
            double cappedLevel = Math.min(firstBeyondCap + spacing.fill(), spacing.staves().maximum());
            if (available > Math.min(cappedBudget, cost(rows, spacing, hints, cappedLevel)) + 1e-8)
                level = firstBeyondCap;
        }
        double sourceBudget = cost(rows, spacing, hints, level) + spacing.fill() * shares;
        if (requireSpareHeight && available <= sourceBudget + .25) return null;
        double budget = Math.min(available, sourceBudget);
        double low = spacing.staves().minimum(), high = Math.min(level + spacing.fill(), spacing.staves().maximum());
        // A single generated system gets one page-fill increment per staff
        // boundary, with the native brace cap and group boundary weights.
        if (rows.size() == 1 && first.automaticBreak()) high = spacing.staves().minimum() + spacing.fill();
        for (int i = 0; i < 32; i++) {
            double mid = (low + high) / 2;
            if (cost(rows, spacing, hints, mid) <= budget) low = mid;
            else high = mid;
        }
        return low;
    }
}
