package org.scoreengraver;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** Pair logical endpoints once, then fit each system fragment before positioning text. */
final class Curves {
    private record Key(String voice, CurveKind kind, int number, Integer pitch, double alteration, int scope) {}
    private record Point(int bar, int event) {}
    private record Start(Point point, int direction, Endpoint mark) {}
    private record Span(Point from, Point to, Endpoint mark, Endpoint stop, int direction) {}
    private record Pair(Point from, Point to) {}
    private record Continuation(Span span, int direction, double height, int fragment) {}
    private record DeferredSlur(Continuation item, Anchor from, Anchor to, int inkIndex, int obstacleIndex,
                                boolean automatic, double scale) {}
    record SystemLine(double left, double right, double top, double height, double spacing,
                      List<Anchor> notes, List<Ink> obstacles, double tieLeft) {
        SystemLine(double left, double right, double top, double height, double spacing,
                   List<Anchor> notes, List<Ink> obstacles) {
            this(left, right, top, height, spacing, notes, obstacles, left);
        }

        SystemLine(double left, double right, double top, List<Anchor> notes, List<Ink> obstacles) {
            this(left, right, top, 4, 1, notes, obstacles);
        }

        double nearestRule(double relative) { return Math.rint(relative / spacing) * spacing; }
    }

    private record SlideHead(double before, double after, double relativeStaffScale) {}
    private final Map<Point, SlideHead> slideHeads = new HashMap<>();
    private final Map<Point, GuitarBend.Link> bends = new HashMap<>();
    private final SystemLayout layout;
    private final List<Bar> bars;
    private final List<List<Bar>> ensemble;
    private final ArrayDeque<Span> pending;
    private final List<Continuation> active = new ArrayList<>();

    // Staff voices may be serialized in blocks. Reorder only references to
    // the marked events so anchors and playback retain their source indices.
    static List<Integer> endpointOrder(List<Event> events) {
        var indices = new ArrayList<Integer>();
        boolean mixed = false;
        for (int i = 0; i < events.size(); i++) {
            Event event = events.get(i);
            if (event.style().endpoints().isEmpty()) continue;
            if (!indices.isEmpty() && !events.get(indices.get(0)).voice().equals(event.voice())) mixed = true;
            indices.add(i);
        }
        if (mixed) indices.sort(Comparator.comparing(i -> new HorizontalLayout.Column(events.get(i))));
        return indices;
    }

    private Start takeStart(ArrayDeque<Start> open, Event stop) {
        // Some MusicXML writers reuse a number in simultaneous voices.
        if (open.size() > 1) {
            for (var iterator = open.iterator(); iterator.hasNext();) {
                Start candidate = iterator.next();
                var point = candidate.point;
                if (bars.get(point.bar).events().get(point.event).voice().equals(stop.voice())) {
                    iterator.remove();
                    return candidate;
                }
            }
        }
        return open.pop();
    }

    static boolean xmlTieAdjacent(Score score, int fromBar, Event from, int toBar, Event to) {
        if (fromBar == toBar) return from.onset().plus(from.duration()).equals(to.onset());
        return toBar == fromBar + 1 && to.onset().equals(Time.ZERO)
                && from.onset().plus(from.duration()).equals(score.measureDuration(fromBar));
    }

    private Start takeXmlTie(ArrayDeque<Start> starts, Score score, int bar, Event stop) {
        Start alternative = null;
        boolean ambiguous = false;
        for (var iterator = starts.iterator(); iterator.hasNext();) {
            Start candidate = iterator.next();
            Point point = candidate.point;
            Event from = bars.get(point.bar).events().get(point.event);
            if (!xmlTieAdjacent(score, point.bar, from, bar, stop)) continue;
            if (from.voice().equals(stop.voice())) {
                iterator.remove();
                return candidate;
            }
            if (alternative == null) alternative = candidate;
            else ambiguous = true;
        }
        if (ambiguous || alternative == null) return null;
        for (Event other : bars.get(bar).events()) {
            if (other == stop || !other.onset().equals(stop.onset())
                    || !java.util.Objects.equals(other.step(), stop.step())
                    || other.alteration() != stop.alteration()) continue;
            for (Endpoint endpoint : other.style().endpoints())
                if (!endpoint.start() && endpoint.kind() == CurveKind.TIE
                        && endpoint.number() == alternative.mark.number()
                        && endpoint.slurScope() == alternative.mark.slurScope()) return null;
        }
        starts.remove(alternative);
        return alternative;
    }

