package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;

/** SMuFL dynamics with rounded Bravura ink bounds in staff spaces, relative to the baseline. */
enum DynamicGlyph {
    P("p", 0xe520, -.36, 1.47, 1.10, .57),
    M("m", 0xe521, -.08, 1.79, 1.10, .04),
    F("f", 0xe522, -.57, 1.46, 1.78, .61),
    R("r", 0xe523, -.08, 1.11, 1.10, 0),
    S("s", 0xe524, 0, .92, 1.10, .04),
    Z("z", 0xe525, -.12, .98, 1.08, .04),
    N("n", 0xe526, -.10, 1.24, 1.10, .04),
    PPPPPP("pppppp", 0xe527, -.41, 8.52, 1.10, .57),
    PPPPP("ppppp", 0xe528, -.41, 7.10, 1.10, .57),
    PPPP("pppp", 0xe529, -.41, 5.68, 1.10, .57),
    PPP("ppp", 0xe52a, -.37, 4.30, 1.10, .57),
    PP("pp", 0xe52b, -.33, 2.92, 1.10, .57),
    MP("mp", 0xe52c, -.08, 3.30, 1.10, .57),
    MF("mf", 0xe52d, -.08, 3.28, 1.73, .66),
    PF("pf", 0xe52e, -.29, 3.08, 1.78, .61),
    FF("ff", 0xe52f, -.54, 2.44, 1.78, .61),
    FFF("fff", 0xe530, -.62, 3.32, 1.78, .61),
    FFFF("ffff", 0xe531, -.62, 4.28, 1.78, .61),
    FFFFF("fffff", 0xe532, -.62, 5.24, 1.78, .61),
    FFFFFF("ffffff", 0xe533, -.62, 6.20, 1.78, .61),
    FP("fp", 0xe534, -.57, 2.48, 1.78, .61),
    FZ("fz", 0xe535, -.57, 1.99, 1.78, .61),
    SF("sf", 0xe536, 0, 2.42, 1.78, .61),
    SFP("sfp", 0xe537, 0, 3.38, 1.78, .61),
    SFPP("sfpp", 0xe538, 0, 4.80, 1.78, .61),
    SFZ("sfz", 0xe539, 0, 2.94, 1.78, .61),
    SFZP("sfzp", 0xe53a, 0, 4.31, 1.78, .61),
    SFFZ("sffz", 0xe53b, 0, 3.86, 1.78, .61),
    RF("rf", 0xe53c, -.08, 2.50, 1.78, .61),
    RFZ("rfz", 0xe53d, -.08, 2.98, 1.78, .61);

    final String text;
    final int code;
    final double left, right, ascent, descent;

    DynamicGlyph(String text, int code, double left, double right, double ascent, double descent) {
        this.text = text;
        this.code = code;
        this.left = left;
        this.right = right;
        this.ascent = ascent;
        this.descent = descent;
    }

    private static final Map<String, DynamicGlyph> SYMBOLS = new HashMap<>();
    static {
        for (DynamicGlyph glyph : values()) SYMBOLS.put(glyph.text, glyph);
    }

    static DynamicGlyph find(String text) { return SYMBOLS.get(text); }

    static void register(Map<String, InstrumentDirection.Symbol> target) {
        for (DynamicGlyph glyph : values()) {
            String suffix = switch (glyph) {
                case P -> "Piano";
                case M -> "Mezzo";
                case F -> "Forte";
                case R -> "Rinforzando";
                case S -> "Sforzando";
                case N -> "Niente";
                case FP -> "FortePiano";
                case FZ -> "Forzando";
                case SF -> "Sforzando1";
                case SFP -> "SforzandoPiano";
                case SFPP -> "SforzandoPianissimo";
                case SFZ -> "Sforzato";
                case SFZP -> "SforzatoPiano";
                case SFFZ -> "SforzatoFF";
                case RF -> "Rinforzando1";
                case RFZ -> "Rinforzando2";
                default -> glyph.name();
            };
            target.put("dynamic" + suffix, new InstrumentDirection.Symbol(glyph.code, glyph.width(),
                    glyph.ascent + glyph.descent, glyph.descent, glyph.left));
        }
    }

    private static final DynamicGlyph[] ORDER = values();

    static DynamicGlyph code(int value) {
        int index = value - P.code;
        return index >= 0 && index < ORDER.length ? ORDER[index] : null;
    }

    static String named(String name, String fallback) {
        var symbol = InstrumentDirection.find(name);
        var dynamic = symbol == null ? null : code(symbol.code());
        return dynamic == null ? fallback : dynamic.text;
    }

    double width() { return right - left; }
}
