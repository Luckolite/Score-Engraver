package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Native vertical spreading over the staves and group boundaries actually printed on a page. */
final class EnsembleSpacing {
    record Gap(double weight, boolean braced, double measured) {
        double desired(Paper.VerticalSpacing spacing, double level) {
            var staff = spacing.staves();
            double limit = braced ? Math.max(staff.minimum(), Math.min(staff.maximum(), spacing.groupSpread().braceMaximum())) : staff.maximum();
            return Math.max(staff.minimum(), Math.min(limit, level * weight));
        }

        double normalized(Paper.VerticalSpacing spacing) {
            // A collision may require more space than an ordinary capped brace.
            double reach = braced ? Math.min(measured, Math.max(spacing.staves().minimum(), spacing.groupSpread().braceMaximum())) : measured;
            return reach / weight;
        }
    }

    record Profile(int staves, boolean hidden, List<Gap> gaps, Double level) {
        Profile { gaps = List.copyOf(gaps); }
    }

    private EnsembleSpacing() {}

    private static Paper.VerticalSpacing geometry(Paper.VerticalSpacing spacing) {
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
        if (!sourcePaper || spacing == null || score.staves().size() < 3
                || authored.groupSpread() == null && score.groups().size() < 2
                || !hints.gaps().isEmpty() || !hints.staffSizes().isEmpty() || !hints.spacers().isEmpty()) return null;
        var gaps = new ArrayList<Gap>();
        int above = -1;
        for (int staff = occupied.nextSetBit(0); staff >= 0; staff = occupied.nextSetBit(staff + 1)) {
            if (score.staves().get(staff).subList(first, end).stream().anyMatch(bar -> bar.lines() != 5 || bar.tab()
                    || bar.ruleSpacing() != 1)) return null;
            if (above >= 0) gaps.add(profileGap(score, above, staff, spacing, tops[staff] - bottoms[above]));
            above = staff;
        }
        return new Profile(occupied.cardinality(), occupied.cardinality() < score.staves().size(), gaps, level);
    }

    private static boolean eligible(List<Pagination.SystemBox> rows, Paper paper, SystemLayout hints) {
        var spacing = geometry(paper.spacing());
        if (spacing == null || !spacing.spread() || rows.isEmpty()
                || rows.stream().anyMatch(r -> r.ensemble() == null || r.automaticBreak() || r.area() != null)) return false;
        if (paper.spacing().groupSpread() != null && rows.stream().noneMatch(r -> r.ensemble().hidden())) return false;
        if (paper.spacing().groupSpread() == null && rows.stream().anyMatch(r -> r.ordinaryStaves() == 0)) return false;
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

    private record Partition(int first, int end, int page) {}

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

    static Pagination.StaffAdjustment[] measurements(List<Pagination.SystemBox> rows, Paper paper, SystemLayout hints,
                                                     PageNumbers pageNumbers, Pagination.StaffAdjustment[] prior) {
        if (rows.stream().skip(1).noneMatch(Pagination.SystemBox::pageBreak)) return null;
        var sections = partitions(rows, paper, hints, pageNumbers);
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
        Pagination.StaffAdjustment[] result = null;
        var spacing = geometry(paper.spacing());
        for (var partition : partitions(rows, paper, hints, pageNumbers)) {
            var section = rows.subList(partition.first, partition.end);
            if (section.get(0).ensemble().level() == null) continue;
            Double level = fit(section, paper.side(pageNumbers.side(partition.page)), hints);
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

    private static Double fit(List<Pagination.SystemBox> rows, Paper paper, SystemLayout hints) {
        var spacing = geometry(paper.spacing());
        double level = spacing.staves().minimum();
        int staves = 0;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            staves += row.ensemble().staves();
            for (Gap gap : row.ensemble().gaps()) level = Math.max(level, gap.normalized(spacing));
            if (i > 0) level = Math.max(level, systemMinimum(rows.get(i - 1), row, spacing, hints) / spacing.systemWeight());
        }
        var first = rows.get(0);
        var last = rows.get(rows.size() - 1);
        double available = paper.capacity() - 4 * staves - first.above() - first.preferredInset(spacing, hints)
                - last.below() - last.lowerInset(spacing);
        double minimum = cost(rows, spacing, hints, spacing.staves().minimum());
        if (available < minimum - .25) return null;
        int shares = staves + (first.first() == 0 && first.above() > spacing.upper() ? 1 : 0);
        double budget = Math.min(available, cost(rows, spacing, hints, level) + spacing.fill() * shares);
        double low = spacing.staves().minimum(), high = Math.max(level + spacing.fill(), spacing.staves().maximum());
        for (int i = 0; i < 32; i++) {
            double mid = (low + high) / 2;
            if (cost(rows, spacing, hints, mid) <= budget) low = mid;
            else high = mid;
        }
        return low;
    }
}
