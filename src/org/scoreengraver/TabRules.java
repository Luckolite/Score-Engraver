package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Break staff rules behind the full label, including the counters of digits such as 0 and 8. */
final class TabRules {
    private TabRules() {}

    record Gap(double left, double right, double center, double halfHeight) {}

    static List<Gap> gaps(List<Ink> items) {
        List<Gap> result = null;
        for (var item : items) {
            if (!(unclipped(item) instanceof TabNumber tab) || tab.style().linesThrough()) continue;
            double half = tab.halfWidth(), left = tab.x() - half, right = tab.x() + half;
            if (result == null) result = new ArrayList<>();
            if (item instanceof Clipped) {
                for (HorizontalClip range : visibleRanges(item, left, right))
                    result.add(new Gap(range.left(), range.right(), tab.centerY(), tab.halfHeight()));
            } else result.add(new Gap(left, right, tab.centerY(), tab.halfHeight()));
        }
        if (result == null) return List.of();
        result.sort(Comparator.comparingDouble(Gap::left));
        return result;
    }

    static void draw(Drawing pen, Line rule, List<Gap> gaps) {
        pen.begin(rule.role().tag, rule.thickness(), false, rule.stroke());
        double start = rule.x(), y = rule.y();
        for (Gap gap : gaps) {
            if (gap.left() >= rule.endX()) break;
            if (gap.right() <= start || Math.abs(gap.center() - y) > gap.halfHeight()) continue;
            if (gap.left() > start) {
                pen.move(start, y);
                pen.line(gap.left(), y);
            }
            start = gap.right();
        }
        if (start < rule.endX()) {
            pen.move(start, y);
            pen.line(rule.endX(), y);
        }
        pen.end();
    }
}
