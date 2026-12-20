package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Tapered slur and tie weights in staff spaces. The centre width includes both edges. */
public record SlurStyle(double tip, double middle, double dotted) {
    public static final SlurStyle DEFAULT = new SlurStyle(.05, .29, .10);

    public SlurStyle {
        if (!(tip > 0 && middle > 0 && dotted > 0) || !Double.isFinite(tip + middle + dotted))
            throw new IllegalArgumentException("Invalid slur widths");
    }

    static SlurStyle nativeScore(Element styles, String prefix) {
        for (Element style : children(styles, "Style")) {
            double end = decimal(style, prefix + "EndWidth", DEFAULT.tip);
            double mid = decimal(style, prefix + "MidWidth", .21);
            double dots = decimal(style, prefix + "DottedWidth", DEFAULT.dotted);
            // Native midpoint settings control both cubic handles. At the
            // midpoint their combined weight is three quarters of the spread.
            return new SlurStyle(end, end + 1.5 * Math.max(0, mid - end), dots);
        }
        return DEFAULT;
    }

    double spread(double span) {
        double reach = .5 + .125 * Math.min(4, span);
        return Math.max(0, middle - tip) * reach / .75;
    }

    Scene.Curve apply(Scene.Curve c, double scale) {
        if (scale == 1 && equals(DEFAULT)) return c;
        var pattern = c.stroke();
        double width = (pattern.solid() ? tip : dotted) * scale;
        if (!pattern.solid() && width != DEFAULT.dotted) {
            double factor = width / DEFAULT.dotted;
            pattern = new StrokePattern(pattern.ink() * factor, pattern.gap() * factor, pattern.cap());
        }
        double span = Math.hypot(c.endX() - c.x(), c.endY() - c.y()) / scale;
        return new Scene.Curve(c.kind(), c.x(), c.y(), c.endX(), c.endY(), c.leftLift(), c.rightLift(),
                spread(span) * scale, pattern, c.explicitArm(), c.explicitRightArm(), width, c.argb());
    }
}
