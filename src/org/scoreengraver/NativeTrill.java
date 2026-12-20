package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Score.Extension.Kind.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Expressions.*;
import static org.scoreengraver.Xml.*;

/** Native trill-line openings and repeating ornaments, with Bravura ink dimensions. */
enum NativeTrill {
    TRILL_MARK("trill", NATIVE_TRILL),
    PRALL("prallprall", NATIVE_PRALL),
    UP("upprall", NATIVE_UPPRALL),
    DOWN("downprall", NATIVE_DOWNPRALL);

    private final String subtype;
    final Extension.Kind kind;
    NativeTrill(String subtype, Extension.Kind kind) { this.subtype = subtype; this.kind = kind; }

    record Shape(int code, double left, double right, double ascent, double descent, double horizontal, double vertical) {
        double width() { return (right - left) * horizontal; }
        Glyph place(double x, double bottom, int color) {
            return new Glyph(code, x - left * horizontal, bottom - descent * vertical,
                    horizontal, false, vertical, color);
        }
    }

    private static final Shape TR = new Shape(0xe566, 0, 2.084, 1.56, .04, 1.581 / 2.084, 1.533 / 1.6);
    private static final Shape WAVE = new Shape(0xeaa4, -.144, 1.080, .836, -.392, 1.057 / 1.224, .657 / .444);
    private static final Shape UP_START = new Shape(0xe59a, .004, 1.528, .98, 1.468, 1, 1);
    private static final Shape DOWN_START = new Shape(0xe594, 0, .68, 1.92, .004, 1, 1);
    private static final Shape ZIGZAG = new Shape(0xe59d, -.208, 1.140, .98, 0, .925 / 1.348, .989 / .98);
    private static final Shape ZIGZAG_END = new Shape(0xe59e, -.216, 1.624, .98, 0, 1.053 / 1.84, .993 / .98);

    static Shape glyph(int code) {
        return switch (code) {
            case 0xe566 -> TR;
            case 0xeaa4 -> WAVE;
            case 0xe59a -> UP_START;
            case 0xe594 -> DOWN_START;
            case 0xe59d -> ZIGZAG;
            case 0xe59e -> ZIGZAG_END;
            default -> null;
        };
    }

    static boolean nativeKind(Extension.Kind kind) {
        return kind == NATIVE_TRILL || kind == NATIVE_PRALL || kind == NATIVE_UPPRALL || kind == NATIVE_DOWNPRALL;
    }

    private static NativeTrill kind(Extension.Kind kind) {
        return switch (kind) {
            case NATIVE_PRALL -> PRALL;
            case NATIVE_UPPRALL -> UP;
            case NATIVE_DOWNPRALL -> DOWN;
            default -> TRILL_MARK;
        };
    }

    private static NativeTrill read(String subtype) {
        for (var pattern : values()) if (pattern.subtype.equals(subtype)) return pattern;
        return TRILL_MARK;
    }

    record Style(double distance, boolean below, Offset aboveOffset, Offset belowOffset) {
        static Style read(Element styles) {
            double distance = .5;
            boolean below = false;
            Offset above = new Offset(0, -.5), under = new Offset(0, 2);
            for (Element style : children(styles, "Style")) {
                double gap = decimal(style, "trillMinDistance", distance);
                if (gap >= 0 && Double.isFinite(gap)) distance = gap;
                below = number(style, "trillPlacement", below ? 1 : 0) == 1;
                above = NativeNotes.offset(style, "trillPosAbove", above);
                under = NativeNotes.offset(style, "trillPosBelow", under);
            }
            return new Style(distance, below, above, under);
        }

        void open(Element span, Time time, List<Direction> out, String id) {
            NativeTrill pattern = NativeTrill.read(text(span, "subtype"));
            String placement = text(span, "placement");
            boolean lower = placement.isBlank() ? below : placement.equals("below") || placement.equals("1");
            var line = DirectionLine.PLAIN.withColor(NoteColors.nativeColor(span, NoteColors.BLACK));
            var extension = new Extension(pattern.kind, Extension.Action.START, id, Extension.PedalSign.DEFAULT, line);
            Accidental accidental = Accidental.nativeNote(span, 1);
            if (accidental.code() != 0 && accidental.display() != Accidental.Display.HIDDEN) {
                var sign = new Accidental(accidental.name(), accidental.display(), accidental.centOffset(),
                        accidental.magnification() * .6 / OrnamentSigns.SIZE, accidental.offset());
                Element item = children(span, "Accidental").get(0);
                extension = extension.withSigns(new OrnamentSigns(List.of(new OrnamentSigns.Sign(sign,
                        pattern == DOWN, NoteColors.nativeColor(item, NoteColors.BLACK)))));
            }
            Element segment = children(span, "Segment").stream().findFirst().orElse(null);
            boolean automatic = segment == null || number(segment, "autoplace", 1) != 0;
            Offset offset = lower ? belowOffset : aboveOffset;
            if (segment != null && (has(segment, "offset") || has(segment, "pos"))) offset = NativeNotes.offset(segment);
            double vertical = offset.y() + (!lower && pattern == UP ? 1.468 : !lower && pattern == DOWN ? .004 : 0);
            var position = new LabelPlacement(null, vertical, offset.x(), 0, null,
                    LabelPlacement.Vertical.BASELINE, lower, automatic, distance);
            out.add(new Direction(time, Mark.EXTENSION, new StyledText(""), lower, TextStyle.standard(Mark.WORDS),
                    -1, null, extension).positioned(position));
        }
    }

