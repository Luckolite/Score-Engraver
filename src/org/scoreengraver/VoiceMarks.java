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
    private record Dot(double x, double y, double radius) {}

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
        AccidentalSpacing spacing = AccidentalSpacing.of(chord.event());
        return right + (spacing.authored() ? spacing.noteGap() : .28) - left;
    }

    static double clearSplitSigns(Bar bar, Chord chord, Chord moving, Scene.Glyph flag, double dx) {
        for (Chord.Head head : chord.heads()) {
            if (head.accidental() == 0) continue;
            Event note = bar.events().get(head.index());
            var sign = note.sign();
            var placement = note.style().placement();
            double size = note.headScale();
            double y = head.y() + placement.headY() + chord.event().style().placement().chord().y() + sign.offset().y();
            double left = chord.origin(0) + placement.headX() + chord.left() + head.accidental() + sign.offset().x();
            double right = left + sign.width(AccidentalSpacing.of(note)) * size;
            if (flag != null && y + sign.inkReach(1) * size > flag.y() - flag.reach(-1)
                    && y - sign.inkReach(-1) * size < flag.y() + flag.reach(1)
                    && flag.x() + dx < right && VoiceClearance.flagRight(flag) + dx > left)
                dx = right + .12 - flag.x();
            for (Chord.Head other : moving.heads()) {
                Event movingNote = bar.events().get(other.index());
                if (!movingNote.visible()) continue;
                var movingPlacement = movingNote.style().placement();
                double otherY = other.y() + movingPlacement.headY() + moving.event().style().placement().chord().y();
                double headRadius = .55 * movingNote.headScale();
                if (otherY + headRadius < y - sign.inkReach(-1) * size
                        || otherY - headRadius > y + sign.inkReach(1) * size) continue;
                double otherX = moving.origin(0) + movingPlacement.headX() + other.offset();
                double radius = movingNote.inkHeadRadius() * movingNote.headScale();
                if (otherX + dx - radius < right && otherX + dx + radius > left)
                    dx = right + radius + .12 - otherX;
            }
        }
        return dx;
    }

    static double clearMovingSigns(Bar bar, Chord moving, Scene.Glyph flag, double dx) {
        for (Chord.Head head : moving.heads()) {
            if (head.accidental() == 0) continue;
            Event note = bar.events().get(head.index());
            var sign = note.sign();
            var placement = note.style().placement();
            double size = note.headScale();
            double y = head.y() + placement.headY() + moving.event().style().placement().chord().y() + sign.offset().y();
            if (y + sign.inkReach(1) * size <= flag.y() - flag.reach(-1)
                    || y - sign.inkReach(-1) * size >= flag.y() + flag.reach(1)) continue;
            double left = moving.origin(0) + placement.headX() + moving.left() + head.accidental() + sign.offset().x();
            double right = left + sign.width(AccidentalSpacing.of(note)) * size;
            if (left + dx < VoiceClearance.flagRight(flag) && right + dx > flag.x())
                dx = VoiceClearance.flagRight(flag) + .12 - left;
        }
        return dx;
    }

    static void resolve(Bar bar, List<Chord> chords, List<Integer> column, BitSet separate, List<Scene.Glyph> flags) {
        boolean marked = false, signed = false;
        for (int i : column) {
            for (var h : chords.get(i).heads()) {
                var e = bar.events().get(h.index());
                signed |= e.visible() && !e.accidental().isEmpty();
                marked |= signed || e.printedDots() > 0;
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

        List<AccidentalHeads.Obstacle> obstacles = List.of();
        if (signed) for (var n : notes) {
            var obstacle = AccidentalHeads.obstacle(n.note, n.chord.direction(), n.x, n.y);
            if (obstacle != null) {
                if (obstacles.isEmpty()) obstacles = new ArrayList<>();
                obstacles.add(obstacle);
            }
        }
        var signs = new HashSet<Sign>();
        AccidentalSpacing spacing = AccidentalSpacing.of(chords.get(column.get(0)).event());
        var lanes = new Accidentals.Columns(spacing);
        double accidentalOffsetReserve = 0;
        var offsets = new HashMap<Integer, Double>();
        // Prefer a written enclosure when voices share the same sign.
        notes.sort(Comparator.comparingDouble(Positioned::y).thenComparingDouble(n -> -n.note.sign().width(spacing))
                .thenComparingDouble(n -> -n.x));
        for (var n : notes) {
            if (n.separate || n.note.accidental().isEmpty()) continue;
            var sign = new Sign(n.y, n.note.accidental(), n.note.sign().offset());
            // The glyph origin is relative to its own chord. All voices use
            // a common left edge, including a displaced second in a chord.
            double origin = n.x - n.head.offset() + n.chord.left();
            double y = n.y + n.note.sign().offset().y();
            double clearance = AccidentalHeads.clearance(obstacles, n.note, y, left, 1, Chord.signClearance(n.note, n.y, bar));
            double dx = signs.add(sign) ? left + lanes.place(y, n.note.sign(), clearance) - origin : 0;
            if (dx != 0) accidentalOffsetReserve = Math.max(accidentalOffsetReserve, -n.note.sign().offset().x());
            offsets.put(n.head.index(), dx);
        }

        // A dot column belongs to the entire attack. Align it to the
        // rightmost head, including any displaced note in another voice.
        double dotColumn = 0;
        for (var n : notes) {
            double radius = n.note.printedHeadRadius();
            DotStyle style = DotStyle.of(n.note);
            boolean contour = style.authored() || n.note.inkHeadRadius() > Notehead.NORMAL.inkRadius(4) + .02
                    || n.note.headScale() > 1.02;
            dotColumn = Math.max(dotColumn, n.x + (contour ? n.note.inkHeadRadius() * n.note.headScale()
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
                    boolean contour = chord.dotOrigin() > 0;
                    double advance = contour ? style.advance() * chord.size() : Chord.DOT_ADVANCE;
                    double radius = .2 * style.glyphScale(note);
                    if (p.dots().isEmpty()) {
                        double required = dotColumn;
                        for (var flag : flags)
                            if (VoiceClearance.flagOverlap(flag, y + p.headY() + chord.event().style().placement().chord().y(), radius))
                                required = Math.max(required, VoiceClearance.flagRight(flag) + .1);
                        dx = Math.max(0, required - x);
                        double step = p.dotSide().step(chord.direction()) * bar.pitchedSpacing();
                        y = clearRow(dots, x + dx, y + p.headY(), note.printedDots(), advance, radius, step) - p.headY();
                    }
                    for (int dot = 0; dot < note.printedDots(); dot++)
                        dots.add(new Dot(x + dx + advance * dot + p.dot(dot).x(), y + p.headY() + p.dot(dot).y(), radius));
                    double bearing = contour ? x + dx - Chord.STANDARD_RADIUS * chord.size()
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

    private static double clearRow(List<Dot> dots, double x, double y, int count,
                                   double advance, double radius, double step) {
        double right = x + advance * (count - 1) + 2 * radius;
        double previous;
        do {
            previous = y;
            for (var dot : dots) {
                if (dot.x + 2 * dot.radius + .1 <= x || dot.x >= right + .1) continue;
                y = DotRows.clear(y, radius, dot.y, dot.radius, step);
            }
        } while (y != previous);
        return y;
    }
}
