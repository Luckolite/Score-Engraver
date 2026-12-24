package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** Resolve part-wide slurs and slides before local pairing, then fit them after staff spacing. */
final class CrossSlurs {
    private record Key(int scope, int number, CurveKind kind, String voice, Integer pitch, double alteration) {}
    private record Tip(int staff, int bar, int index, Event event, Endpoint mark) {
        Anchor find(List<Anchor> notes) {
            for (var a : notes)
                if (staff == a.staff() && bar == a.bar() && index == a.index()) return a;
            return null;
        }
    }
    private record Span(Tip from, Tip to) {
        boolean intersects(int first, int end) {
            return from.bar < end && to.bar >= first
                    && !(from.bar < first && to.bar == first && waypoint(to));
        }
    }

    private static boolean waypoint(Tip tip) {
        return tip.mark.slurPlacement().musicXml().waypoint() && tip.event.onset().equals(Time.ZERO);
    }

    private final Score score;
    private final Set<Endpoint> routed = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<Span> spans = new ArrayList<>();
    private final Map<Span, Integer> directions = new IdentityHashMap<>();
    private final Map<Span, Integer> fragments = new IdentityHashMap<>();
    final List<Curves> local;
    private final int[] rowStart;

    void startRow(int staff, int index) { rowStart[staff] = index; }

    CrossSlurs(Score score) {
        this.score = score;
        var staves = score.staves();
        rowStart = new int[staves.size() + 1];
        if (staves.size() > 1) {
            List<Tip> tips = new ArrayList<>();
            Map<Key, List<Tip>> open = new HashMap<>();
            for (int bar = 0; bar < staves.get(0).size(); bar++) {
                tips.clear();
                for (int staff = 0; staff < staves.size(); staff++) {
                    var events = staves.get(staff).get(bar).events();
                    for (int i = 0; i < events.size(); i++) {
                        var event = events.get(i);
                        for (var mark : event.style().endpoints())
                            if ((mark.kind() == CurveKind.SLUR || mark.kind().connectsHeads()
                                    || mark.kind() == CurveKind.TIE && mark.slurScope() != 0) && mark.number() >= 0)
                                tips.add(new Tip(staff, bar, i, event, mark));
                    }
                }
                tips.sort(Comparator.comparing((Tip t) -> new HorizontalLayout.Column(t.event))
                        .thenComparing(t -> t.mark.start()));
                for (Tip tip : tips) {
                    boolean pitchTie = tip.mark.kind() == CurveKind.TIE && tip.mark.slurScope() != NativeSpanners.CROSS_TRACK_TIE_SCOPE;
                    var key = new Key(tip.mark.slurScope(), tip.mark.number(), tip.mark.kind(),
                            "", pitchTie ? tip.event.step() : null,
                            pitchTie ? tip.event.alteration() : 0);
                    if (tip.mark.start()) open.computeIfAbsent(key, k -> new ArrayList<>()).add(tip);
                    else if (open.containsKey(key)) {
                        var starts = open.get(key);
                        pair(starts, tip);
                        if (starts.isEmpty()) open.remove(key);
                    }
                }
            }
        }
        local = staves.stream().map(bars -> new Curves(bars, score, routed)).collect(JavaCompat.immutableList());
    }

    private void pair(List<Tip> starts, Tip to) {
        int best = -1, rank = -1;
        for (int i = starts.size() - 1; i >= 0; i--) {
            Tip t = starts.get(i);
            if (to.mark.kind() == CurveKind.TIE && to.mark.slurScope() > 0
                    && !Curves.xmlTieAdjacent(score, t.bar, t.event, to.bar, to.event)) continue;
            int value = (t.staff == to.staff ? 2 : 0) + (t.event.voice().equals(to.event.voice()) ? 1 : 0);
            if (value > rank) {
                best = i;
                rank = value;
            }
        }
        if (best < 0) return;
        Tip from = starts.remove(best);
        if (from.staff == to.staff) return;
        routed.add(from.mark);
        routed.add(to.mark);
        if (from.mark.appearance().visible()) spans.add(new Span(from, to));
    }

    boolean contains(Endpoint mark) { return routed.contains(mark); }

    int fragments(int first, int end) {
        return fragments(first, end, false);
    }

    int fragments(int first, int end, boolean slides) {
        int count = 0;
        for (var span : spans)
            if (span.from.mark.kind() != CurveKind.TIE && span.from.mark.kind().connectsHeads() == slides
                    && span.intersects(first, end)) count++;
        return count;
    }

    int tieFragments(int first, int end) {
        int count = 0;
        for (var span : spans)
            if (span.from.mark.kind() == CurveKind.TIE && span.intersects(first, end)) count++;
        return count;
    }

    int[] crossings(int count) {
        int[] changes = new int[count + 1];
        for (var span : spans) {
            changes[span.from.bar + 1]++;
            changes[span.to.bar + 1]--;
        }
        return Curves.crossings(local, changes);
    }

