package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Staff indices are zero-based, with both endpoints included. */
final class StaffGroups {
    record Part(int first, int last) {}
    private record Open(int first, Join join) {}

    final java.util.Set<Integer> joinedBarlines = new java.util.HashSet<>();

    static java.util.Set<Integer> nativeBarlines(List<Element> definitions, int count) {
        var joins = new java.util.HashSet<Integer>();
        for (int i = 0; i < definitions.size() && i + 1 < count; i++)
            if (number(definitions.get(i), "barLineSpan", 0) > 0) joins.add(i);
        return joins;
    }

    private final List<Group> groups = new ArrayList<>();
    private final Map<String, Part> parts = new HashMap<>();

    static List<Group> nativeGroups(List<Element> definitions, int count) {
        List<Group> groups = new ArrayList<>();
        for (int i = 0; i < definitions.size(); i++) {
            for (Element bracket : children(definitions.get(i), "bracket")) {
                if ("0".equals(bracket.getAttribute("visible"))) continue;
                Join join = switch (bracket.getAttribute("type")) {
                    case "0", "Normal" -> Join.BRACKET;
                    case "1", "Brace" -> Join.BRACE;
                    case "2", "Line" -> Join.LINE;
                    default -> null;
                };
                int span = attribute(bracket, "span", 0);
                if (join != null && span > 0 && span <= count - i)
                    groups.add(new Group(i, i + span - 1, join));
            }
        }
        return groups;
    }

    void part(Element part, int offset, int count) {
        parts.put(part.getAttribute("id"), new Part(offset, offset + count - 1));
        if (count < 2) return;
        for (int i = offset; i < offset + count - 1; i++) joinedBarlines.add(i);
        for (Element measure : children(part, "measure")) {
            for (Element attributes : children(measure, "attributes")) {
                for (Element symbol : children(attributes, "part-symbol")) {
                    Join join = join(symbol.getTextContent().strip());
                    int first = attribute(symbol, "top-staff", 1);
                    int last = attribute(symbol, "bottom-staff", count);
                    if (join != null && first >= 1 && last >= first && last <= count)
                        groups.add(new Group(offset + first - 1, offset + last - 1, join));
                    return;
                }
            }
        }
        groups.add(new Group(offset, offset + count - 1, Join.BRACE));
    }

    PartNames names(Element root) { return PartNames.musicXml(root, parts); }

    List<Group> finish(Element root) {
        Map<String, Open> pending = new HashMap<>();
        int index = 0;
        for (Element list : children(root, "part-list")) {
            for (Element entry : children(list, null)) {
                if (entry.getTagName().equals("score-part")) {
                    Part part = parts.get(entry.getAttribute("id"));
                    if (part != null) index = part.last + 1;
                } else if (entry.getTagName().equals("part-group")) {
                    String id = entry.getAttribute("number");
                    if (entry.getAttribute("type").equals("start")) {
                        pending.put(id, new Open(index, join(text(entry, "group-symbol"))));
                    } else {
                        Open start = pending.remove(id);
                        if (start != null && start.join != null && start.first < index)
                            groups.add(new Group(start.first, index - 1, start.join));
                    }
                }
            }
        }
        return groups.stream().distinct().toList();
    }

    private static int attribute(Element element, String name, int fallback) {
        String value = element.getAttribute(name);
        return value.isEmpty() ? fallback : Integer.parseInt(value);
    }

    private static Join join(String name) {
        return switch (name) {
            case "brace" -> Join.BRACE;
            case "bracket", "square" -> Join.BRACKET;
            case "line" -> Join.LINE;
            default -> null;
        };
    }

    static void draw(List<Group> groups, List<Scene.Ink> ink, double x, double[] tops, double[] bottoms,
                     java.util.BitSet visible) {
        if (groups.isEmpty()) return;
        double[] used = new double[tops.length];
        for (Group group : groups.stream().sorted(Comparator.comparingInt(g -> g.last() - g.first())).toList()) {
            int first = visible.nextSetBit(group.first()), last = visible.previousSetBit(group.last());
            if (first < 0 || last < first || first == last && group.first() != group.last()) continue;
            double offset = 0;
            for (int i = group.first(); i <= group.last(); i++) offset = Math.max(offset, used[i]);
            double gap = group.join() == Join.BRACKET ? 1.2 : .45;
            ink.add(new Scene.Bracket(group.join(), x - offset - gap, tops[first], bottoms[last]));
            for (int i = group.first(); i <= group.last(); i++)
                used[i] = offset + gap + (group.join() == Join.BRACE ? 1.7 : .4);
        }
    }
}
