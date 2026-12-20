package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Resolve automatic rest rows against the actual final shaft and beam geometry. */
final class RestClearance {
    private RestClearance() {}

    static double shift(List<Ink> ink, int first, int start, int end, Glyph rest, int direction, double spacing) {
        var boxes = new ArrayList<BeamClearance>();
        boxes.add(BeamClearance.bounds(rest, true));
        for (int i = start; i < end; i++)
            if (ink.get(i) instanceof Glyph dot && dot.code() == 0xe1e7)
                boxes.add(BeamClearance.bounds(dot, true));
        double shift = 0, previous;
        do {
            previous = shift;
            for (var box : boxes) shift = clear(ink, first, start, end, box, direction, spacing, shift);
        } while (shift != previous);
        return shift;
    }

    private static double clear(List<Ink> ink, int first, int start, int end, BeamClearance box,
                                int direction, double spacing, double shift) {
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
            } else if (item instanceof Glyph glyph && glyph.rest()) {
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
