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
    // Distance from the stem of the sign to the ink nearest the chord.
    private static double reach(RollStyle style) {
        return switch (style) {
            case NORMAL -> .33;
            case UP, DOWN -> .653;
            case STRAIGHT_UP, STRAIGHT_DOWN -> .456;
            case BRACKET -> .8;
        };
    }

    static double width(RollStyle style) {
        double right = reach(style);
        double left = style == RollStyle.BRACKET ? .09 : right;
        return .69 + left + right;
    }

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
        double dx, dy, extendTop, extendBottom;
        int color = NoteColors.BLACK;
        Double authoredX;
        double relativeX;
        LabelPlacement upperPosition = LabelPlacement.AUTO, lowerPosition = LabelPlacement.AUTO;
        Anchor upperHead, lowerHead;
        double right = Double.NEGATIVE_INFINITY;
        double high = Double.POSITIVE_INFINITY, low = Double.NEGATIVE_INFINITY;
        Span(int origin, int count) { this.origin = origin; this.count = count; }
        void include(Anchor a, LabelPlacement position, double headRadius) {
            right = Math.max(right, a.headX());
            if (a.y() < high || a.y() == high && !position.equals(LabelPlacement.AUTO)) {
                high = a.y();
                upperHead = a;
                upperPosition = position;
            }
            if (a.y() > low || a.y() == low && !position.equals(LabelPlacement.AUTO)) {
                low = a.y();
                lowerHead = a;
                lowerPosition = position;
            }
            if (authoredX == null && position.measureX() != null)
                authoredX = a.headX() - headRadius + (position.measureX() + position.x()) * a.staffScale();
            if (relativeX == 0 && position.x() != 0) relativeX = position.x() * a.staffScale();
        }

        double edge(Anchor head, LabelPlacement position, double natural) {
            double baseline = position.staffY() == null ? natural : head.top() + position.staffY() * head.staffScale();
            return baseline + position.y() * head.staffScale();
        }
    }

    // Fit whole music-font waves between the extreme notes. The initial
    // overhang and the terminal arrow are part of the measured ink span.
    static void wave(Drawing pen, Arpeggio roll) {
        boolean down = roll.style() == RollStyle.DOWN;
        boolean arrow = roll.style() != RollStyle.NORMAL;
        double length = roll.bottom() - roll.top();
        if (length <= 0) return;
        double start = down ? 2.064 : 0;
        int count = (int) Math.max(arrow ? 0 : 1, Math.min(512, Math.round((length - (arrow ? 1.85 : .24)) / .88)));
        double overhang = down ? .036 : count > 0 ? .132 : .148;
        double terminal = arrow && !down ? 2.104 : count > 0 ? .148 : .152;
        double baseline = down ? .413 : .33;
        double scale = length / (overhang + start + count * 1.02 + terminal);
        var type = new Drawing.Type(Drawing.Face.MUSIC, 4 * scale, false, false, 5.55);
        // Both runs read from bottom to top. The downward terminal is the first glyph.
        pen.rotate(roll.x(), roll.bottom(), -Math.PI / 2);
        if (down) pen.text("", overhang * scale, baseline, Align.LEFT, type, false);
        if (count > 0) pen.text((down ? "" : "").repeat(count),
                (overhang + start) * scale, baseline, Align.LEFT, type, false);
        if (arrow && !down) pen.text("", (overhang + count * 1.02) * scale,
                baseline, Align.LEFT, type, false);
        pen.restore();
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
            if (roll.argb() != NoteColors.BLACK) span.color = roll.argb();
            var placement = event.style().placement();
            span.dx = placement.chord().x() + placement.roll().x();
            span.dy = placement.roll().y();
            span.extendTop = roll.extendTop();
            span.extendBottom = roll.extendBottom();
            span.include(a, roll.position(), event.style().head().printedRadius(event.headValue())
                    * event.headScale() * a.staffScale());
        }
        for (int bar = first; bar < end; bar++) {
            var attacks = bars.remove(bar);
            if (attacks == null) continue;
            for (Column column : attacks.values()) {
                for (Span span : column.spans.values()) {
                    // MSCX annotates only the initiating chord, not the lower staves.
                    for (Anchor a : column.notes)
                        if (a.staff() > span.origin && a.staff() - span.origin < span.count)
                            span.include(a, LabelPlacement.AUTO, 0);
                    double naturalX = column.notes.get(0).x() - column.bearing - (1.15 + reach(span.style)) + span.dx;
                    double x = span.authoredX == null ? naturalX + span.relativeX : span.authoredX;
                    // A displaced roll on the far side must clear the printed head.
                    if (x > span.right) x = Math.max(x, span.right + 1.15);
                    double pad = span.style == RollStyle.STRAIGHT_UP || span.style == RollStyle.STRAIGHT_DOWN ? .78 : .62;
                    double naturalTop = span.high - pad + span.dy - span.extendTop;
                    double naturalBottom = span.low + pad + span.dy + span.extendBottom;
                    double top = span.edge(span.upperHead, span.upperPosition, naturalTop);
                    double bottom = span.edge(span.lowerHead, span.lowerPosition, naturalBottom);
                    if (bottom <= top) { top = naturalTop; bottom = naturalBottom; }
                    if (bottom > top) ink.add(new Arpeggio(x, top, bottom, span.style, span.color));
                }
            }
        }
    }
}
