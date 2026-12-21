package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;

/** Routes system-scoped directions and preserves their logical source staff. */
final class SystemDirections {
    private final List<List<Bar>> staves;
    private final BitSet scopedBars = new BitSet();
    private final boolean scopedSpans;
    private final Map<Integer, List<NativeOccurrence>> nativeObjects = new HashMap<>();

    private record NativeOccurrence(int source, Direction direction) {}
    private int systemTop = -1;

    SystemDirections(Score score) {
        staves = score.staves();
        boolean spans = false;
        for (int staff = 0; staff < staves.size(); staff++) for (int bar = 0; bar < staves.get(staff).size(); bar++) {
            var directions = staves.get(staff).get(bar).directions();
            if (directions.stream().anyMatch(SystemDirections::routed)) scopedBars.set(bar);
            spans |= directions.stream().anyMatch(d -> span(d) && routed(d));
            for (Direction direction : directions) if (nativeObject(direction))
                nativeObjects.computeIfAbsent(bar, ignored -> new ArrayList<>()).add(new NativeOccurrence(staff, direction));
        }
        scopedSpans = spans;
    }

    static void read(Element source, List<Direction> directions, int first) {
        var relation = switch (source.getAttribute("system")) {
            case "only-top" -> SystemRelation.ONLY_TOP;
            case "also-top" -> SystemRelation.ALSO_TOP;
            default -> SystemRelation.NONE;
        };
        if (relation == SystemRelation.NONE) return;
        for (int i = first; i < directions.size(); i++)
            directions.set(i, directions.get(i).withSystemRelation(relation));
    }

    static boolean routed(Direction direction) { return direction.systemRelation() != SystemRelation.NONE; }

    private static boolean nativeObject(Direction direction) { return direction.systemRelation() == SystemRelation.NATIVE_SYSTEM_OBJECT; }

    private static boolean span(Direction direction) {
        return wedge(direction) || direction.octaveSpan() != null
                || direction.extension() != null && direction.extension().action() != Extension.Action.SINGLE;
    }

    private static boolean wedge(Direction d) {
        return d.mark() == Mark.CRESCENDO || d.mark() == Mark.DIMINUENDO
                || d.mark() == Mark.WEDGE_CONTINUE || d.mark() == Mark.STOP;
    }

    /** Source identity for a rendered span, independent of its physical staff. */
    record Route(int source, SystemRelation relation) {
        static final Route LOCAL = new Route(-1, SystemRelation.NONE);
        static Route of(Direction direction) {
            return direction.systemSource() < 0 || nativeObject(direction) ? LOCAL : new Route(direction.systemSource(), direction.systemRelation());
        }
        boolean system() { return source >= 0; }
        boolean localTo(int staff) { return !system() || source == staff && relation == SystemRelation.ALSO_TOP; }
    }

    interface RoutedKey<K> {
        Route route();
        K local();
    }

