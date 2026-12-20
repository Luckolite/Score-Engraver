package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;

/** Optional pitch signs, with ink bounds in staff spaces. Explicit source alterations take precedence. */
record Microtone(String name, int code, double cents, double left, double width, double ascent, double descent) {
    private static final Map<String, Microtone> NAMES = new HashMap<>();
    private static final Microtone[] GLYPHS = new Microtone[0xe462 - 0xe270];

    static {
        add("quarter-flat", "accidentalQuarterToneFlatStein", 0xe280, -50, 0, 0.908, 1.756, 0.7);
        add("quarter-sharp", "accidentalQuarterToneSharpStein", 0xe282, 50, 0, 0.716, 1.228, 1.412);
        add("three-quarters-flat", "accidentalThreeQuarterTonesFlatZimmermann", 0xe281, -150, 0, 1.864, 1.756, 0.7);
        add("three-quarters-sharp", "accidentalThreeQuarterTonesSharpStein", 0xe283, 150, 0, 1.268, 1.476, 1.388);
        add("sharp-down", "accidentalQuarterToneSharpArrowDown", 0xe275, 50, -0.112, 1.108, 1.396, 2.136);
        add("sharp-up", "accidentalThreeQuarterTonesSharpArrowUp", 0xe274, 150, 0, 1.1, 2.12, 1.388);
        add("natural-down", "accidentalQuarterToneFlatNaturalArrowDown", 0xe273, -50, 0, 1, 1.344, 2.172);
        add("natural-up", "accidentalQuarterToneSharpNaturalArrowUp", 0xe272, 50, -0.104, 0.952, 2.188, 1.36);
        add("flat-down", "accidentalThreeQuarterTonesFlatArrowDown", 0xe271, -150, -0.156, 1.16, 1.768, 1.672);
        add("flat-up", "accidentalQuarterToneFlatArrowUp", 0xe270, -50, -0.168, 1.16, 2.316, 0.708);
        add("double-sharp-down", "accidentalThreeQuarterTonesSharpArrowDown", 0xe277, 150, -0.192, 1.184, 0.488, 1.46);
        add("double-sharp-up", "accidentalFiveQuarterTonesSharpArrowUp", 0xe276, 250, 0, 1.184, 1.448, 0.5);
        add("flat-flat-down", "accidentalFiveQuarterTonesFlatArrowDown", 0xe279, -250, -0.24, 1.892, 1.768, 1.672);
        add("flat-flat-up", "accidentalThreeQuarterTonesFlatArrowUp", 0xe278, -150, 0, 1.644, 2.492, 0.7);
        add("arrow-down", "accidentalArrowDown", 0xe27b, -50, 0, 0.74, 1.552, 0.508);
        add("arrow-up", "accidentalArrowUp", 0xe27a, 50, 0, 0.74, 1.56, 0.5);
        add("slash-quarter-sharp", "accidentalKucukMucennebSharp", 0xe446, 56, -0.004, 1.36, 1.284, 1.352);
        add("slash-sharp", "accidentalBuyukMucennebSharp", 0xe447, 89, 0, 1.364, 1.392, 1.4);
        add("slash-flat", "accidentalBakiyeFlat", 0xe442, -44, -0.004, 1.148, 1.756, 0.7);
        add("double-slash-flat", "accidentalBuyukMucennebFlat", 0xe440, -89, 0, 1.148, 1.752, 0.696);
        add("sharp-1", "accidental1CommaSharp", 0xe450, 22.2, 0, 1.58, 2.076, 1.392);
        add("sharp-2", "accidental2CommaSharp", 0xe451, 44.4, 0, 1.9, 2.068, 1.392);
        add("sharp-3", "accidental3CommaSharp", 0xe452, 66.7, 0, 1.828, 2.044, 1.392);
        add("sharp-5", "accidental5CommaSharp", 0xe453, 111.1, 0, 1.828, 2.04, 1.392);
        add("flat-1", "accidental1CommaFlat", 0xe454, -22.2, 0, 1.076, 1.976, 0.7);
        add("flat-2", "accidental2CommaFlat", 0xe455, -44.4, 0, 1.368, 1.944, 0.7);
        add("flat-3", "accidental3CommaFlat", 0xe456, -66.7, 0, 1.276, 1.912, 0.7);
        add("flat-4", "accidental4CommaFlat", 0xe457, -88.9, 0, 1.368, 1.968, 0.7);
        add("sori", "accidentalSori", 0xe461, 33, 0, 1.684, 1.312, 1.272);
        add("koron", "accidentalKoron", 0xe460, -67, 0, 1.2, 0.628, 1.888);
    }

    private static void add(String name, String id, int code, double cents,
                            double left, double width, double ascent, double descent) {
        var value = new Microtone(name, code, cents, left, width, ascent, descent);
        NAMES.put(name, value);
        NAMES.put(id, value);
        GLYPHS[code - 0xe270] = value;
    }

    static Microtone named(String name) { return NAMES.get(name); }

    static Microtone glyph(int code) {
        return code < 0xe270 || code >= 0xe462 ? null : GLYPHS[code - 0xe270];
    }

    static double origin(int code) {
        var sign = glyph(code);
        return sign == null ? 0 : -sign.left;
    }

    static String spelling(double alteration) {
        // A fractional change can have a nonstandard tuning. Only infer a
        // sign from an exact correspondence, never round the written pitch.
        for (Microtone sign : GLYPHS)
            if (sign != null && sign.cents / 100 == alteration) return sign.name;
        throw new IllegalArgumentException("Unsupported alteration " + alteration);
    }
}
