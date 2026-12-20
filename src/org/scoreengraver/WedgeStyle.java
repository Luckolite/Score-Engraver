package org.scoreengraver;

import org.w3c.dom.Element;

/** Open and continued heights are full distances between the two arms, in staff spaces. */
public record WedgeStyle(double height, double continuation, boolean niente, double width, StrokePattern stroke) {
    public static final WedgeStyle PLAIN = new WedgeStyle(1.2, .5, false, .13, StrokePattern.SOLID);
    private static final DirectionLine.Defaults LINE = new DirectionLine.Defaults("solid", 0, .13, 4, 4);

    public WedgeStyle {
        if (!(height > 0 && continuation >= 0 && width > 0 && Double.isFinite(height + continuation + width))
                || stroke == null) throw new IllegalArgumentException("Invalid hairpin");
    }

    static WedgeStyle musicXml(Element item, Score.Mark mark) {
        // Spread belongs to the open end. Niente belongs to the closed tip.
        double height = mark == Score.Mark.CRESCENDO ? 0 : StrokePattern.length(item, "spread", 0);
        boolean circle = mark != Score.Mark.DIMINUENDO && "yes".equals(item.getAttribute("niente"));
        var stroke = StrokePattern.musicXml(item);
        if (height == 0 && !circle && stroke.solid()) return PLAIN;
        return new WedgeStyle(height > 0 ? height : PLAIN.height, PLAIN.continuation, circle, PLAIN.width, stroke);
    }

    static WedgeStyle nativeItem(Element pin) {
        double height = Xml.decimal(pin, "hairpinHeight", PLAIN.height);
        double continuation = Xml.decimal(pin, "hairpinContHeight", PLAIN.continuation);
        var line = LINE.line(pin, false);
        return new WedgeStyle(height > 0 && Double.isFinite(height) ? height : PLAIN.height,
                continuation >= 0 && Double.isFinite(continuation) ? continuation : PLAIN.continuation,
                Xml.number(pin, "hairpinCircledTip", 0) == 1, line.width(), line.stroke());
    }
}
