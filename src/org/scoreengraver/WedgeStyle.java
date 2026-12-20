package org.scoreengraver;

import org.w3c.dom.Element;
import java.util.ArrayList;
import java.util.List;

/** Open and continued heights are full distances between the two arms, in staff spaces. */
public record WedgeStyle(double height, double continuation, boolean niente, double width,
                         StrokePattern stroke, boolean wavy, double dynamicGap, int argb, boolean noteEdgeAnchors, Update update, NativePlacement nativePlacement) {
    public WedgeStyle(double height, double continuation, boolean niente, double width, StrokePattern stroke,
                      boolean wavy, double dynamicGap, int argb, boolean noteEdgeAnchors, Update update) {
        this(height, continuation, niente, width, stroke, wavy, dynamicGap, argb, noteEdgeAnchors, update, NativePlacement.NONE);
    }
    public WedgeStyle(double height, double continuation, boolean niente, double width, StrokePattern stroke,
                      boolean wavy, double dynamicGap, int argb, boolean noteEdgeAnchors) {
        this(height, continuation, niente, width, stroke, wavy, dynamicGap, argb, noteEdgeAnchors, null);
    }
    public WedgeStyle(double height, double continuation, boolean niente, double width, StrokePattern stroke,
                      boolean wavy, double dynamicGap, int argb) {
        this(height, continuation, niente, width, stroke, wavy, dynamicGap, argb, false);
    }

    public WedgeStyle(double height, double continuation, boolean niente, double width, StrokePattern stroke,
                      boolean wavy, double dynamicGap) {
        this(height, continuation, niente, width, stroke, wavy, dynamicGap, NoteColors.BLACK);
    }

    WedgeStyle withColor(int color) {
        return color == argb ? this : new WedgeStyle(height, continuation, niente, width, stroke, wavy, dynamicGap, color, noteEdgeAnchors, update, nativePlacement);
    }
    public WedgeStyle(double height, double continuation, boolean niente, double width, StrokePattern stroke,
                      boolean wavy) {
        this(height, continuation, niente, width, stroke, wavy, .9);
    }

    public WedgeStyle(double height, double continuation, boolean niente, double width, StrokePattern stroke) {
        this(height, continuation, niente, width, stroke, false);
    }

    public static final WedgeStyle PLAIN = new WedgeStyle(1.2, .5, false, .13, StrokePattern.SOLID);

    record Defaults(double height, double continuation, DirectionLine.Defaults wedge, DirectionLine.Defaults words,
                    boolean below, Score.TextStyle font, StyledText crescendo, StyledText diminuendo,
                    StyledText crescContinuation, StyledText dimContinuation, double dynamicGap,
                    NativeSegment above, NativeSegment belowPlacement) {
        static final Defaults STANDARD = new Defaults(1.2, .5, new DirectionLine.Defaults("solid", 0, .13, 4, 4),
                new DirectionLine.Defaults("dashed", 0, .13, 5, 5), true, new Score.TextStyle(false, true, 2),
                new StyledText("cresc."), new StyledText("dim."), new StyledText(""), new StyledText(""), PLAIN.dynamicGap, null, null);

        static final Defaults MODERN = new Defaults(1.15, .5, new DirectionLine.Defaults("solid", 0, .12, 4, 4),
                new DirectionLine.Defaults("dashed", 0, .12, 5, 5), STANDARD.below, STANDARD.font,
                STANDARD.crescendo, STANDARD.diminuendo, STANDARD.crescContinuation, STANDARD.dimContinuation,
                STANDARD.dynamicGap, null, null);

        static Defaults read(Element styles, boolean savedModern) {
            Defaults fallback = savedModern ? MODERN : STANDARD;
            for (var style : Xml.children(styles, "Style")) {
                var wedge = fallback.wedge.read(styles, "hairpin");
                var words = fallback.words.read(styles, "hairpinLine");
                // Text and wedge strokes share a width but have distinct dash settings.
                words = new DirectionLine.Defaults(words.style().isBlank() ? "dashed" : words.style(),
                        0, wedge.width(), words.dash(), words.gap());
                var font = NativeText.font(style, "hairpinFont", STANDARD.font, false);
                double gap = Xml.decimal(style, "autoplaceHairpinDynamicsDistance", PLAIN.dynamicGap);
                return new Defaults(Xml.decimal(style, "hairpinHeight", fallback.height),
                        Xml.decimal(style, "hairpinContHeight", fallback.continuation), wedge, words,
                        !Xml.text(style, "hairpinPlacement").equals("0"), font,
                        label(style, "hairpinCrescText", font, STANDARD.crescendo),
                        label(style, "hairpinDecrescText", font, STANDARD.diminuendo),
                        NativeText.read(style, "hairpinCrescContText", font),
                        NativeText.read(style, "hairpinDecrescContText", font),
                        gap >= 0 && Double.isFinite(gap) ? gap : PLAIN.dynamicGap,
                        NativeSegment.style(style, "hairpinPosAbove"), NativeSegment.style(style, "hairpinPosBelow"));
            }
            return fallback;
        }

        private static StyledText label(Element style, String field, Score.TextStyle font, StyledText fallback) {
            return Xml.has(style, field) ? NativeText.read(style, field, font) : fallback;
        }
    }

    public WedgeStyle {
        if (nativePlacement == null) nativePlacement = NativePlacement.NONE;
        if (!(height > 0 && continuation >= 0 && width > 0 && Double.isFinite(height + continuation + width))
                || !(dynamicGap >= 0 && Double.isFinite(dynamicGap)) || stroke == null) throw new IllegalArgumentException("Invalid hairpin");
    }

    static WedgeStyle musicXml(Element item, Score.Mark mark) {
        if (mark == Score.Mark.WEDGE_CONTINUE) {
            var update = Update.read(item);
            return new WedgeStyle(PLAIN.height, PLAIN.continuation, false, PLAIN.width, PLAIN.stroke,
                    false, PLAIN.dynamicGap, NoteColors.BLACK, false, update);
        }
        // Spread belongs to the open end. Niente belongs to the closed tip.
        double height = mark == Score.Mark.CRESCENDO ? 0 : StrokePattern.length(item, "spread", 0);
        boolean circle = mark != Score.Mark.DIMINUENDO && "yes".equals(item.getAttribute("niente"));
        var stroke = StrokePattern.musicXml(item);
        boolean wavy = "wavy".equals(item.getAttribute("line-type"));
        int color = NoteColors.color(item, NoteColors.BLACK);
        boolean noteEdges = mark != Score.Mark.STOP;
        return new WedgeStyle(height > 0 ? height : PLAIN.height, PLAIN.continuation, circle,
                wavy ? .18 : PLAIN.width, stroke, wavy, PLAIN.dynamicGap, color, noteEdges);
    }

    /** Partial formatting at an intermediate MusicXML wedge endpoint. */
    public record Update(Double spread, String lineType, Double dash, Double space, Integer color) {
        static Update read(Element item) {
            return new Update(length(item, "spread", 0), item.getAttribute("line-type"),
                    length(item, "dash-length", .01), length(item, "space-length", .01),
                    item.hasAttribute("color") ? NoteColors.color(item, NoteColors.BLACK) : null);
        }

        private static Double length(Element item, String name, double minimum) {
            try {
                Double value = Xml.tenths(item, name);
                return value != null && value >= minimum ? value : null;
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }
    }

    WedgeStyle continued(Update change) {
        if (change == null) return this;
        boolean wave = switch (change.lineType()) {
            case "wavy" -> true;
            case "solid", "dotted", "dashed" -> false;
            default -> wavy;
        };
        var pattern = switch (change.lineType()) {
            case "solid", "wavy" -> StrokePattern.SOLID;
            case "dotted" -> StrokePattern.DOTTED;
            case "dashed" -> stroke.cap() == StrokePattern.Cap.SQUARE ? stroke : StrokePattern.DASHED;
            default -> stroke;
        };
        if (pattern.cap() == StrokePattern.Cap.SQUARE && !pattern.solid())
            pattern = new StrokePattern(change.dash() == null ? pattern.ink() : change.dash(),
                    change.space() == null ? pattern.gap() : change.space(), pattern.cap());
        double thickness = wave == wavy ? width : wave ? .18 : PLAIN.width;
        return new WedgeStyle(height, continuation, niente, thickness, pattern, wave, dynamicGap,
                change.color() == null ? argb : change.color(), noteEdgeAnchors);
    }

    /** Authored native line geometry is local to each displayed system fragment. */
    public record NativeSegment(double x, Double y, double endX, boolean autoplace) {
        private static double coordinate(Element point, String axis) {
            if (point == null || point.getAttribute(axis).isBlank()) return 0;
            double value = Double.parseDouble(point.getAttribute(axis));
            return Double.isFinite(value) ? value : 0;
        }

        static NativeSegment style(Element style, String tag) {
            Element point = Xml.children(style, tag).stream().findFirst().orElse(null);
            if (point == null) return null;
            double x = coordinate(point, "x");
            return new NativeSegment(x, coordinate(point, "y"), x, true);
        }
    }

    public record NativePlacement(NativeSegment fallback, List<NativeSegment> segments) {
        static final NativePlacement NONE = new NativePlacement(null, List.of());

        public NativePlacement {
            segments = List.copyOf(segments);
        }

        static NativePlacement read(Element pin, NativeSegment fallback) {
            var result = new ArrayList<NativeSegment>();
            for (var segment : Xml.children(pin, "Segment")) {
                Element offset = Xml.children(segment, "offset").stream().findFirst().orElse(null);
                Element extension = Xml.children(segment, "off2").stream().findFirst().orElse(null);
                double x = offset == null && fallback != null ? fallback.x() : NativeSegment.coordinate(offset, "x");
                Double y = fallback == null ? null : fallback.y();
                if (offset != null) y = NativeSegment.coordinate(offset, "y");
                result.add(new NativeSegment(x, y, x + NativeSegment.coordinate(extension, "x"),
                        Xml.number(segment, "autoplace", 1) != 0));
            }
            return new NativePlacement(fallback, result);
        }
    }

    NativeSegment segment(int index) {
        return index < nativePlacement.segments.size() ? nativePlacement.segments.get(index) : nativePlacement.fallback;
    }

    static WedgeStyle nativeItem(Element pin, Defaults defaults, boolean below) {
        double height = Xml.decimal(pin, "hairpinHeight", defaults.height);
        double continuation = Xml.decimal(pin, "hairpinContHeight", defaults.continuation);
        var line = defaults.wedge.line(pin, false);
        return new WedgeStyle(height > 0 && Double.isFinite(height) ? height : PLAIN.height,
                continuation >= 0 && Double.isFinite(continuation) ? continuation : PLAIN.continuation,
                Xml.number(pin, "hairpinCircledTip", 0) == 1, line.width(), line.stroke(), false, defaults.dynamicGap, NoteColors.nativeColor(pin, NoteColors.BLACK),
                false, null, NativePlacement.read(pin, below ? defaults.belowPlacement : defaults.above));
    }
}
