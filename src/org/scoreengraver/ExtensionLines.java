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
    // Use one baseline for adjacent signs, hooks and release stars. Reserve
    // enough height for the tallest symbol even on line-only fragments.
    private static final double PEDAL_DEPTH = 2.2;

    private record Key(Extension.Kind family, String number) {}
    private record Span(Direction opening, double x, boolean first, List<PedalChange> changes, DirectionLine line) {
        Span(Direction opening, double x, boolean first) {
            this(opening, x, first, new ArrayList<>(), opening.extension().line());
        }

        Span continuation(double left) { return new Span(opening, left, false, new ArrayList<>(), line); }

        Span change(double at, DirectionLine next) {
            changes.add(new PedalChange(at, line.end().down() - line.end().up(), line.end().inset()));
            var joined = new DirectionLine(line.stroke(), false, line.start(), next.end(), line.width(), line.argb());
            return new Span(opening, x, first, changes, joined);
        }
    }

    private final Map<Key, Span> open = new LinkedHashMap<>();

    boolean continues() { return !open.isEmpty(); }

    void draw(List<Located> items, List<Ink> ink, List<Range> ranges, double left, double right,
              double top, double height) {
        open.replaceAll((key, span) -> span.continuation(left));
        drawGroup(items, ink, ranges, left, right, top, height, false);
        if (open.keySet().stream().noneMatch(key -> key.family == PEDAL)
                && items.stream().map(item -> item.direction().extension())
                        .noneMatch(e -> e != null && e.kind().family() == PEDAL)) return;
        double upper = edge(ranges, left, right, false, top, height);
        double lower = edge(ranges, left, right, true, top, height);
        drawGroup(items, ink, ranges, left, right, upper, lower - upper, true);
    }

    private void drawGroup(List<Located> items, List<Ink> ink, List<Range> ranges, double left, double right,
                           double top, double height, boolean pedals) {
        java.util.Set<Integer> joined = null;
        for (int i = 0; i < items.size(); i++) {
            if (joined != null && joined.contains(i)) continue;
            Located item = items.get(i);
            Direction d = item.direction();
            Extension e = d.extension();
            if (e == null || e.kind() == FIGURE || (e.kind().family() == PEDAL) != pedals) continue;
            var key = new Key(e.kind().family(), e.number());
            double x = Math.max(left, Math.min(right, item.x()));
            switch (e.action()) {
                case SINGLE -> symbol(Symbol.of(e), x, d.below(), ink, ranges, left, right, top, height,
                        e.ornamentSigns(), e.line().argb(), e.appearance());
                case START, RESUME -> {
                    if (e.kind() == PEDAL_SIGNS) symbol(Symbol.of(e), x, d.below(), ink, ranges, left, right, top, height,
                            OrnamentSigns.NONE, e.line().argb());
                    double prefix = d.value().isBlank() ? Symbol.of(e).width * e.appearance().scale()
                            : lineWidth(d, d.content(), d.style().size());
                    double offset = d.placement().minimumDistance() == null ? 0 : d.placement().x();
                    double start = Math.max(left, Math.min(x - .55 + offset, right - prefix - .8));
                    open.put(key, new Span(d, start, e.action() == Extension.Action.START));
                }
                case CHANGE -> {
                    Span span = open.get(key);
                    if (span != null) span.changes.add(PedalChange.standard(x, span.opening.below()));
                }
                case END, DISCONTINUE -> {
                    Span span = open.remove(key);
                    if (span == null) continue;
                    // Adjacent slanted hooks form a pedal change. Keep each
                    // native link independent until both sides are known.
                    if (pedals && span.line.end().inset() > 0 && !span.line.end().arrow()) {
                        int next = matchingHook(items, i, span, joined);
                        if (next >= 0) {
                            if (joined == null) joined = new java.util.HashSet<>();
                            joined.add(next);
                            var start = items.get(next).direction().extension();
                            open.put(new Key(PEDAL, start.number()), span.change(x, start.line()));
                            continue;
                        }
                    }
                    boolean signs = span.opening.extension().kind() == PEDAL_SIGNS;
                    if (!signs) fragment(span, x, e, left, right, ink, ranges, top, height);
                    else if (e.action() == Extension.Action.END && e.sign() != Extension.PedalSign.NONE)
                        symbol(Symbol.LIFT, x, span.opening.below(), ink, ranges, left, right, top, height, OrnamentSigns.NONE, span.line.argb());
                }
            }
        }
        for (Span span : open.values()) {
            var kind = span.opening.extension().kind();
            if ((kind.family() == PEDAL) == pedals && kind != PEDAL_SIGNS)
                fragment(span, right, null, left, right, ink, ranges, top, height);
        }
    }

    private static int matchingHook(List<Located> items, int index, Span span, java.util.Set<Integer> joined) {
        double x = items.get(index).x();
        for (int i = index + 1; i < items.size() && items.get(i).x() == x; i++) {
            if (joined != null && joined.contains(i)) continue;
            Direction d = items.get(i).direction();
            Extension e = d.extension();
            if (e != null && e.kind() == PEDAL_HOOK && e.action() == Extension.Action.START
                    && d.below() == span.opening.below() && e.line().start().inset() > 0
                    && e.line().start().equals(span.line.end()) && e.line().stroke().equals(span.line.stroke())
                    && e.line().width() == span.line.width() && e.line().argb() == span.line.argb()) return i;
        }
        return -1;
    }

    /** Printed widths and vertical clearance in staff spaces at the selected scale. */
    private enum Symbol {
        NONE(0, 0), PED(0xe650, 3.6), P(0xe651, 1.76),
        SOST(0xe659, 3.9), S(0xe65a, 1.48), LIFT(0xe655, 1.6),
        TRILL_MARK(0xe566, 2.1);

        final int code;
        final double width;

        Symbol(int code, double width) {
            this.code = code;
            this.width = width;
        }

        double depth() {
            return this == TRILL_MARK ? 1.7 : PEDAL_DEPTH;
        }

        static Symbol of(Extension e) {
            return switch (e.kind()) {
                case TRILL -> TRILL_MARK;
                case RELEASE -> LIFT;
                case PEDAL, PEDAL_SIGNS -> switch (e.sign()) {
                    case PED, DEFAULT -> PED;
                    case SOST -> SOST;
                    case P -> P;
                    case S -> S;
                    case LIFT -> LIFT;
                    case NONE -> NONE;
                };
                default -> NONE;
            };
        }

        void draw(List<Ink> ink, double x, double bottom, int argb) { draw(ink, x, bottom, argb, 1); }

        void draw(List<Ink> ink, double x, double bottom, int argb, double magnification) {
            double scale = (this == TRILL_MARK ? 1 : .88) * magnification;
            ink.add(new Glyph(code, x, bottom, scale, false, scale, argb));
        }
    }

    private static void symbol(Symbol mark, double x, boolean below, List<Ink> ink, List<Range> ranges,
                               double left, double right, double top, double height) {
        symbol(mark, x, below, ink, ranges, left, right, top, height, OrnamentSigns.NONE, NoteColors.BLACK);
    }

    private static void symbol(Symbol mark, double x, boolean below, List<Ink> ink, List<Range> ranges,
                               double left, double right, double top, double height, OrnamentSigns signs, int argb) {
        symbol(mark, x, below, ink, ranges, left, right, top, height, signs, argb, Extension.SymbolAppearance.STANDARD);
    }

    private static void symbol(Symbol mark, double x, boolean below, List<Ink> ink, List<Range> ranges,
                               double left, double right, double top, double height, OrnamentSigns signs, int argb,
                               Extension.SymbolAppearance appearance) {
        double width = mark.width * appearance.scale(), depth = mark.depth() * appearance.scale();
        double gap = Math.max(0, .7 + appearance.distanceDelta());
        x = Math.max(left, Math.min(x - width / 2, right - width));
        double extra = Math.max(0, (signs.width() - width) / 2);
        double limit = edge(ranges, x - extra, x + width + extra, below, top, height);
        double above = signs.depth(false), under = signs.depth(true);
        double bottom = below ? limit + gap + depth + above : limit - gap - under;
        mark.draw(ink, x, bottom, argb, appearance.scale());
        signs.draw(ink, x + width / 2, bottom - depth, bottom);
        ranges.add(new Range(x - extra, x + width + extra, bottom - depth - above, bottom + under));
    }

    private static void fragment(Span span, double end, Extension closing, double left, double right,
                                 List<Ink> ink, List<Range> ranges, double top, double height) {
        boolean closed = closing != null && closing.action() == Extension.Action.END;
        boolean lift = closed && closing.sign() == Extension.PedalSign.LIFT;
        var d = span.opening;
        var kind = d.extension().kind();
        if (kind == BRACKET || kind.family() == DASHES) {
            textLine(span, end, closed ? closing.line() : null, left, right, ink, ranges, top, height);
            return;
        }
        if (NativeTrill.nativeKind(kind)) {
            double stop = closed ? end - 1.4 + (span.first ? d.placement().x() : 0) : end;
            NativeTrill.draw(d, span.first, closed, span.x, stop, right, ink, ranges, top, height);
            return;
        }
        if (kind.family() == VIBRATO) {
            vibrato(span, end, closed, left, right, ink, ranges, top, height);
            return;
        }
        Symbol mark = Symbol.of(d.extension());
        var appearance = d.extension().appearance();
        double prefix = span.first ? mark.width * appearance.scale() : 0;
        // A star replaces the closing hook. Keep its centre on the release
        // beat unless the system edge would clip it.
        double liftX = Math.min(end - Symbol.LIFT.width / 2, right - Symbol.LIFT.width);
        double lineEnd = lift ? liftX - .35 : end;
        double extent = Math.max(span.x + prefix, lift ? liftX + Symbol.LIFT.width : end);
        if (extent <= span.x) return;
        double depth = kind.family() == PEDAL ? PEDAL_DEPTH : prefix > 0 ? mark.depth() * appearance.scale() : .65;
        var signs = span.first ? d.extension().ornamentSigns() : OrnamentSigns.NONE;
        double signWidth = prefix > 0 ? prefix : Math.min(2, extent - span.x);
        double extra = Math.max(0, (signs.width() - signWidth) / 2);
        double signEdge = Math.max(extent, span.x + signWidth + extra);
        double edge = edge(ranges, span.x - extra, signEdge, d.below(), top, height);
        var line = span.line.fragment(span.first, closed && !lift ? closing.line() : null);
        double above = signs.depth(false), under = signs.depth(true);
        if (kind.family() == PEDAL) {
            double up = line.above(), down = line.below();
            for (var change : span.changes) {
                up = Math.max(up, -change.height());
                down = Math.max(down, change.height());
            }
            above = Math.max(above, up - (d.below() ? depth : 0));
            under = Math.max(under, down - (d.below() ? 0 : depth));
        }
        double gap = Math.max(0, .7 + appearance.distanceDelta());
        double bottom = d.below() ? edge + gap + depth + above : edge - gap - under;
        double y = bottom - depth / 2;
        if (prefix > 0) mark.draw(ink, span.x, bottom, line.argb(), appearance.scale());
        double start = span.x + (prefix == 0 ? 0 : prefix + .35);
        signs.draw(ink, span.x + signWidth / 2, bottom - depth, bottom);
        ranges.add(new Range(span.x - extra, signEdge, bottom - depth - above, bottom + under));
        if (lift) {
            if (liftX < start) symbol(Symbol.LIFT, end, d.below(), ink, ranges, span.x, right, top, height, OrnamentSigns.NONE, line.argb());
            else Symbol.LIFT.draw(ink, liftX, bottom, line.argb());
        }
        if (lineEnd > start) {
            if (kind.family() == PEDAL) y = d.below() ? bottom : bottom - depth;
            var notches = span.changes.stream().filter(c -> c.offset() > start && c.offset() < lineEnd)
                    .map(c -> new PedalChange(c.offset() - start, c.height(), c.reach())).collect(JavaCompat.immutableList());
            ink.add(new ExtensionLine(kind, start, lineEnd, y, d.below(), span.first, closed && !lift, line, notches));
        }
    }

    private static void textLine(Span span, double end, DirectionLine closing, double left, double right,
                                 List<Ink> ink, List<Range> ranges, double top, double height) {
        Direction d = span.opening;
        var labels = d.extension().text();
        var prefix = span.first ? d.content() : labels.continuation();
        var suffix = labels.end();
        boolean nativeInstruction = d.extension().kind() == NATIVE_TEXT;
        boolean centered = nativeInstruction && d.placement().vertical() == LabelPlacement.Vertical.MIDDLE;
        if (nativeInstruction && closing != null)
            end = Math.max(span.x, end - (centered ? 1.4 : 1.65) + (span.first ? d.placement().x() : 0));
        boolean first = !prefix.value().isBlank();
        boolean last = closing != null && !suffix.value().isBlank();
        if (!labels.visible() && !first && !last) return;

        double size = d.style().size();
        double lead = first ? lineWidth(d, prefix, size) : 0;
        double tail = last ? lineWidth(d, suffix, size) : 0;
        double suffixX = Math.max(left, Math.min(end + .35, right - tail));
        // A long continuation can consume an entire short fragment. Move
        // words outward one row before sacrificing the line or either hook.
        boolean stackEnd = last && suffixX - .35 < span.x + .85;
        double to = last && !stackEnd ? suffixX - .35 : end;
        boolean stackStart = first && span.x + lead + .35 > to - .85;
        double from = first && !stackStart ? span.x + lead + .35 : span.x;
        double extent = Math.min(right, Math.max(span.x + lead, last ? suffixX + tail : end));
        if (extent <= span.x) return;
        DirectionLine line = d.extension().line().fragment(span.first, closing);
        double half = nativeInstruction
                ? Math.max(.325, Math.max(first ? centeredHalf(prefix, size) : 0, last ? centeredHalf(suffix, size) : 0))
                : Math.max(.325, .625 * Math.max(first ? prefix.height(size) : 0, last ? suffix.height(size) : 0));
        double asc = nativeInstruction && !centered
                ? Math.max(first ? TextMetrics.inkAscent(prefix.value()) * prefix.height(size) : 0,
                        last ? TextMetrics.inkAscent(suffix.value()) * suffix.height(size) : 0) : half;
        double desc = nativeInstruction && !centered
                ? Math.max(first ? TextMetrics.inkDescent(prefix.value()) * prefix.height(size) : 0,
                        last ? TextMetrics.inkDescent(suffix.value()) * suffix.height(size) : 0) : half;
        double above = Math.max(asc, line.above() + line.width() / 2);
        double below = Math.max(desc, line.below() + line.width() / 2);
        double limit = edge(ranges, span.x, extent, d.below(), top, height);
        double gap = d.placement().minimumDistance(.7);
        double y = d.below() ? limit + gap + above : limit - gap - below;
        if (nativeInstruction && span.first)
            y = d.placement().baseline(y, top, height, d.below(), 0, 0);
        if (labels.visible() && to > from && !(nativeInstruction && stackStart))
            ink.add(new ExtensionLine(d.extension().kind(), from, to, y, d.below(), span.first, closing != null,
                    List.of(), line));
        ranges.add(new Range(span.x, extent, y - above, y + below));
        if (first) lineLabel(ink, ranges, d, prefix, span.x, lead, y, stackStart && !nativeInstruction, left, right, top, height);
        if (last) lineLabel(ink, ranges, d, suffix, suffixX, tail, y, stackEnd, left, right, top, height);
    }

    private static void vibrato(Span span, double end, boolean closed, double left, double right,
                                List<Ink> ink, List<Range> ranges, double top, double height) {
        Direction d = span.opening;
        var pattern = NativeVibrato.kind(d.extension().kind());
        double x = Math.max(left - pattern.left, Math.min(span.x, right - pattern.right));
        double stop = closed ? end - 1.4 + (span.first ? d.placement().x() : 0) : end;
        int count = Math.max(1, (int) Math.round((stop - x) / pattern.advance));
        count = Math.min(count, Math.max(1, 1 + (int) Math.floor((right - x - pattern.right) / pattern.advance)));
        double start = x + pattern.left, finish = x + (count - 1) * pattern.advance + pattern.right;
        double edge = edge(ranges, start, finish, d.below(), top, height);
        double gap = d.placement().minimumDistance(1);
        double near = d.below() ? edge + gap : edge - gap;
        if (span.first) near = d.placement().baseline(near, top, height, d.below(), 0, 0);
        double baseline = d.below() ? near + pattern.ascent : near - pattern.descent;
        int color = d.extension().line().argb();
        for (int i = 0; i < count; i++) ink.add(new Glyph(pattern.code, x + i * pattern.advance, baseline, 1, color));
        ranges.add(new Range(start, finish, baseline - pattern.ascent, baseline + pattern.descent));
    }

    private static double lineWidth(Direction direction, StyledText text, double size) {
        if (direction.placement().minimumDistance() == null) return text.width(size);
        double width = text.width(size, TextMetrics::instrumentEms);
        return text.runs().isEmpty() && direction.style().bold() ? width * 1.1 : width;
    }

    private static double centeredHalf(StyledText text, double size) {
        return (TextMetrics.inkAscent(text.value()) + TextMetrics.inkDescent(text.value())) * text.height(size) / 2;
    }

    private static void lineLabel(List<Ink> ink, List<Range> ranges, Direction d, StyledText words,
                                  double x, double width, double y, boolean stacked,
                                  double left, double right, double top, double height) {
        var style = d.style();
        List<StyledText> rows = List.of();
        // A continuation or end label may be wider than the entire system.
        // Keep words together and scale only if even a single word cannot fit.
        if (width > right - x && right > left) {
            var lines = words.balancedWrap(right - left, style.size());
            double widest = 0;
            for (var row : lines) widest = Math.max(widest, row.width(style.size()));
            if (widest > right - left) {
                double scale = (right - left) / widest;
                words = words.scaled(scale);
                style = style.withSize(style.size() * scale);
                lines = lines.stream().map(row -> row.scaled(scale)).collect(JavaCompat.immutableList());
                widest = right - left;
            }
            if (lines.size() > 1) rows = lines;
            width = widest;
            x = Math.max(left, Math.min(x, right - width));
            stacked = true;
        }
        double size = words.height(style.size());
        double leading = size * 1.25;
        if (stacked) {
            double depth = leading * Math.max(1, rows.size());
            double limit = edge(ranges, x, x + width, d.below(), top, height);
            double start = d.below() ? limit + .35 : limit - .35 - depth;
            y = start + leading / 2;
            ranges.add(new Range(x, x + width, start, start + depth));
        }
        double baseline = d.placement().minimumDistance() == null ? .375 * size
                : d.placement().vertical() == LabelPlacement.Vertical.MIDDLE
                        ? (TextMetrics.inkAscent(words.value()) - TextMetrics.inkDescent(words.value())) * size / 2 : 0;
        ink.add(new Label(Mark.EXTENSION, words, x, y + baseline, style, rows, leading));
    }
}
