package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;

/** Native line-fragment coordinates, relative to the staff and rhythmic anchors. */
final class NativeLinePositions {
    private NativeLinePositions() {}

    record Segment(double x, Double y, double endX, boolean autoplace, double endY) {
        Segment(double x, Double y, double endX, boolean autoplace) { this(x, y, endX, autoplace, y == null ? 0 : y); }
    }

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
        return read(item, fallback, false);
    }

    private static List<Segment> read(Element item, Segment fallback, boolean legacyOffset) {
        var result = new ArrayList<Segment>();
        for (var segment : Xml.children(item, "Segment")) result.add(segment(segment, fallback, legacyOffset));
        return List.copyOf(result);
    }

    static Segment segment(Element segment, Segment fallback, boolean legacyOffset) {
        Element offset = Xml.children(segment, "offset").stream().findFirst().orElse(null);
        if (offset == null && legacyOffset)
            offset = Xml.children(segment, "pos").stream().findFirst().orElse(null);
        Element extension = Xml.children(segment, "off2").stream().findFirst().orElse(null);
        double x = offset == null && fallback != null ? fallback.x() : coordinate(offset, "x");
        Double y = fallback == null ? null : fallback.y();
        if (offset != null) y = coordinate(offset, "y");
        return new Segment(x, y, x + coordinate(extension, "x"), Xml.number(segment, "autoplace", 1) != 0,
                (y == null ? 0 : y) + coordinate(extension, "y"));
    }

    static Score.Extension.NativePositions extension(Element item, LabelPlacement fallback, double verticalCorrection) {
        return extension(item, fallback, verticalCorrection, verticalCorrection);
    }

    static Score.Extension.NativePositions extension(Element item, LabelPlacement fallback,
                                                     double firstCorrection, double continuationCorrection) {
        var defaults = new Segment(fallback.x(), fallback.staffY(), fallback.x(), fallback.automatic());
        var segments = new ArrayList<Score.Extension.NativePosition>();
        for (Segment segment : read(item, defaults, true))
            segments.add(extensionPosition(segment, fallback, segments.isEmpty() ? firstCorrection : continuationCorrection));
        return new Score.Extension.NativePositions(extensionPosition(defaults, fallback, firstCorrection),
                extensionPosition(defaults, fallback, continuationCorrection), segments);
    }

    private static Score.Extension.NativePosition extensionPosition(Segment segment, LabelPlacement fallback,
                                                                    double verticalCorrection) {
        Double y = segment.y() == null ? null : segment.y() + verticalCorrection;
        var position = new LabelPlacement(fallback.measureX(), y, segment.x(), fallback.y(),
                fallback.align(), fallback.vertical(), fallback.staffBottom(), segment.autoplace(), fallback.minimumDistance());
        return new Score.Extension.NativePosition(position, segment.endX());
    }
}
