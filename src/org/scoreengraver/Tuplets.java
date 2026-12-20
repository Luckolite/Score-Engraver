package org.scoreengraver;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Per-staff tuplet spans. MusicXML durations are already scaled, MSCX durations are written. */
final class Tuplets {
    private record Key(String voice, String number) {}
    private final Map<Key, Group> numbered = new LinkedHashMap<>();
    private final Map<String, ArrayDeque<Group>> stacks = new HashMap<>();
    private final List<Tuplet> spans = new ArrayList<>();
    private final java.util.Set<Integer> orphaned = new java.util.HashSet<>();
    private int sequence;

    private final class Group {
        final int id = ++sequence;
        final String voice;
        final int actual, normal;
        final TupletStyle style;
        Time start;
        boolean continued;

        Group(Time start, String voice, int actual, int normal, TupletStyle style) {
            if (actual <= 0 || normal <= 0) throw new IllegalArgumentException("Invalid tuplet ratio");
            this.start = start;
            this.voice = voice;
            this.actual = actual;
            this.normal = normal;
            this.style = style;
        }

        void fragment(Time end, boolean continues) {
            if (start.compareTo(end) < 0)
                spans.add(new Tuplet(start, end, voice, actual, normal, style, id, continued, continues));
            start = Time.ZERO;
            continued = true;
        }
    }

    static TupletStyle xmlStyle(Element tuplet, int actual, int normal) {
        return xmlStyle(tuplet, actual, normal, null);
    }

    private static TupletStyle xmlStyle(Element tuplet, int actual, int normal, Element note) {
        String label = TupletLabel.musicXml(tuplet, actual, normal, note);
        return style(tuplet.getAttribute("bracket"), tuplet.getAttribute("placement"), label,
                TupletAppearance.musicXml(tuplet));
    }

    private static TupletStyle style(String bracket, String side, String label, TupletAppearance appearance) {
        TupletBracket mode = switch (bracket) {
            case "1", "yes", "show" -> TupletBracket.SHOW;
            case "2", "no", "hide" -> TupletBracket.HIDE;
            default -> TupletBracket.AUTO;
        };
        int sign = switch (side) {
            case "up", "above", "1" -> 1;
            case "down", "below", "2" -> -1;
            default -> 0;
        };
        return new TupletStyle(mode, sign, label, appearance);
    }

    void begin(Element item, Time cursor, String voice) {
        int normal = number(item, "normalNotes", 2), actual = number(item, "actualNotes", 3);
        String label = Integer.toString(actual);
        for (Element value : children(item, "Number")) if (has(value, "text")) label = text(value, "text");
        label = switch (text(item, "numberType")) {
            case "1", "ratio" -> actual + ":" + normal;
            case "2", "none" -> "";
            default -> label;
        };
        if (children(item, "Number").stream().anyMatch(n -> !NativeNotes.visible(n))) label = "";
        var format = style(text(item, "bracketType"), text(item, "direction"), label, TupletAppearance.nativeScore(item));
        if (!NativeNotes.visible(item)) format = new TupletStyle(TupletBracket.HIDE, format.side(), "", format.appearance());
        stacks.computeIfAbsent(voice, k -> new ArrayDeque<>()).push(new Group(cursor, voice, actual, normal, format));
    }

    void end(Time cursor, String voice) throws SAXException {
        var stack = stacks.get(voice);
        if (stack == null || stack.isEmpty()) throw new SAXException("Unmatched tuplet end");
        stack.pop().fragment(cursor, false);
        if (stack.isEmpty()) stacks.remove(voice);
    }

    Time scale(Time duration, String voice) {
        var stack = stacks.get(voice);
        if (stack != null) {
            for (Group g : stack)
                duration = duration.scaled(g.normal, g.actual);
        }
        return duration;
    }

    void checkClosed() throws SAXException {
        if (!stacks.isEmpty()) throw new SAXException("Unclosed tuplet");
    }

    void accept(Element note, Event event) {
        for (Element notation : printedNotations(note)) {
            for (Element tuplet : children(notation, "tuplet")) {
                String id = tuplet.getAttribute("number");
                Key key = new Key(event.voice(), id.isEmpty() ? "1" : id);
                switch (tuplet.getAttribute("type")) {
                    case "start" -> {
                        int actual = 3, normal = 2;
                        for (Element ratio : children(note, "time-modification")) {
                            actual = number(ratio, "actual-notes", actual);
                            normal = number(ratio, "normal-notes", normal);
                        }
                        // Nested groups can have a combined time-modification and distinct printed ratios.
                        for (Element value : children(tuplet, "tuplet-actual"))
                            actual = number(value, "tuplet-number", actual);
                        for (Element value : children(tuplet, "tuplet-normal"))
                            normal = number(value, "tuplet-number", normal);
                        var format = xmlStyle(tuplet, actual, normal, note);
                        Group replaced = numbered.put(key, new Group(event.onset(), event.voice(), actual, normal, format));
                        if (replaced != null) orphaned.add(replaced.id);
                    }
                    case "stop" -> {
                        Group start = numbered.remove(key);
                        if (start != null) start.fragment(event.onset().plus(event.duration()), false);
                    }
                }
            }
        }
    }

    List<Tuplet> finish(List<Event> events) {
        if (!numbered.isEmpty() || !stacks.isEmpty()) {
            Map<String, Time> ends = new HashMap<>();
            for (Event e : events)
                ends.merge(e.voice(), e.onset().plus(e.duration()), (a, b) -> a.compareTo(b) > 0 ? a : b);
            for (Group g : numbered.values()) g.fragment(ends.getOrDefault(g.voice, Time.ZERO), true);
            for (var stack : stacks.values())
                for (Group g : stack) g.fragment(ends.getOrDefault(g.voice, Time.ZERO), true);
        }
        var result = List.copyOf(spans);
        spans.clear();
        return result;
    }

    // Incomplete MusicXML spans have no effect on playback. Discard their
    // provisional fragments so an unmatched start cannot bracket the rest of a part.
    void finishPart(List<Bar> bars) {
        for (Group g : numbered.values()) orphaned.add(g.id);
        if (orphaned.isEmpty()) return;
        bars.replaceAll(bar -> {
            if (bar.tuplets().stream().noneMatch(t -> orphaned.contains(t.group()))) return bar;
            var kept = bar.tuplets().stream().filter(t -> !orphaned.contains(t.group())).collect(JavaCompat.immutableList());
            return new Bar(bar.signatures(), bar.before(), bar.tabLines(), bar.events(), bar.directions(), kept, bar.lines(), bar.stretch(), bar.courtesy(), bar.repeat(), bar.tabStyle(), bar.pitchedSpacing());
        });
    }

    static boolean division(Bar bar, Event event) {
        for (Tuplet current : bar.tuplets()) {
            if (current.continued() || !current.start().equals(event.onset()) || !current.contains(event)) continue;
            for (Tuplet previous : bar.tuplets())
                if (previous.voice().equals(event.voice()) && previous.end().equals(current.start())) return true;
        }
        return false;
    }
}
