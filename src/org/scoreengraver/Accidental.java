package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;
import org.scoreengraver.Score.Offset;

/** A written pitch sign. Automatic signs can be recomputed when notes change staves. */
public record Accidental(String name, Display display, double centOffset, double magnification, Offset offset) {
    public Accidental(String name, Display display, double centOffset, double magnification) {
        this(name, display, centOffset, magnification, Offset.ZERO);
    }

    public Accidental(String name, Display display, double centOffset) {
        this(name, display, centOffset, 1);
    }

    public Accidental(String name, Display display) {
        this(name, display, 0);
    }

    public Accidental {
        if (!(magnification > 0 && magnification <= 4) || !Double.isFinite(centOffset) || offset == null)
            throw new IllegalArgumentException("Invalid accidental size or alteration");
    }

    public enum Display { AUTO, PLAIN, ROUND, SQUARE, HIDDEN }
    static final Accidental NONE = new Accidental("", Display.AUTO);

    static Accidental explicit(String name) {
        return name.isEmpty() ? NONE : new Accidental(name, Display.PLAIN);
    }

    static Accidental musicXml(Element note, NoteSize.Appearance appearance) {
        for (var item : children(note, "accidental")) {
            String name = xmlName(item);
            double scale = appearance.accidentalMagnification(item.getAttribute("size"));
            scale = Math.min(4, scale * MarkAppearance.fontScale(item, scale));
            return name.isEmpty() ? NONE : new Accidental(name, xmlDisplay(item), 0, scale, NoteOffsets.relative(item));
        }
        return NONE;
    }

    static Display xmlDisplay(Element item) {
        String round = item.getAttribute("parentheses"), square = item.getAttribute("bracket");
        if ("yes".equals(square)) return Display.SQUARE;
        if ("yes".equals(round)) return Display.ROUND;
        if (square.isEmpty() && "yes".equals(item.getAttribute("editorial"))) return Display.SQUARE;
        if (round.isEmpty() && "yes".equals(item.getAttribute("cautionary"))) return Display.ROUND;
        return Display.PLAIN;
    }

    /** Resolve an exact engraving glyph without deriving the performed pitch. */
    static String xmlName(Element item) {
        String glyph = item.getAttribute("smufl");
        if (glyph.isBlank()) return item.getTextContent().strip();
        var micro = Microtone.named(glyph);
        if (micro != null) return micro.name();
        String standard = standardName(glyph);
        return standard.isEmpty() ? item.getTextContent().strip() : standard;
    }

    private static String standardName(String glyph) {
        return switch (glyph) {
            case "accidentalFlat", "flat" -> "flat";
            case "accidentalNatural", "natural" -> "natural";
            case "accidentalSharp", "sharp" -> "sharp";
            case "accidentalDoubleSharp", "double sharp" -> "double-sharp";
            case "accidentalSharpSharp" -> "sharp-sharp";
            case "accidentalDoubleFlat", "double flat" -> "flat-flat";
            case "accidentalNaturalFlat" -> "natural-flat";
            case "accidentalNaturalSharp" -> "natural-sharp";
            case "accidentalTripleSharp" -> "triple-sharp";
            case "accidentalTripleFlat" -> "triple-flat";
            default -> "";
        };
    }

    static String nativeName(String subtype) {
        var micro = Microtone.named(subtype);
        return micro == null ? standardName(subtype) : micro.name();
    }

    // Native microtonal signs adjust the pitch independently of the TPC
    // spelling used to track ordinary accidentals within a measure.
    static int nativeAlteration(String subtype) {
        return switch (standardName(subtype)) {
            case "triple-flat" -> -6;
            case "flat-flat" -> -4;
            case "flat", "natural-flat" -> -2;
            case "natural" -> 0;
            case "sharp", "natural-sharp" -> 2;
            case "double-sharp", "sharp-sharp" -> 4;
            case "triple-sharp" -> 6;
            default -> Integer.MIN_VALUE;
        };
    }

