package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoubleUnaryOperator;
import java.util.function.ToDoubleFunction;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

/** Collect a whole staff system before placing inner brackets and then outer brackets. */
final class TupletLayout {
    private final List<Span> spans = new ArrayList<>();

    private static final class Span {
        final Tuplet first;
        boolean continues, needsBracket;
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        int direction;
        Chord firstChord, lastChord;

        double rise(boolean above, List<Ink> ink, int from) {
            if (first.continued() || continues || firstChord == null || firstChord == lastChord
                    || firstChord.event().step() == null || lastChord.event().step() == null) return 0;
            if (firstChord.direction() == (above ? 1 : -1) && lastChord.direction() == firstChord.direction()) {
                double a = beamEdge(firstChord, left + .55, -1);
                double b = beamEdge(lastChord, right - .55, 1);
                for (int i = from; i < ink.size(); i++) {
                    if (ink.get(i) instanceof Beam beam && beam.stroke() == Stroke.BEAM && Math.abs(beam.x() - a) < .001
                            && Math.abs(beam.endX() - b) < .001 && b > a)
                        return width() * (beam.endY() - beam.y()) / (b - a);
                }
            }
            double delta = above ? lastChord.high() - firstChord.high() : lastChord.low() - firstChord.low();
            double limit = Math.min(1.5, width() * .2);
            return Math.max(-limit, Math.min(limit, delta));
        }

        private static double beamEdge(Chord chord, double x, int side) {
            Event event = chord.event();
            double offset = chord.direction() * Chord.stemOffset(event) + side * Chord.stemWidth(event) / 2;
            return x + event.style().placement().stem().x() + offset * chord.size();
        }

        Span(Tuplet first) { this.first = first; }
        double width() { return right - left; }

        void include(Tuplet fragment, List<Chord> chords, ToDoubleFunction<Event> position) {
            continues = fragment.continues();
            needsBracket |= fragment.continued() || continues;
            int beam = -1;
            for (Chord chord : chords) {
                Event e = chord.event();
                if (!e.visible() || !fragment.contains(e)) continue;
                double x = chord.origin(position.applyAsDouble(e));
                if (x - .55 < left) firstChord = chord;
                if (x + .55 > right) lastChord = chord;
                left = Math.min(left, x - .55);
                right = Math.max(right, x + .55);
                direction += chord.direction();
                needsBracket |= e.value() < 8 || e.step() == null || beam >= 0 && beam != chord.group();
                beam = chord.group();
            }
        }
    }

    void collect(Bar bar, List<Chord> chords, ToDoubleFunction<Event> position) {
        for (Tuplet fragment : bar.tuplets()) {
            Span target = null;
            if (fragment.continued())
                for (Span s : spans) if (s.first.group() == fragment.group()) target = s;
            if (target == null) {
                target = new Span(fragment);
                spans.add(target);
            }
            target.include(fragment, chords, position);
        }
    }

    void draw(List<Ink> ink, int from, double top, double height, double start, double end) {
        if (spans.isEmpty()) return;
        for (Span span : spans) {
            if (span.first.continued()) span.left = start;
            if (span.continues) span.right = end;
        }
        spans.sort(Comparator.comparingDouble(Span::width));
        for (Span span : spans) {
            TupletStyle style = span.first.style();
            boolean bracket = style.bracket() == TupletBracket.SHOW
                    || style.bracket() == TupletBracket.AUTO && span.needsBracket;
            String label = span.first.continued() ? "" : style.label();
            if (span.width() <= 0 || !bracket && label.isEmpty()) continue;
            boolean above = style.side() == 0 ? span.direction >= 0 : style.side() > 0;
            double rise = bracket ? span.rise(above, ink, from) : 0;
            var placement = style.appearance().position();
            span.left += placement.x();
            span.right += placement.x();
            double edge = above ? top - Math.abs(rise) / 2 : top + height + Math.abs(rise) / 2;
            // Project each obstacle back to the bracket midpoint along its slope.
            DoubleUnaryOperator offset = x -> rise * ((x - span.left) / span.width() - .5);
            for (int i = from; i < ink.size(); i++) {
                Ink op = ink.get(i);
                double low, high, left, right;
                if (op instanceof Line l && l.x() >= span.left && l.x() <= span.right) {
                    left = right = l.x();
                    high = Math.min(l.y(), l.endY());
                    low = Math.max(l.y(), l.endY());
                } else if (op instanceof Beam b && Math.max(b.x(), b.endX()) > span.left
                        && Math.min(b.x(), b.endX()) < span.right) {
                    left = Math.max(span.left, Math.min(b.x(), b.endX()));
                    right = Math.min(span.right, Math.max(b.x(), b.endX()));
                    double a = b.yAt(left) - offset.applyAsDouble(left);
                    double z = b.yAt(right) - offset.applyAsDouble(right);
                    edge = above ? Math.min(edge, Math.min(a, z) + Math.min(0, b.thickness()))
                            : Math.max(edge, Math.max(a, z) + Math.max(0, b.thickness()));
                    continue;
                } else if (op instanceof TupletMark t && t.left() < span.right && t.right() > span.left) {
                    left = t.left();
                    right = t.right();
                    high = t.top();
                    low = t.bottom();
                } else if (op instanceof Glyph g && g.x() + 1.2 * g.scale() > span.left && g.x() < span.right) {
                    left = g.x();
                    right = left + 1.2 * g.scale();
                    high = g.y() - g.reach(-1);
                    low = g.y() + g.reach(1);
                } else continue;
                double a = offset.applyAsDouble(Math.max(span.left, left));
                double b = offset.applyAsDouble(Math.min(span.right, right));
                edge = above ? Math.min(edge, high - Math.max(a, b)) : Math.max(edge, low - Math.min(a, b));
            }
            double extra = label.isEmpty() ? 0 : Math.max(0, .9 * (style.appearance().numberScale() - 1));
            if (!above && Metronome.contains(label)) {
                double size = TupletMark.labelSize(label, span.width(), style.appearance());
                double reach = (Metronome.ascent(label) / Metronome.SIZE - .32) * size;
                extra = Math.max(extra, reach - .9);
            }
            double natural = edge + (above ? -1 : 1) * (1.2 + extra);
            double y = placement.baseline(natural, top, height, !above, 0, 0);
            ink.add(new TupletMark(span.first.actual(), span.left, span.right, y,
                    above, bracket, label, !span.first.continued(), !span.continues, rise, style.appearance()));
        }
    }
}
