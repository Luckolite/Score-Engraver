package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;

/** Optional pitch signs, with ink bounds in staff spaces. Explicit source alterations take precedence. */
record Microtone(String name, int code, double cents, double left, double width, double ascent, double descent) {
    private static final Map<String, Microtone> NAMES = new HashMap<>();
    private static final int FIRST_GLYPH = 0xe270, LAST_GLYPH = 0xed5a;
    private static final Microtone[] GLYPHS = new Microtone[LAST_GLYPH - FIRST_GLYPH + 1];
    private static final Microtone[] SPELLINGS = new Microtone[0xe462 - FIRST_GLYPH];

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

        // Explicit SMuFL alternatives retain the requested sign and leave automatic spellings unchanged.
        alternate("accidentalNarrowReversedFlat", 0xe284, -50, 0, 0.656, 1.684, 0.776);
        alternate("accidentalNarrowReversedFlatAndFlat", 0xe285, -150, 0, 1.656, 1.684, 0.776);
        alternate("accidentalWyschnegradsky1TwelfthsSharp", 0xe420, 200.0 * 1 / 12, 0, 0.652, 1.404, 1.452);
        alternate("accidentalWyschnegradsky2TwelfthsSharp", 0xe421, 200.0 * 2 / 12, 0, 0.652, 1.404, 1.452);
        alternate("accidentalWyschnegradsky3TwelfthsSharp", 0xe422, 200.0 * 3 / 12, 0, 0.652, 1.228, 1.388);
        alternate("accidentalWyschnegradsky4TwelfthsSharp", 0xe423, 200.0 * 4 / 12, 0, 0.904, 1.464, 1.388);
        alternate("accidentalWyschnegradsky5TwelfthsSharp", 0xe424, 200.0 * 5 / 12, 0, 0.9, 2.044, 1.388);
        alternate("accidentalWyschnegradsky6TwelfthsSharp", 0xe425, 200.0 * 6 / 12, 0, 0.996, 1.4, 1.392);
        alternate("accidentalWyschnegradsky7TwelfthsSharp", 0xe426, 200.0 * 7 / 12, 0, 1.324, 2.008, 1.392);
        alternate("accidentalWyschnegradsky8TwelfthsSharp", 0xe427, 200.0 * 8 / 12, 0, 1.324, 2.588, 1.392);
        alternate("accidentalWyschnegradsky9TwelfthsSharp", 0xe428, 200.0 * 9 / 12, 0, 1.256, 1.476, 1.388);
        alternate("accidentalWyschnegradsky10TwelfthsSharp", 0xe429, 200.0 * 10 / 12, 0, 1.576, 1.988, 1.388);
        alternate("accidentalWyschnegradsky11TwelfthsSharp", 0xe42a, 200.0 * 11 / 12, 0, 1.576, 2.572, 1.388);
        alternate("accidentalWyschnegradsky1TwelfthsFlat", 0xe42b, -200.0 * 1 / 12, 0, 0.852, 1.832, 1.264);
        alternate("accidentalWyschnegradsky2TwelfthsFlat", 0xe42c, -200.0 * 2 / 12, 0, 0.852, 1.832, 1.264);
        alternate("accidentalWyschnegradsky3TwelfthsFlat", 0xe42d, -200.0 * 3 / 12, 0, 0.852, 1.592, 1.264);
        alternate("accidentalWyschnegradsky4TwelfthsFlat", 0xe42e, -200.0 * 4 / 12, 0, 0.904, 1.972, 0.7);
        alternate("accidentalWyschnegradsky5TwelfthsFlat", 0xe42f, -200.0 * 5 / 12, 0, 0.904, 1.972, 0.7);
        alternate("accidentalWyschnegradsky6TwelfthsFlat", 0xe430, -200.0 * 6 / 12, 0, 0.904, 1.756, 0.7);
        alternate("accidentalWyschnegradsky7TwelfthsFlat", 0xe431, -200.0 * 7 / 12, 0, 1.664, 1.908, 1.188);
        alternate("accidentalWyschnegradsky8TwelfthsFlat", 0xe432, -200.0 * 8 / 12, 0, 1.664, 1.908, 1.188);
        alternate("accidentalWyschnegradsky9TwelfthsFlat", 0xe433, -200.0 * 9 / 12, 0, 1.664, 1.756, 1.188);
        alternate("accidentalWyschnegradsky10TwelfthsFlat", 0xe434, -200.0 * 10 / 12, 0, 1.656, 1.972, 0.7);
        alternate("accidentalWyschnegradsky11TwelfthsFlat", 0xe435, -200.0 * 11 / 12, 0, 1.656, 1.972, 0.7);
        alternate("accidentalQuarterToneSharpBusotti", 0xe472, 50, 0, 0.668, 1.22, 1.388);
        alternate("accidentalThreeQuarterTonesSharpBusotti", 0xe474, 150, 0, 1.472, 1.66, 1.396);
        alternate("accidentalQuarterToneSharpWiggle", 0xe475, 50, 0.004, 2.196, 1.4, 1.392);
        alternate("accidentalQuarterToneFlatPenderecki", 0xe478, -50, 0.008, 0.9, 1.748, 0.696);
        alternate("accidentalQuarterToneSharp4", 0xe47e, 50, 0, 1.576, 2.416, 1.404);
        alternate("accidentalQuarterToneFlat4", 0xe47f, -50, 0, 1.672, 2.5, 0.704);
        alternate("accidentalQuarterToneFlatFilledReversed", 0xe480, -50, 0.008, 0.9, 1.748, 0.696);
        alternate("accidentalThreeQuarterTonesFlatGrisey", 0xe486, -150, 0, 0.9, 1.748, 0.696);
        alternate("accidentalThreeQuarterTonesFlatTartini", 0xe487, -150, 0, 1.376, 1.756, 0.7);
        alternate("accidentalQuarterToneFlatVanBlankenburg", 0xe488, -50, 0, 0.94, 1.76, 0.696);
        alternate("accidentalThreeQuarterTonesFlatCouper", 0xe489, -150, 0, 1.64, 1.764, 0.712);
        alternate("accidentalOneQuarterToneSharpFerneyhough", 0xe48e, 50, 0, 0.796, 2.164, 0.512);
        alternate("accidentalOneQuarterToneFlatFerneyhough", 0xe48f, -50, 0, 0.872, 0.492, 2.148);
        alternate("accidentalOneQuarterToneSharpStockhausen", 0xed58, 50, 0, 0.668, 0.864, 0.864);
        alternate("accidentalOneQuarterToneFlatStockhausen", 0xed59, -50, -0.004, 1.148, 1.756, 0.7);
        alternate("accidentalThreeQuarterTonesSharpStockhausen", 0xed5a, 150, 0, 0.996, 1.868, 1.868);
    }

    private static void add(String name, String id, int code, double cents,
                            double left, double width, double ascent, double descent) {
        var value = new Microtone(name, code, cents, left, width, ascent, descent);
        NAMES.put(name, value);
        NAMES.put(id, value);
        GLYPHS[code - FIRST_GLYPH] = value;
        SPELLINGS[code - FIRST_GLYPH] = value;
    }

    private static void alternate(String id, int code, double cents,
                                  double left, double width, double ascent, double descent) {
        var value = new Microtone(id, code, cents, left, width, ascent, descent);
        NAMES.put(id, value);
        GLYPHS[code - FIRST_GLYPH] = value;
    }

    static Microtone named(String name) { return NAMES.get(name); }

    static Microtone glyph(int code) {
        return code < FIRST_GLYPH || code > LAST_GLYPH ? null : GLYPHS[code - FIRST_GLYPH];
    }

    static double origin(int code) {
        var sign = glyph(code);
        return sign == null ? 0 : -sign.left;
    }

    static String spelling(double alteration) {
        // A fractional change can have a nonstandard tuning. Only infer a
        // sign from an exact correspondence, never round the written pitch.
        for (Microtone sign : SPELLINGS)
            if (sign != null && sign.cents / 100 == alteration) return sign.name;
        throw new IllegalArgumentException("Unsupported alteration " + alteration);
    }
}
