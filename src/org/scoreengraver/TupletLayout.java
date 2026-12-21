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

    private record NativeBracket(double y, double rise) {}

    private static final class Span {
        final Tuplet first;
        boolean continues, needsBracket;
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        int direction, bridgeDirection;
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

        NativeBracket nativeBracket(boolean above, List<Ink> ink, int from, double top, double height,
                                    TupletAppearance appearance) {
            if (firstChord == null || lastChord == null) return null;
            double a = nativeEnd(firstChord, left + .55, above, ink, from, top, height, appearance);
            double b = nativeEnd(lastChord, right - .55, above, ink, from, top, height, appearance);
            if (first.continued() || continues || firstChord.event().step() == null || lastChord.event().step() == null)
                return new NativeBracket(above ? Math.min(a, b) : Math.max(a, b), 0);
            double cap = width() * appearance.geometry().maximumSlope();
            double rise = Math.max(-cap, Math.min(cap, b - a));
            double midpoint = above ? Math.min(a + rise / 2, b - rise / 2) : Math.max(a + rise / 2, b - rise / 2);
            return new NativeBracket(midpoint, rise);
        }

        private static double nativeEnd(Chord chord, double x, boolean above, List<Ink> ink, int from,
                                        double top, double height, TupletAppearance appearance) {
            TupletGeometry geometry = appearance.geometry();
            int sign = above ? -1 : 1;
            double edge = top + (above ? chord.high() : chord.low()) + sign * .5 * chord.size();
            double distance = geometry.headDistance();
            if (chord.direction() == -sign && chord.event().stemmedValue() && !chord.event().style().placement().stemless()) {
                double stem = beamEdge(chord, x, 0);
                for (int i = from; i < ink.size(); i++) {
                    if (ink.get(i) instanceof Line line && line.stem() && Math.abs(line.x() - stem) < .15
                            && (line.endY() - line.y()) * sign > 0) {
                        edge = line.endY();
                        distance = geometry.stemDistance();
                        break;
                    }
                }
            }
            double hook = appearance.hookHeight() + appearance.bracketWidth() / 2;
            double endpoint = edge + sign * (distance + hook);
            if (geometry.outsideStaff()) {
                double staffLimit = (above ? top : top + height) + sign * (geometry.stemDistance() + hook);
                endpoint = above ? Math.min(endpoint, staffLimit) : Math.max(endpoint, staffLimit);
            }
            return endpoint;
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
                if (e.visible() && e.style().bridge() != null && e.onset().compareTo(fragment.start()) >= 0
                        && e.onset().compareTo(fragment.end()) < 0)
                    bridgeDirection += chord.direction();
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
            if (fragment.route() != null) continue;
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
            int direction = span.bridgeDirection != 0 && style.appearance().position().automatic()
                    ? -span.bridgeDirection : span.direction;
            boolean above = style.side() == 0 ? direction >= 0 : style.side() > 0;
            var appearance = style.appearance();
            double rise = bracket ? span.rise(above, ink, from) : 0;
            NativeBracket nativeBracket = bracket && appearance.geometry() != null
                    ? span.nativeBracket(above, ink, from, top, height, appearance) : null;
            if (nativeBracket != null) rise = nativeBracket.rise();
            var placement = style.appearance().position();
            span.left += placement.x();
            span.right += placement.x();
            double edge = above ? top - Math.abs(rise) / 2 : top + height + Math.abs(rise) / 2;
            double clearanceStart = span.left, clearanceEnd = span.right;
            double gap = 1.2;
            if (!bracket) {
                var number = new TupletMark(span.first.actual(), span.left, span.right, 0, above, false,
                        label, false, false, 0, appearance);
                double center = (span.left + span.right) / 2;
                double half = Math.min(span.width() / 2, number.halfLabel() + .15);
                clearanceStart = center - half;
                clearanceEnd = center + half;
                gap = appearance.geometry() == null ? 1.25 : appearance.geometry().stemDistance() + .75;
            }
            edge = clearanceEdge(ink, from, clearanceStart, clearanceEnd, rise, above, edge);
            double extra = labelClearance(label, span.width(), style.appearance(), above, 1);
            double natural = edge + (above ? -1 : 1) * (gap + extra);
            if (nativeBracket != null) {
                double obstruction = clearanceEdge(ink, from, span.left, span.right, rise, above,
                        above ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY);
                double clearance = appearance.hookHeight() + .25 + extra;
                obstruction += (above ? -1 : 1) * clearance;
                natural = above ? Math.min(nativeBracket.y() - extra, obstruction)
                        : Math.max(nativeBracket.y() + extra, obstruction);
            }
            double y = placement.baseline(natural, top, height, !above, 0, 0);
            ink.add(new TupletMark(span.first.actual(), span.left, span.right, y,
                    above, bracket, label, !span.first.continued(), !span.continues, rise, style.appearance()));
        }
    }

    static double labelClearance(String label, double width, TupletAppearance appearance, boolean above, double factor) {
        if (TupletLabel.symbols(label, appearance)) return 0;
        double extra = label.isEmpty() ? 0 : Math.max(0, .9 * (appearance.numberScale() - factor));
        if (!above && Metronome.contains(label)) {
            double size = TupletMark.labelSize(label, width, appearance);
            double reach = (Metronome.ascent(label) / Metronome.SIZE - .32) * size;
            extra = Math.max(extra, reach - .9 * factor);
        }
        return extra;
    }

    static double clearanceEdge(List<Ink> ink, int from, double start, double end, double rise,
                                boolean above, double edge) {
        // Project each obstacle back to the bracket midpoint along its slope.
        DoubleUnaryOperator offset = x -> rise * ((x - start) / (end - start) - .5);
        for (int i = from; i < ink.size(); i++) {
            Ink op = ink.get(i);
            double low, high, left, right;
            if (op instanceof Line l && l.role() == LineRole.LEDGER
                    && Math.min(l.x(), l.endX()) < end && Math.max(l.x(), l.endX()) > start) {
                left = Math.max(start, Math.min(l.x(), l.endX()));
                right = Math.min(end, Math.max(l.x(), l.endX()));
                high = Math.min(l.y(), l.endY()) - l.thickness() / 2;
                low = Math.max(l.y(), l.endY()) + l.thickness() / 2;
            } else if (op instanceof Line l && l.x() >= start && l.x() <= end) {
                left = right = l.x();
                high = Math.min(l.y(), l.endY());
                low = Math.max(l.y(), l.endY());
            } else if (op instanceof Beam b && Math.max(b.x(), b.endX()) > start
                    && Math.min(b.x(), b.endX()) < end) {
                left = Math.max(start, Math.min(b.x(), b.endX()));
                right = Math.min(end, Math.max(b.x(), b.endX()));
                double a = b.yAt(left) - offset.applyAsDouble(left);
                double z = b.yAt(right) - offset.applyAsDouble(right);
                edge = above ? Math.min(edge, Math.min(a, z) + Math.min(0, b.thickness()))
                        : Math.max(edge, Math.max(a, z) + Math.max(0, b.thickness()));
                continue;
            } else if (op instanceof TupletMark t && t.left() < end && t.right() > start) {
                left = t.left();
                right = t.right();
                high = t.top();
                low = t.bottom();
            } else if (op instanceof Glyph g) {
                var mark = Articulations.symbol(g.code());
                double width = (mark == null ? 1.2 : mark.width()) * g.scale();
                if (g.x() + width <= start || g.x() >= end) continue;
                left = g.x();
                right = left + width;
                high = g.y() - g.reach(-1);
                low = g.y() + g.reach(1);
            } else continue;
            double a = offset.applyAsDouble(Math.max(start, left));
            double b = offset.applyAsDouble(Math.min(end, right));
            edge = above ? Math.min(edge, high - Math.max(a, b)) : Math.max(edge, low - Math.min(a, b));
        }
        return edge;
    }
}
