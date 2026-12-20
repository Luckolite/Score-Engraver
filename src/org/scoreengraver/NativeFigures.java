package org.scoreengraver;

import java.util.List;
import java.util.StringJoiner;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Native figured bass items are placed directly at the voice cursor, including location shifts. */
final class NativeFigures {
    private NativeFigures() {}

    static void read(Element item, Time cursor, int division, List<Direction> result) throws SAXException {
        if ("0".equals(text(item, "visible"))) return;
        boolean below = !"above".equals(text(item, "placement"));
        var figures = children(item, "FiguredBassItem");
        var rows = new StringJoiner("\n");
        for (var figure : figures) rows.add(row(figure));
        String value = figures.isEmpty() ? text(item, "text") : rows.toString();
        if (!value.isBlank()) result.add(new Direction(cursor, Mark.FIGURED_BASS, value, below));
        for (int i = 0; i < figures.size(); i++) {
            var figure = figures.get(i);
            int line = number(figure, "continuationLine", 0);
            if (line != 1 && line != 2) continue;
            boolean digit = has(figure, "digit") || has(figure, "prefix") || has(figure, "suffix");
            if (digit || line == 2)
                endpoint(result, cursor, below, i + 1, digit ? Extension.Action.START : Extension.Action.RESUME);
            if (line == 1) {
                String ticks = text(item, "ticks");
                Time length = ticks.contains("/") ? MuseScore.fraction(ticks) : new Time(number(item, "ticks", 0), division);
                Time end = cursor.plus(length);
                endpoint(result, end, below, i + 1, Extension.Action.END);
            }
        }
    }

    private static void endpoint(List<Direction> result, Time time, boolean below, int row, Extension.Action action) {
        var line = new Extension(Extension.Kind.FIGURE, action, Integer.toString(row));
        result.add(new Direction(time, Mark.EXTENSION, new StyledText(""), below,
                TextStyle.standard(Mark.EXTENSION), -1, null, line));
    }

    private static String row(Element figure) {
        var brackets = children(figure, "brackets");
        Element b = brackets.isEmpty() ? null : brackets.get(0);
        return bracket(b, "b0") + sign(number(figure, "prefix", 0)) + bracket(b, "b1")
                + text(figure, "digit") + bracket(b, "b2") + sign(number(figure, "suffix", 0))
                + bracket(b, "b3") + bracket(b, "b4");
    }

    private static String bracket(Element b, String name) {
        if (b == null) return "";
        return switch (b.getAttribute(name)) {
            case "1" -> "(";
            case "2" -> ")";
            case "3" -> "[";
            case "4" -> "]";
            default -> "";
        };
    }

    private static String sign(int code) {
        return switch (code) {
            case 1 -> "𝄫";
            case 2 -> "♭";
            case 3 -> "♮";
            case 4 -> "♯";
            case 5 -> "𝄪";
            case 6 -> "+";
            case 7 -> "\\";
            case 8 -> "/";
            default -> "";
        };
    }
}
