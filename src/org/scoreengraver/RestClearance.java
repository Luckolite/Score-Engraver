package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Resolve automatic rest rows against the actual final shaft and beam geometry. */
final class RestClearance {
    private RestClearance() {}

    static double shift(List<Ink> ink, int first, int start, int end, Glyph rest, int direction, double spacing, List<Notation.Stem> bridges) {
        var boxes = new ArrayList<BeamClearance>();
        boxes.add(BeamClearance.bounds(rest, true));
        for (int i = start; i < end; i++)
            if (ink.get(i) instanceof Glyph dot && dot.code() == 0xe1e7)
                boxes.add(BeamClearance.bounds(dot, true));
        int outside = bridgeDirection(bridges, boxes, direction);
        double shift = 0, previous;
        do {
            previous = shift;
            for (var box : boxes) {
                shift = clear(ink, first, start, end, box, outside, spacing, shift, !bridges.isEmpty());
                for (Notation.Stem stem : bridges) {
                    if (stem.direction() == outside || !crosses(stem, box, shift)) continue;
                    // The shaft reaches toward the other staff. Place the
                    // rest outside its base independently of final staff spacing.
                    shift = outside > 0 ? Math.floor((stem.base() - box.bottom()) / spacing) * spacing
                            : Math.ceil((stem.base() - box.top()) / spacing) * spacing;
                }
            }
        } while (shift != previous);
        return shift;
    }

    private static boolean crosses(Notation.Stem stem, BeamClearance box, double shift) {
        if (box.x() >= stem.axis() + stem.width() / 2 || box.endX() <= stem.axis() - stem.width() / 2)
            return false;
        return stem.direction() > 0 ? box.top() + shift < stem.base() : box.bottom() + shift > stem.base();
    }

    private static int bridgeDirection(List<Notation.Stem> stems, List<BeamClearance> boxes, int direction) {
        for (Notation.Stem stem : stems)
            for (var box : boxes)
                if (crosses(stem, box, 0)) return -stem.direction();
        return direction;
    }

    private static double clear(List<Ink> ink, int first, int start, int end, BeamClearance box,
                                int direction, double spacing, double shift, boolean crossStaff) {
        for (int i = first; i < ink.size(); i++) {
            if (i >= start && i < end) continue;
            Ink item = ink.get(i);
            double top, bottom;
            if (item instanceof Line line && line.stem()) {
                if (box.x() >= line.x() + line.thickness() / 2 || box.endX() <= line.x() - line.thickness() / 2) continue;
                top = Math.min(line.y(), line.endY());
                bottom = Math.max(line.y(), line.endY());
            } else if (item instanceof Beam beam) {
                double left = Math.max(box.x(), Math.min(beam.x(), beam.endX()));
                double right = Math.min(box.endX(), Math.max(beam.x(), beam.endX()));
                if (left >= right) continue;
                double a = beam.yAt(left), b = beam.yAt(right);
                top = Math.min(a, b) + Math.min(0, beam.thickness());
                bottom = Math.max(a, b) + Math.max(0, beam.thickness());
            } else if (item instanceof Glyph glyph && glyph.flag()) {
                if (box.x() >= VoiceClearance.flagRight(glyph) || box.endX() <= glyph.x()) continue;
                top = glyph.y() - glyph.reach(-1);
                bottom = glyph.y() + glyph.reach(1);
            } else if (item instanceof Glyph glyph && (glyph.rest() || crossStaff && (Notehead.radius(glyph.code()) > 0
                    || glyph.noteAccidental() || glyph.code() == 0xe1e7))) {
                BeamClearance other = BeamClearance.bounds(glyph, true);
                if (box.x() >= other.endX() || box.endX() <= other.x()) continue;
                top = other.top();
                bottom = other.bottom();
            } else continue;
            if (box.top() + shift >= bottom || box.bottom() + shift <= top) continue;
            shift = direction > 0 ? Math.floor((top - box.bottom()) / spacing) * spacing
                    : Math.ceil((bottom - box.top()) / spacing) * spacing;
        }
        return shift;
    }
}
