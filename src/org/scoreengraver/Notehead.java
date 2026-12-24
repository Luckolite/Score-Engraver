package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import org.scoreengraver.Scene.Glyph;
import org.scoreengraver.Scene.Ink;

/** SMuFL whole, half and filled glyphs and optical half-widths in staff spaces. */
public enum Notehead {
    NORMAL(0xe0a2, .85, 0xe0a3, .59, 0xe0a4, .59, 0xe0a0, 1.198),
    NONE(NORMAL),
    CROSS(0xe0a7, .75, 0xe0a8, .67, 0xe0a9, .58, 0xe0a6, 1.092),
    PLUS(0xe0ad, .57, 0xe0ae, .52, 0xe0af, .5, 0xe0ac, .946),
    CIRCLE_X(0xe0b1, .5, 0xe0b2, .5, 0xe0b3, .5, 0xe0b0, .844),
    SQUARE(0xe0b8, .63, 0xe0b8, .63, 0xe0b9, .63),
    RECTANGLE(0xe0b8, .63, 0xe0b8, .63, 0xe143, .688),
    TRIANGLE(0xe0bb, .64, 0xe0bc, .57, 0xe0be, .59, 0xe0ba, .966),
    INVERTED_TRIANGLE(0xe0c4, .64, 0xe0c5, .57, 0xe0c7, .58, 0xe0c3, .966),
    SLASH(0xe102, 1.96, 0xe103, 1.56, 0xe101, 1.062, 0xe10a, 2.322),
    SLASH_X(0xe106, 1.062),
    SLASHED(0xe0d3, .836, 0xe0d1, .584, 0xe0cf, .59, 0xe0d5, 1.192),
    BACK_SLASHED(0xe0d4, .836, 0xe0d2, .586, 0xe0d0, .59, 0xe0d6, 1.192),
    HEAVY_X_HAT(0xe0f9, .77),
    HEAVY_X(0xe0f8, .77),
    CIRCLE_SLASH(0xe0f7, .50),
    ROUND(0xe114, .50, 0xe114, .50, 0xe113, .502),
    ROUND_LARGE(0xe111, 1, 0xe111, 1, 0xe110, 1),
    MOON(0xe0ca, .63, 0xe0ca, .63, 0xe0cb, .63),
    RIGHT_TRIANGLE(0xe0c1, .678, 0xe0c1, .678, 0xe0c2, .678),
    UP_RIGHT_TRIANGLE(0xe0c8, .678, 0xe0c8, .678, 0xe0c9, .678),
    ROUND_DOWN_TRIANGLE(0xe0cc, .556, 0xe0cc, .556, 0xe0cd, .556),
    TRIANGLE_WHITE(0xe0bd, .586),
    INVERTED_TRIANGLE_WHITE(0xe0c6, .586),
    SQUARE_BREVE(0xe0a1, .832),
    WHOLE_FILLED(0xe0fa, .844),
    HALF_FILLED(0xe0fb, .59),
    DIAMOND_WHITE(0xe0dd, .564),
    DIAMOND_OPEN(0xe0fc, .576),
    DIAMOND_FILLED_HALF(0xe0e3, .578),
    CLUSTER_SQUARE(0xe120, .664, 0xe120, .664, 0xe121, .664),
    CLUSTER_ROUND(0xe122, .748, 0xe122, .748, 0xe123, .664),
    CLUSTER_SECOND(0xe125, .864, 0xe126, .62, 0xe127, .654, 0xe124, 1.214),
    CLUSTER_THIRD(0xe129, .85, 0xe12a, .632, 0xe12b, .72, 0xe128, 1.212),
    CLUSTER_TOP(0xe12f, .848, 0xe132, .60, 0xe135, .59, 0xe12c, 1.196),
    CLUSTER_MIDDLE(0xe130, .848, 0xe133, .60, 0xe136, .59, 0xe12d, 1.196),
    CLUSTER_BOTTOM(0xe131, .848, 0xe134, .598, 0xe137, .59, 0xe12e, 1.196),
    DIAMOND_CLUSTER_SECOND(0xe138, .53, 0xe138, .53, 0xe139, .534),
    DIAMOND_CLUSTER_THIRD(0xe13a, .546, 0xe13a, .546, 0xe13b, .548),
    DIAMOND_CLUSTER_TOP(0xe13c, .582, 0xe13c, .582, 0xe13f, .592),
    DIAMOND_CLUSTER_MIDDLE(0xe13d, .582, 0xe13d, .582, 0xe140, .592),
    DIAMOND_CLUSTER_BOTTOM(0xe13e, .582, 0xe13e, .582, 0xe141, .592),
    RECTANGULAR_CLUSTER_TOP(0xe145, .688, 0xe145, .688, 0xe142, .688),
    RECTANGULAR_CLUSTER_MIDDLE(0xe146, .688, 0xe146, .688, 0xe143, .688),
    RECTANGULAR_CLUSTER_BOTTOM(0xe147, .688, 0xe147, .688, 0xe144, .688),
    ORNATE_X(0xe0aa, .496),
    ORNATE_X_ELLIPSE(0xe0ab, .500),
    WITH_X(0xe0b5, .840, 0xe0b6, .588, 0xe0b7, .578, 0xe0b4, 1.194),
    WIDE_DIAMOND(0xe0de, .806, 0xe0da, .686, 0xe0dc, .680),
    CIRCLED_LARGE(0xe0ea, 1.082, 0xe0e9, .590, 0xe0e8, .588, 0xe0eb, 1.108),
    CIRCLED_X_LARGE(0xe0ec, .914),
    VERTICAL_SLASH(0xe100, .730),
    SLASH_DIAMOND(0xe104, 1),
    VERTICAL_SLASH_SMALL(0xe105, .366),
    VERTICAL_SLASH_MUTED(0xe107, .730),
    HORIZONTAL_SLASH_MUTED(0xe108, 1.060),
    WHITE_SLASH_MUTED(0xe109, 1.562),
    ROUND_DOT_LARGE(0xe112, 1.002),
    ROUND_SLASH_LARGE(0xe117, 1.002, 0xe117, 1.002, 0xe116, 1.002),
    ROUND_SLASH(0xe119, .498, 0xe119, .498, 0xe118, .498),
    ROUND_DOUBLE_SLASH(0xe11d, .500, 0xe11d, .500, 0xe11c, .500),
    SQUARE_LARGE(0xe11a, 1.002),
    SQUARE_BLACK_WHITE(0xe11b, 1.002),
    LEFT_TRIANGLE(0xe0bf, .678, 0xe0bf, .678, 0xe0c0, .678),
    CIRCLED(0xe0e6, .874, 0xe0e5, .586, 0xe0e4, .59, 0xe0e7, 1.206),
    CIRCLE_DOT(0xe115, .502),
    ARROW_UP(0xe0ee, .72, 0xe0ef, .72, 0xe0f0, .664, 0xe0ed, 1.102),
    ARROW_DOWN(0xe0f2, .72, 0xe0f3, .72, 0xe0f4, .664, 0xe0f1, 1.102),
    OLD_DIAMOND(0xe0e0, .586, 0xe0e1, .582, 0xe0e2, .58, 0xe0df, .90),
    DO(0xe1ba, .712, 0xe1ba, .712, 0xe1bb, .712),
    RE(0xe1bc, .722, 0xe1bc, .722, 0xe1bd, .722),
    MI(0xe1b8, .722, 0xe1b8, .722, 0xe1b9, .722),
    FA(0xe1b4, .72, 0xe1b4, .72, 0xe1b5, .72),
    FA_UP(0xe1b6, .72, 0xe1b6, .72, 0xe1b7, .72),
    SOL(0xe1b0, .732, 0xe1b0, .732, 0xe1b1, .728),
    LA(0xe1b2, .72, 0xe1b2, .72, 0xe1b3, .72),
    TI(0xe1be, .712, 0xe1be, .712, 0xe1bf, .712),
    KEYSTONE(0xe1c0, .586, 0xe1c0, .586, 0xe1c1, .588),
    QUARTER_MOON(0xe1c2, .518, 0xe1c2, .518, 0xe1c3, .518),
    ISOSCELES(0xe1c4, .562, 0xe1c4, .562, 0xe1c5, .562),
    MOON_LEFT(0xe1c6, .52, 0xe1c6, .52, 0xe1c7, .52),
    ARROW_LEFT(0xe1c8, .56, 0xe1c8, .56, 0xe1c9, .562),
    ROUND_LEFT(0xe1ca, .646, 0xe1ca, .646, 0xe1cb, .646),
    DIAMOND(0xe0d8, .83, 0xe0d9, .49, 0xe0db, .49, 0xe0d7, 1.152),
    NAME_DO(0xe150), NAME_RE(0xe151), NAME_MI(0xe152), NAME_FA(0xe153),
    NAME_SO(0xe154), NAME_LA(0xe155), NAME_TI(0xe156), NAME_SI(0xe157),
    NAME_A_FLAT(0xe168), NAME_A(0xe169), NAME_A_SHARP(0xe16a),
    NAME_B_FLAT(0xe16b), NAME_B(0xe16c), NAME_B_SHARP(0xe16d),
    NAME_C_FLAT(0xe16e), NAME_C(0xe16f), NAME_C_SHARP(0xe170),
    NAME_D_FLAT(0xe171), NAME_D(0xe172), NAME_D_SHARP(0xe173),
    NAME_E_FLAT(0xe174), NAME_E(0xe175), NAME_E_SHARP(0xe176),
    NAME_F_FLAT(0xe177), NAME_F(0xe178), NAME_F_SHARP(0xe179),
    NAME_G_FLAT(0xe17a), NAME_G(0xe17b), NAME_G_SHARP(0xe17c),
    NAME_H(0xe17d), NAME_H_SHARP(0xe17e),
    NAME_DI(0xeee0), NAME_RI(0xeee1), NAME_RA(0xeee2),
    NAME_ME(0xeee3), NAME_FI(0xeee4), NAME_SE(0xeee5),
    NAME_LI(0xeee6), NAME_LE(0xeee7), NAME_TE(0xeee8);