    /** Transfer open system fragments, restoring or suppressing the local copy when needed. */
    static <K extends RoutedKey<K>, V> void move(Map<K, V> source, Map<K, V> target, int from, int to) {
        Map<K, V> local = new HashMap<>();
        var entries = source.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            K key = entry.getKey();
            var route = key.route();
            if (!route.system()) continue;
            if (route.relation() == SystemRelation.ALSO_TOP) {
                if (route.source() == from) local.put(key.local(), entry.getValue());
                if (route.source() == to) target.remove(key.local());
            }
            target.put(key, entry.getValue());
            entries.remove();
        }
        source.putAll(local);
    }

    /** Closing and continuing endpoints inherit the opening's authored system scope. */
    static final class SpanScopes {
        private record Line(Extension.Kind family, String number) {}
        private final Map<String, SystemRelation> wedges = new HashMap<>();
        private final Map<OctaveSpan.Key, SystemRelation> octaves = new HashMap<>();
        private final Map<Line, SystemRelation> lines = new HashMap<>();

        void inherit(List<Direction> directions) {
            List<Integer> endpoints = new ArrayList<>();
            for (int i = 0; i < directions.size(); i++) if (span(directions.get(i))) endpoints.add(i);
            endpoints.sort(Comparator.comparing(i -> directions.get(i).time()));
            for (int i : endpoints) {
                Direction d = directions.get(i);
                if (wedge(d)) {
                    d = inherit(wedges, d.value(), d, d.mark() == Mark.CRESCENDO || d.mark() == Mark.DIMINUENDO,
                            d.mark() == Mark.STOP);
                } else if (d.octaveSpan() != null) {
                    var key = d.octaveSpan().key();
                    boolean opening = d.mark() == Mark.OCTAVE;
                    var matched = opening ? key : OctaveSpan.matching(octaves, key);
                    if (matched != null) d = inherit(octaves, matched, d, opening, d.mark() == Mark.OCTAVE_END);
                } else if (d.extension() != null) {
                    var extension = d.extension();
                    var key = new Line(extension.kind().family(), extension.number());
                    var action = extension.action();
                    if (action == Extension.Action.RESUME && lines.containsKey(key) && d.systemRelation() == SystemRelation.NONE)
                        d = d.withSystemRelation(lines.get(key));
                    d = inherit(lines, key, d, action == Extension.Action.START || action == Extension.Action.RESUME,
                            action == Extension.Action.END);
                }
                directions.set(i, d);
            }
        }

        private static <K> Direction inherit(Map<K, SystemRelation> active, K key, Direction d, boolean opens, boolean closes) {
            if (opens) active.put(key, d.systemRelation());
            else {
                var scope = active.get(key);
                if (scope != null) d = d.withSystemRelation(scope);
                if (closes) active.remove(key);
            }
            return d;
        }
    }

    void beginSystem(List<Expressions> marks, StaffSections sections, int first, int end) {
        if (!scopedSpans) return;
        int top = sections.hasTimed() ? sections.topAt(first, Time.ZERO) : -1;
        for (int bar = first; bar < end && top < 0; bar++) top = sections.topAt(bar);
        if (top < 0 || top == systemTop) return;
        if (systemTop >= 0) marks.get(systemTop).moveSystemSpansTo(marks.get(top), systemTop, top);
        systemTop = top;
    }

    static boolean local(Direction direction) {
        return direction.systemRelation() != SystemRelation.ONLY_TOP && !nativeObject(direction);
    }

    private Map<Integer, NativeOccurrence> nativeAt(int staff, int bar, StaffSections sections) {
        var occurrences = nativeObjects.get(bar);
        if (occurrences == null) return Map.of();
        Map<Integer, NativeOccurrence> selected = new java.util.LinkedHashMap<>();
        for (NativeOccurrence occurrence : occurrences) {
            Direction direction = occurrence.direction();
            if (sections.atOrAfterEvent(occurrence.source(), bar, direction.time()) != staff) continue;
            selected.merge(direction.systemSource(), occurrence, (prior, next) ->
                    prior.source() != staff && next.source() == staff ? next : prior);
        }
        return selected;
    }

    List<Direction> at(int staff, int bar, StaffSections sections) {
        var own = staves.get(staff).get(bar).directions();
        if (!scopedBars.get(bar)) return own;
        int top = sections.topAt(bar);
        boolean timed = sections.hasTimed();
        List<Direction> result = new ArrayList<>();
        Set<Direction> topMarks = staff == top || timed ? new HashSet<>() : Set.of();
        Map<Integer, NativeOccurrence> selected = nativeAt(staff, bar, sections);
        for (Direction direction : own) {
            if (nativeObject(direction)) {
                NativeOccurrence occurrence = selected.get(direction.systemSource());
                if (occurrence != null && occurrence.source() == staff && occurrence.direction() == direction) {
                    result.add(direction);
                    selected.remove(direction.systemSource());
                }
            } else if (routed(direction) && span(direction) && staff == systemTop)
                result.add(direction.systemCopy(staff));
            else if (routed(direction) && !span(direction)
                    && staff == (timed ? sections.topAtEvent(bar, direction.time()) : top))
                addTopMark(result, topMarks, direction);
            else if (local(direction)) result.add(direction);
        }
        if (staff == top || staff == systemTop || timed) for (int source = 0; source < staves.size(); source++) {
            if (source == staff) continue;
            for (Direction direction : staves.get(source).get(bar).directions()) {
                if (!routed(direction) || nativeObject(direction)) continue;
                if (span(direction) && staff == systemTop) result.add(direction.systemCopy(source));
                else if (!span(direction) && staff == (timed ? sections.topAtEvent(bar, direction.time()) : top))
                    addTopMark(result, topMarks, direction.attached(-1));
            }
        }
        for (NativeOccurrence occurrence : selected.values()) result.add(occurrence.direction());
        return result;
    }

    private static void addTopMark(List<Direction> result, Set<Direction> topMarks, Direction direction) {
        // Applications often repeat a system instruction in every part. Keep
        // distinct appearances and time positions, while drawing one shared mark.
        Direction key = direction.attached(-1).withSystemRelation(SystemRelation.NONE);
        if (topMarks.add(key)) result.add(direction);
    }
}
