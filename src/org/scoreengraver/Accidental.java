package org.scoreengraver;

import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** A written pitch sign. Automatic signs can be recomputed when notes change staves. */
public record Accidental(String name, Display display, double centOffset) {
    public Accidental(String name, Display display) {
        this(name, display, 0);
    }

    public enum Display { AUTO, PLAIN, ROUND, SQUARE, HIDDEN }
    static final Accidental NONE = new Accidental("", Display.AUTO);

    static Accidental explicit(String name) {
        return name.isEmpty() ? NONE : new Accidental(name, Display.PLAIN);
    }

    static Accidental musicXml(Element note) {
        for (var item : children(note, "accidental")) {
            String name = item.getTextContent().strip();
            String round = item.getAttribute("parentheses"), square = item.getAttribute("bracket");
            if ("yes".equals(square)) return new Accidental(name, Display.SQUARE);
            if ("yes".equals(round)) return new Accidental(name, Display.ROUND);
            if (square.isEmpty() && "yes".equals(item.getAttribute("editorial")))
                return new Accidental(name, Display.SQUARE);
            if (round.isEmpty() && "yes".equals(item.getAttribute("cautionary")))
                return new Accidental(name, Display.ROUND);
            return explicit(name);
        }
        return NONE;
    }

    // Native microtonal signs adjust the pitch independently of the TPC
    // spelling used to track ordinary accidentals within a measure.
    private static final Map<String, Accidental> MICROTONES = Map.of(
            "accidentalQuarterToneFlatStein", new Accidental("quarter-flat", Display.PLAIN, -50),
            "accidentalThreeQuarterTonesFlatZimmermann", new Accidental("three-quarters-flat", Display.PLAIN, -150),
            "accidentalQuarterToneSharpStein", new Accidental("quarter-sharp", Display.PLAIN, 50),
            "accidentalThreeQuarterTonesSharpStein", new Accidental("three-quarters-sharp", Display.PLAIN, 150));

    static int nativeAlteration(String subtype) {
        var micro = MICROTONES.get(subtype);
        if (micro != null) return (int) (micro.centOffset / 50);
        return switch (subtype) {
            case "accidentalFlat", "flat" -> -2;
            case "accidentalSharp", "sharp" -> 2;
            case "accidentalDoubleFlat", "double flat" -> -4;
            case "accidentalDoubleSharp", "double sharp" -> 4;
            case "accidentalNatural", "natural" -> 0;
            default -> Integer.MIN_VALUE;
        };
    }

    static Accidental nativeNote(Element note) {
        for (var item : children(note, "Accidental")) {
            String subtype = text(item, "subtype");
            var micro = MICROTONES.get(subtype);
            int pitch = nativeAlteration(subtype);
            String name = pitch == Integer.MIN_VALUE ? "" : Accidentals.sign(pitch);
            Display display = switch (text(item, "bracket")) {
                case "1", "parenthesis" -> Display.ROUND;
                case "2", "bracket" -> Display.SQUARE;
                default -> switch (text(item, "role")) {
                    case "1", "user" -> Display.PLAIN;
                    default -> Display.AUTO;
                };
            };
            if ("0".equals(text(item, "visible"))) display = Display.HIDDEN;
            if (micro == null) return new Accidental(name, display);
            if (display == Display.AUTO) display = micro.display;
            return new Accidental(name, display, decimal(note, "centOffset", micro.centOffset));
        }
        return NONE;
    }

    int code() {
        return switch (name) {
            case "quarter-flat" -> 0xe280;
            case "three-quarters-flat" -> 0xe281;
            case "quarter-sharp" -> 0xe282;
            case "three-quarters-sharp" -> 0xe283;
            case "flat" -> 0xe260;
            case "natural" -> 0xe261;
            case "sharp" -> 0xe262;
            case "double-sharp" -> 0xe263;
            case "sharp-sharp" -> 0xe269;
            case "flat-flat", "double-flat" -> 0xe264;
            case "triple-sharp" -> 0xe265;
            case "triple-flat" -> 0xe266;
            case "natural-flat" -> 0xe267;
            case "natural-sharp" -> 0xe268;
            default -> 0;
        };
    }

    static double advance(int code) {
        return switch (code) {
            case 0xe260, 0xe280 -> .91;
            case 0xe281 -> 1.87;
            case 0xe282 -> .72;
            case 0xe283 -> 1.27;
            case 0xe261 -> .68;
            case 0xe264 -> 1.66;
            case 0xe265 -> 2.06;
            case 0xe266 -> 2.4;
            case 0xe267 -> 1.84;
            case 0xe268 -> 1.93;
            case 0xe269 -> 2.08;
            default -> 1;
        };
    }

    private double enclosure() {
        return switch (display) {
            case ROUND -> .69;
            case SQUARE -> .44;
            default -> 0;
        };
    }

    double width() { return advance(code()) + 2 * enclosure(); }

    void draw(List<Scene.Ink> ink, double x, double y, double size) {
        int code = code();
        if (code == 0 || display == Display.HIDDEN) return;
        double inset = enclosure();
        int left = display == Display.ROUND ? 0xe26a : 0xe26c;
        if (inset > 0) ink.add(new Scene.Glyph(left, x, y, size, true));
        ink.add(new Scene.Glyph(code, x + inset * size, y, size, true));
        if (inset > 0) ink.add(new Scene.Glyph(left + 1, x + (inset + advance(code) + .12) * size, y, size, true));
    }
}
