package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.Offset;
import static org.scoreengraver.Scene.Curve;
import static org.scoreengraver.Xml.*;

/** User offsets of the four cubic points of a native slur fragment, in staff spaces. */
public record SlurPlacement(Map<Integer, Segment> segments, MusicXmlPoint musicXml) {
    public static final SlurPlacement NONE = new SlurPlacement(Map.of(), MusicXmlPoint.NONE);

    public SlurPlacement(Map<Integer, Segment> segments) {
        this(segments, MusicXmlPoint.NONE);
    }

    /** Nullable coordinates preserve the distinction between omitted values and zero. */
    public record MusicXmlPoint(Double x, Double y, double dx, double dy, Double controlX, Double controlY, Double controlTime,
                                boolean waypoint, int direction) {
        static final MusicXmlPoint NONE = new MusicXmlPoint(null, null, 0, 0, null, null, null, false, 0);

        boolean specified() { return !equals(NONE); }

        double positionX(Tip tip, double fallback) {
            if (tip == null) return fallback;
            double origin = fallback;
            if (!tip.boundary) {
                if (x != null) origin = tip.left() + x * tip.size();
                else if (waypoint) origin = tip.anchor.headX();
            }
            return origin + dx * tip.size();
        }

        double positionY(Tip tip, double fallback) {
            if (tip == null) return fallback;
            double origin = fallback;
            if (y != null) origin = tip.top() - y * tip.size();
            else if (waypoint && !tip.boundary) origin = waypointY(this, tip);
            return origin - dy * tip.size();
        }
    }

    record Tip(Scene.Anchor anchor, Score.Event event, Score.Bar bar, Double timedControlDelta, boolean boundary) {
        Tip(Scene.Anchor anchor, Score.Event event, Score.Bar bar, Double timedControlDelta) {
            this(anchor, event, bar, timedControlDelta, false);
        }

        double size() { return anchor.staffScale(); }
        double left() {
            double radius = bar.tab() ? .8 : event.printedHeadRadius();
            double headSize = event.headWidthFactor() > 1 && !bar.tab() ? event.headScale() : event.grace() ? .68 : 1;
            return anchor.headX() - radius * headSize * size();
        }
        double top() { return anchor.top() + bar.ruleInset() * size(); }
    }

    // MusicXML can encode the arc side entirely through the two vertical
    // cubic handles. Use that side for automatic head attachment when the
    // exporter omitted placement and both handles agree.
    static int controlDirection(Score.Endpoint start, Score.Endpoint stop) {
        if (start.direction() != 0 || stop.direction() != 0) return 0;
        Double left = start.slurPlacement().musicXml().controlY();
        Double right = stop.slurPlacement().musicXml().controlY();
        if (left == null || right == null || left == 0 || right == 0 || Math.signum(left) != Math.signum(right)) return 0;
        return left > 0 ? 1 : -1;
    }

    static boolean controlsWithFreeVerticalTips(Score.Endpoint start, Score.Endpoint stop) {
        var a = start.slurPlacement();
        var b = stop.slurPlacement();
        return a.segments().isEmpty() && b.segments().isEmpty()
                && a.musicXml.controlY() != null && b.musicXml.controlY() != null
                && a.musicXml.controlY() != 0 && b.musicXml.controlY() != 0
                && Math.signum(a.musicXml.controlY()) == Math.signum(b.musicXml.controlY())
                && a.musicXml.y() == null && b.musicXml.y() == null
                && a.musicXml.dy() == 0 && b.musicXml.dy() == 0
                && !a.musicXml.waypoint() && !b.musicXml.waypoint();
    }

    public record Segment(Offset start, Offset left, Offset right, Offset end, Offset shift) {}

    public SlurPlacement {
        segments = Map.copyOf(segments);
        java.util.Objects.requireNonNull(musicXml);
    }

    static SlurPlacement musicXml(Element mark, double divisions) {
        return musicXml(mark, false, false, 0, divisions);
    }

