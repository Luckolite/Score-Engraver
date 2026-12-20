package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import static org.scoreengraver.Score.*;

/** Place the signs and dots of simultaneous voices after the heads have moved. */
final class VoiceMarks {
    private VoiceMarks() {}

    private record Positioned(Chord chord, Chord.Head head, Event note, double x, double y, boolean separate) {}
    private record Sign(double y, String name, Offset offset) {}
    private record Dot(double x, double y) {}

    // Keep the second spelling beside its own head. Use the chord's existing
    // sign columns so enclosures and ledger-line padding retain their space.
    static double splitOffset(Bar bar, List<Chord> chords, List<Integer> column, int index) {
        double right = Double.NEGATIVE_INFINITY;
        for (int j = 0; j < index; j++) {
            var prior = chords.get(column.get(j));
            for (var head : prior.heads()) {
                var note = bar.events().get(head.index());
                if (!note.visible()) continue;
                double x = prior.shift() + note.style().placement().headX() + head.offset();
                right = Math.max(right, x + Chord.STANDARD_RADIUS + Chord.signClearance(note, head.y(), bar));
            }
        }
        var chord = chords.get(column.get(index));
        double left = Double.POSITIVE_INFINITY;
        for (var head : chord.heads()) {
            if (head.accidental() == 0) continue;
            var note = bar.events().get(head.index());
            left = Math.min(left, note.style().placement().headX() + chord.left() + head.accidental() + note.sign().offset().x());
        }
        return right + .28 - left;
    }

    static void resolve(Bar bar, List<Chord> chords, List<Integer> column, BitSet separate) {
        boolean marked = false;
        for (int i : column) {
            for (var h : chords.get(i).heads()) {
                var e = bar.events().get(h.index());
                if (e.visible() && !e.accidental().isEmpty() || e.printedDots() > 0) marked = true;
            }
        }
        if (!marked) return;

        List<Positioned> notes = new ArrayList<>();
        double left = 0;
        for (int i : column) {
            var c = chords.get(i);
            for (var h : c.heads()) {
                var e = bar.events().get(h.index());
                if (!e.visible()) continue;
                var p = e.style().placement();
                double x = c.shift() + p.headX() + h.offset();
                notes.add(new Positioned(c, h, e, x, p.headY() + h.y(), separate.get(i)));
                left = Math.min(left, x);
            }
        }

        var signs = new HashSet<Sign>();
        var lanes = new Accidentals.Columns();
        double accidentalOffsetReserve = 0;
        var offsets = new HashMap<Integer, Double>();
        // Prefer a written enclosure when voices share the same sign.
        notes.sort(Comparator.comparingDouble(Positioned::y).thenComparingDouble(n -> -n.note.sign().width())
                .thenComparingDouble(n -> -n.x));
        for (var n : notes) {
            if (n.separate || n.note.accidental().isEmpty()) continue;
            var sign = new Sign(n.y, n.note.accidental(), n.note.sign().offset());
            // The glyph origin is relative to its own chord. All voices use
            // a common left edge, including a displaced second in a chord.
            double origin = n.x - n.head.offset() + n.chord.left();
            double dx = signs.add(sign) ? left + lanes.place(n.y + n.note.sign().offset().y(), n.note.sign(), Chord.signClearance(n.note, n.y, bar)) - origin : 0;
            if (dx != 0) accidentalOffsetReserve = Math.max(accidentalOffsetReserve, -n.note.sign().offset().x());
            offsets.put(n.head.index(), dx);
        }

        // A dot column belongs to the entire attack. Align it to the
        // rightmost head, including any displaced note in another voice.
        double dotColumn = 0;
        for (var n : notes) {
            double radius = n.note.printedHeadRadius();
            if (n.note.headWidthFactor() > 1) radius *= n.note.headScale();
            DotStyle style = DotStyle.of(n.note);
            dotColumn = Math.max(dotColumn, n.x + (style.authored() ? n.note.inkHeadRadius() * n.note.headScale()
                    + style.gap() * n.chord.size() : radius + .36));
            if (n.head.dotShift() > 0 && n.note.printedDots() > 0)
                dotColumn = Math.max(dotColumn, n.x - n.head.offset() + n.head.dotX(n.chord, 0));
        }
        var dots = new ArrayList<Dot>();
        for (int index : column) {
            var chord = chords.get(index);
            var heads = new ArrayList<Chord.Head>(chord.heads().size());
            double after = 0;
            for (var h : chord.heads()) {
                var note = bar.events().get(h.index());
                double dx = 0, y = h.dotY();
                if (!h.shared() && note.printedDots() > 0) {
                    var p = note.style().placement();
                    double x = chord.shift() + p.headX() + h.dotX(chord, 0);
                    DotStyle style = DotStyle.of(note);
                    double advance = style.authored() ? style.advance() * chord.size() : Chord.DOT_ADVANCE;
                    if (p.dots().isEmpty()) {
                        dx = Math.max(0, dotColumn - x);
                        while (occupied(dots, x + dx, y + p.headY(), note.printedDots(), advance))
                            y += p.dotSide().step(chord.direction());
                    }
                    for (int dot = 0; dot < note.printedDots(); dot++)
                        dots.add(new Dot(x + dx + advance * dot + p.dot(dot).x(), y + p.headY() + p.dot(dot).y()));
                    double bearing = style.authored() ? x + dx - Chord.STANDARD_RADIUS * chord.size()
                            + style.extent(note.printedDots(), chord.size(), note.headScale())
                            : chord.right() + chord.shift() + p.headX() + h.dotShift() + dx
                            + Chord.dotReserve(note) + Chord.DOT_ADVANCE * note.printedDots();
                    after = Math.max(after, bearing);
                }
                heads.add(new Chord.Head(h.index(), h.offset(), h.y(), offsets.getOrDefault(h.index(), h.accidental()),
                        h.dotShift() + dx, y, h.shared()));
            }
            chords.set(index, chord.withMarks(heads, lanes.width() - left + accidentalOffsetReserve, after));
        }
    }

    private static boolean occupied(List<Dot> dots, double x, double y, int count, double advance) {
        for (var dot : dots)
            if (Math.abs(dot.y - y) < .5 && dot.x > x - .5 && dot.x < x + advance * count) return true;
        return false;
    }
}
