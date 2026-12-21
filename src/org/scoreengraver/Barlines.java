package org.scoreengraver;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Form.Rule;
import static org.scoreengraver.BarlineStyle.Wing;

/** Barline positions are shared by all staves, including the gaps in piano systems. */
final class Barlines {
    private final BarlineStyle strokes;
    private final Form form;
    private final boolean doubleEnd;
    private final int first;
    private final double[] positions;
    private double[] splitRepeats;
    private boolean[] frameBoundaries;
    private record TimedPosition(int bar, Score.Time time, double right) {}
    private final List<TimedPosition> timed = new java.util.ArrayList<>();
    private final java.util.BitSet physicalStaves = new java.util.BitSet();
    private final java.util.BitSet ordinaryReduced = new java.util.BitSet();

    static final double INLINE_CLEARANCE = 1.3;

    static Map<Score.Time, Double> inlineWidths(Form form, int bar) {
        var marks = form.inlineRules().get(bar);
        if (marks == null) return Map.of();
        var widths = new TreeMap<Score.Time, Double>();
        for (var mark : marks)
            widths.merge(mark.time(), inlineWidth(form.strokes(), mark), Math::max);
        return widths;
    }

    private static double inlineWidth(BarlineStyle strokes, Form.InlineRule rule) {
        if (rule.forward() && rule.backward()) return 2 * strokes.repeatSpace() - strokes.heavy();
        return rule.repeat() ? strokes.repeatSpace() : strokes.width(rule.rule());
    }

    void inlineAt(int bar, Score.Time time, double right) { timed.add(new TimedPosition(bar, time, right)); }

    Barlines(Form form, int first, int end, double start, boolean doubleEnd) {
        this.doubleEnd = doubleEnd;
        this.form = form;
        strokes = form.strokes();
        this.first = first;
        positions = new double[end - first + 1];
        java.util.Arrays.fill(positions, Double.NaN);
        positions[0] = start;
    }

    static double opening(Form form, int bar) {
        return form.forwards().contains(bar) ? form.strokes().repeatSpace() : 0;
    }

    static double closing(Form form, int boundary) {
        return switch (form.at(boundary)) {
            case SINGLE, DASHED, DOTTED, SHORT, TICK, NONE -> 0;
            case HEAVY -> form.strokes().heavy();
            case DOUBLE -> form.strokes().doubleSpace();
            case BACKWARD -> form.strokes().repeatSpace();
            case HEAVY_DOUBLE -> 2 * form.strokes().heavy() + form.strokes().endGap();
            default -> form.strokes().endWidth();
        };
    }

    // A closing repeat stays with the old music. An opening repeat
    // comes after all changes, even when the two usually share a stroke.
    double closingWidthAfterClef(int boundary) {
        return shared(form.at(boundary)) ? 0 : closing(form, boundary);
    }

    void set(int boundary, double x, Signatures.Boundary change) {
        int index = boundary - first;
        if (change != Signatures.Boundary.EMPTY) {
            if (shared(rule(index))) {
                if (forward(index)) {
                    if (splitRepeats == null) splitRepeats = new double[positions.length];
                    splitRepeats[index] = change.beforeRepeat();
                }
            } else x += forward(index) ? change.beforeRepeat() : change.before();
        }
        positions[index] = x;
    }

    void frameAt(int boundary, double opening) {
        int index = boundary - first;
        if (frameBoundaries == null) frameBoundaries = new boolean[positions.length];
        if (splitRepeats == null) splitRepeats = new double[positions.length];
        frameBoundaries[index] = true;
        splitRepeats[index] = opening - positions[index];
    }

    private boolean frameBoundary(int index) {
        return frameBoundaries != null && frameBoundaries[index];
    }

    private double openingX(int index) {
        return positions[index] + (splitRepeats == null ? 0 : splitRepeats[index]);
    }

    private Rule rule(int index) {
        if (index == 0) return Rule.NONE;
        if (doubleEnd && index == positions.length - 1) return Rule.DOUBLE;
        return form.at(first + index);
    }

    private Rule local(int index, int staff) {
        Rule common = rule(index);
        var marks = form.staffRules().get(first + index);
        return index == 0 || marks == null ? common : marks.getOrDefault(staff, common);
    }

    // The outer edges of unequal rules align. A plain single stroke
    // normally straddles the grid but a compound rule ends there.
    private double axis(int index, Rule mark) {
        return positions[index] - (mark.light() && !rule(index).light() ? strokes.light() / 2 : 0);
    }

