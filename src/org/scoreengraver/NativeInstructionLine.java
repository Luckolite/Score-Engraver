package org.scoreengraver;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import org.scoreengraver.StyledText.NativeScale.Scope;
import static org.scoreengraver.Xml.*;

/** Native technique and tempo instructions share the ordinary text-span geometry. */
enum NativeInstructionLine {
    LET_RING("LetRing", "letRing", "let ring", true, true, TabStyle.MarkFamily.LET_RING),
    PALM_MUTE("PalmMute", "palmMute", "P.M.", true, true, TabStyle.MarkFamily.PALM_MUTE),
    HARMONIC_MARK("HarmonicMark", "harmonicMark", "", false, false, TabStyle.MarkFamily.HARMONIC_MARK),
    RASGUEADO("Rasgueado", "rasgueado", "rasg", false, false, TabStyle.MarkFamily.RASGUEADO),
    TEMPO_CHANGE("GradualTempoChange", "tempoChange", "", false, true, null),
    TEXT_LINE("TextLine", "textLine", "", false, true, null);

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

    static boolean ordinary(String id) { return id.startsWith(TEXT_LINE.type + ":"); }
    static boolean systemText(String id) { return id.startsWith(TEMPO_CHANGE.type + ":"); }

    static double endInset(String id) {
        return id.startsWith(TEXT_LINE.type + ":") || id.startsWith(TEMPO_CHANGE.type + ":") ? 1.65 : 1.4;
    }

    static String sourceType(String id) {
        for (var kind : values()) if (id.startsWith(kind.type + ":")) return kind.type;
        return "TextLine";
    }

    static Map<String, Style> read(Element styles) {
        var result = new HashMap<String, Style>();
        for (var kind : values()) result.put(kind.type, kind.profile(styles));
        return Map.copyOf(result);
    }

    private Style profile(Element styles) {
        boolean tempo = this == TEMPO_CHANGE, generic = this == TEXT_LINE;
        DirectionLine.Defaults line = tempo ? new DirectionLine.Defaults("dashed", 1.9, .15, 6, 9)
                : generic ? DirectionLine.Defaults.PLAIN : new DirectionLine.Defaults("dashed", .6, .11, 5, 5);
        TextStyle font = TextStyle.standard(Mark.WORDS).withSize(tempo ? 2.4 : 2)
                .withFlags(tempo, false).withFamilies(List.of("Edwin"));
        StyledText text = new StyledText(words);
        boolean lower = below;
        Scope scope = tempo ? Scope.SCORE : Scope.STAFF;
        int endHook = tempo || generic ? 0 : 3;
        double distance = tempo ? .5 : this == HARMONIC_MARK ? .1 : .7;
        Offset above = tempo ? new Offset(0, -2) : generic ? new Offset(0, -1) : null;
        Offset under = tempo ? new Offset(0, 3) : generic ? new Offset(0, 1) : null;
        LabelPlacement.Vertical vertical = tempo ? LabelPlacement.Vertical.BASELINE : LabelPlacement.Vertical.MIDDLE;
        if (styled) {
            line = line.read(styles, prefix);
            for (Element style : children(styles, "Style")) {
                font = NativeText.font(style, prefix + "Font", font, false);
                scope = NativeTextSizing.scope(style, prefix, tempo ? Scope.SCORE : Scope.STAFF);
                if (has(style, prefix + "Text")) text = NativeText.styleField(style, prefix + "Text", font);
                lower = number(style, prefix + "Placement", lower ? 1 : 0) == 1;
                endHook = number(style, prefix + "EndHookType", endHook);
                double gap = decimal(style, prefix + "MinDistance", distance);
                if (gap >= 0 && Double.isFinite(gap)) distance = gap;
                if (tempo || generic) {
                    above = NativeNotes.offset(style, prefix + "PosAbove", above);
                    under = NativeNotes.offset(style, prefix + "PosBelow", under);
                }
                vertical = vertical(text(style, prefix + (tempo ? "Align" : "TextAlign")), vertical);
            }
        }
        return new Style(this, line, font, text, lower, endHook, distance, above, under, vertical, scope);
    }

    private static LabelPlacement.Vertical vertical(String align, LabelPlacement.Vertical fallback) {
        String[] parts = align.split(",");
        if (parts.length < 2) return fallback;
        return switch (parts[1].strip()) {
            case "baseline" -> LabelPlacement.Vertical.BASELINE;
            case "center", "middle" -> LabelPlacement.Vertical.MIDDLE;
            case "top" -> LabelPlacement.Vertical.TOP;
            case "bottom" -> LabelPlacement.Vertical.BOTTOM;
            default -> fallback;
        };
    }

    record Style(NativeInstructionLine kind, DirectionLine.Defaults line, TextStyle font, StyledText words,
                 boolean below, int endHook, double distance, Offset aboveOffset, Offset belowOffset,
                 LabelPlacement.Vertical vertical, Scope scope) {
        boolean shows(TabStyle.Visibility visibility, boolean tablature) {
            return (kind != HARMONIC_MARK || tablature) && (kind.visibility == null || visibility.shows(kind.visibility));
        }

        void open(Element span, Time time, List<Direction> out, String number) {
            String placement = text(span, "placement");
            boolean lower = placement.isBlank() ? below : placement.equals("below") || placement.equals("1");
            DirectionLine stroke = line.line(span, lower, false, endHook).withColor(NoteColors.nativeColor(span, font.argb()));
            TextStyle opening = NativeText.font(span, "beginFont", font, false);
            StyledText label = has(span, "beginText") ? NativeText.styleField(span, "beginText", opening) : words;
            TextStyle continuedFont = NativeText.font(span, "continueFont", font, false);
            StyledText continuation;
            if (has(span, "continueText")) continuation = NativeText.styleField(span, "continueText", continuedFont, opening);
            else if (words.value().isBlank() || !words.runs().isEmpty() || continuedFont.equals(opening)) continuation = words;
            else continuation = new StyledText(words.value(), List.of(new StyledText.Run(words.value(), continuedFont)));
            var ending = NativeText.styleField(span, "endText", NativeText.font(span, "endFont", font, false), opening);
            label = label.nativeScope(scope);
            var labels = new Extension.LineText(continuation.nativeScope(scope), ending.nativeScope(scope), number(span, "lineVisible", 1) != 0);
            var extension = new Extension(Extension.Kind.NATIVE_TEXT,
                    Extension.Action.START, number, Extension.PedalSign.DEFAULT, stroke, labels);
            Offset offset = lower ? belowOffset : aboveOffset;
            var alignment = NativeInstructionLine.vertical(text(span, "beginTextAlign"), vertical);
            var fallback = new LabelPlacement(null, offset == null ? null : offset.y(), offset == null ? 0 : offset.x(), 0,
                    null, alignment, lower, true, distance);
            var positions = NativeLinePositions.extension(span, fallback, 0);
            out.add(new Direction(time, Mark.EXTENSION, label, lower, opening, -1, null, extension.withNativePositions(positions))
                    .positioned(positions.segment(0).position()));
        }
    }
}
