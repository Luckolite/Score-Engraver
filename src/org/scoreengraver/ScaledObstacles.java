package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Convert local staff geometry to page coordinates for inter-staff collision checks. */
final class ScaledObstacles {
    private ScaledObstacles() {}

    static List<Ink> collect(List<Ink> input) {
        var result = new ArrayList<Ink>();
        for (Ink item : input) add(result, item, null);
        return result;
    }

    private static void add(List<Ink> result, Ink item, Scaled row) {
        if (item instanceof Scaled nested) {
            var combined = row == null ? nested : new Scaled(row.x() + row.factor() * nested.x(),
                    row.y() + row.factor() * nested.y(), row.factor() * nested.factor(), nested.parts());
            for (Ink part : nested.parts()) add(result, part, combined);
            return;
        }
        if (item instanceof Clipped clipped) {
            var parts = new ArrayList<Ink>();
            add(parts, clipped.item(), row);
            var ranges = row == null ? clipped.ranges() : clipped.ranges().stream()
                    .map(range -> range.transform(row.x(), row.factor())).collect(JavaCompat.immutableList());
            for (Ink part : parts) result.add(new Clipped(part, ranges));
            return;
        }
        if (item instanceof ExtensionFragment fragment) {
            for (Ink part : fragment.parts()) add(result, part, row);
            return;
        }
        Ink placed = row == null ? item : place(item, row);
        if (placed != null) result.add(placed);
    }

    static Ink place(Ink op, Scaled row) {
        double x = row.x(), y = row.y(), f = row.factor();
        if (op instanceof Clipped clipped) {
            Ink placed = place(clipped.item(), row);
            if (placed == null) return null;
            return new Clipped(placed, clipped.ranges().stream().map(range -> range.transform(x, f))
                    .collect(JavaCompat.immutableList()));
        }
        if (op instanceof Line l)
            return new Line(x + f * l.x(), y + f * l.y(), x + f * l.endX(), y + f * l.endY(), f * l.thickness(), l.role(),
                    l.stroke().solid() ? l.stroke() : new StrokePattern(l.stroke().ink() * f, l.stroke().gap() * f, l.stroke().cap()));
        if (op instanceof Glyph g)
            return g.placed(x + f * g.x(), y + f * g.y(), f);
        if (op instanceof Beam b)
            return new Beam(x + f * b.x(), y + f * b.y(), x + f * b.endX(), y + f * b.endY(), f * b.thickness(), b.stroke(), b.argb());
        if (op instanceof Curve c)
            return new Curve(c.kind(), x + f * c.x(), y + f * c.y(), x + f * c.endX(), y + f * c.endY(),
                    f * c.leftLift(), f * c.rightLift(), f * c.thickness(), c.stroke(), f * c.arm(), f * c.rightArm(), f * c.strokeWidth(), c.argb());
        if (op instanceof TabNumber tab)
            return tab.placed(x + f * tab.x(), y + f * tab.y(), f);
        if (op instanceof TupletMark t)
            return new TupletMark(t.actual(), x + f * t.left(), x + f * t.right(), y + f * t.y(),
                    t.above(), t.bracket(), t.label(), t.leftHook(), t.rightHook(), f * t.rise(), t.appearance().scaled(f));
        return null;
    }
}
