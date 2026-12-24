package org.scoreengraver;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;
import android.text.style.ReplacementSpan;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import static org.scoreengraver.Scene.Align;
import static org.scoreengraver.Scene.HorizontalClip;

/** Canvas implementation of shared notation paths and text. */
final class AndroidDrawing extends Drawing {
    private static final float EM = 1000;
    private final Canvas canvas;
    private final ArrayDeque<Integer> colors = new ArrayDeque<>();
    private int currentColor = Color.BLACK;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Path path = new Path();
    private final Path glyph = new Path();
    private final Typeface music;
    private final Map<RasterAsset, Bitmap> images = new HashMap<>();
    private final Map<Type, Typeface> faces = new HashMap<>();

    AndroidDrawing(Canvas canvas, Typeface music) {
        this.canvas = canvas;
        this.music = music;
    }

    private record FontRun(Typeface face, float size, int color, int baselineShift) {
        FontRun(Typeface face, float size, int color) { this(face, size, color, 0); }
    }

    private void save() { canvas.save(); colors.push(currentColor); }
    @Override void color(int argb) { save(); currentColor = argb; }
    @Override void rotate(double x, double y, double angle) {
        save();
        canvas.translate((float) x, (float) y);
        canvas.rotate((float) Math.toDegrees(angle));
    }
    @Override void scale(double x, double y, double factor) {
        save();
        canvas.translate((float) x, (float) y);
        canvas.scale((float) factor, (float) factor);
    }
    @Override void clip(java.util.List<HorizontalClip> ranges, double top, double bottom) {
        save();
        if (ranges.size() == 1) {
            var range = ranges.get(0);
            canvas.clipRect((float) range.left(), (float) top, (float) range.right(), (float) bottom);
        } else {
            var union = new Path();
            for (HorizontalClip range : ranges)
                union.addRect((float) range.left(), (float) top, (float) range.right(), (float) bottom, Path.Direction.CW);
            canvas.clipPath(union);
        }
    }
    @Override void restore() { canvas.restore(); currentColor = colors.pop(); }

    @Override void begin(String tag, double stroke, boolean filled, StrokePattern pattern) {
        path.reset();
        brush.setColor(currentColor);
        brush.setStyle(filled ? (stroke > 0 ? Paint.Style.FILL_AND_STROKE : Paint.Style.FILL) : Paint.Style.STROKE);
        brush.setStrokeWidth((float) stroke);
        brush.setStrokeCap(pattern.cap() == StrokePattern.Cap.SQUARE ? Paint.Cap.SQUARE
                : roundCaps(tag) || pattern.cap() == StrokePattern.Cap.ROUND ? Paint.Cap.ROUND : Paint.Cap.BUTT);
        brush.setStrokeJoin(filled && stroke > 0 ? Paint.Join.ROUND : Paint.Join.MITER);
        brush.setPathEffect(pattern.solid() ? null : new DashPathEffect(new float[] {(float) pattern.ink(), (float) pattern.gap()}, 0));
    }
    @Override void move(double x, double y) { path.moveTo((float) x, (float) y); }
    @Override void line(double x, double y) { path.lineTo((float) x, (float) y); }
    @Override void cubic(double ax, double ay, double bx, double by, double x, double y) {
        path.cubicTo((float) ax, (float) ay, (float) bx, (float) by, (float) x, (float) y);
    }
    @Override void close() { path.close(); }
    @Override void end() { canvas.drawPath(path, brush); }

    @Override void raster(Scene.Raster image) {
        Bitmap bitmap = images.computeIfAbsent(image.asset(), asset -> {
            byte[] bytes = asset.bytes();
            Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (decoded == null) throw new IllegalArgumentException("Unsupported raster image");
            return decoded;
        });
        brush.setColor(Color.WHITE);
        brush.setStyle(Paint.Style.FILL);
        brush.setPathEffect(null);
        brush.setFilterBitmap(true);
        canvas.drawBitmap(bitmap, null, new RectF((float) image.x(), (float) image.y(),
                (float) (image.x() + image.width()), (float) (image.y() + image.height())), brush);
    }

    private static double offset(Align align, double width) {
        return switch (align) { case LEFT -> 0; case CENTER -> width / 2; case RIGHT -> width; };
    }

    private static int flags(boolean bold, boolean italic) {
        return (bold ? Typeface.BOLD : 0) | (italic ? Typeface.ITALIC : 0);
    }

    private Typeface face(Type type) {
        return faces.computeIfAbsent(type, value -> Typeface.create(value.face() == Face.SANS ? "sans-serif" : "serif",
                flags(value.bold(), value.italic())));
    }

    private Typeface face(Score.TextStyle style) {
        int flags = flags(style.bold(), style.italic());
        Typeface fallback = Typeface.create(Typeface.DEFAULT, flags);
        for (String family : style.families()) {
            Typeface candidate = Typeface.create(family, flags);
            if (TextFonts.generic(family) || !candidate.equals(fallback)) return candidate;
        }
        return face(new Type(style.size(), style.bold(), style.italic()));
    }

