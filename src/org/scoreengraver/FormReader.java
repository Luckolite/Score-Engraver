package org.scoreengraver;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.w3c.dom.Element;
import static org.scoreengraver.Form.*;
import static org.scoreengraver.Xml.*;

/** Merge redundant per-part markings into score-wide boundaries. */
final class FormReader {
    private final Map<Integer, Integer> rests = new TreeMap<>();
    private final Set<Integer> symbolBars = new HashSet<>();
    private MultiRestStyle restStyle = MultiRestStyle.DEFAULT;
    private final Set<Integer> hiddenBarlines = new HashSet<>();

    void hideBarlines(int staff) { hiddenBarlines.add(staff); }

    void rest(int bar, int length) {
        if (bar >= 0 && length > 0) rests.merge(bar, length, Math::min);
    }

    private final Map<BarlineStyle.Repeat, BarlineStyle.Wing> wings = new HashMap<>();
    private final Map<Integer, Map<Integer, Rule>> authored = new HashMap<>();
    private int staffCount;
    private final Map<Integer, List<Form.InlineRule>> inlineRules = new HashMap<>();
    private final Map<Integer, Rule> rules = new HashMap<>();
    private final Set<Integer> restBreaks = new HashSet<>();
    private final Set<Integer> forwards = new HashSet<>();
    private final Map<Integer, Ending> endings = new TreeMap<>();
    private final List<Ending> scopedEndings = new java.util.ArrayList<>();
    private record Start(int bar, String label, Element mark) {}
    private final EndingStyle.Defaults voltas;

    FormReader(EndingStyle.Defaults voltas) {
        this.voltas = voltas;
    }

    Form finish(int count, BarlineStyle strokes) {
        return finish(count, true, false, strokes.withWings(wings));
    }

    private Form finish(int count, boolean keyWarnings, boolean meterWarnings, BarlineStyle strokes) {
        rules.putIfAbsent(count, Rule.FINAL);
        // The widest written rule reserves a shared column. Keep the actual
        // markings local when different parts use different strokes.
        if (staffCount > 1) {
            for (var entry : authored.entrySet()) {
                int at = entry.getKey();
                if (at == 0 || rules.get(at) == Rule.BACKWARD || forwards.contains(at)) continue;
                var parts = entry.getValue();
                Rule fallback = at == count ? Rule.FINAL : Rule.SINGLE;
                Rule widest = parts.size() == staffCount ? Rule.NONE : fallback;
                for (Rule mark : parts.values())
                    if (strokes.width(mark) > strokes.width(widest)) widest = mark;
                rules.put(at, widest);
                for (int staff = 0; staff < staffCount; staff++) parts.putIfAbsent(staff, fallback);
            }
        }
        authored.entrySet().removeIf(e -> e.getValue().values().stream().allMatch(r -> r == rules.get(e.getKey()))
                || rules.get(e.getKey()) == Rule.BACKWARD || forwards.contains(e.getKey()) || e.getKey() == 0);
        return new Form(rules, forwards, allEndings(), rests,
                keyWarnings, meterWarnings, hiddenBarlines, strokes, authored, restStyle.withSymbols(symbolBars), inlineRules);
    }

    private List<Ending> allEndings() {
        if (scopedEndings.isEmpty()) return List.copyOf(endings.values());
        List<Ending> result = new java.util.ArrayList<>(endings.values());
        for (Ending scoped : scopedEndings) {
            int match = -1;
            for (int i = 0; i < result.size(); i++) {
                var candidate = result.get(i);
                if (candidate.sameSpan(scoped) && candidate.style().equals(scoped.style())) {
                    match = i;
                    break;
                }
            }
            if (match < 0) result.add(scoped);
            else {
                var candidate = result.get(match);
                result.set(match, candidate.withRoute(candidate.route().merge(scoped.route())));
            }
        }
        result.sort(java.util.Comparator.comparingInt(Ending::first).thenComparingInt(Ending::end));
        return List.copyOf(result);
    }

    private enum DoubleRule {
        NEVER, ALWAYS, WARNING;

        static DoubleRule read(Element style, String tag, DoubleRule fallback) {
            return switch (number(style, tag, -1)) {
                case 0 -> NEVER;
                case 1 -> ALWAYS;
                case 2 -> WARNING;
                default -> fallback;
            };
        }
    }

