package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

/** SMuFL dynamics with rounded Bravura ink bounds in staff spaces, relative to the baseline. */
enum DynamicGlyph {
    P("p", 0xe520, -.36, 1.47, 1.10, .57, 1.649, new EdgeProfile(0.23, 1.00, 0.01, 1.00, 0.00, 1.00, 0.00, 0.69, 0.00, 0.63)),
    M("m", 0xe521, -.08, 1.79, 1.10, .04, 1.525, new EdgeProfile(0.01, 0.97, 0.00, 0.97, 0.00, 0.97, 0.00, 1.00, 0.00, 1.00)),
    F("f", 0xe522, -.57, 1.46, 1.78, .61, 1.886, new EdgeProfile(0.79, 1.00, 0.30, 1.00, 0.07, 0.88, 0.00, 0.52, 0.00, 0.36)),
    R("r", 0xe523, -.08, 1.11, 1.10, 0, 0.969, new EdgeProfile(0.09, 1.00, 0.00, 1.00, 0.00, 0.78, 0.00, 0.39, 0.00, 0.40)),
    S("s", 0xe524, 0, .92, 1.10, .04, 0.833, new EdgeProfile(0.60, 0.98, 0.03, 1.00, 0.00, 1.00, 0.00, 0.98, 0.01, 0.87)),
    Z("z", 0xe525, -.12, .98, 1.08, .04, 1.125, new EdgeProfile(0.28, 0.97, 0.00, 0.97, 0.01, 1.00, 0.03, 1.00, 0.00, 0.90)),
    N("n", 0xe526, -.10, 1.24, 1.10, .04, 1.069, new EdgeProfile(0.07, 0.97, 0.00, 0.97, 0.00, 1.00, 0.00, 1.00, 0.00, 0.95)),
    PPPPPP("pppppp", 0xe527, -.41, 8.52, 1.10, .57, 8.136, new EdgeProfile(0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00)),
    PPPPP("ppppp", 0xe528, -.41, 7.10, 1.10, .57, 6.838, new EdgeProfile(0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00)),
    PPPP("pppp", 0xe529, -.41, 5.68, 1.10, .57, 5.541, new EdgeProfile(0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00)),
    PPP("ppp", 0xe52a, -.37, 4.30, 1.10, .57, 4.244, new EdgeProfile(0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 0.69)),
    PP("pp", 0xe52b, -.33, 2.92, 1.10, .57, 2.947, new EdgeProfile(0.03, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 0.69)),
    MP("mp", 0xe52c, -.08, 3.30, 1.10, .57, 2.815, new EdgeProfile(0.00, 0.66, 0.00, 0.69, 0.00, 1.00, 0.00, 1.00, 0.00, 0.69)),
    MF("mf", 0xe52d, -.08, 3.28, 1.73, .66, 2.863, new EdgeProfile(0.26, 0.73, 0.26, 0.93, 0.26, 1.00, 0.03, 0.94, 0.00, 0.36)),
    PF("pf", 0xe52e, -.29, 3.08, 1.78, .61, 3.167, new EdgeProfile(0.30, 0.99, 0.28, 0.99, 0.28, 1.00, 0.03, 0.95, 0.00, 0.36)),
    FF("ff", 0xe52f, -.54, 2.44, 1.78, .61, 2.903, new EdgeProfile(0.30, 1.00, 0.08, 1.00, 0.00, 1.00, 0.00, 0.87, 0.00, 0.36)),
    FFF("fff", 0xe530, -.62, 3.32, 1.78, .61, 3.904, new EdgeProfile(0.30, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 0.51)),
    FFFF("ffff", 0xe531, -.62, 4.28, 1.78, .61, 4.905, new EdgeProfile(0.21, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 0.72)),
    FFFFF("fffff", 0xe532, -.62, 5.24, 1.78, .61, 5.906, new EdgeProfile(0.08, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 0.87)),
    FFFFFF("ffffff", 0xe533, -.62, 6.20, 1.78, .61, 6.907, new EdgeProfile(0.02, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 1.00, 0.00, 0.95)),
    FP("fp", 0xe534, -.57, 2.48, 1.78, .61, 2.875, new EdgeProfile(0.30, 1.00, 0.07, 0.97, 0.00, 0.99, 0.00, 0.99, 0.28, 0.76)),
    FZ("fz", 0xe535, -.57, 1.99, 1.78, .61, 2.402, new EdgeProfile(0.79, 1.00, 0.19, 0.99, 0.00, 0.75, 0.00, 0.77, 0.29, 0.77)),
    SF("sf", 0xe536, 0, 2.42, 1.78, .61, 2.27, new EdgeProfile(0.29, 0.98, 0.28, 1.00, 0.16, 0.98, 0.00, 0.70, 0.00, 0.36)),
    SFP("sfp", 0xe537, 0, 3.38, 1.78, .61, 3.259, new EdgeProfile(0.28, 1.00, 0.23, 1.00, 0.00, 0.99, 0.00, 0.99, 0.28, 0.77)),
    SFPP("sfpp", 0xe538, 0, 4.80, 1.78, .61, 4.556, new EdgeProfile(0.28, 1.00, 0.00, 0.99, 0.00, 0.99, 0.28, 0.99, 0.28, 0.98)),
    SFZ("sfz", 0xe539, 0, 2.94, 1.78, .61, 2.795, new EdgeProfile(0.28, 1.00, 0.28, 1.00, 0.02, 0.89, 0.00, 0.76, 0.05, 0.77)),
    SFZP("sfzp", 0xe53a, 0, 4.31, 1.78, .61, 3.492, new EdgeProfile(0.28, 0.81, 0.03, 1.00, 0.00, 0.81, 0.28, 1.00, 0.28, 0.81)),
    SFFZ("sffz", 0xe53b, 0, 3.86, 1.78, .61, 3.803, new EdgeProfile(0.28, 1.00, 0.10, 1.00, 0.00, 1.00, 0.00, 0.78, 0.00, 0.77)),
    RF("rf", 0xe53c, -.08, 2.50, 1.78, .61, 2.394, new EdgeProfile(0.28, 0.75, 0.28, 1.00, 0.29, 1.00, 0.01, 0.80, 0.00, 0.36)),
    RFZ("rfz", 0xe53d, -.08, 2.98, 1.78, .61, 2.915, new EdgeProfile(0.28, 0.96, 0.28, 1.00, 0.05, 0.95, 0.00, 0.76, 0.01, 0.77));