    void direction(Expressions marks, Score.Direction d, double at, double measureStart,
                   int bar, int staff, Score score, double factor) {
        direction(marks, d, at, measureStart, bar, staff, score, factor, Double.NaN);
    }

    void direction(Expressions marks, Score.Direction d, double at, double measureStart,
                   int bar, int staff, Score score, double factor, double labelX) {
        if (d.mark() != Score.Mark.DYNAMIC) {
            if (Fermata.isHold(d.mark()) && d.eventIndex() < 0) {
                Double middle = inlineCenter(bar, staff, d.time());
                if (middle != null) at = middle / factor;
            }
            if (d.mark() == Score.Mark.REHEARSAL && d.time().equals(Score.Time.ZERO)) {
                if (forward(bar - first)) at = center(bar, true, staff) / factor + Expressions.REHEARSAL_NOTE_OFFSET;
                else if (d.placement().minimumDistance() != null)
                    at = measureStart / factor + Expressions.REHEARSAL_NOTE_OFFSET;
            }
            if (d.tremoloBar() != null) d = d.withTremoloBar(d.tremoloBar().staffCoordinates(factor));
            marks.addAtMeasure(d, at, measureStart / factor, Double.isFinite(labelX) ? labelX : at);
            return;
        }
        double start = dynamicStart(bar, staff, d.below(), score);
        // A wedge arriving at a joined downbeat must finish before the rule,
        // even if the requested dynamic gap would carry it into the next bar.
        double limit = Double.POSITIVE_INFINITY;
        if (Double.isFinite(start) && d.time().equals(Score.Time.ZERO)) {
            int i = bar - first;
            Rule mark = local(i, d.below() ? staff : staff - 1);
            double reach = mark.light() ? strokes.light() / 2 : strokes.width(mark);
            limit = (axis(i, mark) - reach) / factor - .2;
        }
        marks.add(d, at, start / factor + .35, limit);
    }

    private Double inlineCenter(int bar, int staff, Score.Time time) {
        for (var position : timed) {
            if (position.bar() != bar || !position.time().equals(time)) continue;
            for (var mark : form.inlineRules().get(bar))
                if (mark.staff() == staff && mark.time().equals(time))
                    return position.right() - inlineWidth(strokes, mark) / 2;
        }
        return null;
    }

    private double dynamicStart(int bar, int staff, boolean below, Score score) {
        int join = below ? staff : staff - 1;
        if (bar == first || !forward(bar - first) && hidden(score, join, bar - 1)
                || (!score.joinedBarlines().contains(join) && !score.mensurstriche().contains(join)))
            return Double.NEGATIVE_INFINITY;
        int index = bar - first;
        if (!forward(index) && frameBoundary(index)) return Double.NEGATIVE_INFINITY;
        if (forward(index)) {
            double start = openingX(index);
            boolean combined = shared(rule(index)) && start == positions[index];
            return start + strokes.endWidth() - (combined ? strokes.heavy() : 0);
        }
        Rule mark = local(index, join);
        return switch (mark) {
            case NONE, SHORT, TICK -> Double.NEGATIVE_INFINITY;
            case SINGLE, DASHED, DOTTED -> axis(index, mark) + strokes.light() / 2;
            default -> positions[index];
        };
    }

    /** Centre over the rule itself, excluding repeat dots. */
    double center(int boundary, boolean opening, int staff) {
        int index = boundary - first;
        Rule rule = local(index, staff);
        double x = axis(index, rule);
        if (opening && frameBoundary(index) && !forward(index)) return openingX(index);
        if (forward(index)) {
            double start = openingX(index);
            if (shared(rule) && start == x) return x - strokes.heavy() / 2;
            if (opening || !shared(rule)) return start + strokes.endWidth() / 2;
        }
        return rule.light() ? x : x - strokes.width(rule) / 2;
    }

    private boolean forward(int index) {
        return index + 1 < positions.length && form.forwards().contains(first + index);
    }

    private static boolean shared(Rule rule) { return rule == Rule.BACKWARD || rule == Rule.FINAL; }

    private static boolean connected(java.util.Set<Integer> joins, int above, int below) {
        if (above < 0) return false;
        for (int staff = above; staff < below; staff++)
            if (!joins.contains(staff)) return false;
        return true;
    }

