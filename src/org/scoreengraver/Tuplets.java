package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Xml.*;

/** Tuplet boundaries remain separate from the duration ratio used for playback. */
final class Tuplets {
    record Start(Time time, String voice, int actual, int normal, boolean bracket) {
        Tuplet end(Time end) { return new Tuplet(time, end, voice, actual, normal, bracket); }
    }

    private record Key(String voice, String number) {}
    private final Map<Key, Start> open = new HashMap<>();
    private final List<Tuplet> spans = new ArrayList<>();

    void accept(Element note, Event event) {
        for (Element notation : children(note, "notations")) {
            for (Element tuplet : children(notation, "tuplet")) {
                String id = tuplet.getAttribute("number");
                Key key = new Key(event.voice(), id.isEmpty() ? "1" : id);
                switch (tuplet.getAttribute("type")) {
                    case "start" -> {
                        int actual = 3, normal = 2;
                        for (var ratio : children(note, "time-modification")) {
                            actual = number(ratio, "actual-notes", actual);
                            normal = number(ratio, "normal-notes", normal);
                        }
                        for (var value : children(tuplet, "tuplet-actual"))
                            actual = number(value, "tuplet-number", actual);
                        open.put(key, new Start(event.onset(), event.voice(), actual, normal,
                                "yes".equals(tuplet.getAttribute("bracket"))));
                    }
                    case "stop" -> {
                        Start start = open.remove(key);
                        if (start != null) spans.add(start.end(event.onset().plus(event.duration())));
                    }
                }
            }
        }
    }

    List<Tuplet> finish() {
        var result = List.copyOf(spans);
        spans.clear();
        open.clear();
        return result;
    }

    static boolean division(Bar bar, Event event) {
        for (Tuplet current : bar.tuplets()) {
            if (!current.start().equals(event.onset()) || !current.contains(event)) continue;
            for (Tuplet previous : bar.tuplets())
                if (previous.voice().equals(event.voice()) && previous.end().equals(current.start())) return true;
        }
        return false;
    }

    static void draw(Bar bar, List<Chord> chords, ToDoubleFunction<Event> position,
                     List<Ink> ink, int from, double top) {
        for (Tuplet span : bar.tuplets()) {
            double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
            int direction = 0;
            boolean bracket = span.bracket();
            for (Chord chord : chords) {
                Event e = chord.event();
                if (!span.contains(e)) continue;
                double x = position.applyAsDouble(e) + chord.shift();
                left = Math.min(left, x - .55);
                right = Math.max(right, x + .55);
                direction += chord.direction();
                bracket |= e.value() < 8 || e.step() == null;
            }
            if (!Double.isFinite(left)) continue;
            boolean above = direction >= 0;
            double edge = above ? top : top + bar.height();
            for (int i = from; i < ink.size(); i++) {
                Ink op = ink.get(i);
                double low, high;
                if (op instanceof Line l && l.x() >= left && l.x() <= right) {
                    high = Math.min(l.y(), l.endY());
                    low = Math.max(l.y(), l.endY());
                } else if (op instanceof Beam b && b.endX() > left && b.x() < right) {
                    high = Math.min(b.y(), b.endY());
                    low = Math.max(b.y(), b.endY());
                } else if (op instanceof TupletMark t && t.left() < right && t.right() > left) {
                    high = t.y() - .85;
                    low = t.y() + .85;
                } else continue;
                edge = above ? Math.min(edge, high) : Math.max(edge, low);
            }
            ink.add(new TupletMark(span.actual(), left, right, edge + (above ? -1.2 : 1.2), above, bracket));
        }
    }
}
