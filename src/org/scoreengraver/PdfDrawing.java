package org.scoreengraver;

import java.awt.Font;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.font.TextAttribute;
import java.text.AttributedString;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import static org.scoreengraver.Scene.Align;
import static org.scoreengraver.Scene.HorizontalClip;

/** PDF page operators. Music outlines are reusable forms shared by every page. */
final class PdfDrawing extends Drawing {
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
    private static final int EM = 1000;
    record Symbol(String name, String bounds, String path, double advance) {}

    private final Font music;
    final PdfText textLayer = new PdfText();
    private final Map<Integer, Symbol> forms = new LinkedHashMap<>();
    private final Map<RasterAsset, String> images = new LinkedHashMap<>();
    private final Map<Type, Font> fonts = new LinkedHashMap<>();
    private StringBuilder out;
    private String paint;

    PdfDrawing(Font music) { this.music = music.deriveFont((float) EM); }
    Collection<Symbol> symbols() { return forms.values(); }
    Map<RasterAsset, String> images() { return java.util.Collections.unmodifiableMap(images); }

    @Override void raster(Scene.Raster image) {
        String name = images.computeIfAbsent(image.asset(), key -> "I" + images.size());
        out.append("q ").append(number(image.width())).append(" 0 0 ").append(number(-image.height()))
                .append(' ').append(number(image.x())).append(' ').append(number(image.y() + image.height()))
                .append(" cm /").append(name).append(" Do Q\n");
    }

    static String number(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite PDF coordinate");
        double rounded = Math.round(value * 100000) / 100000.0;
        if (rounded == (long) rounded) return Long.toString((long) rounded);
        if (Math.abs(rounded) < .001 || Math.abs(rounded) >= 1e7)
            return BigDecimal.valueOf(rounded).toPlainString();
        return Double.toString(rounded);
    }

    String page(Scene scene, double scale) {
        out = new StringBuilder();
        out.append("q ").append(number(scale)).append(" 0 0 ").append(number(-scale))
                .append(" 0 ").append(number(scene.height() * scale)).append(" cm\n");
        draw(scene);
        return out.append("Q\n").toString();
    }

    private final java.util.BitSet alphaValues = new java.util.BitSet(256);

    String colors() {
        if (alphaValues.isEmpty()) return "";
        var states = new StringBuilder("/ExtGState << ");
        for (int a = alphaValues.nextSetBit(0); a >= 0; a = alphaValues.nextSetBit(a + 1)) {
            String opacity = number(a / 255.0);
            states.append("/A").append(a).append(" << /ca ").append(opacity).append(" /CA ").append(opacity).append(" >> ");
        }
        return states.append(">> ").toString();
    }

    @Override void color(int argb) {
        String rgb = number((argb >> 16 & 255) / 255.0) + " " + number((argb >> 8 & 255) / 255.0)
                + " " + number((argb & 255) / 255.0);
        out.append("q ").append(rgb).append(" rg ").append(rgb).append(" RG ");
        int alpha = argb >>> 24;
        if (alpha != 255) {
            alphaValues.set(alpha);
            out.append("/A").append(alpha).append(" gs ");
        }
    }

    @Override void rotate(double x, double y, double angle) {
        double cos = Math.cos(angle), sin = Math.sin(angle);
        out.append("q ");
        point(cos, sin);
        point(-sin, cos);
        point(x, y);
        out.append("cm\n");
    }

    @Override void scale(double x, double y, double factor) {
        out.append("q ");
        point(factor, 0);
        point(0, factor);
        point(x, y);
        out.append("cm\n");
    }

    @Override void clip(java.util.List<HorizontalClip> ranges, double top, double bottom) {
        out.append("q ");
        for (HorizontalClip range : ranges) {
            point(range.left(), top);
            point(range.right() - range.left(), bottom - top);
            out.append("re ");
        }
        out.append("W n\n");
    }

    @Override void restore() { out.append("Q\n"); }

