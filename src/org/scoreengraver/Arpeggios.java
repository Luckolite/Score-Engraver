package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** Join rolled chords after the staff positions are final, using one lane per shared attack. */
final class Arpeggios {
    static final double WIDTH = 1.35;
    private record Attack(Time time, int grace) {}
    private record Key(int origin, int number, String voice) {}
    private final Map<Integer, Map<Attack, Column>> bars = new HashMap<>();

    private static final class Column {
        double bearing;
        final Map<Key, Span> spans = new LinkedHashMap<>();
        final List<Anchor> notes = new ArrayList<>();
    }

    private static final class Span {
        final int origin, count;
        RollStyle style = RollStyle.NORMAL;
        double dx, dy;
        double right = Double.NEGATIVE_INFINITY;
        double high = Double.POSITIVE_INFINITY, low = Double.NEGATIVE_INFINITY;
        Span(int origin, int count) { this.origin = origin; this.count = count; }
        void include(Anchor a) {
            right = Math.max(right, a.headX());
            high = Math.min(high, a.y());
            low = Math.max(low, a.y());
        }
    }

    void reserve(int bar, Time onset, int grace, double bearing) {
        Column column = new Column();
        column.bearing = bearing;
        bars.computeIfAbsent(bar, k -> new LinkedHashMap<>()).put(new Attack(onset, grace), column);
    }

    void draw(Score score, List<Anchor> anchors, int first, int end, List<Ink> ink, StaffSections sections) {
        if (bars.isEmpty()) return;
        for (Anchor a : anchors) {
            if (!sections.prints(a.staff(), a.bar())) continue;
            var attacks = bars.get(a.bar());
            if (attacks == null) continue;
            Event event = score.staves().get(a.staff()).get(a.bar()).events().get(a.index());
            if (!event.visible() || event.step() == null) continue;
            Column column = attacks.get(new Attack(event.onset(), event.graceIndex()));
            if (column == null) continue;
            column.notes.add(a);
            Roll roll = event.style().roll();
            if (roll == null) continue;
            Key key = roll.staffSpan() > 0 ? new Key(a.staff(), 0, event.voice())
                    : new Key(roll.part(), roll.number(), "");
            Span span = column.spans.computeIfAbsent(key, k -> new Span(a.staff(), roll.staffSpan()));
            if (roll.style() != RollStyle.NORMAL) span.style = roll.style();
            var placement = event.style().placement();
            span.dx = placement.chord().x() + placement.roll().x();
            span.dy = placement.roll().y();
            span.include(a);
        }
        for (int bar = first; bar < end; bar++) {
            var attacks = bars.remove(bar);
            if (attacks == null) continue;
            for (Column column : attacks.values()) {
                for (Span span : column.spans.values()) {
                    // MSCX annotates only the initiating chord, not the lower staves.
                    for (Anchor a : column.notes)
                        if (a.staff() > span.origin && a.staff() - span.origin < span.count) span.include(a);
                    double x = column.notes.get(0).x() - column.bearing - 1.48 + span.dx;
                    // A displaced roll on the far side must clear the printed head.
                    if (x > span.right) x = Math.max(x, span.right + 1.15);
                    ink.add(new Arpeggio(x, span.high - .62 + span.dy, span.low + .62 + span.dy, span.style));
                }
            }
        }
    }
}
