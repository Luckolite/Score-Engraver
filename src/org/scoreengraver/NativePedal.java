package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import org.scoreengraver.StyledText.NativeScale.Scope;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Xml.*;

/** Native pedal typography, inherited notation styles and authored fragment positions. */
final class NativePedal {
    private NativePedal() {}

    private static final String PED = "\ue650";
    private static final String RELEASE = "\ue655";
    private static final String REPEATED = "\ue676\ue650\ue677";
    private static final StyledText EMPTY = new StyledText("");

    record Style(DirectionLine.Defaults line, TextStyle font, StyledText begin, StyledText hookBegin,
                 StyledText repeated, StyledText hookRepeated, StyledText ending, StyledText rosette,
                 double scale, double distance, boolean below, Offset aboveOffset, Offset belowOffset, Scope scope) {
        static Style read(Element styles) {
            var line = DirectionLine.Defaults.PEDAL.read(styles, "pedal");
            TextStyle font = TextStyle.standard(Mark.WORDS).withSize(2).withFamilies(List.of("Edwin"));
            StyledText begin = new StyledText(PED), hookBegin = EMPTY, repeated = new StyledText(REPEATED),
                    hookRepeated = EMPTY, ending = EMPTY, rosette = new StyledText(RELEASE);
            double scale = 1, distance = .7;
            boolean below = true;
            Scope scope = Scope.STAFF;
            Offset above = new Offset(0, -1), under = new Offset(0, 2.5);
            for (Element style : children(styles, "Style")) {
                font = NativeText.font(style, "pedalFont", font, false);
                scope = NativeTextSizing.scope(style, "pedal", Scope.STAFF);
                begin = inherited(style, "pedalText", font, begin);
                hookBegin = inherited(style, "pedalHookText", font, hookBegin);
                repeated = inherited(style, "pedalContinueText", font, repeated);
                hookRepeated = inherited(style, "pedalContinueHookText", font, hookRepeated);
                ending = inherited(style, "pedalEndText", font, ending);
                rosette = inherited(style, "pedalRosetteEndText", font, rosette);
                double value = has(style, "pedalMusicalSymbolsScale") ? decimal(style, "pedalMusicalSymbolsScale", scale)
                        : decimal(style, "pedalMusicalSymbolSize", 10 * scale) / 10;
                if (value > 0 && Double.isFinite(value)) scale = value;
                value = decimal(style, "pedalMinDistance", distance);
                if (value >= 0 && Double.isFinite(value)) distance = value;
                below = number(style, "pedalPlacement", below ? 1 : 0) == 1;
                above = NativeNotes.offset(style, "pedalPosAbove", above);
                under = NativeNotes.offset(style, "pedalPosBelow", under);
            }
            return new Style(line, font, begin, hookBegin, repeated, hookRepeated, ending, rosette,
                    scale, distance, below, above, under, scope);
        }

        private static StyledText inherited(Element style, String name, TextStyle font, StyledText fallback) {
            return has(style, name) ? NativeText.styleField(style, name, font) : fallback;
        }

        private StyledText label(Element item, String name, String fontPrefix, TextStyle opening, StyledText fallback) {
            TextStyle local = NativeText.font(item, fontPrefix, font, false);
            if (has(item, name)) return NativeText.styleField(item, name, local, opening);
            if (fallback.value().isBlank() || !fallback.runs().isEmpty() || local.equals(opening)) return fallback;
            return new StyledText(fallback.value(), List.of(new StyledText.Run(fallback.value(), local)));
        }

        void open(Element span, Time time, List<Direction> out, String number) {
            String placement = text(span, "placement");
            boolean lower = placement.isBlank() ? below : placement.equals("below") || placement.equals("1");
            boolean hooked = number(span, "beginHookType", 0) != 0;
            boolean visible = number(span, "lineVisible", 1) != 0;
            Extension.Kind kind = !visible ? Extension.Kind.PEDAL_SIGNS : hooked ? Extension.Kind.PEDAL_HOOK : Extension.Kind.PEDAL;
            DirectionLine stroke = line.line(span, lower, true, 0).withColor(NoteColors.nativeColor(span, font.argb()));
            TextStyle openingFont = NativeText.font(span, "beginFont", font, false);
            StyledText opening = label(span, "beginText", "beginFont", openingFont, hooked ? hookBegin : begin);
            StyledText continuation = label(span, "continueText", "continueFont", openingFont, hooked ? hookRepeated : repeated);
            StyledText end = label(span, "endText", "endFont", openingFont, visible ? ending : rosette);
            opening = opening.nativeScope(scope);
            var words = new Extension.LineText(continuation.nativeScope(scope), end.nativeScope(scope), visible);
            var extension = new Extension(kind, Extension.Action.START, number, Extension.PedalSign.DEFAULT, stroke, words)
                    .withAppearance(new Extension.SymbolAppearance(scale, 0));
            Offset offset = lower ? belowOffset : aboveOffset;
            var fallback = new LabelPlacement(null, offset.y(), offset.x(), 0, null,
                    LabelPlacement.Vertical.BASELINE, lower, true, distance);
            var positions = NativeLinePositions.extension(span, fallback, (lower ? -1 : 1) * stroke.width() / 2);
            out.add(new Direction(time, Mark.EXTENSION, opening, lower, openingFont, -1, null, extension.withNativePositions(positions))
                    .positioned(positions.segment(0).position()));
        }
    }

