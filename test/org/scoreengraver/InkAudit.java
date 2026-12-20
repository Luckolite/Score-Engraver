package org.scoreengraver;

import java.awt.Font;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import static org.scoreengraver.Scene.*;

/** Check the actual font outlines of common rhythmic symbols against adjacent ink. */
public final class InkAudit {
    private record Symbol(String kind, Shape shape, Rectangle2D bounds) {
        Symbol(String kind, Shape shape) { this(kind, shape, shape.getBounds2D()); }
    }

    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
    private final Font font;
    private final Map<Integer, Shape> outlines = new HashMap<>();
    private final Map<String, Integer> counts = new TreeMap<>();
    private int contacts, collisions;

    private InkAudit(Path file) throws Exception {
        font = Font.createFont(Font.TRUETYPE_FONT, file.toFile()).deriveFont(4000f);
    }

    private Shape outline(int code) {
        if (!font.canDisplay(code)) throw new IllegalArgumentException("Missing glyph " + Integer.toHexString(code));
        return font.createGlyphVector(CONTEXT, Character.toString(code)).getOutline();
    }

    private Symbol symbol(Ink ink) {
        if (ink instanceof Glyph g) {
            String kind;
            if (Notehead.radius(g.code()) > 0) kind = "head";
            else if (g.accidental()) kind = "accidental";
            else if (g.rest()) kind = "rest";
            else if (g.code() == 0xe1e7) kind = "dot";
            else return null;
            var transform = AffineTransform.getTranslateInstance(g.x(), g.y());
            transform.scale(g.scale() / 1000, g.verticalScale() / 1000);
            return new Symbol(kind, transform.createTransformedShape(outlines.computeIfAbsent(g.code(), this::outline)));
        }
        if (ink instanceof Line l && !l.stem() && l.x() == l.endX() && l.thickness() >= .15
                && Math.abs(l.endY() - l.y()) >= 1.9)
            return new Symbol("rule", new Rectangle2D.Double(l.x() - l.thickness() / 2,
                    Math.min(l.y(), l.endY()), l.thickness(), Math.abs(l.endY() - l.y())));
        return null;
    }

    private static boolean insideStem(List<Ink> ink, Rectangle2D box) {
        for (Ink item : ink)
            if (item instanceof Line stem && stem.stem() && stem.x() == stem.endX()
                    && box.getMinX() >= stem.x() - stem.thickness() / 2 - .001
                    && box.getMaxX() <= stem.x() + stem.thickness() / 2 + .001
                    && box.getMinY() >= Math.min(stem.y(), stem.endY()) - .001
                    && box.getMaxY() <= Math.max(stem.y(), stem.endY()) + .001) return true;
        return false;
    }

    private void check(Scene scene, int score, int page) {
        var ink = ScaledObstacles.collect(scene.ink());
        var symbols = ink.stream().map(this::symbol).filter(java.util.Objects::nonNull)
                .sorted(Comparator.comparingDouble(s -> s.bounds.getMinX())).toList();
        for (int i = 0; i < symbols.size(); i++) {
            Symbol a = symbols.get(i);
            counts.merge(a.kind, 1, Integer::sum);
            for (int j = i + 1; j < symbols.size(); j++) {
                Symbol b = symbols.get(j);
                if (b.bounds.getMinX() >= a.bounds.getMaxX()) break;
                if (!a.bounds.intersects(b.bounds) || a.kind.equals("rule") && b.kind.equals("rule")) continue;
                var overlap = new Area(a.shape);
                overlap.intersect(new Area(b.shape));
                if (overlap.isEmpty()) continue;
                var box = overlap.getBounds2D();
                if (a.kind.equals("head") && b.kind.equals("head") && insideStem(ink, box)) {
                    contacts++;
                    continue;
                }
                if (++collisions <= 20)
                    System.err.printf("Score %d page %d %s/%s at %.3f, %.3f%n", score, page,
                            a.kind, b.kind, box.getCenterX(), box.getCenterY());
            }
        }
    }

    public static void main(String[] args) throws Exception {
        var audit = new InkAudit(Path.of(args[0]));
        int count = 0;
        for (String file : Files.readAllLines(Path.of(args[1]))) {
            if (file.isBlank()) continue;
            var score = ScoreFiles.read(Path.of(file));
            count++;
            int page = 0;
            for (var printed : Layout.pages(score, score.paper())) audit.check(printed.scene(), count, ++page);
        }
        System.out.printf("%d scores %s, %d shared-stem contacts, %d collisions%n",
                count, audit.counts, audit.contacts, audit.collisions);
        if (count == 0 || audit.collisions > 0) throw new AssertionError("Check notation outlines");
    }
}