    private void music(String value, double x, double y, Align align, Type type) {
        brush.setTypeface(music);
        brush.setTextSize(EM);
        brush.setStyle(Paint.Style.FILL);
        brush.setPathEffect(null);
        float sx = (float) (type.size() / EM), sy = (float) (type.height() / EM);
        x -= offset(align, brush.measureText(value) * sx);
        int saved = canvas.save();
        canvas.translate((float) x, (float) y);
        canvas.scale(sx, sy);
        float at = 0;
        for (int i = 0; i < value.length(); i++) {
            String symbol = String.valueOf(value.charAt(i));
            if (!brush.hasGlyph(symbol)) throw new IllegalArgumentException("Missing music glyph U+" + Integer.toHexString(value.charAt(i)));
            int backing = Notehead.backing(value.charAt(i));
            if (backing != 0) paintGlyph(String.valueOf((char) backing), at, Color.WHITE);
            paintGlyph(symbol, at, currentColor);
            at += brush.measureText(symbol);
        }
        canvas.restoreToCount(saved);
    }

    private void paintGlyph(String value, float x, int color) {
        glyph.reset();
        brush.setColor(color);
        brush.getTextPath(value, 0, value.length(), x, 0, glyph);
        float weight = (float) (Notehead.outlineWeight(value.charAt(0)) * EM / 4);
        if (weight > 0) {
            brush.setStyle(Paint.Style.FILL_AND_STROKE);
            brush.setStrokeJoin(Paint.Join.ROUND);
            brush.setStrokeWidth(weight);
        }
        canvas.drawPath(glyph, brush);
        if (weight > 0) brush.setStyle(Paint.Style.FILL);
    }