    /** Linked diagonal pedal changes at a system opening print a short incoming fragment. */
    static java.util.Set<String> linkedDownbeatEnds(Score score) {
        var openings = new java.util.HashMap<String, Direction>();
        for (var staff : score.staves()) for (var bar : staff) for (var direction : bar.directions()) {
            var e = direction.extension();
            if (e != null && e.kind().family() == Extension.Kind.PEDAL && e.action() == Extension.Action.START
                    && e.nativePositions().fallback() != null && e.text().visible()) openings.put(e.number(), direction);
        }
        if (openings.isEmpty()) return java.util.Set.of();
        var result = new java.util.HashSet<String>();
        for (var staff : score.staves()) for (var bar : staff) {
            var directions = bar.directions();
            for (int i = 0; i < directions.size(); i++) {
                Direction stop = directions.get(i);
                var e = stop.extension();
                if (e == null || e.kind().family() != Extension.Kind.PEDAL || e.action() != Extension.Action.END
                        || !stop.time().equals(Time.ZERO)) continue;
                Direction opening = openings.get(e.number());
                if (opening == null) continue;
                var line = opening.extension().line();
                var continuation = opening.extension().nativePositions().continuation();
                for (int j = i + 1; j < directions.size(); j++) {
                    Direction next = directions.get(j);
                    if (!next.time().equals(stop.time())) break;
                    if (joins(opening, line, continuation, next)) { result.add(e.number()); break; }
                }
            }
        }
        return java.util.Set.copyOf(result);
    }

    static boolean linkedClose(Direction d, java.util.Set<String> linked) {
        var e = d.extension();
        return e != null && e.kind().family() == Extension.Kind.PEDAL && e.action() == Extension.Action.END
                && linked.contains(e.number());
    }

    static boolean joins(Direction opening, DirectionLine line, Extension.NativePosition position, Direction next) {
        var e = next.extension();
        return e != null && e.kind() == Extension.Kind.PEDAL_HOOK && e.action() == Extension.Action.START
                && next.below() == opening.below() && e.line().start().inset() > 0 && !line.end().arrow()
                && e.line().start().equals(line.end()) && e.line().stroke().equals(line.stroke())
                && e.line().width() == line.width() && e.line().argb() == line.argb()
                && java.util.Objects.equals(position, e.nativePositions().segment(0));
    }