    final String text;
    final int code;
    final double left, right, ascent, descent;
    private final double lelandWidth;
    private final EdgeProfile edges;

    DynamicGlyph(String text, int code, double left, double right, double ascent, double descent, double lelandWidth, EdgeProfile edges) {
        this.text = text;
        this.code = code;
        this.left = left;
        this.right = right;
        this.ascent = ascent;
        this.descent = descent;
        this.lelandWidth = lelandWidth;
        this.edges = edges;
    }

    private static final Map<String, DynamicGlyph> SYMBOLS = new HashMap<>();
    static {
        for (DynamicGlyph glyph : values()) SYMBOLS.put(glyph.text, glyph);
    }

    static DynamicGlyph find(String text) { return SYMBOLS.get(text); }

    static void register(Map<String, InstrumentDirection.Symbol> target) {
        // Inline hairpins and separators in custom dynamics, not time-spanning wedges.
        target.put("dynamicCrescendoHairpin", new InstrumentDirection.Symbol(0xe53e, 2.93, 1.05, -.37, .02));
        target.put("dynamicDiminuendoHairpin", new InstrumentDirection.Symbol(0xe53f, 2.93, 1.05, -.37, .02));
        target.put("dynamicMessaDiVoce", new InstrumentDirection.Symbol(0xe540, 6.21, 1.05, -.37, .02));
        target.put("dynamicNienteForHairpin", new InstrumentDirection.Symbol(0xe541, .54, .54, .27));
        target.put("dynamicHairpinParenthesisLeft", new InstrumentDirection.Symbol(0xe542, .44, 2, 1));
        target.put("dynamicHairpinParenthesisRight", new InstrumentDirection.Symbol(0xe543, .44, 2, 1));
        target.put("dynamicHairpinBracketLeft", new InstrumentDirection.Symbol(0xe544, .31, 2, 1));
        target.put("dynamicHairpinBracketRight", new InstrumentDirection.Symbol(0xe545, .31, 2, 1));
        target.put("dynamicCombinedSeparatorColon", new InstrumentDirection.Symbol(0xe546, .45, .84, -.08, .12));
        target.put("dynamicCombinedSeparatorHyphen", new InstrumentDirection.Symbol(0xe547, .88, .15, -.43, .12));
        target.put("dynamicCombinedSeparatorSpace", new InstrumentDirection.Symbol(0xe548, .7, 0));
        target.put("dynamicCombinedSeparatorSlash", new InstrumentDirection.Symbol(0xe549, 1.2, 2.74, .6, -.15));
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
        if (symbol == null) return fallback;
        if (symbol.code() >= 0xe53e && symbol.code() <= 0xe549) return Character.toString(symbol.code());
        var dynamic = code(symbol.code());
        return dynamic == null ? fallback : dynamic.text;
    }

