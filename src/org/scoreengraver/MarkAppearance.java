package org.scoreengraver;

import org.w3c.dom.Element;
import org.scoreengraver.Score.Mark;
import org.scoreengraver.Score.TextStyle;

/** Appearance in the existing compact chord-mark key; unstyled marks retain their original key. */
record MarkAppearance(String name, int argb, double scale) {
    static String write(String name, int argb) { return write(name, argb, 1); }

    static String write(String name, int argb, double scale) {
        if (argb == NoteColors.BLACK && scale == 1) return name;
        return name + "@" + Integer.toHexString(argb) + (scale == 1 ? "" : "/" + scale);
    }

    static String musicXml(String name, Element mark) {
        return write(name, NoteColors.color(mark, NoteColors.BLACK), fontScale(mark, 1));
    }

    static TextStyle symbolStyle(Element item, Mark mark, double normal, boolean nativeFormat) {
        var base = TextStyle.standard(mark);
        int color = nativeFormat ? NoteColors.nativeColor(item, NoteColors.BLACK) : NoteColors.color(item, NoteColors.BLACK);
        double scale = nativeFormat ? 1 : fontScale(item, normal);
        if (scale != 1) base = base.withSize(base.size() * scale);
        return color == NoteColors.BLACK ? base : base.withColor(color);
    }

    static double symbolScale(Score.Direction direction) {
        return direction.style().size() / TextStyle.standard(direction.mark()).size();
    }

    static double fontScale(Element mark, double normal) {
        String size = mark.getAttribute("font-size");
        return switch (size) {
            case "xx-small" -> .6;
            case "x-small" -> .75;
            case "small" -> 8.0 / 9;
            case "", "medium" -> 1;
            case "large" -> 1.2;
            case "x-large" -> 1.5;
            case "xx-large" -> 2;
            default -> pointScale(mark, normal, size);
        };
    }

    private static double pointScale(Element mark, double normal, String size) {
        double points = TextMetrics.points(size, 0);
        if (points <= 0) return 1;
        Element root = mark.getOwnerDocument().getDocumentElement();
        double glyphPoints = Paper.musicXml(root).spaceMm() * 4 * 72 / 25.4;
        return Math.max(.1, Math.min(4, points / (glyphPoints * normal)));
    }

    static MarkAppearance read(String value) {
        int separator = value.lastIndexOf('@');
        if (separator >= 0) try {
            int scaleSeparator = value.indexOf('/', separator);
            int color = Integer.parseUnsignedInt(value.substring(separator + 1,
                    scaleSeparator < 0 ? value.length() : scaleSeparator), 16);
            double scale = scaleSeparator < 0 ? 1 : Double.parseDouble(value.substring(scaleSeparator + 1));
            if (scale > 0 && scale <= 4)
                return new MarkAppearance(value.substring(0, separator), color, scale);
        } catch (NumberFormatException ignored) { }
        return new MarkAppearance(value, NoteColors.BLACK, 1);
    }
}
