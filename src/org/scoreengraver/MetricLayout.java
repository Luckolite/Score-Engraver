package org.scoreengraver;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Expressions.Range;

/** A small, staffless rhythm on a shared baseline. All dimensions are in staff spaces. */
final class MetricLayout {
    private static final double STEM = .94;
    private final List<Ink> parts = new ArrayList<>();
    private double x, ascent = 2.4, descent = .6;

    static void place(MetricModulation metric, double at, boolean below, List<Ink> ink, List<Range> ranges,
                      double left, double right, double top, double height) {
        var layout = new MetricLayout();
        layout.compose(metric);
        double available = Math.max(1, right - left + 1);
        if (layout.x > available) layout = wrap(metric, available);
        double x = Math.max(left - 1, Math.min(at - .5, right - layout.x));
        double edge = Expressions.edge(ranges, x, x + layout.x, below, top, height);
        double y = below ? edge + layout.ascent + .5 : edge - layout.descent - .5;
        ink.add(new Modulation(x, y, layout.parts));
        ranges.add(new Range(x - .25, x + layout.x + .25, y - layout.ascent, y + layout.descent));
    }

    private void compose(MetricModulation m) {
        boolean relation = !m.right().notes().isEmpty() || !m.rate().isEmpty();
        phrase(m, m.left(), true, false, !relation);
        if (relation) phrase(m, m.right(), false, true, true);
    }

    private void phrase(MetricModulation m, MetricModulation.Group notes,
                        boolean opening, boolean equals, boolean closing) {
        if (opening && m.arrows()) arrow();
        if (opening && m.parentheses()) text("(");
        if (equals) text("=");
        if (equals && !m.rate().isEmpty()) text(Metronome.displayRate(m.rate()));
        else group(notes);
        if (closing && m.parentheses()) text(")");
        if (closing && m.arrows()) arrow();
    }

    private static MetricLayout wrap(MetricModulation m, double available) {
        List<MetricLayout> rows = new ArrayList<>();
        boolean relation = !m.right().notes().isEmpty() || !m.rate().isEmpty();
        rows.addAll(lines(m, m.left(), true, !relation, available));
        if (relation) rows.addAll(lines(m, m.right(), false, true, available));

        var block = new MetricLayout();
        block.ascent = rows.get(0).ascent;
        double baseline = 0;
        for (var row : rows) {
            if (row != rows.get(0)) baseline = block.descent + .55 + row.ascent;
            block.append(row, 0, baseline);
            block.descent = baseline + row.descent;
        }
        // Only an indivisible phrase can still overflow. Scale all rows
        // together so the two sides of the equation retain the same size.
        if (block.x > available) {
            double factor = available / block.x;
            var scaled = new Scaled(0, 0, factor, block.parts);
            block.parts.clear();
            block.parts.add(scaled);
            block.x = available;
            block.ascent *= factor;
            block.descent *= factor;
        }
        return block;
    }

    private static List<MetricLayout> lines(MetricModulation m, MetricModulation.Group side,
                                            boolean opening, boolean closing, double available) {
        var whole = new MetricLayout();
        whole.phrase(m, side, opening, !opening, closing);
        if (whole.x <= available || side.notes().size() < 2 || !opening && !m.rate().isEmpty())
            return List.of(whole);

        var phrases = side.phrases();
        if (phrases.size() == 1) return List.of(whole);
        List<MetricLayout> lines = new ArrayList<>();
        MetricLayout line = null;
        for (int i = 0; i < phrases.size(); i++) {
            var part = new MetricLayout();
            part.phrase(m, phrases.get(i), opening && i == 0, !opening && i == 0,
                    closing && i == phrases.size() - 1);
            if (line == null || line.x + .7 + part.x > available) {
                line = part;
                lines.add(line);
            } else {
                line.append(part, line.x + .7, 0);
                line.ascent = Math.max(line.ascent, part.ascent);
                line.descent = Math.max(line.descent, part.descent);
            }
        }
        return lines;
    }

    private void append(MetricLayout part, double dx, double dy) {
        for (Ink item : part.parts) parts.add(StaffShift.shift(item, dx, dy));
        x = Math.max(x, dx + part.x);
    }

