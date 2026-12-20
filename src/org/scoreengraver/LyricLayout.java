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

    boolean continuesExtension(Lane lane) {
        Link link = links.get(lane);
        return link != null && !link.hyphen;
    }

    void measure(Bar bar, List<Anchor> notes, Time duration) {
        if (!active) return;
        for (var a : notes) {
            var event = bar.events().get(a.index());
            if (!event.visible() && event.style().lyrics().isEmpty()) continue;
            var time = start.plus(event.onset());
            if (event.step() != null && !event.grace())
                items.add(new Item(a.x(), time, event.voice(), null));
            for (var lyric : event.style().lyrics())
                items.add(new Item(a.x(), time, event.voice(), lyric));
        }
        start = start.plus(duration);
    }

    Expressions.Extent draw(List<Ink> ink, Expressions.Extent extent, double left, double right,
                            double staffTop, double staffBottom) {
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
        double nextAbove = staffTop - Expressions.HEADER_PADDING;
        double nextBelow = staffBottom + Expressions.HEADER_PADDING;
        for (Lane lane : lanes.keySet().stream().sorted(Comparator.comparingInt(Lane::number)
                .thenComparing(Lane::verse).thenComparing(Lane::voice)).collect(JavaCompat.immutableList())) {
            double size = lanes.get(lane);
            int first = ink.size();
            drawLane(ink, lane, 0, left, right);
            if (first == ink.size()) continue;
            // A distant dynamic or ledger note cannot displace the entire lyric
            // row. Reserve clearance only underneath the sung text and links.
            double edge = lane.above ? nextAbove : nextBelow;
            for (int i = first; i < ink.size(); i++) {
                Ink item = ink.get(i);
                double from, to;
                if (item instanceof Caption c) {
                    double half = c.halfWidth();
                    from = c.x() - half;
                    to = c.x() + half;
                } else if (item instanceof Line l) {
                    from = l.x();
                    to = l.endX();
                } else continue;
                edge = lane.above ? Math.min(edge, extent.skyline().upper(from, to))
                        : Math.max(edge, extent.skyline().lower(from, to));
            }
            double y = lane.above ? edge - .475 * size : edge + .925 * size;
            for (int i = first; i < ink.size(); i++) {
                ink.set(i, StaffShift.shift(ink.get(i), 0, y));
                if (ink.get(i) instanceof Caption c) {
                    double half = c.halfWidth();
                    extent.skyline().include(c.x() - half, c.x() + half, y - .775 * c.size(), y + .24 * c.size());
                } else if (ink.get(i) instanceof Line l) {
                    extent.skyline().include(l.x(), l.endX(), l.y() - .1, l.y() + .1);
                }
            }
            if (lane.above) {
                nextAbove = edge - 1.3 * size;
                top = Math.min(top, nextAbove);
            } else {
                nextBelow = edge + 1.3 * size;
                bottom = Math.max(bottom, nextBelow);
            }
        }
        items.clear();
        return new Expressions.Extent(top, bottom, extent.skyline());
    }

    private void drawLane(List<Ink> ink, Lane lane, double y, double left, double right) {
        Link link = links.remove(lane);
        // A stop marks the last sung note. Wait for the next syllable before
        // drawing, since its left edge can reach back over that note.
        double stop = Double.POSITIVE_INFINITY;
        boolean incomingHyphen = link != null && link.hyphen;
        if (link != null) link = new Link(left, link.hyphen, link.until, link.single);
        for (var item : items) {
            if (!item.voice.equals(lane.voice)) continue;
            var lyric = item.lyric;
            if (lyric == null) {
                if (Double.isFinite(stop)) continue;
                if (link != null && link.until != null && item.time.compareTo(link.until) >= 0) {
                    stop = item.x + .55;
                } else if (link != null && link.single && item.x > link.x) {
                    stop = item.x - .65;
                }
                continue;
            }
            if (!lyric.verse().equals(lane.verse) || lyric.above() != lane.above) continue;
            if (lyric.text().isEmpty()) {
                if (!Double.isFinite(stop) && link != null && !link.hyphen && lyric.extension() == Lyric.Extension.STOP) {
                    stop = item.x + .55;
                }
                continue;
            }
            double half = lyric.halfWidth();
            if (link != null) {
                double end = Math.min(stop, item.x - half - .25);
                // A carried hyphen can sit under the signature with its
                // syllable. Keep later dashes between their two syllables.
                if (incomingHyphen && end - left < .6)
                    link = new Link(end - .6, true, null, false);
                connect(ink, link, end, y);
            }
            incomingHyphen = false;
            stop = Double.POSITIVE_INFINITY;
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
            connect(ink, link, Math.min(stop, right - .25), y);
            if (!link.single && !Double.isFinite(stop)) links.put(lane, link);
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