    void show(BitSet visible, int first, int end) {
        for (var span : spans) if (span.intersects(first, end)) {
            if ((span.from.bar >= first || span.to.bar >= end) && showTip(span.from, first, end)) visible.set(span.from.staff);
            if (span.to.bar < end && showTip(span.to, first, end)) visible.set(span.to.staff);
        }
    }

    private boolean showTip(Tip tip, int first, int end) {
        if (!StaffSections.timed(score, tip.staff)) return true;
        if (tip.bar >= first && tip.bar < end)
            return StaffSections.sourceAttack(score, tip.staff, tip.bar, tip.event.onset());
        return score.systemLayout().display(tip.staff, first, end,
                bar -> TimedStaffDisplay.measureDuration(score, bar)) == SystemLayout.StaffDisplay.SHOW;
    }

    private static SlurPlacement.Tip xmlTip(Score score, Anchor anchor, SlurPlacement placement,
                                             List<Anchor> notes, int first, int end, double left, double right) {
        if (anchor == null) return null;
        Bar bar = score.staves().get(anchor.staff()).get(anchor.bar());
        Event event = bar.events().get(anchor.index());
        Double delta = SlurTimeGrid.delta(anchor, event, placement.musicXml().controlTime(), notes,
                score.staves(), score.staves()::get, first, end, left, right);
        return new SlurPlacement.Tip(anchor, event, bar, delta);
    }

    private static SlurPlacement.Tip boundaryTip(Score score, Tip source, int staff, int measure,
                                                  double x, double y, double top, double factor) {
        Bar bar = score.staves().get(staff).get(measure);
        var anchor = new Anchor(staff, measure, source.index, x, y, top, x, 0, factor);
        return new SlurPlacement.Tip(anchor, source.event, bar, null, true);
    }

    private static int stem(Score score, Tip tip, Anchor anchor) {
        if (anchor != null) return anchor.stem();
        Bar bar = score.staves().get(tip.staff).get(tip.bar);
        for (Chord chord : Chord.plan(bar))
            for (Chord.Head head : chord.heads()) if (head.index() == tip.index) return chord.direction();
        return tip.event.stem();
    }

    List<Ink> rowObstacles(List<Ink> ink, double[] tops, int low, int high) {
        var obstacles = ScaledObstacles.collect(ink.subList(rowStart[low], rowStart[high + 1]));
        for (int i = rowStart[tops.length]; i < ink.size(); i++) {
            Ink item = ink.get(i);
            if (item instanceof Beam beam && beam.y() >= tops[low] - 2 && beam.y() <= tops[high] + 6
                    || item instanceof Line stem && stem.stem() && Math.max(stem.y(), stem.endY()) >= tops[low] - 2
                    && Math.min(stem.y(), stem.endY()) <= tops[high] + 6
                    || item instanceof Curve c && c.y() >= tops[low] - 2 && c.y() <= tops[high] + 6
                    || item instanceof TupletMark t && t.y() >= tops[low] - 2 && t.y() <= tops[high] + 6)
                obstacles.add(item);
        }
        return obstacles;
    }

    private record PlacedCurve(int low, int high, Curve curve) {}

    void draw(Score score, int first, int end, double left, double right, double[] tops,
              List<Anchor> notes, List<Ink> ink) {
        draw(score, first, end, left, right, tops, notes, ink, null);
    }