    private void text(String value) {
        parts.add(new Label(Mark.TEMPO, value, x, -.1));
        x += 1.95 * TextMetrics.ems(value) + .35;
    }

    private void arrow() {
        parts.add(new Line(x, -.85, x + 2.2, -.85, .13));
        for (int side : new int[]{-1, 1})
            parts.add(new Line(x + 1.65, -.85 + side * .4, x + 2.2, -.85, .13));
        x += 2.65;
    }

    private void group(MetricModulation.Group group) {
        var notes = group.notes();
        double[] positions = new double[notes.size()];
        int depth = 0;
        for (var n : notes) depth = Math.max(depth, n.beams().size());
        double beamTop = -2.05 - Math.max(0, depth - 2) * .48;
        double high = beamTop;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            boolean joined = !n.beam(0).isEmpty();
            String unit = Metronome.unit(n.unit());
            if (!Metronome.contains(unit)) {
                positions[i] = x;
                text(unit + ".".repeat(n.dots()));
                continue;
            }
            int glyph = joined ? 0xeca5 : unit.charAt(0);
            positions[i] = x;
            parts.add(new Glyph(glyph, x, 0, Metronome.SIZE / 4.0));
            if (joined) {
                if (beamTop < -2.05) parts.add(new Line(x + STEM, -2, x + STEM, beamTop, .1));
                beams(n, i, positions, beamTop);
            } else high = Math.min(high, -Metronome.ascent(Character.toString(glyph)));
            double width = glyph == 0xeca0 ? 2 : glyph == 0xeca2 ? 1.4 : glyph >= 0xeca7 ? 1.65 : 1.05;
            for (int dot = 0; dot < n.dots(); dot++) {
                parts.add(new Glyph(0xecb7, x + width + .25, 0, Metronome.SIZE / 4.0));
                width += .6;
            }
            boolean next = i + 1 < notes.size();
            if (n.tied() && next) {
                parts.add(new Curve(CurveKind.TIE, x + .45, .55, x + width + 1.55, .55, .6, .6, .12,
                        StrokePattern.SOLID, 0, 0, .045));
                descent = 1.2;
            }
            x += width + (next ? 1.25 : .55);
        }
        ascent = Math.max(ascent, -high);
        if (group.tuplets().isEmpty()) return;
        // Stops arrive inside out. Consume enclosed marks once, letting
        // neighboring groups reuse the same row above the pulse notes.
        var marks = new ArrayDeque<TupletMark>();
        for (var t : group.tuplets()) {
            boolean unbroken = t.first() < t.last();
            for (int i = t.first() + 1; i <= t.last(); i++) {
                String beam = notes.get(i).beam(0);
                unbroken &= beam.equals("continue") || beam.equals("end");
            }
            boolean bracket = t.style().bracket() == TupletBracket.SHOW
                    || t.style().bracket() == TupletBracket.AUTO && !unbroken;
            if (!bracket && t.style().label().isEmpty()) continue;
            double left = positions[t.first()] - .1;
            double edge = high;
            while (!marks.isEmpty() && marks.peek().left() >= left)
                edge = Math.min(edge, marks.pop().top());
            var mark = new TupletMark(t.actual(), left, positions[t.last()] + 1.15,
                    edge - 1.1, true, bracket, t.style().label(), true, true, 0, t.style().appearance());
            marks.push(mark);
            parts.add(mark);
            ascent = Math.max(ascent, -mark.top());
        }
    }

    private void beams(MetricModulation.Note note, int i, double[] positions, double top) {
        double stem = positions[i] + STEM;
        for (int level = 0; level < note.beams().size(); level++) {
            double y = top + level * .48;
            double other = switch (note.beam(level)) {
                case "continue", "end" -> i > 0 ? positions[i - 1] + STEM : stem;
                case "forward hook" -> stem + .85;
                case "backward hook" -> stem - .85;
                default -> stem;
            };
            if (other != stem) parts.add(new Beam(Math.min(stem, other) - .05, y, Math.max(stem, other) + .05, y, .31));
        }
    }
}