    private record Part(String text, TextStyle style, InstrumentDirection.Symbol symbol,
                        double width, double ascent, double descent, double sx, double sy, double baselineShift) {
        static Part text(String value, TextStyle style) {
            double size = style.printedSize();
            double shift = style.baselineShift();
            return new Part(value, style, null, TextMetrics.instrumentEms(value) * size * (style.bold() ? 1.1 : 1),
                    Math.max(0, TextMetrics.inkAscent(value) * size - shift),
                    Math.max(0, Math.max(.04, TextMetrics.inkDescent(value)) * size + shift), 0, 0, 0);
        }

        static Part music(InstrumentDirection.Symbol symbol, TextStyle style, double scale) {
            // Native pedal captions use their full musical-symbol size. These
            // bearings retain the narrower native Ped. and taller parentheses.
            double horizontal = switch (symbol.code()) {
                case 0xe650 -> 3.928 / 4.076;
                case 0xe676, 0xe677 -> .923;
                case 0xe655 -> 1.894 / 1.8;
                default -> 1;
            };
            double vertical = switch (symbol.code()) {
                case 0xe650 -> 2.222 / 2.252;
                case 0xe676, 0xe677 -> 2.574 / 2.308;
                case 0xe655 -> 1.894 / 1.8;
                default -> 1;
            };
            double shift = switch (symbol.code()) {
                case 0xe650 -> .063;
                case 0xe676, 0xe677 -> .147;
                case 0xe655 -> .055;
                default -> 0;
            };
            horizontal *= scale;
            vertical *= scale;
            shift = shift * scale + 4 * scale * style.script().musicOffset;
            return new Part("", style, symbol, symbol.width() * horizontal,
                    (symbol.height() - symbol.descent()) * vertical - shift,
                    symbol.descent() * vertical + shift, horizontal, vertical, shift);
        }

        void draw(List<Ink> ink, double x, double baseline) {
            if (symbol == null) {
                if (style.script() == TextStyle.Script.NONE) ink.add(new Label(Mark.EXTENSION, text, x, baseline, style));
                else ink.add(new Label(Mark.EXTENSION, new StyledText(text, List.of(new StyledText.Run(text, style))), x, baseline, style));
            } else ink.add(new Glyph(symbol.code(), x - symbol.left() * sx, baseline + baselineShift, sx, false, sy, style.argb()));
        }
    }

    record Measured(List<Part> parts, double width, double ascent, double descent, double bearing, double gap) {
        boolean empty() { return parts.isEmpty(); }

        void draw(List<Ink> ink, double x, double baseline) {
            double cursor = x + bearing;
            for (Part part : parts) {
                part.draw(ink, cursor, baseline);
                cursor += part.width;
            }
        }
    }

    static Measured measure(StyledText content, TextStyle font, double scale) {
        if (content.value().isBlank()) return new Measured(List.of(), 0, 0, 0, 0, 0);
        var runs = content.runs().isEmpty() ? List.of(new StyledText.Run(content.value(), font)) : content.runs();
        var parts = new ArrayList<Part>();
        for (var run : runs) {
            String value = run.text();
            int at = 0;
            while (at < value.length()) {
                int code = value.codePointAt(at);
                var symbol = InstrumentDirection.glyph(code);
                if (symbol != null) {
                    parts.add(Part.music(symbol, run.style(), scale));
                    at += Character.charCount(code);
                } else {
                    int end = at + Character.charCount(code);
                    while (end < value.length() && InstrumentDirection.glyph(value.codePointAt(end)) == null)
                        end += Character.charCount(value.codePointAt(end));
                    parts.add(Part.text(value.substring(at, end), run.style()));
                    at = end;
                }
            }
        }
        double width = 0, ascent = 0, descent = 0;
        for (Part part : parts) {
            width += part.width;
            ascent = Math.max(ascent, part.ascent);
            descent = Math.max(descent, part.descent);
        }
        boolean pedal = content.value().equals(PED);
        return new Measured(parts, width, ascent, descent, pedal ? -.5 * scale : 0, pedal ? 0 : .5);
    }
}