    private static final int FIRST = 0xe0a0;
    private static final double[] WIDTHS = new double[0xe1cc - FIRST + 27];
    static {
        for (Notehead shape : values())
            for (int i = 0; i < shape.codes.length; i++) WIDTHS[widthIndex(shape.codes[i])] = shape.radii[i];
    }

    private final int[] codes;
    private final double[] radii;

    // An omitted head has the same rhythmic bearings and stem axis as a normal note.
    Notehead(Notehead model) {
        codes = model.codes;
        radii = model.radii;
    }

    // Each of the three name blocks repeats in whole, half and filled order.
    Notehead(int whole) {
        this(whole, .972, whole + stride(whole), .722, whole + 2 * stride(whole), .716);
    }

    private static int stride(int whole) {
        return whole < 0xe168 ? 8 : whole < 0xeee0 ? 23 : 9;
    }

    static int backing(int code) {
        if (code >= 0xeee0 && code <= 0xeefa) return 0xe1ad + (code - 0xeee0) / 9;
        if (code < 0xe150 || code > 0xe1ac) return 0;
        return 0xe1ad + (code < 0xe168 ? (code - 0xe150) / 8 : (code - 0xe168) / 23);
    }

    Notehead(int code, double radius) {
        this(code, radius, code, radius, code, radius);
    }

