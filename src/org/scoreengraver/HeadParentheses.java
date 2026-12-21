package org.scoreengraver;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Zero groups belong to a single head. Positive groups are local to a native chord. */
public record HeadParentheses(boolean left, boolean right, int group) {
    static final HeadParentheses NONE = new HeadParentheses(false, false, 0);
    private static final HeadParentheses BOTH = new HeadParentheses(true, true, 0);
    static final int OPEN = 0xe0f5, CLOSE = 0xe0f6;
    static final double PAD = .74;

    static HeadParentheses musicXml(Element note) {
        for (Element head : children(note, "notehead"))
            if ("yes".equals(head.getAttribute("parentheses"))) return BOTH;
        return NONE;
    }

    static Map<Integer, HeadParentheses> groups(Element chord) {
        var groups = children(chord, "NoteParenGroup");
        if (groups.isEmpty()) return Map.of();
        var result = new java.util.HashMap<Integer, HeadParentheses>();
        for (int i = 0; i < groups.size(); i++) {
            var pair = new HeadParentheses(true, true, i + 1);
            for (Element notes : children(groups.get(i), "Notes"))
                for (Element index : children(notes, "NoteIdx"))
                    result.put(Integer.parseInt(index.getTextContent().strip()), pair);
        }
        return result;
    }

    static HeadParentheses nativeNote(Element note, HeadParentheses group) {
        if (group != null) return group;
        String side = text(note, "parentheses");
        if ("both".equals(side) || number(note, "ghost", 0) != 0) return BOTH;
        boolean left = side.equals("left"), right = side.equals("right");
        for (Element symbol : children(note, "Symbol")) {
            if (text(symbol, "visible").equals("0") || NativeSymbol.literalAttached(symbol)) continue;
            if (NativeSymbol.legacyParenthesis(symbol)) return BOTH;
            String name = text(symbol, "name");
            left |= name.equals("noteheadParenthesisLeft");
            right |= name.equals("noteheadParenthesisRight");
        }
        return left || right ? new HeadParentheses(left, right, 0) : NONE;
    }

    boolean present() { return left || right; }

    /** Fit around the positioned heads, including their accidentals and augmentation dots. */
    static final class Layout {
        private final Map<Integer, Bounds> groups = new LinkedHashMap<>();

        void add(Event note, Chord chord, Chord.Head h, double origin, double y) {
            var pair = note.style().parentheses();
            var bounds = groups.computeIfAbsent(pair.group == 0 ? -h.index() - 1 : pair.group,
                    key -> new Bounds(pair));
            double scale = note.headScale(), center = origin + h.offset();
            double radius = note.inkHeadRadius() * scale;
            double a = center - radius, b = center + radius;
            if (h.accidental() != 0) a = Math.min(a, origin + chord.left() + h.accidental());
            for (int i = 0; i < note.printedDots(); i++)
                b = Math.max(b, origin + h.dotX(chord, i) + note.style().placement().dot(i).x() + .4 * DotStyle.of(note).glyphScale(note));
            bounds.left = Math.min(bounds.left, a);
            bounds.right = Math.max(bounds.right, b);
            bounds.top = Math.min(bounds.top, y - .74 * scale);
            bounds.bottom = Math.max(bounds.bottom, y + .74 * scale);
            bounds.scale = Math.max(bounds.scale, scale);
        }

        void draw(List<Ink> ink, Bar bar, Chord chord, double x, double baseY) {
            for (Bounds bounds : groups.values()) {
                double y = (bounds.top + bounds.bottom) / 2;
                double half = (bounds.bottom - bounds.top) / 2;
                double left = bounds.left, right = bounds.right;
                // A displaced second shares the shaft. Neither parenthesis can pass through it.
                for (var h : chord.heads()) {
                    Event note = bar.events().get(h.index());
                    if (!note.visible()) continue;
                    var offset = note.style().placement().head();
                    if (Math.abs(y - baseY - h.y() - offset.y()) > half) continue;
                    double center = x + offset.x() + h.offset();
                    double radius = note.inkHeadRadius() * note.headScale();
                    left = Math.min(left, center - radius);
                    right = Math.max(right, center + radius);
                }
                // Individually enclosed thirds need shorter parentheses to keep their tips separate.
                for (Bounds other : groups.values()) {
                    if (bounds == other) continue;
                    double delta = y - (other.top + other.bottom) / 2;
                    double distance = Math.abs(delta);
                    if (distance < .9 * bounds.scale && delta > 0) {
                        left -= .5 * bounds.scale;
                        right += .5 * bounds.scale;
                    }
                    if (distance >= .9 * bounds.scale && distance < 1.5 * bounds.scale)
                        half = Math.min(half, distance * .46);
                }
                double sx = bounds.scale * .86, sy = half / .724;
                // Bravura's closing parenthesis starts .144 spaces before its origin.
                if (bounds.pair.left) ink.add(new Glyph(OPEN, left - .69 * bounds.scale, y, sx, false, sy));
                if (bounds.pair.right) ink.add(new Glyph(CLOSE, right + .45 * bounds.scale, y, sx, false, sy));
            }
        }

        private static final class Bounds {
            final HeadParentheses pair;
            double left = Double.POSITIVE_INFINITY, top = Double.POSITIVE_INFINITY;
            double right = Double.NEGATIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY, scale;
            Bounds(HeadParentheses pair) { this.pair = pair; }
        }
    }
}
