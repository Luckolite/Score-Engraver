package org.scoreengraver;

import java.awt.BasicStroke;
import java.awt.Font;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.text.AttributedString;
import java.util.ArrayDeque;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Capture the actual Drawing paths and text outlines for geometry tests. */
final class OutlineDrawing extends Drawing {
    private static final int EM = 1000;
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
    private final Font music;
    private final ArrayDeque<AffineTransform> saved = new ArrayDeque<>();
    private AffineTransform transform = new AffineTransform();
    private Area result;
    private Path2D.Double path;
    private boolean filled;
    private double width;
    private StrokePattern pattern;

    OutlineDrawing(Font music) { this.music = music; }

    Shape outline(Ink item) {
        result = new Area();
        transform = new AffineTransform();
        saved.clear();
        draw(new Scene(1, 1, List.of(item), List.of()));
        if (!saved.isEmpty()) throw new AssertionError("Unbalanced outline transforms");
        return result;
    }

    private void add(Shape shape) { result.add(new Area(transform.createTransformedShape(shape))); }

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
        if (filled) add(path);
        if (width > 0) {
            int cap = switch (pattern.cap()) {
                case BUTT -> BasicStroke.CAP_BUTT;
                case ROUND -> BasicStroke.CAP_ROUND;
                case SQUARE -> BasicStroke.CAP_SQUARE;
            };
            float[] dash = pattern.solid() ? null : new float[]{(float) pattern.ink(), (float) pattern.gap()};
            var stroke = new BasicStroke((float) width, cap, BasicStroke.JOIN_ROUND, 10, dash, 0);
            add(stroke.createStrokedShape(path));
        }
    }

    private void save() { saved.push(new AffineTransform(transform)); }

    @Override void color(int argb) { save(); }
    @Override void restore() { transform = saved.pop(); }
    @Override void rotate(double x, double y, double angle) {
        save();
        transform.rotate(Math.toRadians(angle), x, y);
    }
    @Override void scale(double x, double y, double factor) {
        save();
        transform.translate(x, y);
        transform.scale(factor, factor);
    }

    private static double offset(Align align, double width) {
        return switch (align) {
            case LEFT -> 0;
            case CENTER -> width / 2;
            case RIGHT -> width;
        };
    }

    @Override void text(String value, double x, double y, Align align, Type type, boolean halo) {
        if (value.isEmpty()) return;
        if (type.face() == Face.MUSIC) {
            var glyphs = music.createGlyphVector(CONTEXT, value);
            double factor = type.size() / music.getSize2D();
            double advance = glyphs.getGlyphPosition(glyphs.getNumGlyphs()).getX() * factor;
            var move = AffineTransform.getTranslateInstance(x - offset(align, advance), y);
            move.scale(factor, type.height() / music.getSize2D());
            add(move.createTransformedShape(glyphs.getOutline()));
            return;
        }
        var font = new Font(type.face() == Face.SANS ? Font.SANS_SERIF : Font.SERIF,
                (type.bold() ? Font.BOLD : 0) | (type.italic() ? Font.ITALIC : 0), EM);
        var attributed = new AttributedString(value);
        attributed.addAttribute(TextAttribute.FONT, font.deriveFont((float) (EM * type.size())));
        textRuns(value, attributed, x, y, align);
    }

    @Override void styled(StyledText content, double x, double y, Align align) {
        if (content.value().isEmpty()) return;
        var attributed = new AttributedString(content.value());
        int start = 0;
        for (var run : content.runs()) {
            PdfDrawing.assignFamilies(attributed, start, run);
            start += run.text().length();
        }
        textRuns(content.value(), attributed, x, y, align);
    }

    private void textRuns(String value, AttributedString attributed, double x, double y, Align align) {
        var runs = Metronome.MUSIC.matcher(value);
        while (runs.find())
            attributed.addAttribute(TextAttribute.FONT, music.deriveFont((float) (EM * Metronome.SIZE)), runs.start(), runs.end());
        var layout = new TextLayout(attributed.getIterator(), CONTEXT);
        var move = AffineTransform.getTranslateInstance(x - offset(align, layout.getAdvance() / EM), y);
        move.scale(1.0 / EM, 1.0 / EM);
        add(layout.getOutline(move));
    }
}
