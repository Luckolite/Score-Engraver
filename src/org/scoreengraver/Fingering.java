package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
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
    private record Sign(int code, int left, int right, int top, int bottom) {}
    private static final String CHARACTERS = "012345Tptimacxeo⁀‿-";
    private static final Sign[] SIGNS = {
        new Sign(0xed10, 20, 235, 251, -1), new Sign(0xed11, 20, 137, 254, 0),
        new Sign(0xed12, 20, 222, 253, -3), new Sign(0xed13, 20, 205, 252, 0),
        new Sign(0xed14, 20, 216, 253, 1), new Sign(0xed15, 20, 205, 258, 0),
        new Sign(0xed16, 20, 226, 250, 0), new Sign(0xed17, -54, 272, 257, -153),
        new Sign(0xed18, 0, 151, 371, -7), new Sign(0xed19, -13, 164, 385, -7),
        new Sign(0xed1a, -8, 415, 257, -4), new Sign(0xed1b, 0, 267, 258, -5),
        new Sign(0xed1c, 0, 222, 261, -7), new Sign(0xed1d, 0, 285, 262, -8),
        new Sign(0xed1e, 0, 200, 261, -7), new Sign(0xed1f, 0, 231, 261, -7),
        new Sign(0xed20, 0, 280, 365, 275), new Sign(0xed21, 0, 280, -25, -115),
        new Sign(0xed22, 0, 198, 142, 110)
    };
    private static final double SIZE = 4.5, UNIT = SIZE / 1000;
    private static final Sign LEFT = new Sign(0xed28, 1, 98, 274, -21);
    private static final Sign RIGHT = new Sign(0xed29, -9, 88, 272, -24);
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
            Sign sign = c == '(' ? LEFT : c == ')' ? RIGHT : index < 0 ? null : SIGNS[index];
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
