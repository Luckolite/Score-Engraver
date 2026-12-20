package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

/** Historical tablature rhythm signs use mensural diamonds or detached flag strokes. */
final class HistoricalTabDurations {
    private HistoricalTabDurations() {}

    static boolean draw(List<Ink> ink, Event event, TabStyle.DurationFace face,
                        double left, double bottom, double size) {
        HeadType written = event.style().writtenType();
        if (face == TabStyle.DurationFace.MODERN || written.longStem()
                || face == TabStyle.DurationFace.FRENCH && written == HeadType.BREVE) return false;
        int color = event.style().colors().head();
        int value = event.value();
        double occupied, dotY;
        if (face == TabStyle.DurationFace.FRENCH) {
            int code = value <= 2 ? 0xe962 : 0xe93d;
            double width = (value == 1 ? 1.15 : 1.06) * size;
            double sy = (value == 1 ? 1.49 : 1.26) * size / (reach(code, -1) + reach(code, 1));
            double y = bottom - reach(code, 1) * sy;
            ink.add(new Glyph(code, left, y, width / width(code), false, sy, color));
            if (value > 1) {
                double x = left + width / 2, tip = bottom - 3.14 * size, stroke = .16 * size;
                line(ink, x, y - reach(code, -1) * sy, x, tip + stroke / 2, stroke, color);
                int flags = Math.max(0, Integer.numberOfTrailingZeros(value) - 2);
                if (flags > 0) {
                    int loops = Math.max(1, flags - 1);
                    double gap = Math.min(.65, 1.4 / loops) * size;
                    double scale = Math.min(.59, 1.5 / loops) * size;
                    for (int i = 0; i < loops; i++) {
                        int flag = flags > 1 && i == loops - 1 ? 0xe945 : 0xe941;
                        double base = tip + reach(flag, -1) * scale + i * gap;
                        ink.add(new Glyph(flag, x - stroke / 2, base, .68 * size, false, scale, color));
                    }
                }
            }
            occupied = width;
            dotY = y;
        } else {
            double stroke = .14 * size, height = 1.77 * size;
            double x = left + (written == HeadType.BREVE ? .55 * size : 0) + stroke / 2;
            double tip = bottom - height + stroke / 2;
            line(ink, x, bottom - stroke / 2, x, tip, stroke, color);
            int flags = written == HeadType.BREVE ? 1 : Integer.numberOfTrailingZeros(value);
            if (flags > 0) {
                double spacing = Math.min(.37, 1.18 / flags) * size;
                double direction = written == HeadType.BREVE ? -1 : 1;
                for (int i = 0; i < flags; i++) {
                    double y = tip + i * spacing;
                    line(ink, x, y, x + direction * .55 * size, y + .23 * size, stroke, color);
                }
            }
            occupied = (flags == 0 ? .14 : .69) * size;
            dotY = bottom - height / 2;
        }
        for (int i = 0; i < event.printedDots(); i++)
            ink.add(new Glyph(0xe938, left + occupied + (.24 + .56 * i) * size,
                    dotY, .31 * size, event.style().colors().dot(i)));
        return true;
    }

    private static void line(List<Ink> ink, double x1, double y1, double x2, double y2, double width, int color) {
        ink.add(new Line(x1, y1, x2, y2, width, LineRole.PLAIN, StrokePattern.SOLID, color));
    }

    static boolean sign(int code) {
        return switch (code) {
            case 0xe938, 0xe93d, 0xe941, 0xe945, 0xe962 -> true;
            default -> false;
        };
    }

    static double width(int code) {
        return switch (code) {
            case 0xe938 -> 1.128;
            case 0xe941 -> .88;
            case 0xe945 -> .924;
            default -> 1.28;
        };
    }

    static double reach(int code, int side) {
        return switch (code) {
            case 0xe938 -> .564;
            case 0xe941, 0xe945 -> side < 0 ? 3.128 : 0;
            default -> side < 0 ? .740 : .736;
        };
    }
}