    Curves(List<Bar> bars, Score score, java.util.Set<Endpoint> routed) {
        this.layout = score.systemLayout();
        this.bars = bars;
        this.ensemble = score.staves();
        Map<Key, ArrayDeque<Start>> open = new HashMap<>();
        List<Span> spans = new ArrayList<>();
        Map<Pair, Span> techniques = new HashMap<>();
        for (int bar = 0; bar < bars.size(); bar++) {
            List<Event> events = bars.get(bar).events();
            var indices = endpointOrder(events);
            if (indices.isEmpty()) continue;
            var voices = new VoicePlan(bars.get(bar));
            for (int i : indices) {
                Event event = events.get(i);
                for (Endpoint end : event.style().endpoints()) {
                    if (routed.contains(end)) continue;
                    if (end.kind() == CurveKind.LET_RING) {
                        if (!event.visible() || event.step() == null || !end.appearance().visible()) continue;
                        Point head = new Point(bar, i);
                        int direction = end.direction() != 0 || !voices.active() ? end.direction() : voices.direction(event, 0);
                        spans.add(new Span(head, head, end, end, direction));
                        continue;
                    }
                    Integer pitch = end.kind() == CurveKind.TIE ? event.step() : null;
                    boolean xmlTie = end.kind() == CurveKind.TIE && end.slurScope() > 0;
                    String voice = (xmlTie || end.kind() == CurveKind.SLUR || end.kind().connectsHeads()
                            || end.kind() == CurveKind.TIE && end.slurScope() == NativeSpanners.CROSS_TRACK_TIE_SCOPE) ? "" : event.voice();
                    Key key = new Key(voice, end.kind(), end.number(), pitch, xmlTie ? event.alteration() : 0,
                            xmlTie ? end.slurScope() : 0);
                    var starts = open.computeIfAbsent(key, k -> new ArrayDeque<>());
                    Point point = new Point(bar, i);
                    if (end.start()) {
                        // Opposing voices curve outwards to leave the other voice clear.
                        int direction = end.direction();
                        if (direction == 0 && end.kind().legato() && bars.get(bar).tab()) direction = 1;
                        if (direction == 0 && voices.active())
                            direction = end.kind() == CurveKind.SLUR ? voices.side(event) : voices.direction(event, 0);
                        if (direction == 0 && end.kind() == CurveKind.TIE && !bars.get(bar).tab())
                            direction = TieFit.chordSide(event, events);
                        starts.push(new Start(point, direction, end));
                    } else if (!starts.isEmpty()) {
                        Start start = xmlTie ? takeXmlTie(starts, score, bar, event) : takeStart(starts, event);
                        if (start == null) continue;
                        if (!start.mark.appearance().visible() && end.kind() != CurveKind.BEND) continue;
                        int direction = start.direction;
                        if ((end.kind() == CurveKind.TIE || end.kind() == CurveKind.SLUR)
                                && start.mark.direction() == 0 && end.direction() != 0) direction = end.direction();
                        if (end.kind() == CurveKind.SLUR) {
                            int side = SlurPlacement.controlDirection(start.mark, end);
                            if (side != 0) direction = side;
                        }
                        var span = new Span(start.point, point, start.mark, end, direction);
                        if (end.kind() == CurveKind.BEND) {
                            var source = bars.get(start.point.bar).events().get(start.point.event);
                            bends.put(point, GuitarBend.Link.join(bends.get(start.point), start.mark.bend(),
                                    end.bend(), source));
                        }
                        if (!start.mark.appearance().visible()) continue;
                        spans.add(span);
                        if (end.kind().legato()) techniques.put(new Pair(start.point, point), span);
                    }
                }
            }
        }
        // MusicXML sometimes supplies both a playing technique and a slur over the same heads.
        if (!techniques.isEmpty()) {
            spans.removeIf(span -> {
                if (span.mark.kind() != CurveKind.SLUR) return false;
                Pair pair = new Pair(span.from, span.to);
                Span technique = techniques.get(pair);
                if (technique == null) return false;
                if (technique.mark.direction() == 0 && span.mark.direction() != 0)
                    techniques.put(pair, new Span(span.from, span.to, technique.mark, span.stop, span.direction));
                return true;
            });
            spans.replaceAll(span -> span.mark.kind().legato()
                    ? techniques.get(new Pair(span.from, span.to)) : span);
        }
        spans.sort(Comparator.comparingInt(span -> span.from.bar));
        pending = new ArrayDeque<>(spans);
    }

