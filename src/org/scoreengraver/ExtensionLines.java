package org.scoreengraver;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Expressions.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Score.Extension.Kind.*;

/** Pair numbered endpoints on one staff, retaining open lines between systems. */
final class ExtensionLines {
    private record Key(Extension.Kind family, String number) {}
    private record Span(Direction opening, double x, boolean first, List<Double> changes) {
        Span(Direction opening, double x, boolean first) { this(opening, x, first, new ArrayList<>()); }
    }

    private final Map<Key, Span> open = new LinkedHashMap<>();

    boolean continues() { return !open.isEmpty(); }

    void draw(List<Located> items, List<Ink> ink, List<Range> ranges, double left, double right,
              double top, double height) {
        open.replaceAll((key, span) -> new Span(span.opening, left, false));
        for (Located item : items) {
            Direction d = item.direction();
            Extension e = d.extension();
            if (e == null) continue;
            var key = new Key(e.kind().family(), e.number());
            double x = Math.max(left, Math.min(right, item.x()));
            switch (e.action()) {
                case SINGLE -> symbol(e.kind(), x, d.below(), ink, ranges, left, right, top, height);
                case START -> {
                    if (e.kind() == PEDAL_SIGNS) symbol(PEDAL, x, d.below(), ink, ranges, left, right, top, height);
                    double prefix = d.value().isBlank() ? symbolWidth(e.kind()) : d.content().width(d.style().size());
                    double start = Math.max(left, Math.min(x - .55, right - prefix - .8));
                    open.put(key, new Span(d, start, true));
                }
                case CHANGE -> {
                    Span span = open.get(key);
                    if (span != null) span.changes.add(x);
                }
                case END -> {
                    Span span = open.remove(key);
                    if (span == null) continue;
                    if (span.opening.extension().kind() == PEDAL_SIGNS)
                        symbol(RELEASE, x, span.opening.below(), ink, ranges, left, right, top, height);
                    else fragment(span, x, true, ink, ranges, top, height);
                }
            }
        }
        for (Span span : open.values())
            if (span.opening.extension().kind() != PEDAL_SIGNS)
                fragment(span, right, false, ink, ranges, top, height);
    }

    private static void symbol(Extension.Kind kind, double x, boolean below, List<Ink> ink, List<Range> ranges,
                               double left, double right, double top, double height) {
        double width = symbolWidth(kind);
        x = Math.max(left, Math.min(x - width / 2, right - width));
        double limit = edge(ranges, x, x + width, below, top, height);
        double depth = kind == TRILL ? 1.7 : 2.1;
        double bottom = below ? limit + .7 + depth : limit - .7;
        glyph(ink, kind, x, bottom);
        ranges.add(new Range(x, x + width, bottom - depth, bottom));
    }

    private static void glyph(List<Ink> ink, Extension.Kind kind, double x, double bottom) {
        int glyph = kind == PEDAL ? 0xe650 : kind == RELEASE ? 0xe655 : 0xe566;
        ink.add(new Glyph(glyph, x, bottom, kind == TRILL ? 1 : .88));
    }

    private static double symbolWidth(Extension.Kind kind) {
        return switch (kind) {
            case TRILL -> 2.1;
            case PEDAL -> 3.6;
            case RELEASE -> 1.6;
            default -> 0;
        };
    }

    private static void fragment(Span span, double end, boolean last, List<Ink> ink, List<Range> ranges,
                                 double top, double height) {
        var d = span.opening;
        var kind = d.extension().kind();
        boolean text = span.first && !d.value().isBlank();
        double size = text ? d.content().height(d.style().size()) : 0;
        double prefix = !span.first ? 0 : text ? d.content().width(d.style().size()) : symbolWidth(kind);
        double extent = Math.max(span.x + prefix, end);
        if (extent <= span.x) return;
        double depth = text ? 1.25 * size : prefix > 0 ? (kind == TRILL ? 1.7 : 2.1)
                : kind.family() == PEDAL ? 1.35 : .65;
        double edge = edge(ranges, span.x, extent, d.below(), top, height);
        double bottom = d.below() ? edge + .7 + depth : edge - .7;
        double y = bottom - depth / 2;
        if (prefix > 0) {
            if (text) ink.add(new Label(Mark.EXTENSION, d.content(), span.x, bottom - size * .25, d.style()));
            else glyph(ink, kind, span.x, bottom);
        }
        double start = span.x + (prefix == 0 ? 0 : prefix + .35);
        if (end > start) {
            if (kind.family() == PEDAL) y = d.below() ? bottom : bottom - depth;
            var offsets = span.changes.stream().filter(x -> x > start && x < end).map(x -> x - start).toList();
            ink.add(new ExtensionLine(kind, start, end, y, d.below(), span.first, last, offsets));
        }
        ranges.add(new Range(span.x, extent, bottom - depth, bottom));
    }
}
