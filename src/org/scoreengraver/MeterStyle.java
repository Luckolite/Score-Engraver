package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Xml.*;

/** Dimensions of an in-staff meter. The row gap scales with the signs, the baseline shift does not. */
public record MeterStyle(double width, double height, double rowGap, double offset) {
    static final MeterStyle DEFAULT = new MeterStyle(1, 1, 0, 0);

    public MeterStyle {
        if (!(width > 0 && width <= 10 && height > 0 && height <= 10)
                || !Double.isFinite(rowGap) || !Double.isFinite(offset))
            throw new IllegalArgumentException("Invalid meter dimensions");
    }

    static MeterStyle nativeScore(Element root) {
        double w = 1, h = 1, gap = 0, y = 0;
        for (Element style : children(root, "Style")) {
            for (Element scale : children(style, "timeSigNormalScale")) {
                w = dimension(scale, "w", w);
                h = dimension(scale, "h", h);
            }
            gap = decimal(style, "timeSigNormalNumDist", gap);
            y = decimal(style, "timeSigNormalY", y);
        }
        if (w == 1 && h == 1 && gap == 0 && y == 0) return DEFAULT;
        return new MeterStyle(w, h, gap, y);
    }

    private static double dimension(Element scale, String attribute, double fallback) {
        String value = scale.getAttribute(attribute);
        if (value.isBlank()) return fallback;
        double size = Double.parseDouble(value);
        return size > 0 && size <= 10 ? size : fallback;
    }

    void apply(List<Ink> ink, int first, double x, double middle) {
        for (int i = first; i < ink.size(); i++) {
            Ink mark = ink.get(i);
            if (mark instanceof Glyph g) {
                double dy = g.y() - middle;
                double shift = Math.signum(dy) * rowGap / 2;
                ink.set(i, new Glyph(g.code(), x + (g.x() - x) * width, middle + offset + (dy + shift) * height,
                        g.scale() * width, g.noteAccidental(), g.verticalScale() * height));
            } else if (mark instanceof Line l) {
                ink.set(i, new Line(x + (l.x() - x) * width, middle + offset + (l.y() - middle) * height,
                        x + (l.endX() - x) * width, middle + offset + (l.endY() - middle) * height,
                        l.thickness() * (l.x() == l.endX() ? width : height)));
            }
        }
    }
}
