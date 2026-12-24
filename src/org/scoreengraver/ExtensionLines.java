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

    private record Key(Extension.Kind family, String number, SystemDirections.Route route) implements SystemDirections.RoutedKey<Key> {
        static Key of(Direction direction) {
            var extension = direction.extension();
            return new Key(extension.kind().family(), extension.number(), SystemDirections.Route.of(direction));
        }
        @Override public Key local() { return new Key(family, number, SystemDirections.Route.LOCAL); }
    }
    private record Span(Direction opening, double x, boolean first, int fragment, List<PedalChange> changes, DirectionLine line) {
        Span(Direction opening, double x, boolean first) {
            this(opening, x, first, 0, new ArrayList<>(), opening.extension().line());
        }

        Extension.NativePosition nativePosition() { return opening.extension().nativePositions().segment(fragment); }

        LabelPlacement position() {
            var nativePosition = nativePosition();
            return nativePosition == null ? opening.placement() : nativePosition.position();
        }

        double endOffset() {
            var nativePosition = nativePosition();
            return nativePosition == null ? first ? opening.placement().x() : 0 : nativePosition.endOffsetX();
        }

        double nativeEnd(double end, boolean closed, double inset) {
            return end - (closed ? inset : 0) + endOffset();
        }

        Span local(double staffScale, double spaceMm) {
            var direction = NativeTextSizing.extensionAtStaff(opening, staffScale, spaceMm);
            if (direction == opening) return this;
            DirectionLine localLine = line.equals(opening.extension().line()) ? direction.extension().line() : line;
            return new Span(direction, x, first, fragment, changes, localLine);
        }

        Span continuation(double left, double staffScale, double spaceMm) {
            var next = local(staffScale, spaceMm).opening.extension().nativePositions().segment(fragment + 1);
            double x = left + (next == null ? 0 : next.position().x());
            return new Span(opening, x, false, fragment + 1, new ArrayList<>(), line);
        }

        Span change(double at, DirectionLine next) {
            changes.add(new PedalChange(at, line.end().down() - line.end().up(), line.end().inset()));
            var joined = new DirectionLine(line.stroke(), false, line.start(), next.end(), line.width(), line.argb());
            return new Span(opening, x, first, fragment, changes, joined);
        }
    }

    private final Map<Key, Span> open = new LinkedHashMap<>();

    boolean continues() { return continues(-1); }

    boolean continues(int staff) { return open.keySet().stream().anyMatch(key -> staff < 0 || key.route().localTo(staff)); }

    boolean hasSystemSpans() { return open.keySet().stream().anyMatch(key -> key.route().system()); }

    void moveSystemSpansTo(ExtensionLines target, int from, int to) { SystemDirections.move(open, target.open, from, to); }

    void draw(List<Located> items, List<Ink> ink, List<Range> ranges, double left, double right,
              double top, double height, double staffScale, double spaceMm) {
        open.replaceAll((key, span) -> span.continuation(left, staffScale, spaceMm));
        drawGroup(items, ink, ranges, left, right, top, height, false, top, height, staffScale, spaceMm);
        if (open.keySet().stream().noneMatch(key -> key.family == PEDAL)
                && items.stream().map(item -> item.direction().extension())
                        .noneMatch(e -> e != null && e.kind().family() == PEDAL)) return;
        double upper = edge(ranges, left, right, false, top, height);
        double lower = edge(ranges, left, right, true, top, height);
        drawGroup(items, ink, ranges, left, right, upper, lower - upper, true, top, height, staffScale, spaceMm);
    }

    private void drawGroup(List<Located> items, List<Ink> ink, List<Range> ranges, double left, double right,
                           double top, double height, boolean pedals, double staffTop, double staffHeight,
                           double staffScale, double spaceMm) {
        java.util.Set<Integer> joined = null;
        for (int i = 0; i < items.size(); i++) {
            if (joined != null && joined.contains(i)) continue;
            Located item = items.get(i);
            Direction source = item.direction();
            Direction d = NativeTextSizing.extensionAtStaff(source, staffScale, spaceMm);
            Extension e = d.extension();
            if (e == null || e.kind() == FIGURE || (e.kind().family() == PEDAL) != pedals) continue;
            var key = Key.of(d);
            double x = Math.max(left, Math.min(right, item.x()));
            switch (e.action()) {
                case SINGLE -> symbol(Symbol.of(e), x, d.below(), ink, ranges, left, right, top, height,
                        e.ornamentSigns(), e.line().argb(), e.appearance());
                case START, RESUME -> {
                    boolean nativeGlyphs = NativeTrill.nativeKind(e.kind()) || e.kind().family() == VIBRATO;
                    boolean nativeEmptyText = e.kind() == NATIVE_TEXT && d.value().isBlank()
                            && e.text().continuation().value().isBlank() && e.text().end().value().isBlank();
                    boolean nativePedal = nativePedal(d);
                    boolean hiddenPedal = e.kind() == PEDAL && !nativePedal && d.value().isBlank();
                    if (!e.text().visible() && (nativeGlyphs || nativeEmptyText || hiddenPedal)) continue;
                    if (e.kind() == PEDAL_SIGNS && !nativePedal) symbol(Symbol.of(e), x, d.below(), ink, ranges, left, right, top, height,
                            OrnamentSigns.NONE, e.line().argb());
                    double prefix = nativePedal ? NativePedal.measure(d.content(), d.style(), e.appearance().scale()).width()
                            : d.value().isBlank() ? Symbol.of(e).width * e.appearance().scale()
                            : lineWidth(d, d.content(), d.style().size());
                    double offset = d.placement().minimumDistance() == null ? 0 : d.placement().x();
                    // A hook-only MusicXML pedal starts at its beat, so a release
                    // at that same beat does not overlap it in the collision map.
                    double lead = e.kind() == PEDAL_HOOK && !nativePedal ? 0 : .55;
                    double start = Math.max(left, Math.min(x - lead + offset, right - prefix - .8));
                    Span opened = new Span(source, start, e.action() == Extension.Action.START);
                    open.put(key, opened);
                    if (e.kind() == PEDAL_SIGNS && nativePedal)
                        nativePedalSign(opened.local(staffScale, spaceMm), start, true, ink, ranges, top, height, staffTop, staffHeight);
                }
                case CHANGE -> {
                    Span span = open.get(key);
                    if (span != null) span.changes.add(PedalChange.standard(x, span.opening.below()));
                }
                case END, DISCONTINUE -> {
                    Span span = open.remove(key);
                    if (span == null) continue;
                    // A stop and fresh press at one beat are a real repedal.
                    // Draw the two hooks on one rail, leaving a release gap.
                    if (e.action() == Extension.Action.END && e.sign() != Extension.PedalSign.LIFT
                            && span.opening.extension().kind() == PEDAL_HOOK && !nativePedal(span.opening)) {
                        int next = matchingSplitHook(items, i, span, joined, key);
                        if (next >= 0) {
                            if (joined == null) joined = new java.util.HashSet<>();
                            joined.add(next);
                            Direction opening = items.get(next).direction();
                            if (!span.first && d.time().equals(Time.ZERO) && item.measureStart() <= left + .01)
                                open.put(key, new Span(opening, x, true));
                            else {
                                span.changes.add(new PedalChange(x, span.opening.below() ? -1.15 : 1.15, .36, true));
                                open.put(key, span);
                            }
                            continue;
                        }
                    }
                    // Adjacent slanted hooks form a pedal change. Keep each
                    // native link independent until both sides are known.
                    if (pedals && span.line.end().inset() > 0 && !span.line.end().arrow()) {
                        int next = matchingHook(items, i, span, joined, key.route());
                        if (next >= 0) {
                            if (joined == null) joined = new java.util.HashSet<>();
                            joined.add(next);
                            var start = items.get(next).direction();
                            open.put(Key.of(start), span.change(x, start.extension().line()));
                            continue;
                        }
                    }
                    span = span.local(staffScale, spaceMm);
                    boolean signs = span.opening.extension().kind() == PEDAL_SIGNS;
                    if (!signs) fragment(span, x, e, left, right, ink, ranges, top, height, staffTop, staffHeight);
                    else if (nativePedal(span.opening)) {
                        if (!span.first) nativePedalSign(span, span.x, true, ink, ranges, top, height, staffTop, staffHeight);
                        if (e.action() == Extension.Action.END)
                            nativePedalSign(span, x, false, ink, ranges, top, height, staffTop, staffHeight);
                    } else if (e.action() == Extension.Action.END && e.sign() != Extension.PedalSign.NONE)
                        symbol(Symbol.LIFT, x, span.opening.below(), ink, ranges, left, right, top, height, OrnamentSigns.NONE, span.line.argb());
                }
            }
        }
        for (Span source : open.values()) {
            var span = source.local(staffScale, spaceMm);
            var kind = span.opening.extension().kind();
            if ((kind.family() == PEDAL) != pedals) continue;
            if (kind != PEDAL_SIGNS)
                fragment(span, right, null, left, right, ink, ranges, top, height, staffTop, staffHeight);
            else if (!span.first && nativePedal(span.opening))
                nativePedalSign(span, span.x, true, ink, ranges, top, height, staffTop, staffHeight);
        }
    }

    private static int matchingHook(List<Located> items, int index, Span span, java.util.Set<Integer> joined, SystemDirections.Route route) {
        double x = items.get(index).x();
        for (int i = index + 1; i < items.size() && items.get(i).x() == x; i++) {
            if (joined != null && joined.contains(i)) continue;
            Direction d = items.get(i).direction();
            if (SystemDirections.Route.of(d).equals(route)
                    && NativePedal.joins(span.opening, span.line, span.nativePosition(), d)) return i;
        }
        return -1;
    }

    private static int matchingSplitHook(List<Located> items, int index, Span span,
                                          java.util.Set<Integer> joined, Key key) {
        double x = items.get(index).x();
        for (int i = index + 1; i < items.size() && items.get(i).x() == x; i++) {
            if (joined != null && joined.contains(i)) continue;
            Direction d = items.get(i).direction();
            Extension e = d.extension();
            if (e != null && e.kind() == PEDAL_HOOK && e.action() == Extension.Action.START
                    && Key.of(d).equals(key) && d.below() == span.opening.below() && !nativePedal(d)
                    && e.line().equals(span.line)) return i;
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
                                 List<Ink> ink, List<Range> ranges, double top, double height, double staffTop, double staffHeight) {
        boolean closed = closing != null && closing.action() == Extension.Action.END;
        boolean lift = closed && closing.sign() == Extension.PedalSign.LIFT;
        var d = span.opening;
        var kind = d.extension().kind();
        boolean nativeLine = kind == NATIVE_TEXT || NativeTrill.nativeKind(kind) || kind.family() == VIBRATO;
        if (nativeLine && !span.first && closed && end <= left) return;
        if (kind == BRACKET || kind.family() == DASHES) {
            int first = ink.size();
            textLine(span, end, closed ? closing.line() : null, left, right, ink, ranges, top, height);
            if (kind == NATIVE_TEXT || d.extension().number().startsWith("hairpin:")) wrapFragment(ink, first, d.extension());
            return;
        }
        if (NativeTrill.nativeKind(kind) || kind.family() == VIBRATO) {
            int first = ink.size();
            if (NativeTrill.nativeKind(kind)) {
                double stop = span.nativeEnd(end, closed, 1.4);
                NativeTrill.draw(d, span.position(), span.first, span.x, stop,
                        Math.max(right, stop), ink, ranges, top, height);
            } else vibrato(span, end, closed, right, ink, ranges, top, height);
            wrapFragment(ink, first, d.extension());
            return;
        }
        if (nativePedal(d)) {
            if (!span.first && closed && end <= left) return;
            int first = ink.size();
            nativePedalLine(span, end, closed ? closing.line() : null, ink, ranges, top, height, staffTop, staffHeight);
            wrapFragment(ink, first, d.extension());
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
                    .map(c -> new PedalChange(c.offset() - start, c.height(), c.reach(), c.split())).collect(JavaCompat.immutableList());
            ink.add(new ExtensionLine(kind, start, lineEnd, y, d.below(), span.first, closed && !lift, line, notches));
        }
    }

    private static boolean nativePedal(Direction direction) {
        return direction.extension().kind().family() == PEDAL && direction.extension().nativePositions().fallback() != null;
    }

    private static void nativePedalSign(Span span, double x, boolean opening, List<Ink> ink, List<Range> ranges,
                                        double top, double height, double staffTop, double staffHeight) {
        Direction d = span.opening;
        var extension = d.extension();
        double scale = extension.appearance().scale();
        StyledText startText = span.first ? d.content() : extension.text().continuation();
        var label = NativePedal.measure(opening ? startText : extension.text().end(), d.style(), scale);
        if (label.empty()) return;
        var startLabel = NativePedal.measure(startText, d.style(), scale);
        double start = opening ? x : span.nativeEnd(x, true, 1.4) - label.width() - label.bearing();
        double left = start + label.bearing(), right = left + label.width();
        double edge = edge(ranges, left, right, d.below(), top, height);
        double ascent = Math.max(label.ascent(), startLabel.ascent()), descent = Math.max(label.descent(), startLabel.descent());
        LabelPlacement position = span.position();
        double gap = position.minimumDistance(.7) + .04;
        double baseline = d.below() ? edge + gap + ascent : edge - gap - descent;
        baseline = position.baseline(baseline, staffTop, staffHeight, d.below(), 0, 0);
        int first = ink.size();
        label.draw(ink, start, baseline);
        ranges.add(new Range(left, right, baseline - label.ascent(), baseline + label.descent()));
        wrapFragment(ink, first, extension);
    }

    private static void nativePedalLine(Span span, double end, DirectionLine closing, List<Ink> ink, List<Range> ranges,
                                        double top, double height, double staffTop, double staffHeight) {
        Direction d = span.opening;
        var extension = d.extension();
        double scale = extension.appearance().scale();
        var prefix = NativePedal.measure(span.first ? d.content() : extension.text().continuation(), d.style(), scale);
        var suffix = NativePedal.measure(closing == null ? new StyledText("") : extension.text().end(), d.style(), scale);
        end = span.nativeEnd(end, closing != null, 1.4);
        DirectionLine line = span.line.fragment(span.first, closing);
        double start = span.x + prefix.width() + prefix.gap();
        double suffixX = end - suffix.width() - suffix.bearing();
        double finish = suffix.empty() ? end : suffixX - suffix.gap();
        double left = Math.min(span.x + prefix.bearing(), suffix.empty() ? end : suffixX + suffix.bearing());
        double right = Math.max(span.x + prefix.bearing() + prefix.width(), end);
        if (right <= left) return;
        double edge = edge(ranges, left, right, d.below(), top, height);
        double ascent = Math.max(prefix.ascent(), Math.max(suffix.ascent(), line.above() + line.width() / 2));
        double descent = Math.max(prefix.descent(), Math.max(suffix.descent(), line.below() + line.width() / 2));
        for (var change : span.changes) {
            ascent = Math.max(ascent, -change.height() + line.width() / 2);
            descent = Math.max(descent, change.height() + line.width() / 2);
        }
        LabelPlacement position = span.position();
        double gap = position.minimumDistance(.7) + .04;
        double baseline = d.below() ? edge + gap + ascent : edge - gap - descent;
        baseline = position.baseline(baseline, staffTop, staffHeight, d.below(), 0, 0);
        prefix.draw(ink, span.x, baseline);
        if (finish > start) {
            double lineEnd = finish;
            var notches = span.changes.stream().filter(c -> c.offset() > start && c.offset() < lineEnd)
                    .map(c -> new PedalChange(c.offset() - start, c.height(), c.reach(), c.split())).collect(JavaCompat.immutableList());
            ink.add(new ExtensionLine(extension.kind(), start, finish, baseline, d.below(), span.first, closing != null, line, notches));
        }
        suffix.draw(ink, suffixX, baseline);
        ranges.add(new Range(left, right, baseline - ascent, baseline + descent));
    }

    private static void textLine(Span span, double end, DirectionLine closing, double left, double right,
                                 List<Ink> ink, List<Range> ranges, double top, double height) {
        Direction d = span.opening;
        var labels = d.extension().text();
        var prefix = span.first ? d.content() : labels.continuation();
        var suffix = labels.end();
        boolean nativeInstruction = d.extension().kind() == NATIVE_TEXT;
        boolean preserveLine = !nativeInstruction || NativeInstructionLine.ordinary(d.extension().number());
        LabelPlacement position = span.position();
        boolean centered = nativeInstruction && position.vertical() == LabelPlacement.Vertical.MIDDLE;
        if (nativeInstruction)
            end = Math.max(span.x, span.nativeEnd(end, closing != null, NativeInstructionLine.endInset(d.extension().number())));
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
        boolean stackStart = first && span.x + lead + .35 > to - (preserveLine ? .85 : .1);
        double from = first && !stackStart ? span.x + lead + .35 : span.x;
        double extent = Math.min(right, Math.max(span.x + lead, last ? suffixX + tail : end));
        if (extent <= span.x) return;
        DirectionLine line = d.extension().line().fragment(span.first, closing);
        double half = nativeInstruction
                ? Math.max(first ? centeredHalf(prefix, size) : 0, last ? centeredHalf(suffix, size) : 0)
                : Math.max(.325, .625 * Math.max(first ? prefix.height(size) : 0, last ? suffix.height(size) : 0));
        double asc = nativeInstruction && !centered
                ? Math.max(first ? TextMetrics.inkAscent(prefix.value()) * prefix.height(size) : 0,
                        last ? TextMetrics.inkAscent(suffix.value()) * suffix.height(size) : 0) : half;
        double desc = nativeInstruction && !centered
                ? Math.max(first ? TextMetrics.inkDescent(prefix.value()) * prefix.height(size) : 0,
                        last ? TextMetrics.inkDescent(suffix.value()) * suffix.height(size) : 0) : half;
        if (nativeInstruction && position.vertical() == LabelPlacement.Vertical.TOP) {
            desc += asc;
            asc = 0;
        } else if (nativeInstruction && position.vertical() == LabelPlacement.Vertical.BOTTOM) {
            asc += desc;
            desc = 0;
        }
        double above = Math.max(asc, line.above() + line.width() / 2);
        double below = Math.max(desc, line.below() + line.width() / 2);
        double limit = edge(ranges, span.x, extent, d.below(), top, height);
        double gap = position.minimumDistance(.7);
        if (nativeInstruction && Math.abs(limit - (d.below() ? top + height : top)) < 1e-6) gap += .055;
        double y = d.below() ? limit + gap + above : limit - gap - below;
        if (nativeInstruction)
            y = position.baseline(y, top, height, d.below(), 0, 0);
        if (labels.visible() && to > from && (preserveLine || !stackStart))
            ink.add(new ExtensionLine(d.extension().kind(), from, to, y, d.below(), span.first, closing != null,
                    List.of(), line));
        ranges.add(new Range(span.x, extent, y - above, y + below));
        if (first) lineLabel(ink, ranges, d, prefix, span.x, lead, y, stackStart && preserveLine, left, right, top, height);
        if (last) lineLabel(ink, ranges, d, suffix, suffixX, tail, y, stackEnd, left, right, top, height);
    }

    private static void wrapFragment(List<Ink> ink, int first, Extension extension) {
        if (first == ink.size()) return;
        var parts = ink.subList(first, ink.size());
        var fragment = new ExtensionFragment(extension.kind(), extension.number(), extension.text().visible(), parts);
        parts.clear();
        ink.add(fragment);
    }

    private static void vibrato(Span span, double end, boolean closed, double right,
                                List<Ink> ink, List<Range> ranges, double top, double height) {
        Direction d = span.opening;
        var pattern = NativeVibrato.kind(d.extension().kind());
        double stop = span.nativeEnd(end, closed, 1.4);
        double limitX = Math.max(right, stop);
        double x = Math.min(span.x, limitX - pattern.right);
        int count = Math.max(1, (int) Math.round((stop - x) / pattern.advance));
        count = Math.min(count, Math.max(1, 1 + (int) Math.floor((limitX - x - pattern.right) / pattern.advance)));
        double start = x + pattern.left, finish = x + (count - 1) * pattern.advance + pattern.right;
        double edge = edge(ranges, start, finish, d.below(), top, height);
        var position = span.position();
        double gap = position.minimumDistance(1);
        if (Math.abs(edge - (d.below() ? top + height : top)) < 1e-6) gap += .055;
        double near = d.below() ? edge + gap : edge - gap;
        near = position.baseline(near, top, height, d.below(), 0, 0);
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
        double baseline = d.placement().minimumDistance() == null ? .375 * size : switch (d.placement().vertical()) {
            case MIDDLE -> (TextMetrics.inkAscent(words.value()) - TextMetrics.inkDescent(words.value())) * size / 2;
            case TOP -> TextMetrics.inkAscent(words.value()) * size;
            case BOTTOM -> -TextMetrics.inkDescent(words.value()) * size;
            case BASELINE -> 0;
        };
        ink.add(new Label(Mark.EXTENSION, words, x, y + baseline, style, rows, leading));
    }
}