    Notehead(int whole, double w, int half, double h, int filled, double f) {
        this(whole, w, half, h, filled, f, whole, w);
    }

    Notehead(int whole, double w, int half, double h, int filled, double f, int breve, double b) {
        codes = new int[]{whole, half, filled, breve};
        radii = new double[]{w, h, f, b};
    }

    int glyph(int value) {
        if (value < 0 && this == NORMAL) return 0xe933;
        return codes[value <= 0 ? 3 : value == 1 ? 0 : value == 2 ? 1 : 2];
    }

    // Native shape notes use one fa group for both stem directions.
    int glyph(int value, int direction) {
        return this == FA && direction > 0 ? FA_UP.glyph(value) : glyph(value);
    }

    // Bravura's filled head is 1.18 spaces wide. Enlarge standard heads
    // around their centres while keeping the staff, flags and rests at pitch scale.
    static double opticalScaleForGlyph(int code) {
        return switch (code) {
            case 0xe0a2 -> 1.05;
            case 0xe0a3, 0xe0a4 -> 1.08;
            default -> 1;
        };
    }

    // Stroke width in staff spaces. Keep open counters clear at cue sizes.
    static double outlineWeight(int code) {
        return switch (code) {
            case 0xe0a4 -> .036;
            case 0xe0a0, 0xe0a2, 0xe0a3 -> .024;
            default -> 0;
        };
    }

    // Retain the optical width and stem axis, but leave a sliver of white
    // between aligned thirds. Seconds already meet on a shared stem.
    static Glyph stack(List<Ink> ink, List<Integer> column, Glyph head) {
        if (opticalScaleForGlyph(head.code()) == 1 && backing(head.code()) == 0) return head;
        double center = head.x() + radius(head.code()) * head.scale();
        for (int i : column) {
            Glyph other = (Glyph) ink.get(i);
            if (Math.abs(Math.abs(head.y() - other.y()) - 1) > 1e-6) continue;
            double otherRadius = radius(other.code()) * other.scale();
            double otherCenter = other.x() + otherRadius;
            if (head.headLabel() != null || other.headLabel() != null) {
                if (Math.abs(otherCenter - center) >= otherRadius + radius(head.code()) * head.scale()) continue;
            } else if (Math.abs(otherCenter - center) > .3) continue;
            ink.set(i, stacked(other));
            head = stacked(head);
        }
        column.add(ink.size());
        return head;
    }

    private static Glyph stacked(Glyph g) {
        double height = backing(g.code()) == 0 ? .98 / (1 + outlineWeight(g.code())) : .84;
        return g.verticalScale() <= height ? g : new Glyph(g.code(), g.x(), g.y(), g.scale(), false, height, g.argb(), g.headLabel());
    }

    double opticalScale(int value) { return opticalScaleForGlyph(glyph(value)); }

    double printedRadius(int value) {
        return radius(glyph(value)) * opticalScale(value);
    }

    // Slashes and hats overhang the advance used for centering and stem attachment.
    double inkRadius(int value) {
        return switch (this) {
            case SLASHED, BACK_SLASHED -> value <= 0 ? printedRadius(value) : value == 1 ? .93 : .96;
            case HEAVY_X_HAT -> 1.07;
            case CIRCLED -> value <= 1 ? printedRadius(value) : .70;
            default -> Math.max(printedRadius(value), protrusionRadius(glyph(value)));
        };
    }

    // A few glyphs are wider than their advance because strokes surround the notehead.
    static double protrusionRadius(int code) {
        return switch (code) {
            case 0xe0ab -> .768;
            case 0xe0e8 -> .832;
            case 0xe0e9 -> .806;
            case 0xe107 -> .782;
            case 0xe116 -> 2.062;
            case 0xe117 -> 1.966;
            case 0xe118, 0xe119 -> 1.842;
            case 0xe11c, 0xe11d -> .748;
            default -> radius(code);
        };
    }

