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
    private final Set<Integer> hiddenBarlines = new HashSet<>();

    void hideBarlines(int staff) { hiddenBarlines.add(staff); }

    void rest(int bar, int length) {
        if (bar >= 0 && length > 0) rests.merge(bar, length, Math::min);
    }

    private final Map<Integer, Rule> rules = new HashMap<>();
    private final Set<Integer> restBreaks = new HashSet<>();
    private final Set<Integer> forwards = new HashSet<>();
    private final Map<Integer, Ending> endings = new TreeMap<>();
    private record Start(int bar, String label) {}

    Form finish(int count, BarlineStyle strokes) {
        return finish(count, true, false, strokes);
    }

    private Form finish(int count, boolean keyWarnings, boolean meterWarnings, BarlineStyle strokes) {
        rules.putIfAbsent(count, Rule.FINAL);
        return new Form(rules, forwards, endings.values().stream().toList(), rests,
                keyWarnings, meterWarnings, hiddenBarlines, strokes);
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

    void musicXml(Element part) {
        int bar = 0;
        int afterRest = -1;
        Map<String, Start> open = new HashMap<>();
        for (Element measure : children(part, "measure")) {
            int length = 0;
            for (Element attributes : children(measure, "attributes"))
                for (Element style : children(attributes, "measure-style"))
                    length = number(style, "multiple-rest", length);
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
                style(at, text(line, "bar-style"));
                for (Element repeat : children(line, "repeat")) {
                    if ("forward".equals(repeat.getAttribute("direction"))) forwards.add(at);
                    if ("backward".equals(repeat.getAttribute("direction"))) rules.put(at, Rule.BACKWARD);
                }
                for (Element mark : children(line, "ending")) {
                    String number = mark.getAttribute("number");
                    String type = mark.getAttribute("type");
                    if ("start".equals(type)) {
                        String label = mark.getTextContent().strip();
                        open.put(number, new Start(at, label.isEmpty() ? number : label));
                    } else {
                        Start start = open.remove(number);
                        if (start != null && at > start.bar)
                            ending(start.bar, at, start.label, type.equals("stop"));
                    }
                }
            }
            bar++;
        }
    }

    void nativeMeasure(Element measure, int bar) {
        if (number(measure, "breakMultiMeasureRest", 0) != 0) restBreaks.add(bar);
        if (has(measure, "startRepeat")) forwards.add(bar);
        if (has(measure, "endRepeat")) rules.put(bar + 1, Rule.BACKWARD);
        nativeLayer(measure, bar);
        for (Element layer : children(measure, "voice")) nativeLayer(layer, bar);
    }

    private void nativeLayer(Element layer, int bar) {
        for (Element line : children(layer, "BarLine")) style(bar + 1, text(line, "subtype"));
        for (Element span : children(layer, "Spanner")) {
            if (!"Volta".equals(span.getAttribute("type"))) continue;
            for (Element volta : children(span, "Volta")) {
                String label = text(volta, "beginText");
                if (label.isEmpty()) label = text(volta, "endings");
                int length = 1;
                for (Element next : children(span, "next"))
                    for (Element location : children(next, "location"))
                        length = Math.max(1, number(location, "measures", 1));
                ending(bar, bar + length, label, number(volta, "endHookType", 0) != 0);
            }
        }
    }

    private void ending(int bar, int end, String label, boolean closed) {
        if (label.matches("[0-9, ]+")) label += ".";
        endings.putIfAbsent(bar, new Ending(bar, end, label, closed));
    }

    private void style(int at, String style) {
        Rule rule = switch (style) {
            case "light-light", "double" -> Rule.DOUBLE;
            case "light-heavy", "end" -> Rule.FINAL;
            case "heavy-light", "reverse-end" -> Rule.REVERSE;
            case "heavy" -> Rule.HEAVY;
            case "heavy-heavy", "double-heavy" -> Rule.HEAVY_DOUBLE;
            case "none" -> Rule.NONE;
            case "regular", "normal" -> Rule.SINGLE;
            default -> null;
        };
        if (rule != null) rules.putIfAbsent(at, rule);
    }
}
