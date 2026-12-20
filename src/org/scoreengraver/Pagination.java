package org.scoreengraver;

import java.util.ArrayList;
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

    record SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                     int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                     double above, double below, int flexibleGaps, boolean automaticBreak, boolean ordinarySingleStaff) {
        SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                  int firstInk, int endInk, int firstAnchor, int endAnchor, int visibleStaves,
                  double above, double below, int flexibleGaps, boolean automaticBreak) {
            this(first, end, pageBreak, top, bottom, minimumGap, firstInk, endInk, firstAnchor, endAnchor,
                    visibleStaves, above, below, flexibleGaps, automaticBreak, false);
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
        double height() { return bottom - top; }
        boolean frameOnly() { return visibleStaves == 0; }

        double upperInset(Paper.VerticalSpacing spacing, SystemLayout hints) {
            if (frameOnly()) return 0;
            Double top = hints.at(first).top();
            return Math.max(0, (top == null ? spacing.upper() : top) - above);
        }

        double preferredInset(Paper.VerticalSpacing spacing, SystemLayout hints) {
            // A saved frame height is a preference for auto-sized text. Apply
            // it after choosing turns so it cannot displace a complete system.
            if (frameOnly()) return 0;
            var frames = hints.attachedFramesAt(first);
            if (frames.isEmpty()) {
                double inset = upperInset(spacing, hints);
                // Leave breathing room above projecting notes on continuation
                // pages when it fits, respecting explicit top distances.
                if (first == 0 || hints.at(first).top() != null) return inset;
                return Math.max(inset, Math.min(1.5, spacing.upper()));
            }
            double requested = spacing.upper();
            for (var frame : frames) requested += frame.topGap() + frame.height();
            // A stale auto-size cache must not turn into a large empty header.
            double limit = spacing.upper() + spacing.fill();
            return Math.max(upperInset(spacing, hints), Math.min(limit, requested - above));
        }

        double lowerInset(Paper.VerticalSpacing spacing) {
            return frameOnly() ? 0 : Math.max(0, spacing.lower() - below);
        }

        Double distance(Paper.VerticalSpacing spacing, SystemLayout hints) {
            Double distance = hints.at(first).distance();
            if (frameOnly()) return null;
            var frames = hints.attachedFramesAt(first);
            if (distance != null || frames.isEmpty()) return distance;
            double height = spacing.lower() + spacing.upper();
            for (var frame : frames) height += frame.height();
            return height;
        }

        double requestedGap(SystemBox previous, Paper.VerticalSpacing spacing, SystemLayout hints) {
            Double distance = distance(spacing, hints);
            double rules = distance == null ? spacing.systemGap() : distance;
            return frameOnly() || previous.frameOnly() ? minimumGap
                    : Math.max(minimumGap, rules - previous.below - above);
        }
    }

    record StaffAdjustment(double reduction, double ordinaryFloor, boolean measuredHeader) {
        StaffAdjustment(double reduction, double ordinaryFloor) { this(reduction, ordinaryFloor, false); }
    }

    // Divide the space between the outer rules by the relative weights of staff
    // and system gaps. Use the measured title and footer, including odd/even margins.
    static StaffAdjustment[] staffAdjustments(List<SystemBox> systems, Paper paper, SystemLayout hints, double defaultGap) {
        var spacing = paper.spacing();
        if (spacing.fill() == 0 || spacing.systemWeight() <= 1
                || systems.stream().skip(1).noneMatch(SystemBox::pageBreak)) return null;
        StaffAdjustment[] adjustments = null;
        for (int i = 0, page = 0; i < systems.size(); page++) {
            int first = i;
            int gaps = 0, flexible = 0;
            double reserved = 0;
            double available = paper.side(page % 2).capacity();
            do {
                SystemBox row = systems.get(i++);
                gaps += Math.max(0, row.visibleStaves - 1);
                flexible += row.flexibleGaps;
                if (i > first + 1) {
                    var prior = systems.get(i - 2);
                    reserved += prior.below + row.above + row.requestedGap(prior, spacing, hints);
                }
                available -= row.height() - row.above - row.below;
            } while (i < systems.size() && !systems.get(i).pageBreak);
            int boundaries = i - first - 1;
            if (boundaries == 0 || gaps == 0) continue;
            var start = systems.get(first);
            var end = systems.get(i - 1);
            available -= start.above + start.preferredInset(spacing, hints) + end.below + end.lowerInset(spacing);
            var adjustment = staffAdjustment(spacing, defaultGap, available, reserved, boundaries, gaps, flexible);
            boolean generated = systems.subList(first, i).stream().anyMatch(SystemBox::automaticBreak);
            if (adjustment == null && generated && available < 0 && spacing.staves() != null) {
                var staff = spacing.staves();
                double reduction = Math.min(staff.ordinary(), staff.brace()) - staff.minimum();
                if (reduction > 0) adjustment = new StaffAdjustment(reduction, 0);
            }
            if (adjustment == null) continue;
            if (adjustment.reduction > 0 && generated)
                adjustment = new StaffAdjustment(adjustment.reduction, adjustment.ordinaryFloor, true);
            if (adjustments == null) adjustments = new StaffAdjustment[systems.size()];
            java.util.Arrays.fill(adjustments, first, i, adjustment);
        }
        return adjustments;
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

    private record WrittenPage(int end, int gaps, double excess) {}

    private static WrittenPage measure(List<SystemBox> systems, int first, double capacity) {
        int i = first;
        int gaps = Math.max(0, systems.get(i).visibleStaves - 1);
        double used = systems.get(i++).height();
        while (i < systems.size() && !systems.get(i).pageBreak) {
            SystemBox row = systems.get(i++);
            gaps += Math.max(1, row.visibleStaves);
            used += row.height() + row.minimumGap;
        }
        return new WrittenPage(i, gaps, used - capacity);
    }

    static java.util.BitSet overfull(List<SystemBox> systems, Paper paper) {
        var compact = new java.util.BitSet();
        if (systems.stream().skip(1).noneMatch(SystemBox::pageBreak)) return compact;
        for (int i = 0, page = 0; i < systems.size(); page++) {
            var written = measure(systems, i, paper.side(page % 2).capacity());
            if (written.excess > 0) compact.set(i, written.end);
            i = written.end;
        }
        return compact;
    }

    // A written page can be just too tall even at the tightest system gaps.
    // Share the shortfall between staves and systems, using a second layout
    // pass only where the ink envelopes could plausibly absorb the difference.
    static double[] compression(List<SystemBox> systems, Paper paper, double[] prior) {
        if (systems.stream().skip(1).noneMatch(SystemBox::pageBreak)) return null;
        double[] result = null;
        for (int i = 0, page = 0; i < systems.size(); page++) {
            int start = i;
            var written = measure(systems, i, paper.side(page % 2).capacity());
            i = written.end;
            double excess = written.excess;
            int gaps = written.gaps;
            if (gaps <= 0 || excess <= 0 || excess > 1.5 * gaps) continue;
            // Some staves hit a clearance floor before absorbing their share.
            // In a single correction pass, assign the residual to system gaps.
            double previous = prior == null ? 0 : prior[start];
            if (prior != null && (previous == 0 || previous >= 1.5)) continue;
            int shares = prior == null ? gaps : Math.max(1, i - start - 1);
            double amount = Math.min(1.5, previous + excess / shares + .125);
            if (result == null) result = prior == null ? new double[systems.size()] : prior.clone();
            java.util.Arrays.fill(result, start, i, amount);
        }
        return result;
    }

    private record SystemGaps(double[] offsets, double common) {}

    // Equalize rule-to-rule distances. A tall mark can force a larger gap,
    // so reserve those gaps first and divide the rest among unconstrained pairs.
    private static SystemGaps ruleDistances(List<SystemBox> rows, double budget, Paper.VerticalSpacing spacing,
                                          SystemLayout hints, Fill fill, boolean lastPage, double priorGap,
                                          boolean automaticBook) {
        double[] gaps = new double[rows.size() - 1];
        if (gaps.length == 0) return new SystemGaps(gaps, priorGap);
        double minimum = 0, requested = 0;
        for (int i = 0; i < gaps.length; i++) {
            SystemBox next = rows.get(i + 1);
            double padding = rows.get(i).below + next.above;
            budget += padding;
            gaps[i] = padding + next.minimumGap;
            minimum += gaps[i];
            Double distance = next.distance(spacing, hints);
            if (distance != null) requested += Math.max(0, distance - gaps[i]);
        }
        // Written distances are preferred minima. Relax only the excess over
        // the skyline floor when the available page height is insufficient.
        if (requested > 0) {
            double fraction = Math.min(1, Math.max(0, (budget - minimum) / requested));
            for (int i = 0; i < gaps.length; i++) {
                Double distance = rows.get(i + 1).distance(spacing, hints);
                if (distance != null) gaps[i] += fraction * Math.max(0, distance - gaps[i]);
            }
        }
        double limit = switch (fill) {
            case SOURCE -> spreadLimit(rows, spacing, automaticBook, lastPage);
            case JUSTIFY -> Double.POSITIVE_INFINITY;
            case RAGGED -> spacing.systemGap();
            case BALANCED -> lastPage ? Math.max(spacing.systemGap(), priorGap) : Double.POSITIVE_INFINITY;
            case RAGGED_LAST -> lastPage ? spacing.systemGap() : Double.POSITIVE_INFINITY;
        };
        // In source mode a section heading has its own frame and borders.
        // Distribute surplus height only among ordinary system gaps.
        boolean framed = fill == Fill.SOURCE && !hints.frames().isEmpty();
        double[] floors = new double[gaps.length];
        int count = 0;
        for (int i = 0; i < gaps.length; i++) {
            if (framed && (rows.get(i + 1).frameOnly()
                    || !hints.attachedFramesAt(rows.get(i + 1).first).isEmpty())) budget -= gaps[i];
            else floors[count++] = gaps[i];
        }
        double common = count == 0 ? 0 : ruleDistance(budget, limit, floors, count);
        for (int i = 0; i < gaps.length; i++) {
            if (!framed || !rows.get(i + 1).frameOnly()
                    && hints.attachedFramesAt(rows.get(i + 1).first).isEmpty()) gaps[i] = Math.max(gaps[i], common);
            gaps[i] = gaps[i] - rows.get(i).below - rows.get(i + 1).above;
        }
        return new SystemGaps(gaps, common);
    }

    private static double spreadLimit(List<SystemBox> rows, Paper.VerticalSpacing spacing,
                                      boolean automaticBook, boolean lastPage) {
        // On a sparse page, limit expansion by the number of staff rows.
        // A title block contributes one additional share on the first page.
        double limit = spacing.maxGap();
        // On freely paginated scores, an extra staff inside each system
        // should not buy another share of whitespace between systems.
        if (automaticBook && spacing.fill() > 0 && spacing.staves() == null)
            return Math.min(limit, spacing.systemGap() + spacing.fill());
        if (spacing.fill() > 0) {
            int inner = rows.stream().mapToInt(row -> Math.max(0, row.visibleStaves - 1)).sum();
            int shares = rows.size();
            if (rows.get(0).first == 0 && rows.get(0).above > spacing.upper()) shares++;
            // Interior pages fill toward the lower border. On the final page
            // each inner gap already has its own share within the system,
            // so only the extra weight is available for stretching boundaries.
            double bonus = Math.max(0, spacing.systemWeight() - (lastPage ? 1 : 0));
            double weight = Math.min(spacing.systemWeight(), (double) shares / (rows.size() - 1))
                    + bonus * inner / rows.size();
            limit = Math.min(limit, spacing.systemGap() + spacing.fill() * weight);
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

    private record NaturalSection(int end, boolean ordinary) {}

    private static NaturalSection[] naturalSections(List<SystemBox> systems, boolean nativeSpacing) {
        var out = new NaturalSection[systems.size()];
        for (int first = 0; first < systems.size();) {
            int end = first + 1;
            boolean generated = systems.get(first).automaticBreak;
            boolean single = systems.get(first).ordinarySingleStaff;
            while (end < systems.size() && !systems.get(end).pageBreak) {
                generated |= systems.get(end).automaticBreak;
                single &= systems.get(end).ordinarySingleStaff;
                end++;
            }
            if (nativeSpacing && generated)
                java.util.Arrays.fill(out, first, end, new NaturalSection(end, false));
            else if (single)
                java.util.Arrays.fill(out, first, end, new NaturalSection(end, true));
            first = end;
        }
        return out;
    }

    private static int naturalLimit(List<SystemBox> systems, int first, int end, double capacity,
                                    Paper.VerticalSpacing spacing, SystemLayout hints) {
        double used = systems.get(first).upperInset(spacing, hints);
        for (int i = first; i < end; i++) {
            var system = systems.get(i);
            used += system.height();
            if (i > first) used += system.requestedGap(systems.get(i - 1), spacing, hints);
            // Avoid a turn for a sub-quarter-space layout tolerance.
            if (used + system.lowerInset(spacing) > capacity + .25 && i > first) return i;
        }
        return end;
    }

    // For a single staff, internal ink envelopes may interlock. Count actual rule
    // spans and requested system distances while retaining the independent ink-fit floor.
    private static int ruleLimit(List<SystemBox> systems, int first, int end, double capacity,
                                 Paper.VerticalSpacing spacing, SystemLayout hints) {
        var opening = systems.get(first);
        double rules = Math.max(spacing.upper(), opening.above);
        double ink = 0;
        for (int i = first; i < end; i++) {
            var row = systems.get(i);
            rules += row.height() - row.above - row.below;
            ink += row.height();
            if (i > first) {
                Double authored = row.distance(spacing, hints);
                rules += authored == null ? spacing.systemGap() : authored;
                ink += row.minimumGap;
            }
            if (i > first && (rules + Math.max(spacing.lower(), row.below) > capacity + .25
                    || ink > capacity)) return i;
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

    static List<Page> fit(Scene scene, List<SystemBox> systems, Paper paper, Numbering numbering,
                          SystemLayout hints, Fill fill, TurnWindows windows) {
        double height = paper.height();
        Paper[] sides = paper.even() == null ? new Paper[]{paper} : new Paper[]{paper, paper.side(1)};
        int n = systems.size();
        boolean automatic = systems.stream().skip(1).noneMatch(SystemBox::pageBreak);
        NaturalSection[] packingSections = !automatic && fill == Fill.SOURCE
                ? naturalSections(systems, paper.spacing().staves() != null) : new NaturalSection[n];
        int[][] next = new int[sides.length][n];
        double[][] best = new double[sides.length][n + 1];
        // A turn changes the available height on duplex paper. Keep both
        // alternatives until the complete path from the first page is known.
        for (int i = n - 1; i >= 0; i--) {
            for (int side = 0; side < sides.length; side++) {
                int other = (side + 1) % sides.length;
                double capacity = sides[side].capacity();
                best[side][i] = Double.POSITIVE_INFINITY;
                var spacing = sides[side].spacing();
                double upper = systems.get(i).upperInset(spacing, hints);
                // Keep written turns, inserting an overflow page when generated systems or an
                // ordinary single-staff continuation exceed the natural rule-to-rule distance.
                NaturalSection section = packingSections[i];
                int limit = section == null ? 0 : section.ordinary
                        ? ruleLimit(systems, i, section.end, capacity, spacing, hints)
                        : naturalLimit(systems, i, section.end, capacity, spacing, hints);
                boolean overflow = section != null && limit < section.end;
                double used = 0, minimum = 0, preferred = 0;
                for (int j = i; j < n; j++) {
                    if (overflow && j >= limit) break;
                    var box = systems.get(j);
                    if (j > i && box.pageBreak) break;
                    used += box.height();
                    if (j > i) {
                        minimum += box.minimumGap;
                        // Tall marks may interlock, but prefer some space between
                        // ink envelopes when choosing where to turn the page.
                        double gap = automatic ? box.requestedGap(systems.get(j - 1), spacing, hints)
                                : box.minimumGap;
                        preferred += Math.max(PREFERRED_GAP, gap);
                    }
                    if (used + minimum > capacity) break;
                    if (overflow && j + 1 < limit) continue;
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
                    if (Double.isFinite(cost) && cost <= best[side][i]) {
                        best[side][i] = cost;
                        next[side][i] = j + 1;
                    }
                }
            }
            if (next[0][i] == 0 && next[sides.length - 1][i] == 0) {
                double capacity = Math.max(paper.capacity(), sides[sides.length - 1].capacity());
                if (systems.get(i).height() <= capacity)
                    throw new StaffFit.NoRoom("No feasible turns for alternating page margins");
                throw new StaffFit.NoRoom("System at measure " + (systems.get(i).first + 1)
                        + " needs page height of at least " + Math.ceil(systems.get(i).height() + height - capacity));
            }
        }
        int total = 0;
        for (int i = 0; i < n; total++) {
            i = next[total % sides.length][i];
            if (i == 0) throw new StaffFit.NoRoom("No feasible turns for alternating page margins");
        }
        List<Page> pages = new ArrayList<>(total);
        double priorGap = 0;
        for (int i = 0; i < n;) {
            int side = pages.size() % sides.length;
            Paper sheet = sides[side];
            double capacity = sheet.capacity();
            int end = next[side][i];
            var rows = systems.subList(i, end);
            i = end;
            double music = rows.stream().mapToDouble(SystemBox::height).sum();
            double minimum = rows.stream().skip(1).mapToDouble(SystemBox::minimumGap).sum();
            double spare = capacity - music;
            var spacing = sheet.spacing();
            double upper = rows.get(0).preferredInset(spacing, hints);
            double lower = rows.get(rows.size() - 1).lowerInset(spacing);
            // Use the page borders to protect a requested rule-to-rule gap.
            // If even that cannot fit, preserve ink clearance and written turns.
            for (int index = 1; index < rows.size(); index++) {
                var row = rows.get(index);
                if (spacing.staves() != null || automatic && hints.at(rows.get(0).first).top() == null)
                    minimum += row.requestedGap(rows.get(index - 1), spacing, hints) - row.minimumGap;
            }
            double inset = upper + lower;
            double fraction = inset == 0 ? 0 : Math.max(0, Math.min(1, (spare - minimum) / inset));
            var gaps = ruleDistances(rows, spare - fraction * inset, spacing, hints, fill, end == n,
                    priorGap, automatic && total > 1);
            priorGap = gaps.common();
            double y = sheet.top() + upper * fraction;
            var ink = new ArrayList<Scene.Ink>();
            var anchors = new ArrayList<Scene.Anchor>();
            for (int index = 0; index < rows.size(); index++) {
                var row = rows.get(index);
                if (index > 0) y += gaps.offsets()[index - 1];
                int op = ink.size(), note = anchors.size();
                ink.addAll(scene.ink().subList(row.firstInk, row.endInk));
                anchors.addAll(scene.anchors().subList(row.firstAnchor, row.endAnchor));
                StaffShift.move(ink.subList(op, ink.size()), anchors.subList(note, anchors.size()),
                        sheet.left() - paper.left(), y - row.top);
                y += row.height();
            }
            numbering.page(ink, sheet, pages.size() + 1, total);
            pages.add(new Page(rows.get(0).first, rows.get(rows.size() - 1).end,
                    new Scene(scene.width(), height, ink, anchors)));
        }
        return List.copyOf(pages);
    }
}
