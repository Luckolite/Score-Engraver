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
        double padding = DegreeStack.padding(box.stacks());
        double top = box.top() + frame.gridTop(box.name()) + 2 * padding;
        if (!box.name().isBlank())
            HarmonyLayout.draw(pen, box.name(), box.x(), box.top() + HarmonyLayout.ASCENT + padding, Align.CENTER, box.stacks());
        // Only the board, its number and fingering follow diagram magnification.
        if (frame.scale() != 1) {
            pen.scale(left, top, frame.scale());
            left = top = 0;
        }
        double right = left + frame.gridWidth() / frame.scale();
        double bottom = top + frame.gridHeight() / frame.scale();
        // Rotate only the fretboard. Chord names, position numbers and fingers stay upright.
        if (frame.horizontal()) {
            pen.rotate(left, bottom, -Math.PI / 2);
            grid(pen, frame, 0, 0);
            pen.restore();
        } else grid(pen, frame, left, top);
        String number = frame.legend().position();
        if (!number.isBlank()) {
            Type type = new Type(1.17, false, false);
            if (frame.horizontal()) pen.text(number, left + frame.fretCenter(1),
                    frame.legend().right() ? top - .45 : bottom + 1.32, Align.CENTER, type, false);
            else if (frame.legend().right()) pen.text(number, right + .4, top + frame.fretCenter(1) + .36, Align.LEFT, type, false);
            else pen.text(number, left - .4, top + frame.fretCenter(1) + .36, Align.RIGHT, type, false);
        }
        for (Dot d : frame.dots()) {
            if (d.finger().isBlank()) continue;
            double size = Math.min(.95, .72 / TextMetrics.ems(d.finger()));
            double x = frame.horizontal() ? right + .65 : left + d.string() * frame.geometry().stringGap();
            double y = frame.horizontal() ? bottom - d.string() * frame.geometry().stringGap() + .32 * size : bottom + .94;
            pen.text(d.finger(), x, y, Align.CENTER, new Type(size, false, false), false);
        }
        if (frame.scale() != 1) pen.restore();
    }

    private static void grid(Drawing pen, FretDiagram frame, double left, double top) {
        double right = left + frame.stringSpan(), bottom = top + frame.fretSpan();
        for (int row = 0; row <= frame.rows(); row++) {
            double y = row == 0 ? top : top + frame.nutInset() + row * frame.geometry().fretGap();
            pen.segment(left - .04, y, right + .04, y, row == 0 ? frame.topRule() : .08);
        }
        for (int i = 0; i < frame.markers().size(); i++) {
            double x = left + i * frame.geometry().stringGap(), y = top - frame.markerOffset();
            pen.segment(x, top, x, bottom, .08);
            double radius = frame.markerRadius();
            switch (frame.markers().get(i)) {
                case OPEN -> capsule(pen, x, x, y, radius, false);
                case MUTED -> {
                    String mark = frame.legend().unplayed();
                    if (mark.equalsIgnoreCase("x")) {
                        pen.segment(x - radius, y - radius, x + radius, y + radius, .1);
                        pen.segment(x - radius, y + radius, x + radius, y - radius, .1);
                    } else if (!mark.isBlank()) {
                        double size = Math.min(1.05, .69 / TextMetrics.ems(mark));
                        pen.text(mark, x, y + .3 * size, Align.CENTER, new Type(Face.SANS, size, false, false), false);
                    }
                }
                case NONE -> { }
            }
        }
        for (Barre b : frame.barres())
            capsule(pen, left + b.left() * frame.geometry().stringGap(), left + b.right() * frame.geometry().stringGap(),
                    top + frame.fretCenter(b.fret()), frame.geometry().dotDiameter() * .425, true);
        for (Dot d : frame.dots()) {
            double x = left + d.string() * frame.geometry().stringGap();
            double y = top + frame.fretCenter(d.fret());
            double r = frame.geometry().dotDiameter() / 2;
            switch (d.shape()) {
                case ROUND -> capsule(pen, x, x, y, r, true);
                case CROSS -> {
                    pen.begin("FretCross", .48 * r, false, false);
                    pen.move(x - .8 * r, y - .8 * r);
                    pen.line(x + .8 * r, y + .8 * r);
                    pen.move(x - .8 * r, y + .8 * r);
                    pen.line(x + .8 * r, y - .8 * r);
                    pen.end();
                }
                case SQUARE -> {
                    pen.begin("FretSquare", .38 * r, false, false);
                    pen.move(x - .83 * r, y - .83 * r);
                    pen.line(x + .83 * r, y - .83 * r);
                    pen.line(x + .83 * r, y + .83 * r);
                    pen.line(x - .83 * r, y + .83 * r);
                    pen.close();
                    pen.end();
                }
                case TRIANGLE -> {
                    pen.begin("FretTriangle", .38 * r, false, false);
                    pen.move(x, y - r);
                    pen.line(x + .96 * r, y + .8 * r);
                    pen.line(x - .96 * r, y + .8 * r);
                    pen.close();
                    pen.end();
                }
            }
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
