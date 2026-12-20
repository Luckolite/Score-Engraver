package org.scoreengraver;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Native technique and tempo instructions share the ordinary text-span geometry. */
enum NativeInstructionLine {
    LET_RING("LetRing", "letRing", "let ring", true, true, TabStyle.MarkFamily.LET_RING),
    PALM_MUTE("PalmMute", "palmMute", "P.M.", true, true, TabStyle.MarkFamily.PALM_MUTE),
    HARMONIC_MARK("HarmonicMark", "harmonicMark", "", false, false, TabStyle.MarkFamily.HARMONIC_MARK),
    RASGUEADO("Rasgueado", "rasgueado", "rasg", false, false, TabStyle.MarkFamily.RASGUEADO),
    TEMPO_CHANGE("GradualTempoChange", "tempoChange", "", false, true, null);

    private final String type, prefix, words;
    private final boolean below, styled;
    private final TabStyle.MarkFamily visibility;

    NativeInstructionLine(String type, String prefix, String words, boolean below, boolean styled,
                        TabStyle.MarkFamily visibility) {
        this.type = type;
        this.prefix = prefix;
        this.words = words;
        this.below = below;
        this.styled = styled;
        this.visibility = visibility;
    }

    static Map<String, Style> read(Element styles) {
        var result = new HashMap<String, Style>();
        for (var kind : values()) result.put(kind.type, kind.profile(styles));
        return Map.copyOf(result);
    }

    private Style profile(Element styles) {
        boolean tempo = this == TEMPO_CHANGE;
        DirectionLine.Defaults line = tempo ? new DirectionLine.Defaults("dashed", 1.9, .15, 6, 9)
                : new DirectionLine.Defaults("dashed", .6, .11, 5, 5);
        TextStyle font = TextStyle.standard(Mark.WORDS).withSize(tempo ? 2.4 : 2)
                .withFlags(tempo, false).withFamilies(List.of("Edwin"));
        StyledText text = new StyledText(words);
        boolean lower = below;
        int endHook = tempo ? 0 : 3;
        double distance = tempo ? .5 : this == HARMONIC_MARK ? .1 : .7;
        Offset above = tempo ? new Offset(0, -2) : null;
        Offset under = tempo ? new Offset(0, 3) : null;
        if (styled) {
            line = line.read(styles, prefix);
            for (Element style : children(styles, "Style")) {
                font = NativeText.font(style, prefix + "Font", font, false);
                if (has(style, prefix + "Text")) text = NativeText.read(style, prefix + "Text", font);
                lower = number(style, prefix + "Placement", lower ? 1 : 0) == 1;
                endHook = number(style, prefix + "EndHookType", endHook);
                double gap = decimal(style, prefix + "MinDistance", distance);
                if (gap >= 0 && Double.isFinite(gap)) distance = gap;
                if (tempo) {
                    above = NativeNotes.offset(style, prefix + "PosAbove", above);
                    under = NativeNotes.offset(style, prefix + "PosBelow", under);
                }
            }
        }
        return new Style(this, line, font, text, lower, endHook, distance, above, under);
    }

    record Style(NativeInstructionLine kind, DirectionLine.Defaults line, TextStyle font, StyledText words,
                 boolean below, int endHook, double distance, Offset aboveOffset, Offset belowOffset) {
        boolean shows(TabStyle.Visibility visibility) { return kind.visibility == null || visibility.shows(kind.visibility); }

        void open(Element span, Time time, List<Direction> out, String number) {
            String placement = text(span, "placement");
            boolean lower = placement.isBlank() ? below : placement.equals("below") || placement.equals("1");
            DirectionLine stroke = line.line(span, lower, false, endHook).withColor(NoteColors.nativeColor(span, font.argb()));
            TextStyle opening = NativeText.font(span, "beginTextFont", font, false);
            StyledText label = has(span, "beginText") ? NativeText.read(span, "beginText", opening) : words;
            var continuation = NativeText.read(span, "continueText", NativeText.font(span, "continueTextFont", opening, false), opening);
            var ending = NativeText.read(span, "endText", NativeText.font(span, "endTextFont", opening, false), opening);
            var labels = new Extension.LineText(continuation, ending, number(span, "lineVisible", 1) != 0);
            var extension = new Extension(Extension.Kind.NATIVE_TEXT,
                    Extension.Action.START, number, Extension.PedalSign.DEFAULT, stroke, labels);
            Element segment = children(span, "Segment").stream().findFirst().orElse(null);
            boolean positioned = segment != null && (has(segment, "offset") || has(segment, "pos"));
            boolean automatic = segment == null || number(segment, "autoplace", 1) != 0;
            Offset local = positioned ? NativeNotes.offset(segment) : lower ? belowOffset : aboveOffset;
            boolean tempo = kind == TEMPO_CHANGE;
            var position = new LabelPlacement(null, local == null ? null : local.y(), local == null ? 0 : local.x(), 0,
                    null, tempo ? LabelPlacement.Vertical.BASELINE : LabelPlacement.Vertical.MIDDLE,
                    lower, automatic, distance);
            out.add(new Direction(time, Mark.EXTENSION, label, lower, opening, -1, null, extension).positioned(position));
        }
    }
}
