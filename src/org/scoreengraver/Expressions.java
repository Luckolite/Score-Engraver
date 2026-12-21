package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Score.Mark.*;

/** Keeps horizontal placement tied to the score grid and stacks overlapping marks vertically. */
final class Expressions {
    static final double HEADER_PADDING = 2;
    static final double REHEARSAL_NOTE_OFFSET = 1.15;
    private record Dynamic(double at, double left, double right, double axis, double incomingLimit) {
        static Dynamic place(Located item, List<Ink> ink, List<Range> ranges, BitSet rows,
                             double left, double right, double top, double height, boolean measuredHeader) {
            Direction d = item.direction;
            var metrics = DynamicGlyph.measure(d.value(), d.style());
            double scale = DynamicGlyph.scale(d.style());
            var frame = d.style().enclosure();
            boolean compound = metrics.compound() && !frame.visible();
            double width = metrics.width(), ascent = metrics.ascent(), descent = metrics.descent(), inset = metrics.inset();
            if (frame.visible()) {
                var box = metrics.frame(frame);
                width = box.width() + frame.stroke();
                ascent = box.ascent() + frame.stroke() / 2;
                descent = box.height() - box.ascent() + frame.stroke() / 2;
                inset = frame.stroke() / 2;
            }
            // Keep the onset for matching wedges, but inset the printed sign from a joined rule.
            double x = Math.max(left - 1, Math.min(right - width, Math.max(item.minimumX, item.x - width / 2)));
            x = d.placement().left(x, item.x, item.measureStart, width, Align.CENTER);
            boolean nativeClearance = d.placement().minimumDistance() != null;
            double edge = nativeClearance ? localEdge(ranges, x, x + width, d.below(), top, height, rows, true)
                    : edge(ranges, x, x + width, d.below(), top, height, rows);
            double gap = d.below() ? Math.max(.4, 2.05 - ascent) : Math.max(.4, 1 - descent);
            if (nativeClearance) {
                // The saved staff-relative offset and the local ink clearance are independent.
                gap = d.placement().minimumDistance(.5);
                edge = d.below() ? Math.max(edge, top + height + .055) : Math.min(edge, top - .055);
            }
            edge = cueEdge(ranges, rows, x, x + width, d.below(), edge, ascent + descent, gap);
            double y = nativeClearance ? (d.below() ? edge + ascent + gap : edge - descent - gap)
                    : (d.below() ? edge + Math.max(2.05, ascent + .4) : edge - Math.max(1, descent + .4));
            y = d.placement().baseline(y, top, height, d.below(), ascent, descent);
            if (compound) {
                double origin = x;
                for (int i = 0; i < d.value().length(); i++) {
                    var part = DynamicGlyph.code(d.value().charAt(i));
                    ink.add(new Label(DYNAMIC, part.text, origin - part.left(d.style()) * scale, y, d.style()));
                    origin += (part.width(d.style()) + DynamicGlyph.GAP) * scale;
                }
            } else ink.add(new Label(DYNAMIC, d.content(), x + inset, y, d.style()));
            rows.set(ranges.size());
            var bounds = new Range(x - .25, x + width + .25, y - ascent, y + descent);
            var glyph = !measuredHeader || frame.visible() ? null : DynamicGlyph.find(d.value());
            if (glyph != null) bounds = bounds.withPreciseParts(glyph.bands(x, y, d.style()).stream()
                    .map(band -> new Range(band.left(), band.right(), band.top(), band.bottom()).withPrecisePadding(0))
                    .collect(JavaCompat.immutableList()));
            ranges.add(bounds);
            return new Dynamic(item.x, x, x + width, y - .55 * scale, item.incomingLimit);
        }
    }
    private record Pin(boolean below, boolean growing, double x, boolean continuation, Dynamic start, WedgeStyle style,
                       LabelPlacement position, double measureStart, Double incomingGap, boolean joined, int segmentIndex) {
        Pin next(double left) {
            var vertical = new LabelPlacement(null, position.staffY(), 0, position.y(), null, position.vertical(), position.staffBottom());
            return new Pin(below, growing, left, true, null, style, vertical, Double.NaN, null, false, segmentIndex + 1);
        }
    }
    record Located(Direction direction, double x, double minimumX, double incomingLimit, double measureStart, double labelX) {
        Located(Direction direction, double x, double minimumX, double incomingLimit, double measureStart) {
            this(direction, x, minimumX, incomingLimit, measureStart, x);
        }
    }
    private record VerticalContour(double top, double bottom) {}

    record Range(double left, double right, double top, double bottom, double slope,
                 double precisePadding, List<Range> preciseParts, VerticalContour localContour) {
        Range(double left, double right, double top, double bottom) { this(left, right, top, bottom, 0); }
        Range(double left, double right, double top, double bottom, double slope) {
            this(left, right, top, bottom, slope, .45, List.of(), null);
        }
        Range withPrecisePadding(double padding) {
            return new Range(left, right, top, bottom, slope, padding, preciseParts, localContour);
        }
        Range withPreciseParts(List<Range> parts) {
            return new Range(left, right, top, bottom, slope, precisePadding, parts, localContour);
        }
        Range withLocalContour(double inkTop, double inkBottom) {
            return new Range(left, right, top, bottom, slope, precisePadding, preciseParts, new VerticalContour(inkTop, inkBottom));
        }

        double localTop(double start, double end) {
            double offset = slope >= 0 ? Math.max(0, start - left) : Math.max(0, right - end);
            return top + Math.abs(slope) * offset;
        }

        double localBottom(double start, double end) {
            double offset = slope >= 0 ? Math.max(0, right - end) : Math.max(0, start - left);
            return bottom - Math.abs(slope) * offset;
        }

        boolean intersects(double start, double end) { return start < right && end > left; }
    }

    private record Shift(double x, String label, String openingLabel, boolean below, OctaveStyle style, boolean first,
                         boolean printed, LabelPlacement position, int segmentIndex) {
        Shift next(double left) {
            int index = segmentIndex + 1;
            var saved = style.segment(index);
            LabelPlacement nextPosition = position;
            if (!style.nativeSegments().isEmpty() || style.fallback() != null) {
                nextPosition = saved == null ? LabelPlacement.AUTO : saved.position();
                left += nextPosition.x();
                // Modern native continuation labels precede the first music column.
                if (nextPosition.minimumDistance() != null) left -= .5;
            }
            return new Shift(left, style.continuation(), openingLabel, below, style, false, printed, nextPosition, index);
        }

        double endOffset(boolean stop) {
            var segment = style.segment(segmentIndex);
            if (segment != null) return segment.endOffsetX();
            return stop && style.nativeSegments().isEmpty() && style.fallback() == null ? style.endOffsetX() : 0;
        }
    }
    private final Map<OctaveSpan.Key, Shift> octaves = new java.util.LinkedHashMap<>();
    private ExtensionLines extensions;
    private FigureLines figures;
    private record WedgeKey(String number, SystemDirections.Route route) implements SystemDirections.RoutedKey<WedgeKey> {
        static WedgeKey of(Direction direction) { return new WedgeKey(direction.value(), SystemDirections.Route.of(direction)); }
        @Override public WedgeKey local() { return new WedgeKey(number, SystemDirections.Route.LOCAL); }
        @Override public int hashCode() { return route.system() ? java.util.Objects.hash(number, route) : number.hashCode(); }
    }
    private final Map<WedgeKey, Pin> open = new HashMap<>();
    private final List<Located> items = new ArrayList<>();

    boolean continues() { return continues(-1); }

    boolean continues(int staff) {
        return octaves.entrySet().stream().anyMatch(entry -> entry.getValue().printed()
                       && (staff < 0 || entry.getKey().route().localTo(staff)))
                || open.keySet().stream().anyMatch(key -> staff < 0 || key.route().localTo(staff))
                || (extensions != null && extensions.continues(staff)) || (figures != null && figures.continues());
    }

    /** Keep logical source spans alive when a different staff leads the next system. */
    void moveSystemSpansTo(Expressions target, int from, int to) {
        SystemDirections.move(open, target.open, from, to);
        SystemDirections.move(octaves, target.octaves, from, to);
        if (extensions != null && extensions.hasSystemSpans()) {
            if (target.extensions == null) target.extensions = new ExtensionLines();
            extensions.moveSystemSpansTo(target.extensions, from, to);
        }
    }

    private final List<Range> measureNumbers = new ArrayList<>();
    private record PendingNumber(List<MeasureNumbers.Placed> placements, int index, MeasureNumbers.Appearance appearance,
                                 double factor, double localSize, double rule, double height) {}
    private final List<PendingNumber> pendingNumbers = new ArrayList<>();
    private final List<Range> numberHeader = new ArrayList<>();

    void numberHeader(List<Ink> header) {
        if (pendingNumbers.stream().noneMatch(request -> request.appearance.headerClearance())) return;
        for (Ink item : ScaledObstacles.collect(header)) {
            if (!(item instanceof Glyph glyph)) continue;
            var metrics = SmuflGlyphs.find(glyph.code());
            if (metrics != null) {
                var mark = SmuflGlyphs.mark(glyph, metrics);
                numberHeader.add(new Range(mark.left(), mark.right(), mark.top(), mark.bottom()));
            }
        }
    }


    void reserveNumber(List<MeasureNumbers.Placed> placements, int index, MeasureNumbers.Appearance appearance,
                       double factor, double localSize, double rule, double height) {
        if (appearance.xmlCoordinates() || !appearance.automaticPosition()) {
            reserveNumber(placements.get(index).bounds(), factor);
        } else pendingNumbers.add(new PendingNumber(placements, index, appearance, factor, localSize, rule, height));
    }