    private void span(SpannableString value, int start, int end, FontRun font) {
        value.setSpan(new MetricAffectingSpan() {
            @Override public void updateDrawState(TextPaint paint) { updateMeasureState(paint); paint.setColor(font.color()); }
            @Override public void updateMeasureState(TextPaint paint) {
                paint.setTypeface(font.face());
                paint.setTextSize(font.size());
                paint.baselineShift += font.baselineShift();
            }
        }, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private StaticLayout shapeNative(SpannableString value, StyledText content) {
        for (var segment : NativeTextAdvance.segments(content))
            value.setSpan(new MeasuredTextSpan(segment), segment.start(), segment.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        for (int i = 0; i < value.length(); i++) {
            var glyph = content.inlineAt(i);
            if (glyph == null) continue;
            if (glyph.aspect() != 1) {
                value.setSpan(new NativeMusicSpan(glyph), i, i + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            value.setSpan(new MetricAffectingSpan() {
                @Override public void updateDrawState(TextPaint paint) { updateMeasureState(paint); }
                @Override public void updateMeasureState(TextPaint paint) {
                    paint.setTypeface(music);
                    paint.setTextSize((float) (EM * glyph.fontSize()));
                    paint.setTextScaleX(1);
                    paint.baselineShift += (int) Math.round(EM * glyph.baselineShift());
                }
            }, i, i + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return staticLayout(value);
    }

    /** Match native text advances through a Canvas transform; old PDF backends corrupt Paint text scaling. */
    private final class MeasuredTextSpan extends ReplacementSpan {
        private final NativeTextAdvance.Segment segment;
        MeasuredTextSpan(NativeTextAdvance.Segment segment) { this.segment = segment; }

        private Paint measuredPaint(Paint original) {
            var result = new Paint(original);
            result.setTypeface(face(segment.style()));
            result.setTextSize((float) (EM * segment.style().printedSize()));
            result.setColor(segment.style().argb());
            return result;
        }

        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
            if (metrics != null) measuredPaint(paint).getFontMetricsInt(metrics);
            return (int) Math.round(EM * segment.advance());
        }

        @Override public void draw(Canvas target, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
            var font = measuredPaint(paint);
            double measured = font.measureText(text, start, end);
            if (measured <= 0) return;
            int saved = target.save();
            target.translate(x, y);
            target.scale((float) (EM * segment.advance() / measured), 1);
            target.drawText(text, start, end, 0, 0, font);
            target.restoreToCount(saved);
        }
    }

    /** Draw the optical aspect on the Canvas, including Android's PDF Canvas. */
    private final class NativeMusicSpan extends ReplacementSpan {
        private final NativeTextSymbol.Inline glyph;
        NativeMusicSpan(NativeTextSymbol.Inline glyph) { this.glyph = glyph; }

        private Paint musicPaint(Paint original) {
            var result = new Paint(original);
            result.setTypeface(music);
            result.setTextSize((float) (EM * glyph.fontSize()));
            result.setTextScaleX(1);
            return result;
        }

        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
            if (metrics != null) {
                int shift = paint instanceof TextPaint textPaint ? textPaint.baselineShift : 0;
                metrics.top = metrics.ascent = -(int) Math.ceil(EM * glyph.rise()) + shift;
                metrics.bottom = metrics.descent = (int) Math.ceil(EM * glyph.drop()) + shift;
                if (shift != 0) {
                    metrics.top = metrics.ascent = Math.min(0, metrics.ascent);
                    metrics.bottom = metrics.descent = Math.max(0, metrics.descent);
                }
            }
            return Math.round(musicPaint(paint).measureText(text, start, end) * (float) glyph.aspect());
        }

        @Override public void draw(Canvas target, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
            int saved = target.save();
            int shift = paint instanceof TextPaint textPaint ? textPaint.baselineShift : 0;
            target.translate(x, y + (float) (EM * glyph.baselineShift()) + shift);
            target.scale((float) glyph.aspect(), 1);
            target.drawText(text, start, end, 0, 0, musicPaint(paint));
            target.restoreToCount(saved);
        }
    }

    private StaticLayout shape(SpannableString value) {
        var signs = Metronome.MUSIC.matcher(value);
        while (signs.find()) {
            value.setSpan(new MetricAffectingSpan() {
                @Override public void updateDrawState(TextPaint paint) { updateMeasureState(paint); }
                @Override public void updateMeasureState(TextPaint paint) {
                    paint.setTypeface(music);
                    paint.setTextSize(EM * Metronome.SIZE);
                }
            }, signs.start(), signs.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return staticLayout(value);
    }

    private StaticLayout staticLayout(SpannableString value) {
        float width = android.text.Layout.getDesiredWidth(value, text);
        return StaticLayout.Builder.obtain(value, 0, value.length(), text, Math.max(1, (int) Math.ceil(width) + 1))
                .setIncludePad(false).build();
    }

    private static float advance(StaticLayout layout) { return layout.getLineWidth(0); }

    private void print(StaticLayout layout, double x, double y, Align align) {
        int saved = canvas.save();
        canvas.translate((float) (x - offset(align, advance(layout) / EM)), (float) y);
        canvas.scale(1 / EM, 1 / EM);
        canvas.translate(0, -layout.getLineBaseline(0));
        layout.draw(canvas);
        canvas.restoreToCount(saved);
    }

    @Override void text(String value, double x, double y, Align align, Type type, boolean halo) {
        if (value.isEmpty()) return;
        if (type.face() == Face.MUSIC) { music(value, x, y, align, type); return; }
        var block = new SpannableString(value);
        span(block, 0, value.length(), new FontRun(face(type), (float) (EM * type.size()), currentColor));
        var layout = shape(block);
        if (halo) {
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(.28f * EM);
            var backdrop = new SpannableString(value);
            span(backdrop, 0, value.length(), new FontRun(face(type), (float) (EM * type.size()), Color.WHITE));
            print(shape(backdrop), x, y, align);
            text.setStyle(Paint.Style.FILL);
        }
        print(layout, x, y, align);
    }

    @Override void styled(StyledText content, double x, double y, Align align) {
        var block = new SpannableString(content.value());
        int at = 0;
        for (var run : content.runs()) {
            var style = run.style();
            int end = at + run.text().length();
            span(block, at, end, new FontRun(face(style), (float) (EM * style.printedSize()), style.argb(), (int) Math.round(EM * style.baselineShift())));
            at = end;
        }
        var layout = content.hasNativeMusic() || NativeTextAdvance.applies(content) ? shapeNative(block, content) : shape(block);
        print(layout, x, y, align);
        double left = x - offset(align, advance(layout) / EM);
        at = 0;
        for (var run : content.runs()) {
            int end = at + run.text().length();
            var style = run.style();
            if (style.decoration().visible()) {
                double startX = left + layout.getPrimaryHorizontal(at) / EM;
                double endX = left + layout.getPrimaryHorizontal(end) / EM;
                decorate(style, Math.min(startX, endX), Math.max(startX, endX), y);
            }
            at = end;
        }
    }

    private void decorate(Score.TextStyle style, double left, double right, double baseline) {
        var marks = style.decoration();
        color(style.argb());
        baseline += style.baselineShift();
        double size = style.printedSize(), stroke = Math.max(.04, size * .055);
        for (int i = 0; i < marks.underline(); i++) segment(left, baseline + size * (.12 + .10 * i), right, baseline + size * (.12 + .10 * i), stroke);
        for (int i = 0; i < marks.overline(); i++) segment(left, baseline - size * (.87 + .10 * i), right, baseline - size * (.87 + .10 * i), stroke);
        for (int i = 0; i < marks.strike(); i++) segment(left, baseline - size * (.36 + .10 * i), right, baseline - size * (.36 + .10 * i), stroke);
        restore();
    }
}
