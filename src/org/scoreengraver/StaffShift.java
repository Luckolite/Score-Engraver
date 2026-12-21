package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;

/** Move a complete staff before cross-system curves are resolved. */
final class StaffShift {
    private StaffShift() {}

    static void move(List<Ink> ink, List<Anchor> anchors, double dy) {
        move(ink, anchors, 0, dy);
    }

    static void move(List<Ink> ink, List<Anchor> anchors, double dx, double dy) {
        ink.replaceAll(op -> shift(op, dx, dy));
        anchors.replaceAll(a -> new Anchor(a.staff(), a.bar(), a.index(), a.x() + dx, a.y() + dy,
                a.top() + dy, a.headX() + dx, a.stem(), a.staffScale(), a.stemX() + dx, a.stemWidth()));
    }

    static Ink shift(Ink op, double dx, double dy) {
        if (op instanceof Scaled s) return new Scaled(s.x() + dx, s.y() + dy, s.factor(), s.parts());
        if (op instanceof Clipped c) return new Clipped(shift(c.item(), dx, dy), c.ranges().stream()
                .map(range -> range.transform(dx, 1)).collect(JavaCompat.immutableList()));
        if (op instanceof ExtensionFragment span)
            return new ExtensionFragment(span.kind(), span.number(), span.lineVisible(), span.parts().stream().map(part -> shift(part, dx, dy))
                    .collect(JavaCompat.immutableList()));
        if (op instanceof Diagram d) return new Diagram(d.x() + dx, d.top() + dy, d.name(), d.frame(), d.stacks());
        if (op instanceof MultiRest r) return new MultiRest(r.count(), r.left() + dx, r.right() + dx,
                r.centerY() + dy, r.numberY() + dy, r.wholeY() + dy, r.style(), r.symbols());
        if (op instanceof SymbolMark s) return new SymbolMark(s.glyph().placed(s.glyph().x() + dx, s.glyph().y() + dy, 1),
                s.left() + dx, s.right() + dx, s.top() + dy, s.bottom() + dy, s.role());
        if (op instanceof AmbitusMark a) return new AmbitusMark(
                a.parts().stream().map(part -> shift(part, dx, dy)).collect(JavaCompat.immutableList()),
                a.left() + dx, a.right() + dx, a.top() + dy, a.bottom() + dy);
        if (op instanceof TremoloBarStroke b) return new TremoloBarStroke(b.x() + dx, b.y() + dy, b.graph());
        if (op instanceof BendStroke b)
            return new BendStroke(b.x() + dx, b.y() + dy, b.endX() + dx, b.endY() + dy, b.label(), b.shape(), b.appearance(), b.arrowDirection(), b.controlOffset());
        if (op instanceof Modulation m) return new Modulation(m.x() + dx, m.y() + dy, m.parts());
        if (op instanceof Slide s) return new Slide(s.x() + dx, s.y() + dy, s.endX() + dx, s.endY() + dy, s.style(), s.argb());
        if (op instanceof Arpeggio a) return new Arpeggio(a.x() + dx, a.top() + dy, a.bottom() + dy, a.style(), a.argb());
        if (op instanceof Raster image)
            return new Raster(image.x() + dx, image.y() + dy, image.width(), image.height(), image.asset(), image.pageCredit());
        if (op instanceof PageFrame frame) return frame.placed(frame.x() + dx, frame.y() + dy, 1);
        if (op instanceof Caption c)
            return new Caption(c.role(), c.content(), c.x() + dx, c.y() + dy, c.size(), c.align(), c.enclosure(), c.frameStroke(), c.lyricHalfWidth());
        if (op instanceof Bracket b)
            return new Bracket(b.join(), b.x() + dx, b.top() + dy, b.bottom() + dy, b.width());
        if (op instanceof Line l)
            return new Line(l.x() + dx, l.y() + dy, l.endX() + dx, l.endY() + dy, l.thickness(), l.role(), l.stroke(), l.argb());
        if (op instanceof Glyph g) return g.placed(g.x() + dx, g.y() + dy, 1);
        if (op instanceof Beam b)
            return new Beam(b.x() + dx, b.y() + dy, b.endX() + dx, b.endY() + dy, b.thickness(), b.stroke(), b.argb());
        if (op instanceof TabNumber t) return t.at(t.x() + dx, t.y() + dy);
        if (op instanceof Label l) return new Label(l.mark(), l.content(), l.x() + dx, l.y() + dy, l.style(), l.rows(), l.leading(), l.stacks(), l.figureStyle(), l.harmonyStructure());
        if (op instanceof Curve c)
            return new Curve(c.kind(), c.x() + dx, c.y() + dy, c.endX() + dx, c.endY() + dy,
                    c.leftLift(), c.rightLift(), c.thickness(), c.stroke(), c.explicitArm(), c.explicitRightArm(), c.strokeWidth(), c.argb());
        if (op instanceof TupletMark t)
            return new TupletMark(t.actual(), t.left() + dx, t.right() + dx, t.y() + dy, t.above(), t.bracket(),
                    t.label(), t.leftHook(), t.rightHook(), t.rise(), t.appearance());
        if (op instanceof ExtensionLine e)
            return new ExtensionLine(e.kind(), e.x() + dx, e.endX() + dx, e.y() + dy,
                    e.below(), e.start(), e.end(), e.line(), e.notches());
        if (op instanceof Ottava o)
            return new Ottava(o.label(), o.x() + dx, o.endX() + dx, o.y() + dy, o.below(), o.end(), o.style());
        if (op instanceof Hairpin h) return new Hairpin(h.x() + dx, h.endX() + dx, h.y() + dy, h.leftGap(), h.rightGap(),
                h.niente(), h.width(), h.stroke(), h.wavy(), h.argb(), h.endY() + dy);
        throw new IllegalStateException("Unexpected staff primitive " + op.getClass());
    }
}
