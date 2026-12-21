package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import static org.scoreengraver.HorizontalLayout.Column;
import static org.scoreengraver.Score.*;

/** Lets a sustained augmentation dot occupy an otherwise empty part of the next voice's column. */
final class PolyphonicDotSpacing {
    private PolyphonicDotSpacing() {}

    record Share(Column next, double trailing) {}

    static Map<Integer, Share> shares(Bar bar, List<Chord> chords, double scale) {
        if (bar.tab() || bar.hasLineProfiles() || chords.size() < 3) return Map.of();
        String voice = chords.get(0).event().voice();
        boolean polyphonic = false, dotted = false;
        for (Chord chord : chords) {
            polyphonic |= !voice.equals(chord.event().voice());
            dotted |= sustainedDot(chord);
        }
        if (!polyphonic || !dotted) return Map.of();
        var columns = new TreeMap<Column, List<Integer>>();
        for (int i = 0; i < chords.size(); i++)
            columns.computeIfAbsent(new Column(chords.get(i).event()), ignored -> new ArrayList<>()).add(i);
        var result = new HashMap<Integer, Share>();
        for (var entry : columns.entrySet()) {
            Column onset = entry.getKey();
            var simultaneous = entry.getValue();
            var next = columns.higherEntry(onset);
            if (onset.grace() != 0 || simultaneous.size() < 2 || next == null || next.getKey().grace() != 0) continue;
            int candidate = -1;
            for (int index : simultaneous) if (sustainedDot(chords.get(index))) {
                if (candidate >= 0) { candidate = -1; break; }
                candidate = index;
            }
            if (candidate < 0) continue;
            Chord chord = chords.get(candidate);
            Event note = chord.event();
            if (note.onset().plus(note.duration()).compareTo(next.getKey().onset()) <= 0) continue;
            boolean shorterVoice = false;
            for (int index : simultaneous) if (index != candidate) {
                Chord other = chords.get(index);
                Event event = other.event();
                shorterVoice |= event.visible() && !event.voice().equals(note.voice())
                        && event.onset().plus(event.duration()).compareTo(next.getKey().onset()) <= 0;
            }
            if (!shorterVoice) continue;
            var head = chord.heads().get(0);
            if (head.shared()) continue;
            var placement = note.style().placement();
            var dot = placement.dot(0);
            double radius = .2 * DotStyle.of(note).glyphScale(note);
            double headY = head.y() + chord.event().style().placement().chord().y() + placement.head().y();
            double y = headY + head.dotY() - head.y() + dot.y();
            double x = chord.origin(0) + placement.head().x() + head.dotX(chord, 0) + dot.x();
            double bareAfter = Math.max(0, chord.right() + chord.shift()
                    + Math.max(0, chord.event().style().placement().chord().x() + placement.head().x()));
            double dotRight = x + 2 * radius;
            double left = Double.POSITIVE_INFINITY;
            for (int index : next.getValue())
                left = Math.min(left, leftObstacle(bar, chords.get(index), y - radius - .08, y + radius + .08, headY, y));
            // A rightward gap of at least one ordinary head separation is
            // already reserved by the rhythmic grid. Only retain the dot's
            // additional bearing if overlapping vertical ink needs it.
            double trailing = Math.max(bareAfter, dotRight + .15 - left - 1.45 / scale);
            // A manually displaced dot can extend through the next gap. Keep
            // its ink behind the second possible short-note attack as well.
            trailing = Math.max(trailing, dotRight - 1.8 / scale);
            // A tiny saving would be consumed by the physical minimum
            // spacing of a protected dot interval.
            if ((chord.after() - trailing) * scale > .25) result.put(candidate, new Share(next.getKey(), trailing));
        }
        return result;
    }

    private static boolean sustainedDot(Chord chord) {
        Event note = chord.event();
        var style = note.style();
        return note.visible() && note.step() != null && !note.grace() && note.printedDots() == 1
                && note.value() <= 4 && chord.heads().size() == 1 && note.headScale() == 1
                && style.head() == Notehead.NORMAL && !style.unpitched() && !style.slash()
                && style.headLabel() == null && style.parentheses().equals(HeadParentheses.NONE)
                && style.roll() == null && style.bridge() == null && style.tremolo() == null && style.bend() == null
                && note.marks().isEmpty() && style.endpoints().stream().allMatch(e -> e.kind() == CurveKind.TIE || e.kind() == CurveKind.SLUR) && !style.placement().doubleStem();
    }

    private static double leftObstacle(Bar bar, Chord chord, double dotTop, double dotBottom,
                                       double originY, double dotY) {
        Event event = chord.event();
        if (event.style().bridge() != null || event.style().placement().doubleStem() || event.style().roll() != null)
            return Double.NEGATIVE_INFINITY;
        double base = event.style().placement().chord().y(), origin = chord.origin(0);
        double left = Double.POSITIVE_INFINITY;
        var shaftNote = chord.stemNote(bar);
        double shaft = origin + event.style().placement().stem().x() + chord.direction() * Chord.stemOffset(shaftNote) * chord.size();
        double stemLeft = shaft - Chord.stemWidth(shaftNote) * chord.size() / 2;
        for (var head : chord.heads()) {
            Event note = bar.events().get(head.index());
            if (!note.visible()) continue;
            if (note.step() == null || note.style().unpitched() || note.style().headLabel() != null)
                return Double.NEGATIVE_INFINITY;
            double y = base + head.y() + note.style().placement().head().y();
            // A dot moved to a neighbouring row keeps its reading clearance
            // for an attack travelling into that row.
            if (dotY < originY - .25 && y <= originY || dotY > originY + .25 && y >= originY)
                return Double.NEGATIVE_INFINITY;
            int glyph = note.style().head().glyph(note.headValue(), chord.direction());
            double vertical = note.style().head().opticalScale(note.headValue()) * note.headScale();
            double top = y - Notehead.verticalReach(glyph, -1) * vertical;
            double bottom = y + Notehead.verticalReach(glyph, 1) * vertical;
            if (dotTop < bottom && dotBottom > top) {
                double radius = Math.max(note.inkHeadRadius(), note.printedHeadRadius()) * note.headScale();
                left = Math.min(left, origin + head.offset() + note.style().placement().head().x() - radius);
            }
            if (head.accidental() != 0) {
                double signY = y + note.sign().offset().y();
                if (dotTop < signY + note.sign().inkReach(1) * note.headScale()
                        && dotBottom > signY - note.sign().inkReach(-1) * note.headScale())
                    return Double.NEGATIVE_INFINITY;
            }
            // The beam group can extend a stem past its ordinary length.
            // Reserve the stem's actual horizontal bearing along that side.
            if (note.stemmedValue() && !note.style().placement().stemless()
                    && (chord.direction() > 0 ? dotTop < bottom : dotBottom > top))
                left = Math.min(left, stemLeft);
            if (note.printedLedger()) {
                Time time = note.onset();
                double inset = bar.ruleInsetAt(time), spacing = bar.ruleSpacing();
                if (head.y() < inset) {
                    for (double rule = inset - spacing; rule >= head.y() - 1e-8; rule -= spacing)
                        if (dotTop < rule + base + .1 && dotBottom > rule + base - .1) return Double.NEGATIVE_INFINITY;
                } else {
                    for (double rule = bar.firstLowerLedgerAt(time); rule <= head.y() + 1e-8; rule += spacing)
                        if (dotTop < rule + base + .1 && dotBottom > rule + base - .1) return Double.NEGATIVE_INFINITY;
                }
            }
        }
        return left;
    }
}
