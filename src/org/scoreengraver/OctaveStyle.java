package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Printed octave bracket and optional authored start and continuation labels. */
public record OctaveStyle(DirectionLine line, boolean visible, String start, String continuation, double endOffsetX,
                          double glyphScale, boolean edgeAligned, NativeSegment fallback, List<NativeSegment> nativeSegments,
                          TextAppearance textAppearance) {
    public OctaveStyle(DirectionLine line, boolean visible, String start, String continuation, double endOffsetX,
                       double glyphScale, boolean edgeAligned, NativeSegment fallback, List<NativeSegment> nativeSegments) {
        this(line, visible, start, continuation, endOffsetX, glyphScale, edgeAligned, fallback, nativeSegments, null);
    }

    public record TextAppearance(Score.TextStyle opening, Score.TextStyle continuation, StyledText.NativeScale.Scope scope) {
        Score.TextStyle atStaff(boolean first, double staffScale, double spaceMm) {
            var font = first ? opening : continuation;
            double factor = new StyledText.NativeScale(scope, 1).ratio(staffScale, spaceMm);
            return font.withSize(font.size() * factor);
        }
    }

    OctaveStyle withTextAppearance(TextAppearance text) {
        return new OctaveStyle(line, visible, start, continuation, endOffsetX, glyphScale, edgeAligned,
                fallback, nativeSegments, text);
    }

    Score.TextStyle textFont(boolean first, double staffScale, double spaceMm) {
        return textAppearance == null ? null : textAppearance.atStaff(first, staffScale, spaceMm);
    }

    double labelWidth(String label, boolean first, double staffScale, double spaceMm) {
        var font = textFont(first, staffScale, spaceMm);
        return OctaveGlyph.find(label) != null || font == null ? OctaveGlyph.width(label) * glyphScale
                : TextMetrics.instrumentEms(label) * font.size() * (font.bold() ? 1.1 : 1);
    }

    public OctaveStyle(DirectionLine line, boolean visible, String start, String continuation, double endOffsetX,
                       double glyphScale, boolean edgeAligned) {
        this(line, visible, start, continuation, endOffsetX, glyphScale, edgeAligned, null, List.of());
    }

    public OctaveStyle(DirectionLine line, boolean visible, String start, String continuation, double endOffsetX, double glyphScale) {
        this(line, visible, start, continuation, endOffsetX, glyphScale, false);
    }
    public OctaveStyle(DirectionLine line, boolean visible, String start, String continuation) {
        this(line, visible, start, continuation, 0, 1);
    }
    public OctaveStyle {
        nativeSegments = List.copyOf(nativeSegments);
        if (!Double.isFinite(endOffsetX) || !(glyphScale > 0 && Double.isFinite(glyphScale)))
            throw new IllegalArgumentException("Invalid octave appearance");
    }
    static final DirectionLine.Defaults BARE_DEFAULTS = new DirectionLine.Defaults("dashed", 1.9, .1, 6, 7.5);
    static final DirectionLine.Defaults DEFAULTS = new DirectionLine.Defaults("dashed", 1, .12, 5.5, 5.5);

    static OctaveStyle standard(boolean below, int color) {
        var end = below ? new DirectionLine.End(1, 0, false) : new DirectionLine.End(0, 1, false);
        return new OctaveStyle(new DirectionLine(StrokePattern.OCTAVE,
                false, DirectionLine.End.NONE, end, .12, color), true, null, "", 0, 1, true);
    }

    static OctaveStyle musicXml(Element item, boolean below, int color) {
        var normal = standard(below, color);
        var stroke = new StrokePattern(StrokePattern.length(item, "dash-length", StrokePattern.OCTAVE.ink()),
                StrokePattern.length(item, "space-length", StrokePattern.OCTAVE.gap()), StrokePattern.Cap.BUTT);
        var line = new DirectionLine(stroke, false, normal.line().start(), normal.line().end(), normal.line().width(), color);
        double scale = MarkAppearance.fontScale(item, .8);
        return new OctaveStyle(line, true, null, "", 0, scale, true);
    }

    OctaveStyle continued(OctaveSpan.Continuation update) {
        if (update == null) return this;
        var stroke = line.stroke();
        if (update.dash() != null || update.gap() != null)
            stroke = new StrokePattern(update.dash() == null ? stroke.ink() : update.dash(),
                    update.gap() == null ? stroke.gap() : update.gap(), stroke.cap());
        int color = update.color() == null ? line.argb() : update.color();
        var appearance = new DirectionLine(stroke, line.wavy(), line.start(), line.end(), line.width(), color);
        return new OctaveStyle(appearance, visible, start, continuation, endOffsetX,
                update.glyphScale() == null ? glyphScale : update.glyphScale(), edgeAligned, fallback, nativeSegments, textAppearance);
    }

    static OctaveStyle nativeItem(Element element, boolean below, DirectionLine.Defaults defaults, double scale, String start, String repeated, NativeSegment fallback, List<NativeSegment> nativeSegments) {
        DirectionLine base = defaults.line(element, below);
        double hook = decimal(element, "endHookHeight", below ? -Math.abs(defaults.height()) : Math.abs(defaults.height()));
        var end = has(element, "endHookType") ? base.end()
                : new DirectionLine.End(Math.max(0, -hook), Math.max(0, hook), false);
        var line = new DirectionLine(base.stroke(), base.wavy(), base.start(), end, base.width(), base.argb());
        String opening = label(element, "beginText");
        String continuation = label(element, "continueText");
        return new OctaveStyle(line, number(element, "lineVisible", 1) != 0, opening == null ? start : opening,
                continuation == null ? repeated : continuation, endOffset(element), scale,
                true, fallback, nativeSegments);
    }

    /** Placement and horizontal extension of one authored native fragment. */
    public record NativeSegment(LabelPlacement position, double endOffsetX, boolean authoredStaff) {
        public NativeSegment(LabelPlacement position, double endOffsetX) {
            this(position, endOffsetX, position.staffY() != null);
        }

        public NativeSegment {
            java.util.Objects.requireNonNull(position);
            if (!Double.isFinite(endOffsetX)) throw new IllegalArgumentException("Invalid octave end offset");
        }
    }

    NativeSegment segment(int index) {
        return index < nativeSegments.size() ? nativeSegments.get(index) : fallback;
    }

    // Music glyph octave labels align their ink to the outside edge of
    // the dashed rule. These offsets use the actual music glyph baseline.
    double glyphBaseline(boolean below) {
        if (!edgeAligned) return .72 * glyphScale;
        return (below ? .05 : OctaveGlyph.ASCENT) * glyphScale;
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
            String symbol = symbolLabel(signs.item(0).getTextContent());
            if (symbol != null) return symbol;
        }
        String raw = java.util.Objects.toString(row.getTextContent(), "").strip();
        if (raw.startsWith("<sym>") && raw.endsWith("</sym>")) {
            String symbol = symbolLabel(raw.substring(5, raw.length() - 6));
            if (symbol != null) return symbol;
        }
        var words = NativeText.styleField(element, field, Score.TextStyle.standard(Score.Mark.OCTAVE)).value();
        return words.isBlank() ? "" : words.strip();
    }
    static String nativeLabel(Element style, String subtype, boolean numbers, boolean repeated, String fallback) {
        if (style == null) return fallback;
        String field = "ottava" + subtype.toUpperCase(java.util.Locale.ROOT)
                + (numbers ? "no" : "") + (repeated ? "ContinueText" : "Text");
        String value = label(style, field);
        return value == null ? fallback : value;
    }

    private static String symbolLabel(String name) {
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
            default -> null;
        };
    }
}
