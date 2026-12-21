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
    private final Map<Integer, Group> crossGroups = new HashMap<>();
    private int sequence;
    private final TupletAppearance.Native nativeDefaults;

    Tuplets() { this(TupletAppearance.Native.STANDARD); }

    Tuplets(TupletAppearance.Native nativeDefaults) { this.nativeDefaults = nativeDefaults; }

    private final class Group {
        final int id = ++sequence;
        final String voice;
        final int actual, normal;
        final TupletStyle style;
        Time start;
        boolean continued;
        int origin = -1;
        final Map<Integer, String> participants = new LinkedHashMap<>();
        Time lastOnset, lastEnd = Time.ZERO;

        Group(Time start, String voice, int actual, int normal, TupletStyle style) {
            if (actual <= 0 || normal <= 0) throw new IllegalArgumentException("Invalid tuplet ratio");
            this.start = start;
            this.voice = voice;
            this.actual = actual;
            this.normal = normal;
            this.style = style;
        }

        void participate(int staff, Event event) {
            if (origin < 0) origin = staff;
            participants.put(staff, event.voice());
            lastOnset = event.onset();
            Time end = event.onset().plus(event.duration());
            if (end.compareTo(lastEnd) > 0) lastEnd = end;
            if (participants.size() > 1) crossGroups.put(id, this);
        }

        boolean adjacent(Event event) {
            return lastOnset == null ? event.onset().equals(Time.ZERO)
                    : event.onset().compareTo(lastOnset) >= 0 && event.onset().compareTo(lastEnd) <= 0;
        }

        void fragment(Time end, boolean continues) {
            if (start.compareTo(end) < 0)
                spans.add(new Tuplet(start, end, voice, actual, normal, style, id, continued, continues));
            start = Time.ZERO;
            continued = true;
            lastOnset = null;
            lastEnd = Time.ZERO;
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
        label = switch (text(item, "numberType", nativeDefaults.numberType())) {
            case "1", "ratio" -> actual + ":" + normal;
            case "2", "none" -> "";
            default -> label;
        };
        if (children(item, "Number").stream().anyMatch(n -> !NativeNotes.visible(n))) label = "";
        var format = style(text(item, "bracketType", nativeDefaults.bracket()),
                text(item, "direction", nativeDefaults.direction()), label, TupletAppearance.nativeScore(item, nativeDefaults));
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

    private record Open(Tuplets owner, Group group, int staff) {}

    /** Track MusicXML spans in their original voices before the notes are separated by staff. */
    static final class Part {
        private final Map<Key, List<Open>> open = new LinkedHashMap<>();

        void accept(Tuplets local, int staff, Element note, Event event) {
            var markers = printedNotations(note).stream()
                    .flatMap(notation -> children(notation, "tuplet").stream()).collect(JavaCompat.immutableList());
            if (!open.isEmpty() && !event.grace() && has(note, "time-modification")) {
                for (var entry : open.entrySet()) {
                    if (!entry.getKey().voice.equals(event.voice())) continue;
                    Open member = choose(entry.getValue(), staff, event, false);
                    if (member == null) continue;
                    boolean startsHere = markers.stream().anyMatch(marker -> marker.getAttribute("type").equals("start")
                            && markerKey(event, marker).equals(entry.getKey()));
                    if (!startsHere || member.staff == staff) member.group.participate(staff, event);
                }
            }
            for (Element tuplet : markers) {
                Key key = markerKey(event, tuplet);
                if (tuplet.getAttribute("type").equals("start")) {
                    Group group = local.startXml(note, tuplet, event, key);
                    group.participate(staff, event);
                    var groups = open.computeIfAbsent(key, ignored -> new ArrayList<>());
                    groups.removeIf(g -> g.owner == local);
                    groups.add(new Open(local, group, staff));
                } else if (tuplet.getAttribute("type").equals("stop")) {
                    var groups = open.get(key);
                    if (groups == null) continue;
                    Open member = choose(groups, staff, event, true);
                    if (member == null) continue;
                    member.owner.numbered.remove(key);
                    member.group.participate(staff, event);
                    member.group.fragment(event.onset().plus(event.duration()), false);
                    groups.remove(member);
                    if (groups.isEmpty()) open.remove(key);
                }
            }
        }

        private static Key markerKey(Event event, Element marker) {
            String id = marker.getAttribute("number");
            return new Key(event.voice(), id.isEmpty() ? "1" : id);
        }

        private static Open choose(List<Open> groups, int staff, Event event, boolean stopping) {
            // Same-staff spans take precedence if an exporter reuses a voice and number.
            for (int i = groups.size() - 1; i >= 0; i--) if (groups.get(i).staff == staff) return groups.get(i);
            for (int i = groups.size() - 1; i >= 0; i--) {
                Open candidate = groups.get(i);
                if (candidate.group.participants.containsKey(staff) && (stopping || candidate.group.adjacent(event))) return candidate;
            }
            for (int i = groups.size() - 1; i >= 0; i--) {
                Open candidate = groups.get(i);
                if (candidate.group.adjacent(event)) return candidate;
            }
            return stopping && groups.size() == 1 ? groups.get(0) : null;
        }
    }

    private Group startXml(Element note, Element tuplet, Event event, Key key) {
        int actual = 3, normal = 2;
        for (Element ratio : children(note, "time-modification")) {
            actual = number(ratio, "actual-notes", actual);
            normal = number(ratio, "normal-notes", normal);
        }
        // Nested groups can have a combined time-modification and distinct printed ratios.
        for (Element value : children(tuplet, "tuplet-actual")) actual = number(value, "tuplet-number", actual);
        for (Element value : children(tuplet, "tuplet-normal")) normal = number(value, "tuplet-number", normal);
        var group = new Group(event.onset(), event.voice(), actual, normal, xmlStyle(tuplet, actual, normal, note));
        Group replaced = numbered.put(key, group);
        if (replaced != null) orphaned.add(replaced.id);
        return group;
    }

    List<Tuplet> finish(List<Event> events) {
        if (!numbered.isEmpty() || !stacks.isEmpty()) {
            Map<String, Time> ends = new HashMap<>();
            for (Event e : events)
                ends.merge(e.voice(), e.onset().plus(e.duration()), (a, b) -> a.compareTo(b) > 0 ? a : b);
            for (Group g : numbered.values()) {
                Time end = ends.getOrDefault(g.voice, Time.ZERO);
                if (g.lastEnd.compareTo(end) > 0) end = g.lastEnd;
                g.fragment(end, true);
            }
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
        if (orphaned.isEmpty() && crossGroups.isEmpty()) return;
        bars.replaceAll(bar -> {
            if (bar.tuplets().stream().noneMatch(t -> orphaned.contains(t.group()) || crossGroups.containsKey(t.group()))) return bar;
            var kept = bar.tuplets().stream().filter(t -> !orphaned.contains(t.group())).map(t -> {
                Group cross = crossGroups.get(t.group());
                return cross == null ? t : t.routed(new TupletRoute(cross.origin, cross.participants));
            }).collect(JavaCompat.immutableList());
            return new Bar(bar.signatures(), bar.before(), bar.tabLines(), bar.events(), bar.directions(), kept, bar.lines(), bar.stretch(), bar.courtesy(), bar.repeat(), bar.tabStyle(), bar.pitchedSpacing(), bar.lineProfiles());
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