    private void resolveNumbers(List<Range> ranges) {
        for (var request : pendingNumbers) {
            var placement = request.placements.get(request.index);
            double factor = request.factor;
            boolean below = request.appearance.below();
            double x = placement.bounds().left() / factor, right = placement.bounds().right() / factor;
            double top = request.rule / factor, height = request.height / factor;
            double edge = localEdge(ranges, x, right, below, top, height, null, true);
            if (request.appearance.headerClearance()) {
                double opening = localEdge(numberHeader, x, right, below, top, height);
                edge = below ? Math.max(edge, opening) : Math.min(edge, opening);
            }
            edge *= factor;
            double gap = request.appearance.minimumDistance() * request.localSize;
            placement = placement.clear(edge + (below ? gap : -gap), request.rule + (below ? request.height : 0), below);
            request.placements.set(request.index, placement);
            reserveNumber(placement.bounds(), factor);
        }
        pendingNumbers.clear();
        numberHeader.clear();
    }


    void reserveNumber(double x, double width, double top, double factor) {
        reserveNumber(new Range(x, x + width, top * factor - 3, top * factor), factor);
    }

    void reserveNumber(Range bounds, double factor) {
        measureNumbers.add(new Range(bounds.left / factor, bounds.right / factor,
                bounds.top / factor, bounds.bottom / factor));
    }

    void add(Direction direction, double x) {
        add(direction, x, Double.NEGATIVE_INFINITY);
    }

    void add(Direction direction, double x, double minimumX) {
        add(direction, x, minimumX, Double.POSITIVE_INFINITY);
    }

    void add(Direction direction, double x, double minimumX, double incomingLimit) {
        add(direction, x, minimumX, incomingLimit, Double.NaN);
    }

    void addAtMeasure(Direction direction, double x, double measureStart) {
        addAtMeasure(direction, x, measureStart, x);
    }

    void addAtMeasure(Direction direction, double x, double measureStart, double labelX) {
        add(direction, x, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, measureStart, labelX);
    }

    private void add(Direction direction, double x, double minimumX, double incomingLimit, double measureStart) {
        add(direction, x, minimumX, incomingLimit, measureStart, x);
    }

    private void add(Direction direction, double x, double minimumX, double incomingLimit, double measureStart, double labelX) {
        if (direction.mark() == FIGURED_BASS || FigureLines.isFigure(direction)) {
            if (figures == null) figures = new FigureLines();
        } else if (direction.extension() != null && extensions == null) extensions = new ExtensionLines();
        if (Fermata.isHold(direction.mark()) || direction.mark() == BREATH
                || direction.mark() == SIGN || direction.mark() == JUMP) {
            for (Located old : items)
                if (old.x == x && old.direction.mark() == direction.mark() && old.direction.below() == direction.below()
                        && old.direction.value().equals(direction.value())) return;
        }
        items.add(new Located(direction, x, minimumX, incomingLimit, measureStart, labelX));
    }

    record Extent(double top, double bottom, Skyline skyline, Skyline lyricSkyline) {
        Extent(double top, double bottom, Skyline skyline) { this(top, bottom, skyline, skyline); }
    }

    private static void multiRestRanges(List<Range> ranges, MultiRest rest) {
        double reach = rest.symbols() ? 1 : Math.max(rest.style().height(), rest.style().thickness()) / 2;
        ranges.add(new Range(rest.left(), rest.right(), rest.centerY() - reach, rest.centerY() + reach));
        if (rest.numbered()) {
            double center = (rest.left() + rest.right()) / 2, half = rest.numberWidth() / 2;
            ranges.add(new Range(center - half, center + half, rest.numberY() - 1.2, rest.numberY() + 1.05));
        }
    }

    private static void slideRange(List<Range> ranges, Slide slide) {
        double pad = slide.clearance(), label = slide.captionClearance();
        ranges.add(new Range(slide.x() - label, slide.endX() + label,
                Math.min(slide.y(), slide.endY()) - pad - label, Math.max(slide.y(), slide.endY()) + pad));
    }

    /** Local staff-size transforms preserve complex ink in a drawing group. */
    private static void scaledRanges(List<Range> ranges, Scaled scaled) {
        var local = new ArrayList<Range>();
        for (Ink part : scaled.parts()) {
            if (part instanceof Scaled nested) scaledRanges(local, nested);
            else if (part instanceof MultiRest rest) multiRestRanges(local, rest);
            else if (part instanceof Slide slide) slideRange(local, slide);
            else if (part instanceof Label label && Fingering.sideAttached(label.mark())) local.add(Fingering.guitarRange(label));
            else if (part instanceof BendStroke bend) local.add(new Range(bend.left(), bend.right(), bend.top(), bend.bottom()));
            else if (part instanceof TremoloBarStroke graph) local.add(new Range(graph.left(), graph.right(), graph.top(), graph.bottom()));
        }
        double factor = scaled.factor();
        for (Range range : local) ranges.add(new Range(scaled.x() + factor * range.left(), scaled.x() + factor * range.right(),
                scaled.y() + factor * range.top(), scaled.y() + factor * range.bottom(), range.slope()));
    }

    Extent finish(List<Ink> ink, int first, double left, double right, double top, double height, double widthLimit) {
        return finish(ink, first, left, right, top, height, widthLimit, right);
    }

    Extent finish(List<Ink> ink, int first, double left, double right, double top, double height,
                  double widthLimit, double tempoRight) {
        return finish(ink, first, left, right, top, height, widthLimit, tempoRight, HEADER_PADDING);
    }

    Extent finish(List<Ink> ink, int first, double left, double right, double top, double height,
                  double widthLimit, double tempoRight, double headerPadding) {
        return finish(ink, first, left, right, top, height, widthLimit, tempoRight, headerPadding, false);
    }

    Extent finish(List<Ink> ink, int first, double left, double right, double top, double height,
                  double widthLimit, double tempoRight, double headerPadding, boolean lyricSkyline) {
        return finish(ink, first, left, right, top, height, widthLimit, tempoRight, headerPadding, lyricSkyline, left - 1);
    }

    Extent finish(List<Ink> ink, int first, double left, double right, double top, double height,
                  double widthLimit, double tempoRight, double headerPadding, boolean lyricSkyline, double nativeChordLeft) {
        return finish(ink, first, left, right, top, height, widthLimit, tempoRight, headerPadding, lyricSkyline,
                nativeChordLeft, false);
    }

    Extent finish(List<Ink> ink, int first, double left, double right, double top, double height,
                  double widthLimit, double tempoRight, double headerPadding, boolean lyricSkyline, double nativeChordLeft,
                  boolean measuredHeader) {
        return finish(ink, first, left, right, top, height, widthLimit, tempoRight, headerPadding, lyricSkyline,
                nativeChordLeft, right, measuredHeader);
    }

    Extent finish(List<Ink> ink, int first, double left, double right, double top, double height,
                  double widthLimit, double tempoRight, double headerPadding, boolean lyricSkyline,
                  double nativeChordLeft, double nativeChordRight, boolean measuredHeader) {
        return finish(ink, first, left, right, top, height, widthLimit, tempoRight, headerPadding, lyricSkyline,
                nativeChordLeft, nativeChordRight, measuredHeader, 1, TextMetrics.NATIVE_REFERENCE_SPACE_MM);
    }

