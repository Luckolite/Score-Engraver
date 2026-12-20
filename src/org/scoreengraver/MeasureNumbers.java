package org.scoreengraver;

import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.w3c.dom.Element;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Xml.*;

/** Cadence and physical presentation of the printed measure number. */
public record MeasureNumbers(NavigableMap<Integer, Mode> changes, int interval,
                             boolean below, Align align, double x, double y,
                             Score.TextStyle font, boolean points) {
    enum Mode {
        NONE, SYSTEM, EVERY, INTERVAL;

        static Mode xml(String value) {
            return switch (value) {
                case "none" -> NONE;
                case "system" -> SYSTEM;
                case "measure" -> EVERY;
                default -> null;
            };
        }
    }

    static final MeasureNumbers DEFAULT = new MeasureNumbers(new TreeMap<>(), 1,
            false, Align.LEFT, 0, -1.6, null, false);

    public MeasureNumbers {
        changes = java.util.Collections.unmodifiableNavigableMap(new TreeMap<>(changes));
    }

    static MeasureNumbers xml(NavigableMap<Integer, Mode> changes) {
        return new MeasureNumbers(changes, 1, false, Align.LEFT, 0, -1.6, null, false);
    }

    static MeasureNumbers nativeStyle(Element style) {
        Mode mode = number(style, "measureNumberSystem", 1) == 0 ? Mode.INTERVAL : Mode.SYSTEM;
        boolean below = text(style, "measureNumberPlacementMode").equals("below-system");
        Align align = switch (text(style, "measureNumberHPlacement")) {
            case "center" -> Align.CENTER;
            case "right" -> Align.RIGHT;
            default -> Align.LEFT;
        };
        var positions = children(style, below ? "measureNumberPosBelow" : "measureNumberPosAbove");
        Element position = positions.isEmpty() ? null : positions.get(0);
        double x = position == null ? 0 : value(position.getAttribute("x"), 0);
        double y = position == null ? (below ? 2 : -1.6) : value(position.getAttribute("y"), below ? 2 : -1.6);
        boolean explicit = has(style, "measureNumberFontSize") || has(style, "measureNumberFontFace")
                || has(style, "measureNumberFontStyle");
        boolean points = number(style, "measureNumberFontSpatiumDependent", 0) == 0;
        Score.TextStyle font = explicit ? NativeText.font(style, "measureNumberFont",
                new Score.TextStyle(false, false, points ? 8 : 1.5), points) : null;
        return new MeasureNumbers(new TreeMap<>(Map.of(0, mode)),
                Math.max(1, number(style, "measureNumberInterval", 5)), below, align, x, y, font, points);
    }

    private static double value(String text, double fallback) {
        try {
            double value = Double.parseDouble(text);
            return Double.isFinite(value) ? value : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    boolean shows(int index, boolean systemStart, boolean firstMeasure, String label) {
        var change = changes.floorEntry(index);
        Mode mode = change == null ? Mode.SYSTEM : change.getValue();
        if (label.isEmpty() || mode == Mode.NONE) return false;
        if (mode == Mode.EVERY) return true;
        if (index == 0 && !firstMeasure && label.equals("1")) return false;
        if (mode == Mode.SYSTEM) return systemStart;
        int count = index + 1;
        try { count = Integer.parseInt(label); } catch (NumberFormatException ignored) {}
        return Math.floorMod(count - (firstMeasure ? 1 : 0), interval) == 0;
    }

    Caption caption(String label, double left, double top, double height, double factor, Paper paper) {
        double size = font == null ? 1.5 : font.size() * (points ? 25.4 / 72 / paper.spaceMm() : factor);
        StyledText content = font == null ? new StyledText(label)
                : new StyledText(label, List.of(new StyledText.Run(label, font.withSize(size))));
        return new Caption(Credits.Role.MEASURE, content, left + x * factor,
                top + (below ? height : 0) + y, size, align);
    }

    double systemTop(Expressions.Range bounds, double top) {
        // Standard left-edge numbers can project slightly into the system gap.
        // The full outlines remain in the horizontal skyline for clearance.
        if (!below && font != null && align == Align.LEFT && x == 0 && y == -2
                && bounds.top() >= top - 3.5)
            return Math.max(bounds.top(), top - 3);
        return bounds.top();
    }

    Expressions.Range bounds(Caption number, double top, double height) {
        double width = number.halfWidth() * 2;
        double left = number.x() - switch (align) {
            case LEFT -> 0;
            case CENTER -> width / 2;
            case RIGHT -> width;
        };
        double ascent = number.y() - number.size() * (font == null ? 14.0 / 15 : .72);
        double descent = number.y() + number.size() * .25;
        double rule = top + (below ? height : 0);
        return new Expressions.Range(left, left + width, Math.min(rule, ascent), Math.max(rule, descent));
    }
}
