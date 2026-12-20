package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Move a stack of beam strips together when its inner edge crowds a sign. */
record BeamClearance(double x, double endX, double top, double bottom) {
    static List<BeamClearance> collect(List<Ink> ink, int first) {
        // Inline signatures are emitted immediately before this measure's heads.
        while (first > 0 && ink.get(first - 1) instanceof Glyph) first--;
        List<BeamClearance> signs = List.of();
        for (int i = first; i < ink.size(); i++) {
            if (!(ink.get(i) instanceof Glyph g)) continue;
            BeamClearance box = bounds(g);
            if (box == null) continue;
            if (signs.isEmpty()) signs = new ArrayList<>();
            signs.add(box);
        }
        return signs;
    }

    private static BeamClearance bounds(Glyph g) {
        if (g.noteAccidental()) {
            double gap = .14 * g.scale();
            return new BeamClearance(g.x(), g.x() + Accidental.advance(g.code()) * g.scale(),
                    g.y() - g.reach(-1) - gap, g.y() + g.reach(1) + gap);
        }
        return switch (g.code()) {
            case 0xe050 -> clef(g, 4.40, 2.64);
            case 0xe052 -> clef(g, 4.40, 3.52);
            case 0xe053 -> clef(g, 5.28, 2.64);
            case 0xe05c -> clef(g, 2.03, 2.03);
            case 0xe062 -> clef(g, 1.05, 2.54);
            case 0xe064 -> clef(g, 1.05, 2.98);
            case 0xe065 -> clef(g, 1.98, 2.54);
            default -> null;
        };
    }

    private static BeamClearance clef(Glyph g, double ascent, double descent) {
        return new BeamClearance(g.x(), g.x() + 2.8 * g.scale(),
                g.y() - (ascent + .14) * g.scale(), g.y() + (descent + .14) * g.scale());
    }

    static double fit(List<Ink> ink, List<BeamClearance> signs, int strips, int sign) {
        double lift = 0;
        for (var box : signs) {
            for (int j = strips; j < ink.size(); j++) {
                Beam b = (Beam) ink.get(j);
                double left = Math.max(box.x, Math.min(b.x(), b.endX()));
                double right = Math.min(box.endX, Math.max(b.x(), b.endX()));
                if (left >= right) continue;
                double inner = Math.max(sign * b.yAt(left), sign * b.yAt(right)) + sign * b.thickness();
                // Ignore signs belonging to a voice beyond the far side of the beam.
                if (inner <= sign * (box.top + box.bottom) / 2)
                    lift = Math.max(lift, inner - (sign > 0 ? box.top : -box.bottom));
            }
        }
        if (lift == 0) return 0;
        double dy = -sign * lift;
        for (int j = strips; j < ink.size(); j++) {
            Beam b = (Beam) ink.get(j);
            ink.set(j, new Beam(b.x(), b.y() + dy, b.endX(), b.endY() + dy, b.thickness(), b.stroke()));
        }
        return dy;
    }
}
