package org.scoreengraver;

import java.awt.BasicStroke;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Intersect the actual filled and stroked curve outlines produced by Drawing. */
public final class CurvePairAudit extends Drawing {
    private record Outline(Curve curve, Shape shape, Rectangle2D bounds) {}

    private Path2D.Double path;
    private boolean filled;
    private double width;
    private StrokePattern pattern;
    private Shape outline;
    private int curves, sharedTips, collisions;

    private Outline outline(Curve curve) {
        outline = null;
        draw(new Scene(1, 1, List.of(curve), List.of()));
        return new Outline(curve, outline, outline.getBounds2D());
    }

    private void page(Scene scene, int score, int page) {
        var outlines = new ArrayList<Outline>();
        for (Ink item : ScaledObstacles.collect(scene.ink()))
            if (item instanceof Curve curve) outlines.add(outline(curve));
        curves += outlines.size();
        outlines.sort(Comparator.comparingDouble(o -> o.bounds.getMinX()));
        for (int i = 0; i < outlines.size(); i++) {
            var a = outlines.get(i);
            for (int j = i + 1; j < outlines.size(); j++) {
                var b = outlines.get(j);
                if (b.bounds.getMinX() >= a.bounds.getMaxX()) break;
                if (!a.bounds.intersects(b.bounds)) continue;
                var overlap = new Area(a.shape);
                overlap.intersect(new Area(b.shape));
                if (overlap.isEmpty()) continue;
                var box = overlap.getBounds2D();
                if (sharedTip(a.curve, b.curve, box)) sharedTips++;
                else if (++collisions <= 20)
                    System.err.printf("Score %d page %d %s/%s at %.3f, %.3f%n", score, page,
                            a.curve.kind(), b.curve.kind(), box.getCenterX(), box.getCenterY());
            }
        }
    }

    private static boolean sharedTip(Curve a, Curve b, Rectangle2D overlap) {
        if (overlap.getWidth() > .35) return false;
        return sameTip(a.x(), a.y(), b.x(), b.y(), overlap.getCenterX())
                || sameTip(a.endX(), a.endY(), b.endX(), b.endY(), overlap.getCenterX());
    }

    private static boolean sameTip(double ax, double ay, double bx, double by, double overlapX) {
        return Math.abs(ax - bx) < .001 && Math.abs(ay - by) < .001 && Math.abs(ax - overlapX) < .3;
    }

    public static void main(String[] args) throws Exception {
        var audit = new CurvePairAudit();
        var reflow = List.of(args).contains("--reflow") ? Reflow.ALL : Reflow.SOURCE;
        int count = 0;
        for (String file : Files.readAllLines(Path.of(args[0]))) {
            if (file.isBlank()) continue;
            var score = reflow.apply(ScoreFiles.read(Path.of(file)), false);
            count++;
            int page = 0;
            for (var printed : Layout.pages(score, score.paper())) audit.page(printed.scene(), count, ++page);
        }
        System.out.printf("%d scores, %d curves, %d shared tips, %d collisions%n",
                count, audit.curves, audit.sharedTips, audit.collisions);
        if (count == 0 || audit.curves == 0 || audit.collisions != 0) throw new AssertionError("Curve overlap audit failed");
    }

    @Override void begin(String tag, double stroke, boolean filled, StrokePattern pattern) {
        path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        width = stroke;
        this.filled = filled;
        this.pattern = pattern;
    }

    @Override void move(double x, double y) { path.moveTo(x, y); }
    @Override void line(double x, double y) { path.lineTo(x, y); }
    @Override void cubic(double ax, double ay, double bx, double by, double x, double y) {
        path.curveTo(ax, ay, bx, by, x, y);
    }
    @Override void close() { path.closePath(); }

    @Override void end() {
        var area = filled ? new Area(path) : new Area();
        if (width > 0) {
            int cap = switch (pattern.cap()) {
                case BUTT -> BasicStroke.CAP_BUTT;
                case ROUND -> BasicStroke.CAP_ROUND;
                case SQUARE -> BasicStroke.CAP_SQUARE;
            };
            float[] dash = pattern.solid() ? null : new float[]{(float) pattern.ink(), (float) pattern.gap()};
            var stroke = new BasicStroke((float) width, cap, BasicStroke.JOIN_ROUND, 10, dash, 0);
            area.add(new Area(stroke.createStrokedShape(path)));
        }
        outline = area;
    }

    @Override void color(int argb) {}
    @Override void restore() {}
    @Override void rotate(double x, double y, double angle) { throw new AssertionError("Unexpected transform"); }
    @Override void scale(double x, double y, double factor) { throw new AssertionError("Unexpected transform"); }
    @Override void text(String value, double x, double y, Align align, Type type, boolean halo) {
        throw new AssertionError("Unexpected text in curve outline");
    }
    @Override void styled(StyledText content, double x, double y, Align align) {
        throw new AssertionError("Unexpected styled text in curve outline");
    }
}