    Extent finish(List<Ink> ink, int first, double left, double right, double top, double height,
                  double widthLimit, double tempoRight, double headerPadding, boolean lyricSkyline,
                  double nativeChordLeft, double nativeChordRight, boolean measuredHeader, double staffScale, double spaceMm) {
        List<Range> ranges = new ArrayList<>();
        double tempoClearanceTop = top - headerPadding, tempoClearanceBottom = top + height + headerPadding;
        boolean opticalHeads = items.stream().anyMatch(item -> (item.direction.mark() == DYNAMIC
                || item.direction.mark() == INSTRUMENT_CHANGE || item.direction.mark() == REHEARSAL)
                && item.direction.placement().minimumDistance() != null);
        Skyline skyline = new Skyline(widthLimit, top, top + height, measuredHeader ? .055 : .75, measuredHeader);
        for (int i = first; i < ink.size(); i++) {
            Ink op = ink.get(i);
            if (op instanceof MultiRest r) {
                multiRestRanges(ranges, r);
            } else if (op instanceof Scaled scaled) {
                scaledRanges(ranges, scaled);
            } else if (op instanceof Line l) {
                var bounds = new Range(Math.min(l.x(), l.endX()) - .2, Math.max(l.x(), l.endX()) + .2,
                        Math.min(l.y(), l.endY()), Math.max(l.y(), l.endY()));
                if (measuredHeader && (l.role() == LineRole.STEM || l.role() == LineRole.LEDGER))
                    bounds = bounds.withPrecisePadding(l.thickness() / 2 - .2);
                ranges.add(bounds);
            } else if (op instanceof Glyph g) {
                var attachment = StemAttachment.glyph(g.code());
                if (attachment != null) {
                    ranges.add(new Range(g.x() + attachment.left() * g.scale(), g.x() + attachment.right() * g.scale(),
                            g.y() - g.reach(-1), g.y() + g.reach(1)));
                    continue;
                }
                var tremolo = Tremolo.Unmeasured.glyph(g.code());
                if (tremolo != null) {
                    ranges.add(new Range(g.x() + tremolo.left * g.scale(), g.x() + tremolo.right * g.scale(),
                            g.y() - g.reach(-1), g.y() + g.reach(1)));
                    continue;
                }
                double radius = Notehead.radius(g.code());
                if (radius > 0) skyline.note(g.x(), g.x() + 2 * radius * g.scale(), g.y(), top, top + height);
                if (Notehead.opticalScaleForGlyph(g.code()) != 1) {
                    // Reserve the actual head and a fixed vertical clearance.
                    // Scaling a generic symbol box also scales its empty margins.
                    double half = .5 * (g.headLabel() == null ? g.scale() : g.verticalScale()) + .2;
                    var bounds = new Range(g.x(), g.x() + 2 * radius * g.scale(), g.y() - half, g.y() + half);
                    if (opticalHeads && g.headLabel() == null) {
                        double inkHalf = .52 * g.verticalScale();
                        bounds = bounds.withLocalContour(g.y() - inkHalf, g.y() + inkHalf);
                    }
                    if (measuredHeader) bounds = measuredHead(bounds, g);
                    ranges.add(bounds);
                    continue;
                }
                var ornament = Articulations.symbol(g.code());
                double width = ornament == null ? 1.4 : ornament.width();
                if (TabDurations.sign(g.code())) width = TabDurations.width(g.code());
                if (g.noteAccidental()) width = Math.max(width, Accidental.advance(g.code()));
                var bounds = new Range(g.x(), g.x() + Math.max(g.clefWidth(), width * g.scale()),
                        g.y() - g.reach(-1), g.y() + g.reach(1));
                ranges.add(measuredHeader && radius > 0 ? measuredHead(bounds, g) : bounds);
            } else if (op instanceof Label label && Fingering.sideAttached(label.mark())) {
                ranges.add(Fingering.guitarRange(label));
            } else if (op instanceof AmbitusMark a) {
                ranges.add(new Range(a.left(), a.right(), a.top(), a.bottom()));
            } else if (op instanceof BendStroke b) {
                ranges.add(new Range(b.left(), b.right(), b.top(), b.bottom()));
            } else if (op instanceof Slide s) {
                slideRange(ranges, s);
            } else if (op instanceof Curve c) {
                for (int j = 0; j < 8; j++) {
                    double a = j / 8.0, b = (j + 1) / 8.0;
                    ranges.add(new Range(c.xAt(a), c.xAt(b), Math.min(c.yAt(a), c.yAt(b)) - .2,
                            Math.max(c.yAt(a), c.yAt(b)) + .2));
                }
            } else if (op instanceof TupletMark t) {
                ranges.add(new Range(t.left(), t.right(), t.top(), t.bottom()));
            } else if (op instanceof TabNumber t) {
                double half = t.halfWidth();
                ranges.add(new Range(t.x() - half, t.x() + half, t.centerY() - t.halfHeight(), t.centerY() + t.halfHeight()));
            } else if (op instanceof Beam b) {
                ranges.add(new Range(Math.min(b.x(), b.endX()), Math.max(b.x(), b.endX()),
                        b.top(), b.bottom(), b.x() == b.endX() ? 0 : (b.endY() - b.y()) / (b.endX() - b.x())));
            }
        }
        resolveNumbers(ranges);
        octaves.replaceAll((key, span) -> span.next(left));
        items.sort(Comparator.comparingDouble(Located::x)
                .thenComparingInt(item -> item.direction.mark() == DYNAMIC ? 0 : 1));
        MarkRows instruments = null, techniques = null;
        for (Located item : items) {
            Mark mark = item.direction.mark();
            if (mark == INSTRUMENT_SYMBOL || mark == LITERAL_ORNAMENT) {
                if (instruments == null) instruments = new MarkRows(ranges, top, height, .55);
                InstrumentDirection.draw(item, ink, instruments, left, right);
            } else if (mark == FREE_SYMBOL) {
                var symbol = NativeSymbol.place(item, top);
                if (symbol != null) {
                    ink.add(symbol);
                    ranges.add(new Range(symbol.left(), symbol.right(), symbol.top(), symbol.bottom()));
                }
            } else if (mark == STRING_TUNINGS) {
                var tuningRows = new MarkRows(ranges, top, height, StringTunings.gap(item.direction()));
                StringTunings.place(item, ink, tuningRows, left, right);
            } else if (mark == TREMOLO_BAR) {
                var graph = item.direction.tremoloBar();
                var stroke = graph.place(item.x, top);
                ink.add(stroke);
                ranges.add(new Range(stroke.left(), stroke.right(), stroke.top(), stroke.bottom()));
            } else if (mark == BREATH)
                Breath.from(item.direction).draw(ink, ranges, item.direction, item.x, item.measureStart, top, height);
            else if (mark == OPEN_STRING || mark == FINGERING || mark == RIGHT_GUITAR_FINGERING || mark == BOW || mark == STRING_TECHNIQUE) {
                if (techniques == null) techniques = new MarkRows(ranges, top, height, .42);
                if (mark == FINGERING) Fingering.place(ink, techniques, item.direction, item.x, item.measureStart, right);
                else if (mark == RIGHT_GUITAR_FINGERING) Fingering.placeRight(ink, techniques, item.direction, item.x, item.measureStart, right);
                else StringTechnique.draw(ink, techniques, item.direction, item.x, item.measureStart);
            } else if (mark == LEGATO || Fermata.isHold(mark)) hold(ink, ranges, item, top, height);
        }
        // Octave lines hug the notes. Chord names and other text sit outside them.
        for (Located item : items) {
            Direction d = item.direction;
            if (d.mark() == OCTAVE) {
                var appearance = d.octave();
                var span = d.octaveSpan();
                String label = appearance.start() == null ? d.value() : appearance.start();
                double width = appearance.labelWidth(label, true, staffScale, spaceMm);
                double anchor = d.placement().left(item.x - .5, item.x, item.measureStart, width, Align.LEFT);
                octaves.put(span.key(SystemDirections.Route.of(d)), new Shift(anchor, label, label, d.below(), appearance, true,
                        span.printed(), d.placement(), 0));
            } else if (d.mark() == OCTAVE_CONTINUE) {
                var key = OctaveSpan.matching(octaves, d.octaveSpan().key(SystemDirections.Route.of(d)));
                if (key == null) continue;
                var previous = octaves.get(key);
                // An authored continuation belongs to the new fragment when the
                // line break survives pagination, never to the pitch timeline.
                if (previous.first || Double.isFinite(item.measureStart) && item.measureStart > left + .01) continue;
                var update = d.octaveSpan().continuation();
                var appearance = previous.style.continued(update);
                boolean printed = update == null || update.printed() == null ? previous.printed : update.printed();
                var requested = d.placement();
                String label = previous.label.isEmpty() ? previous.openingLabel : previous.label;
                double width = appearance.labelWidth(label, false, staffScale, spaceMm);
                double anchor = requested.left(previous.x, item.x, item.measureStart, width, Align.LEFT);
                var position = requested.equals(LabelPlacement.AUTO) ? previous.position : requested;
                octaves.put(key, new Shift(anchor, label, previous.openingLabel, previous.below, appearance, false,
                        printed, position, previous.segmentIndex));
            } else if (d.mark() == OCTAVE_END) {
                var key = OctaveSpan.matching(octaves, d.octaveSpan().key(SystemDirections.Route.of(d)));
                if (key == null) continue;
                var octave = octaves.remove(key);
                double anchor = d.placement().left(item.x, item.x, item.measureStart, 0, Align.LEFT);
                double end = Math.min(right, anchor + octave.endOffset(true));
                if (octave.printed) ottava(ink, ranges, octave, end, true, top, height, staffScale, spaceMm);
            }
        }
        for (Shift octave : octaves.values())
            if (octave.printed) ottava(ink, ranges, octave, Math.min(right, right + octave.endOffset(false)), false, top, height, staffScale, spaceMm);
        double figureTop = edge(ranges, left, right, false, top, height);
        double figureBottom = edge(ranges, left, right, true, top, height);
        if (figures != null) {
            figures.draw(items, ink, ranges, left, right, figureTop, figureBottom, top, top + height);
            if (!figures.continues()) figures = null;
        }
        var harmonyEdges = harmonyEdges(items, ranges, left, right, top, height, nativeChordLeft, nativeChordRight);
        double harmonyTop = harmonyEdges.top(), harmonyBottom = harmonyEdges.bottom();
        Dynamic above = null, below = null;
        BitSet cueRows = null, dynamicRows = null;
        open.replaceAll((key, pin) -> pin.next(left));
        for (int index = 0; index < items.size(); index++) {
            Located item = items.get(index);
            Direction d = item.direction;
            if (d.mark() == WORDS && repeatsRehearsal(index)) continue;
            Dynamic dynamic = d.below() ? below : above;
            if (dynamic != null && dynamic.at != item.x) dynamic = null;
            switch (d.mark()) {
                case DYNAMIC -> {
                    if (dynamicRows == null) dynamicRows = new BitSet();
                    var sign = Dynamic.place(item, ink, ranges, dynamicRows, left, right, top, height, measuredHeader);
                    if (d.below()) below = sign;
                    else above = sign;
                }
                case SIGN, JUMP, REPEAT_MARKER, REPEAT_OPEN_MARKER, REPEAT_JUMP -> Navigation.draw(d, item.x, ink, ranges, left, right, top, height, staffScale);
                case STRING_TUNINGS, TREMOLO_BAR, INSTRUMENT_SYMBOL, FREE_SYMBOL, LITERAL_ORNAMENT, FIGURED_BASS, BREATH, LEGATO, OPEN_STRING, FINGERING, LEFT_GUITAR_FINGERING, RIGHT_GUITAR_FINGERING, GUITAR_HAMMER_FINGERING, STYLED_FINGERING, BOW, STRING_TECHNIQUE, FERMATA, LEFT_FERMATA, RIGHT_FERMATA, OCTAVE, OCTAVE_END, OCTAVE_CONTINUE, EXTENSION -> { }
                case CRESCENDO, DIMINUENDO -> {
                    open.put(WedgeKey.of(d), new Pin(d.below(), d.mark() == CRESCENDO, item.x, false, dynamic, d.wedge(),
                            d.placement(), item.measureStart, null, false, 0));
                }
                case WEDGE_CONTINUE -> {
                    Pin pin = open.get(WedgeKey.of(d));
                    if (pin == null) continue;
                    var change = d.wedge().update();
                    Double gap = change == null || change.spread() == null ? null : change.spread() / 2;
                    boolean opening = pin.continuation && !pin.joined && (item.x <= left + 2
                            || d.time().equals(Time.ZERO) && item.measureStart <= left + .01);
                    if (!opening) {
                        if (gap == null) gap = pin.growing ? pin.style.height() / 2
                                : Math.min(pin.style.height(), pin.style.continuation()) / 2;
                        wedge(ink, ranges, pin, item.x, null, null, d.placement(), item.measureStart, right, top, height, gap, true);
                    }
                    var position = d.placement().equals(LabelPlacement.AUTO) ? pin.position : d.placement();
                    double startX = item.x;
                    if (!opening) {
                        startX = d.placement().left(item.x, item.x, item.measureStart, 0, Align.LEFT);
                        position = new LabelPlacement(null, position.staffY(), 0, position.y(), null,
                                position.vertical(), position.staffBottom());
                    }
                    open.put(WedgeKey.of(d), new Pin(pin.below, pin.growing, startX, true, null, pin.style.continued(change),
                            position, item.measureStart, gap, !opening, pin.segmentIndex));
                }
                case STOP -> {
                    Pin pin = open.remove(WedgeKey.of(d));
                    if (pin != null) {
                        Dynamic target = pin.below ? below : above;
                        if (target != null && target.at != item.x) target = null;
                        wedge(ink, ranges, pin, item.x, target, d.wedge(), d.placement(), item.measureStart, right, top, height);
                    }
                }
                default -> {
                    var literal = NativeTextSymbol.of(d);
                    if (literal != null) {
                        double width = literal.width(), rise = literal.rise(), drop = literal.drop();
                        double x = d.placement().left(item.labelX, item.labelX, item.measureStart, width, Align.LEFT);
                        x = Math.max(1, Math.min(Math.max(right, tempoRight) - width, x));
                        boolean cue = isStaffWords(d.mark()) || d.mark() == EXPRESSION;
                        double edge = localEdge(ranges, x, x + width, d.below(), top, height, cueRows, true);
                        edge = d.below() ? Math.max(edge, top + height + .055) : Math.min(edge, top - .055);
                        double gap = d.placement().minimumDistance(.5);
                        if (cue && cueRows != null)
                            edge = cueEdge(ranges, cueRows, x, x + width, d.below(), edge, rise + drop, gap);
                        double y = d.below() ? edge + rise + gap : edge - drop - gap;
                        y = d.placement().baseline(y, top, height, d.below(), rise, drop);
                        var mark = literal.mark(x, y);
                        ink.add(mark);
                        if (cue) {
                            if (cueRows == null) cueRows = new BitSet();
                            cueRows.set(ranges.size());
                        }
                        ranges.add(new Range(mark.left(), mark.right(), mark.top(), mark.bottom()));
                        continue;
                    }
                    if (d.modulation() != null) {
                        MetricLayout.place(d.modulation(), item.x, d.below(), ink, ranges, left, tempoRight, top, height);
                        continue;
                    }
                    if (d.raster() != null) {
                        var image = d.raster();
                        double scale = Math.min(1, (right - left + 1) / image.width());
                        double width = image.width() * scale, tall = image.height() * scale;
                        double x = d.placement().left(item.x - width / 2, item.x, item.measureStart, width, Align.CENTER);
                        x = Math.max(left - 1, Math.min(x, right - width));
                        double edge = edge(ranges, x, x + width, d.below(), top, height);
                        double y = d.below() ? edge + .5 : edge - .5 - tall;
                        y = d.placement().baseline(y, top, d.below(), 0, tall);
                        ink.add(new Raster(x, y, width, tall, image.asset()));
                        ranges.add(new Range(x, x + width, y, y + tall));
                        continue;
                    }
                    if (d.diagram() != null) {
                        var extent = d.diagram().reach(d.value(), d.stacks());
                        var position = d.diagram().position();
                        var coordinates = position.coordinates();
                        double center = diagramCenter(item, extent, left, right);
                        double x1 = center - extent.left(), x2 = center + extent.right();
                        double limit = localEdge(ranges, x1, x2, d.below(), top, height);
                        double size = d.diagram().height(d.value(), d.stacks());
                        var gap = d.diagram().spacing();
                        double clearance = Math.max(0, gap.clearance() - d.diagram().clearancePadding(d.below()));
                        double staff = position.gridBottom() ? 0 : gap.staff();
                        double y = d.below()
                                ? Math.max(top + height + staff, Math.max(limit, harmonyBottom) + clearance)
                                : Math.min(top - staff, Math.min(limit, harmonyTop) - clearance) - size;
                        if (!coordinates.equals(LabelPlacement.AUTO)) {
                            double grid = d.diagram().gridTop(d.value(), d.stacks())
                                    + (position.gridBottom() ? d.diagram().gridHeight() + d.diagram().nativeAnchorPadding() : 0);
                            if (position.automatic()) {
                                double origin = y + grid;
                                double adjusted = coordinates.baseline(origin, top, height, d.below(), 0, 0);
                                if (adjusted != origin) y = adjusted - grid;
                            } else y = top + coordinates.staffY() + coordinates.y() - grid;
                        }
                        double bottom = y + d.diagram().gridTop(d.value(), d.stacks()) + d.diagram().gridHeight();
                        var resolved = d.diagram().resolveFingerings(center, bottom, item.x, top);
                        ink.add(new Diagram(center, y, d.value(), resolved, d.stacks()));
                        ranges.add(new Range(x1, x2, y, y + size));
                        for (var finger : resolved.absoluteFingerBounds(center, bottom))
                            ranges.add(new Range(finger.left(), finger.right(), finger.top(), finger.bottom()));
                        continue;
                    }
                    boolean framed = d.mark() == REHEARSAL || d.style().enclosure().visible();
                    var frame = !framed ? null : d.mark() == HARMONY
                            ? HarmonyLayout.frame(d.value(), d.stacks(), d.style(), d.harmonyStructure())
                            : d.mark() == INSTRUMENT_CHANGE ? TextFrame.instrumentChange(d.content(), d.style())
                            : d.mark() == REHEARSAL ? TextFrame.rehearsal(d.content(), d.style())
                            : TextFrame.measure(d.content(), d.style());
                    List<StyledText> lines = framed ? frame.lines() : switch (d.mark()) {
                        case WORDS, NAVIGATION_WORDS, STICKING, PLAY_TECHNIQUE, SYSTEM_TEXT, INSTRUMENT_CHANGE, EXPRESSION -> d.content().lines();
                        default -> List.of(d.content());
                    };
                    double size = d.content().height(d.style().size());
                    double width = framed ? frame.width() : width(d, lines);
                    double beat = d.mark() == REHEARSAL ? item.x - REHEARSAL_NOTE_OFFSET : item.labelX;
                    Align fallback = switch (d.mark()) {
                        case REHEARSAL, STICKING -> Align.CENTER;
                        case HARMONY -> switch (d.harmonyAlign()) {
                            case LEFT -> Align.LEFT;
                            case CENTER -> Align.CENTER;
                            case RIGHT -> Align.RIGHT;
                        };
                        default -> Align.LEFT;
                    };
                    boolean nativeExpression = d.mark() == EXPRESSION && d.placement().minimumDistance() != null;
                    boolean nativeTempo = d.mark() == TEMPO && d.placement().minimumDistance() != null;
                    boolean nativeStaffText = d.mark() == WORDS && d.placement().minimumDistance() != null;
                    double textRight = d.mark() == INSTRUMENT_CHANGE || nativeExpression || nativeTempo || nativeStaffText
                            ? Math.max(right, tempoRight) : right;
                    double frameInset = framed && d.mark() == INSTRUMENT_CHANGE
                            ? (frame.width() - TextFrame.proportionalWidth(d.content(), d.style())) / 2 : 0;
                    boolean nativeMusic = d.content().hasNativeMusic();
                    double naturalLeft = item.labelX - (d.mark() == NAVIGATION_WORDS || nativeExpression || nativeTempo || nativeMusic && d.mark() != TEMPO ? 0 : .5) - frameInset;
                    double requested = d.placement().left(naturalLeft, beat, item.measureStart, width, fallback);
                    double textLeft = nativeTempo ? Math.max(1, Math.min(left - 1, item.labelX)) : left - 1;
                    double available = textRight - Math.max(textLeft, requested);
                    var rows = framed || lines.size() != 1 ? List.<StyledText>of()
                            : wrapDirection(d, width, available, size);
                    if (!rows.isEmpty()) {
                        lines = rows;
                        width = width(d, lines);
                    }
                    double x = d.mark() == HARMONY ? harmonyLeft(item, width, left, right, nativeChordLeft, nativeChordRight)
                            : Math.max(textLeft, Math.min(naturalLeft, textRight - width));
                    if (!nativeExpression && d.mark() != INSTRUMENT_CHANGE && (d.mark() == EXPRESSION || isStaffWords(d.mark())) && dynamic != null
                            && dynamic.right + .9 + width <= textRight) x = dynamic.right + .9;
                    boolean nativeRehearsal = d.mark() == REHEARSAL && d.placement().minimumDistance() != null;
                    if (d.mark() == REHEARSAL) {
                        double anchor = item.x - REHEARSAL_NOTE_OFFSET;
                        double centered = anchor - width / 2;
                        x = Math.max(1, Math.min(!nativeRehearsal && centered < left ? anchor - width : centered,
                                right - width));
                    }
                    if (d.mark() != HARMONY && !d.placement().equals(LabelPlacement.AUTO))
                        x = Math.max(1, Math.min(d.placement().left(x, beat, item.measureStart, width, fallback),
                                textRight - width));
                    if (nativeExpression && dynamic != null && d.placement().automatic()
                            && dynamic.right + .5 + width <= textRight) x = dynamic.right + .5;
                    boolean cue = !framed && (isStaffWords(d.mark()) || d.mark() == EXPRESSION);
                    boolean nativeInstrument = d.mark() == INSTRUMENT_CHANGE && d.placement().minimumDistance() != null;
                    boolean opticalLabel = nativeInstrument || nativeRehearsal || d.mark() == STICKING;
                    double edge = opticalLabel ? localEdge(ranges, x, x + width, d.below(), top, height, cueRows, true)
                            : d.mark() == HARMONY ? localEdge(ranges, x, x + width, d.below(), top, height)
                            : edge(ranges, x, x + width, d.below(), top, height, cue ? cueRows : null);
                    if (opticalLabel)
                        edge = d.below() ? Math.max(edge, top + height + .055) : Math.min(edge, top - .055);
                    if (d.mark() == REHEARSAL && !nativeRehearsal && x < left)
                        edge = d.below() ? Math.max(edge, top + height + HEADER_PADDING)
                                : Math.min(edge, top - HEADER_PADDING);
                    for (Range number : measureNumbers)
                        if (number.intersects(x, x + width))
                            edge = d.below() ? Math.max(edge, number.bottom) : Math.min(edge, number.top);
                    if (d.mark() == HARMONY) edge = harmonyClearance(d, edge);
                    if (framed) {
                        double margin = d.style().enclosure().visible() ? d.style().enclosure().stroke() / 2 : 0;
                        double gap = margin + (opticalLabel ? d.placement().minimumDistance(.5) : .35);
                        double start = d.below() ? edge + gap : edge - gap - frame.height();
                        if (d.mark() == STICKING && d.placement().automatic())
                            start = d.below() ? Math.max(start, top + height + 2) : Math.min(start, top - 1 - frame.height());
                        start = d.placement().baseline(start + frame.ascent(), top, height, d.below(),
                                frame.ascent(), frame.height() - frame.ascent()) - frame.ascent();
                        double baseline = start + frame.ascent();
                        if (d.mark() == HARMONY) {
                            baseline = harmonyEdges.baseline(d, baseline, frame.ascent(), frame.height() - frame.ascent());
                            start = baseline - frame.ascent();
                        }
                        var structure = d.harmonyStructure();
                        Range bounds = new Range(x - margin, x + width + margin, start - margin, start + frame.height() + margin);
                        if (d.mark() == HARMONY && structure.absoluteComponents()) {
                            var resolved = HarmonyLayout.resolveAbsolute(d.value(), d.stacks(), d.style(), structure, x, baseline, beat, top);
                            structure = resolved.structure();
                            bounds = new Range(x + resolved.left() - margin, x + resolved.right() + margin,
                                    baseline - resolved.rise() - margin, baseline + resolved.drop() + margin);
                        }
                        ink.add(new Label(d.mark(), d.content(), x, baseline, d.style(), List.of(), 0, d.stacks(), d.figureStyle(), structure));
                        ranges.add(bounds);
                        continue;
                    }
                    if (d.mark() == HARMONY && d.harmonyStructure().baselines() != HarmonyStructure.Baselines.INDEPENDENT)
                        edge = d.below() ? Math.max(edge, harmonyBottom) : Math.min(edge, harmonyTop);
                    double beatHeight = nativeMusic ? 0 : Metronome.ascent(d.value());
                    double depth = nativeMusic ? 0 : InstrumentDirection.descent(d.value());
                    double leading = Math.max(Math.max(2.35, 1.25 * size), beatHeight + Math.max(.7, depth));
                    double span = (lines.size() - 1) * leading;
                    double chordScale = d.mark() == HARMONY ? HarmonyFonts.scale(d.style()) : 1;
                    double ascent = switch (d.mark()) {
                        case TEMPO -> 2.75;
                        case HARMONY -> HarmonyLayout.ASCENT * chordScale;
                        default -> Math.max(1.65, .8 * size);
                    };
                    double padding = DegreeStack.padding(d.stacks()) * chordScale;
                    double rise = padding + Math.max(ascent, beatHeight);
                    double drop = padding + span + Math.max(.65, Math.max(depth, .25 * size));
                    boolean opticalText = (isStaffWords(d.mark()) || d.mark() == EXPRESSION || d.mark() == STICKING || d.mark() == SYSTEM_TEXT || d.mark() == TEMPO || nativeMusic)
                            && d.placement().minimumDistance() != null;
                    if (nativeTempo && d.placement().automatic()) {
                        // Retain the established system clearance for tempo instructions independently of their
                        // precise optical ink, so a change of music-text font does not pull a heading upward.
                        double priorRise = Math.max(2.75, Metronome.ascent(d.value()));
                        double priorDepth = InstrumentDirection.descent(d.value());
                        if (d.below()) tempoClearanceBottom = Math.max(tempoClearanceBottom, edge
                                + Math.max(2.05, priorRise + .4) + Math.max(.65, priorDepth));
                        else tempoClearanceTop = Math.min(tempoClearanceTop, edge
                                - Math.max(1, priorDepth + .35) - priorRise);
                    }
                    if (opticalText) {
                        if (nativeMusic)
                            edge = d.below() ? Math.max(edge, top + height + .055) : Math.min(edge, top - .055);
                        rise = drop = 0;
                        for (int i = 0; i < lines.size(); i++) {
                            var bounds = d.mark() == INSTRUMENT_CHANGE
                                    ? TextMetrics.instrumentChangeBounds(lines.get(i), d.style())
                                    : TextMetrics.inkBounds(lines.get(i), d.style().size());
                            rise = Math.max(rise, bounds.rise() - i * leading);
                            drop = Math.max(drop, bounds.drop() + i * leading);
                        }
                        rise = Math.max(rise, beatHeight);
                        drop = Math.max(drop, depth);
                    }
                    if (cue && cueRows != null)
                        edge = cueEdge(ranges, cueRows, x, x + width, d.below(), edge, rise + drop,
                                d.placement().minimumDistance(d.below() ? .4 : .35));
                    double y = d.below() ? edge + Math.max(2.05, Math.max(.8 * size, beatHeight) + .4)
                            : edge - Math.max(1, Math.max(depth, .25 * size) + .35) - span;
                    if (chordScale != 1) {
                        drop = padding + .65 * chordScale;
                        y = d.below() ? edge + rise + .1 : edge - drop - .35;
                    } else y += d.below() ? padding : -padding;
                    if (d.mark() == HARMONY && d.harmonyStructure().arranged()) {
                        var metrics = HarmonyLayout.metrics(d.value(), d.stacks(), d.style(), d.harmonyStructure());
                        rise = metrics.rise();
                        drop = metrics.drop();
                        double aboveDrop = drop, belowRise = rise;
                        if (d.harmonyStructure().typography().baselineText()
                                && d.harmonyStructure().baselines() != HarmonyStructure.Baselines.INDEPENDENT) {
                            aboveDrop = Math.max(drop, harmonyEdges.aboveDrop());
                            belowRise = Math.max(rise, harmonyEdges.belowRise());
                        }
                        y = d.below() ? edge + belowRise + .1 : edge - aboveDrop - .35;
                    }
                    if (plainAutomaticHarmony(d)) {
                        var optical = HarmonyLayout.plainOpticalMetrics(d.value(), d.style());
                        // Ordinary letter chords share the default row baseline, rising further only for local notation.
                        y = d.below() ? Math.max(top + height + 3.5, edge + .18 + Math.max(optical.rise(), harmonyEdges.belowRise()))
                                : Math.min(top - 2.5, edge - .18 - Math.max(optical.drop(), harmonyEdges.aboveDrop()));
                    }
                    double placementRise = rise, placementDrop = drop;
                    if (d.mark() == HARMONY && nativeHarmonyVertical(d)) {
                        var nominal = new HarmonyLayout.Metrics(width, rise, drop);
                        var vertical = harmonyVertical(d, nominal);
                        placementRise = vertical.rise();
                        placementDrop = vertical.drop();
                        // The bare staff keeps a one-space optical gap above its outer rule.
                        y = d.below() ? edge + vertical.belowClearance() : Math.min(edge, top - .75) - vertical.aboveClearance();
                    }
                    if (opticalText) {
                        double gap = d.placement().minimumDistance(.5);
                        y = d.below() ? edge + rise + gap : edge - drop - gap;
                        if (d.mark() == STICKING && d.placement().automatic())
                            y = d.below() ? Math.max(y, top + height + 2 + rise) : Math.min(y, top - 1 - drop);
                        if (!d.below() && d.placement().vertical() == LabelPlacement.Vertical.BASELINE)
                            y = d.placement().baseline(y + span, top, height, false, rise, drop) - span;
                        else y = d.placement().baseline(y, top, height, d.below(), rise, drop);
                    } else y = d.placement().baseline(y, top, height, d.below(), placementRise, placementDrop);
                    if (d.mark() == HARMONY) y = harmonyEdges.baseline(d, y, placementRise, placementDrop);
                    var structure = d.harmonyStructure();
                    Range bounds = new Range(x - .25, x + width + .25, y - rise, y + drop);
                    if (measuredHeader && d.placement().minimumDistance() != null && (d.mark() == WORDS || d.mark() == EXPRESSION)
                            && lines.size() == 1) {
                        Double opticalWidth = NativeFrameMetrics.italicWidth(lines.get(0));
                        if (opticalWidth != null) {
                            var vertical = TextMetrics.inkBounds(lines.get(0), d.style().size());
                            bounds = bounds.withPreciseParts(List.of(new Range(x - .1, x + opticalWidth + .1,
                                    y - vertical.rise(), y + vertical.drop()).withPrecisePadding(.05)));
                        }
                    }
                    if (d.mark() == HARMONY && structure.absoluteComponents()) {
                        var resolved = HarmonyLayout.resolveAbsolute(d.value(), d.stacks(), d.style(), structure, x, y, beat, top);
                        structure = resolved.structure();
                        bounds = new Range(x + resolved.left() - .25, x + resolved.right() + .25,
                                y - resolved.rise(), y + resolved.drop());
                    }
                    if (!rows.isEmpty()) {
                        ink.add(new Label(d.mark(), d.content(), x, y, d.style(), lines, leading));
                    } else {
                        for (int i = 0; i < lines.size(); i++)
                            if (!lines.get(i).value().isBlank())
                                ink.add(new Label(d.mark(), lines.get(i), x, y + i * leading, d.style(), List.of(), 0, d.stacks(), d.figureStyle(), structure));
                    }
                    if (cue) {
                        if (cueRows == null) cueRows = new BitSet();
                        cueRows.set(ranges.size());
                    }
                    ranges.add(bounds);
                }
            }
        }
        for (Pin pin : open.values()) wedge(ink, ranges, pin, right, null, null, LabelPlacement.AUTO,
                Double.NaN, right, top, height);
        if (extensions != null) extensions.draw(items, ink, ranges, left, right, top, height, staffScale, spaceMm);
        items.clear();
        measureNumbers.clear();
        double min = tempoClearanceTop, max = tempoClearanceBottom;
        Skyline lyrics = lyricSkyline ? new Skyline(widthLimit, top, top + height, .055, measuredHeader) : skyline;
        for (Range r : ranges) {
            if (lyrics != skyline) lyrics.include(r);
            skyline.include(r);
            min = Math.min(min, r.top);
            max = Math.max(max, r.bottom);
        }
        double pad = measuredHeader ? .055 : headerPadding;
        skyline.include(0, left, top - pad, top + height + pad);
        return new Extent(min, max, skyline, lyrics);
    }

