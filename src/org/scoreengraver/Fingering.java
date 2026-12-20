package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Expressions.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

/** Keep the fingering as readable text in the scene, then use its measured music signs for print. */
final class Fingering {
    private Fingering() {}

    private static final TextStyle STRING = new TextStyle(false, false, 1.6,
            new Enclosure(Enclosure.Shape.CIRCLE, .08, .1, 0));

    static void stringNumber(String text, String placement, Time time, List<Direction> out) {
        String value = text.strip();
        if (value.isEmpty()) return;
        // A string_number style already draws the circle.
        if (value.length() == 1) {
            String number = stringCaption(value.charAt(0));
            if (number != null) value = number;
        }
        boolean below = placement.equals("below") || placement.equals("down");
        out.add(new Direction(time, Mark.FINGERING, value, below, STRING));
    }

    static void musicXml(Element mark, Time time, List<Direction> out, int start) {
        String value = mark.getTextContent().strip();
        if (value.isEmpty()) return;
        String side = mark.getAttribute("placement");
        boolean lower = side.equals("below");
        if ("yes".equals(mark.getAttribute("alternate"))) value = "(" + value + ")";
        if ("yes".equals(mark.getAttribute("substitution"))) {
            // Substitutions refer to the previous finger on this note, never
            // one on a different chord member or a grace at the same beat.
            for (int i = out.size() - 1; i >= start; i--) {
                Direction before = out.get(i);
                if (before.mark() != Mark.FINGERING || before.style().enclosure().visible()
                        || !side.isBlank() && before.below() != lower) continue;
                lower = before.below();
                value = before.value() + (lower ? "‿" : "⁀") + value;
                out.set(i, new Direction(time, Mark.FINGERING, value, lower));
                return;
            }
            value = "-" + value;
        }
        out.add(new Direction(time, Mark.FINGERING, value, lower));
    }

    // Optical bounds in thousandths of an em, measured from the glyph origin.
    private record Sign(String name, char text, int code, int left, int right, int top, int bottom) {}
    private static final Sign[] SIGNS = {
        new Sign("0", '0', 0xed10, 20, 235, 251, -1),
        new Sign("1", '1', 0xed11, 20, 137, 254, 0),
        new Sign("2", '2', 0xed12, 20, 222, 253, -3),
        new Sign("3", '3', 0xed13, 20, 205, 252, 0),
        new Sign("4", '4', 0xed14, 20, 216, 253, 1),
        new Sign("5", '5', 0xed15, 20, 205, 258, 0),
        new Sign("TUpper", 'T', 0xed16, 20, 226, 250, 0),
        new Sign("PLower", 'p', 0xed17, -54, 272, 257, -153),
        new Sign("TLower", 't', 0xed18, 0, 151, 371, -7),
        new Sign("ILower", 'i', 0xed19, -13, 164, 385, -7),
        new Sign("MLower", 'm', 0xed1a, -8, 415, 257, -4),
        new Sign("ALower", 'a', 0xed1b, 0, 267, 258, -5),
        new Sign("CLower", 'c', 0xed1c, 0, 222, 261, -7),
        new Sign("XLower", 'x', 0xed1d, 0, 285, 262, -8),
        new Sign("ELower", 'e', 0xed1e, 0, 200, 261, -7),
        new Sign("OLower", 'o', 0xed1f, 0, 231, 261, -7),
        new Sign("SubstitutionAbove", '⁀', 0xed20, 0, 280, 365, 275),
        new Sign("SubstitutionBelow", '‿', 0xed21, 0, 280, -25, -115),
        new Sign("SubstitutionDash", '-', 0xed22, 0, 198, 142, 110),
        new Sign("MultipleNotes", '\0', 0xed23, 0, 158, 274, 0),
        new Sign("6", '6', 0xed24, 20, 216, 250, 0),
        new Sign("7", '7', 0xed25, 20, 217, 245, 0),
        new Sign("8", '8', 0xed26, 20, 212, 251, 0),
        new Sign("9", '9', 0xed27, 20, 216, 250, 0),
        new Sign("LeftParenthesis", '(', 0xed28, 1, 98, 274, -21),
        new Sign("RightParenthesis", ')', 0xed29, -9, 88, 272, -24),
        new Sign("LeftBracket", '[', 0xed2a, 0, 79, 269, -20),
        new Sign("RightBracket", ']', 0xed2b, -11, 68, 269, -20),
        new Sign("SeparatorMiddleDot", '·', 0xed2c, 23, 129, 175, 69),
        new Sign("SeparatorMiddleDotWhite", '◦', 0xed2d, 23, 129, 175, 69),
        new Sign("SeparatorSlash", '/', 0xed2e, 0, 162, 306, -66),
        new Sign("0Italic", '0', 0xed80, 10, 217, 244, -5),
        new Sign("1Italic", '1', 0xed81, 17, 176, 242, 0),
        new Sign("2Italic", '2', 0xed82, 17, 224, 244, -4),
        new Sign("3Italic", '3', 0xed83, 17, 209, 244, -5),
        new Sign("4Italic", '4', 0xed84, 17, 213, 242, 0),
        new Sign("5Italic", '5', 0xed85, 17, 223, 242, -5),
        new Sign("6Italic", '6', 0xed86, 17, 214, 244, -5),
        new Sign("7Italic", '7', 0xed87, 20, 216, 242, -3),
        new Sign("8Italic", '8', 0xed88, 17, 220, 244, -5),
        new Sign("9Italic", '9', 0xed89, 17, 214, 244, -5),
        new Sign("LeftParenthesisItalic", '(', 0xed8a, 0, 128, 274, -21),
        new Sign("RightParenthesisItalic", ')', 0xed8b, -29, 98, 272, -24),
        new Sign("LeftBracketItalic", '[', 0xed8c, 0, 127, 269, -20),
        new Sign("RightBracketItalic", ']', 0xed8d, -21, 108, 269, -20),
        new Sign("QLower", 'q', 0xed8e, 0, 249, 258, -138),
        new Sign("SLower", 's', 0xed8f, 0, 210, 262, -7)
    };
    private static final double SIZE = 4.5, UNIT = SIZE / 1000;
    private static final String CHARACTERS;
    private static final Sign[] BY_CODE = new Sign[0xed90 - 0xed10];
    static {
        var chars = new StringBuilder();
        for (Sign sign : SIGNS) {
            chars.append(sign.text);
            BY_CODE[sign.code - 0xed10] = sign;
        }
        CHARACTERS = chars.toString();
    }

