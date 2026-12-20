package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Form.Rule;

/** Barline positions are shared by all staves, including the gaps in piano systems. */
final class Barlines {
    private final BarlineStyle strokes;
    private final Form form;
    private final boolean doubleEnd;
    private final int first;
    private final double[] positions;
    private double[] splitRepeats;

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
            case SINGLE, NONE -> 0;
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

    private double openingX(int index) {
        return positions[index] + (splitRepeats == null ? 0 : splitRepeats[index]);
    }

    private Rule rule(int index) {
        if (index == 0) return Rule.NONE;
        if (doubleEnd && index == positions.length - 1) return Rule.DOUBLE;
        return form.at(first + index);
    }

    void direction(Expressions marks, Score.Direction d, double at, int bar, int staff, Score score, double factor) {
        if (d.mark() != Score.Mark.DYNAMIC) {
            marks.add(d, at);
            return;
        }
        double start = dynamicStart(bar, staff, d.below(), score);
        // A wedge arriving at a joined downbeat must finish before the rule,
        // even if the requested dynamic gap would carry it into the next bar.
        double limit = Double.POSITIVE_INFINITY;
        if (Double.isFinite(start) && d.time().equals(Score.Time.ZERO)) {
            int i = bar - first;
            double reach = switch (rule(i)) {
                case SINGLE -> strokes.light() / 2;
                case HEAVY -> strokes.heavy();
                case HEAVY_DOUBLE -> 2 * strokes.heavy() + strokes.endGap();
                case DOUBLE -> 2 * strokes.paired() + strokes.pairGap();
                case BACKWARD, FINAL, REVERSE -> strokes.endWidth();
                case NONE -> 0;
            };
            limit = (positions[i] - reach) / factor - .2;
        }
        marks.add(d, at, start / factor + .35, limit);
    }

    private double dynamicStart(int bar, int staff, boolean below, Score score) {
        int join = below ? staff : staff - 1;
        if (bar == first || !forward(bar - first) && form.hiddenBarlines().contains(join)
                || (!score.joinedBarlines().contains(join) && !score.mensurstriche().contains(join)))
            return Double.NEGATIVE_INFINITY;
        int index = bar - first;
        if (forward(index)) {
            double start = openingX(index);
            boolean combined = shared(rule(index)) && start == positions[index];
            return start + strokes.endWidth() - (combined ? strokes.heavy() : 0);
        }
        return switch (rule(index)) {
            case NONE -> Double.NEGATIVE_INFINITY;
            case SINGLE -> positions[index] + strokes.light() / 2;
            default -> positions[index];
        };
    }

    /** Centre over the rule itself, excluding repeat dots. */
    double center(int boundary, boolean opening) {
        int index = boundary - first;
        double x = positions[index];
        Rule rule = rule(index);
        if (forward(index)) {
            double start = openingX(index);
            if (shared(rule) && start == x) return x - strokes.heavy() / 2;
            if (opening || !shared(rule)) return start + strokes.endWidth() / 2;
        }
        return x - switch (rule) {
            case SINGLE, NONE -> 0;
            case HEAVY -> strokes.heavy() / 2;
            case DOUBLE -> strokes.paired() + strokes.pairGap() / 2;
            case HEAVY_DOUBLE -> strokes.heavy() + strokes.endGap() / 2;
            default -> strokes.endWidth() / 2;
        };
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

    void draw(List<Ink> ink, double[] tops, double[] bottoms, Score score,
              java.util.BitSet occupied, StaffSections sections) {
        for (int i = 0; i < positions.length; i++) {
            double x = positions[i];
            if (Double.isNaN(x)) continue; // Inside a multi-measure rest.
            boolean forward = forward(i);
            Rule rule = rule(i);
            int previous = -1;
            for (int staff = occupied.nextSetBit(0); staff >= 0; staff = occupied.nextSetBit(staff + 1)) {
                if (!sections.boundary(staff, first + i)) {
                    previous = -1; // A cutaway still occupies a slot in the system.
                    continue;
                }
                double top = tops[staff], bottom = bottoms[staff];
                int above = previous;
                previous = staff;
                // Keep explicit closing rules and repeat signs on the staves.
                var between = score.mensurstriche();
                if (!forward && rule == Rule.SINGLE && !between.isEmpty()) {
                    if (connected(between, above, staff)) stroke(ink, x, bottoms[above], top, strokes.light());
                    // Preserve a continuous rule within an adjacent multi-staff part.
                    if ((between.contains(staff - 1) || between.contains(staff))
                            && !score.joinedBarlines().contains(staff - 1)
                            && !score.joinedBarlines().contains(staff)) continue;
                }
                double start = connected(score.joinedBarlines(), above, staff) ? bottoms[above] : top;
                boolean hidden = form.hiddenBarlines().contains(staff);
                double center = (top + bottom) / 2;
                if (forward) {
                    double opening = openingX(i);
                    boolean combined = shared(rule) && opening == x;
                    double axis = combined ? x - strokes.heavy() / 2 : opening + strokes.heavy() / 2;
                    // The opening repeat survives even when its closing partner is suppressed.
                    if (!combined) stroke(ink, axis, start, bottom, strokes.heavy());
                    else if (hidden) stroke(ink, axis, top, bottom, strokes.heavy());
                    stroke(ink, axis + (strokes.endWidth() + strokes.endGap()) / 2, start, bottom, strokes.light());
                    dots(ink, axis - strokes.heavy() / 2 + strokes.dotOffset(), center);
                    if (!shared(rule)) continue;
                }
                // The upper staff owns the join down to this staff's top line.
                if (above >= 0 && form.hiddenBarlines().contains(above)) start = top;
                if (hidden) {
                    if (start == top) continue;
                    bottom = top;
                }
                switch (rule) {
                    case SINGLE -> stroke(ink, x, start, bottom, strokes.light());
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
                        if (!hidden && rule == Rule.BACKWARD) dots(ink, x - strokes.dotOffset(), center);
                    }
                    case NONE -> { }
                }
            }
        }
    }

    private static void dots(List<Ink> ink, double x, double center) {
        ink.add(new Glyph(0xe044, x - .2, center - .5, 1));
        ink.add(new Glyph(0xe044, x - .2, center + .5, 1));
    }

    private static void stroke(List<Ink> ink, double x, double top, double bottom, double width) {
        ink.add(new Line(x, top, x, bottom, width));
    }

    double endings(List<Ink> ink, double upperEdge) {
        int end = first + positions.length - 1;
        double y = upperEdge - 3.4;
        boolean drawn = false;
        for (var span : form.endings()) {
            if (span.first() >= end || span.end() <= first) continue;
            double left = openingX(Math.max(first, span.first()) - first) + .12;
            double right = positions[Math.min(end, span.end()) - first] - .24;
            ink.add(new Line(left, y, right, y, .13));
            if (span.first() >= first) {
                stroke(ink, left, y, y + 2, .13);
                ink.add(new Label(Score.Mark.ENDING, span.label(), left + .55, y + 1.87));
            }
            if (span.closed() && span.end() <= end) stroke(ink, right, y, y + 2, .13);
            drawn = true;
        }
        return drawn ? y - .1 : upperEdge;
    }
}