    /** Circled heads extend sideways at the pitch itself; diagonal slash overhangs do not. */
    static double tieRadius(int code) {
        return code == 0xe0e8 || code == 0xe0e9 ? protrusionRadius(code) : radius(code);
    }

    // Vertical attachment relative to the head centre, positive down the page.
    double stemBase(int sign) {
        return switch (this) {
            case TRIANGLE, TRIANGLE_WHITE, LEFT_TRIANGLE, ARROW_UP, DO -> .46;
            case INVERTED_TRIANGLE, INVERTED_TRIANGLE_WHITE, ARROW_DOWN -> -.46;
            case FA, FA_UP -> .46 * sign;
            case SOL -> -.17 * sign;
            case LA -> .44 * sign;
            case KEYSTONE -> -.44;
            case QUARTER_MOON -> sign < 0 ? .46 : 0;
            case ISOSCELES -> sign > 0 ? -.40 : 0;
            case RE -> -.06;
            case SLASH, SLASH_X -> -.94 * sign;
            case CROSS, HEAVY_X_HAT, HEAVY_X -> -.41 * sign;
            case ORNATE_X -> -.28 * sign;
            case ORNATE_X_ELLIPSE -> -.316 * sign;
            case WITH_X -> -.16 * sign;
            case CIRCLED_LARGE -> -.17 * sign;
            case VERTICAL_SLASH, VERTICAL_SLASH_MUTED -> -.66 * sign;
            case VERTICAL_SLASH_SMALL -> -.25 * sign;
            case HORIZONTAL_SLASH_MUTED, WHITE_SLASH_MUTED, SQUARE_BLACK_WHITE -> -.93 * sign;
            case UP_RIGHT_TRIANGLE -> sign > 0 ? -.43 : -.5;
            case ROUND_DOWN_TRIANGLE -> -.312;
            case TI -> -.14;
            default -> 0;
        };
    }

    private static int widthIndex(int code) {
        if (code >= 0xeee0 && code <= 0xeefa) return 0xe1cc - FIRST + code - 0xeee0;
        return code >= FIRST && code < 0xe1cc ? code - FIRST : -1;
    }

    // Registered SMuFL heads that extend beyond the ordinary half-space
    // contour. Direction is in page coordinates, negative above the staff.
    static double verticalReach(int code, int side) {
        return switch (code) {
            case 0xe0a0, 0xe0a6, 0xe0ac, 0xe0b0, 0xe0ba, 0xe0c3, 0xe0d7, 0xe0df -> .62;
            case 0xe0a1 -> side < 0 ? .792 : .760;
            case 0xe0ce -> side < 0 ? .728 : .720;
            case 0xe0cf -> side < 0 ? .668 : .660;
            case 0xe0d0 -> side < 0 ? .672 : .656;
            case 0xe0d1 -> side < 0 ? .640 : .568;
            case 0xe0d2 -> side < 0 ? .672 : .536;
            case 0xe0d3 -> side < 0 ? .592 : .628;
            case 0xe0d4 -> side < 0 ? .604 : .616;
            case 0xe0d5 -> side < 0 ? .672 : .716;
            case 0xe0d6 -> side < 0 ? .676 : .712;
            case 0xe0d8, 0xe0d9, 0xe0db, 0xe0dd -> .564;
            case 0xe0e4 -> side < 0 ? .668 : .684;
            case 0xe0e5 -> side < 0 ? .668 : .648;
            case 0xe0f5, 0xe0f6 -> .724;
            case 0xe12c -> side < 0 ? .620 : .660;
            case 0xe12e -> side < 0 ? .744 : .620;
            case 0xe132 -> side < 0 ? .5 : .604;
            case 0xe134 -> side < 0 ? .560 : .5;
            case 0xe135 -> side < 0 ? .5 : .708;
            case 0xe137 -> side < 0 ? .804 : .5;
            case 0xe142, 0xe145 -> side < 0 ? .5 : .54;
            case 0xe144, 0xe147 -> side < 0 ? .54 : .5;
            case 0xe1b0 -> .548;
            case 0xe1b1 -> .552;
            case 0xe1b8 -> side < 0 ? .544 : .556;
            case 0xe1b9 -> side < 0 ? .548 : .552;
            case 0xe0e6 -> side < 0 ? .844 : .9;
            case 0xe0e7 -> side < 0 ? .852 : .872;
            case 0xe0ab -> .676;
            case 0xe0b4 -> .616;
            case 0xe0da, 0xe0dc, 0xe0de -> .564;
            case 0xe0e8 -> side < 0 ? .824 : .828;
            case 0xe0e9 -> .808;
            case 0xe0ea -> side < 0 ? .844 : .808;
            case 0xe0eb -> side < 0 ? .864 : .828;
            case 0xe0ec -> .912;
            case 0xe0ed -> side < 0 ? 1.14 : .62;
            case 0xe0ee, 0xe0ef, 0xe0f0 -> side < 0 ? 1 : .5;
            case 0xe0f1 -> side < 0 ? .62 : 1.14;
            case 0xe0f2, 0xe0f3, 0xe0f4 -> side > 0 ? 1 : .5;
            case 0xe0f9 -> side < 0 ? 1.04 : .5;
            case 0xe100 -> side < 0 ? .996 : 1.004;
            case 0xe101, 0xe102, 0xe103, 0xe104, 0xe106, 0xe10a, 0xe110, 0xe111, 0xe112, 0xe11a, 0xe11b -> 1;
            case 0xe107 -> side < 0 ? 1.032 : 1.040;
            case 0xe108, 0xe109 -> 1.036;
            case 0xe116, 0xe117 -> 1.956;
            case 0xe118, 0xe119 -> 1.840;
            case 0xe11c, 0xe11d -> .748;
            case 0xe120, 0xe121, 0xe122, 0xe123 -> side < 0 ? 2.5 : .5;
            case 0xe124 -> side < 0 ? 1.14 : .62;
            case 0xe125, 0xe126, 0xe127, 0xe138, 0xe139 -> side < 0 ? 1 : .5;
            case 0xe128 -> side < 0 ? 1.62 : .62;
            case 0xe129, 0xe12a, 0xe12b, 0xe13a, 0xe13b -> side < 0 ? 1.5 : .5;
            case 0xe12f -> side > 0 ? .84 : .5;
            case 0xe131 -> side < 0 ? .844 : .5;
            default -> .5;
        };
    }