    /** Count paired curves over each barline before the systems consume the pending spans. */
    static int[] crossings(List<Curves> staves, int[] changes) {
        for (var staff : staves) {
            for (Span span : staff.pending) {
                if (span.from.bar == span.to.bar) continue;
                changes[span.from.bar + 1]++;
                changes[span.to.bar + 1]--;
            }
        }
        for (int i = 1; i < changes.length; i++) changes[i] += changes[i - 1];
        return changes;
    }

    // A bend target still carries rhythm and a playback anchor. Only a full release reprints the fret.
    void tabNumber(List<Ink> ink, int bar, int event, double x, double y, Event source) {
        Style note = source.style();
        var link = bends.isEmpty() ? null : bends.get(new Point(bar, event));
        if (link != null && !link.targetPreBend() && link.end() != 0) return;
        int fret = link == null ? note.fret().number() : link.fret();
        boolean parentheses = note.parentheses().present() || link != null && !link.targetPreBend();
        ink.add(new TabNumber(x, y, fret, parentheses, bars.get(bar).tabStyle(),
                note.head() == Notehead.CROSS, source.headScale(), note.colors().head()));
    }

    boolean continues() { return !active.isEmpty(); }

    /** Resolve the arrival stem even when its system has not yet been rendered. */
    private int arrivalStem(Point target, Map<Point, Anchor> notes, Map<Integer, List<Chord>> future) {
        Anchor anchor = notes.get(target);
        if (anchor != null) return anchor.stem();
        var bar = bars.get(target.bar);
        Event event = bar.events().get(target.event);
        if (event.stem() != 0) return event.stem();
        for (Chord chord : future.computeIfAbsent(target.bar, ignored -> Chord.plan(bar)))
            for (var head : chord.heads()) if (head.index() == target.event) return chord.direction();
        return 0;
    }

    // Automatic phrases with a down-stem attack can arch above the entire melody.
    // Inspect the source voice even when a later system has not been laid out yet.
    private boolean hasDownStem(Span span, Map<Point, Anchor> notes, Map<Integer, List<Chord>> future) {
        Event opening = bars.get(span.from.bar).events().get(span.from.event);
        Event closing = bars.get(span.to.bar).events().get(span.to.event);
        if (!opening.voice().equals(closing.voice())) return false;
        for (int bar = span.from.bar; bar <= span.to.bar; bar++) {
            var events = bars.get(bar).events();
            for (int index = 0; index < events.size(); index++) {
                Event event = events.get(index);
                if (event.step() == null || !event.visible() || event.grace() || !event.stemmedValue()
                        || !opening.voice().equals(event.voice())) continue;
                if (bar == span.from.bar && event.onset().compareTo(opening.onset()) < 0
                        || bar == span.to.bar && event.onset().compareTo(closing.onset()) > 0) continue;
                if (arrivalStem(new Point(bar, index), notes, future) < 0) return true;
            }
        }
        return false;
    }

    void draw(SystemLine line, int first, int end, List<Ink> ink, Expressions marks) {
        draw(line, first, end, ink, marks, null, 1, TextMetrics.NATIVE_REFERENCE_SPACE_MM);
    }