    void draw(Score score, int first, int end, double left, double right, double[] tops,
              List<Anchor> notes, List<Ink> ink, StaffSections sections) {
        List<PlacedCurve> placed = new ArrayList<>();
        for (var span : spans) {
            if (!span.intersects(first, end)) continue;
            Anchor a = span.from.find(notes), b = span.to.find(notes);
            if (sections != null && (hiddenTip(span.from, sections, first, end)
                    || hiddenTip(span.to, sections, first, end)
                    || a == null && b == null && sections.timed(span.from.staff)
                    && sections.coverage(span.from.staff) != SystemLayout.StaffDisplay.SHOW)) {
                advance(span, end, !span.from.mark.slurPlacement().segments().isEmpty()
                        || span.from.mark.kind().connectsHeads() && !span.from.mark.slide().placement().segments().isEmpty());
                continue;
            }
            boolean opening = a != null && first > 0 && span.from.bar == first && waypoint(span.from);
            boolean closing = b == null && span.to.bar == end && waypoint(span.to);
            int staff = a == null && b != null ? span.to.staff : span.from.staff;
            Bar bar = score.staves().get(staff).get(first);
            // A flute part above the piano, for example, cannot constrain its slurs.
            int low = Math.min(span.from.staff, span.to.staff);
            int high = Math.max(span.from.staff, span.to.staff);
            if (a == null || b == null) low = high = staff;
            var obstacles = rowObstacles(ink, tops, low, high);
            for (var prior : placed)
                if (prior.low <= high && prior.high >= low && !obstacles.contains(prior.curve)) obstacles.add(prior.curve);
            double factor = score.systemLayout().staffSize(staff, first);
            double height = bar.height();
            if (score.systemLayout().timedStaffSize().hasStaff(staff)) {
                Anchor tip = staff == span.from.staff ? a : b;
                if (tip != null) {
                    factor = tip.staffScale();
                    bar = score.staves().get(staff).get(tip.bar());
                    height = bar.heightAt(bar.printTime(bar.events().get(tip.index())));
                }
            }
            var line = new Curves.SystemLine(left, right, tops[staff], height * factor,
                    bar.ruleSpacing() * factor, notes, obstacles);
            boolean timedSource = score.systemLayout().timedStaffSize().hasStaff(span.from.staff);
            double sourceScale = timedSource && a != null ? a.staffScale() : score.systemLayout().staffSize(span.from.staff, first);
            if (span.from.mark.kind().connectsHeads()) {
                // Both heads are now in system coordinates. Retain the slope
                // toward the other staff when only a fragment is visible.
                double rise = Math.copySign(1.35, span.to.staff - span.from.staff);
                double start = a != null ? a.y() : line.top() + line.height() / 2;
                var slide = Curves.slide(line, a, b, local.get(span.from.staff), local.get(span.to.staff),
                        start, rise, span.from.mark.slide());
                var placement = span.from.mark.slide().placement();
                int fragment = fragments.getOrDefault(span, 0);
                if (slide != null) ink.add(Curves.scaledSlide(placement.apply(slide, fragment, sourceScale)
                        .withColor(span.from.mark.appearance().argb()), timedSource ? sourceScale : 1));
                advance(span, end, !placement.segments().isEmpty());
                continue;
            }
            boolean tie = span.from.mark.kind() == CurveKind.TIE;
            int direction = span.from.mark.direction() != 0 ? span.from.mark.direction() : span.to.mark.direction();
            if (!tie && direction == 0) direction = SlurPlacement.controlDirection(span.from.mark, span.to.mark);
            boolean automatic = direction == 0;
            if (automatic) {
                if (tie) {
                    if (!directions.containsKey(span)) {
                        boolean sourceUpper = span.from.staff < span.to.staff;
                        Tip upperTip = sourceUpper ? span.from : span.to;
                        Anchor upper = sourceUpper ? a : b;
                        directions.put(span, stem(score, upperTip, upper) > 0 ? -1 : 1);
                    }
                } else if (a != null) directions.put(span, span.from.event.grace() || a.stem() > 0 ? -1 : 1);
                direction = directions.getOrDefault(span, 1);
            }
            Curve curve;
            if (tie) {
                double pitch = a != null ? a.y() : b != null ? b.y() : line.top() + line.height() / 2;
                curve = TieFit.fit(line, bar, a, b, pitch - line.top(), direction, automatic);
            } else curve = SlurFit.fit(line, opening ? null : a, b, direction,
                    automatic && a != null && b != null && !opening, a != null && span.from.event.grace());
            if (!tie && automatic && a != null && b != null && !opening && !closing && !span.from.event.grace()
                    && span.from.mark.slurPlacement().equals(SlurPlacement.NONE)
                    && span.to.mark.slurPlacement().equals(SlurPlacement.NONE))
                curve = CrossSlurFit.fit(line, a, b, curve);
            int fragment = fragments.getOrDefault(span, 0);
            if (curve != null) {
                curve = span.from.mark.slurPlacement().apply(curve.withStroke(span.from.mark.stroke()), fragment, sourceScale);
                if (span.from.mark.slurPlacement().musicXml().specified() || span.to.mark.slurPlacement().musicXml().specified())
                    curve = SlurPlacement.applyMusicXml(curve, span.from.mark.slurPlacement(),
                            opening ? boundaryTip(score, span.from, staff, first, curve.x(), curve.y(), tops[staff], factor)
                                    : xmlTip(score, a, span.from.mark.slurPlacement(), notes, first, end, left, right),
                            span.to.mark.slurPlacement(),
                            closing ? boundaryTip(score, span.to, staff, end - 1, curve.endX(), curve.endY(), tops[staff], factor)
                                    : xmlTip(score, b, span.to.mark.slurPlacement(), notes, first, end, left, right));
                var weights = tie ? score.systemLayout().ties() : score.systemLayout().slurs();
                curve = weights.apply(curve, sourceScale).withColor(span.from.mark.appearance().argb());
                ink.add(curve);
                placed.add(new PlacedCurve(low, high, curve));
            }
            advance(span, end, !span.from.mark.slurPlacement().segments().isEmpty());
        }
    }
    private static boolean hiddenTip(Tip tip, StaffSections sections, int first, int end) {
        return tip.bar >= first && tip.bar < end && sections.timed(tip.staff)
                && !sections.printsAtEvent(tip.staff, tip.bar, tip.event.onset());
    }

    private void advance(Span span, int end, boolean authoredSegments) {
        if (!authoredSegments) return;
        if (span.to.bar >= end) fragments.merge(span, 1, Integer::sum);
        else fragments.remove(span);
    }
}