    Form nativeForm(List<List<Score.Bar>> staves, Element styles, boolean legacy) {
        staffCount = staves.size();
        restStyle = MultiRestStyle.nativeScore(styles);
        DoubleRule key = DoubleRule.WARNING, meter = DoubleRule.NEVER;
        for (Element style : children(styles, "Style")) {
            key = DoubleRule.read(style, "keySigCourtesyBarlineMode", key);
            meter = DoubleRule.read(style, "timeSigCourtesyBarlineMode", meter);
        }
        // Unconditional rules belong to the measure boundary. Warning-only
        // rules depend on the eventual system breaks and printed signs.
        if (key == DoubleRule.ALWAYS || meter == DoubleRule.ALWAYS) {
            for (var staff : staves) for (int i = 1; i < staff.size(); i++) {
                var prev = staff.get(i - 1).closing();
                var next = staff.get(i).opening();
                if (key == DoubleRule.ALWAYS && !prev.key().sameKey(next.key())
                        || meter == DoubleRule.ALWAYS && !prev.meter().equals(next.meter()))
                    rules.putIfAbsent(i, Rule.DOUBLE);
            }
        }
        Form form = finish(staves.isEmpty() ? 0 : staves.get(0).size(),
                key == DoubleRule.WARNING, meter == DoubleRule.WARNING, BarlineStyle.nativeScore(styles, legacy));
        // Older documents include display measures with explicit counts.
        if (staves.isEmpty() || !rests.isEmpty()) return form;
        for (Element style : children(styles, "Style")) {
            if (number(style, "createMultiMeasureRests", 0) == 0) continue;
            int minimum = Math.max(1, number(style, "minEmptyMeasures", 2));
            return RestGroups.infer(staves, form, minimum, restBreaks);
        }
        return form;
    }

    void musicXml(Element part, int firstStaff, int count) {
        staffCount = firstStaff + count;
        int bar = 0;
        int afterRest = -1;
        Map<String, Start> open = new HashMap<>();
        for (Element measure : children(part, "measure")) {
            int length = 0;
            for (Element attributes : children(measure, "attributes"))
                for (Element style : children(attributes, "measure-style"))
                    for (Element item : children(style, "multiple-rest")) {
                        String value = item.getTextContent().strip();
                        if (!value.isEmpty()) length = Integer.parseInt(value);
                        if ("yes".equals(item.getAttribute("use-symbols"))) symbolBars.add(bar);
                    }
            if (length > 0) {
                rest(bar, length);
                afterRest = bar + length;
            } else if (bar == afterRest && has(measure, "direction")) {
                // MusicXML omits the one-bar count when a section mark divides
                // the last silent bar from the preceding multiple rest.
                for (Element note : children(measure, "note"))
                    for (Element silence : children(note, "rest"))
                        if ("yes".equals(silence.getAttribute("measure"))) rest(bar, 1);
            }
            for (Element line : children(measure, "barline")) {
                String side = line.getAttribute("location");
                if (side.equals("middle")) continue;
                int at = side.equals("left") ? bar : bar + 1;
                style(at, text(line, "bar-style"), firstStaff, count);
                for (Element repeat : children(line, "repeat")) {
                    boolean forward = "forward".equals(repeat.getAttribute("direction"));
                    if (forward) forwards.add(at);
                    else if ("backward".equals(repeat.getAttribute("direction"))) rules.put(at, Rule.BACKWARD);
                    else continue;
                    var wing = switch (repeat.getAttribute("winged")) {
                        case "straight" -> BarlineStyle.Wing.STRAIGHT;
                        case "curved" -> BarlineStyle.Wing.CURVED;
                        case "double-straight" -> BarlineStyle.Wing.DOUBLE_STRAIGHT;
                        case "double-curved" -> BarlineStyle.Wing.DOUBLE_CURVED;
                        default -> BarlineStyle.Wing.NONE;
                    };
                    if (wing != BarlineStyle.Wing.NONE)
                        wings.putIfAbsent(new BarlineStyle.Repeat(at, forward), wing);
                }
                for (Element mark : children(line, "ending")) {
                    String number = mark.getAttribute("number");
                    String type = mark.getAttribute("type");
                    if ("start".equals(type)) {
                        String label = mark.getTextContent().strip();
                        open.put(number, new Start(at, label.isEmpty() ? number : label, mark));
                    } else {
                        Start start = open.remove(number);
                        if (start != null && at > start.bar && !"no".equals(start.mark.getAttribute("print-object"))
                                && !"no".equals(mark.getAttribute("print-object"))) {
                            String system = start.mark.hasAttribute("system") ? start.mark.getAttribute("system")
                                    : mark.getAttribute("system");
                            ending(start.bar, at, start.label, type.equals("stop"), voltas.ending(start.mark, mark),
                                    EndingRoute.musicXml(system, firstStaff));
                        }
                    }
                }
            }
            bar++;
        }
    }

    void nativeMeasure(Element measure, int bar, int staff, Score.Bar parsed, List<Form.InlineRule> marks) {
        if (number(measure, "breakMultiMeasureRest", 0) != 0) restBreaks.add(bar);
        if (has(measure, "startRepeat")) forwards.add(bar);
        if (has(measure, "endRepeat")) rules.put(bar + 1, Rule.BACKWARD);
        Score.Time end = parsed.events().stream().map(e -> e.onset().plus(e.duration()))
                .max(Score.Time::compareTo).orElse(Score.Time.ZERO);
        for (var mark : marks) {
            if (mark.time().compareTo(end) >= 0) boundary(bar + 1, mark);
            else if (mark.time().equals(Score.Time.ZERO)) boundary(bar, mark);
            else inline(bar, mark);
        }
        nativeLayer(measure, bar);
        var voices = children(measure, "voice");
        if (!voices.isEmpty())
            for (Element line : children(measure, "BarLine")) boundary(bar + 1, nativeInline(line, staff, end));
        for (Element layer : voices) nativeLayer(layer, bar);
    }

