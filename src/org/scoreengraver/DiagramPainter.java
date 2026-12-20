package org.scoreengraver;

import static org.scoreengraver.Drawing.*;
import static org.scoreengraver.FretDiagram.*;
import static org.scoreengraver.Scene.*;

/** Guitar diagrams use the same staff-space paths in every output format. */
final class DiagramPainter {
    private DiagramPainter() {}

    static void draw(Drawing pen, Diagram box) {
        FretDiagram frame = box.frame();
        double left = box.x() - frame.gridWidth() / 2;
        double right = left + frame.gridWidth();
        double padding = DegreeStack.padding(box.stacks());
        double top = box.top() + frame.gridTop(box.name()) + 2 * padding;
        double bottom = top + frame.gridHeight();
        if (!box.name().isBlank())
            HarmonyLayout.draw(pen, box.name(), box.x(), box.top() + HarmonyLayout.ASCENT + padding, Align.CENTER, box.stacks());
        // Rotate only the fretboard. Chord names, position numbers and fingers stay upright.
        if (frame.horizontal()) {
            pen.rotate(left, bottom, -Math.PI / 2);
            grid(pen, frame, 0, 0);
            pen.restore();
        } else grid(pen, frame, left, top);
        if (frame.firstFret() > 1) {
            String number = Integer.toString(frame.firstFret());
            Type type = new Type(1.17, false, false);
            if (frame.horizontal()) pen.text(number, left + FRET / 2, bottom + 1.32, Align.CENTER, type, false);
            else pen.text(number, left - .4, top + .82, Align.RIGHT, type, false);
        }
        for (Dot d : frame.dots()) {
            if (d.finger().isBlank()) continue;
            double size = Math.min(.95, .72 / TextMetrics.ems(d.finger()));
            double x = frame.horizontal() ? right + .65 : left + d.string() * STRING;
            double y = frame.horizontal() ? bottom - d.string() * STRING + .32 * size : bottom + .94;
            pen.text(d.finger(), x, y, Align.CENTER, new Type(size, false, false), false);
        }
    }

    private static void grid(Drawing pen, FretDiagram frame, double left, double top) {
        double right = left + frame.stringSpan(), bottom = top + frame.fretSpan();
        for (int row = 0; row <= frame.rows(); row++) {
            double y = top + row * FRET;
            pen.segment(left - .04, y, right + .04, y, row == 0 && frame.firstFret() == 1 ? .27 : .08);
        }
        for (int i = 0; i < frame.markers().size(); i++) {
            double x = left + i * STRING, y = top - .65;
            pen.segment(x, top, x, bottom, .08);
            switch (frame.markers().get(i)) {
                case OPEN -> capsule(pen, x, x, y, .23, false);
                case MUTED -> {
                    pen.segment(x - .22, y - .22, x + .22, y + .22, .1);
                    pen.segment(x - .22, y + .22, x + .22, y - .22, .1);
                }
                case NONE -> { }
            }
        }
        for (Barre b : frame.barres())
            capsule(pen, left + b.left() * STRING, left + b.right() * STRING, top + (b.fret() - .5) * FRET, .25, true);
        for (Dot d : frame.dots()) {
            double x = left + d.string() * STRING;
            capsule(pen, x, x, top + (d.fret() - .5) * FRET, .29, true);
        }
    }

    // A barre is a dot extended horizontally between two string centers.
    private static void capsule(Drawing pen, double left, double right, double y, double r, boolean fill) {
        double k = .55228475 * r;
        pen.begin("FretDiagram", fill ? 0 : .09, fill, false);
        pen.move(left, y - r);
        if (right > left) pen.line(right, y - r);
        pen.cubic(right + k, y - r, right + r, y - k, right + r, y);
        pen.cubic(right + r, y + k, right + k, y + r, right, y + r);
        if (right > left) pen.line(left, y + r);
        pen.cubic(left - k, y + r, left - r, y + k, left - r, y);
        pen.cubic(left - r, y - k, left - k, y - r, left, y - r);
        pen.close();
        pen.end();
    }
}
