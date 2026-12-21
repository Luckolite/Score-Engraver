package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;

/** Keep written slur handles while separating freely attached tips from nearby ties. */
final class SlurTieClearance {
    private SlurTieClearance() {}

    static Curve fit(Curve original, List<Ink> obstacles, double size) {
        double outward = Math.copySign(.1 * size, original.leftLift() + original.rightLift());
        double clearance = .075 * size;
        for (int total = 1; total <= 20; total++) {
            // Prefer a balanced displacement at equal total movement.
            for (int imbalance = total % 2; imbalance <= total; imbalance += 2) {
                int first = (total - imbalance) / 2, last = total - first;
                Curve candidate = candidate(original, obstacles, outward * first, outward * last, clearance);
                if (candidate != null) return candidate;
                if (first != last) {
                    candidate = candidate(original, obstacles, outward * last, outward * first, clearance);
                    if (candidate != null) return candidate;
                }
            }
        }
        return null;
    }

    private static Curve candidate(Curve original, List<Ink> obstacles, double start, double end, double clearance) {
        double span = original.endX() - original.x(), rise = end - start;
        // Translate each cubic control with its own tip, preserving the
        // authored handle relative to that tip rather than changing the arch.
        Curve moved = new Curve(original.kind(), original.x(), original.y() + start, original.endX(), original.endY() + end,
                original.leftLift() - rise * original.arm() / span,
                original.rightLift() + rise * original.rightArm() / span,
                original.thickness(), original.stroke(), original.explicitArm(), original.explicitRightArm(),
                original.strokeWidth(), original.argb());
        if (CurveGeometry.overlaps(obstacles, moved, clearance)) return null;
        for (Ink item : obstacles)
            if (CurveGeometry.intersectsRhythmOutline(moved, item)
                    && !CurveGeometry.intersectsRhythmOutline(original, item)) return null;
        return moved;
    }
}