    @Override void begin(String tag, double stroke, boolean filled, StrokePattern pattern) {
        out.append("q ");
        if (stroke > 0) out.append(number(stroke)).append(" w ");
        if (roundCaps(tag) || pattern.cap() == StrokePattern.Cap.ROUND) out.append("1 J ");
        if ((filled || roundJoins(tag)) && stroke > 0) out.append("1 j ");
        if (pattern.cap() == StrokePattern.Cap.SQUARE) out.append("2 J ");
        if (!pattern.solid()) out.append('[').append(number(pattern.ink())).append(' ')
                .append(number(pattern.gap())).append("] 0 d ");
        paint = filled ? (stroke > 0 ? "B" : "f") : "S";
    }

    private void point(double x, double y) { out.append(number(x)).append(' ').append(number(y)).append(' '); }
    @Override void move(double x, double y) { point(x, y); out.append("m "); }
    @Override void line(double x, double y) { point(x, y); out.append("l "); }
    @Override void cubic(double ax, double ay, double bx, double by, double x, double y) {
        point(ax, ay);
        point(bx, by);
        point(x, y);
        out.append("c ");
    }
    @Override void close() { out.append("h "); }
    @Override void end() { out.append(paint).append(" Q\n"); }

    private void outline(Shape shape) {
        double[] v = new double[6];
        double x = 0, y = 0;
        for (var path = shape.getPathIterator(null); !path.isDone(); path.next()) {
            switch (path.currentSegment(v)) {
                case PathIterator.SEG_MOVETO -> move(x = v[0], y = v[1]);
                case PathIterator.SEG_LINETO -> line(x = v[0], y = v[1]);
                case PathIterator.SEG_QUADTO -> {
                    // A quadratic has the same curve as a cubic with controls two thirds along each arm.
                    cubic((x + 2 * v[0]) / 3, (y + 2 * v[1]) / 3,
                            (v[2] + 2 * v[0]) / 3, (v[3] + 2 * v[1]) / 3, v[2], v[3]);
                    x = v[2];
                    y = v[3];
                }
                case PathIterator.SEG_CUBICTO -> cubic(v[0], v[1], v[2], v[3], x = v[4], y = v[5]);
                case PathIterator.SEG_CLOSE -> close();
                default -> throw new IllegalStateException("Unexpected outline segment");
            }
        }
    }

    private Symbol symbol(int code) {
        if (!music.canDisplay(code))
            throw new IllegalArgumentException("Missing music glyph U+" + Integer.toHexString(code));
        var glyph = music.createGlyphVector(CONTEXT, Character.toString(code));
        Shape shape = glyph.getOutline();
        var box = shape.getBounds();
        double weight = Notehead.outlineWeight(code) * EM / 4;
        if (weight > 0) {
            int pad = (int) Math.ceil(weight / 2);
            box.grow(pad, pad);
        }
        String bounds = box.x + " " + box.y + " " + (box.x + box.width) + " " + (box.y + box.height);
        StringBuilder content = out;
        out = new StringBuilder();
        if (weight > 0) out.append(number(weight)).append(" w 1 j [] 0 d\n");
        outline(shape);
        String path = out.append(weight > 0 ? "B\n" : "f\n").toString();
        out = content;
        return new Symbol("G" + code, bounds, path, glyph.getGlyphMetrics(0).getAdvanceX());
    }

    private void music(String value, double x, double y, Type type, Align align) {
        double scale = type.size() / EM;
        double length = 0;
        for (int i = 0; i < value.length(); i++)
            length += forms.computeIfAbsent((int) value.charAt(i), this::symbol).advance * scale;
        x -= offset(align, length);
        for (int i = 0; i < value.length(); i++) {
            Symbol s = forms.get((int) value.charAt(i));
            out.append("q ").append(number(scale)).append(" 0 0 ").append(number(type.height() / EM)).append(' ');
            point(x, y);
            out.append("cm ");
            int backing = Notehead.backing(value.charAt(i));
            if (backing != 0) {
                Symbol mask = forms.computeIfAbsent(backing, this::symbol);
                out.append("q 1 g /").append(mask.name).append(" Do Q ");
            }
            out.append('/').append(s.name).append(" Do Q\n");
            x += s.advance * scale;
        }
    }

    private static double offset(Align align, double width) {
        return switch (align) {
            case LEFT -> 0;
            case CENTER -> width / 2;
            case RIGHT -> width;
        };
    }