    private static Range measuredHead(Range bounds, Glyph glyph) {
        if (glyph.headLabel() != null) return bounds.withPrecisePadding(0);
        var metrics = SmuflGlyphs.find(glyph.code());
        if (metrics == null) return bounds.withPrecisePadding(0);
        var mark = SmuflGlyphs.mark(glyph, metrics);
        // Keep conservative placement bounds for ordinary labels, while measured
        // staff spacing uses the actual glyph contour and independent clearance.
        return bounds.withPreciseParts(List.of(new Range(mark.left(), mark.right(), mark.top(), mark.bottom())
                .withPrecisePadding(0)));
    }

    // Some exports repeat a rehearsal label as staff words. Keep both source
    // directions, but reserve ink only once at the same staff, side and onset.
    private boolean repeatsRehearsal(int index) {
        Located words = items.get(index);
        int first = index;
        while (first > 0 && items.get(first - 1).x == words.x) first--;
        for (int j = first; j < items.size() && items.get(j).x == words.x; j++) {
            Direction mark = items.get(j).direction;
            if (mark.mark() == REHEARSAL && mark.below() == words.direction.below()
                    && mark.time().equals(words.direction.time()) && mark.value().equals(words.direction.value()))
                return true;
        }
        return false;
    }

    private static void hold(List<Ink> ink, List<Range> ranges, Located item, double top, double height) {
        Direction d = item.direction;
        boolean legato = d.mark() == LEGATO;
        Fermata hold = legato ? null : Fermata.shape(d.value());
        double scale = legato ? 1 : MarkAppearance.symbolScale(d);
        double width = legato ? d.value().length() * .92 : hold.width * scale;
        double x = item.x - width / 2;
        var position = legato ? LabelPlacement.AUTO : d.placement();
        x = position.left(x, item.x, item.measureStart, width, Align.CENTER);
        double size = legato ? 1.48 : hold.height * scale;
        double limit = edge(ranges, x, x + width, d.below(), top, height);
        double gap = position.minimumDistance(.42);
        double y = d.below() ? limit + gap : limit - gap - size;
        if (legato) ink.add(new Label(d.mark(), d.value(), x, y + 1.25));
        else {
            double natural = hold.baseline(y, d.below(), scale);
            double baseline = position.baseline(natural, top, height, d.below(), natural - y, y + size - natural);
            y += baseline - natural;
            ink.add(hold.glyph(x, y, d.below(), scale, d.style().argb()));
        }
        ranges.add(new Range(x, x + width, y, y + size));
    }

