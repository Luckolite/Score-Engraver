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

    record Defaults(double points, double height, double y, boolean lastRow, boolean alternateGlyphs, double minimumDistance) {
        static final Defaults STANDARD = new Defaults(8, 1, 6, false, false, .5);

        static Defaults read(Element root) {
            for (var style : children(root, "Style")) {
                double lineHeight = decimal(style, "figuredBassLineHeight", 1);
                double y = decimal(style, "figuredBassYOffset", 6);
                return new Defaults(TextMetrics.points(text(style, "figuredBassFontSize"), 8),
                        lineHeight > 0 && Double.isFinite(lineHeight) ? lineHeight : 1,
                        Double.isFinite(y) ? y : 6, number(style, "figuredBassAlignment", 0) == 1,
                        number(style, "figuredBassStyle", 0) == 1, Math.max(0, decimal(style, "figuredBassMinDistance", .5)));
            }
            return STANDARD;
        }

        LabelPlacement placement(Element item) {
            var source = LabelPlacement.nativeItem(item);
            return new LabelPlacement(source.measureX(), source.staffY(), source.x(), source.y(), source.align(),
                    source.vertical(), source.staffBottom(), source.automatic(),
                    Math.max(0, decimal(item, "minDistance", minimumDistance)));
        }

        FigureStyle appearance(Element item, int rows) {
            return FigureStyle.nativeStyle(points, height, new FigureStyle.NativeAnchor(y,
                    lastRow ? Math.max(1, rows) : 1, number(item, "autoplace", 1) != 0), alternateGlyphs);
        }
    }

    static void read(Element item, Time cursor, int division, List<Direction> result, Defaults defaults) throws SAXException {
        if ("0".equals(text(item, "visible"))) return;
        boolean below = !"above".equals(text(item, "placement"));
        var figures = children(item, "FiguredBassItem");
        var rows = new StringJoiner("\n");
        for (var figure : figures) rows.add(row(figure));
        String value = figures.isEmpty() ? text(item, "text") : rows.toString();
        var appearance = defaults.appearance(item, figures.isEmpty() ? value.split("\\n", -1).length : figures.size());
        var style = TextStyle.standard(Mark.FIGURED_BASS).withColor(NoteColors.nativeColor(item, NoteColors.BLACK));
        var position = defaults.placement(item);
        if (!value.isBlank()) result.add(new Direction(cursor, Mark.FIGURED_BASS, value, below, style)
                .withFigureStyle(appearance).positioned(position));
        for (int i = 0; i < figures.size(); i++) {
            var figure = figures.get(i);
            int line = number(figure, "continuationLine", 0);
            if (line != 1 && line != 2) continue;
            boolean digit = has(figure, "digit") || has(figure, "prefix") || has(figure, "suffix");
            if (digit || line == 2)
                endpoint(result, cursor, below, i + 1, digit ? Extension.Action.START : Extension.Action.RESUME, appearance, style, position);
            if (line == 1) {
                String ticks = text(item, "ticks");
                Time length = ticks.contains("/") ? MuseScore.fraction(ticks) : new Time(number(item, "ticks", 0), division);
                Time end = cursor.plus(length);
                endpoint(result, end, below, i + 1, Extension.Action.END, appearance, style, position);
            }
        }
    }

    /** Transfer native figured-bass stop points into the actual measure that contains them. */
    static boolean advance(List<Direction> directions, List<Direction> pending, Time duration) {
        boolean changed = !pending.isEmpty();
        if (changed) directions.addAll(0, pending);
        pending.clear();
        var iterator = directions.iterator();
        while (iterator.hasNext()) {
            Direction d = iterator.next();
            if (d.extension() == null || d.extension().kind() != Extension.Kind.FIGURE
                    || !d.extension().action().closes() || d.time().compareTo(duration) <= 0) continue;
            Time next = d.time().plus(new Time(-duration.numerator(), duration.denominator()));
            pending.add(new Direction(next, d.mark(), d.content(), d.below(), d.style(), d.eventIndex(),
                    null, d.extension()).withFigureStyle(d.figureStyle()).positioned(d.placement()));
            iterator.remove();
            changed = true;
        }
        return changed;
    }

    private static void endpoint(List<Direction> result, Time time, boolean below, int row, Extension.Action action,
                                 FigureStyle appearance, TextStyle style, LabelPlacement position) {
        var line = new Extension(Extension.Kind.FIGURE, action, Integer.toString(row), Extension.PedalSign.DEFAULT,
                DirectionLine.standard(Extension.Kind.FIGURE).withColor(style.argb()));
        result.add(new Direction(time, Mark.EXTENSION, new StyledText(""), below,
                style, -1, null, line).withFigureStyle(appearance).positioned(position));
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