    @Override void text(String value, double x, double y, Align align, Type type, boolean halo) {
        if (type.face() == Face.MUSIC) {
            music(value, x, y, type, align);
            return;
        }
        if (Metronome.contains(value)) {
            var mixed = new AttributedString(value);
            mixed.addAttribute(TextAttribute.FONT, font(type).deriveFont((float) (EM * type.size())));
            drawRuns(value, mixed, x, y, align, halo);
            return;
        }
        if (value.isEmpty()) return;
        drawText(value, new TextLayout(value, font(type), CONTEXT), x, y, align, type.size() / EM, halo);
    }

    private Font font(Type type) {
        return fonts.computeIfAbsent(type, t -> new Font(t.face() == Face.SANS ? Font.SANS_SERIF : Font.SERIF,
                (t.bold() ? Font.BOLD : 0) | (t.italic() ? Font.ITALIC : 0), EM));
    }

    private static class AvailableFonts {
        private static final java.util.Set<String> NAMES = java.util.Arrays.stream(
                java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames())
                .map(n -> n.toLowerCase(java.util.Locale.ROOT)).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private static String resolveFamily(String name) {
        return switch (name) {
            case "serif" -> Font.SERIF;
            case "sans-serif", "system-ui" -> Font.SANS_SERIF;
            case "monospace" -> Font.MONOSPACED;
            default -> AvailableFonts.NAMES.contains(name.toLowerCase(java.util.Locale.ROOT)) ? name : null;
        };
    }

    // An installed face may still lack individual glyphs such as chord accidentals.
    static void assignFamilies(AttributedString value, int start, StyledText.Run run) {
        var style = run.style();
        var families = style.families();
        int flags = (style.bold() ? Font.BOLD : 0) | (style.italic() ? Font.ITALIC : 0);
        float size = (float) (EM * style.printedSize());
        String text = run.text();
        int index = 0;
        String name = null;
        while (name == null && index < families.size()) name = resolveFamily(families.get(index++));
        Font primary = new Font(name == null ? Font.SERIF : name, flags, EM).deriveFont(size);
        value.addAttribute(TextAttribute.FONT, primary, start, start + text.length());
        int missing = primary.canDisplayUpTo(text);
        if (missing < 0) return;
        var alternatives = new java.util.ArrayList<Font>();
        for (; index < families.size(); index++) {
            String other = resolveFamily(families.get(index));
            if (other != null) alternatives.add(new Font(other, flags, EM).deriveFont(size));
        }
        alternatives.add(new Font(Font.SERIF, flags, EM).deriveFont(size));
        for (int i = missing; i < text.length();) {
            int cp = text.codePointAt(i), end = i + Character.charCount(cp);
            if (!primary.canDisplay(cp)) {
                for (Font face : alternatives) {
                    if (!face.canDisplay(cp)) continue;
                    value.addAttribute(TextAttribute.FONT, face, start + i, start + end);
                    break;
                }
            }
            i = end;
        }
    }

    @Override void styled(StyledText content, double x, double y, Align align) {
        var value = new AttributedString(content.value());
        int start = 0;
        for (var run : content.runs()) {
            var style = run.style();
            int end = start + run.text().length();
            if (style.families().isEmpty()) {
                Font face = font(new Type(style.printedSize(), style.bold(), style.italic()));
                value.addAttribute(TextAttribute.FONT, face.deriveFont((float) (EM * style.printedSize())), start, end);
            } else assignFamilies(value, start, run);
            start = end;
        }
        TextLayout layout = content.hasNativeMusic() || NativeTextAdvance.applies(content) ? nativeLayout(content, value, music, CONTEXT, EM)
                : layoutRuns(content.value(), value, content);
        int uniform = content.runs().get(0).style().argb();
        if (content.runs().stream().allMatch(run -> run.style().argb() == uniform)) {
            if (uniform != NoteColors.BLACK) color(uniform);
            drawText(content.value(), layout, x, y, align, 1.0 / EM, false);
            if (uniform != NoteColors.BLACK) restore();
        } else drawColoredText(content, layout, x, y, align);
        drawDecorations(content, layout, x - offset(align, layout.getAdvance() / EM), y);
    }

