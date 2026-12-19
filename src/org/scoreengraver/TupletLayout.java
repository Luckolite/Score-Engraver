package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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

        Span(Tuplet first) { this.first = first; }
        double width() { return right - left; }

        void include(Tuplet fragment, List<Chord> chords, ToDoubleFunction<Event> position) {
            continues = fragment.continues();
            needsBracket |= fragment.continued() || continues;
            int beam = -1;
            for (Chord chord : chords) {
                Event e = chord.event();
                if (!e.visible() || !fragment.contains(e)) continue;
                double x = position.applyAsDouble(e) + chord.shift();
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
            double edge = above ? top : top + height;
            for (int i = from; i < ink.size(); i++) {
                Ink op = ink.get(i);
                double low, high;
                if (op instanceof Line l && l.x() >= span.left && l.x() <= span.right) {
                    high = Math.min(l.y(), l.endY());
                    low = Math.max(l.y(), l.endY());
                } else if (op instanceof Beam b && Math.max(b.x(), b.endX()) > span.left
                        && Math.min(b.x(), b.endX()) < span.right) {
                    high = b.top();
                    low = b.bottom();
                } else if (op instanceof TupletMark t && t.left() < span.right && t.right() > span.left) {
                    high = t.y() - .95;
                    low = t.y() + .95;
                } else if (op instanceof Glyph g && g.x() + 1.2 * g.scale() > span.left && g.x() < span.right) {
                    high = g.y() - g.reach(-1);
                    low = g.y() + g.reach(1);
                } else continue;
                edge = above ? Math.min(edge, high) : Math.max(edge, low);
            }
            ink.add(new TupletMark(span.first.actual(), span.left, span.right, edge + (above ? -1.2 : 1.2),
                    above, bracket, label, !span.first.continued(), !span.continues));
        }
    }
}
