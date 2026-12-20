package org.scoreengraver;

import org.w3c.dom.Element;

/** Stroke and endpoint geometry for horizontal instructions, in staff spaces. */
public record DirectionLine(StrokePattern stroke, boolean wavy, End start, End end) {
    public record End(double up, double down, boolean arrow) {
        public static final End NONE = new End(0, 0, false);

        public End {
            if (!Double.isFinite(up + down) || up < 0 || down < 0)
                throw new IllegalArgumentException("Invalid bracket end");
        }

        static End read(Element item) {
            String shape = item.getAttribute("line-end");
            if (shape.equals("arrow")) return new End(.4, .4, true);
            double length = StrokePattern.length(item, "end-length", 1);
            return switch (shape) {
                case "up" -> new End(length, 0, false);
                case "down" -> new End(0, length, false);
                case "both" -> new End(length, length, false);
                default -> NONE;
            };
        }
    }

    static final DirectionLine PLAIN = new DirectionLine(StrokePattern.SOLID, false, End.NONE, End.NONE);
    private static final DirectionLine DASHES = new DirectionLine(StrokePattern.TEXT, false, End.NONE, End.NONE);

    static DirectionLine standard(Score.Extension.Kind kind) {
        return kind == Score.Extension.Kind.DASHES ? DASHES : PLAIN;
    }

    static DirectionLine read(Element item, boolean opening) {
        if (item.getTagName().equals("dashes"))
            return new DirectionLine(StrokePattern.textLine(item), false, End.NONE, End.NONE);
        String type = item.getAttribute("line-type");
        StrokePattern stroke = type.equals("dashed") ? StrokePattern.textLine(item) : StrokePattern.musicXml(item);
        End endpoint = End.read(item);
        return new DirectionLine(stroke, type.equals("wavy"), opening ? endpoint : End.NONE, opening ? End.NONE : endpoint);
    }

    DirectionLine fragment(boolean first, DirectionLine closing) {
        return new DirectionLine(stroke, wavy, first ? start : End.NONE, closing == null ? End.NONE : closing.end);
    }

    double above() { return Math.max(start.up, end.up); }
    double below() { return Math.max(start.down, end.down); }
}
