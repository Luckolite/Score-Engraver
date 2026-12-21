package org.scoreengraver;

import static org.scoreengraver.Score.Clef;

/** Historical clef forms share the usual staff pitch references, with their individual glyph bearings. */
final class HistoricalClefs {
    private HistoricalClefs() {}

    record Shape(double width, double ascent, double descent, double offset) {
        Shape(double width, double ascent, double descent) { this(width, ascent, descent, 0); }
    }

    static Shape shape(int glyph) {
        return switch (glyph) {
            case 0xe055 -> new Shape(4.176, 4.392, 2.632);
            case 0xe056 -> new Shape(3.368, 4.392, 2.632);
            case 0xe057 -> new Shape(2.664, 4.404, 3.600);
            case 0xe060 -> new Shape(2.336, 1.996, 1.996, -.5);
            case 0xf406 -> new Shape(3.404, 1.044, 2.340);
            case 0xf407 -> new Shape(4.164, 1.092, 2.328);
            case 0xf408 -> new Shape(3.452, 2.564, 3.116);
            case 0xf4bf -> new Shape(2.572, 2.152, 2.156);
            default -> null;
        };
    }

    static double extraWidth(int glyph) {
        Shape shape = shape(glyph);
        return shape == null ? 0 : Math.max(0, shape.width - 2.8);
    }

    static double verticalOffset(int glyph) {
        Shape shape = shape(glyph);
        return shape == null ? 0 : shape.offset;
    }

    static Clef nativeType(String type) {
        return switch (type) {
            case "G8vbo" -> variant("G", 2, -1, 0xe055);
            case "G8vbc" -> variant("G", 2, -1, 0xe056);
            case "G8vbp" -> variant("G", 2, 0, 0xe057);
            case "C_19C" -> new Clef(30, 0xe060, 3);
            case "C1_F18C" -> variant("C", 1, 0, 0xf408);
            case "C3_F18C" -> variant("C", 3, 0, 0xf408);
            case "C4_F18C" -> variant("C", 4, 0, 0xf408);
            case "C1_F20C" -> variant("C", 1, 0, 0xf4bf);
            case "C3_F20C" -> variant("C", 3, 0, 0xf4bf);
            case "C4_F20C" -> variant("C", 4, 0, 0xf4bf);
            case "F_F18C" -> variant("F", 4, 0, 0xf406);
            case "F_19C" -> variant("F", 4, 0, 0xf407);
            default -> null;
        };
    }

    private static Clef variant(String sign, int line, int octave, int glyph) {
        Clef standard = Clef.of(sign, line, octave);
        return new Clef(standard.bottomStep(), glyph, line);
    }
}
