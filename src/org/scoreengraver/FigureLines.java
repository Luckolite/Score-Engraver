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
    private record Column(double x, double half) {}
    private record Span(double x, boolean first) {}
    private final Map<Row, Span> open = new LinkedHashMap<>();

    static boolean isFigure(Direction d) {
        return d.extension() != null && d.extension().kind() == Extension.Kind.FIGURE;
    }

    boolean continues() { return !open.isEmpty(); }

    void draw(List<Located> items, List<Ink> ink, List<Range> ranges, double left, double right,
              double top, double bottom) {
        var columns = new HashMap<Point, Column>();
        double above = 0;
        for (Row row : open.keySet()) if (!row.below) above = Math.max(above, row.index * LEADING);
        for (Located item : items) {
            Direction d = item.direction();
            if (d.mark() == Mark.FIGURED_BASS) {
                double half = halfWidth(d.value());
                double x = Math.max(left + half, Math.min(item.x(), right - half));
                columns.put(new Point(d.below(), item.x()), new Column(x, half));
                if (!d.below()) above = Math.max(above, height(d.value()));
            } else if (isFigure(d) && !d.below()) above = Math.max(above, row(d).index * LEADING);
        }

        double upper = top - .6 - above;
        double lower = bottom + .6;
        open.replaceAll((row, span) -> new Span(left + .18, false));
        for (Located item : items) {
            Direction d = item.direction();
            if (d.mark() != Mark.FIGURED_BASS && !isFigure(d)) continue;
            double y = d.below() ? lower : upper;
            Column column = columns.get(new Point(d.below(), item.x()));
            if (d.mark() == Mark.FIGURED_BASS) {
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
                ink.add(new Label(Mark.FIGURED_BASS, d.content(), column.x, y + ASCENT, d.style()));
                ranges.add(new Range(column.x - column.half, column.x + column.half, y, y + height(d.value())));
                continue;
            }
            Row row = row(d);
            if (d.extension().action().closes()) {
                Span span = open.remove(row);
                double stop = column == null ? item.x() : column.x - column.half;
                if (span != null) line(row, span, Math.min(stop, right) - .25, y, true, ink, ranges);
            } else if (d.extension().action() != Extension.Action.RESUME || !open.containsKey(row)) {
                double start = column == null ? item.x() : column.x + column.half;
                open.put(row, new Span(start + .2, true));
            }
        }
        open.forEach((row, span) -> line(row, span, right - .18, row.below ? lower : upper, false, ink, ranges));
    }

    private static Row row(Direction d) {
        return new Row(d.below(), Integer.parseInt(d.extension().number()));
    }

    private static void line(Row row, Span span, double end, double top, boolean last,
                             List<Ink> ink, List<Range> ranges) {
        if (end <= span.x + .2) return;
        double y = top + (row.index - 1) * LEADING + ASCENT - .52;
        ink.add(new ExtensionLine(Extension.Kind.FIGURE, span.x, end, y, row.below, span.first, last, List.of()));
        ranges.add(new Range(span.x, end, y - .2, y + .2));
    }
}
