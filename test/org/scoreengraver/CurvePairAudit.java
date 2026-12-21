package org.scoreengraver;

import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Intersect the actual filled and stroked curve outlines produced by Drawing. */
public final class CurvePairAudit {
    private record Outline(Curve curve, Shape shape, Rectangle2D bounds) {}

    private final OutlineDrawing drawing = new OutlineDrawing(null);
    private int curves, sharedTips, collisions;

    private Outline outline(Curve curve, Ink visible) {
        Shape shape = drawing.outline(visible);
        return new Outline(curve, shape, shape.getBounds2D());
    }

    private void page(Scene scene, int score, int page) {
        var outlines = new ArrayList<Outline>();
        for (Ink item : ScaledObstacles.collect(scene.ink())) {
            if (unclipped(item) instanceof Curve curve) {
                var visible = outline(curve, item);
                if (!visible.bounds.isEmpty()) outlines.add(visible);
            }
        }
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

}
