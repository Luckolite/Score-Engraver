package org.scoreengraver;

import java.awt.Font;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import static org.scoreengraver.Scene.*;

/** Check the actual outlines of rhythmic symbols, tuplets and articulations against adjacent ink. */
public final class InkAudit {
    private record Symbol(String kind, Ink source, Shape shape, Rectangle2D bounds) {
        Symbol(String kind, Ink source, Shape shape) { this(kind, source, shape, shape.getBounds2D()); }

        boolean comparesWith(Symbol other, boolean slurRhythm) {
            if (source instanceof Curve || other.source instanceof Curve) {
                if (kind.equals("mark") || other.kind.equals("mark")) return true;
                if (!slurRhythm) return false;
                Symbol curve = source instanceof Curve ? this : other;
                Symbol rhythm = curve == this ? other : this;
                return ((Curve) curve.source).kind() == Score.CurveKind.SLUR
                        && (rhythm.kind.equals("head") || rhythm.kind.equals("stem") || rhythm.kind.equals("beam"));
            }
            if (kind.equals("mark") || other.kind.equals("mark")) return true;
            if (source instanceof TupletMark || other.source instanceof TupletMark) return true;
            if (source instanceof Beam beam) return other.source instanceof Glyph
                    || beam.stroke() == Stroke.BEAM && other.source instanceof Beam second && second.stroke() == Stroke.BEAM;
            if (kind.equals("clef")) return other.source instanceof Beam;
            if (kind.equals("ledger")) {
                // Stems, heads, hanging rests and inward flags can cross their own ledger.
                return other.kind.equals("ledger") || other.source instanceof Glyph g
                        && (g.accidental() || g.flag() && (g.code() & 1) == 0);
            }
            return true;
        }

        boolean attachesTo(Symbol other, double extension) {
            if (kind.equals("ledger") && other.source instanceof Glyph sign)
                return keyLedger((Line) source, sign, extension);
            if (!(source instanceof Line stem) || !stem.stem() || !(other.source instanceof Glyph g)) return false;
            if (g.flag()) return Math.abs(bounds.getMinX() - g.x()) < .001 && Math.abs(stem.endY() - g.y()) < .001;
            // A head in a chord can meet the shaft anywhere along its length.
            // Compare the nominal edges rather than the ink of overhanging slashes.
            double radius = Notehead.radius(g.code()) * g.scale();
            return radius > 0 && (Math.abs(bounds.getMinX() - g.x()) < .001
                    || Math.abs(bounds.getMaxX() - g.x() - 2 * radius) < .001);
        }
    }

    // Only the sign that owns this line may cross it. Adjacent signs and
    // ordinary note accidentals remain subject to the outline intersection test.
    static boolean keyLedger(Line line, Glyph sign) {
        return keyLedger(line, sign, SystemLayout.StaffLines.DEFAULT.extension());
    }

    private static boolean keyLedger(Line line, Glyph sign, double extension) {
        if (sign.noteAccidental() || !sign.accidental()) return false;
        double pad = extension * sign.scale();
        double start = sign.x() - Microtone.origin(sign.code()) * sign.scale();
        double end = start + Accidental.advance(sign.code()) * sign.scale() + pad;
        return Math.abs(line.x() - start + pad) < .001 && Math.abs(line.endX() - end) < .001;
    }

    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
    private final Font font;
    private final OutlineDrawing drawing;
    private final Map<Integer, Shape> outlines = new HashMap<>();
    private final Map<String, Integer> counts = new TreeMap<>();
    private int contacts, collisions;
    private SystemLayout.StaffLines lines;

    private final boolean slurRhythm;

    private InkAudit(Path file, boolean slurRhythm) throws Exception {
        this.slurRhythm = slurRhythm;
        font = Font.createFont(Font.TRUETYPE_FONT, file.toFile()).deriveFont(4000f);
        drawing = new OutlineDrawing(font);
    }

    private Shape outline(int code) {
        if (!font.canDisplay(code)) throw new IllegalArgumentException("Missing glyph " + Integer.toHexString(code));
        return font.createGlyphVector(CONTEXT, Character.toString(code)).getOutline();
    }