    static double radius(int code) {
        if (code == 0xe933) return 1.25;
        int index = widthIndex(code);
        return index < 0 ? 0 : WIDTHS[index];
    }

    static Notehead fromNote(Element note) {
        for (var node = note.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element label)) continue;
            if (label.getTagName().equals("notehead")) {
                String name = label.getTextContent().trim();
                Notehead explicit = smuflShape(label.getAttribute("smufl"));
                if (explicit != null) return explicit;
                var shape = name.equals("other") ? NORMAL : musicXml(name);
                if (shape != NORMAL) return shape;
                continue;
            }
            if (!label.getTagName().equals("notehead-text")) continue;
            var value = new StringBuilder();
            for (Element item : Xml.children(label, null)) {
                String part = item.getTextContent().strip();
                if (item.getTagName().equals("accidental-text")) {
                    part = switch (part) {
                        case "flat" -> "b";
                        case "sharp" -> "#";
                        case "natural" -> "";
                        default -> "?";
                    };
                }
                value.append(part);
            }
            return named(value.toString());
        }
        return NORMAL;
    }

    private static final java.util.Map<String, Notehead> LABELS = new java.util.HashMap<>();
    static {
        for (Notehead shape : values())
            if (shape.name().startsWith("NAME_"))
                LABELS.put(shape.name().substring(5).replace("_SHARP", "#").replace("_FLAT", "B"), shape);
        LABELS.put("SOL", NAME_SO);
    }

    private static Notehead named(String value) {
        String label = value.toUpperCase(java.util.Locale.ROOT).replace('\u266d', 'B').replace('\u266f', '#')
                .replace("\u266e", "");
        return LABELS.getOrDefault(label, NORMAL);
    }

    private static final Notehead[] FOUR = {FA, SOL, LA, FA, SOL, LA, MI};
    private static final Notehead[] AIKIN = {DO, RE, MI, FA, SOL, LA, TI};
    private static final Notehead[] FUNK = {MOON_LEFT, ISOSCELES, MI, FA, SOL, LA, ROUND_LEFT};
    private static final Notehead[] WALKER = {KEYSTONE, QUARTER_MOON, MI, FA, SOL, LA, ARROW_LEFT};
    private static final Notehead[] FIXED = {NAME_DO, NAME_RE, NAME_MI, NAME_FA, NAME_SO, NAME_LA, NAME_SI};
    // Ordered by fifths from G-flat to A-sharp. E-sharp and F-flat have no corresponding syllable.
    private static final Notehead[] MOVABLE = {NAME_SE, NAME_RA, NAME_LE, NAME_ME, NAME_TE, NAME_FA, NAME_DO,
            NAME_SO, NAME_RE, NAME_LA, NAME_MI, NAME_TI, NAME_FI, NAME_DI, NAME_SI, NAME_RI, NAME_LI};

    static Notehead scheme(Element note, int tpc, SignatureTrack track, Score.Time time, String staffScheme) {
        String scheme = Xml.text(note, "headScheme", staffScheme);
        if (scheme.equals("auto")) scheme = staffScheme;
        return switch (scheme) {
            case "name-pitch", "name-pitch-german" -> {
                int alter = Harmony.alteration(tpc);
                if (alter < -1 || alter > 1) yield NORMAL;
                char letter = "CDEFGAB".charAt(Harmony.degree(tpc));
                if (letter == 'B' && scheme.equals("name-pitch-german"))
                    yield alter < 0 ? NAME_B : alter == 0 ? NAME_H : NAME_H_SHARP;
                yield named(letter + (alter == 0 ? "" : alter < 0 ? "b" : "#"));
            }
            case "shape-4" -> FOUR[Harmony.degree(tpc - track.fifthsAt(time))];
            case "shape-7-aikin" -> AIKIN[Harmony.degree(tpc - track.fifthsAt(time))];
            case "shape-7-funk" -> FUNK[Harmony.degree(tpc - track.fifthsAt(time))];
            case "shape-7-walker" -> WALKER[Harmony.degree(tpc - track.fifthsAt(time))];
            case "solfege-fixed" -> FIXED[Harmony.degree(tpc)];
            case "solfege-movable" -> {
                int index = tpc - track.fifthsAt(time) - 8;
                yield index >= 0 && index < MOVABLE.length ? MOVABLE[index] : NORMAL;
            }
            default -> NORMAL;
        };
    }

    static Notehead musicXml(String name) {
        // MusicXML calls the upright plus a cross. MSCX reserves cross for X.
        return switch (name) {
            case "cross" -> PLUS;
            case "none" -> NONE;
            case "cluster" -> CLUSTER_THIRD;
            case "rectangle" -> RECTANGLE;
            default -> parse(name);
        };
    }

    static Notehead smuflShape(String name) {
        if (!name.startsWith("notehead") && !name.startsWith("noteShape")) return null;
        Notehead head = parse(name);
        if (head != NORMAL) return head;
        return switch (name) {
            case "noteheadBlack", "noteheadHalf", "noteheadWhole", "noteheadDoubleWhole" -> NORMAL;
            default -> null;
        };
    }

    static HeadType smuflType(String name) {
        if (smuflShape(name) == null) return HeadType.AUTO;
        if (name.startsWith("noteheadClusterDoubleWhole")) return HeadType.BREVE;
        if (name.startsWith("noteheadClusterWhole")) return HeadType.WHOLE;
        if (name.startsWith("noteheadClusterHalf")) return HeadType.HALF;
        if (name.startsWith("noteheadClusterQuarter")) return HeadType.FILLED;
        // These compound clusters encode white/black before the component.
        if (name.startsWith("noteheadDiamondCluster") || name.startsWith("noteheadRectangularCluster"))
            return name.contains("Black") ? HeadType.FILLED : HeadType.HALF;
        switch (name) {
            case "noteheadDoubleWholeWithX": return HeadType.BREVE;
            case "noteheadWholeWithX", "noteheadDiamondWhiteWide": return HeadType.WHOLE;
            case "noteheadHalfWithX", "noteheadDiamondHalfWide", "noteheadRoundWhiteSlashedLarge",
                 "noteheadRoundWhiteSlashed", "noteheadRoundWhiteDoubleSlashed": return HeadType.HALF;
            case "noteheadVoidWithX", "noteheadDiamondBlackWide", "noteheadRoundBlackSlashedLarge",
                 "noteheadRoundBlackSlashed", "noteheadRoundBlackDoubleSlashed": return HeadType.FILLED;
        }
        String variant = name.replaceFirst("(?:Old|Large|[12])$", "");
        if (variant.endsWith("DoubleWhole")) return HeadType.BREVE;
        if (variant.endsWith("Whole")) return HeadType.WHOLE;
        if (variant.endsWith("Half") || variant.endsWith("White")) return HeadType.HALF;
        if (variant.endsWith("Black") || name.equals("noteheadCircleX")
                || name.equals("noteheadSlashHorizontalEnds")) return HeadType.FILLED;
        return HeadType.AUTO;
    }

    static Notehead parse(String name) {
        return switch (name) {
            case "x", "cross" -> CROSS;
            case "crossed", "plus" -> PLUS;
            case "circle-x", "xcircle" -> CIRCLE_X;
            case "slash" -> SLASH;
            case "slashed", "slashed1" -> SLASHED;
            case "back slashed", "slashed2" -> BACK_SLASHED;
            case "noteheadSlashX" -> SLASH_X;
            case "noteheadHeavyXHat" -> HEAVY_X_HAT;
            case "noteheadTriangleUpWhite" -> TRIANGLE_WHITE;
            case "noteheadTriangleDownWhite" -> INVERTED_TRIANGLE_WHITE;
            case "noteheadDoubleWholeSquare" -> SQUARE_BREVE;
            case "noteheadWholeFilled" -> WHOLE_FILLED;
            case "noteheadHalfFilled" -> HALF_FILLED;
            case "noteheadDiamondWhite" -> DIAMOND_WHITE;
            case "noteheadDiamondOpen" -> DIAMOND_OPEN;
            case "noteheadDiamondHalfFilled" -> DIAMOND_FILLED_HALF;
            case "noteheadClusterSquareWhite", "noteheadClusterSquareBlack" -> CLUSTER_SQUARE;
            case "noteheadClusterRoundWhite", "noteheadClusterRoundBlack" -> CLUSTER_ROUND;
            case "noteheadClusterDoubleWhole2nd", "noteheadClusterWhole2nd",
                    "noteheadClusterHalf2nd", "noteheadClusterQuarter2nd" -> CLUSTER_SECOND;
            case "noteheadClusterDoubleWhole3rd", "noteheadClusterWhole3rd",
                    "noteheadClusterHalf3rd", "noteheadClusterQuarter3rd" -> CLUSTER_THIRD;
            case "noteheadClusterDoubleWholeTop", "noteheadClusterWholeTop",
                    "noteheadClusterHalfTop", "noteheadClusterQuarterTop" -> CLUSTER_TOP;
            case "noteheadClusterDoubleWholeMiddle", "noteheadClusterWholeMiddle",
                    "noteheadClusterHalfMiddle", "noteheadClusterQuarterMiddle" -> CLUSTER_MIDDLE;
            case "noteheadClusterDoubleWholeBottom", "noteheadClusterWholeBottom",
                    "noteheadClusterHalfBottom", "noteheadClusterQuarterBottom" -> CLUSTER_BOTTOM;
            case "noteheadDiamondClusterWhite2nd", "noteheadDiamondClusterBlack2nd" -> DIAMOND_CLUSTER_SECOND;
            case "noteheadDiamondClusterWhite3rd", "noteheadDiamondClusterBlack3rd" -> DIAMOND_CLUSTER_THIRD;
            case "noteheadDiamondClusterWhiteTop", "noteheadDiamondClusterBlackTop" -> DIAMOND_CLUSTER_TOP;
            case "noteheadDiamondClusterWhiteMiddle", "noteheadDiamondClusterBlackMiddle" -> DIAMOND_CLUSTER_MIDDLE;
            case "noteheadDiamondClusterWhiteBottom", "noteheadDiamondClusterBlackBottom" -> DIAMOND_CLUSTER_BOTTOM;
            case "noteheadRectangularClusterWhiteTop", "noteheadRectangularClusterBlackTop" -> RECTANGULAR_CLUSTER_TOP;
            case "noteheadRectangularClusterWhiteMiddle", "noteheadRectangularClusterBlackMiddle" -> RECTANGULAR_CLUSTER_MIDDLE;
            case "noteheadRectangularClusterWhiteBottom", "noteheadRectangularClusterBlackBottom" -> RECTANGULAR_CLUSTER_BOTTOM;
            case "noteheadHeavyX" -> HEAVY_X;
            case "noteheadCircleSlash" -> CIRCLE_SLASH;
            case "noteheadRoundBlack", "noteheadRoundWhite" -> ROUND;
            case "noteheadRoundBlackLarge", "noteheadRoundWhiteLarge" -> ROUND_LARGE;
            case "noteheadMoonBlack", "noteheadMoonWhite" -> MOON;
            case "noteheadTriangleRightBlack", "noteheadTriangleRightWhite" -> RIGHT_TRIANGLE;
            case "noteheadTriangleUpRightBlack", "noteheadTriangleUpRightWhite" -> UP_RIGHT_TRIANGLE;
            case "noteheadTriangleRoundDownBlack", "noteheadTriangleRoundDownWhite" -> ROUND_DOWN_TRIANGLE;
            case "noteheadXBlack", "noteheadXHalf", "noteheadXWhole", "noteheadXDoubleWhole" -> CROSS;
            case "noteheadPlusBlack", "noteheadPlusHalf", "noteheadPlusWhole", "noteheadPlusDoubleWhole" -> PLUS;
            case "noteheadCircleX", "noteheadCircleXHalf", "noteheadCircleXWhole", "noteheadCircleXDoubleWhole" -> CIRCLE_X;
            case "noteheadSquareBlack", "noteheadSquareWhite" -> SQUARE;
            case "noteheadTriangleUpBlack", "noteheadTriangleUpHalf", "noteheadTriangleUpWhole",
                    "noteheadTriangleUpDoubleWhole" -> TRIANGLE;
            case "noteheadTriangleDownBlack", "noteheadTriangleDownHalf", "noteheadTriangleDownWhole",
                    "noteheadTriangleDownDoubleWhole" -> INVERTED_TRIANGLE;
            case "noteheadTriangleLeftBlack", "noteheadTriangleLeftWhite" -> LEFT_TRIANGLE;
            case "noteheadDiamondBlack", "noteheadDiamondHalf", "noteheadDiamondWhole",
                    "noteheadDiamondDoubleWhole" -> DIAMOND;
            case "noteheadDiamondBlackOld", "noteheadDiamondHalfOld", "noteheadDiamondWholeOld",
                    "noteheadDiamondDoubleWholeOld" -> OLD_DIAMOND;
            case "noteheadCircledBlack", "noteheadCircledHalf", "noteheadCircledWhole",
                    "noteheadCircledDoubleWhole" -> CIRCLED;
            case "noteheadLargeArrowUpBlack", "noteheadLargeArrowUpHalf", "noteheadLargeArrowUpWhole",
                    "noteheadLargeArrowUpDoubleWhole" -> ARROW_UP;
            case "noteheadLargeArrowDownBlack", "noteheadLargeArrowDownHalf", "noteheadLargeArrowDownWhole",
                    "noteheadLargeArrowDownDoubleWhole" -> ARROW_DOWN;
            case "noteheadSlashedBlack1", "noteheadSlashedHalf1", "noteheadSlashedWhole1",
                    "noteheadSlashedDoubleWhole1" -> SLASHED;
            case "noteheadSlashedBlack2", "noteheadSlashedHalf2", "noteheadSlashedWhole2",
                    "noteheadSlashedDoubleWhole2" -> BACK_SLASHED;
            case "noteheadSlashHorizontalEnds", "noteheadSlashWhiteHalf", "noteheadSlashWhiteWhole",
                    "noteheadSlashWhiteDoubleWhole" -> SLASH;
            case "noteheadRoundWhiteWithDot" -> CIRCLE_DOT;
            case "noteheadNull" -> NONE;
            case "noteheadXOrnate" -> ORNATE_X;
            case "noteheadXOrnateEllipse" -> ORNATE_X_ELLIPSE;
            case "noteheadDoubleWholeWithX", "noteheadWholeWithX", "noteheadHalfWithX", "noteheadVoidWithX" -> WITH_X;
            case "noteheadDiamondHalfWide", "noteheadDiamondBlackWide", "noteheadDiamondWhiteWide" -> WIDE_DIAMOND;
            case "noteheadCircledBlackLarge", "noteheadCircledHalfLarge", "noteheadCircledWholeLarge",
                 "noteheadCircledDoubleWholeLarge" -> CIRCLED_LARGE;
            case "noteheadCircledXLarge" -> CIRCLED_X_LARGE;
            case "noteheadSlashVerticalEnds" -> VERTICAL_SLASH;
            case "noteheadSlashDiamondWhite" -> SLASH_DIAMOND;
            case "noteheadSlashVerticalEndsSmall" -> VERTICAL_SLASH_SMALL;
            case "noteheadSlashVerticalEndsMuted" -> VERTICAL_SLASH_MUTED;
            case "noteheadSlashHorizontalEndsMuted" -> HORIZONTAL_SLASH_MUTED;
            case "noteheadSlashWhiteMuted" -> WHITE_SLASH_MUTED;
            case "noteheadRoundWhiteWithDotLarge" -> ROUND_DOT_LARGE;
            case "noteheadRoundBlackSlashedLarge", "noteheadRoundWhiteSlashedLarge" -> ROUND_SLASH_LARGE;
            case "noteheadRoundBlackSlashed", "noteheadRoundWhiteSlashed" -> ROUND_SLASH;
            case "noteheadRoundBlackDoubleSlashed", "noteheadRoundWhiteDoubleSlashed" -> ROUND_DOUBLE_SLASH;
            case "noteheadSquareBlackLarge" -> SQUARE_LARGE;
            case "noteheadSquareBlackWhite" -> SQUARE_BLACK_WHITE;
            case "noteShapeKeystoneWhite", "noteShapeKeystoneBlack" -> KEYSTONE;
            case "noteShapeQuarterMoonWhite", "noteShapeQuarterMoonBlack" -> QUARTER_MOON;
            case "noteShapeIsoscelesTriangleWhite", "noteShapeIsoscelesTriangleBlack" -> ISOSCELES;
            case "noteShapeMoonLeftWhite", "noteShapeMoonLeftBlack" -> MOON_LEFT;
            case "noteShapeArrowheadLeftWhite", "noteShapeArrowheadLeftBlack" -> ARROW_LEFT;
            case "noteShapeTriangleRoundLeftWhite", "noteShapeTriangleRoundLeftBlack" -> ROUND_LEFT;
            case "do", "noteShapeTriangleUpWhite", "noteShapeTriangleUpBlack" -> DO;
            case "re", "noteShapeMoonWhite", "noteShapeMoonBlack" -> RE;
            case "mi", "noteShapeDiamondWhite", "noteShapeDiamondBlack" -> MI;
            case "fa", "noteShapeTriangleRightWhite", "noteShapeTriangleRightBlack" -> FA;
            case "fa up", "noteShapeTriangleLeftWhite", "noteShapeTriangleLeftBlack" -> FA_UP;
            case "so", "sol", "noteShapeRoundWhite", "noteShapeRoundBlack" -> SOL;
            case "la", "noteShapeSquareWhite", "noteShapeSquareBlack" -> LA;
            case "ti", "noteShapeTriangleRoundWhite", "noteShapeTriangleRoundBlack" -> TI;
            case "square" -> SQUARE;
            case "circled" -> CIRCLED;
            case "circle dot" -> CIRCLE_DOT;
            case "left triangle" -> LEFT_TRIANGLE;
            case "arrow up" -> ARROW_UP;
            case "arrow down" -> ARROW_DOWN;
            case "triangle", "triangle-up" -> TRIANGLE;
            case "inverted triangle", "triangle-down" -> INVERTED_TRIANGLE;
            case "diamond" -> DIAMOND;
            case "diamond-old" -> OLD_DIAMOND;
            default -> NORMAL;
        };
    }
}