    static SlurPlacement musicXml(Element mark, boolean continuation, boolean outgoing, int direction, double divisions) {
        Double x = tenths(mark, "default-x"), y = tenths(mark, "default-y");
        Double dx = tenths(mark, "relative-x"), dy = tenths(mark, "relative-y");
        String suffix = continuation && outgoing ? "2" : "";
        Double controlX = tenths(mark, "bezier-x" + suffix), controlY = tenths(mark, "bezier-y" + suffix);
        String encodedOffset = mark.getAttribute("bezier-offset" + suffix);
        Double controlTime = controlX != null || encodedOffset.isBlank() || divisions <= 0 ? null
                : Double.parseDouble(encodedOffset) / divisions;
        if (controlTime != null && !Double.isFinite(controlTime))
            throw new IllegalArgumentException("Invalid slur time offset");
        var point = new MusicXmlPoint(x, y, dx == null ? 0 : dx, dy == null ? 0 : dy, controlX, controlY, controlTime,
                continuation, continuation ? direction : 0);
        return point.specified() ? new SlurPlacement(Map.of(), point) : NONE;
    }

    static SlurPlacement nativeScore(Element definition, boolean legacy) {
        var result = new HashMap<Integer, Segment>();
        for (Element element : children(definition, null)) {
            if (!element.getTagName().equals("SlurSegment") && !element.getTagName().equals("TieSegment")) continue;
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
        Arms controls = arms(span, arm + scale * placement.left.x(), rightArm - scale * placement.right.x());
        double a = controls.left, b = controls.right;
        // The user edits the control point itself, independently of the line between tips.
        double leftLift = curve.leftLift() + scale * placement.left.y() + (endY - y) * (arm - a) / span;
        double rightLift = curve.rightLift() + scale * placement.right.y() + (endY - y) * (b - rightArm) / span;
        double dx = scale * placement.shift.x(), dy = scale * placement.shift.y();
        return new Curve(curve.kind(), x + dx, y + dy, endX + dx, endY + dy, leftLift, rightLift,
                curve.thickness(), curve.stroke(), a, b, curve.strokeWidth(), curve.argb());
    }

    private record Arms(double left, double right) {}

    private static Arms arms(double span, double left, double right) {
        double a = Math.max(span * .01, left);
        double b = Math.max(span * .01, right);
        double limit = span * .98;
        if (a + b > limit) {
            double factor = limit / (a + b);
            a *= factor;
            b *= factor;
        }
        return new Arms(a, b);
    }

    private static double controlArm(MusicXmlPoint point, Tip tip, double fallback, int direction) {
        if (point.controlX != null) return direction * point.controlX * tip.size();
        if (tip != null && tip.timedControlDelta != null) return direction * tip.timedControlDelta;
        return fallback;
    }

    private static double waypointY(MusicXmlPoint point, Tip tip) {
        int direction = point.direction == 0 ? -tip.anchor.stem() : point.direction;
        return tip.anchor.y() - .83 * direction * tip.size();
    }

    /** MusicXML controls are coordinates relative to each tip, not deltas from the automatic handles. */
    static Curve applyMusicXml(Curve curve, SlurPlacement begin, Tip from, SlurPlacement finish, Tip to) {
        MusicXmlPoint a = from == null ? MusicXmlPoint.NONE : begin.musicXml;
        MusicXmlPoint b = to == null ? MusicXmlPoint.NONE : finish.musicXml;
        if (!a.specified() && !b.specified()) return curve;
        double startScale = from == null ? 1 : from.size(), endScale = to == null ? 1 : to.size();
        double x = a.positionX(from, curve.x()), y = a.positionY(from, curve.y());
        double endX = b.positionX(to, curve.endX()), endY = b.positionY(to, curve.endY());
        if (endX <= x + .1) {
            x = curve.x();
            endX = curve.endX();
        }
        double span = endX - x, rise = endY - y;
        double autoLeft = curve.arm() * span / (curve.endX() - curve.x());
        double autoRight = curve.rightArm() * span / (curve.endX() - curve.x());
        var handles = arms(span, controlArm(a, from, autoLeft, 1),
                controlArm(b, to, autoRight, -1));
        double leftY = a.controlY == null ? y + rise * autoLeft / span + curve.leftLift() : y - a.controlY * startScale;
        double rightY = b.controlY == null ? endY - rise * autoRight / span + curve.rightLift() : endY - b.controlY * endScale;
        return new Curve(curve.kind(), x, y, endX, endY, leftY - y - rise * handles.left / span,
                rightY - endY + rise * handles.right / span, curve.thickness(), curve.stroke(),
                handles.left, handles.right, curve.strokeWidth(), curve.argb());
    }
}
