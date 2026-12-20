package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import org.scoreengraver.Scene.Glyph;
import org.scoreengraver.Scene.Ink;

/** SMuFL whole, half and filled glyphs and optical half-widths in staff spaces. */
public enum Notehead {
    NORMAL(0xe0a2, .85, 0xe0a3, .59, 0xe0a4, .59),
    NONE(NORMAL),
    CROSS(0xe0a7, .75, 0xe0a8, .67, 0xe0a9, .58),
    PLUS(0xe0ad, .57, 0xe0ae, .52, 0xe0af, .5),
    CIRCLE_X(0xe0b1, .5, 0xe0b2, .5, 0xe0b3, .5),
    SQUARE(0xe0b8, .63, 0xe0b8, .63, 0xe0b9, .63),
    TRIANGLE(0xe0bb, .64, 0xe0bc, .57, 0xe0be, .59),
    INVERTED_TRIANGLE(0xe0c4, .64, 0xe0c5, .57, 0xe0c7, .58),
    SLASH(0xe102, 1.96, 0xe103, 1.56, 0xe101, 1.062),
    SLASH_X(0xe106, 1.062),
    SLASHED(0xe0d3, .836, 0xe0d1, .584, 0xe0cf, .59),
    BACK_SLASHED(0xe0d4, .836, 0xe0d2, .586, 0xe0d0, .59),
    HEAVY_X_HAT(0xe0f9, .77),
    ORNATE_X(0xe0aa, .496),
    LEFT_TRIANGLE(0xe0bf, .678, 0xe0bf, .678, 0xe0c0, .678),
    CIRCLED(0xe0e6, .874, 0xe0e5, .586, 0xe0e4, .59),
    CIRCLE_DOT(0xe115, .502),
    ARROW_UP(0xe0ee, .72, 0xe0ef, .72, 0xe0f0, .664),
    ARROW_DOWN(0xe0f2, .72, 0xe0f3, .72, 0xe0f4, .664),
    OLD_DIAMOND(0xe0e0, .586, 0xe0e1, .582, 0xe0e2, .58),
    DO(0xe1ba, .712, 0xe1ba, .712, 0xe1bb, .712),
    RE(0xe1bc, .722, 0xe1bc, .722, 0xe1bd, .722),
    MI(0xe1b8, .718, 0xe1b8, .718, 0xe1b9, .722),
    FA(0xe1b4, .72, 0xe1b4, .72, 0xe1b5, .72),
    FA_UP(0xe1b6, .72, 0xe1b6, .72, 0xe1b7, .72),
    SOL(0xe1b0, .728, 0xe1b0, .728, 0xe1b1, .722),
    LA(0xe1b2, .72, 0xe1b2, .72, 0xe1b3, .72),
    TI(0xe1be, .712, 0xe1be, .712, 0xe1bf, .712),
    DIAMOND(0xe0d8, .83, 0xe0d9, .49, 0xe0db, .49);

    private static final int FIRST = 0xe0a2;
    private static final double[] WIDTHS = new double[0xe1c0 - FIRST];
    static {
        for (Notehead shape : values())
            for (int i = 0; i < shape.codes.length; i++) WIDTHS[shape.codes[i] - FIRST] = shape.radii[i];
    }

    private final int[] codes;
    private final double[] radii;

    // An omitted head has the same rhythmic bearings and stem axis as a normal note.
    Notehead(Notehead model) {
        codes = model.codes;
        radii = model.radii;
    }

    Notehead(int code, double radius) {
        this(code, radius, code, radius, code, radius);
    }

    Notehead(int whole, double w, int half, double h, int filled, double f) {
        codes = new int[]{whole, half, filled};
        radii = new double[]{w, h, f};
    }

    int glyph(int value) { return codes[value == 1 ? 0 : value == 2 ? 1 : 2]; }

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

    // Retain the optical width and stem axis, but leave a sliver of white
    // between aligned thirds. Seconds already meet on a shared stem.
    static Glyph stack(List<Ink> ink, List<Integer> column, Glyph head) {
        if (opticalScaleForGlyph(head.code()) == 1) return head;
        double center = head.x() + radius(head.code()) * head.scale();
        for (int i : column) {
            Glyph other = (Glyph) ink.get(i);
            if (Math.abs(Math.abs(head.y() - other.y()) - 1) > 1e-6) continue;
            if (Math.abs(other.x() + radius(other.code()) * other.scale() - center) > .3) continue;
            ink.set(i, stacked(other));
            head = stacked(head);
        }
        column.add(ink.size());
        return head;
    }

    private static Glyph stacked(Glyph g) {
        return g.verticalScale() <= .98 ? g : new Glyph(g.code(), g.x(), g.y(), g.scale(), false, .98);
    }

    double opticalScale(int value) { return opticalScaleForGlyph(glyph(value)); }

    double printedRadius(int value) {
        return radius(glyph(value)) * opticalScale(value);
    }

    // Slashes and hats overhang the advance used for centering and stem attachment.
    double inkRadius(int value) {
        return switch (this) {
            case SLASHED, BACK_SLASHED -> value == 1 ? .93 : .96;
            case HEAVY_X_HAT -> 1.07;
            case CIRCLED -> value == 1 ? printedRadius(value) : .70;
            default -> printedRadius(value);
        };
    }

    // Vertical attachment relative to the head centre, positive down the page.
    double stemBase(int sign) {
        return switch (this) {
            case TRIANGLE, LEFT_TRIANGLE, ARROW_UP, DO -> .46;
            case INVERTED_TRIANGLE, ARROW_DOWN -> -.46;
            case FA, FA_UP -> .46 * sign;
            case SOL -> -.15 * sign;
            case RE -> -.06;
            case SLASH, SLASH_X -> -.94 * sign;
            case CROSS, HEAVY_X_HAT -> -.41 * sign;
            case ORNATE_X -> -.28 * sign;
            case TI -> -.14;
            default -> 0;
        };
    }

    static double radius(int code) {
        return code >= FIRST && code - FIRST < WIDTHS.length ? WIDTHS[code - FIRST] : 0;
    }

    static Notehead fromNote(Element note) {
        var heads = Xml.children(note, "notehead");
        if (heads.isEmpty()) return NORMAL;
        var head = heads.get(0);
        String name = head.getTextContent().trim();
        return name.equals("other") ? parse(head.getAttribute("smufl")) : musicXml(name);
    }

    static Notehead musicXml(String name) {
        // MusicXML calls the upright plus a cross. MSCX reserves cross for X.
        return switch (name) {
            case "cross" -> PLUS;
            case "none" -> NONE;
            default -> parse(name);
        };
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
            case "noteheadXOrnate" -> ORNATE_X;
            case "do" -> DO;
            case "re" -> RE;
            case "mi" -> MI;
            case "fa" -> FA;
            case "fa up" -> FA_UP;
            case "so", "sol" -> SOL;
            case "la" -> LA;
            case "ti" -> TI;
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
