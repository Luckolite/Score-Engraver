package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Score.Extension.Kind.*;
import static org.scoreengraver.Xml.*;

/** Repeatable Bravura vibrato elements and their ink bounds in staff spaces. */
enum NativeVibrato {
    GUITAR("guitarVibrato", VIBRATO, 0xeab0, .608, -.056, .668, .476, 0),
    WIDE("guitarVibratoWide", VIBRATO_WIDE, 0xeab1, .820, -.096, .908, .896, 0),
    SAW("vibratoSawtooth", VIBRATO_SAWTOOTH, 0xeabb, 2.992, -.068, 3.060, 1.060, 1.068),
    SAW_WIDE("vibratoSawtoothWide", VIBRATO_SAWTOOTH_WIDE, 0xeabc, 4, -.068, 4.060, 1.064, 1.064);

    private final String subtype;
    final Extension.Kind kind;
    final int code;
    final double advance, left, right, ascent, descent;

    NativeVibrato(String subtype, Extension.Kind kind, int code, double advance, double left, double right,
                  double ascent, double descent) {
        this.subtype = subtype;
        this.kind = kind;
        this.code = code;
        this.advance = advance;
        this.left = left;
        this.right = right;
        this.ascent = ascent;
        this.descent = descent;
    }

    static NativeVibrato kind(Extension.Kind kind) {
        return switch (kind) {
            case VIBRATO_WIDE -> WIDE;
            case VIBRATO_SAWTOOTH -> SAW;
            case VIBRATO_SAWTOOTH_WIDE -> SAW_WIDE;
            default -> GUITAR;
        };
    }

    static NativeVibrato glyph(int code) {
        return switch (code) {
            case 0xeab0 -> GUITAR;
            case 0xeab1 -> WIDE;
            case 0xeabb -> SAW;
            case 0xeabc -> SAW_WIDE;
            default -> null;
        };
    }

    private static NativeVibrato read(String subtype) {
        for (var pattern : values()) if (pattern.subtype.equals(subtype)) return pattern;
        return GUITAR;
    }

    record Style(double distance, boolean below, Offset aboveOffset, Offset belowOffset) {
        static Style read(Element styles) {
            double distance = 1;
            boolean below = false;
            Offset above = new Offset(0, -1), under = new Offset(0, 1);
            for (Element style : children(styles, "Style")) {
                double gap = decimal(style, "vibratoMinDistance", distance);
                if (gap >= 0 && Double.isFinite(gap)) distance = gap;
                below = number(style, "vibratoPlacement", below ? 1 : 0) == 1;
                above = NativeNotes.offset(style, "vibratoPosAbove", above);
                under = NativeNotes.offset(style, "vibratoPosBelow", under);
            }
            return new Style(distance, below, above, under);
        }

        void open(Element span, Time time, List<Direction> out, String number) {
            NativeVibrato pattern = NativeVibrato.read(text(span, "subtype"));
            String placement = text(span, "placement");
            boolean lower = placement.isBlank() ? below : placement.equals("below") || placement.equals("1");
            DirectionLine line = DirectionLine.PLAIN.withColor(NoteColors.nativeColor(span, NoteColors.BLACK));
            var extension = new Extension(pattern.kind, Extension.Action.START, number, Extension.PedalSign.DEFAULT, line);
            Element segment = children(span, "Segment").stream().findFirst().orElse(null);
            boolean automatic = segment == null || number(segment, "autoplace", 1) != 0;
            Offset offset = lower ? belowOffset : aboveOffset;
            if (segment != null && (has(segment, "offset") || has(segment, "pos"))) offset = NativeNotes.offset(segment);
            var position = new LabelPlacement(null, offset.y(), offset.x(), 0,
                    null, LabelPlacement.Vertical.BASELINE, lower, automatic, distance);
            out.add(new Direction(time, Mark.EXTENSION, new StyledText(""), lower, TextStyle.standard(Mark.WORDS),
                    -1, null, extension).positioned(position));
        }
    }
}
