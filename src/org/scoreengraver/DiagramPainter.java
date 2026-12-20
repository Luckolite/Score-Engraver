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
        double top = box.top() + frame.gridTop(box.name(), box.stacks());
        if (!box.name().isBlank()) {
            Align align = frame.legend().chordAlign();
            double anchor = switch (align) {
                case LEFT -> left;
                case CENTER -> box.x();
                case RIGHT -> left + frame.gridWidth();
            };
            var style = frame.legend().chordStyle();
            double baseline = box.top() + frame.chordBaseline(box.name(), box.stacks());
            HarmonyLayout.draw(pen, box.name(), anchor, baseline, align, box.stacks(), style);
        }
        // The board and its own labels share their foreground, independently of the chord legend.
        boolean colored = frame.argb() != NoteColors.BLACK;
        if (colored) pen.color(frame.argb());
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
            var style = frame.legend().numberStyle();
            if (frame.horizontal()) {
                double above = frame.position().gridBottom() ? .2 * frame.numberScale() : .45;
                double below = frame.position().gridBottom() ? .98 * frame.numberScale()
                        : 1.32 + (style.size() - NUMBER_STYLE.size());
                number(pen, frame, left + frame.fretCenter(1),
                        frame.legend().right() ? top - above - frame.extraRim()
                                : bottom + below + frame.extraRim(), Align.CENTER);
            }
            else if (frame.legend().right()) number(pen, frame, right + .4,
                    top + frame.fretCenter(1) + .36 * frame.numberScale(), Align.LEFT);
            else number(pen, frame, left - .4, top + frame.fretCenter(1) + .36 * frame.numberScale(), Align.RIGHT);
        }
        int[] rows = null;
        for (Dot d : frame.dots()) {
            if (d.finger().isBlank()) continue;
            if (rows == null) rows = new int[frame.markers().size()];
            double shift = frame.stringFingerOffset(d.string()) + rows[d.string()]++ * FINGER_STEP;
            double room = Math.min(.72, .93 * frame.geometry().stringGap());
            double size = Math.min(.95, room / TextMetrics.ems(d.finger()));
            double x = frame.horizontal() ? right + .65 + shift : left + d.string() * frame.geometry().stringGap();
            double y = frame.horizontal() ? bottom - d.string() * frame.geometry().stringGap() + .32 * size : bottom + .94 + shift;
            pen.text(d.finger(), x, y, Align.CENTER, new Type(size, false, false), false);
        }
        stringFingers(pen, frame, left, right, bottom);
        if (frame.scale() != 1) pen.restore();
        if (colored) pen.restore();
    }

    private static void stringFingers(Drawing pen, FretDiagram frame, double left, double right, double bottom) {
        var fingers = frame.fingerings();
        if (!fingers.visible()) return;
        var style = fingers.style().withColor(frame.argb());
        for (int i = 0; i < fingers.labels().size(); i++) {
            String label = fingers.labels().get(i);
            if (label.isBlank()) continue;
            double offset = i * frame.geometry().stringGap();
            double x = frame.horizontal() ? right + FretDiagram.Fingerings.GAP : left + offset;
            double y = frame.horizontal() ? bottom - offset + .36 * style.size() : bottom + fingers.height();
            Align align = frame.horizontal() ? Align.LEFT : Align.CENTER;
            if (style.families().isEmpty() && !style.decoration().visible())
                pen.text(label, x, y, align, new Type(style.size(), style.bold(), style.italic()), false);
            else pen.styled(new StyledText(label, java.util.List.of(new StyledText.Run(label, style))), x, y, align);
        }
    }

    private static void number(Drawing pen, FretDiagram frame, double x, double y, Align align) {
        var style = frame.legend().numberStyle();
        String number = frame.legend().position();
        if (style.families().isEmpty() && !style.decoration().visible())
            pen.text(number, x, y, align, new Type(style.size(), style.bold(), style.italic()), false);
        else {
            var run = new StyledText.Run(number, style.withColor(frame.argb()));
            pen.styled(new StyledText(number, java.util.List.of(run)), x, y, align);
        }
    }

    private static void grid(Drawing pen, FretDiagram frame, double left, double top) {
        double right = left + frame.stringSpan(), bottom = top + frame.fretSpan();
        for (int row = 0; row <= frame.rows(); row++) {
            double y = row == 0 ? top : top + frame.nutInset() + row * frame.geometry().fretGap();
            pen.segment(left - .04, y, right + .04, y, row == 0 ? frame.topRule() : .08);
        }
        double markerY = top - frame.markerOffset(), radius = frame.markerRadius();
        for (int i = 0; i < frame.markers().size(); i++) {
            double x = left + i * frame.geometry().stringGap(), y = markerY;
            pen.segment(x, top, x, bottom, .08);
            switch (frame.markers().get(i)) {
                case OPEN -> capsule(pen, x, x, y, radius, false);
                case MUTED -> {
                    String mark = frame.legend().unplayed();
                    if (mark.equalsIgnoreCase("x")) {
                        pen.segment(x - radius, y - radius, x + radius, y + radius, Math.min(radius, .096));
                        pen.segment(x - radius, y + radius, x + radius, y - radius, Math.min(radius, .096));
                    } else if (!mark.isBlank()) {
                        double room = Math.min(.69, .9 * frame.geometry().stringGap());
                        double size = Math.min(1.05, room / TextMetrics.ems(mark));
                        pen.text(mark, x, y + .3 * size, Align.CENTER, new Type(Face.SANS, size, false, false), false);
                    }
                }
                case NONE -> { }
            }
        }
        if (!frame.barres().isEmpty()) barres(pen, frame, left, top);
        for (Dot d : frame.dots()) {
            double x = left + d.string() * frame.geometry().stringGap();
            double y = top + frame.fretCenter(d.fret());
            double r = frame.geometry().dotDiameter() / 2;
            // Non-round stops use the same diameter as circles. Cap the pen
            // weight only when the dot itself becomes too small to read.
            double weight = Math.min(.096, r * .6);
            switch (d.shape()) {
                case ROUND -> capsule(pen, x, x, y, r, true);
                case CROSS -> {
                    pen.begin("FretCross", weight * 1.5, false, false);
                    pen.move(x - r, y - r);
                    pen.line(x + r, y + r);
                    pen.move(x - r, y + r);
                    pen.line(x + r, y - r);
                    pen.end();
                }
                case SQUARE -> {
                    pen.begin("FretSquare", weight, false, false);
                    pen.move(x - r, y - r);
                    pen.line(x + r, y - r);
                    pen.line(x + r, y + r);
                    pen.line(x - r, y + r);
                    pen.close();
                    pen.end();
                }
                case TRIANGLE -> {
                    pen.begin("FretTriangle", weight, false, false);
                    // Separate sides avoid a miter through the fret rule.
                    pen.move(x - r, y + r);
                    pen.line(x, y - r);
                    pen.move(x, y - r);
                    pen.line(x + r, y + r);
                    pen.move(x + r, y + r);
                    pen.line(x - r, y + r);
                    pen.end();
                }
            }
        }
    }

    private static void barres(Drawing pen, FretDiagram frame, double left, double top) {
        Geometry g = frame.geometry();
        Barre[] stopped = g.barreSlur() ? new Barre[frame.markers().size()] : null;
        for (Barre b : frame.barres()) {
            double x = left + b.left() * g.stringGap(), end = left + b.right() * g.stringGap();
            double y = top + frame.fretCenter(b.fret());
            boolean colored = b.argb() != null && b.argb() != frame.argb();
            if (colored) pen.color(b.argb());
            if (stopped == null) capsule(pen, x, end, y, g.dotDiameter() * g.barreLineWidth() / 2, true);
            else {
                for (int i = b.left(); i <= b.right(); i++)
                    if (stopped[i] == null || b.fret() > stopped[i].fret()) stopped[i] = b;
                double edge = b.fret() == 1 ? top - frame.topRule() / 2 : y - g.fretGap() / 2 - .04;
                arch(pen, x, end, edge - .12);
            }
            if (colored) pen.restore();
        }
        if (stopped == null) return;
        // The arch replaces the band. Give each covered string its own stop
        // unless the player is already fretting that string separately.
        for (Dot dot : frame.dots()) stopped[dot.string()] = null;
        for (int i = 0; i < stopped.length; i++) {
            Barre b = stopped[i];
            if (b == null) continue;
            boolean colored = b.argb() != null && b.argb() != frame.argb();
            if (colored) pen.color(b.argb());
            double x = left + i * g.stringGap();
            capsule(pen, x, x, top + frame.fretCenter(b.fret()), g.dotDiameter() / 2, true);
            if (colored) pen.restore();
        }
    }

    private static void arch(Drawing pen, double left, double right, double y) {
        double inset = Math.min(.16, (right - left) * .14);
        left += inset;
        right -= inset;
        double span = right - left, rise = Math.min(.46, span * .55);
        double inner = rise * .52;
        pen.begin("BarreSlur", .02, true, false);
        pen.move(left, y);
        pen.cubic(left + span * .2, y - rise, right - span * .2, y - rise, right, y);
        pen.cubic(right - span * .2, y - inner, left + span * .2, y - inner, left, y);
        pen.close();
        pen.end();
    }

    // A barre is a dot extended horizontally between two string centers.
    private static void capsule(Drawing pen, double left, double right, double y, double r, boolean fill) {
        double k = .55228475 * r;
        pen.begin("FretDiagram", fill ? 0 : Math.min(r, .096), fill, false);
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
