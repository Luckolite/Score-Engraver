package org.scoreengraver;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Instrument captions are centered between the outside staff lines of each part. */
public record PartNames(List<Part> parts) {
    public record Names(String name, String abbreviation) {
        static Names read(Element instrument) {
            return new Names(text(instrument, "longName"), text(instrument, "shortName"));
        }
    }

    public record Part(int first, int last, String name, String abbreviation, NavigableMap<Integer, Names> changes) {
        public Part(int first, int last, String name, String abbreviation) {
            this(first, last, name, abbreviation, Collections.emptyNavigableMap());
        }

        public Part {
            changes = changes.isEmpty() ? Collections.emptyNavigableMap()
                    : Collections.unmodifiableNavigableMap(new TreeMap<>(changes));
        }

        String label(int start) {
            var entry = changes.floorEntry(start);
            if (entry == null) return start == 0 ? name : abbreviation;
            return start == 0 ? entry.getValue().name : entry.getValue().abbreviation;
        }
    }

    private static final double SIZE = 2;
    private static final double CLEARANCE = 3.2;

    public PartNames { parts = List.copyOf(parts); }

    static PartNames nativeScore(Element score, Element styles, int count, Map<Element, InstrumentTrack> tracks) {
        List<Part> parts = new ArrayList<>();
        int offset = 0;
        for (Element part : children(score, "Part")) {
            int end = offset + children(part, "Staff").size();
            if (end > count) break;
            for (Element instrument : children(part, "Instrument")) {
                if (end > offset) {
                    Names names = Names.read(instrument);
                    InstrumentTrack track = tracks.get(part);
                    parts.add(new Part(offset, end - 1, names.name, names.abbreviation,
                            track == null ? Collections.emptyNavigableMap() : track.names()));
                }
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

    double indent(int first, double available) {
        double width = 0;
        for (Part part : parts) {
            String text = part.label(first);
            if (!text.isEmpty()) width = Math.max(width, TextMetrics.ems(text) * SIZE + CLEARANCE);
        }
        return Math.min(width, available * .27);
    }

    // A lone part can use a caption above the music on pocket-size pages.
    boolean above(int first, double indent) {
        if (parts.size() != 1) return false;
        String text = parts.get(0).label(first);
        return !text.isEmpty() && indent < CLEARANCE + 1.2 * TextMetrics.ems(text);
    }

    double drawAbove(List<Scene.Ink> ink, int first, double left, double right, double edge) {
        String text = parts.get(0).label(first);
        double size = Math.min(SIZE, (right - left) / TextMetrics.ems(text));
        ink.add(new Scene.Caption(Credits.Role.INSTRUMENT, text, left, edge - 1, size, Scene.Align.LEFT));
        return edge - 1 - size;
    }

    void draw(List<Scene.Ink> ink, int first, double x, double indent, double[] tops, double[] bottoms,
              java.util.BitSet visible) {
        if (indent <= CLEARANCE || above(first, indent)) return;
        for (Part part : parts) {
            String text = part.label(first);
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