    void draw(SystemLine line, int first, int end, List<Ink> ink, Expressions marks, CrossLocalSlurs.Recorder recorder,
              double staffScale, double spaceMm) {
        if (active.isEmpty() && (pending.isEmpty() || pending.peek().from.bar >= end)) return;
        Map<Point, Anchor> notes = new HashMap<>();
        Map<Integer, List<Chord>> future = new HashMap<>();
        for (Anchor a : line.notes) notes.put(new Point(a.bar(), a.index()), a);
        while (!pending.isEmpty() && pending.peek().from.bar < end) {
            Span span = pending.remove();
            Anchor a = notes.get(span.from);
            int direction = span.direction == 0 ? -a.stem() : span.direction;
            boolean graceConnection = span.mark.kind() == CurveKind.SLUR && span.from.bar == span.to.bar
                    && bars.get(span.from.bar).events().get(span.from.event).grace()
                    && bars.get(span.from.bar).events().get(span.from.event).onset()
                            .equals(bars.get(span.to.bar).events().get(span.to.event).onset());
            // A grace-to-principal connection defaults below. A phrase that
            // continues beyond that principal note follows the phrase stems.
            if (span.direction == 0 && graceConnection) direction = -1;
            boolean ordinarySlur = span.mark.kind() == CurveKind.SLUR && !graceConnection;
            if (span.direction == 0 && direction < 0 && !bars.get(span.from.bar).tab()) {
                var opening = bars.get(span.from.bar).events();
                boolean singleTie = span.mark.kind() == CurveKind.TIE
                        && !TieFit.partOfChord(opening.get(span.from.event), opening);
                if ((singleTie || ordinarySlur) && arrivalStem(span.to, notes, future) < 0
                        || ordinarySlur && hasDownStem(span, notes, future)) direction = 1;
            }
            active.add(new Continuation(span, direction, a.y() - line.top, 0));
        }
        List<DeferredSlur> deferred = null;
        for (Continuation item : active) {
            Span span = item.span;
            Anchor from = span.from.bar < first ? null : notes.get(span.from);
            Anchor to = span.to.bar >= end ? null : notes.get(span.to);
            boolean opening = from != null && first > 0 && span.from.bar == first
                    && waypoint(span.mark, span.from);
            boolean closing = to == null && span.to.bar == end && waypoint(span.stop, span.to);
            if (from == null && to != null && span.to.bar == first && waypoint(span.stop, span.to)) continue;
            double curveScale = from != null ? from.staffScale() : to != null ? to.staffScale() : 1;
            if (span.mark.kind() == CurveKind.BEND) {
                var bend = bends.get(span.to);
                var stroke = bend.fragment(line, from, to, bars.get(first).tab(), span.direction, item.fragment, staffScale, spaceMm);
                ink.add(stroke);
                line.obstacles.add(stroke);
                if (stroke.shape() == BendStroke.Shape.TAB && bend.kind() == GuitarBend.Kind.PRE_BEND
                        && to != null && to.headX() > stroke.endX()) {
                    var hold = new BendStroke(stroke.endX(), stroke.endY(), to.headX(), stroke.endY(), "", BendStroke.Shape.LOCAL,
                            stroke.appearance(), 0);
                    ink.add(hold);
                    line.obstacles.add(hold);
                }
                continue;
            }
            if (span.mark.kind().connectsHeads()) {
                Slide slide = slide(line, from, to, item);
                if (slide != null) ink.add(scaledSlide(span.mark.slide().placement().apply(slide, item.fragment, curveScale)
                        .withColor(span.mark.appearance().argb()), curveScale));
                continue;
            }
            Curve curve = switch (span.mark.kind()) {
                case LET_RING -> TieFit.ring(line, bars.get(from.bar()), from, item.direction, span.direction == 0);
                case TIE -> TieFit.fit(line, bars.get(first), from, to, item.height, item.direction, span.direction == 0);
                default -> SlurFit.fit(line, opening ? null : from, to, item.direction,
                        span.direction == 0 && from != null && to != null && !opening,
                        from != null && bars.get(from.bar()).events().get(from.index()).grace(),
                        automaticPlacement(span, from, to, opening));
            };
            if (curve != null) {
                curve = span.mark.slurPlacement().apply(curve.withStroke(span.mark.stroke()), item.fragment, curveScale);
                if (span.mark.slurPlacement().musicXml().specified() || span.stop.slurPlacement().musicXml().specified())
                    curve = SlurPlacement.applyMusicXml(curve, span.mark.slurPlacement(),
                            opening ? boundaryTip(line, span.from, first, curve.x(), curve.y())
                                    : tip(from, span.mark.slurPlacement(), line, first, end), span.stop.slurPlacement(),
                            closing ? boundaryTip(line, span.to, end - 1, curve.endX(), curve.endY())
                                    : tip(to, span.stop.slurPlacement(), line, first, end));
                var weights = curve.kind() == CurveKind.SLUR ? layout.slurs() : layout.ties();
                curve = weights.apply(curve, curveScale).withColor(span.mark.appearance().argb());
                if (span.mark.kind() == CurveKind.SLUR && !bars.get(span.from.bar()).events().get(span.from.event()).grace()) {
                    boolean automatic = automaticPlacement(span, from, to, opening);
                    boolean unplaced = span.mark.slurPlacement().equals(SlurPlacement.NONE) && span.stop.slurPlacement().equals(SlurPlacement.NONE);
                    if (automatic || unplaced || SlurPlacement.controlsWithFreeVerticalTips(span.mark, span.stop)) {
                        if (deferred == null) deferred = new ArrayList<>();
                        deferred.add(new DeferredSlur(item, from, to, ink.size(), line.obstacles.size(), automatic, curveScale));
                    }
                }
                ink.add(curve);
                line.obstacles.add(curve);
                if (from != null && span.mark.kind().legato()) {
                    var event = bars.get(from.bar()).events().get(from.index());
                    var label = new Direction(event.onset(), Mark.LEGATO, span.mark.technique(), curve.leftLift() > 0);
                    marks.add(label, curve.xAt(.5));
                }
            }
        }
        if (deferred != null) {
            clearLateTies(ink, line, deferred);
            if (recorder != null) for (var pending : deferred) {
                if (!pending.automatic) continue;
                Curve curve = (Curve) ink.get(pending.inkIndex);
                recorder.add(line, pending.from, pending.to, pending.item.direction, curve);
            }
        }
        active.removeIf(item -> item.span.to.bar < end);
        active.replaceAll(item -> item.span.mark.slurPlacement().segments().isEmpty()
                && item.span.mark.slide().placement().segments().isEmpty()
                && (item.span.mark.bend() == null || item.span.mark.bend().placement().segments().isEmpty()) ? item
                : new Continuation(item.span, item.direction, item.height, item.fragment + 1));
    }

