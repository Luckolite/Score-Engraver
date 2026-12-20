package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.Event;

/** Fit bends beside the fret or notehead. Every stroke belongs to one written attack. */
final class BendLayout {
    private BendLayout() {}

    private static final double STEP = 1.55;

    static double tabInset(int fret) { return .35 + .46 * Integer.toString(fret).length(); }

    private static double inset(Event note, boolean tab) {
        if (tab) return tabInset(note.style().fret().number());
        return 1.05 + .55 * note.printedDots();
    }

    static double reserve(Event note, boolean tab) {
        var levels = note.style().bend().levels();
        return inset(note, tab) + STEP * (levels.size() - 1) + 1;
    }

    static void place(List<Ink> ink, Event note, boolean tab, double x, double y, double top) {
        var levels = note.style().bend().levels();
        double base = y - .65;
        double peak = Math.min(y, top) - 2.15;
        double at = x + inset(note, tab);
        double start = base;
        for (int i = 0; i < levels.size(); i++) {
            double level = levels.get(i);
            if (i == 0 && level == 0) continue;
            boolean up = i == 0 || level > levels.get(i - 1);
            double end = i == 0 ? at : at + STEP;
            double target = up ? Math.min(peak, start - 1.25) : level == 0 ? base : (start + base) / 2;
            ink.add(new BendStroke(at, start, end, target, up ? Bend.label(level, false) : ""));
            start = target;
            at = end;
        }
        if (levels.size() == 1) ink.add(new BendStroke(at, start, at + 1, start, ""));
    }

    static void draw(Drawing out, BendStroke b) {
        double dx = b.endX() - b.x(), dy = b.endY() - b.y();
        out.begin("bend", .12, false, false);
        out.move(b.x(), b.y());
        if (b.angled()) {
            out.line((b.x() + b.endX()) / 2, b.corner());
            out.line(b.endX(), b.endY());
            out.end();
            return;
        }
        if (dx == 0 || dy == 0) out.line(b.endX(), b.endY());
        else out.cubic(b.x() + dx * .55, b.y(), b.endX(), b.y() + dy * .25, b.endX(), b.endY());
        out.end();
        if (dy == 0) return;
        double back = b.endY() - Math.copySign(.58, dy);
        out.begin("bend-tip", 0, true, false);
        out.move(b.endX(), b.endY());
        out.line(b.endX() - .27, back);
        out.line(b.endX() + .27, back);
        out.close();
        out.end();
        if (!b.label().isEmpty())
            out.text(b.label(), b.endX(), b.endY() + (dy > 0 ? 1.38 : -.37), Align.CENTER, new Drawing.Type(1.45, false, false), false);
    }
}
