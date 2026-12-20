package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;

/** Native line-fragment coordinates, relative to the staff and rhythmic anchors. */
final class NativeLinePositions {
    private NativeLinePositions() {}

    record Segment(double x, Double y, double endX, boolean autoplace) {}

    static double coordinate(Element point, String axis) {
        if (point == null || point.getAttribute(axis).isBlank()) return 0;
        double value = Double.parseDouble(point.getAttribute(axis));
        return Double.isFinite(value) ? value : 0;
    }

    static Segment style(Element style, String tag) {
        Element point = Xml.children(style, tag).stream().findFirst().orElse(null);
        if (point == null) return null;
        double x = coordinate(point, "x");
        return new Segment(x, coordinate(point, "y"), x, true);
    }

    static List<Segment> read(Element item, Segment fallback) {
        var result = new ArrayList<Segment>();
        for (var segment : Xml.children(item, "Segment")) {
            Element offset = Xml.children(segment, "offset").stream().findFirst().orElse(null);
            Element extension = Xml.children(segment, "off2").stream().findFirst().orElse(null);
            double x = offset == null && fallback != null ? fallback.x() : coordinate(offset, "x");
            Double y = fallback == null ? null : fallback.y();
            if (offset != null) y = coordinate(offset, "y");
            result.add(new Segment(x, y, x + coordinate(extension, "x"), Xml.number(segment, "autoplace", 1) != 0));
        }
        return List.copyOf(result);
    }
}