    private static boolean isStaffWords(Mark mark) { return mark == WORDS || mark == NAVIGATION_WORDS || mark == PLAY_TECHNIQUE || mark == INSTRUMENT_CHANGE; }

    private static List<StyledText> wrapDirection(Direction d, double width, double available, double size) {
        if (width <= available + 2 * size || (!isStaffWords(d.mark()) && d.mark() != SYSTEM_TEXT && d.mark() != EXPRESSION))
            return List.of();
        // Near the last barline allow a modest shift instead of a column of single words.
        double target = Math.max(available, Math.max(6 * size, width / 2));
        var rows = d.content().balancedWrap(target, textSize(d), TextMetrics::instrumentEms);
        return rows.size() > 1 ? rows : List.of();
    }

    private static double textSize(Direction d) {
        return d.style().size() * (d.style().bold() ? 1.1 : 1);
    }

    private static double width(Direction d, List<StyledText> lines) {
        double width = 0;
        for (StyledText line : lines) width = Math.max(width, width(d, line));
        return width;
    }

    private static double width(Direction d, StyledText line) {
        if (!line.runs().isEmpty()) {
            java.util.function.ToDoubleFunction<String> metrics = switch (d.mark()) {
                case TEMPO -> d.placement().minimumDistance() == null ? TextMetrics::ems : TextMetrics::instrumentEms;
                case WORDS, NAVIGATION_WORDS, STICKING, PLAY_TECHNIQUE, SYSTEM_TEXT, INSTRUMENT_CHANGE, EXPRESSION -> TextMetrics::instrumentEms;
                default -> TextMetrics::ems;
            };
            double width = line.width(textSize(d), metrics);
            if (!line.hasNativeMusic() && !NativeTextAdvance.applies(line))
                for (var run : line.runs()) width += InstrumentDirection.extraWidth(run.text(), run.style().size());
            return width;
        }
        int length = line.value().length();
        return switch (d.mark()) {
            case HARMONY -> HarmonyLayout.width(line.value(), d.stacks(), d.style(), d.harmonyStructure());
            case TEMPO -> 1.1 * length;
            case WORDS, NAVIGATION_WORDS, STICKING, PLAY_TECHNIQUE, SYSTEM_TEXT, INSTRUMENT_CHANGE, EXPRESSION ->
                    line.width(textSize(d), TextMetrics::instrumentEms)
                            + (line.hasNativeMusic() ? 0 : InstrumentDirection.extraWidth(line.value(), textSize(d)));
            default -> .86 * length;
        };
    }

