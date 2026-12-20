package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Score.*;

/** Broaden an accidental lane only where neighboring exceptional notehead ink reaches into it. */
final class AccidentalHeads {
    private AccidentalHeads() {}

    record Obstacle(double left, double top, double bottom) {}

    static Obstacle obstacle(Event note, int direction, double x, double y) {
        if (!note.visible() || note.step() == null || note.style().head() == Notehead.NONE
                || note.inkHeadRadius() <= Notehead.NORMAL.inkRadius(4) + .02 && note.headScale() <= 1.02) return null;
        int code = note.style().head().glyph(note.headValue(), direction);
        double vertical = note.headScale() * Notehead.opticalScaleForGlyph(code);
        return new Obstacle(x - note.inkHeadRadius() * note.headScale(),
                y - Notehead.verticalReach(code, -1) * vertical, y + Notehead.verticalReach(code, 1) * vertical);
    }

    static double clearance(List<Obstacle> obstacles, Event note, double y, double left, double scale, double standard) {
        if (obstacles.isEmpty()) return standard;
        double signScale = note.headScale();
        double top = y - note.sign().inkReach(-1) * signScale;
        double bottom = y + note.sign().inkReach(1) * signScale;
        double clearance = standard;
        for (Obstacle obstacle : obstacles) {
            if (top >= obstacle.bottom() + .08 || bottom <= obstacle.top() - .08) continue;
            clearance = Math.max(clearance, (left - obstacle.left()) / scale - Chord.STANDARD_RADIUS);
        }
        return clearance;
    }
}