    private TextLayout drawRuns(String text, AttributedString value, double x, double y, Align align, boolean halo) {
        TextLayout layout = layoutRuns(text, value);
        drawText(text, layout, x, y, align, 1.0 / EM, halo);
        return layout;
    }

    static TextLayout nativeLayout(StyledText content, AttributedString value, Font music,
                                   FontRenderContext context, double em) {
        String text = content.value();
        for (var segment : NativeTextAdvance.segments(content)) {
            var iterator = value.getIterator();
            iterator.setIndex(segment.start());
            var font = (Font) iterator.getAttribute(TextAttribute.FONT);
            if (font == null) continue;
            double actual = font.getStringBounds(text, segment.start(), segment.end(), context).getWidth();
            if (actual > 0) {
                double ratio = em * segment.advance() / actual;
                value.addAttribute(TextAttribute.FONT, font.deriveFont(AffineTransform.getScaleInstance(ratio, 1)),
                        segment.start(), segment.end());
            }
        }
        for (int i = 0; i < text.length(); i++) {
            var glyph = content.inlineAt(i);
            if (glyph == null) continue;
            if (!music.canDisplay(text.charAt(i)))
                throw new IllegalArgumentException("Missing native text glyph U+" + Integer.toHexString(text.charAt(i)));
            var font = music.deriveFont((float) (em * glyph.fontSize()));
            if (glyph.aspect() != 1) font = font.deriveFont(AffineTransform.getScaleInstance(glyph.aspect(), 1));
            value.addAttribute(TextAttribute.FONT, font, i, i + 1);
            if (glyph.baselineShift() != 0)
                value.addAttribute(TextAttribute.CHAR_REPLACEMENT,
                        new ShiftedInk(font.createGlyphVector(context, new char[]{text.charAt(i)}), em * glyph.baselineShift()), i, i + 1);
        }
        return scriptLayout(content, value, context, em);
    }

    static TextLayout scriptLayout(StyledText content, AttributedString value, FontRenderContext context, double em) {
        int start = 0;
        for (var run : content.runs()) {
            int end = start + run.text().length();
            double shift = run.style().baselineShift();
            if (shift != 0) {
                var part = new AttributedString(value.getIterator(), start, end);
                var layout = new TextLayout(part.getIterator(), context);
                value.addAttribute(TextAttribute.CHAR_REPLACEMENT,
                        new ShiftedInk(layout.getOutline(null), layout.getAdvance(), shift * em), start, start + 1);
                if (end > start + 1)
                    value.addAttribute(TextAttribute.CHAR_REPLACEMENT, new ShiftedInk(new java.awt.geom.Path2D.Double(), 0, 0), start + 1, end);
            }
            start = end;
        }
        return new TextLayout(value.getIterator(), context);
    }

    /** Preserve a positioned glyph or shaped run, including its horizontal advance. */
    private static final class ShiftedInk extends java.awt.font.GraphicAttribute {
        private final java.awt.Shape outline;
        private final float advance;

        ShiftedInk(java.awt.font.GlyphVector vector, double shift) {
            this(vector.getOutline(), vector.getGlyphMetrics(0).getAdvance(), shift);
        }

        ShiftedInk(Shape shape, float advance, double shift) {
            super(ROMAN_BASELINE);
            outline = AffineTransform.getTranslateInstance(0, shift).createTransformedShape(shape);
            this.advance = advance;
        }

        @Override public float getAscent() { return (float) Math.max(0, -outline.getBounds2D().getMinY()); }
        @Override public float getDescent() { return (float) Math.max(0, outline.getBounds2D().getMaxY()); }
        @Override public float getAdvance() { return advance; }
        @Override public java.awt.geom.Rectangle2D getBounds() { return outline.getBounds2D(); }
        @Override public java.awt.Shape getOutline(AffineTransform transform) {
            return transform == null ? outline : transform.createTransformedShape(outline);
        }
        @Override public void draw(java.awt.Graphics2D graphics, float x, float y) {
            graphics.fill(AffineTransform.getTranslateInstance(x, y).createTransformedShape(outline));
        }
    }

    private TextLayout layoutRuns(String text, AttributedString value) {
        return layoutRuns(text, value, null);
    }