    private record HarmonyEdges(double top, double bottom, double aboveDrop, double belowRise,
                                double upperAnchor, double lowerAnchor) {
        double baseline(Direction d, double natural, double rise, double drop) {
            if (!d.placement().automatic() || d.harmonyStructure().baselines() != HarmonyStructure.Baselines.ALIGNED) return natural;
            double inset = d.placement().verticalInset(rise, drop);
            return d.below() ? Math.max(natural, lowerAnchor + inset) : Math.min(natural, upperAnchor + inset);
        }
    }

    private record HarmonyVertical(double rise, double drop, double aboveClearance, double belowClearance) {}

    private static boolean plainAutomaticHarmony(Direction d) {
        return d.mark() == HARMONY && d.diagram() == null && !d.harmonyStructure().arranged() && d.stacks().isEmpty()
                && !d.style().hasExplicitAppearance() && d.style().size() == TextStyle.standard(HARMONY).size()
                && d.placement().staffY() == null && d.placement().y() == 0 && d.placement().automatic()
                && d.placement().vertical() == LabelPlacement.Vertical.BASELINE && HarmonyLayout.plainLetterChord(d.value());
    }

    private static boolean nativeHarmonyVertical(Direction d) {
        return d.harmonyStructure().baselines() != HarmonyStructure.Baselines.DEFAULT
                && d.placement().vertical() != LabelPlacement.Vertical.BASELINE;
    }

    private static HarmonyVertical harmonyVertical(Direction d, HarmonyLayout.Metrics nominal) {
        if (d.style().enclosure().visible()) {
            var frame = HarmonyLayout.frame(d.value(), d.stacks(), d.style(), d.harmonyStructure());
            double gap = .35 + d.style().enclosure().stroke() / 2;
            double drop = frame.height() - frame.ascent();
            return new HarmonyVertical(frame.ascent(), drop, drop + gap, frame.ascent() + gap);
        }
        var optical = d.harmonyStructure().typography().baselineText()
                ? HarmonyLayout.opticalMetrics(d.value(), d.stacks(), d.style(), d.harmonyStructure()) : nominal;
        double clearanceDrop = HarmonyLayout.opticalDropForClearance(nominal, optical, HarmonyFonts.scale(d.style()));
        return new HarmonyVertical(optical.rise(), clearanceDrop, clearanceDrop + .25, optical.rise() + .1);
    }

