package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Bracket and label geometry in staff spaces, positive down from the rule. */
public record EndingStyle(double width, StrokePattern stroke, double startHook, double endHook,
                          double textX, double textY) {
    static final EndingStyle DEFAULT = new EndingStyle(.11, StrokePattern.SOLID, 2.2, 2.2, .6, 2.2);

    public EndingStyle {
        if (!(width > 0) || !Double.isFinite(width + startHook + endHook + textX + textY))
            throw new IllegalArgumentException("Invalid ending geometry");
    }

    record Defaults(DirectionLine.Defaults line, double x, double y) {
        private static final DirectionLine.Defaults LINE = new DirectionLine.Defaults("solid", 2.2, .11, 5, 5);

        static Defaults nativeScore(Element styles) {
            var line = LINE.read(styles, "volta");
            double hook = LINE.height(), x = DEFAULT.textX, y = DEFAULT.textY;
            for (var style : children(styles, "Style")) {
                hook = decimal(style, "voltaHook", hook);
                for (var offset : children(style, "voltaOffset")) {
                    x = attribute(offset, "x", x);
                    y = attribute(offset, "y", y);
                }
            }
            return new Defaults(new DirectionLine.Defaults(line.style(), hook, line.width(), line.dash(), line.gap()), x, y);
        }

        private static double attribute(Element item, String key, double fallback) {
            return item.hasAttribute(key) ? Double.parseDouble(item.getAttribute(key)) : fallback;
        }

        EndingStyle volta(Element item) {
            var rule = line.line(item, false);
            double left = number(item, "beginHookType", 1) == 0 ? 0 : decimal(item, "beginHookHeight", line.height());
            double right = decimal(item, "endHookHeight", line.height());
            return new EndingStyle(rule.width(), rule.stroke(), left, right, x, y);
        }

        static Defaults musicXml(Element root) {
            for (var defaults : children(root, "defaults"))
                for (var appearance : children(defaults, "appearance"))
                    for (var item : children(appearance, "line-width"))
                        if ("ending".equals(item.getAttribute("type"))) {
                            double width = Double.parseDouble(item.getTextContent().strip()) / 10;
                            if (width > 0 && Double.isFinite(width)) return new Defaults(
                                        new DirectionLine.Defaults("solid", LINE.height(), width, LINE.dash(), LINE.gap()),
                                        DEFAULT.textX, DEFAULT.textY);
                        }
            return new Defaults(LINE, DEFAULT.textX, DEFAULT.textY);
        }

        EndingStyle ending(Element start, Element stop) {
            Double left = tenths(start, "end-length"), right = tenths(stop, "end-length");
            Double x = tenths(start, "text-x"), y = tenths(start, "text-y");
            return new EndingStyle(line.width(), StrokePattern.SOLID, left == null ? DEFAULT.startHook : left,
                    right == null ? DEFAULT.endHook : right, x == null ? DEFAULT.textX : x, y == null ? DEFAULT.textY : -y);
        }
    }
}
