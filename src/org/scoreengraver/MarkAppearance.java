package org.scoreengraver;

import org.w3c.dom.Element;
import org.scoreengraver.Score.Mark;
import org.scoreengraver.Score.TextStyle;

/** Appearance in the existing compact chord-mark key; unstyled marks retain their original key. */
record MarkAppearance(String name, int argb, double scale, LabelPlacement position) {
    static String write(String name, int argb) { return write(name, argb, 1); }

    static String write(String name, int argb, double scale) {
        return write(name, argb, scale, LabelPlacement.AUTO);
    }

    static String write(String name, int argb, double scale, LabelPlacement position) {
        boolean located = position.measureX() != null || position.staffY() != null || position.x() != 0 || position.y() != 0;
        if (argb == NoteColors.BLACK && scale == 1 && !located) return name;
        String encoded = name + "@" + Integer.toHexString(argb);
        if (scale != 1 || located) encoded += "/" + scale;
        if (located) encoded += "/" + position.x() + "/" + position.y() + "/"
                + (position.measureX() == null ? "" : position.measureX()) + "/"
                + (position.staffY() == null ? "" : position.staffY());
        return encoded;
    }

    static String musicXml(String name, Element mark) {
        return write(name, NoteColors.color(mark, NoteColors.BLACK), fontScale(mark, 1), LabelPlacement.musicXml(mark));
    }

    static String nativeMark(String name, Element mark) {
        return write(name, NoteColors.nativeColor(mark, NoteColors.BLACK), 1, LabelPlacement.nativeItem(mark));
    }

    static TextStyle symbolStyle(Element item, Mark mark, double normal, boolean nativeFormat) {
        var base = TextStyle.standard(mark);
        int color = nativeFormat ? NoteColors.nativeColor(item, NoteColors.BLACK) : NoteColors.color(item, NoteColors.BLACK);
        double scale = nativeFormat ? 1 : fontScale(item, normal);
        if (scale != 1) base = base.withSize(base.size() * scale);
        return color == NoteColors.BLACK ? base : base.withColor(color);
    }

    static Score.Direction symbolDirection(Score.Time time, Mark mark, String name, boolean below,
                                           Element item, double normal, boolean nativeFormat) {
        var direction = new Score.Direction(time, mark, name, below, symbolStyle(item, mark, normal, nativeFormat));
        var position = nativeFormat ? LabelPlacement.nativeItem(item) : LabelPlacement.musicXml(item);
        return position.equals(LabelPlacement.AUTO) ? direction : direction.positioned(position);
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
            String[] fields = value.substring(separator + 1).split("/", -1);
            int color = Integer.parseUnsignedInt(fields[0], 16);
            double scale = fields.length < 2 ? 1 : Double.parseDouble(fields[1]);
            LabelPlacement position = LabelPlacement.AUTO;
            if (fields.length == 6)
                position = new LabelPlacement(nullable(fields[4]), nullable(fields[5]), Double.parseDouble(fields[2]),
                        Double.parseDouble(fields[3]), null, LabelPlacement.Vertical.BASELINE);
            if (scale > 0 && scale <= 4 && (fields.length == 1 || fields.length == 2 || fields.length == 6))
                return new MarkAppearance(value.substring(0, separator), color, scale, position);
        } catch (IllegalArgumentException ignored) { }
        return new MarkAppearance(value, NoteColors.BLACK, 1, LabelPlacement.AUTO);
    }

    private static Double nullable(String value) {
        return value.isEmpty() ? null : Double.parseDouble(value);
    }
}
