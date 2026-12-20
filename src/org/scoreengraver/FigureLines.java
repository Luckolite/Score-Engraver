package org.scoreengraver;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Expressions.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.FiguredBass.*;

/** Keep continuation lines aligned with the corresponding row of a bass figure across systems. */
final class FigureLines {
    private record Row(boolean below, int index) {}
    private record Point(boolean below, double x) {}
    private record Column(double x, double half, Direction direction, FigureStyle style, double baseline) {}
    private record Span(double x, boolean first, FigureStyle style, double baselineOffset, DirectionLine line) {
        Span continued(double start) { return new Span(start, false, style, baselineOffset, line); }
    }
    private final Map<Row, Span> open = new LinkedHashMap<>();

    static boolean isFigure(Direction d) {
        return d.extension() != null && d.extension().kind() == Extension.Kind.FIGURE;
    }

    boolean continues() { return !open.isEmpty(); }

    void draw(List<Located> items, List<Ink> ink, List<Range> ranges, double left, double right,
              double top, double bottom, double staffTop, double staffBottom) {
        var columns = new HashMap<Point, Column>();
        double above = 0;
        for (var entry : open.entrySet())
            if (!entry.getKey().below) above = Math.max(above, entry.getValue().style.height(entry.getKey().index));
        for (Located item : items) {
            Direction d = item.direction();
            FigureStyle style = d.figureStyle();
            if (d.mark() == Mark.FIGURED_BASS) {
                double half = halfWidth(d.value(), style);
                double x = d.placement().left(item.x() - half, item.x(), item.measureStart(), half * 2, Align.CENTER) + half;
                x = Math.max(left + half, Math.min(x, right - half));
                columns.put(new Point(d.below(), item.x()), new Column(x, half, d, style, Double.NaN));
                if (!d.below()) above = Math.max(above, style.height(d.value()));
            } else if (isFigure(d) && !d.below()) above = Math.max(above, style.height(row(d).index));
        }

        double upper = top - .6 - above;
        double lower = bottom + .6;
        open.replaceAll((row, span) -> span.continued(left + .18));
        for (Located item : items) {
            Direction d = item.direction();
            if (d.mark() != Mark.FIGURED_BASS && !isFigure(d)) continue;
            double y = d.below() ? lower : upper;
            Column column = columns.get(new Point(d.below(), item.x()));
            if (d.mark() == Mark.FIGURED_BASS) {
                FigureStyle style = d.figureStyle();
                double baseline = baseline(d, y, staffTop, staffBottom);
                if (style.absoluteComponents()) {
                    style = resolveAbsolute(d.value(), style, column.x, baseline, item.x(), staffTop);
                    column = new Column(column.x, halfWidth(d.value(), style), d, style, baseline);
                    columns.put(new Point(d.below(), item.x()), column);
                }
                // Older files can omit the stop. Never run a held figure through a replacement digit.
                if (!open.isEmpty()) {
                    String[] rows = d.value().split("\\n", -1);
                    for (int i = 0; i < rows.length; i++) {
                        if (rows[i].isBlank()) continue;
                        Row key = new Row(d.below(), i + 1);
                        Span span = open.remove(key);
                        if (span != null) line(key, span, column.x - column.half - .25, y, true, ink, ranges);
                    }
                }
                ink.add(new Label(Mark.FIGURED_BASS, d.content(), column.x, baseline, d.style(), List.of(), 0, List.of(), style));
                double inkTop = baseline - style.ascent(d.value());
                ranges.add(new Range(column.x - column.half, column.x + column.half, inkTop, inkTop + style.height(d.value())));
                continue;
            }
            Row row = row(d);
            if (d.extension().action().closes()) {
                Span span = open.remove(row);
                double stop = column == null ? item.x() : column.x - column.half;
                if (span != null) line(row, span, Math.min(stop, right) - .25, y, true, ink, ranges);
            } else if (d.extension().action() != Extension.Action.RESUME || !open.containsKey(row)) {
                double start = column == null ? item.x() + d.placement().x() : column.x + column.half;
                Direction source = column == null ? d : column.direction;
                FigureStyle style = column == null ? source.figureStyle() : column.style;
                double baseline = column == null || Double.isNaN(column.baseline) ? baseline(source, y, staffTop, staffBottom) : column.baseline;
                open.put(row, new Span(start + .2, true, style, baseline - y, d.extension().line()));
            }
        }
        open.forEach((row, span) -> line(row, span, right - .18, row.below ? lower : upper, false, ink, ranges));
    }

    private static double baseline(Direction d, double y, double top, double bottom) {
        FigureStyle style = d.figureStyle();
        return style.baseline(d.placement(), y + style.ascent(d.value()), top, bottom, d.below(), d.value());
    }

    private static Row row(Direction d) {
        return new Row(d.below(), Integer.parseInt(d.extension().number()));
    }

    private static void line(Row row, Span span, double end, double top, boolean last,
                             List<Ink> ink, List<Range> ranges) {
        if (end <= span.x + .2) return;
        double y = top + span.baselineOffset + (row.index - 1) * span.style.leading() - span.style.lineInset(row.index);
        ink.add(new ExtensionLine(Extension.Kind.FIGURE, span.x, end, y, row.below, span.first, last, List.of(), span.line));
        ranges.add(new Range(span.x, end, y - .2, y + .2));
    }
}