    private void boundary(int at, Form.InlineRule mark) {
        if (mark == null) return;
        if (mark.forward()) forwards.add(at);
        if (mark.backward()) rules.put(at, Rule.BACKWARD);
        else if (!mark.forward()) style(at, mark.rule(), mark.staff(), 1);
    }

    static Form.InlineRule nativeInline(Element line, int staff, Score.Time time) {
        if (number(line, "visible", 1) == 0) return new Form.InlineRule(staff, time, Rule.NONE);
        return switch (text(line, "subtype")) {
            case "start-repeat" -> new Form.InlineRule(staff, time, Rule.NONE, true, false);
            case "end-repeat" -> new Form.InlineRule(staff, time, Rule.NONE, false, true);
            case "end-start-repeat" -> new Form.InlineRule(staff, time, Rule.NONE, true, true);
            default -> {
                Rule rule = nativeRule(line);
                yield rule == null ? null : new Form.InlineRule(staff, time, rule);
            }
        };
    }

    private static Rule nativeRule(Element line) {
        String type = text(line, "subtype");
        if (type.isEmpty() || type.equals("normal")) {
            type = "normal";
            int from = number(line, "spanFromOffset", 0), to = number(line, "spanToOffset", 0);
            if (from == 2 && to == -2) type = "short";
            if (from == -1 && to == -7) type = "tick";
        }
        return rule(type);
    }

    private void nativeLayer(Element layer, int bar) {
        for (Element span : children(layer, "Spanner")) {
            if (!"Volta".equals(span.getAttribute("type"))) continue;
            for (Element volta : children(span, "Volta")) {
                if (number(volta, "visible", 1) == 0) continue;
                String label = text(volta, "beginText");
                if (label.isEmpty()) label = text(volta, "endings");
                int length = 1;
                for (Element next : children(span, "next"))
                    for (Element location : children(next, "location"))
                        length = Math.max(1, number(location, "measures", 1));
                ending(bar, bar + length, label, number(volta, "endHookType", 0) != 0, voltas.volta(volta));
            }
        }
    }

    private void ending(int bar, int end, String label, boolean closed, EndingStyle style) {
        ending(bar, end, label, closed, style, EndingRoute.LEGACY);
    }

    private void ending(int bar, int end, String label, boolean closed, EndingStyle style, EndingRoute route) {
        if (label.matches("[0-9, ]+")) label += ".";
        var ending = new Ending(bar, end, label, closed, style, route);
        if (route.equals(EndingRoute.LEGACY)) endings.putIfAbsent(bar, ending);
        else scopedEndings.add(ending);
    }

    static Rule rule(String style) {
        return switch (style) {
            case "light-light", "double" -> Rule.DOUBLE;
            case "light-heavy", "end" -> Rule.FINAL;
            case "heavy-light", "reverse-end" -> Rule.REVERSE;
            case "heavy" -> Rule.HEAVY;
            case "heavy-heavy", "double-heavy" -> Rule.HEAVY_DOUBLE;
            case "none" -> Rule.NONE;
            case "regular", "normal" -> Rule.SINGLE;
            case "dashed", "broken" -> Rule.DASHED;
            case "dotted" -> Rule.DOTTED;
            case "short" -> Rule.SHORT;
            case "tick" -> Rule.TICK;
            default -> null;
        };
    }

    void inline(int bar, Form.InlineRule rule) {
        if (!rule.repeat() && rule.rule() == Rule.NONE) return;
        var marks = inlineRules.computeIfAbsent(bar, key -> new java.util.ArrayList<>());
        for (int i = 0; i < marks.size(); i++) {
            var prior = marks.get(i);
            if (prior.staff() != rule.staff() || !prior.time().equals(rule.time())) continue;
            Rule combined = prior.rule() == Rule.NONE ? rule.rule() : prior.rule();
            marks.set(i, new Form.InlineRule(rule.staff(), rule.time(), combined,
                    prior.forward() || rule.forward(), prior.backward() || rule.backward()));
            return;
        }
        marks.add(rule);
    }

    private void style(int at, String style, int firstStaff, int count) {
        style(at, rule(style), firstStaff, count);
    }

    private void style(int at, Rule rule, int firstStaff, int count) {
        if (rule == null) return;
        rules.putIfAbsent(at, rule);
        var parts = authored.computeIfAbsent(at, k -> new HashMap<>());
        for (int i = 0; i < count; i++) parts.putIfAbsent(firstStaff + i, rule);
    }
}