    // A native score can also name these signs explicitly inside rich text
    // or attach a single symbol to a note. Reuse the same measured bounds.
    static void register(Map<String, InstrumentDirection.Symbol> target) {
        for (Sign sign : SIGNS)
            target.put("fingering" + sign.name, new InstrumentDirection.Symbol(sign.code,
                    (sign.right - sign.left) / 250.0, (sign.top - sign.bottom) / 250.0,
                    -sign.bottom / 250.0, sign.left / 250.0));
        for (int string = 0; string <= 13; string++) {
            int code = string < 10 ? 0xe833 + string : 0xe84a + string - 10;
            target.put("guitarString" + string, new InstrumentDirection.Symbol(code, 2.17, 2.16, 0, string == 13 ? .028 : 0));
        }
    }

    private static String stringCaption(int code) {
        if (code >= 0xe833 && code <= 0xe83c) return Integer.toString(code - 0xe833);
        if (code >= 0xe84a && code <= 0xe84d) return Integer.toString(code - 0xe84a + 10);
        return null;
    }

    static String caption(int code) {
        int index = code - 0xed10;
        if (index < 0 || index >= BY_CODE.length || BY_CODE[index] == null) return stringCaption(code);
        char text = BY_CODE[index].text;
        return text == '\0' ? "multiple notes" : Character.toString(text);
    }

    private record Part(Sign sign, double x) {}
    private record Run(List<Part> parts, double width, double ascent, double descent) {}

    private static Run shape(String text) {
        // Preserve searchable PDF text for ordinary numeric fingerings.
        if (text.isEmpty() || text.chars().allMatch(Character::isDigit)) return null;
        var parts = new ArrayList<Part>();
        double right = 0, top = 0, bottom = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int index = CHARACTERS.indexOf(c);
            Sign sign = index < 0 ? null : SIGNS[index];
            if (sign == null) return null;
            boolean arc = c == '⁀' || c == '‿';
            if (arc && (i == 0 || i + 1 == text.length())) return null;
            double x = arc ? right - sign.right * UNIT / 2 - .02 : right - sign.left * UNIT;
            parts.add(new Part(sign, x));
            right = arc ? right + .12 : x + sign.right * UNIT + .16;
            top = Math.max(top, sign.top * UNIT);
            bottom = Math.max(bottom, -sign.bottom * UNIT);
        }
        return new Run(parts, right - .16, top, bottom);
    }

    static boolean place(List<Ink> ink, List<Range> ranges, Direction d, double center, double top, double height) {
        if (d.style().enclosure().visible()) {
            var frame = TextFrame.measure(d.content(), d.style());
            double radius = d.style().enclosure().stroke() / 2;
            double x = center - frame.width() / 2;
            double limit = edge(ranges, x - radius, x + frame.width() + radius, d.below(), top, height);
            double y = d.below() ? limit + .42 + radius : limit - .42 - radius - frame.height();
            ink.add(new Label(Mark.FINGERING, d.content(), x, y + frame.ascent(), d.style()));
            ranges.add(new Range(x - radius, x + frame.width() + radius, y - radius, y + frame.height() + radius));
            return true;
        }
        if (Metronome.contains(d.value())) {
            double width = 0;
            for (int i = 0; i < d.value().length(); i++) {
                var sign = InstrumentDirection.glyph(d.value().charAt(i));
                width += sign == null ? .92 : (sign.width() + 2 * Math.max(0, sign.left())) * Metronome.SIZE / 4;
            }
            double ascent = Math.max(1.25, Metronome.ascent(d.value()));
            double descent = Math.max(.23, InstrumentDirection.descent(d.value()));
            double x = center - width / 2;
            double limit = edge(ranges, x - .25, x + width + .25, d.below(), top, height);
            double y = d.below() ? limit + .42 + ascent : limit - .42 - descent;
            ink.add(new Label(Mark.FINGERING, d.content(), x, y, d.style()));
            ranges.add(new Range(x, x + width, y - ascent, y + descent));
            return true;
        }
        Run run = shape(d.value());
        if (run == null || !d.content().runs().isEmpty() || d.style().hasExplicitAppearance()) return false;
        double x = center - run.width / 2;
        double limit = edge(ranges, x - .25, x + run.width + .25, d.below(), top, height);
        double y = d.below() ? limit + .42 + run.ascent : limit - .42 - run.descent;
        ink.add(new Label(Mark.FINGERING, d.content(), x, y, d.style()));
        ranges.add(new Range(x, x + run.width, y - run.ascent, y + run.descent));
        return true;
    }

    static boolean draw(Drawing drawing, String text, double x, double y) {
        Run run = shape(text);
        if (run == null) return false;
        var type = new Drawing.Type(Drawing.Face.MUSIC, SIZE, false, false);
        for (Part part : run.parts)
            drawing.text(Character.toString(part.sign.code), x + part.x, y, Align.LEFT, type, false);
        return true;
    }
}