    private TextLayout layoutRuns(String text, AttributedString value, StyledText styled) {
        var runs = Metronome.MUSIC.matcher(text);
        while (runs.find()) {
            for (int i = runs.start(); i < runs.end(); i++)
                if (!music.canDisplay(text.charAt(i)))
                    throw new IllegalArgumentException("Missing metronome glyph U+" + Integer.toHexString(text.charAt(i)));
            value.addAttribute(TextAttribute.FONT, music.deriveFont((float) (EM * Metronome.SIZE)), runs.start(), runs.end());
        }
        return styled == null ? new TextLayout(value.getIterator(), CONTEXT) : scriptLayout(styled, value, CONTEXT, EM);
    }

    private void drawColoredText(StyledText content, TextLayout layout, double x, double y, Align align) {
        double left = x - offset(align, layout.getAdvance() / EM);
        textLayer.append(out, content.value(), layout, left, y, 1.0 / EM);
        var move = AffineTransform.getTranslateInstance(left, y);
        move.scale(1.0 / EM, 1.0 / EM);
        var shape = layout.getOutline(null);
        var bounds = shape.getBounds2D().createUnion(new java.awt.geom.Rectangle2D.Double(
                0, -layout.getAscent(), layout.getAdvance(), layout.getAscent() + layout.getDescent()));
        int start = 0;
        for (var run : content.runs()) {
            int end = start + run.text().length();
            var area = new java.awt.geom.Area(shape);
            area.intersect(new java.awt.geom.Area(layout.getLogicalHighlightShape(start, end, bounds)));
            if (!area.isEmpty()) {
                color(run.style().argb());
                outline(move.createTransformedShape(area));
                out.append("f\n");
                restore();
            }
            start = end;
        }
    }

    private void drawDecorations(StyledText content, TextLayout layout, double left, double y) {
        int start = 0;
        for (var run : content.runs()) {
            int end = start + run.text().length();
            var rules = run.style().decoration();
            if (rules.visible()) {
                boolean colored = run.style().argb() != NoteColors.BLACK;
                if (colored) color(run.style().argb());
                // Each subpath is a visual highlight interval, even for mixed-direction text.
                var path = layout.getLogicalHighlightShape(start, end).getPathIterator(null);
                double[] point = new double[6];
                double min = 0, max = 0;
                while (!path.isDone()) {
                    int kind = path.currentSegment(point);
                    if (kind == PathIterator.SEG_MOVETO) min = max = point[0];
                    else if (kind == PathIterator.SEG_LINETO) {
                        min = Math.min(min, point[0]);
                        max = Math.max(max, point[0]);
                    } else if (kind == PathIterator.SEG_CLOSE && max > min) {
                        double a = left + min / EM, b = left + max / EM, size = run.style().printedSize();
                        double baseline = y + run.style().baselineShift();
                        rules(a, b, baseline + .13 * size, size, rules.underline(), 1);
                        rules(a, b, baseline - .83 * size, size, rules.overline(), -1);
                        rules(a, b, baseline - .31 * size, size, rules.strike(), 1);
                    }
                    path.next();
                }
                if (colored) restore();
            }
            start = end;
        }
    }

    private void rules(double a, double b, double y, double size, int count, int direction) {
        if (count == 0) return;
        out.append("q ").append(number(.055 * size)).append(" w ");
        for (int i = 0; i < count; i++) {
            double level = y + i * .105 * size * direction;
            out.append(number(a)).append(' ').append(number(level)).append(" m ")
                    .append(number(b)).append(' ').append(number(level)).append(" l ");
        }
        out.append("S Q\n");
    }

    private void drawText(String value, TextLayout layout, double x, double y, Align align, double scale, boolean halo) {
        double left = x - offset(align, layout.getAdvance() * scale);
        textLayer.append(out, value, layout, left, y, scale);
        var transform = AffineTransform.getTranslateInstance(left, y);
        transform.scale(scale, scale);
        Shape shape = layout.getOutline(transform);
        if (halo) {
            out.append("q 1 G .28 w ");
            outline(shape);
            out.append("S Q\n");
        }
        outline(shape);
        out.append("f\n");
    }
}