    // Pairs of normalized top and bottom outline limits, conservatively
    // rounded for each fifth of the Bravura glyph's visible width.
    private record EdgeProfile(double... edges) {}
    record Band(double left, double right, double top, double bottom) {}

    List<Band> bands(double x, double y, Score.TextStyle style) {
        double scale = scale(style);
        double width = width(style) * scale, top = y - ascent * scale, height = (ascent + descent) * scale;
        double[] contour = edges.edges();
        int count = contour.length / 2;
        var bands = new ArrayList<Band>(count);
        for (int i = 0; i < count; i++) {
            double left = x + width * i / count, right = x + width * (i + 1) / count;
            bands.add(new Band(left, right, top + contour[2 * i] * height, top + contour[2 * i + 1] * height));
        }
        return List.copyOf(bands);
    }

    double width() { return right - left; }

    // Preserve the supplied music glyph's vertical size while matching the
    // native score's measured dynamic advance for its music font.
    double horizontalScale(Score.TextStyle style) { return horizontalScale(style.musicFont()); }
    private double horizontalScale(String font) { return "Leland".equalsIgnoreCase(font) ? lelandWidth / width() : 1; }
    double left(Score.TextStyle style) { return left * horizontalScale(style); }
    double width(Score.TextStyle style) { return width() * horizontalScale(style); }

    static final double GAP = .08;
    record Metrics(double width, double ascent, double descent, double inset, boolean compound) {
        TextFrame frame(Enclosure enclosure) {
            return TextFrame.fit(enclosure, width, ascent + descent, (ascent - descent) / 2, 0, List.of());
        }
    }

    private static final double STANDARD_SIZE = Score.TextStyle.standard(Score.Mark.DYNAMIC).size();

    static double scale(Score.TextStyle style) {
        return style.size() / STANDARD_SIZE;
    }

    static Metrics measure(String value, Score.TextStyle style) {
        var metrics = measure(value, style.musicFont());
        double scale = scale(style);
        return new Metrics(metrics.width * scale, metrics.ascent * scale, metrics.descent * scale,
                metrics.inset * scale, metrics.compound);
    }

    static Metrics measure(String value) {
        return measure(value, "");
    }

    private static Metrics measure(String value, String musicFont) {
        var glyph = DynamicGlyph.find(value);
        boolean compound = glyph == null && value.length() > 1 && DynamicGlyph.code(value.charAt(0)) != null
                && value.chars().allMatch(c -> DynamicGlyph.code(c) != null);
        double width, ascent, descent, inset;
        if (compound) {
            width = ascent = descent = inset = 0;
            for (int i = 0; i < value.length(); i++) {
                var part = DynamicGlyph.code(value.charAt(i));
                width += part.width() * part.horizontalScale(musicFont) + (i == 0 ? 0 : GAP);
                ascent = Math.max(ascent, part.ascent);
                descent = Math.max(descent, part.descent);
            }
        } else if (glyph != null) {
            width = glyph.width() * glyph.horizontalScale(musicFont);
            ascent = glyph.ascent;
            descent = glyph.descent;
            inset = -glyph.left * glyph.horizontalScale(musicFont);
        } else {
            var first = value.isEmpty() ? null : InstrumentDirection.glyph(value.charAt(0));
            inset = first == null ? 0 : Math.max(0, -first.left()) * Metronome.SIZE / 4;
            width = TextMetrics.ems(value) * 2.2 + InstrumentDirection.extraWidth(value, 2.2) + inset;
            ascent = Math.max(1.65, Metronome.ascent(value));
            descent = Math.max(.65, InstrumentDirection.descent(value));
        }
        return new Metrics(width, ascent, descent, inset, compound);
    }
}