    void draw(List<Ink> ink, double[] tops, Score score,
              java.util.BitSet occupied, StaffSections sections) {
        for (int staff = occupied.nextSetBit(0); staff >= 0; staff = occupied.nextSetBit(staff + 1)) {
            boolean timedSize = score.systemLayout().timedStaffSize().hasStaff(staff);
            boolean reduced = !timedSize && score.staves().get(staff).subList(first, first + positions.length - 1).stream()
                    .anyMatch(bar -> !bar.tab() && (bar.lines() != 5
                            || bar.lineProfiles().values().stream().anyMatch(profile -> profile.lines() != 5)));
            physicalStaves.set(staff, timedSize || reduced);
            ordinaryReduced.set(staff, reduced);
        }
        for (int i = 0; i < positions.length; i++) {
            double boundary = positions[i];
            if (Double.isNaN(boundary)) continue; // Inside a multi-measure rest.
            boolean forward = forward(i);
            Rule common = rule(i);
            var local = i == 0 ? null : form.staffRules().get(first + i);
            Wing openingTip = forward ? strokes.wing(first + i, true) : Wing.NONE;
            Wing closingTip = common == Rule.BACKWARD ? strokes.wing(first + i, false) : Wing.NONE;
            int previous = -1;
            for (int staff = occupied.nextSetBit(0); staff >= 0; staff = occupied.nextSetBit(staff + 1)) {
                if (!sections.boundary(staff, first + i)) {
                    previous = -1; // A cutaway still occupies a slot in the system.
                    continue;
                }
                Rule rule = local == null ? common : local.getOrDefault(staff, common);
                double x = local == null ? boundary : axis(i, rule);
                double origin = tops[staff];
                double top = boundaryTop(score, sections, staff, first + i, origin);
                double bottom = origin + boundaryHeight(score, sections, staff, first + i);
                boolean localSize = physicalStaves.get(staff);
                int writtenBoundary = first + i;
                StaffBoundaryProfile.Edge closingEdge = localSize
                        ? boundaryEdge(score, sections, staff, writtenBoundary, false) : null;
                StaffBoundaryProfile.Edge openingEdge = localSize
                        ? boundaryEdge(score, sections, staff, writtenBoundary, true) : null;
                int above = previous;
                previous = staff;
                // Keep explicit closing rules and repeat signs on the staves.
                var between = score.mensurstriche();
                if (!forward && rule.light() && rule != Rule.SHORT && rule != Rule.TICK && !between.isEmpty()) {
                    if (connected(between, above, staff)) lightRule(ink, rule, x, tops[above] + boundaryHeight(score, sections, above, first + i), top);
                    // Preserve a continuous rule within an adjacent multi-staff part.
                    if ((between.contains(staff - 1) || between.contains(staff))
                            && !score.joinedBarlines().contains(staff - 1)
                            && !score.joinedBarlines().contains(staff)) continue;
                }
                double start = connected(score.joinedBarlines(), above, staff)
                        ? tops[above] + boundaryHeight(score, sections, above, first + i) : top;
                boolean hidden = hidden(score, staff, boundaryMeasure(score, sections, staff, first + i));
                double center = (top + bottom) / 2;
                boolean extendsToNext = false;
                if (local != null) {
                    // With mixed rules the upper staff draws its own join down
                    // to the next staff instead of borrowing the lower stroke.
                    int below = occupied.nextSetBit(staff + 1);
                    start = top;
                    if (below >= 0 && sections.boundary(below, first + i)
                            && connected(score.joinedBarlines(), staff, below)
                            && rule != Rule.TICK && rule != Rule.SHORT) {
                        bottom = boundaryTop(score, sections, below, first + i, tops[below]);
                        extendsToNext = true;
                    }
                }
                double offset = 0;
                if (forward || rule == Rule.BACKWARD) {
                    // An even-line staff has a space at its center. Skip the
                    // two bordering rules so neither dot lands on a line.
                    var bar = boundaryBar(score, sections, staff, first + i);
                    double distance = bar.ruleSpacing() * score.systemLayout().staffSize(staff, first);
                    offset = bar.linesAt(boundaryTime(score, sections, staff, first + i)) % 2 == 0 ? distance : distance / 2;
                    if (localSize) {
                        center = closingEdge.repeatCenter(origin);
                        offset = closingEdge.repeatOffset();
                    }
                }
                boolean lastTip = false;
                if (openingTip != Wing.NONE || closingTip != Wing.NONE) {
                    int below = occupied.nextSetBit(staff + 1);
                    lastTip = below < 0 || !sections.boundary(below, first + i)
                            || !connected(score.joinedBarlines(), staff, below);
                }
                if (forward) {
                    double opening = openingX(i);
                    boolean combined = shared(rule) && opening == x;
                    double axis = combined ? x - strokes.heavy() / 2 : opening + strokes.heavy() / 2;
                    // The opening repeat survives even when its closing partner is suppressed.
                    double openingTop = localSize ? origin + openingEdge.barlineTop(ordinaryReduced.get(staff)) : top;
                    double openingBottom = localSize && !extendsToNext ? origin + openingEdge.barlineBottom(ordinaryReduced.get(staff)) : bottom;
                    double openingStart = start;
                    if (localSize) {
                        if (start == top) openingStart = openingTop;
                        else if (above >= 0 && sections.prints(above, writtenBoundary, Score.Time.ZERO))
                            openingStart = tops[above] + (physicalStaves.get(above)
                                    ? boundaryEdge(score, sections, above, writtenBoundary, true).barlineBottom(ordinaryReduced.get(above))
                                    : boundaryHeight(score, sections, above, writtenBoundary));
                    }
                    if (!combined) stroke(ink, axis, openingStart, openingBottom, strokes.heavy());
                    else if (hidden) stroke(ink, axis, openingTop, openingBottom, strokes.heavy());
                    stroke(ink, axis + (strokes.endWidth() + strokes.endGap()) / 2, openingStart, openingBottom, strokes.light());
                    double openingCenter = localSize ? openingEdge.repeatCenter(origin) : center;
                    double openingOffset = localSize ? openingEdge.repeatOffset() : offset;
                    dots(ink, axis - strokes.heavy() / 2 + strokes.dotOffset(), openingCenter, openingOffset);
                    if (openingTip != Wing.NONE)
                        tips(ink, openingTip, axis, true, openingTop, openingBottom, openingStart == openingTop, lastTip);
                    if (!shared(rule) && !frameBoundary(i)) continue;
                    if (localSize && !combined && !extendsToNext) {
                        double closingTop = origin + closingEdge.barlineTop(ordinaryReduced.get(staff));
                        if (start == top) start = closingTop;
                        top = closingTop;
                        bottom = origin + closingEdge.barlineBottom(ordinaryReduced.get(staff));
                    }
                }
                // The upper staff owns the join down to this staff's top line.
                if (above >= 0 && hidden(score, above, boundaryMeasure(score, sections, above, first + i)))
                    start = top;
                if (hidden) {
                    if (start == top) continue;
                    bottom = top;
                }
                if (!(hidden && (rule == Rule.SHORT || rule == Rule.TICK)))
                    paintRule(ink, rule, x, start, localSize && rule == Rule.TICK ? origin + closingEdge.top() : top, bottom,
                            localSize ? closingEdge.unit() : score.systemLayout().staffSize(staff, first));
                if (rule == Rule.BACKWARD) {
                    if (!hidden) dots(ink, x - strokes.dotOffset(), center, offset);
                    if (closingTip != Wing.NONE)
                        tips(ink, closingTip, x - strokes.heavy() / 2, false, top, bottom, start == top, lastTip || hidden);
                }
            }
        }
        drawInline(ink, tops, score, occupied, sections);
    }

