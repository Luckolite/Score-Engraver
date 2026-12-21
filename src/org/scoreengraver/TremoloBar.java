package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.Offset;
import static org.scoreengraver.Scene.TremoloBarStroke;
import static org.scoreengraver.Xml.*;

/** A native whammy-bar pitch contour in staff spaces, following its authored control points. */
public record TremoloBar(List<Offset> points, double width, int argb, Offset offset) {
    private static final double NATIVE_UNITS_PER_MM = 1200 / 25.4;

    public TremoloBar {
        points = List.copyOf(points);
        if (points.size() < 2 || !Double.isFinite(width) || width <= 0 || offset == null)
            throw new IllegalArgumentException("Invalid tremolo bar contour");
    }

    static TremoloBar nativeScore(Element item, Paper paper) {
        if (number(item, "visible", 1) == 0) return null;
        double mag = decimal(item, "mag", 1);
        double width = decimal(item, "lineWidth", .12);
        if (!Double.isFinite(mag) || mag <= 0) mag = 1;
        if (!Double.isFinite(width) || width <= 0) width = .12;
        double advance = mag / (NATIVE_UNITS_PER_MM * paper.spaceMm());
        List<Offset> points = new ArrayList<>();
        for (Element point : children(item, "point")) {
            try {
                double t = Double.parseDouble(point.getAttribute("time"));
                double pitch = Double.parseDouble(point.getAttribute("pitch"));
                double x = t * advance;
                if (Double.isFinite(x) && Double.isFinite(pitch)) points.add(new Offset(x, -pitch / 50));
            } catch (NumberFormatException ignored) { }
        }
        if (points.size() < 2) return null;
        var position = LabelPlacement.nativeItem(item);
        return new TremoloBar(points, width, NoteColors.nativeColor(item, NoteColors.BLACK),
                new Offset(position.x(), position.y()));
    }

    double left() { return points.stream().mapToDouble(Offset::x).min().orElse(0) - width / 2; }
    double right() { return points.stream().mapToDouble(Offset::x).max().orElse(0) + width / 2; }
    double top() { return points.stream().mapToDouble(Offset::y).min().orElse(0) - width / 2; }
    double bottom() { return points.stream().mapToDouble(Offset::y).max().orElse(0) + width / 2; }

    TremoloBar staffCoordinates(double scale) {
        if (scale == 1) return this;
        // Native control-point time uses page units. The pitch axis and the stroke follow staff size.
        var local = points.stream().map(p -> new Offset(p.x() / scale, p.y())).collect(JavaCompat.immutableList());
        return new TremoloBar(local, width, argb, offset);
    }

    TremoloBarStroke place(double noteCenter, double staffTop) {
        return new TremoloBarStroke(noteCenter - .65 + offset.x(), staffTop - 3 + offset.y(), this);
    }

    static void draw(Drawing out, TremoloBarStroke stroke) {
        var graph = stroke.graph();
        if (graph.argb != NoteColors.BLACK) out.color(graph.argb);
        out.begin("TremoloBar", graph.width, false, StrokePattern.SOLID);
        var first = graph.points.get(0);
        out.move(stroke.x() + first.x(), stroke.y() + first.y());
        for (int i = 1; i < graph.points.size(); i++) {
            var point = graph.points.get(i);
            out.line(stroke.x() + point.x(), stroke.y() + point.y());
        }
        out.end();
        if (graph.argb != NoteColors.BLACK) out.restore();
    }
}