    private Symbol symbol(Ink ink) {
        if (ink instanceof Clipped) {
            Symbol semantic = symbol(unclipped(ink));
            if (semantic == null) return null;
            Shape shape = drawing.outline(ink);
            return shape.getBounds2D().isEmpty() ? null : new Symbol(semantic.kind(), semantic.source(), shape);
        }
        if (ink instanceof TupletMark t) return new Symbol("tuplet", t, drawing.outline(t));
        if (ink instanceof Curve c) return new Symbol("curve", c, drawing.outline(c));
        if (ink instanceof Glyph g) {
            String kind;
            if (Notehead.radius(g.code()) > 0) kind = "head";
            else if (g.code() >= 0xe050 && g.code() <= 0xe06f) kind = "clef";
            else if (g.accidental()) kind = "accidental";
            else if (g.flag()) kind = "flag";
            else if (g.rest()) kind = "rest";
            else if (g.code() == 0xe1e7) kind = "dot";
            else if (Articulations.symbol(g.code()) != null) kind = "mark";
            else return null;
            var transform = AffineTransform.getTranslateInstance(g.x(), g.y());
            transform.scale(g.scale() / 1000, g.verticalScale() / 1000);
            return new Symbol(kind, g, transform.createTransformedShape(outlines.computeIfAbsent(g.code(), this::outline)));
        }
        if (ink instanceof Beam b) {
            var path = new Path2D.Double();
            path.moveTo(b.x(), b.y());
            path.lineTo(b.endX(), b.endY());
            path.lineTo(b.endX(), b.endY() + b.thickness());
            path.lineTo(b.x(), b.y() + b.thickness());
            path.closePath();
            return new Symbol("beam", b, path);
        }
        if (ink instanceof Line l && l.role() == LineRole.LEDGER
                && l.y() == l.endY() && l.endX() > l.x())
            return new Symbol("ledger", l, new Rectangle2D.Double(l.x(), l.y() - l.thickness() / 2,
                    l.endX() - l.x(), l.thickness()));
        if (ink instanceof Line l && l.x() == l.endX()) {
            double height = Math.abs(l.endY() - l.y());
            if (l.stem() || l.thickness() >= .15 && height >= 1.9)
                return new Symbol(l.stem() ? "stem" : "rule", l, new Rectangle2D.Double(
                        l.x() - l.thickness() / 2, Math.min(l.y(), l.endY()), l.thickness(), height));
        }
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

    private static boolean sameShaft(Line a, Line b) {
        return a.stem() && b.stem() && Math.abs(a.x() - b.x()) < .001
                && Math.abs(a.thickness() - b.thickness()) < .001 && a.argb() == b.argb()
                && (a.endY() - a.y()) * (b.endY() - b.y()) > 0;
    }

    // Separate voices may intentionally share a printed shaft. A flag
    // attached to either of those shafts can also touch the other.
    private static boolean sharedShaftContact(List<Ink> ink, Symbol a, Symbol b) {
        if (a.source instanceof Line first && b.source instanceof Line second) return sameShaft(first, second);
        Symbol shaft = a.source instanceof Line ? a : b;
        Symbol mark = shaft == a ? b : a;
        if (!(shaft.source instanceof Line stem) || !stem.stem()
                || !(mark.source instanceof Glyph flag) || !flag.flag()) return false;
        for (Ink item : ink) {
            if (item instanceof Line attached && sameShaft(stem, attached)
                    && Math.abs(attached.x() - attached.thickness() / 2 - flag.x()) < .001
                    && Math.abs(attached.endY() - flag.y()) < .001) return true;
        }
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
                if (!a.comparesWith(b, slurRhythm) || !b.comparesWith(a, slurRhythm)) continue;
                if (a.attachesTo(b, lines.extension()) || b.attachesTo(a, lines.extension())) continue;
                var overlap = new Area(a.shape);
                overlap.intersect(new Area(b.shape));
                if (overlap.isEmpty()) continue;
                var box = overlap.getBounds2D();
                if (sharedShaftContact(ink, a, b)
                        || a.kind.equals("head") && b.kind.equals("head") && insideStem(ink, box)) {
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
        var reflow = List.of(args).contains("--reflow") ? Reflow.ALL : Reflow.SOURCE;
        var audit = new InkAudit(Path.of(args[0]), List.of(args).contains("--slur-rhythm"));
        int count = 0;
        for (String file : Files.readAllLines(Path.of(args[1]))) {
            if (file.isBlank()) continue;
            var score = reflow.apply(ScoreFiles.read(Path.of(file)), false);
            audit.lines = score.systemLayout().lines();
            count++;
            int page = 0;
            for (var printed : Layout.pages(score, score.paper())) audit.check(printed.scene(), count, ++page);
        }
        System.out.printf("%d scores %s, %d shared-stem contacts, %d collisions%n",
                count, audit.counts, audit.contacts, audit.collisions);
        if (count == 0 || audit.collisions > 0) throw new AssertionError("Check notation outlines");
    }
}