    private boolean hidden(Score score, int staff, int bar) {
        return !score.systemLayout().barlinesVisible(staff, bar, !form.hiddenBarlines().contains(staff));
    }

    private static int boundaryMeasure(Score score, StaffSections sections, int staff, int boundary) {
        int bar = sections.printsBeforeEnd(staff, boundary - 1) ? boundary - 1 : boundary;
        return Math.min(bar, score.staves().get(staff).size() - 1);
    }

    private static Score.Bar boundaryBar(Score score, StaffSections sections, int staff, int boundary) {
        return score.staves().get(staff).get(boundaryMeasure(score, sections, staff, boundary));
    }

    private static Score.Time boundaryTime(Score score, StaffSections sections, int staff, int boundary) {
        int measure = boundaryMeasure(score, sections, staff, boundary);
        Score.Bar bar = score.staves().get(staff).get(measure);
        return measure < boundary && bar.hasLineProfiles() ? bar.priorTime(score.measureDuration(measure)) : Score.Time.ZERO;
    }

    private static StaffBoundaryProfile.Edge boundaryEdge(Score score, StaffSections sections, int staff,
                                                          int boundary, boolean opening) {
        boolean outgoing = sections.printsBeforeEnd(staff, boundary - 1);
        boolean incoming = sections.prints(staff, boundary, Score.Time.ZERO);
        if (outgoing && (!opening || !incoming)) {
            int measure = boundary - 1;
            return StaffBoundaryProfile.before(score, staff, measure, score.measureDuration(measure));
        }
        int measure = Math.min(boundary, score.staves().get(staff).size() - 1);
        return StaffBoundaryProfile.at(score, staff, measure, Score.Time.ZERO);
    }

