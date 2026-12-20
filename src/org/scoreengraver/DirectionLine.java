package org.scoreengraver;

import org.w3c.dom.Element;

/** Stroke and endpoint geometry for horizontal instructions, in staff spaces. */
public record DirectionLine(StrokePattern stroke, boolean wavy, End start, End end, double width) {
    public DirectionLine {
        if (!(width > 0 && Double.isFinite(width))) throw new IllegalArgumentException("Invalid line width");
    }

    public DirectionLine(StrokePattern stroke, boolean wavy, End start, End end) {
        this(stroke, wavy, start, end, .12);
    }

    record Defaults(String style, double height, double width, double dash, double gap) {
        static final Defaults PLAIN = new Defaults("solid", 1.5, .15, 4, 4);

        static Defaults read(Element styles) {
            for (var s : Xml.children(styles, "Style"))
                return new Defaults(Xml.text(s, "textLineLineStyle"), Xml.decimal(s, "textLineHookHeight", 1.5),
                        Xml.decimal(s, "textLineLineWidth", .15), Xml.decimal(s, "textLineDashLineLen", 4),
                        Xml.decimal(s, "textLineDashGapLen", 4));
            return PLAIN;
        }

        DirectionLine line(Element span, boolean below) {
            String type = Xml.text(span, "lineStyle");
            double weight = Xml.decimal(span, "lineWidth", width);
            if (!(weight > 0 && Double.isFinite(weight))) weight = PLAIN.width;
            double dashLength = Xml.decimal(span, "dashLineLen", dash);
            double gapLength = Xml.decimal(span, "dashGapLen", gap);
            StrokePattern stroke = switch (type.isBlank() ? style : type) {
                case "dotted", "3" -> new StrokePattern(0, 2 * weight, StrokePattern.Cap.ROUND);
                case "dashed", "2" -> new StrokePattern(weight * dashLength, weight * gapLength, StrokePattern.Cap.BUTT);
                default -> StrokePattern.SOLID;
            };
            double hook = below ? -height : height;
            return new DirectionLine(stroke, false, End.nativeHook(span, "begin", hook),
                    End.nativeHook(span, "end", hook), weight);
        }
    }

    public record End(double up, double down, boolean arrow, double inset) {
        public End(double up, double down, boolean arrow) {
            this(up, down, arrow, 0);
        }

        static End nativeHook(Element span, String side, double fallback) {
            double height = Xml.decimal(span, side + "HookHeight", fallback);
            double up = Math.max(0, -height), down = Math.max(0, height);
            return switch (Xml.number(span, side + "HookType", 0)) {
                case 1 -> new End(up, down, false);
                case 2 -> new End(up, down, false, Math.abs(height) * .4);
                case 3 -> new End(Math.abs(height), Math.abs(height), false);
                case 4 -> new End(.5, .5, true, .5);
                case 5 -> new End(.5, .5, true);
                default -> NONE;
            };
        }

        public static final End NONE = new End(0, 0, false);

        public End {
            if (!Double.isFinite(up + down + inset) || up < 0 || down < 0 || inset < 0)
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
        End tip = closing == null ? End.NONE : closing.end.equals(End.NONE) ? end : closing.end;
        return new DirectionLine(stroke, wavy, first ? start : End.NONE, tip, width);
    }

    double above() { return Math.max(start.up, end.up); }
    double below() { return Math.max(start.down, end.down); }
}