    static void draw(Direction direction, boolean first, boolean closed, double x, double stop, double right,
                     List<Ink> ink, List<Range> ranges, double top, double height) {
        NativeTrill pattern = kind(direction.extension().kind());
        var glyphs = new ArrayList<Glyph>();
        int color = direction.extension().line().argb();
        boolean zigzag = pattern == UP || pattern == DOWN;
        Shape opening = switch (pattern) {
            case TRILL_MARK -> TR;
            case UP -> UP_START;
            case DOWN -> DOWN_START;
            default -> null;
        };
        if (first && opening != null) glyphs.add(opening.place(x, 0, color));
        double waveX = x + (first ? switch (pattern) {
            case TRILL_MARK -> 1.673;
            case UP -> .284;
            case DOWN -> .569;
            default -> 0;
        } : 0);
        double bottom = switch (pattern) {
            case UP -> -1.469;
            case DOWN -> -.004;
            default -> -.468;
        };
        if (zigzag) {
            int count = Math.max(0, (int) Math.floor((stop - waveX - (closed ? ZIGZAG_END.width() : 0)) / .688));
            for (int i = 0; i < count && waveX + i * .688 + ZIGZAG.width() <= right; i++)
                glyphs.add(ZIGZAG.place(waveX + i * .688, bottom, color));
            if (closed) {
                double terminal = waveX + (count == 0 ? 0 : (count - 1) * .688 + .853);
                if (terminal + ZIGZAG_END.width() <= right) glyphs.add(ZIGZAG_END.place(terminal, bottom, color));
            }
        } else {
            int count = Math.max(opening == null || !first ? 1 : 0, (int) Math.round((stop - waveX) / .88));
            for (int i = 0; i < count && waveX + i * .88 + WAVE.width() <= right; i++)
                glyphs.add(WAVE.place(waveX + i * .88, bottom, color));
        }
        if (glyphs.isEmpty()) return;
        double start = Double.POSITIVE_INFINITY, finish = Double.NEGATIVE_INFINITY;
        double upper = Double.POSITIVE_INFINITY, lower = Double.NEGATIVE_INFINITY;
        for (Glyph g : glyphs) {
            Shape shape = glyph(g.code());
            start = Math.min(start, g.x() + shape.left * g.scale());
            finish = Math.max(finish, g.x() + shape.right * g.scale());
            upper = Math.min(upper, g.y() - shape.ascent * g.verticalScale());
            lower = Math.max(lower, g.y() + shape.descent * g.verticalScale());
        }
        OrnamentSigns signs = first ? direction.extension().ornamentSigns() : OrnamentSigns.NONE;
        double center = x + (opening == null ? WAVE.width() : opening.width()) / 2;
        if (!signs.signs().isEmpty()) {
            start = Math.min(start, center - signs.width() / 2);
            finish = Math.max(finish, center + signs.width() / 2);
        }
        double above = signs.depth(false), below = signs.depth(true);
        if (above > 0) above += .15;
        if (below > 0) below += .15;
        double edge = edge(ranges, start, finish, direction.below(), top, height);
        double gap = direction.placement().minimumDistance(.5) + (opening == null ? 0 : .055);
        double near = direction.below() ? edge + gap + above : edge - gap - below;
        if (first) near = direction.placement().baseline(near, top, height, direction.below(), 0, 0);
        double shift = direction.below() ? near - upper : near;
        for (Glyph g : glyphs) ink.add(g.placed(g.x(), g.y() + shift, 1));
        if (!signs.signs().isEmpty()) signs.draw(ink, center, upper + shift - .15, lower + shift + .15);
        ranges.add(new Range(start, finish, upper + shift - above, lower + shift + below));
    }
}