    private double boundaryTop(Score score, StaffSections sections, int staff, int boundary, double origin) {
        if (!physicalStaves.get(staff)) return origin;
        var closing = boundaryEdge(score, sections, staff, boundary, false);
        if (frameBoundary(boundary - first)) return origin + closing.barlineTop(ordinaryReduced.get(staff));
        return origin + Math.min(closing.barlineTop(ordinaryReduced.get(staff)), boundaryEdge(score, sections, staff, boundary, true).barlineTop(ordinaryReduced.get(staff)));
    }

    private double boundaryHeight(Score score, StaffSections sections, int staff, int boundary) {
        if (physicalStaves.get(staff)) {
            var closing = boundaryEdge(score, sections, staff, boundary, false);
            if (frameBoundary(boundary - first)) return closing.barlineBottom(ordinaryReduced.get(staff));
            var opening = boundaryEdge(score, sections, staff, boundary, true);
            return Math.max(closing.barlineBottom(ordinaryReduced.get(staff)), opening.barlineBottom(ordinaryReduced.get(staff)));
        }
        return boundaryBar(score, sections, staff, boundary).heightAt(boundaryTime(score, sections, staff, boundary))
                * score.systemLayout().staffSize(staff, first);
    }

    private void paintRule(List<Ink> ink, Rule rule, double x, double start, double top, double bottom, double unit) {
        switch (rule) {
            case SINGLE, DASHED, DOTTED -> lightRule(ink, rule, x, start, bottom);
            case SHORT, TICK -> {
                if (rule == Rule.TICK) stroke(ink, x, top - unit / 2, top + unit / 2, strokes.light());
                else {
                    double span = Math.min(unit, (bottom - top) / 4);
                    stroke(ink, x, top + span, bottom - span, strokes.light());
                }
            }
            case HEAVY -> stroke(ink, x - strokes.heavy() / 2, start, bottom, strokes.heavy());
            case DOUBLE -> {
                double axis = x - strokes.paired() / 2;
                stroke(ink, axis, start, bottom, strokes.paired());
                stroke(ink, axis - strokes.doubleSpace(), start, bottom, strokes.paired());
            }
            case BACKWARD, FINAL, REVERSE, HEAVY_DOUBLE -> {
                double left = rule == Rule.REVERSE || rule == Rule.HEAVY_DOUBLE ? strokes.heavy() : strokes.light();
                double right = rule == Rule.REVERSE ? strokes.light() : strokes.heavy();
                stroke(ink, x - right / 2, start, bottom, right);
                stroke(ink, x - right - strokes.endGap() - left / 2, start, bottom, left);
            }
            case NONE -> { }
        }
    }

