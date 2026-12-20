package org.scoreengraver;

import org.w3c.dom.Element;

/** Open and continued heights are full distances between the two arms, in staff spaces. */
public record WedgeStyle(double height, double continuation, boolean niente, double width,
                         StrokePattern stroke, boolean wavy, double dynamicGap, int argb, boolean noteEdgeAnchors, Update update) {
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
        return color == argb ? this : new WedgeStyle(height, continuation, niente, width, stroke, wavy, dynamicGap, color, noteEdgeAnchors, update);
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
                    StyledText crescContinuation, StyledText dimContinuation, double dynamicGap) {
        static final Defaults STANDARD = new Defaults(1.2, .5, new DirectionLine.Defaults("solid", 0, .13, 4, 4),
                new DirectionLine.Defaults("dashed", 0, .13, 5, 5), true, new Score.TextStyle(false, true, 2),
                new StyledText("cresc."), new StyledText("dim."), new StyledText(""), new StyledText(""), PLAIN.dynamicGap);

        static Defaults read(Element styles) {
            for (var style : Xml.children(styles, "Style")) {
                var wedge = STANDARD.wedge.read(styles, "hairpin");
                var words = STANDARD.words.read(styles, "hairpinLine");
                // Text and wedge strokes share a width but have distinct dash settings.
                words = new DirectionLine.Defaults(words.style().isBlank() ? "dashed" : words.style(),
                        0, wedge.width(), words.dash(), words.gap());
                var font = NativeText.font(style, "hairpinFont", STANDARD.font, false);
                double gap = Xml.decimal(style, "autoplaceHairpinDynamicsDistance", PLAIN.dynamicGap);
                return new Defaults(Xml.decimal(style, "hairpinHeight", STANDARD.height),
                        Xml.decimal(style, "hairpinContHeight", STANDARD.continuation), wedge, words,
                        !Xml.text(style, "hairpinPlacement").equals("0"), font,
                        label(style, "hairpinCrescText", font, STANDARD.crescendo),
                        label(style, "hairpinDecrescText", font, STANDARD.diminuendo),
                        NativeText.read(style, "hairpinCrescContText", font),
                        NativeText.read(style, "hairpinDecrescContText", font),
                        gap >= 0 && Double.isFinite(gap) ? gap : PLAIN.dynamicGap);
            }
            return STANDARD;
        }

        private static StyledText label(Element style, String field, Score.TextStyle font, StyledText fallback) {
            return Xml.has(style, field) ? NativeText.read(style, field, font) : fallback;
        }
    }

    public WedgeStyle {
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

    static WedgeStyle nativeItem(Element pin, Defaults defaults) {
        double height = Xml.decimal(pin, "hairpinHeight", defaults.height);
        double continuation = Xml.decimal(pin, "hairpinContHeight", defaults.continuation);
        var line = defaults.wedge.line(pin, false);
        return new WedgeStyle(height > 0 && Double.isFinite(height) ? height : PLAIN.height,
                continuation >= 0 && Double.isFinite(continuation) ? continuation : PLAIN.continuation,
                Xml.number(pin, "hairpinCircledTip", 0) == 1, line.width(), line.stroke(), false, defaults.dynamicGap, NoteColors.nativeColor(pin, NoteColors.BLACK));
    }
}
