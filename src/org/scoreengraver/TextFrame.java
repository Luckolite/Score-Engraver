package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Enclosure.Shape.*;
import static org.scoreengraver.Scene.Align;
import static org.scoreengraver.Score.TextStyle;

/** Shared placement and outline geometry. The label origin is the left edge and first baseline. */
record TextFrame(double width, double height, double ascent, double leading, List<StyledText> lines) {
    static TextFrame measure(StyledText text, TextStyle style) {
        var frame = style.enclosure();
        var lines = text.lines();
        if (frame.nativeGeometry()) {
            frame = frame.withPadding(frame.padding() + frame.stroke() / 2);
            if (frame.visible() && lines.size() == 1 && NativeFrameMetrics.supports(text, style)) {
                var metrics = NativeFrameMetrics.measure(text, style.size());
                return fit(frame, metrics.width(), metrics.rise() + metrics.drop(),
                        (metrics.rise() - metrics.drop()) / 2, 0, lines);
            }
        }
        double size = text.height(style.size()), leading = 1.25 * size;
        double span = (lines.size() - 1) * leading;
        double w = 0;
        for (var line : lines) w = Math.max(w, line.width(style.size()));
        if (text.runs().isEmpty() && style.bold()) w *= 1.1;
        // Uppercase rehearsal letters and digits have no descenders.
        boolean capitals = text.value().codePoints().allMatch(c -> c >= 'A' && c <= 'Z' || c >= '0' && c <= '9');
        double h = (capitals ? .73 : .91) * size + span;
        return fit(frame, w, h, (capitals ? .34 : .27) * size - span / 2, leading, lines);
    }

    static double proportionalWidth(StyledText text, TextStyle style) {
        double width = 0;
        for (var line : text.lines()) {
            double w = line.width(style.size(), TextMetrics::instrumentEms);
            if (line.runs().isEmpty() && style.bold()) w *= 1.1;
            width = Math.max(width, w);
        }
        return width;
    }

    static TextFrame instrumentChange(StyledText text, TextStyle style) {
        return opticalText(text, style, true);
    }

    static TextFrame rehearsal(StyledText text, TextStyle style) {
        return opticalText(text, style, false);
    }

    private static TextFrame opticalText(StyledText text, TextStyle style, boolean instrument) {
        var enclosure = style.enclosure();
        // The requested padding measures to the inner edge of the printed border.
        var frame = enclosure.withPadding(enclosure.padding() + enclosure.stroke() / 2);
        var lines = text.lines();
        double leading = 1.25 * text.height(style.size()), rise = 0, drop = 0;
        for (int i = 0; i < lines.size(); i++) {
            var bounds = instrument ? TextMetrics.instrumentChangeBounds(lines.get(i), style)
                    : TextMetrics.inkBounds(lines.get(i), style.size());
            rise = Math.max(rise, bounds.rise() - i * leading);
            drop = Math.max(drop, bounds.drop() + i * leading);
        }
        return fit(frame, proportionalWidth(text, style), rise + drop, (rise - drop) / 2, leading, lines);
    }

    static TextFrame fit(Enclosure frame, double w, double h, double baseline, double leading, List<StyledText> lines) {
        boolean nativeGeometry = frame.nativeGeometry();
        var shape = frame.shape();
        double padding = frame.visible() ? frame.padding() : 0;
        double offset = 0;
        if (shape == CIRCLE) {
            w = h = nativeGeometry ? Math.max(w, h) : Math.hypot(w, h);
        } else if (shape == RECTANGLE && nativeGeometry) {
            w = Math.max(w, h);
        } else if (shape == SQUARE) {
            w = h = Math.max(w, h);
        } else if (shape == TRIANGLE) {
            // At half height the triangle is half as wide as the base.
            w = 2 * w + 2 * padding;
            h = 2 * h + 2 * padding;
            offset = (h + 2 * padding) / 4;
        } else if (shape == OVAL || shape.sides() > 0) {
            // Fit text corners inside the polygon's inscribed ellipse.
            double scale = Math.sqrt(2) / (shape == OVAL ? 1 : Math.cos(Math.PI / shape.sides()));
            w *= scale;
            h *= scale;
        }
        w += 2 * padding;
        h += 2 * padding;
        return new TextFrame(w, h, h / 2 + baseline + offset, leading, lines);
    }