    private void drawInline(List<Ink> ink, double[] tops, Score score,
                            java.util.BitSet occupied, StaffSections sections) {
        for (var position : timed) {
            var authored = form.inlineRules().get(position.bar);
            var rules = new java.util.TreeMap<Integer, Form.InlineRule>();
            for (var mark : authored) if (mark.time().equals(position.time)) rules.put(mark.staff(), mark);
            for (var entry : rules.entrySet()) {
                int staff = entry.getKey();
                if (!occupied.get(staff) || !sections.prints(staff, position.bar, position.time) || hidden(score, staff, position.bar))
                    continue;
                var mark = entry.getValue();
                Rule rule = mark.rule();
                var staffBar = score.staves().get(staff).get(position.bar);
                double height = staffBar.heightAt(position.time);
                boolean priorVisible = !sections.timed(staff)
                        || score.systemLayout().displayBeforeEnd(staff, position.bar, position.time) == SystemLayout.StaffDisplay.SHOW;
                if (staffBar.lineProfiles().containsKey(position.time) && priorVisible)
                    height = Math.max(height, staffBar.heightAt(staffBar.priorTime(position.time)));
                double unit = score.systemLayout().staffSize(staff, position.bar);
                double physicalHeight = height * unit;
                StaffBoundaryProfile.Edge openingEdge = null, closingEdge = null;
                if (physicalStaves.get(staff)) {
                    openingEdge = StaffBoundaryProfile.at(score, staff, position.bar, position.time);
                    closingEdge = priorVisible ? StaffBoundaryProfile.before(score, staff, position.bar, position.time) : openingEdge;
                    unit = openingEdge.unit();
                    physicalHeight = Math.max(openingEdge.barlineBottom(ordinaryReduced.get(staff)), closingEdge.barlineBottom(ordinaryReduced.get(staff)));
                }
                double origin = tops[staff];
                double top = openingEdge == null ? origin : origin + Math.min(openingEdge.barlineTop(ordinaryReduced.get(staff)), closingEdge.barlineTop(ordinaryReduced.get(staff)));
                double bottom = origin + physicalHeight;
                double center = (top + bottom) / 2;
                int below = occupied.nextSetBit(staff + 1);
                if (below >= 0 && mark.sameRule(rules.get(below)) && sections.prints(below, position.bar, position.time)
                        && !hidden(score, below, position.bar) && connected(score.joinedBarlines(), staff, below)
                        && rule != Rule.SHORT && rule != Rule.TICK) {
                    bottom = tops[below];
                    if (physicalStaves.get(below))
                        bottom += StaffBoundaryProfile.at(score, below, position.bar, position.time).barlineTop(ordinaryReduced.get(below));
                }
                if (!mark.repeat()) {
                    double x = position.right - (rule.light() ? strokes.light() / 2 : 0);
                    paintRule(ink, rule, x, top, openingEdge != null && rule == Rule.TICK
                            ? origin + openingEdge.top() : top, bottom, unit);
                } else {
                    var bar = score.staves().get(staff).get(position.bar);
                    double distance = bar.ruleSpacing() * unit;
                    double offset = bar.linesAt(position.time) % 2 == 0 ? distance : distance / 2;
                    double right = position.right;
                    double axis = mark.forward() ? right - strokes.repeatSpace() + strokes.heavy() / 2
                            : right - strokes.heavy() / 2;
                    if (mark.backward()) {
                        double closing = axis + strokes.heavy() / 2;
                        paintRule(ink, Rule.BACKWARD, closing, top, top, bottom, unit);
                        double closingCenter = closingEdge == null ? center : closingEdge.repeatCenter(origin);
                        double closingOffset = closingEdge == null ? offset : closingEdge.repeatOffset();
                        dots(ink, closing - strokes.dotOffset(), closingCenter, closingOffset);
                    }
                    if (mark.forward()) {
                        if (!mark.backward()) stroke(ink, axis, top, bottom, strokes.heavy());
                        stroke(ink, axis + (strokes.endWidth() + strokes.endGap()) / 2, top, bottom, strokes.light());
                        double openingCenter = openingEdge == null ? center : openingEdge.repeatCenter(origin);
                        double openingOffset = openingEdge == null ? offset : openingEdge.repeatOffset();
                        dots(ink, axis - strokes.heavy() / 2 + strokes.dotOffset(), openingCenter, openingOffset);
                    }
                }
            }
        }
    }

    // Joined staves share one pair of wings. A shared barline can carry a
    // different closing wing on its left and opening wing on its right.
    private void tips(List<Ink> ink, Wing wing, double axis, boolean forward, double top, double bottom,
                      boolean upper, boolean lower) {
        int side = forward ? 1 : -1;
        boolean straight = wing == Wing.STRAIGHT || wing == Wing.DOUBLE_STRAIGHT;
        boolean pair = wing == Wing.DOUBLE_CURVED || wing == Wing.DOUBLE_STRAIGHT;
        int code = forward ? 0xe003 : 0xe005;
        for (int i = 0; i < (pair ? 2 : 1); i++) {
            double x = axis + i * side * (strokes.endWidth() + strokes.endGap()) / 2;
            if (straight) {
                double end = x + side * 1.4;
                if (upper) ink.add(new Line(x, top, end, top - 1.05, .2));
                if (lower) ink.add(new Line(x, bottom, end, bottom + 1.05, .2));
            } else {
                double width = i == 0 ? strokes.heavy() : strokes.light();
                double scale = pair ? .68 : 1.05;
                x += forward ? -width / 2 : width / 2 - 1.876 * scale;
                if (upper) ink.add(new Glyph(code, x, top, scale, false, .95));
                if (lower) ink.add(new Glyph(code + 1, x, bottom, scale, false, .95));
            }
        }
    }

