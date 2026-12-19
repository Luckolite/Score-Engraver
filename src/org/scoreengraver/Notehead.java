package org.scoreengraver;

/** SMuFL whole, half and filled glyphs and optical half-widths in staff spaces. */
public enum Notehead {
    NORMAL(0xe0a2, .85, 0xe0a3, .59, 0xe0a4, .59),
    CROSS(0xe0a7, .75, 0xe0a8, .67, 0xe0a9, .58),
    PLUS(0xe0ad, .57, 0xe0ae, .52, 0xe0af, .5),
    CIRCLE_X(0xe0b1, .5, 0xe0b2, .5, 0xe0b3, .5),
    SQUARE(0xe0b8, .63, 0xe0b8, .63, 0xe0b9, .63),
    TRIANGLE(0xe0bb, .64, 0xe0bc, .57, 0xe0be, .59),
    INVERTED_TRIANGLE(0xe0c4, .64, 0xe0c5, .57, 0xe0c7, .58),
    DIAMOND(0xe0d8, .83, 0xe0d9, .49, 0xe0db, .49);

    private static final int FIRST = 0xe0a2;
    private static final double[] WIDTHS = new double[0xe0dc - FIRST];
    static {
        for (Notehead shape : values())
            for (int i = 0; i < shape.codes.length; i++) WIDTHS[shape.codes[i] - FIRST] = shape.radii[i];
    }

    private final int[] codes;
    private final double[] radii;

    Notehead(int whole, double w, int half, double h, int filled, double f) {
        codes = new int[]{whole, half, filled};
        radii = new double[]{w, h, f};
    }

    int glyph(int value) { return codes[value == 1 ? 0 : value == 2 ? 1 : 2]; }

    // Bravura's filled head is 1.18 spaces wide. Enlarge standard heads
    // around their centres while keeping the staff, flags and rests at pitch scale.
    static double opticalScaleForGlyph(int code) {
        return switch (code) {
            case 0xe0a2 -> 1.05;
            case 0xe0a3, 0xe0a4 -> 1.08;
            default -> 1;
        };
    }

    double opticalScale(int value) { return opticalScaleForGlyph(glyph(value)); }

    double printedRadius(int value) {
        return radius(glyph(value)) * opticalScale(value);
    }

    static double radius(int code) {
        return code >= FIRST && code - FIRST < WIDTHS.length ? WIDTHS[code - FIRST] : 0;
    }

    static Notehead musicXml(String name) {
        // MusicXML calls the upright plus a cross. MSCX reserves cross for X.
        return name.equals("cross") ? PLUS : parse(name);
    }

    static Notehead parse(String name) {
        return switch (name) {
            case "x", "cross" -> CROSS;
            case "crossed", "plus" -> PLUS;
            case "circle-x", "xcircle" -> CIRCLE_X;
            case "square" -> SQUARE;
            case "triangle", "triangle-up" -> TRIANGLE;
            case "inverted triangle", "triangle-down" -> INVERTED_TRIANGLE;
            case "diamond", "diamond-old" -> DIAMOND;
            default -> NORMAL;
        };
    }
}
