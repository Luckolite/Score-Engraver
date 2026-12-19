package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.Offset;
import static org.scoreengraver.Scene.Curve;
import static org.scoreengraver.Xml.*;

/** User offsets of the four cubic points of a native slur fragment, in staff spaces. */
public record SlurPlacement(Map<Integer, Segment> segments) {
    public static final SlurPlacement NONE = new SlurPlacement(Map.of());

    public record Segment(Offset start, Offset left, Offset right, Offset end, Offset shift) {}

    public SlurPlacement {
        segments = Map.copyOf(segments);
    }

    static SlurPlacement nativeScore(Element definition, boolean legacy) {
        var result = new HashMap<Integer, Segment>();
        for (Element element : children(definition, "SlurSegment")) {
            String raw = element.getAttribute("no");
            int index = raw.isEmpty() ? 0 : Integer.parseInt(raw);
            if (index < 0) continue;
            Offset shift = point(element, "offset");
            if (legacy && !has(element, "offset")) shift = point(element, "pos");
            result.put(index, new Segment(point(element, "o1"), point(element, "o2"),
                    point(element, "o3"), point(element, "o4"), shift));
        }
        return result.isEmpty() ? NONE : new SlurPlacement(result);
    }

    private static Offset point(Element parent, String tag) {
        var points = children(parent, tag);
        if (points.isEmpty()) return Offset.ZERO;
        Element p = points.get(0);
        String x = p.getAttribute("x"), y = p.getAttribute("y");
        return new Offset(x.isEmpty() ? 0 : Double.parseDouble(x), y.isEmpty() ? 0 : Double.parseDouble(y));
    }

    Curve apply(Curve curve, int index, double scale) {
        Segment placement = segments.get(index);
        if (placement == null) return curve;
        double x = curve.x() + scale * placement.start.x();
        double y = curve.y() + scale * placement.start.y();
        double endX = curve.endX() + scale * placement.end.x();
        double endY = curve.endY() + scale * placement.end.y();
        if (endX <= x + .1) {
            // The renderer needs left-to-right control points. A saved offset may
            // reverse the tips after a different automatic line-breaking decision.
            x = curve.x();
            endX = curve.endX();
        }
        double span = endX - x;
        double arm = curve.arm() * span / (curve.endX() - curve.x());
        double rightArm = curve.rightArm() * span / (curve.endX() - curve.x());
        double a = Math.max(span * .01, arm + scale * placement.left.x());
        double b = Math.max(span * .01, rightArm - scale * placement.right.x());
        double limit = span * .98;
        if (a + b > limit) {
            double ratio = limit / (a + b);
            a *= ratio;
            b *= ratio;
        }
        // The user edits the control point itself, independently of the line between tips.
        double leftLift = curve.leftLift() + scale * placement.left.y() + (endY - y) * (arm - a) / span;
        double rightLift = curve.rightLift() + scale * placement.right.y() + (endY - y) * (b - rightArm) / span;
        double dx = scale * placement.shift.x(), dy = scale * placement.shift.y();
        return new Curve(curve.kind(), x + dx, y + dy, endX + dx, endY + dy, leftLift, rightLift,
                curve.thickness(), curve.stroke(), a, b);
    }
}