    private void lightRule(List<Ink> ink, Rule rule, double x, double top, double bottom) {
        double width = strokes.light();
        StrokePattern pattern = switch (rule) {
            case DASHED -> new StrokePattern(4 * width, 2 * width, StrokePattern.Cap.BUTT);
            case DOTTED -> new StrokePattern(width, 2 * width, StrokePattern.Cap.BUTT);
            default -> StrokePattern.SOLID;
        };
        ink.add(new Line(x, top, x, bottom, width, false, pattern));
    }

    private static void dots(List<Ink> ink, double x, double center, double offset) {
        ink.add(new Glyph(0xe044, x - .2, center - offset, 1));
        ink.add(new Glyph(0xe044, x - .2, center + offset, 1));
    }

    private static void stroke(List<Ink> ink, double x, double top, double bottom, double width) {
        ink.add(new Line(x, top, x, bottom, width));
    }

    double endings(List<Ink> ink, Skyline skyline, double upperEdge) { return endings(ink, skyline, upperEdge, 0, 0, 0); }

    double endings(List<Ink> ink, Skyline skyline, double upperEdge, int staff, int leading, int visibleTop) {
        return endings(ink, skyline, upperEdge, staff, leading, visibleTop, null);
    }

    double endings(List<Ink> ink, Skyline skyline, double upperEdge, int staff, int leading, int visibleTop,
                   StaffSections sections) {
        if (form.endings().isEmpty()) return upperEdge;
        int end = first + positions.length - 1;
        List<Form.Ending> spans = new java.util.ArrayList<>();
        for (var span : form.endings()) {
            if (span.first() >= end || span.end() <= first) continue;
            int top = visibleTop;
            if (sections != null && sections.hasTimed()) {
                int bar = Math.max(first, span.first());
                int candidate = sections.topAt(bar, Score.Time.ZERO);
                if (candidate < 0) candidate = sections.topAt(bar);
                if (candidate >= 0) top = candidate;
            }
            if (!span.route().prints(staff, leading, top)) continue;
            if (spans.stream().noneMatch(span::sameSpan)) spans.add(span);
        }
        // Adjacent brackets share a level. Reserve room over just the music
        // underneath them, independent of a high mark elsewhere on the system.
        double y = Double.POSITIVE_INFINITY, above = 0;
        for (var span : spans) {
            var style = span.style();
            double left = openingX(Math.max(first, span.first()) - first);
            double right = positions[Math.min(end, span.end()) - first];
            double depth = Math.max(style.startHook(), Math.max(style.textY(), span.closed() ? style.endHook() : 0));
            double hookTop = Math.max(-style.startHook(), span.closed() ? -style.endHook() : 0);
            above = Math.max(above, Math.max(Math.max(0, hookTop) + style.width() / 2, 1.8 - style.textY()));
            y = Math.min(y, skyline.upper(left, right) - Math.max(0, depth) - .35);
        }
        if (above == 0) return upperEdge;
        for (var span : spans) {
            var style = span.style();
            int from = Math.max(first, span.first()) - first;
            int to = Math.min(end, span.end()) - first;
            double half = style.width() / 2;
            double left = openingX(from);
            if (from == 0) left += half;
            else left += (rule(from).light() ? strokes.light() / 2 : 0) - half;
            double right = positions[to];
            if (rule(to).light()) right -= strokes.light() / 2 - half;
            else if (rule(to) == Rule.BACKWARD) right -= strokes.endWidth() - half;
            else right -= half;
            ink.add(new Line(left, y, right, y, style.width(), false, style.stroke().fitted(right - left)));
            if (span.first() >= first) {
                hook(ink, left, y, style.startHook(), style);
                ink.add(new Label(Score.Mark.ENDING, span.label(), left + style.textX(), y + style.textY()));
            }
            if (span.closed() && span.end() <= end) hook(ink, right, y, style.endHook(), style);
            skyline.include(left, right, y - above, y);
        }
        return Math.min(upperEdge, y - above);
    }

    private static void hook(List<Ink> ink, double x, double y, double length, EndingStyle style) {
        if (length != 0)
            ink.add(new Line(x, y, x, y + length, style.width(), false, style.stroke().fitted(Math.abs(length))));
    }
}
