package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import org.scoreengraver.Score.Extension.PedalSign;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Score.Extension.Action.*;
import static org.scoreengraver.Score.Extension.Kind.*;
import static org.scoreengraver.Xml.*;

/** Normalize direction and note endpoints before splitting spans at system breaks. */
final class ExtensionReader {
    private ExtensionReader() {}

    private static void add(List<Direction> out, Time time, Extension.Kind kind, Extension.Action action,
                            String number, boolean below, Direction label) {
        add(out, time, new Extension(kind, action, number), below, label);
    }

    private static void add(List<Direction> out, Time time, Extension extension, boolean below, Direction label) {
        var content = label == null ? new StyledText("") : label.content();
        var style = label == null ? TextStyle.standard(Mark.WORDS) : label.style();
        out.add(new Direction(time, Mark.EXTENSION, content, below, style, -1, null, extension));
    }

    static void musicXml(Element item, Time time, String placement, List<Direction> out, int first) {
        String type = item.getAttribute("type"), number = item.getAttribute("number");
        if (item.getTagName().equals("dashes") || item.getTagName().equals("bracket")) {
            if (!type.equals("start") && !type.equals("stop")) return;
            Direction label = null;
            if (type.equals("start") && out.size() > first) {
                var last = out.get(out.size() - 1);
                if (last.mark() == Mark.WORDS || last.mark() == Mark.EXPRESSION)
                    label = out.remove(out.size() - 1);
            }
            boolean opening = type.equals("start");
            var kind = item.getTagName().equals("bracket") ? BRACKET : DASHES;
            var span = new Extension(kind, opening ? START : END, number, PedalSign.DEFAULT,
                    DirectionLine.read(item, opening));
            add(out, time, span, placement.equals("below"), label);
            return;
        }
        boolean line = item.getAttribute("line").equals("yes");
        boolean sign = item.hasAttribute("sign") ? item.getAttribute("sign").equals("yes") : !line;
        boolean below = !placement.equals("above");
        switch (type) {
            case "start", "sostenuto" -> {
                if (!line && !sign) return;
                boolean abbreviated = item.getAttribute("abbreviated").equals("yes");
                PedalSign mark = !sign ? PedalSign.NONE : type.equals("sostenuto")
                        ? abbreviated ? PedalSign.S : PedalSign.SOST
                        : abbreviated ? PedalSign.P : PedalSign.PED;
                var kind = !line ? PEDAL_SIGNS : sign ? PEDAL : PEDAL_HOOK;
                add(out, time, new Extension(kind, START, number, mark, DirectionLine.pedal(below, !sign).withColor(NoteColors.color(item, NoteColors.BLACK))), below, null);
            }
            case "resume" -> add(out, time, new Extension(PEDAL_HOOK, RESUME, number,
                    PedalSign.NONE, DirectionLine.pedal(below, false).withColor(NoteColors.color(item, NoteColors.BLACK))), below, null);
            case "discontinue" -> add(out, time, PEDAL, DISCONTINUE, number, below, null);
            case "stop" -> {
                var mark = !item.hasAttribute("sign") && !item.hasAttribute("line") ? PedalSign.DEFAULT
                        : sign ? PedalSign.LIFT : PedalSign.NONE;
                add(out, time, new Extension(PEDAL, END, number, mark), below, null);
            }
            case "change" -> add(out, time, PEDAL, CHANGE, number, below, null);
        }
    }

    static void trill(Time time, boolean below, List<Direction> out, int color, double scale, double distanceDelta) {
        var extension = new Extension(TRILL, SINGLE, "", PedalSign.DEFAULT, DirectionLine.PLAIN.withColor(color));
        add(out, time, extension.withAppearance(new Extension.SymbolAppearance(scale, distanceDelta)), below, null);
    }

    static void ornaments(Element group, Time time, List<Direction> out, double noteScale) {
        Element trill = children(group, "trill-mark").stream().filter(ExtensionReader::printed).findFirst().orElse(null);
        for (Element wave : children(group, "wavy-line")) {
            if (!printed(wave)) continue;
            String number = wave.getAttribute("number");
            switch (wave.getAttribute("type")) {
                case "start" -> {
                    boolean below = "below".equals((trill == null ? wave : trill).getAttribute("placement"));
                    int color = NoteColors.color(wave, trill == null ? NoteColors.BLACK : NoteColors.color(trill, NoteColors.BLACK));
                    var extension = new Extension(trill == null ? WAVE : TRILL, START, number,
                            PedalSign.DEFAULT, DirectionLine.PLAIN.withColor(color));
                    if (trill != null) extension = extension.withAppearance(new Extension.SymbolAppearance(
                            MarkAppearance.fontScale(trill, 1) * noteScale, 0));
                    add(out, time, extension.withSigns(OrnamentSigns.following(trill, wave)), below, null);
                    trill = null;
                }
                case "stop" -> add(out, time, TRILL, END, number, false, null);
            }
        }
        if (trill != null) add(out, time, new Extension(TRILL, SINGLE, "", PedalSign.DEFAULT,
                        DirectionLine.PLAIN.withColor(NoteColors.color(trill, NoteColors.BLACK)))
                        .withAppearance(new Extension.SymbolAppearance(MarkAppearance.fontScale(trill, 1) * noteScale, 0))
                        .withSigns(OrnamentSigns.following(trill)),
                "below".equals(trill.getAttribute("placement")), null);
    }

    private static boolean printed(Element item) {
        return !"no".equals(item.getAttribute("print-object"));
    }

    static void closeNative(Extension.Kind family, Time time, List<Direction> out, String number) {
        add(out, time, family, END, number, false, null);
    }

    static void openNative(Extension.Kind family, Element span, Time time, List<Direction> out, String number,
                           Directions.NativeStyle defaults) {
        String placement = text(span, "placement");
        boolean below = placement.isEmpty() ? family == PEDAL : placement.equals("below");
        if (family == PEDAL) {
            var kind = number(span, "lineVisible", 1) == 0 ? PEDAL_SIGNS
                    : number(span, "beginHookType", 0) != 0 ? PEDAL_HOOK : PEDAL;
            add(out, time, new Extension(kind, START, number, PedalSign.DEFAULT,
                    defaults.pedals().line(span, below, true)), below, null);
            return;
        }
        if (family == TRILL) {
            var kind = text(span, "subtype").equals("prallprall") ? WAVE : TRILL;
            add(out, time, new Extension(kind, START, number, PedalSign.DEFAULT,
                    DirectionLine.PLAIN.withColor(NoteColors.nativeColor(span, NoteColors.BLACK))), below, null);
            return;
        }
        var style = defaults.lines().line(span, below);
        var kind = style.stroke().solid() ? SOLID : DASHES;
        var base = TextStyle.standard(Mark.WORDS);
        var label = new Direction(time, Mark.WORDS, NativeText.read(span, "beginText", base), below, base, -1, null);
        var words = new Extension.LineText(NativeText.read(span, "continueText", base),
                NativeText.read(span, "endText", base), number(span, "lineVisible", 1) != 0);
        add(out, time, new Extension(kind, START, number, PedalSign.DEFAULT, style, words), below, label);
    }
}