    private static HarmonyEdges harmonyEdges(List<Located> items, List<Range> ranges, double left, double right,
                                              double top, double height, double nativeChordLeft, double nativeChordRight) {
        double above = top, below = top + height, aboveDrop = 0, belowRise = 0;
        double upperAnchor = top, lowerAnchor = top + height;
        double upperNeed = 0, lowerNeed = 0;
        double previousUpperBeat = Double.NaN, previousLowerBeat = Double.NaN;
        for (Located item : items) {
            Direction d = item.direction();
            if (d.mark() != HARMONY || d.harmonyStructure().baselines() == HarmonyStructure.Baselines.INDEPENDENT) continue;
            double x, end;
            if (d.diagram() == null) {
                if (!d.placement().automatic()) continue;
                if (d.harmonyStructure().baselines() == HarmonyStructure.Baselines.ALIGNED) {
                    // The first chord on a side of a beat defines the aligned row.
                    // Further chords at that beat are positioned from their own
                    // offsets and the preceding chord's local ink.
                    if (d.below()) {
                        if (item.x() == previousLowerBeat) continue;
                        previousLowerBeat = item.x();
                    } else {
                        if (item.x() == previousUpperBeat) continue;
                        previousUpperBeat = item.x();
                    }
                    if (d.placement().staffY() != null) {
                        double requested = top + (d.placement().staffBottom() ? height : 0)
                                + d.placement().staffY() + d.placement().y();
                        if (d.below()) lowerAnchor = Math.max(lowerAnchor, requested);
                        else upperAnchor = Math.min(upperAnchor, requested);
                    }
                    if (nativeHarmonyVertical(d)) {
                        var nominal = HarmonyLayout.metrics(d.value(), d.stacks(), d.style(), d.harmonyStructure());
                        var vertical = harmonyVertical(d, nominal);
                        double inset = d.placement().verticalInset(vertical.rise(), vertical.drop());
                        if (d.below()) lowerNeed = Math.max(lowerNeed, vertical.belowClearance() - inset);
                        else upperNeed = Math.max(upperNeed, vertical.aboveClearance() + inset);
                    }
                }
                double width = HarmonyLayout.width(d.value(), d.stacks(), d.style(), d.harmonyStructure());
                if (plainAutomaticHarmony(d)) {
                    var optical = HarmonyLayout.plainOpticalMetrics(d.value(), d.style());
                    if (d.below()) belowRise = Math.max(belowRise, optical.rise());
                    else aboveDrop = Math.max(aboveDrop, optical.drop());
                } else if (d.harmonyStructure().typography().baselineText() && !nativeHarmonyVertical(d)) {
                    var metrics = HarmonyLayout.metrics(d.value(), d.stacks(), d.style(), d.harmonyStructure());
                    if (d.below()) belowRise = Math.max(belowRise, metrics.rise());
                    else aboveDrop = Math.max(aboveDrop, metrics.drop());
                }
                x = harmonyLeft(item, width, left, right, nativeChordLeft, nativeChordRight);
                end = x + width;
                if (d.harmonyStructure().absoluteComponents()) {
                    double inset = d.harmonyAlign().leftExtent(width);
                    var reach = HarmonyLayout.absoluteReach(d.value(), d.stacks(), d.style(), d.harmonyStructure(),
                            inset, Math.max(0, width - inset));
                    x = Math.min(x, item.x - reach.left());
                    end = Math.max(end, item.x + reach.right());
                }
            } else {
                if (!d.diagram().position().automatic()) continue;
                var extent = d.diagram().reach(d.value(), d.stacks());
                double center = diagramCenter(item, extent, left, right);
                x = center - extent.left();
                end = center + extent.right();
            }
            double edge = harmonyClearance(d, localEdge(ranges, x, end, d.below(), top, height));
            if (d.below()) below = Math.max(below, edge);
            else above = Math.min(above, edge);
        }
        if (upperNeed > 0) {
            double clearance = aboveDrop > 0 ? Math.max(upperNeed, aboveDrop + .35) : upperNeed;
            upperAnchor = Math.min(upperAnchor, Math.min(above, top - .75) - clearance);
        }
        if (lowerNeed > 0) {
            double clearance = belowRise > 0 ? Math.max(lowerNeed, belowRise + .1) : lowerNeed;
            lowerAnchor = Math.max(lowerAnchor, below + clearance);
        }
        return new HarmonyEdges(above, below, aboveDrop, belowRise, upperAnchor, lowerAnchor);
    }

    private static double harmonyClearance(Direction d, double edge) {
        if (!d.placement().automatic() || d.diagram() != null || d.harmonyStructure().baselines() == HarmonyStructure.Baselines.DEFAULT)
            return edge;
        // The normal native clearance already includes the half-space default.
        double change = d.placement().minimumDistance(.5) - .5;
        return d.below() ? edge + change : edge - change;
    }

    private static double harmonyLeft(Located item, double width, double left, double right,
                                      double nativeChordLeft, double nativeChordRight) {
        Direction d = item.direction();
        boolean nativePlacement = d.harmonyStructure().baselines() != HarmonyStructure.Baselines.DEFAULT;
        double boundary = nativePlacement ? nativeChordLeft : left - 1;
        if (nativePlacement) right = nativeChordRight;
        double x = Math.max(boundary, Math.min(item.x - d.harmonyAlign().leftExtent(width), right - width));
        if (!d.placement().equals(LabelPlacement.AUTO)) {
            Align alignment = switch (d.harmonyAlign()) {
                case LEFT -> Align.LEFT;
                case CENTER -> Align.CENTER;
                case RIGHT -> Align.RIGHT;
            };
            x = Math.max(1, Math.min(d.placement().left(x, item.x, item.measureStart, width, alignment), right - width));
        }
        return x;
    }

    private static double diagramCenter(Located item, FretDiagram.Reach extent, double left, double right) {
        double half = item.direction().diagram().gridWidth() / 2;
        var position = item.direction().diagram().position();
        var coordinates = position.coordinates();
        double requested = coordinates.equals(LabelPlacement.AUTO) ? item.x
                : coordinates.left(item.x - half, item.x, item.measureStart, 2 * half, Align.LEFT) + half;
        return Math.max(left + extent.left(), Math.min(requested, right - extent.right()));
    }

    static double edge(List<Range> ranges, double x, double end, boolean below, double top, double height) {
        return edge(ranges, x, end, below, top, height, null);
    }

    private static double edge(List<Range> ranges, double x, double end, boolean below,
                               double top, double height, BitSet skip) {
        double edge = below ? top + height : top;
        for (int i = 0; i < ranges.size(); i++) {
            Range range = ranges.get(i);
            if (!range.intersects(x, end) || skip != null && skip.get(i)) continue;
            edge = below ? Math.max(edge, range.bottom) : Math.min(edge, range.top);
        }
        return edge;
    }

    // Stagger overlapping cues. An earlier cue can sit farther from the staff
    // than necessary at this onset, leaving a usable row closer to the notes.
    private static double cueEdge(List<Range> ranges, BitSet rows, double x, double end,
                                  boolean below, double edge, double extent, double gap) {
        // Reserve the baseline gap on both sides of a candidate row.
        double required = extent + 2 * gap - 1e-8;
        int retry = -1;
        for (int i = rows.nextSetBit(0); i >= 0; i = rows.nextSetBit(i + 1)) {
            Range range = ranges.get(i);
            double next = below ? range.bottom : range.top;
            if (!range.intersects(x, end) || (below ? next <= edge : next >= edge)) continue;
            double distance = below ? range.top - edge : edge - range.bottom;
            if (distance >= required) {
                if (retry < 0) retry = i;
                continue;
            }
            edge = next;
            // Only farther rows previously skipped could now overlap.
            if (retry >= 0) {
                i = retry - 1;
                retry = -1;
            }
        }
        return edge;
    }

    /** Only marks in this group can reuse each other's vertical gaps. */
    static final class MarkRows {
        private final BitSet rows = new BitSet();
        private final List<Range> ranges;
        private final double top, height, gap;

        MarkRows(List<Range> ranges, double top, double height, double gap) {
            this.ranges = ranges;
            this.top = top;
            this.height = height;
            this.gap = gap;
        }

        double reserve(double x, double end, double pad, boolean below, double ascent, double descent) {
            return reserve(x, end, pad, below, ascent, descent, LabelPlacement.AUTO);
        }

        double reserve(double x, double end, double pad, boolean below, double ascent, double descent,
                       LabelPlacement position) {
            return reserve(x, end, pad, below, ascent, descent, position, gap);
        }

        double reserve(double x, double end, double pad, boolean below, double ascent, double descent,
                       LabelPlacement position, double clearance) {
            double limit = edge(ranges, x - pad, end + pad, below, top, height, rows);
            limit = cueEdge(ranges, rows, x - pad, end + pad, below, limit, ascent + descent, clearance);
            double baseline = below ? limit + clearance + ascent : limit - clearance - descent;
            baseline = position.baseline(baseline, top, below, ascent, descent);
            rows.set(ranges.size());
            ranges.add(new Range(x, end, baseline - ascent, baseline + descent));
            return baseline;
        }
    }