    void border(Drawing pen, Scene.Label label) {
        border(pen, label.style().enclosure(), label.x(), label.y());
    }

    void border(Drawing pen, Enclosure frame, double x, double y) {
        if (!frame.visible()) return;
        if (frame.background() != null && (frame.background() >>> 24) != 0) {
            pen.color(frame.background());
            pen.begin("enclosure", 0, true, false);
            outline(pen, frame, x, y - ascent);
            pen.end();
            pen.restore();
        }
        if (frame.stroke() > 0 && (frame.foreground() == null || (frame.foreground() >>> 24) != 0)) {
            if (frame.foreground() != null) pen.color(frame.foreground());
            pen.begin("enclosure", frame.stroke(), false, false);
            outline(pen, frame, x, y - ascent);
            pen.end();
            if (frame.foreground() != null) pen.restore();
        }
    }

    void draw(Drawing pen, Scene.Label label) {
        var style = label.style();
        border(pen, label);
        double x = label.x() + width / 2, y = label.y();
        var type = new Drawing.Type(style.size(), style.bold(), style.italic());
        for (var line : lines) {
            if (!line.runs().isEmpty()) pen.styled(line, x, y, Align.CENTER);
            else if (!line.value().isBlank() && style.hasExplicitAppearance())
                pen.styled(new StyledText(line.value(), List.of(new StyledText.Run(line.value(), style))), x, y, Align.CENTER);
            else if (!line.value().isBlank()) pen.text(line.value(), x, y, Align.CENTER, type, false);
            y += leading;
        }
    }

    private void outline(Drawing pen, Enclosure frame, double x, double y) {
        var shape = frame.shape();
        double r = x + width, b = y + height;
        if (shape == BRACKET || shape == INVERTED_BRACKET) {
            double open = shape == BRACKET ? b : y, closed = shape == BRACKET ? y : b;
            pen.move(x, open);
            pen.line(x, closed);
            pen.line(r, closed);
            pen.line(r, open);
            return;
        }
        int n = shape.sides();
        if (shape == TRIANGLE) {
            pen.move(x + width / 2, y);
            pen.line(r, b);
            pen.line(x, b);
        } else if (n > 0) {
            pen.move(x + width / 2, y);
            for (int i = 1; i < n; i++) {
                double angle = i * 2 * Math.PI / n;
                pen.line(x + width * (1 + Math.sin(angle)) / 2, y + height * (1 - Math.cos(angle)) / 2);
            }
        } else {
            boolean ellipse = shape == CIRCLE || shape == OVAL;
            double radius = frame.nativeGeometry() ? frame.roundness() : frame.roundness() * Math.min(width, height) / 200;
            double rx = ellipse ? width / 2 : Math.min(radius, width / 2);
            double ry = ellipse ? height / 2 : Math.min(radius, height / 2);
            double k = .55228474983; // Quarter-circle cubic tangent length.
            double dx = (1 - k) * rx, dy = (1 - k) * ry;
            pen.move(x + rx, y);
            pen.line(r - rx, y);
            if (rx > 0) pen.cubic(r - dx, y, r, y + dy, r, y + ry);
            pen.line(r, b - ry);
            if (rx > 0) pen.cubic(r, b - dy, r - dx, b, r - rx, b);
            pen.line(x + rx, b);
            if (rx > 0) pen.cubic(x + dx, b, x, b - dy, x, b - ry);
            pen.line(x, y + ry);
            if (rx > 0) pen.cubic(x, y + dy, x + dx, y, x + rx, y);
        }
        pen.close();
    }
}
