package org.scoreengraver;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** Pair logical endpoints once, then fit each system fragment before positioning text. */
final class Curves {
    private record Key(String voice, CurveKind kind, int number, Integer pitch) {}
    private record Point(int bar, int event) {}
    private record Start(Point point, int direction, SlideStyle slide) {}
    private record Span(Point from, Point to, CurveKind kind, int direction, SlideStyle slide) {}
    private record Continuation(Span span, int direction, double height) {}
    record SystemLine(double left, double right, double top, List<Anchor> notes, List<Ink> obstacles) {}

    private final List<Bar> bars;
    private final ArrayDeque<Span> pending;
    private final List<Continuation> active = new ArrayList<>();

    Curves(List<Bar> bars) {
        this.bars = bars;
        Map<Key, ArrayDeque<Start>> open = new HashMap<>();
        List<Span> spans = new ArrayList<>();
        for (int bar = 0; bar < bars.size(); bar++) {
            List<Event> events = bars.get(bar).events();
            var voices = new VoicePlan(bars.get(bar));
            for (int i = 0; i < events.size(); i++) {
                Event event = events.get(i);
                for (Endpoint end : event.style().endpoints()) {
                    Integer pitch = end.kind() == CurveKind.TIE ? event.step() : null;
                    Key key = new Key(event.voice(), end.kind(), end.number(), pitch);
                    var starts = open.computeIfAbsent(key, k -> new ArrayDeque<>());
                    Point point = new Point(bar, i);
                    if (end.start()) {
                        // Opposing voices curve outwards to leave the other voice clear.
                        int direction = end.direction();
                        if (direction == 0 && voices.active())
                            direction = voices.direction(event, 0);
                        starts.push(new Start(point, direction, end.slide()));
                    } else if (!starts.isEmpty()) {
                        Start start = starts.pop();
                        spans.add(new Span(start.point, point, end.kind(), start.direction, start.slide));
                    }
                }
            }
        }
        spans.sort(Comparator.comparingInt(span -> span.from.bar));
        pending = new ArrayDeque<>(spans);
    }

    boolean continues() { return !active.isEmpty(); }

    void draw(SystemLine line, int first, int end, List<Ink> ink) {
        if (active.isEmpty() && (pending.isEmpty() || pending.peek().from.bar >= end)) return;
        Map<Point, Anchor> notes = new HashMap<>();
        for (Anchor a : line.notes) notes.put(new Point(a.bar(), a.index()), a);
        while (!pending.isEmpty() && pending.peek().from.bar < end) {
            Span span = pending.remove();
            Anchor a = notes.get(span.from);
            int direction = span.direction == 0 ? -a.stem() : span.direction;
            active.add(new Continuation(span, direction, a.y() - line.top));
        }
        for (Continuation item : active) {
            Span span = item.span;
            Anchor from = span.from.bar < first ? null : notes.get(span.from);
            Anchor to = span.to.bar >= end ? null : notes.get(span.to);
            if (span.kind.connectsHeads()) {
                Slide slide = slide(line, from, to, item);
                if (slide != null) ink.add(slide);
                continue;
            }
            Curve curve = span.kind == CurveKind.TIE
                    ? tie(line, from, to, item)
                    : SlurFit.fit(line, from, to, item.direction,
                            span.direction == 0 && from != null && to != null,
                            from != null && bars.get(from.bar()).events().get(from.index()).grace());
            if (curve != null) {
                ink.add(curve);
                line.obstacles.add(curve);
            }
        }
        active.removeIf(item -> item.span.to.bar < end);
    }

    private Slide slide(SystemLine line, Anchor from, Anchor to, Continuation item) {
        double x = from == null ? line.left : from.headX();
        double right = to == null ? line.right : to.headX();
        double startY = line.top + item.height;
        double endY = to == null ? startY : to.y();
        double leftInset = 0, rightInset = 0;
        if (from != null) {
            Event note = bars.get(from.bar()).events().get(from.index());
            leftInset = (note.value() == 1 ? 1.1 : .85) * (note.grace() ? .7 : 1) + .55 * note.dots();
        }
        if (to != null) {
            Event note = bars.get(to.bar()).events().get(to.index());
            rightInset = (note.value() == 1 ? 1.1 : .85) + (note.accidental().isEmpty() ? 0 : 1.25);
        }
        if (right - x <= leftInset + rightInset) return null;
        // Broken slides retain their direction at both system edges. Limit the
        // rise of each fragment so a large leap does not become a vertical stroke.
        if (to == null || from == null) {
            Point target = item.span.to;
            Bar destination = bars.get(target.bar);
            double rise = Chord.height(destination, destination.events().get(target.event)) - item.height;
            double limit = Math.min(1.35, (right - x) * .45);
            double delta = Math.max(-limit, Math.min(limit, rise));
            if (to == null) endY = startY + delta;
            else startY = endY - delta;
        }
        double slope = (endY - startY) / (right - x);
        SlideStyle style = item.span.slide;
        if (from == null && !style.label().isEmpty()) style = new SlideStyle(style.line(), "");
        return new Slide(x + leftInset, startY + slope * leftInset, right - rightInset, endY - slope * rightInset, style);
    }

    private static Curve tie(SystemLine line, Anchor from, Anchor to, Continuation item) {
        double x = from == null ? line.left : from.headX() + .68;
        double right = to == null ? line.right : to.headX() - .68;
        if (right <= x) return null;
        double y = line.top + item.height - item.direction * .32;
        double endY = to == null ? y : to.y() - item.direction * .32;
        // A continuation may have less than a staff space between the key
        // signature and its note. Limit the tangent angle and taper short ties.
        double width = right - x;
        double lift = -item.direction * Math.min(.32 * width, Math.min(1.2, .36 + Math.sqrt(width) * .36));
        double thickness = Math.min(.155, .08 + width * .035);
        return new Curve(CurveKind.TIE, x, y, right, endY, lift, lift, thickness);
    }
}