    private void ottava(List<Ink> ink, List<Range> ranges, Shift octave, double end, boolean stop, double top, double height,
                        double staffScale, double spaceMm) {
        if (end - octave.x < .25) return;
        double labelEnd = octave.x + octave.style.labelWidth(octave.label, octave.first, staffScale, spaceMm);
        var appearance = octave.style;
        var line = appearance.line();
        var start = octave.first ? line.start() : DirectionLine.End.NONE;
        var finish = stop ? line.end() : DirectionLine.End.NONE;
        double scale = appearance.glyphScale();
        double rise = 1.25 * scale, drop = rise;
        if (appearance.edgeAligned() && OctaveGlyph.find(octave.label) != null) {
            double baseline = appearance.glyphBaseline(octave.below);
            rise = Math.max(0, OctaveGlyph.ASCENT * scale - baseline);
            drop = Math.max(0, OctaveGlyph.DESCENT * scale + baseline);
        }
        var font = !octave.label.isEmpty() && OctaveGlyph.find(octave.label) == null
                ? appearance.textFont(octave.first, staffScale, spaceMm) : null;
        if (font != null) {
            double extent = (TextMetrics.inkAscent(octave.label) + TextMetrics.inkDescent(octave.label)) * font.size();
            rise = octave.below ? extent : 0;
            drop = octave.below ? 0 : extent;
        }
        Double clearance = octave.position.minimumDistance();
        double y;
        if (clearance != null) {
            // The dash, the opening label and any inward hooks have separate
            // occupied horizontal intervals. High notes clear only the ink over them.
            double sign = octave.below ? 1 : -1;
            double half = line.width() / 2;
            double opticalEdge = localEdge(ranges, octave.x, Math.max(end, labelEnd), octave.below, top, height);
            y = opticalEdge + sign * (clearance + half);
            if (!octave.label.isEmpty()) {
                double labelEdge = localEdge(ranges, octave.x, labelEnd, octave.below, top, height);
                double labelY = labelEdge + sign * (clearance + (octave.below ? rise : drop));
                y = octave.below ? Math.max(y, labelY) : Math.min(y, labelY);
            }
            if (appearance.visible()) {
                y = octaveHookClearance(ranges, y, labelEnd, start, octave.below, top, height, clearance, half);
                y = octaveHookClearance(ranges, y, end, finish, octave.below, top, height, clearance, half);
            }
        } else {
            double edge = edge(ranges, octave.x, Math.max(end, labelEnd), octave.below, top, height);
            double inward = octave.below ? Math.max(start.up(), finish.up()) : Math.max(start.down(), finish.down());
            double padding = octave.label.isEmpty() && !stop ? .8 : 1.55;
            if (appearance.visible()) padding = Math.max(padding, inward + .55);
            y = edge + (octave.below ? padding : -padding);
            if (appearance.edgeAligned() && OctaveGlyph.find(octave.label) != null) {
                double labelEdge = edge(ranges, octave.x, labelEnd, octave.below, top, height);
                y = octave.below ? Math.max(y, labelEdge + rise + .1) : Math.min(y, labelEdge - drop - .1);
                if (appearance.fallback() != null)
                    y = octave.below ? Math.max(y, top + height + rise + .5) : Math.min(y, top - drop - .5);
            }
        }
        y = octave.position.baseline(y, top, height, octave.below, 0, 0);
        var fragment = new OctaveStyle(new DirectionLine(line.stroke(), line.wavy(), start, finish,
                line.width(), line.argb()), appearance.visible(), appearance.start(), appearance.continuation(),
                appearance.endOffsetX(), appearance.glyphScale(), appearance.edgeAligned());
        if (font != null) fragment = fragment.withTextAppearance(new OctaveStyle.TextAppearance(font, font,
                StyledText.NativeScale.Scope.STAFF));
        ink.add(new Ottava(octave.label, octave.x, end, y, octave.below, stop, fragment));
        if (appearance.visible()) {
            double half = Math.max(.1, line.width() / 2);
            double strokeClearance = Math.max(.15, line.width() / 2);
            ranges.add(new Range(octave.x, end, y - strokeClearance, y + strokeClearance));
            if (end > labelEnd) {
                if (!finish.equals(DirectionLine.End.NONE))
                    ranges.add(new Range(end - half, end + half, y - finish.up() - half, y + finish.down() + half));
                if (!start.equals(DirectionLine.End.NONE))
                    ranges.add(new Range(labelEnd - half, labelEnd + half, y - start.up() - half, y + start.down() + half));
            }
        }
        if (!octave.label.isEmpty())
            ranges.add(new Range(octave.x, labelEnd, y - rise, y + drop));
    }

    static double localEdge(List<Range> ranges, double start, double end,
                                     boolean below, double top, double height) {
        return localEdge(ranges, start, end, below, top, height, null, false);
    }

    private static double localEdge(List<Range> ranges, double start, double end, boolean below, double top, double height,
                                    BitSet skip, boolean optical) {
        double edge = below ? top + height : top;
        for (int i = 0; i < ranges.size(); i++) {
            Range range = ranges.get(i);
            if (!range.intersects(start, end) || skip != null && skip.get(i)) continue;
            if (optical && range.localContour() != null) {
                edge = below ? Math.max(edge, range.localContour().bottom()) : Math.min(edge, range.localContour().top());
            } else if (optical && !range.preciseParts().isEmpty()) {
                for (Range part : range.preciseParts()) if (part.intersects(start, end))
                    edge = below ? Math.max(edge, part.localBottom(start, end)) : Math.min(edge, part.localTop(start, end));
            } else edge = below ? Math.max(edge, range.localBottom(start, end)) : Math.min(edge, range.localTop(start, end));
        }
        return edge;
    }

    private static double octaveHookClearance(List<Range> ranges, double y, double x, DirectionLine.End hook,
                                               boolean below, double top, double height, double clearance, double half) {
        double inward = below ? hook.up() : hook.down();
        if (inward == 0) return y;
        double edge = localEdge(ranges, x - half, x + half, below, top, height);
        return below ? Math.max(y, edge + inward + clearance + half)
                : Math.min(y, edge - inward - clearance - half);
    }

    private static void wedge(List<Ink> ink, List<Range> ranges, Pin pin, double end,
                              Dynamic target, WedgeStyle finish, LabelPlacement finishPosition, double endMeasureStart,
                              double systemRight, double top, double height) {
        wedge(ink, ranges, pin, end, target, finish, finishPosition, endMeasureStart, systemRight, top, height, null, false);
    }

    private static void wedge(List<Ink> ink, List<Range> ranges, Pin pin, double end, Dynamic target,
                              WedgeStyle finish, LabelPlacement finishPosition, double endMeasureStart,
                              double systemRight, double top, double height, Double outgoingGap, boolean joined) {
        double startInset = pin.style.noteEdgeAnchors() && !pin.joined ? (pin.continuation ? .8 : .5) : 0;
        double stopInset = pin.style.noteEdgeAnchors() && !joined ? (finish == null ? .65
                : end >= systemRight - .7 ? Math.max(0, .65 - (systemRight - end)) : 1.4) : 0;
        double start = pin.start == null ? pin.x - startInset : pin.start.right + pin.style.dynamicGap();
        double stop = target == null ? end - stopInset : target.left - pin.style.dynamicGap();
        start = pin.position.left(start, pin.x, pin.measureStart, 0, Align.LEFT);
        stop = finishPosition.left(stop, end, endMeasureStart, 0, Align.LEFT);
        var segment = pin.style.segment(pin.segmentIndex);
        if (segment != null) {
            start += segment.x();
            stop += segment.endX();
        }
        // Keep very short wedges on a separate row if the two signs leave no room.
        if (stop - start < .75) {
            start = pin.x;
            stop = end;
        }
        if (target != null && pin.x < target.incomingLimit) stop = Math.min(stop, target.incomingLimit);
        if (stop - start < .25) return;
        double limit = edge(ranges, start, stop, pin.below, top, height);
        // Only the true open end takes the MusicXML spread. Native heights apply throughout.
        boolean continues = finish == null;
        double wide = (pin.growing && !continues && !finish.withColor(NoteColors.BLACK).equals(WedgeStyle.PLAIN) ? finish : pin.style).height() / 2;
        double narrow = Math.min(wide, pin.style.continuation() / 2);
        boolean circle = pin.growing ? !pin.continuation && pin.style.niente()
                : !continues && (pin.style.niente() || finish.niente());
        double left = pin.growing ? (pin.continuation ? narrow : 0) : wide;
        double right = pin.growing ? wide : (continues ? narrow : 0);
        if (pin.incomingGap != null) left = pin.incomingGap;
        if (outgoingGap != null) right = outgoingGap;
        double extent = Math.max(Math.max(left, right), circle ? .27 : 0) + Math.max(0, pin.style.width() - .13) / 2;
        if (pin.style.wavy()) extent += .18;
        Dynamic adjacent = target == null ? pin.start : target;
        double y = limit + (pin.below ? 1 : -1) * (1.1 + extent);
        if (adjacent != null) {
            // Align with the centre of the lowercase letters, ignoring tails.
            double axis = adjacent.axis;
            y = pin.below ? Math.max(axis, limit + extent + .4) : Math.min(axis, limit - extent - .4);
        }
        // Keep the wide end open on every system. Only a continued
        // narrow end has a small gap instead of a closed point.
        boolean openingY = pin.position.staffY() != null || pin.position.y() != 0;
        boolean closingY = finishPosition.staffY() != null || finishPosition.y() != 0;
        double aY = pin.position.baseline(y, top, height, pin.below, extent, extent);
        double bY = finishPosition.baseline(y, top, height, pin.below, extent, extent);
        if (!openingY) aY = bY;
        if (!closingY) bY = aY;
        if (segment != null && segment.y() != null) {
            double requested = top + (pin.below ? height : 0) + segment.y();
            aY = bY = !segment.autoplace() ? requested
                    : pin.below ? Math.max(y, requested) : Math.min(y, requested);
        }
        ink.add(new Hairpin(start, stop, aY, left, right, circle, pin.style.width(), pin.style.stroke(), pin.style.wavy(), pin.style.argb(), bY));
        var bounds = new Range(start, stop, Math.min(aY, bY) - extent, Math.max(aY, bY) + extent);
        if (!circle && !pin.style.wavy()) {
            double half = pin.style.width() / 2;
            var strokes = new ArrayList<Range>(2);
            for (int side : new int[]{-1, 1}) {
                double a = aY + side * left, b = bY + side * right;
                strokes.add(new Range(start, stop, Math.min(a, b) - half, Math.max(a, b) + half,
                        (b - a) / (stop - start)).withPrecisePadding(half));
            }
            bounds = bounds.withPreciseParts(strokes);
        }
        ranges.add(bounds);
    }
}
