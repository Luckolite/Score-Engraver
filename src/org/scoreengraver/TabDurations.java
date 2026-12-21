package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TabStyle.Repeat;

/** First-voice rhythm signs for tablature, using the music font's upright beat units. */
final class TabDurations {
    private final TabStyle tab;
    private Event previous;

    private TabDurations(TabStyle tab) { this.tab = tab; }

    static TabDurations start(TabStyle tab, List<Bar> bars, int bar, boolean first) {
        if (tab.durations().size() == 0) return null;
        TabDurations row = new TabDurations(tab);
        Repeat repeat = tab.durations().repeat();
        if (bar > 0 && (repeat == Repeat.CHANGE || repeat == Repeat.SYSTEM && !first)) {
            var events = bars.get(bar - 1).events();
            for (int i = events.size() - 1; i >= 0; i--) {
                Event last = events.get(i);
                if (primary(last)) {
                    row.previous = last;
                    break;
                }
            }
        }
        return row;
    }

    private static boolean primary(Event e) { return !e.grace() && e.voice().equals("1"); }

    void restart() { previous = null; }

    // A displayed rest takes the same sign two spaces lower, in place of its rest glyph.
    boolean draw(List<Ink> ink, Event e, double x, double center, double top) {
        if (!primary(e)) return false;
        boolean rest = e.step() == null;
        Event before = previous;
        previous = e;
        // Hiding a fret does not hide the independent rhythm row.
        if (rest && !e.visible()) return false;
        var style = tab.durations();
        if (!rest && before != null && before.step() != null
                && style.repeat() != Repeat.ALWAYS && e.value() == before.value() && e.dots() == before.dots()
                && e.style().writtenType() == before.style().writtenType())
            return false;

        int value = e.value();
        HeadType written = e.style().writtenType();
        double size = style.size() / 15;
        double bottom = top - .97 + style.offset() - (tab.onLines() ? 0 : tab.distance() / 2)
                + (rest ? 2 : 0);
        double left = (rest && value == 1 ? center : x) - .47;
        if (HistoricalTabDurations.draw(ink, e, style.face(), left, bottom, size)) return rest;
        int code = value == 1 ? (written == HeadType.AUTO ? 0xeca2 : 0xeca1)
                : 0xeca3 + 2 * (Integer.numberOfTrailingZeros(value) - 1);
        double height = value == 1 ? (code == 0xeca1 ? 1.30 : .82) : value == 2 ? 2.86 : value <= 16 ? 2.81 : 3.02;
        double sy = size * height / (reach(code, -1) + reach(code, 1));
        double sx = size * (code == 0xeca1 ? (written == HeadType.MAXIMA ? 1.34 : .67)
                : value == 1 ? .79 : value == 2 ? .75 : .73);
        double y = bottom - reach(code, 1) * sy;
        ink.add(new Glyph(code, left, y, sx, false, sy, e.style().colors().head()));
        if (written.longStem() && value == 1) {
            // Upright tablature rhythm signs extend the right edge of the square head.
            double thickness = .12 * size;
            double right = left + width(code) * sx - thickness / 2;
            ink.add(new Line(right, y - reach(code, -1) * sy + thickness / 2,
                    right, bottom - 3.08 * size + thickness / 2,
                    thickness, LineRole.PLAIN, StrokePattern.SOLID, e.style().colors().head()));
        }
        for (int i = 0; i < e.printedDots(); i++)
            ink.add(new Glyph(0xecb7, left + width(code) * sx + (.24 + .56 * i) * size,
                    y, .84 * size, e.style().colors().dot(i)));
        return rest;
    }

    static boolean sign(int code) {
        return HistoricalTabDurations.sign(code) || code == 0xeca0 || code == 0xeca1 || code == 0xeca2
                || code >= 0xeca3 && code <= 0xecb7 && (code & 1) != 0;
    }

    static double width(int code) {
        if (HistoricalTabDurations.sign(code)) return HistoricalTabDurations.width(code);
        return switch (code) {
            case 0xeca0 -> 2.62;
            case 0xeca1 -> 1.664;
            case 0xeca2 -> 1.836;
            case 0xeca3 -> 1.364;
            case 0xeca5 -> 1.328;
            case 0xecb7 -> .4;
            default -> 2.16;
        };
    }

    static double reach(int code, int side) {
        if (HistoricalTabDurations.sign(code)) return HistoricalTabDurations.reach(code, side);
        if (code == 0xecb7) return .2;
        if (code == 0xeca0) return .68;
        if (code == 0xeca1) return side < 0 ? .792 : .76;
        if (code == 0xeca2) return side < 0 ? .592 : .5;
        if (side > 0) return .564;
        return switch (code) {
            case 0xeca3, 0xeca5 -> 2.752;
            case 0xeca7, 0xeca9 -> 2.8;
            case 0xecab -> 3.692;
            case 0xecad -> 4.392;
            case 0xecaf -> 5.072;
            case 0xecb1 -> 5.696;
            case 0xecb3 -> 6.356;
            default -> 7.028;
        };
    }
}
