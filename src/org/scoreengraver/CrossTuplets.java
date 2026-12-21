package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** Tuplet fragments that span distinct printed staves, after cross-staff beams have settled. */
final class CrossTuplets {
    private record Fragment(int bar, Tuplet tuplet, BitSet visible) {}
    private record Key(int origin, int group) {}
    private record Member(Anchor anchor, Event event) {}
    private record Attack(int bar, Time time) {}
    private record PlacedMark(int low, int high, TupletMark mark) {}

    private final Score score;
    private final Map<Integer, List<Fragment>> bars = new HashMap<>();

    CrossTuplets(Score score) {
        this.score = score;
        for (var staff : score.staves()) {
            for (int bar = 0; bar < staff.size(); bar++) {
                for (Tuplet tuplet : staff.get(bar).tuplets()) {
                    if (tuplet.route() != null)
                        bars.computeIfAbsent(bar, ignored -> new ArrayList<>()).add(new Fragment(bar, tuplet, visibleStaffs(score, bar, tuplet)));
                }
            }
        }
    }

    void show(BitSet visible, int first, int end) {
        if (bars.isEmpty()) return;
        for (int i = first; i < end; i++) {
            var fragments = bars.get(i);
            if (fragments != null)
                for (var fragment : fragments) visible.or(fragment.visible);
        }
    }

    private static BitSet visibleStaffs(Score score, int bar, Tuplet tuplet) {
        var visible = new BitSet();
        for (var entry : tuplet.route().voices().entrySet()) {
            var measures = score.staves().get(entry.getKey());
            if (bar >= measures.size()) continue;
            for (Event event : measures.get(bar).events()) {
                if (member(tuplet, entry.getValue(), event)
                        && StaffSections.sourceAttack(score, entry.getKey(), bar, event.onset())) {
                    visible.set(entry.getKey());
                    break;
                }
            }
        }
        return visible;
    }

    private static boolean member(Tuplet tuplet, String voice, Event event) {
        return event.visible() && !event.grace() && voice.equals(event.voice())
                && event.onset().compareTo(tuplet.start()) >= 0 && event.onset().compareTo(tuplet.end()) < 0;
    }

    private final class Span {
        final Tuplet first;
        Tuplet last;
        final List<Member> notes = new ArrayList<>();
        Span(Tuplet first) { this.first = first; }
        void include(Fragment fragment, List<Anchor> anchors, StaffSections sections) {
            last = fragment.tuplet;
            var route = last.route();
            for (Anchor anchor : anchors) {
                String voice = route.voices().get(anchor.staff());
                if (voice == null) continue;
                Event event = score.staves().get(anchor.staff()).get(fragment.bar).events().get(anchor.index());
                if (member(last, voice, event) && (sections == null || !sections.timed(anchor.staff())
                        || sections.printsAtEvent(anchor.staff(), anchor.bar(), event.onset()))) notes.add(new Member(anchor, event));
            }
        }
    }

    void draw(int first, int end, double systemLeft, double systemRight, double[] tops,
              List<Anchor> anchors, List<Ink> ink, CrossSlurs rows) {
        draw(first, end, systemLeft, systemRight, tops, anchors, ink, rows, null);
    }

    void draw(int first, int end, double systemLeft, double systemRight, double[] tops,
              List<Anchor> anchors, List<Ink> ink, CrossSlurs rows, StaffSections sections) {
        if (bars.isEmpty()) return;
        Map<Integer, List<Anchor>> byBar = new HashMap<>();
        for (Anchor anchor : anchors) byBar.computeIfAbsent(anchor.bar(), ignored -> new ArrayList<>()).add(anchor);
        Map<Key, Span> groups = new LinkedHashMap<>();
        for (int bar = first; bar < end; bar++) {
            var fragments = bars.get(bar);
            if (fragments == null) continue;
            for (var fragment : fragments) {
                var t = fragment.tuplet;
                Span span = groups.computeIfAbsent(new Key(t.route().origin(), t.group()), ignored -> new Span(t));
                span.include(fragment, byBar.getOrDefault(bar, List.of()), sections);
            }
        }
        List<Span> ordered = new ArrayList<>(groups.values());
        ordered.sort(Comparator.comparingDouble(s -> s.notes.stream().mapToDouble(m -> m.anchor.x()).max().orElse(0)
                - s.notes.stream().mapToDouble(m -> m.anchor.x()).min().orElse(0)));
        List<PlacedMark> placed = new ArrayList<>();
        for (Span span : ordered) draw(span, systemLeft, systemRight, tops, ink, rows, placed);
    }

