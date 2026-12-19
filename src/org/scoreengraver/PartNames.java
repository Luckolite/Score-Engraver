package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Instrument captions are centered between the outside staff lines of each part. */
public record PartNames(List<Part> parts) {
    public record Part(int first, int last, String name, String abbreviation) {}
    private static final double SIZE = 2;
    private static final double CLEARANCE = 3.2;

    public PartNames { parts = List.copyOf(parts); }

    static PartNames nativeScore(Element score, Element styles, int count) {
        List<Part> parts = new ArrayList<>();
        int offset = 0;
        for (Element part : children(score, "Part")) {
            int end = offset + children(part, "Staff").size();
            if (end > count) break;
            for (Element instrument : children(part, "Instrument")) {
                if (end > offset) parts.add(new Part(offset, end - 1, text(instrument, "longName"),
                        text(instrument, "shortName")));
                break;
            }
            offset = end;
        }
        if (parts.size() == 1 && offset == count) {
            boolean hide = score.getParentNode() instanceof Element root && root.getAttribute("version").startsWith("2.");
            for (Element style : children(styles, "Style"))
                hide = number(style, "hideInstrumentNameIfOneInstrument", hide ? 1 : 0) != 0;
            if (hide) parts.clear();
        }
        return new PartNames(parts);
    }

    static PartNames musicXml(Element root, Map<String, StaffGroups.Part> bounds) {
        List<Part> parts = new ArrayList<>();
        for (Element list : children(root, "part-list"))
            for (Element part : children(list, "score-part")) {
                var range = bounds.get(part.getAttribute("id"));
                if (range != null)
                    parts.add(new Part(range.first(), range.last(), visible(part, "part-name"),
                            visible(part, "part-abbreviation")));
            }
        return new PartNames(parts);
    }

    private static String visible(Element part, String field) {
        for (Element node : children(part, field))
            if (!"no".equals(node.getAttribute("print-object"))) return node.getTextContent().strip();
        return "";
    }

    double indent(boolean first, double available) {
        double width = 0;
        for (Part part : parts) {
            String text = first ? part.name : part.abbreviation;
            if (!text.isEmpty()) width = Math.max(width, TextMetrics.ems(text) * SIZE + CLEARANCE);
        }
        return Math.min(width, available * .27);
    }

    void draw(List<Scene.Ink> ink, boolean first, double x, double indent, double[] tops, double[] bottoms,
              java.util.BitSet visible) {
        if (indent <= CLEARANCE) return;
        for (Part part : parts) {
            String text = first ? part.name : part.abbreviation;
            if (text.isEmpty()) continue;
            double size = Math.min(SIZE, (indent - CLEARANCE) / TextMetrics.ems(text));
            int start = visible.nextSetBit(part.first), end = visible.previousSetBit(part.last);
            if (start < 0 || end < start) continue;
            double middle = (tops[start] + bottoms[end]) / 2;
            ink.add(new Scene.Caption(Credits.Role.INSTRUMENT, text, x - CLEARANCE,
                    middle + size * .32, size, Scene.Align.RIGHT));
        }
    }
}