    private static boolean automaticPlacement(Span span, Anchor from, Anchor to, boolean opening) {
        return from != null && to != null && !opening && span.mark.direction() == 0 && span.stop.direction() == 0
                && span.mark.slurPlacement().equals(SlurPlacement.NONE) && span.stop.slurPlacement().equals(SlurPlacement.NONE);
    }

    private void clearLateTies(List<Ink> ink, SystemLine line, List<DeferredSlur> deferred) {
        var ties = line.obstacles.stream().filter(op -> op instanceof Curve c && c.kind() != CurveKind.SLUR)
                .collect(JavaCompat.immutableList());
        if (ties.isEmpty()) return;
        // Ties belong close to their heads. A phrase drawn before its final
        // tie gets another fit against all of the settled tie fragments.
        for (var pending : deferred) {
            Curve original = (Curve) ink.get(pending.inkIndex);
            double clearance = .075 * pending.scale();
            if (!CurveGeometry.overlaps(ties, original, clearance)) continue;
            if (line.obstacles.get(pending.obstacleIndex) != original) continue;
            line.obstacles.remove(pending.obstacleIndex);
            var span = pending.item.span;
            Curve candidate = null;
            if (pending.automatic && CurveGeometry.overlaps(ties, original)) {
                candidate = SlurFit.fit(line, pending.from, pending.to, pending.item.direction,
                        span.direction == 0, false, true);
                if (candidate != null) candidate = layout.slurs().apply(candidate.withStroke(span.mark.stroke()), pending.from.staffScale())
                        .withColor(span.mark.appearance().argb());
            }
            if (candidate == null || CurveGeometry.overlaps(line.obstacles, candidate, clearance))
                candidate = SlurTieClearance.fit(original, line.obstacles, pending.scale());
            if (candidate != null && !CurveGeometry.overlaps(line.obstacles, candidate, clearance)) {
                ink.set(pending.inkIndex, candidate);
                line.obstacles.add(pending.obstacleIndex, candidate);
                continue;
            }
            line.obstacles.add(pending.obstacleIndex, original);
        }
    }

    private boolean waypoint(Endpoint mark, Point point) {
        return mark.slurPlacement().musicXml().waypoint()
                && bars.get(point.bar).events().get(point.event).onset().equals(Time.ZERO);
    }

