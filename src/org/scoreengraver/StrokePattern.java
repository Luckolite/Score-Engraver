package org.scoreengraver;

import org.w3c.dom.Element;

/** Repeating stroke lengths in staff spaces. Solid slurs and ties use filled outlines. */
public record StrokePattern(double ink, double gap, Cap cap) {
    public enum Cap { BUTT, ROUND, SQUARE }

    public static final StrokePattern SOLID = new StrokePattern(0, 0, Cap.BUTT);
    public static final StrokePattern DOTTED = new StrokePattern(0, .2, Cap.ROUND);
    public static final StrokePattern DASHED = new StrokePattern(.3, .3, Cap.SQUARE);
    public static final StrokePattern LONG_DASHED = new StrokePattern(.5, .6, Cap.SQUARE);
    static final StrokePattern TEXT = new StrokePattern(.85, .45, Cap.BUTT);

    public StrokePattern {
        if (cap == null || !Double.isFinite(ink + gap) || ink < 0 || gap < 0 || gap == 0 && ink != 0)
            throw new IllegalArgumentException("Invalid stroke pattern");
    }

    boolean solid() { return gap == 0; }

    /** Fit whole dashes to both ends of an octave line, including its hook. */
    static StrokePattern octave(double length) {
        // An odd number of alternating equal strokes and spaces ends in ink.
        long gaps = Math.max(0, Math.round((length / .66 - 1) / 2));
        if (gaps == 0) return SOLID;
        double unit = length / (2 * gaps + 1);
        return new StrokePattern(unit, unit, Cap.BUTT);
    }

    static StrokePattern nativeLine(Element detail) {
        return switch (Xml.text(detail, "lineType")) {
            case "1" -> DOTTED;
            case "2" -> DASHED;
            case "3" -> LONG_DASHED;
            default -> SOLID;
        };
    }

    static StrokePattern musicXml(Element mark) {
        return switch (mark.getAttribute("line-type")) {
            case "dotted" -> DOTTED;
            case "dashed" -> new StrokePattern(length(mark, "dash-length", DASHED.ink),
                    length(mark, "space-length", DASHED.gap), Cap.SQUARE);
            default -> SOLID;
        };
    }

    private static double length(Element mark, String name, double fallback) {
        String value = mark.getAttribute(name);
        if (value.isBlank()) return fallback;
        try {
            double spaces = Double.parseDouble(value) / 10;
            if (spaces >= .01 && Double.isFinite(spaces)) return spaces;
        } catch (NumberFormatException ignored) {
            // Keep the normal rhythm of dashes when a length is malformed.
        }
        return fallback;
    }
}