    private void draw(Span span, double systemLeft, double systemRight, double[] tops, List<Ink> ink,
                      CrossSlurs rows, List<PlacedMark> placed) {
        if (span.notes.isEmpty()) return;
        span.notes.sort(Comparator.comparingInt((Member m) -> m.anchor.bar()).thenComparing(m -> m.event.onset()));
        var source = span.notes.get(0).anchor;
        var target = span.notes.get(span.notes.size() - 1).anchor;
        double factor = source.staffScale();
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        int low = Integer.MAX_VALUE, high = -1, direction = 0;
        boolean needsBracket = span.first.continued() || span.last.continues();
        var attacks = new java.util.HashSet<Attack>();
        for (Member member : span.notes) {
            var a = member.anchor;
            left = Math.min(left, a.x() - .55 * a.staffScale());
            right = Math.max(right, a.x() + .55 * a.staffScale());
            low = Math.min(low, a.staff());
            high = Math.max(high, a.staff());
            if (attacks.add(new Attack(a.bar(), member.event.onset()))) direction += a.stem();
            needsBracket |= member.event.value() < 8 || member.event.step() == null;
        }
        if (span.first.continued()) left = systemLeft;
        if (span.last.continues()) right = systemRight;
        if (right <= left) return;
        TupletStyle style = span.first.style();
        var appearance = style.appearance().scaled(factor);
        var placement = appearance.position();
        double start = left + placement.x() * factor, end = right + placement.x() * factor;
        List<Ink> obstacles = rows.rowObstacles(ink, tops, low, high);
        for (var prior : placed) {
            if (prior.low <= high && prior.high >= low && !obstacles.contains(prior.mark))
                obstacles.add(prior.mark);
        }
        Beam sharedBeam = beamFor(obstacles, source, target);
        needsBracket |= sharedBeam == null;
        boolean bracket = style.bracket() == TupletBracket.SHOW || style.bracket() == TupletBracket.AUTO && needsBracket;
        String label = span.first.continued() ? "" : style.label();
        if (!bracket && label.isEmpty()) return;
        boolean above = style.side() == 0 ? direction >= 0 : style.side() > 0;
        double spanWidth = end - start;
        double rise = 0;
        if (bracket && !span.first.continued() && !span.last.continues()) {
            var geometry = appearance.geometry();
            double cap = geometry != null ? spanWidth * geometry.maximumSlope() : Math.min(1.5 * factor, spanWidth * .2);
            double requestedRise = target.y() - source.y();
            if (sharedBeam != null && sharedBeam.endX() != sharedBeam.x())
                requestedRise = spanWidth * (sharedBeam.endY() - sharedBeam.y()) / (sharedBeam.endX() - sharedBeam.x());
            rise = Math.max(-cap, Math.min(cap, requestedRise));
        }
        double edge = above ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
        for (Member member : span.notes) {
            var a = member.anchor;
            double offset = rise * ((a.x() - start) / spanWidth - .5);
            double head = a.y() - offset + (above ? -1 : 1) * .5 * a.staffScale();
            edge = above ? Math.min(edge, head) : Math.max(edge, head);
        }
        if (!bracket && sharedBeam != null) {
            edge = sharedBeam.yAt((start + end) / 2) + (above ? Math.min(0, sharedBeam.thickness()) : Math.max(0, sharedBeam.thickness()));
            var number = new TupletMark(span.first.actual(), start, end, 0, above, false,
                    label, false, false, 0, appearance);
            double center = (start + end) / 2;
            double half = Math.min(spanWidth / 2, number.halfLabel() + .15);
            edge = TupletLayout.clearanceEdge(obstacles, 0, center - half, center + half, 0, above, edge);
        } else edge = TupletLayout.clearanceEdge(obstacles, 0, start, end, rise, above, edge);
        double extra = TupletLayout.labelClearance(label, spanWidth, appearance, above, factor);
        double clearance = bracket && low != high ? .85 : 1.2;
        double y = edge + (above ? -1 : 1) * (clearance * factor + extra);
        var geometry = appearance.geometry();
        if (bracket && geometry != null) {
            int sign = above ? -1 : 1;
            double a = nativeDistance(source, geometry, sign) * factor;
            double b = nativeDistance(target, geometry, sign) * factor;
            y += (a + b) / 2;
            if (!span.first.continued() && !span.last.continues()) rise += b - a;
        }
        double requested = placement.staffY() == null ? y + placement.y() * factor
                : source.top() + (placement.staffY() + placement.y()) * factor;
        y = placement.automatic() ? (above ? Math.min(y, requested) : Math.max(y, requested)) : requested;
        var mark = new TupletMark(span.first.actual(), start, end, y, above, bracket, label,
                !span.first.continued(), !span.last.continues(), rise, appearance);
        ink.add(mark);
        placed.add(new PlacedMark(low, high, mark));
    }

    private static double nativeDistance(Anchor anchor, TupletGeometry geometry, int sign) {
        double distance = anchor.stem() == -sign ? geometry.stemDistance() : geometry.headDistance();
        return sign * (distance - .5);
    }

    private static Beam beamFor(List<Ink> obstacles, Anchor first, Anchor last) {
        Beam result = null;
        double error = Double.POSITIVE_INFINITY;
        for (Ink op : obstacles) if (op instanceof Beam beam && beam.stroke() == Stroke.BEAM) {
            double tolerance = .85 * Math.max(first.staffScale(), last.staffScale());
            double difference = Math.abs(beam.x() - first.stemX()) + Math.abs(beam.endX() - last.stemX());
            if (difference < error && difference <= 2 * tolerance) {
                result = beam;
                error = difference;
            }
        }
        return result;
    }
}
