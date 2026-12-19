package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

/** One state machine per staff. An open word or melisma survives system and page turns. */
final class LyricLayout {
    record Lane(String verse, String voice, boolean above) {
        Lane(String voice, Lyric lyric) { this(lyric.verse(), voice, lyric.above()); }

        int number() {
            try { return Integer.parseInt(verse); }
            catch (NumberFormatException e) { return Integer.MAX_VALUE; }
        }
    }
    private record Item(double x, Time time, String voice, Lyric lyric) {}
    private record Link(double x, boolean hyphen, Time until, boolean single) {}
    private final Map<Lane, Link> links = new LinkedHashMap<>();
    private final List<Item> items = new ArrayList<>();
    private final boolean active;

    LyricLayout(List<Bar> staff) {
        active = staff.stream().flatMap(bar -> bar.events().stream()).anyMatch(e -> !e.style().lyrics().isEmpty());
    }

    private Time start = Time.ZERO;

    boolean continues() { return !links.isEmpty(); }

    boolean continues(Lane lane) { return links.containsKey(lane); }

    void measure(Bar bar, List<Anchor> notes, Time duration) {
        if (!active) return;
        for (var a : notes) {
            var event = bar.events().get(a.index());
            if (!event.visible()) continue;
            var time = start.plus(event.onset());
            if (event.step() != null && !event.grace())
                items.add(new Item(a.x(), time, event.voice(), null));
            for (var lyric : event.style().lyrics())
                items.add(new Item(a.x(), time, event.voice(), lyric));
        }
        start = start.plus(duration);
    }

    Expressions.Extent draw(List<Ink> ink, Expressions.Extent extent, double left, double right) {
        if (!active) return extent;
        Map<Lane, Double> lanes = new LinkedHashMap<>();
        for (Lane lane : links.keySet()) lanes.put(lane, Lyric.SIZE);
        for (var item : items)
            if (item.lyric != null) lanes.merge(new Lane(item.voice, item.lyric),
                    item.lyric.size(), Math::max);
        if (lanes.isEmpty()) {
            items.clear();
            return extent;
        }
        items.sort(Comparator.comparing(Item::time).thenComparingDouble(Item::x));
        double top = extent.top(), bottom = extent.bottom();
        for (Lane lane : lanes.keySet().stream().sorted(Comparator.comparingInt(Lane::number)
                .thenComparing(Lane::verse).thenComparing(Lane::voice)).toList()) {
            double size = lanes.get(lane);
            double y = lane.above ? top - .475 * size : bottom + .925 * size;
            int first = ink.size();
            drawLane(ink, lane, y, left, right);
            if (first == ink.size()) continue;
            for (int i = first; i < ink.size(); i++) {
                if (ink.get(i) instanceof Caption c) {
                    double half = c.halfWidth();
                    extent.skyline().include(c.x() - half, c.x() + half, y - .775 * c.size(), y + .24 * c.size());
                } else if (ink.get(i) instanceof Line l) {
                    extent.skyline().include(l.x(), l.endX(), l.y() - .1, l.y() + .1);
                }
            }
            if (lane.above) top -= 1.3 * size;
            else bottom += 1.3 * size;
        }
        items.clear();
        return new Expressions.Extent(top, bottom, extent.skyline());
    }

    private void drawLane(List<Ink> ink, Lane lane, double y, double left, double right) {
        Link link = links.remove(lane);
        if (link != null) link = new Link(left, link.hyphen, link.until, link.single);
        for (var item : items) {
            if (!item.voice.equals(lane.voice)) continue;
            var lyric = item.lyric;
            if (lyric == null) {
                if (link != null && link.until != null && item.time.compareTo(link.until) >= 0) {
                    connect(ink, link, item.x + .55, y);
                    link = null;
                } else if (link != null && link.single && item.x > link.x) {
                    connect(ink, link, item.x - .65, y);
                    link = null;
                }
                continue;
            }
            if (!lyric.verse().equals(lane.verse) || lyric.above() != lane.above) continue;
            if (lyric.text().isEmpty()) {
                if (link != null && !link.hyphen && lyric.extension() == Lyric.Extension.STOP) {
                    connect(ink, link, item.x + .55, y);
                    link = null;
                }
                continue;
            }
            double half = lyric.halfWidth();
            if (link != null) connect(ink, link, item.x - half - .25, y);
            ink.add(new Caption(Credits.Role.LYRIC, lyric.content(), item.x, y, lyric.size(), Align.CENTER));
            double from = item.x + half + .25;
            link = switch (lyric.extension()) {
                case TIMED -> new Link(from, false, item.time.plus(lyric.span()), false);
                case START -> new Link(from, false, null, false);
                case SINGLE -> new Link(from, false, null, true);
                default -> lyric.hyphen() ? new Link(from, true, null, false) : null;
            };
        }
        if (link != null) {
            connect(ink, link, right - .25, y);
            if (!link.single) links.put(lane, link);
        }
    }

    private static void connect(List<Ink> ink, Link link, double end, double baseline) {
        double length = end - link.x;
        if (length < .32) return;
        if (!link.hyphen) {
            ink.add(new Line(link.x, baseline + .07, end, baseline + .07, .1));
            return;
        }
        int count = Math.max(1, (int) Math.ceil(length / 10));
        double radius = Math.min(.34, length / 2);
        for (int i = 0; i < count; i++) {
            double mid = link.x + (i + .5) * length / count;
            ink.add(new Line(mid - radius, baseline - .5, mid + radius, baseline - .5, .12));
        }
    }
}
