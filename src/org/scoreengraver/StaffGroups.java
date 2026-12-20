package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Staff indices are zero-based, with both endpoints included. */
final class StaffGroups {
    record Part(int first, int last) {}
    private record Open(int first, Join join, int order, String barline) {}
    private record Range(Open start, int end) {}
    private record Ordered(int order, Group group) {}

    record Grouping(List<Group> symbols, Set<Integer> joins, Set<Integer> mensurstriche) {}
    private final Set<Integer> joinedBarlines = new HashSet<>();

    static Set<Integer> nativeBarlines(List<Element> definitions, int count) {
        var joins = new HashSet<Integer>();
        for (int i = 0; i < definitions.size() && i + 1 < count; i++)
            if (number(definitions.get(i), "barLineSpan", 0) > 0) joins.add(i);
        return joins;
    }

    private final List<Group> groups = new ArrayList<>();
    private final Map<String, Part> parts = new HashMap<>();

    static List<Group> nativeGroups(List<Element> definitions, int count) {
        List<Ordered> columns = new ArrayList<>();
        for (int i = 0; i < definitions.size(); i++) {
            for (Element bracket : children(definitions.get(i), "bracket")) {
                if ("0".equals(bracket.getAttribute("visible"))) continue;
                Join join = switch (bracket.getAttribute("type")) {
                    case "0", "Normal" -> Join.BRACKET;
                    case "1", "Brace" -> Join.BRACE;
                    case "2", "Square" -> Join.SQUARE;
                    case "3", "Line" -> Join.LINE;
                    default -> null;
                };
                int span = attribute(bracket, "span", 0);
                if (join != null && span > 0 && span <= count - i)
                    columns.add(new Ordered(attribute(bracket, "col", 0), new Group(i, i + span - 1, join)));
            }
        }
        return columns.stream().sorted(Comparator.comparingInt(Ordered::order)
                .thenComparingInt(item -> item.group.last() - item.group.first())).map(Ordered::group).toList();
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

    Grouping finish(Element root) {
        Set<Integer> mensurstriche = new HashSet<>();
        Map<String, Open> pending = new HashMap<>();
        List<Range> closed = new ArrayList<>();
        int index = 0, order = 0;
        for (Element list : children(root, "part-list")) {
            for (Element entry : children(list, null)) {
                if (entry.getTagName().equals("score-part")) {
                    Part part = parts.get(entry.getAttribute("id"));
                    if (part != null) index = part.last + 1;
                } else if (entry.getTagName().equals("part-group")) {
                    String id = entry.hasAttribute("number") ? entry.getAttribute("number") : "1";
                    if (entry.getAttribute("type").equals("start")) {
                        pending.put(id, new Open(index, join(text(entry, "group-symbol")), order++,
                                text(entry, "group-barline")));
                    } else {
                        Open start = pending.remove(id);
                        if (start != null && start.first < index) closed.add(new Range(start, index));
                    }
                }
            }
        }
        // Equal spans must retain opening order even when their stops nest.
        closed.sort(Comparator.comparingInt(range -> range.start.order));
        for (Range range : closed) {
            Open start = range.start;
            if (start.join != null) groups.add(new Group(start.first, range.end - 1, start.join));
            // Inner groups may override a common barline. Only touch boundaries
            // between parts, preserving joins inside a multi-staff instrument.
            if (start.barline.isEmpty()) continue;
            for (Part part : parts.values()) {
                if (part.last < start.first || part.last >= range.end - 1) continue;
                if (start.barline.equals("yes")) joinedBarlines.add(part.last);
                else joinedBarlines.remove(part.last);
                if (start.barline.equals("Mensurstrich")) mensurstriche.add(part.last);
                else mensurstriche.remove(part.last);
            }
        }
        var symbols = groups.stream().distinct().sorted(Comparator.comparingInt(g -> g.last() - g.first())).toList();
        return new Grouping(symbols, joinedBarlines, mensurstriche);
    }

    private static int attribute(Element element, String name, int fallback) {
        String value = element.getAttribute(name);
        return value.isEmpty() ? fallback : Integer.parseInt(value);
    }

    private static Join join(String name) {
        return switch (name) {
            case "brace" -> Join.BRACE;
            case "bracket" -> Join.BRACKET;
            case "square" -> Join.SQUARE;
            case "line" -> Join.LINE;
            default -> null;
        };
    }

    /** Reuse the same column widths for the left margin and the printed symbols. */
    static final class Columns {
        private static final double BRACE_WIDTH = 1.7;
        private static final double BRACE_GAP = .45;
        private record Placement(Join join, int first, int last, double offset) {}

        private final List<Placement> placements = new ArrayList<>();
        private double width;

        Columns(List<Group> groups, int count) {
            if (groups.isEmpty()) return;
            double[] used = new double[count];
            for (Group group : groups) {
                double offset = 0;
                for (int i = group.first(); i <= group.last(); i++) offset = Math.max(offset, used[i]);
                offset += switch (group.join()) {
                    case BRACKET -> 1.2;
                    case SQUARE -> .555;
                    case LINE -> .53;
                    case BRACE -> BRACE_GAP;
                };
                placements.add(new Placement(group.join(), group.first(), group.last(), offset));
                double outer = offset + (group.join() == Join.BRACE ? BRACE_WIDTH : .4);
                java.util.Arrays.fill(used, group.first(), group.last() + 1, outer);
                width = Math.max(width, outer);
            }
        }

        // The normal instrument label inset already allows one brace.
        double labelShift() { return Math.max(0, width - (BRACE_GAP + BRACE_WIDTH)); }

        void draw(List<Scene.Ink> ink, double x, double[] tops, double[] bottoms, java.util.BitSet visible) {
            for (Placement p : placements) {
                int first = visible.nextSetBit(p.first), last = visible.previousSetBit(p.last);
                if (first < 0 || last < first || first == last && p.first != p.last) continue;
                ink.add(new Scene.Bracket(p.join, x - p.offset, tops[first], bottoms[last]));
            }
        }
    }
}
