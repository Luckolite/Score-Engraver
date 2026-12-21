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

    record Reach(double before, double after) {}

    static Reach reserve(Event note, boolean tab, double noteY) {
        // Use the same stroke placement as the final scene, including authored
        // offsets and amount typography. Local bends are uncommon, so only
        // these marks incur an additional small geometry pass.
        var strokes = new java.util.ArrayList<Ink>();
        place(strokes, note, tab, 0, noteY, 0);
        double left = 0, right = 0;
        for (Ink ink : strokes) {
            var bend = (BendStroke) ink;
            left = Math.min(left, bend.left());
            right = Math.max(right, bend.right());
        }
        return new Reach(-left, right);
    }

    private static double advance(Bend bend, int index) {
        if (!bend.printed().get(index).appearance().legacy()) return STEP;
        return bend.levels().get(index).equals(bend.levels().get(index - 1)) ? 1 : .5;
    }

    static void place(List<Ink> ink, Event note, boolean tab, double x, double y, double top) {
        var bend = note.style().bend();
        var levels = bend.levels();
        boolean legacy = bend.printed().get(0).appearance().legacy();
        double base = y - (legacy ? .8 : .65);
        double peak = Math.min(y, top) - (legacy ? 2 : 2.15);
        double at = x + inset(note, tab);
        double start = base;
        BendStroke last = null;
        for (int i = 0; i < levels.size(); i++) {
            double level = levels.get(i);
            if (i == 0 && level == 0) continue;
            double prior = i == 0 ? 0 : levels.get(i - 1);
            int direction = Double.compare(prior, level);
            double end = i == 0 ? at : at + advance(bend, i);
            double target = start;
            if (direction < 0) target = legacy && prior == 0 ? peak : Math.min(peak, start - 1.25);
            else if (direction > 0) target = level == 0 ? (legacy ? y + 1 : base) : (start + base) / 2;
            var printed = bend.printed().get(i);
            var appearance = printed.angled() ? printed.appearance().withLocalAngle(note.stem() < 0 ? -1 : 1) : printed.appearance();
            var stroke = new BendStroke(at, start, end, target, direction < 0 ? Bend.label(level, false) : "",
                    BendStroke.Shape.LOCAL, appearance, printed.angled() ? 0 : direction);
            LabelPlacement position = printed.position();
            double dx = (position.measureX() == null ? 0 : x - note.inkHeadRadius() * note.headScale() + position.measureX() - at) + position.x();
            double dy = (position.staffY() == null ? 0 : top + position.staffY() - start) + position.y();
            var offset = new Score.Offset(dx, dy);
            last = stroke.positioned(offset, offset, false);
            ink.add(last);
            start = target;
            at = end;
        }
        if (levels.size() == 1 && last != null)
            ink.add(new BendStroke(last.endX(), last.endY(), last.endX() + 1, last.endY(), "", BendStroke.Shape.LOCAL, last.appearance(), 0));
    }

    static void draw(Drawing out, BendStroke bend) {
        var appearance = bend.appearance();
        boolean local = bend.shape() == BendStroke.Shape.LOCAL;
        boolean legacy = appearance.legacy();
        StrokePattern stroke = legacy ? new StrokePattern(0, 0, StrokePattern.Cap.ROUND) : StrokePattern.SOLID;
        boolean colored = appearance.argb() != NoteColors.BLACK;
        if (colored) out.color(appearance.argb());
        String tag = legacy ? "Bend" : local ? "bend" : "GuitarBendSegment";
        out.begin(tag, appearance.width(), false, stroke);
        out.move(bend.x(), bend.y());
        if (bend.angled()) {
            out.line(bend.cornerX(), bend.corner());
            out.line(bend.endX(), bend.endY());
        } else {
            double end = local && !legacy ? bend.endY() : bend.arrowBase();
            double dx = bend.endX() - bend.x(), dy = end - bend.y();
            if (dx == 0 || dy == 0) out.line(bend.endX(), end);
            else if (legacy) out.cubic(bend.x() + dx / 2, bend.y(), bend.endX(), bend.y() + dy / 2, bend.endX(), end);
            else if (local) out.cubic(bend.x() + dx * .55, bend.y(), bend.endX(), bend.y() + dy * .25, bend.endX(), end);
            else out.cubic(bend.x(), bend.y(), bend.endX() + bend.controlOffset().x(),
                    bend.y() + bend.controlOffset().y(), bend.endX(), end);
        }
        out.end();
        if (!bend.angled() && bend.arrowDirection() != 0) {
            double half = appearance.arrowWidth() / 2;
            out.begin(legacy ? "Bend" : local ? "bend-tip" : "GuitarBendSegment", legacy ? appearance.width() : 0, true, stroke);
            out.move(bend.endX(), bend.endY());
            out.line(bend.endX() - half, bend.arrowBase());
            out.line(bend.endX() + half, bend.arrowBase());
            out.close();
            out.end();
        }
        if (colored) out.restore();
        if (bend.label().isEmpty()) return;
        if (local && !legacy && appearance.caption().equals(BendAppearance.standard(BendStroke.Shape.LOCAL).caption())) {
            out.text(bend.label(), bend.endX(), bend.captionY(), Align.CENTER, new Drawing.Type(1.45, false, false), false);
        } else {
            String caption = bend.captionText();
            var content = new StyledText(caption, List.of(new StyledText.Run(caption, appearance.caption())));
            out.styled(content, bend.endX(), bend.captionY(), Align.CENTER);
        }
    }
}
