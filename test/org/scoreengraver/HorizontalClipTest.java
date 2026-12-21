package org.scoreengraver;

import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.check;

final class HorizontalClipTest {
    private static final List<HorizontalClip> WINDOWS = List.of(new HorizontalClip(1, 3), new HorizontalClip(7, 9));

    static void run() {
        geometry();
        nested();
        svg();
        tabRules();
    }

    private static Curve curve() {
        return new Curve(Score.CurveKind.SLUR, 0, 4, 10, 4, -2.2, -2.2, .22);
    }

    private static void geometry() {
        var curve = curve();
        var clipped = new Clipped(curve, List.of(new HorizontalClip(7, 9), new HorizontalClip(1, 2.5), new HorizontalClip(2, 3)));
        check(clipped.ranges().equals(WINDOWS) && leaves(List.of(clipped)).toList().equals(List.of(curve)),
                "overlapping intervals merge and one clipped span remains one logical item");
        check(visibleAt(clipped, 2) && !visibleAt(clipped, 5) && visibleAt(clipped, 8), "disjoint horizontal visibility");
        var nested = new Clipped(clipped, 2, 8);
        check(visibleRanges(nested, 0, 10).equals(List.of(new HorizontalClip(2, 3), new HorizontalClip(7, 8))),
                "nested clip intersections preserve disjoint runs");
        var drawing = new OutlineDrawing(null);
        Area expected = new Area(drawing.outline(curve));
        var windows = new Area(new Rectangle2D.Double(1, -10, 2, 20));
        windows.add(new Area(new Rectangle2D.Double(7, -10, 2, 20)));
        expected.intersect(windows);
        Area actual = new Area(drawing.outline(clipped));
        // AWT's Bezier intersections can differ by a sub-microspace when stroke and fill are clipped separately.
        var a = actual.getBounds2D();
        var b = expected.getBounds2D();
        check(Math.abs(a.getMinX() - b.getMinX()) < .00001 && Math.abs(a.getMaxX() - b.getMaxX()) < .00001
                && Math.abs(a.getMinY() - b.getMinY()) < .00001 && Math.abs(a.getMaxY() - b.getMaxY()) < .00001,
                "clipped curve has the expected outline bounds");
        for (double x = .01; x < 10; x += .02) for (double y = 2.01; y < 4; y += .02)
            check(actual.contains(x, y) == expected.contains(x, y), "path profile is unchanged by disjoint clipping");
        check(drawing.outline(new Clipped(curve, 11, 12)).getBounds2D().isEmpty(), "outlying clip draws no ink");
    }

    private static void nested() {
        var clipped = new Clipped(curve(), WINDOWS);
        var scaled = new Scaled(4, 6, .5, List.of(clipped));
        var outer = new Clipped(scaled, 5, 8);
        var drawing = new OutlineDrawing(null);
        var bounds = drawing.outline(outer).getBounds2D();
        check(Math.abs(bounds.getMinX() - 5) < .001 && Math.abs(bounds.getMaxX() - 8) < .001,
                "outer clip intersects a scaled local clip in the correct coordinates");
        var moved = (Clipped) StaffShift.shift(clipped, 3, -1);
        check(moved.ranges().equals(List.of(new HorizontalClip(4, 6), new HorizontalClip(10, 12)))
                && ((Curve) moved.item()).x() == 3 && ((Curve) moved.item()).y() == 3, "staff shift moves clip and ink together");
        var flat = ScaledObstacles.collect(List.of(scaled));
        var visible = (Clipped) flat.get(0);
        check(visible.ranges().equals(List.of(new HorizontalClip(4.5, 5.5), new HorizontalClip(7.5, 8.5)))
                && ((Curve) visible.item()).x() == 4 && ((Curve) visible.item()).endX() == 9,
                "page obstacle collection keeps visible ranges and original scaled curve");
        var translated = new Modulation(5, 6, List.of(clipped));
        var translatedBounds = drawing.outline(translated).getBounds2D();
        check(Math.abs(translatedBounds.getMinX() - 6) < .001 && Math.abs(translatedBounds.getMaxX() - 14) < .001,
                "translated local clips use their translated coordinate system");
    }

    private static void svg() {
        var curve = curve();
        var source = new Scene(20, 12, List.of(curve), List.of());
        var scene = new Scene(20, 12, List.of(new Clipped(curve, WINDOWS),
                new Clipped(curve, WINDOWS), new Scaled(3, 3, .5, List.of(new Clipped(curve, WINDOWS))),
                new Line(0, 10, 20, 10, .1)), List.of());
        String raw = Svg.render(source, new byte[0]), clipped = Svg.render(scene, new byte[0]);
        int at = raw.indexOf("<path class='SLUR'"), end = raw.indexOf("/>", at);
        check(clipped.contains(raw.substring(at, end + 2)), "SVG clipping leaves the source cubic intact");
        check(clipped.contains("<clipPath id='clip-x-1' clipPathUnits='userSpaceOnUse'>")
                && clipped.contains("<rect x='1.0' y='0.0' width='2.0' height='12.0'/>")
                && clipped.contains("<rect x='7.0' y='0.0' width='2.0' height='12.0'/>")
                && clipped.split(java.util.regex.Pattern.quote("clip-path='url(#clip-x-1)'"), -1).length == 3
                && clipped.split("<clipPath ", -1).length == 3
                && clipped.contains("<clipPath id='clip-x-2'"),
                "identical clip rectangles share one SVG definition; scaled viewports use distinct definitions");
    }

    private static void tabRules() {
        var tab = new TabNumber(5, 4, 12);
        var gap = TabRules.gaps(List.of(new Clipped(tab, List.of(new HorizontalClip(4, 4.8), new HorizontalClip(5.2, 6)))));
        check(gap.size() == 2 && gap.get(0).right() == 4.8 && gap.get(1).left() == 5.2,
                "clipped TAB masking gaps stop at the visible fret edges");
    }
}
