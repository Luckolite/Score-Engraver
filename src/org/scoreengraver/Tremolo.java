package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** A stroke count is independent of the event's written value and performed duration. */
public record Tremolo(Kind kind, int strokes, Unmeasured symbol, int argb, double scale, Score.Offset offset,
                      TremoloAppearance appearance) {
    public Tremolo(Kind kind, int strokes, Unmeasured symbol, int argb, double scale, Score.Offset offset) {
        this(kind, strokes, symbol, argb, scale, offset, TremoloAppearance.STANDARD);
    }
    public Tremolo(Kind kind, int strokes) {
        this(kind, strokes, kind == Kind.BUZZ ? Unmeasured.BUZZ : null, NoteColors.BLACK, 1, Score.Offset.ZERO);
    }

    public enum Unmeasured {
        BUZZ("buzzRoll", 0xe22a, -.62, .624, .464, .464),
        PENDERECKI("pendereckiTremolo", 0xe22b, -.684, .684, .64, .636),
        WIENIAWSKI("unmeasuredTremolo", 0xe22c, -.636, .64, 1.312, 1.312),
        WIENIAWSKI_SIMPLE("unmeasuredTremoloSimple", 0xe22d, -.764, .768, 1.164, 1.164),
        STOCKHAUSEN("stockhausenTremolo", 0xe232, -.604, 1.64, .372, .584),
        ONE_HANDED("oneHandedRollStevens", 0xe233, -1.084, 1.084, .78, 0),
        DOUBLE_LATERAL("doubleLateralRollStevens", 0xe234, -.516, .516, 1.584, 0);

        final String name;
        final int code;
        final double left, right, ascent, descent;

        Unmeasured(String name, int code, double left, double right, double ascent, double descent) {
            this.name = name;
            this.code = code;
            this.left = left;
            this.right = right;
            this.ascent = ascent;
            this.descent = descent;
        }

        double height() { return ascent + descent; }

        static Unmeasured named(String name) {
            for (Unmeasured symbol : values()) if (symbol.name.equals(name)) return symbol;
            return BUZZ;
        }

        static Unmeasured glyph(int code) {
            return switch (code) {
                case 0xe22a -> BUZZ;
                case 0xe22b -> PENDERECKI;
                case 0xe22c -> WIENIAWSKI;
                case 0xe22d -> WIENIAWSKI_SIMPLE;
                case 0xe232 -> STOCKHAUSEN;
                case 0xe233 -> ONE_HANDED;
                case 0xe234 -> DOUBLE_LATERAL;
                default -> null;
            };
        }
    }

    /** PAIR names the native two-chord form with an implicit end on the following chord. */
    public enum Kind { SINGLE, BUZZ, PAIR, START, STOP }

    boolean paired() { return kind == Kind.START || kind == Kind.PAIR; }

    public Tremolo {
        if (kind == null || strokes < 1 || strokes > 8 || (kind == Kind.BUZZ) != (symbol != null)
                || !(scale > 0 && scale <= 4) || offset == null || appearance == null) throw new IllegalArgumentException("Invalid tremolo");
    }

    static Tremolo musicXml(Element mark) {
        int argb = NoteColors.color(mark, NoteColors.BLACK);
        double scale = MarkAppearance.fontScale(mark, 1);
        var offset = NoteOffsets.relative(mark);
        if ("unmeasured".equals(mark.getAttribute("type")))
            return new Tremolo(Kind.BUZZ, 1, Unmeasured.named(mark.getAttribute("smufl")), argb, scale, offset);
        String count = mark.getTextContent().strip();
        if (count.isEmpty() && "stop".equals(mark.getAttribute("type"))) return new Tremolo(Kind.STOP, 1, null, argb, scale, offset);
        if (count.length() != 1 || count.charAt(0) < '1' || count.charAt(0) > '8') return null;
        Kind kind = switch (mark.getAttribute("type")) {
            case "start" -> Kind.START;
            case "stop" -> Kind.STOP;
            default -> Kind.SINGLE;
        };
        return new Tremolo(kind, count.charAt(0) - '0', null, argb, scale, offset);
    }

    static Tremolo nativeChord(Element chord, TremoloAppearance appearance) {
        for (var node = chord.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element item)) continue;
            String tag = item.getTagName();
            if (!tag.equals("TremoloSingleChord") && !tag.equals("TremoloTwoChord") && !tag.equals("Tremolo"))
                continue;
            if (text(item, "visible").equals("0")) continue;
            String type = text(item, "subtype");
            int argb = NoteColors.nativeColor(item, NoteColors.BLACK);
            var offset = NativeNotes.offset(item);
            if (type.equals("buzzroll")) return new Tremolo(Kind.BUZZ, 1, Unmeasured.BUZZ, argb, 1, offset, appearance);
            if (!type.startsWith("r") && !type.startsWith("c")) continue;
            int count = switch (type.substring(1)) {
                case "8" -> 1;
                case "16" -> 2;
                case "32" -> 3;
                case "64" -> 4;
                case "128" -> 5;
                default -> 0;
            };
            if (count > 0) return new Tremolo(type.startsWith("c") ? Kind.PAIR : Kind.SINGLE, count, null, argb, 1, offset, appearance);
        }
        return null;
    }
}
