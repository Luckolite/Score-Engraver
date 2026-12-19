package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** A written pitch sign. Automatic signs can be recomputed when notes change staves. */
public record Accidental(String name, Display display) {
    public enum Display { AUTO, PLAIN, ROUND, SQUARE, HIDDEN }
    static final Accidental NONE = new Accidental("", Display.AUTO);
    private static final Accidental HIDDEN = new Accidental("", Display.HIDDEN);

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

    static Accidental nativeNote(Element note) {
        for (var item : children(note, "Accidental")) {
            if ("0".equals(text(item, "visible"))) return HIDDEN;
            String name = switch (text(item, "subtype")) {
                case "accidentalSharp", "sharp" -> "sharp";
                case "accidentalFlat", "flat" -> "flat";
                case "accidentalNatural", "natural" -> "natural";
                case "accidentalDoubleSharp", "double sharp" -> "double-sharp";
                case "accidentalDoubleFlat", "double flat" -> "flat-flat";
                default -> "";
            };
            Display display = switch (text(item, "bracket")) {
                case "1", "parenthesis" -> Display.ROUND;
                case "2", "bracket" -> Display.SQUARE;
                default -> switch (text(item, "role")) {
                    case "1", "user" -> Display.PLAIN;
                    default -> Display.AUTO;
                };
            };
            return new Accidental(name, display);
        }
        return NONE;
    }

    private int code() {
        return switch (name) {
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

    private double advance() {
        return switch (code()) {
            case 0xe260 -> .91;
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

    double extra() { return Math.max(0, advance() + 2 * enclosure() - 1); }

    void draw(List<Scene.Ink> ink, double x, double y, double size) {
        int code = code();
        if (code == 0 || display == Display.HIDDEN) return;
        double inset = enclosure();
        int left = display == Display.ROUND ? 0xe26a : 0xe26c;
        if (inset > 0) ink.add(new Scene.Glyph(left, x, y, size, true));
        ink.add(new Scene.Glyph(code, x + inset * size, y, size, true));
        if (inset > 0) ink.add(new Scene.Glyph(left + 1, x + (inset + advance() + .12) * size, y, size, true));
    }
}
