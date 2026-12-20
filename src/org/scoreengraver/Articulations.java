package org.scoreengraver;

import java.util.List;
import java.util.Map;
import java.util.Set;
import static java.util.Map.entry;
import static org.scoreengraver.Scene.*;

/** Chord marks are fitted after the stems and beams of all voices in a measure are known. */
record Articulations(Set<String> marks, Chord chord, double x, double high, double low) {
    record Symbol(int code, double width, double ascent, double descent) {
        boolean ornament() { return code >= 0xe567; }
    }

    private static final Map<String, Symbol> SYMBOLS = Map.ofEntries(
            entry("accent", new Symbol(0xe4a0, 1.36, .98, 0)),
            entry("staccato", new Symbol(0xe4a2, .34, .34, 0)),
            entry("tenuto", new Symbol(0xe4a4, 1.35, .20, 0)),
            entry("staccatissimo", new Symbol(0xe4a6, .40, 1.18, .01)),
            entry("strong-accent", new Symbol(0xe4ac, .94, 1.02, .01)),
            entry("turn", new Symbol(0xe567, 1.84, .88, 0)),
            entry("inverted-turn", new Symbol(0xe568, 1.84, .88, 0)),
            entry("slashed-turn", new Symbol(0xe569, 1.84, 1.23, .36)),
            entry("vertical-turn", new Symbol(0xe56a, .88, 1.84, 0)),
            entry("inverted-vertical-turn", new Symbol(0xe56b, .88, 1.84, 0)),
            entry("inverted-mordent", new Symbol(0xe56c, 2.9, .98, 0)),
            entry("mordent", new Symbol(0xe56d, 2.92, 1.28, .30)),
            entry("long-inverted-mordent", new Symbol(0xe56e, 3.94, .98, 0)));

    static String placed(String mark, String side) {
        return switch (side) {
            case "above", "up" -> "above:" + mark;
            case "below", "down" -> "below:" + mark;
            default -> mark;
        };
    }

    private static final Symbol[] ORNAMENTS = new Symbol[8];
    static {
        for (Symbol s : SYMBOLS.values()) if (s.ornament()) ORNAMENTS[s.code - 0xe567] = s;
    }

    static Symbol ornament(int code) {
        return code >= 0xe567 && code <= 0xe56e ? ORNAMENTS[code - 0xe567] : null;
    }

    private boolean polyphonic(List<Chord> chords) {
        var note = chord.event();
        for (var other : chords) {
            var event = other.event();
            if (event.voice().equals(note.voice()) || !event.visible() || event.grace()) continue;
            if (event.onset().compareTo(note.onset()) <= 0
                    && event.onset().plus(event.duration()).compareTo(note.onset()) > 0) return true;
        }
        return false;
    }

    // Wide turns and mordents can span more than one rhythmic column.
    // Reuse the nearest clear row instead of building a staircase.
    private static double clearOrnaments(List<Ink> ink, int first, Symbol symbol, double left, int side, double edge) {
        double height = symbol.ascent + symbol.descent;
        for (int i = first; i < ink.size(); i++) {
            if (!(ink.get(i) instanceof Glyph g)) continue;
            Symbol other = ornament(g.code());
            if (other == null || g.x() >= left + symbol.width || g.x() + other.width <= left) continue;
            double near = side * g.y() - (side > 0 ? other.ascent : other.descent);
            double far = side * g.y() + (side > 0 ? other.descent : other.ascent);
            if (edge + height + .32 > near && edge < far + .32) {
                edge = far + .32;
                i = first - 1; // The new row may meet a previously cleared mark.
            }
        }
        return edge;
    }

    void draw(List<Ink> ink, int first, List<Chord> chords, double top) {
        int automatic = polyphonic(chords) ? -chord.direction() : chord.direction();
        double above = Math.min(top, high) - 1, below = Math.max(top + 4, low) + 1;
        for (String mark : marks) {
            int split = mark.indexOf(':');
            Symbol s = SYMBOLS.get(mark.substring(split + 1));
            if (s == null) continue;
            int side = split < 0 ? (s.ornament() ? -1 : automatic) : mark.startsWith("above:") ? -1 : 1;
            double left = x - s.width / 2;
            double edge = side < 0 ? -above : below;
            for (int i = first; i < ink.size(); i++) {
                Ink op = ink.get(i);
                double obstacle;
                if (op instanceof Line l && l.x() == l.endX()) {
                    // Even a narrow dot must clear its own stem on the stem side.
                    if (Math.abs(l.x() - x) > Math.max(.65, s.width / 2 + .15)) continue;
                    obstacle = Math.max(side * l.y(), side * l.endY());
                } else if (op instanceof Beam b) {
                    double start = Math.max(left, Math.min(b.x(), b.endX()));
                    double end = Math.min(left + s.width, Math.max(b.x(), b.endX()));
                    if (start > end) continue;
                    obstacle = Math.max(side * b.yAt(start), side * b.yAt(end)) + Math.max(0, side * b.thickness());
                } else if (op instanceof Glyph g) {
                    double radius = Notehead.radius(g.code());
                    boolean rest = g.rest();
                    if (radius == 0 && !rest && !g.flag()) continue;
                    if (g.x() > left + s.width || g.x() + Math.max(1.4, 2 * radius) * g.scale() < left) continue;
                    obstacle = side * g.y() + (radius > 0 ? .5 * g.scale() : g.reach(side));
                } else continue;
                edge = Math.max(edge, obstacle + .42);
            }
            if (s.ornament()) edge = clearOrnaments(ink, first, s, left, side, edge);
            double y = side * edge + (s.ornament() && side > 0 ? s.ascent : side * s.descent);
            ink.add(new Glyph(s.code + (side > 0 && !s.ornament() ? 1 : 0), left, y, 1));
            double next = edge + Math.max(1, s.ascent + s.descent + .36);
            if (side < 0) above = -next;
            else below = next;
        }
    }
}
