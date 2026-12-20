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

    static void draw(Drawing out, BendStroke bend) {
        var appearance = bend.appearance();
        boolean local = bend.shape() == BendStroke.Shape.LOCAL;
        boolean colored = appearance.argb() != NoteColors.BLACK;
        if (colored) out.color(appearance.argb());
        out.begin(local ? "bend" : "GuitarBendSegment", appearance.width(), false, false);
        out.move(bend.x(), bend.y());
        if (bend.angled()) {
            out.line(bend.cornerX(), bend.corner());
            out.line(bend.endX(), bend.endY());
        } else {
            double end = local ? bend.endY() : bend.arrowBase();
            double dx = bend.endX() - bend.x(), dy = end - bend.y();
            if (dx == 0 || dy == 0) out.line(bend.endX(), end);
            else if (local) out.cubic(bend.x() + dx * .55, bend.y(), bend.endX(), bend.y() + dy * .25, bend.endX(), end);
            else out.cubic(bend.x(), bend.y(), bend.endX() + bend.controlOffset().x(),
                    bend.y() + bend.controlOffset().y(), bend.endX(), end);
        }
        out.end();
        if (!bend.angled() && bend.arrowDirection() != 0) {
            double half = appearance.arrowWidth() / 2;
            out.begin(local ? "bend-tip" : "GuitarBendSegment", 0, true, false);
            out.move(bend.endX(), bend.endY());
            out.line(bend.endX() - half, bend.arrowBase());
            out.line(bend.endX() + half, bend.arrowBase());
            out.close();
            out.end();
        }
        if (colored) out.restore();
        if (bend.label().isEmpty()) return;
        if (local) {
            out.text(bend.label(), bend.endX(), bend.captionY(), Align.CENTER, new Drawing.Type(1.45, false, false), false);
        } else {
            String caption = bend.captionText();
            var content = new StyledText(caption, List.of(new StyledText.Run(caption, appearance.caption())));
            out.styled(content, bend.endX(), bend.captionY(), Align.CENTER);
        }
    }
}
