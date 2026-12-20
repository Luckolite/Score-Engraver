package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Printed octave bracket and optional authored start and continuation labels. */
public record OctaveStyle(DirectionLine line, boolean visible, String start, String continuation, double endOffsetX, double glyphScale) {
    public OctaveStyle(DirectionLine line, boolean visible, String start, String continuation) {
        this(line, visible, start, continuation, 0, 1);
    }
    public OctaveStyle {
        if (!Double.isFinite(endOffsetX) || !(glyphScale > 0 && Double.isFinite(glyphScale)))
            throw new IllegalArgumentException("Invalid octave appearance");
    }
    static final DirectionLine.Defaults BARE_DEFAULTS = new DirectionLine.Defaults("dashed", 1.9, .1, 6, 7.5);
    static final DirectionLine.Defaults DEFAULTS = new DirectionLine.Defaults("dashed", 1, .12, 5.5, 5.5);

    static OctaveStyle standard(boolean below, int color) {
        var end = below ? new DirectionLine.End(1, 0, false) : new DirectionLine.End(0, 1, false);
        return new OctaveStyle(new DirectionLine(StrokePattern.OCTAVE,
                false, DirectionLine.End.NONE, end, .12, color), true, null, "");
    }

    static OctaveStyle musicXml(Element item, boolean below, int color) {
        var normal = standard(below, color);
        var stroke = new StrokePattern(StrokePattern.length(item, "dash-length", StrokePattern.OCTAVE.ink()),
                StrokePattern.length(item, "space-length", StrokePattern.OCTAVE.gap()), StrokePattern.Cap.BUTT);
        var line = new DirectionLine(stroke, false, normal.line().start(), normal.line().end(), normal.line().width(), color);
        double scale = MarkAppearance.fontScale(item, .8);
        return new OctaveStyle(line, true, null, "", 0, scale);
    }

    static OctaveStyle nativeItem(Element element, boolean below, DirectionLine.Defaults defaults, double scale) {
        DirectionLine base = defaults.line(element, below);
        double hook = decimal(element, "endHookHeight", below ? -Math.abs(defaults.height()) : Math.abs(defaults.height()));
        var end = has(element, "endHookType") ? base.end()
                : new DirectionLine.End(Math.max(0, -hook), Math.max(0, hook), false);
        var line = new DirectionLine(base.stroke(), base.wavy(), base.start(), end, base.width(), base.argb());
        String continuation = label(element, "continueText");
        return new OctaveStyle(line, number(element, "lineVisible", 1) != 0, label(element, "beginText"),
                continuation == null ? "" : continuation, endOffset(element), scale);
    }

    // The final native segment carries a manual adjustment to the end anchor.
    private static double endOffset(Element item) {
        double x = 0;
        for (Element segment : children(item, "Segment"))
            for (Element offset : children(segment, "off2"))
                if (offset.hasAttribute("x")) x = Double.parseDouble(offset.getAttribute("x"));
        return x;
    }

    private static String label(Element element, String field) {
        var labels = children(element, field);
        if (labels.isEmpty()) return null;
        Element row = labels.get(0);
        var signs = row.getElementsByTagName("sym");
        if (signs.getLength() == 1) {
            String name = signs.item(0).getTextContent();
            return switch (name) {
                case "ottava" -> "8";
                case "ottavaAlta" -> "8va";
                case "ottavaBassa" -> "8vb";
                case "quindicesima" -> "15";
                case "quindicesimaAlta" -> "15ma";
                case "quindicesimaBassa" -> "15mb";
                case "ventiduesima" -> "22";
                case "ventiduesimaAlta" -> "22ma";
                case "ventiduesimaBassa" -> "22mb";
                default -> NativeText.read(element, field, Score.TextStyle.standard(Score.Mark.OCTAVE)).value();
            };
        }
        var words = NativeText.read(element, field, Score.TextStyle.standard(Score.Mark.OCTAVE)).value();
        return words.isBlank() ? "" : words.strip();
    }
}
