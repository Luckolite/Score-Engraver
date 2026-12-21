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
    record Named(int first, int last, Element definition) {}
    private record Open(int first, Join join, int order, String barline, Element definition) {}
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
    private final List<Named> namedGroups = new ArrayList<>();

    static List<Group> nativeGroups(List<Element> definitions, int count, Element styles, boolean legacy) {
        double braceGap = legacy ? .313 : Join.BRACE.gap;
        double bracketWidth = Join.BRACKET.width(2), bracketGap = Join.BRACKET.gap;
        for (var style : children(styles, "Style")) {
            // Keep the modern brace's optical bearing outside the requested gap.
            if (has(style, "akkoladeBarDistance"))
                braceGap = decimal(style, "akkoladeBarDistance", 0) + (legacy ? 0 : .006);
            bracketWidth = decimal(style, "bracketWidth", bracketWidth);
            bracketGap = decimal(style, "bracketDistance", bracketGap);
        }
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
                if (join == null || span <= 0 || span > count - i) continue;
                int last = i + span - 1;
                Group group = switch (join) {
                    case BRACE -> new Group(i, last, join, legacy ? 1.367 : join.width(span), braceGap);
                    case BRACKET -> new Group(i, last, join, bracketWidth, bracketGap);
                    default -> new Group(i, last, join);
                };
                columns.add(new Ordered(attribute(bracket, "col", 0), group));
            }
        }
        return columns.stream().sorted(Comparator.comparingInt(Ordered::order)
                .thenComparingInt(item -> item.group.last() - item.group.first())).map(Ordered::group).collect(JavaCompat.immutableList());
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

    PartNames names(Element root) { return PartNames.musicXml(root, parts, namedGroups); }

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
                                text(entry, "group-barline"), entry));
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
            Element definition = start.definition;
            if (has(definition, "group-name") || has(definition, "group-abbreviation")
                    || has(definition, "group-name-display") || has(definition, "group-abbreviation-display"))
                namedGroups.add(new Named(start.first, range.end - 1, definition));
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
        for (Element defaults : children(root, "defaults"))
            for (Element appearance : children(defaults, "appearance"))
                for (Element line : children(appearance, "line-width"))
                    if ("bracket".equals(line.getAttribute("type"))) {
                        double width = Double.parseDouble(line.getTextContent().strip()) / 10;
                        if (width > 0 && Double.isFinite(width))
                            groups.replaceAll(g -> g.join() == Join.BRACKET
                                    ? new Group(g.first(), g.last(), g.join(), width, g.gap()) : g);
                    }
        var symbols = groups.stream().distinct().sorted(Comparator.comparingInt(g -> g.last() - g.first())).collect(JavaCompat.immutableList());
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
        private record Placement(Group group, double offset) {}

        private final List<Placement> placements = new ArrayList<>();
        private double width;

        Columns(List<Group> groups, int count) {
            if (groups.isEmpty()) return;
            double[] used = new double[count];
            for (Group group : groups) {
                double offset = 0;
                for (int i = group.first(); i <= group.last(); i++) offset = Math.max(offset, used[i]);
                offset += group.gap();
                double axis = group.join() == Join.BRACE ? offset : offset + group.width() / 2;
                placements.add(new Placement(group, axis));
                double outer = offset + group.width();
                java.util.Arrays.fill(used, group.first(), group.last() + 1, outer);
                width = Math.max(width, outer);
            }
        }

        // Labels sit outside every bracket; unlabeled systems can use the margin.
        double labelShift(boolean named) { return named ? width : Math.max(0, width - 2.15); }

        double numberLimit(int staff, double systemLeft, double staffEdge, Expressions.Range label,
                           java.util.BitSet visible, boolean below, double gap) {
            double limit = below ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
            for (Placement p : placements) {
                var group = p.group;
                if (group.join() != Join.BRACKET) continue;
                int first = visible.nextSetBit(group.first()), last = visible.previousSetBit(group.last());
                if (first < 0 || last < first || first == last && group.first() != group.last()
                        || staff != (below ? last : first)) continue;
                var hook = SmuflGlyphs.find(below ? 0xe004 : 0xe003);
                double left = systemLeft - p.offset - group.width() / 2 + hook.left();
                if (label.left() < left + hook.width() && label.right() > left) {
                    if (below) limit = Math.max(limit, staffEdge + .5 + hook.descent() + gap);
                    else limit = Math.min(limit, staffEdge - .5 + hook.descent() - hook.height() - gap);
                }
            }
            return limit;
        }

        void draw(List<Scene.Ink> ink, double x, double[] tops, double[] bottoms, java.util.BitSet visible) {
            for (Placement p : placements) {
                var group = p.group;
                int first = visible.nextSetBit(group.first()), last = visible.previousSetBit(group.last());
                if (first < 0 || last < first || first == last && group.first() != group.last()) continue;
                ink.add(new Scene.Bracket(group.join(), x - p.offset, tops[first], bottoms[last], group.width()));
            }
        }
    }
}