    private SlurPlacement.Tip boundaryTip(SystemLine line, Point source, int staffBar, double x, double y) {
        Event event = bars.get(source.bar).events().get(source.event);
        var anchor = new Anchor(0, staffBar, source.event, x, y, line.top, x, 0);
        return new SlurPlacement.Tip(anchor, event, bars.get(staffBar), null, true);
    }

    private SlurPlacement.Tip tip(Anchor anchor, SlurPlacement placement, SystemLine line, int first, int end) {
        if (anchor == null) return null;
        Bar bar = bars.get(anchor.bar());
        Event event = bar.events().get(anchor.index());
        Double delta = SlurTimeGrid.delta(anchor, event, placement.musicXml().controlTime(), line.notes,
                ensemble, staff -> bars, first, end, line.left, line.right);
        return new SlurPlacement.Tip(anchor, event, bar, delta);
    }

    // Keep the slope anchored to the written pitches. Clip the stroke against
    // the complete chord, including displaced seconds, dots and sign columns.
    void slideHead(int bar, int index, double x, Chord chord) {
        slideHead(bar, index, x, chord, StaffCoordinates.IDENTITY);
    }

    void slideHead(int bar, int index, double x, Chord chord, StaffCoordinates coordinates) {
        double margin = (.85 + Chord.extraRadius(chord.event())) * chord.size();
        slideHeads.put(new Point(bar, index), new SlideHead(coordinates.x(x - chord.before() - margin),
                coordinates.x(x + chord.after() - chord.shift() + margin), coordinates.factor()));
    }

    private Slide slide(SystemLine line, Anchor from, Anchor to, Continuation item) {
        double rise = 0;
        if (to == null || from == null) {
            Point target = item.span.to;
            Bar destination = bars.get(target.bar);
            rise = Chord.height(destination, destination.events().get(target.event)) - item.height;
        }
        return slide(line, from, to, this, this, line.top + item.height, rise, item.span.mark.slide());
    }

    static Ink scaledSlide(Slide slide, double factor) {
        if (factor == 1) return slide;
        return new Scaled(0, 0, factor, List.of(new Slide(slide.x() / factor, slide.y() / factor,
                slide.endX() / factor, slide.endY() / factor, slide.style(), slide.argb())));
    }

    static Slide slide(SystemLine line, Anchor from, Anchor to, Curves source, Curves target,
                       double startY, double rise, SlideStyle style) {
        double x = from == null ? line.left : from.headX();
        double right = to == null ? line.right : to.headX();
        double endY = to == null ? startY : to.y();
        double leftInset = 0, rightInset = 0;
        if (from != null) {
            SlideHead head = source.slideHeads.get(new Point(from.bar(), from.index()));
            if (head == null) return null;
            leftInset = head.after * (from.staffScale() / head.relativeStaffScale) - x;
            for (Ink op : line.obstacles) {
                if (!(op instanceof Glyph g) || !g.flag() || (g.code() & 1) != 0
                        || g.x() < x - .2 || g.x() > x + leftInset) continue;
                double edge = g.x() + Chord.FLAG_WIDTH * g.scale();
                if (edge <= x + leftInset || right <= x) continue;
                double at = startY + (endY - startY) * leftInset / (right - x);
                if (at < g.y() + g.reach(1) + .25 && at > g.y() - g.reach(-1) - .25)
                    leftInset = edge - x + .14;
            }
        }
        if (to != null) {
            SlideHead head = target.slideHeads.get(new Point(to.bar(), to.index()));
            if (head == null) return null;
            rightInset = right - head.before * (to.staffScale() / head.relativeStaffScale);
        }
        if (right - x <= leftInset + rightInset) return null;
        // Broken slides retain their direction at both system edges. Limit the
        // rise of each fragment so a large leap does not become a vertical stroke.
        if (to == null || from == null) {
            double limit = Math.min(1.35, (right - x) * .45);
            double delta = Math.max(-limit, Math.min(limit, rise));
            if (to == null) endY = startY + delta;
            else startY = endY - delta;
        }
        double slope = (endY - startY) / (right - x);
        if (from == null) style = style.continuation();
        return new Slide(x + leftInset, startY + slope * leftInset, right - rightInset, endY - slope * rightInset, style);
    }
}
