package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Score-wide stroke settings. Alternating strokes inherit the score's beam dimensions. */
public record TremoloAppearance(boolean nativeGeometry, double width, double thickness, double distance, PairMode pairMode) {
    public enum PairMode { DETACHED, CONNECTED, CONNECTED_COMPACT }

    static final TremoloAppearance STANDARD = new TremoloAppearance(false, 1.2, .5, .8, PairMode.DETACHED);

    public TremoloAppearance {
        if (!(width > 0 && thickness > 0 && distance > 0 && Double.isFinite(width + thickness + distance))
                || pairMode == null) throw new IllegalArgumentException("Invalid tremolo appearance");
    }

    static TremoloAppearance nativeScore(Element styles, String version) {
        boolean nativeGeometry = version.startsWith("4.");
        double width = STANDARD.width, thickness = STANDARD.thickness, distance = STANDARD.distance;
        PairMode mode = PairMode.DETACHED;
        for (Element style : children(styles, "Style")) {
            nativeGeometry |= has(style, "tremoloWidth") || has(style, "tremoloLineWidth")
                    || has(style, "tremoloDistance") || has(style, "tremoloStyle");
            width = positive(style, "tremoloWidth", width);
            thickness = positive(style, "tremoloLineWidth", thickness);
            distance = positive(style, "tremoloDistance", distance);
            if (has(style, "tremoloStyle")) mode = switch (number(style, "tremoloStyle", 0)) {
                case 1 -> PairMode.CONNECTED;
                case 2 -> PairMode.CONNECTED_COMPACT;
                default -> PairMode.DETACHED;
            };
        }
        return nativeGeometry ? new TremoloAppearance(true, width, thickness, distance, mode) : STANDARD;
    }

    private static double positive(Element style, String tag, double fallback) {
        try {
            double value = decimal(style, tag, fallback);
            return value > 0 && Double.isFinite(value) ? value : fallback;
        } catch (NumberFormatException ignored) { return fallback; }
    }
}