    static Accidental nativeNote(Element note, double cueScale) {
        for (var item : children(note, "Accidental")) {
            String subtype = text(item, "subtype");
            var micro = Microtone.named(subtype);
            int pitch = nativeAlteration(subtype);
            String name = standardName(subtype);
            Display display = switch (text(item, "bracket")) {
                case "1", "parenthesis" -> Display.ROUND;
                case "2", "bracket" -> Display.SQUARE;
                default -> switch (text(item, "role")) {
                    case "1", "user" -> Display.PLAIN;
                    default -> Display.AUTO;
                };
            };
            if ("0".equals(text(item, "visible"))) display = Display.HIDDEN;
            double scale = number(item, "small", 0) != 0 ? cueScale : 1;
            Offset offset = NativeNotes.offset(item);
            if (micro == null) {
                if (display == Display.AUTO && pitch != Integer.MIN_VALUE
                        && (!name.equals(Accidentals.sign(pitch)) || !offset.equals(Offset.ZERO)))
                    display = Display.PLAIN;
                return new Accidental(name, display, 0, scale, offset);
            }
            if (display == Display.AUTO) display = Display.PLAIN;
            return new Accidental(micro.name(), display, decimal(note, "centOffset", micro.cents()), scale, offset);
        }
        return NONE;
    }

    int code() {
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
            default -> {
                var micro = Microtone.named(name);
                yield micro == null ? 0 : micro.code();
            }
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
            default -> {
                var micro = Microtone.glyph(code);
                yield micro == null ? 1 : micro.width();
            }
        };
    }

    static double inkWidth(int code) {
        return switch (code) {
            case 0xe260 -> .904;
            case 0xe261 -> .672;
            case 0xe262 -> .996;
            case 0xe263 -> .988;
            case 0xe264 -> 1.644;
            case 0xe265 -> 2.052;
            case 0xe266 -> 2.384;
            case 0xe267 -> 1.836;
            case 0xe268 -> 1.924;
            case 0xe269 -> 2.076;
            default -> advance(code);
        };
    }

    /** The occupied vertical ink, including authored magnification and enclosure glyphs. */
    double inkReach(int side) {
        int code = code();
        Microtone micro = Microtone.glyph(code);
        double reach = micro != null ? side < 0 ? micro.ascent() : micro.descent() : switch (code) {
            case 0xe260, 0xe266 -> side < 0 ? 1.756 : .7;
            case 0xe261 -> side < 0 ? 1.364 : 1.34;
            case 0xe262, 0xe265, 0xe268, 0xe269 -> side < 0 ? 1.4 : 1.392;
            case 0xe263 -> side < 0 ? .508 : .5;
            case 0xe264 -> side < 0 ? 1.748 : .7;
            case 0xe267 -> side < 0 ? 1.756 : 1.34;
            default -> side < 0 ? 1.76 : 1.4;
        };
        double enclosing = switch (display) {
            case ROUND -> side < 0 ? .988 : .992;
            case SQUARE -> side < 0 ? .752 : .748;
            default -> 0;
        };
        return Math.max(reach, enclosing) * magnification;
    }

    private double width(AccidentalSpacing spacing, int code) {
        return spacing.authored() ? inkWidth(code) : advance(code);
    }

    private double enclosure(AccidentalSpacing spacing) {
        if (spacing.authored()) return switch (display) {
            case ROUND -> .564 + spacing.enclosureGap();
            case SQUARE -> .308 + spacing.enclosureGap();
            default -> 0;
        };
        return switch (display) {
            case ROUND -> .69;
            case SQUARE -> .44;
            default -> 0;
        };
    }

    double width() { return width(AccidentalSpacing.STANDARD); }
    double width(AccidentalSpacing spacing) { return magnification * (width(spacing, code()) + 2 * enclosure(spacing)); }

    void draw(List<Scene.Ink> ink, double x, double y, double size) {
        draw(ink, x, y, size, NoteColors.BLACK);
    }

    void draw(List<Scene.Ink> ink, double x, double y, double size, int argb) {
        draw(ink, x, y, size, argb, AccidentalSpacing.STANDARD);
    }

    void draw(List<Scene.Ink> ink, double x, double y, double size, int argb, AccidentalSpacing spacing) {
        int code = code();
        if (code == 0 || display == Display.HIDDEN) return;
        x += offset.x();
        y += offset.y();
        size *= magnification;
        double inset = enclosure(spacing);
        int left = display == Display.ROUND ? 0xe26a : 0xe26c;
        if (inset > 0) ink.add(new Scene.Glyph(left, x, y, size, true, size, argb));
        ink.add(new Scene.Glyph(code, x + (inset + Microtone.origin(code)) * size, y, size, true, size, argb));
        if (inset > 0) ink.add(new Scene.Glyph(left + 1, x + (inset + width(spacing, code) + (spacing.authored() ? spacing.enclosureGap() : .12)) * size, y, size, true, size, argb));
    }
}
