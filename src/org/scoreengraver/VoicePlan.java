package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.scoreengraver.Score.*;

/** Assign stem sides and rest positions before beaming. Displace heads after beam sides are fixed. */
final class VoicePlan {
    private record AttackTime(Time onset, int grace) {}
    private record VoiceRange(String voice, Time start, Time end) {}
    private final Map<String, Integer> sides = new HashMap<>();
    private final List<VoiceRange> occupancy = new ArrayList<>();

    VoicePlan(Bar bar) {
        if (bar.tab()) return;
        for (Event note : bar.events()) {
            if (note.visible() && !note.grace())
                sides.computeIfAbsent(note.voice(), voice -> voiceSide(voice, sides.size()));
        }
        if (sides.size() < 2) {
            sides.clear();
            return;
        }
        // A second voice can enter or leave mid-measure without visible rests.
        for (Event note : bar.events()) {
            if (!note.visible() || note.grace() || note.duration().compareTo(Time.ZERO) <= 0) continue;
            var range = new VoiceRange(note.voice(), note.onset(), note.onset().plus(note.duration()));
            if (occupancy.isEmpty() || !occupancy.get(occupancy.size() - 1).equals(range)) occupancy.add(range);
        }
    }

    boolean active() { return !sides.isEmpty(); }

    private static int voiceSide(String voice, int index) {
        try {
            int number = Integer.parseInt(voice);
            if (number > 0) index = number - 1;
        } catch (NumberFormatException ignored) {
            // Named MusicXML voices retain encounter order.
        }
        return index % 2 == 0 ? 1 : -1;
    }

    int side(Event event) {
        if (!active() || event.grace()) return 0;
        Time end = event.onset().plus(event.duration());
        for (VoiceRange other : occupancy)
            if (!other.voice().equals(event.voice()) && other.start().compareTo(end) < 0
                    && event.onset().compareTo(other.end()) < 0)
                return sides.getOrDefault(event.voice(), 0);
        return 0;
    }

    int direction(Event event, int fallback) {
        if (event.stem() != 0) return event.stem();
        int activeSide = side(event);
        return activeSide == 0 ? fallback : activeSide;
    }

    void resolve(Bar bar, List<Chord> chords, List<TimedStaffDisplay.Run> runs,
                 Set<CrossBeamVisibility.Attack> bridgeFlags) {
        if (sides.isEmpty()) return;
        Map<AttackTime, List<Integer>> simultaneous = new HashMap<>();
        Map<Time, List<Integer>> rests = new HashMap<>();
        for (int i = 0; i < chords.size(); i++) {
            Chord chord = chords.get(i);
            Event event = chord.event();
            if (!event.visible()) continue;
            if (event.step() == null) {
                if (event.grace()) continue;
                if (side(event) != 0) chords.set(i, rest(chord, chords, bar.pitchedSpacing()));
                rests.computeIfAbsent(event.onset(), t -> new ArrayList<>()).add(i);
            } else simultaneous.computeIfAbsent(new AttackTime(event.onset(), event.graceIndex()), t -> new ArrayList<>()).add(i);
        }
        var flags = new VoiceClearance.Flags(bar, chords, runs, bridgeFlags);
        for (var column : simultaneous.values()) {
            if (column.size() < 2) continue;
            // Respect the engraved left/right order before separating adjacent voices.
            column.sort(Comparator.<Integer>comparingDouble(i -> chords.get(i).event().style().placement().headX())
                    .thenComparingInt(i -> chords.get(i).direction()));
            // Adjacent voices can put both stems between the heads when
            // the upper note stems up and the lower note stems down.
            if (column.size() == 2) {
                Chord down = chords.get(column.get(0)), up = chords.get(column.get(1));
                if (down.direction() < 0 && up.direction() > 0 && Math.abs(down.high() - up.low() - .5 * bar.pitchedSpacing()) < 1e-8
                        && down.event().style().placement().headX() == up.event().style().placement().headX())
                    java.util.Collections.swap(column, 0, 1);
            }
            var separate = new BitSet();
            for (int j = 1; j < column.size(); j++) {
                int index = column.get(j);
                Chord chord = chords.get(index);
                double dx = 0;
                List<Integer> shared = new ArrayList<>();
                for (int k = 0; k < j; k++) {
                    Chord prior = chords.get(column.get(k));
                    for (var a : chord.heads()) for (var b : prior.heads()) {
                        Event note = bar.events().get(a.index()), other = bar.events().get(b.index());
                        if (!note.visible() || !other.visible()) continue;
                        Placement here = note.style().placement(), there = other.style().placement();
                        double deltaY = (a.y() + here.headY()) - (b.y() + there.headY());
                        double distance = Math.abs(deltaY);
                        int movingCode = note.style().head().glyph(note.headValue(), chord.direction());
                        int fixedCode = other.style().head().glyph(other.headValue(), prior.direction());
                        double movingScale = note.headScale() * Notehead.opticalScaleForGlyph(movingCode);
                        double fixedScale = other.headScale() * Notehead.opticalScaleForGlyph(fixedCode);
                        double contourSpacing = HeadContour.separation(movingCode, movingScale * note.headWidthFactor(),
                                movingScale, fixedCode, fixedScale * other.headWidthFactor(), fixedScale, deltaY);
                        if (distance > .5 && contourSpacing == 0) continue;
                        if (distance == 0 && a.accidental() != 0 && Chord.splitUnison(note, other))
                            separate.set(index);
                        double separation = a.offset() + here.headX() - (b.offset() + there.headX() + prior.shift());
                        if (distance == 0 && separation == 0
                                && note.style().parentheses().equals(other.style().parentheses())
                                && note.style().colors().equals(other.style().colors())
                                && java.util.Objects.equals(note.style().headLabel(), other.style().headLabel())
                                && note.style().placement().doubleStem() == other.style().placement().doubleStem()
                                && note.style().head() == other.style().head() && note.headScale() == other.headScale()
                                && note.alteration() == other.alteration() && note.value() == other.value()
                                && note.headValue() == other.headValue()
                                && note.printedDots() == other.printedDots() && note.duration().equals(other.duration())
                                && chord.direction() != prior.direction()) {
                            shared.add(a.index());
                            continue;
                        }
                        boolean whole = !note.stemmedValue() || !other.stemmedValue();
                        boolean second = Math.abs(distance - .5 * bar.pitchedSpacing()) < 1e-8 && here.headX() != there.headX();
                        double secondGap = Chord.SECOND_GAP + (Chord.STEM_WIDTH
                                - (Chord.stemWidth(note) + Chord.stemWidth(other)) / 2);
                        double width = distance > .5 ? contourSpacing
                                : Math.max(contourSpacing, (whole ? 1.85 : second ? secondGap : 1.32)
                                * (note.grace() ? Math.max(note.headScale(), other.headScale()) : 1));
                        if (distance <= .5 && (note.headWidthFactor() > 1 || other.headWidthFactor() > 1))
                            width = Math.max(width, note.inkHeadRadius() * note.headScale() + other.inkHeadRadius() * other.headScale() + .1);
                        if (note.style().parentheses().left()) width += HeadParentheses.PAD * note.headScale();
                        if (other.style().parentheses().right()) width += HeadParentheses.PAD * other.headScale();
                        dx = Math.max(dx, width - separation);
                    }
                }
                for (int k = 0; k < j; k++) {
                    Chord prior = chords.get(column.get(k));
                    Scene.Glyph flag = flags.flag(bar, prior);
                    if (flag == null) continue;
                    for (Chord.Head head : chord.heads()) {
                        Event note = bar.events().get(head.index());
                        if (!note.visible() || shared.contains(head.index())) continue;
                        var placement = note.style().placement();
                        double y = head.y() + placement.headY() + chord.event().style().placement().chord().y();
                        if (!VoiceClearance.flagOverlap(flag, y, .55 * note.headScale())) continue;
                        double x = head.offset() + placement.headX() + chord.event().style().placement().chord().x();
                        dx = Math.max(dx, VoiceClearance.flagRight(flag) + note.inkHeadRadius() * note.headScale() + .08 - x);
                    }
                }
                if (separate.get(index)) {
                    dx = Math.max(dx, VoiceMarks.splitOffset(bar, chords, column, j));
                    for (int k = 0; k < j; k++) {
                        Chord prior = chords.get(column.get(k));
                        Scene.Glyph flag = flags.flag(bar, prior);
                        if (flag != null) dx = VoiceMarks.clearMovingSigns(bar, chord, flag, dx);
                    }
                }
                if (shared.isEmpty()) {
                    var flag = flags.flag(bar, chord);
                    if (flag != null) {
                        double previous;
                        do {
                            previous = dx;
                            for (int k = 0; k < j; k++) {
                                int prior = column.get(k);
                                var other = chords.get(prior);
                                if (separate.get(prior)) dx = VoiceMarks.clearSplitSigns(bar, other, chord, flag, dx);
                                dx = VoiceClearance.clearPriorHeads(bar, other, flag, dx);
                                if (flags.singleton(other))
                                    dx = VoiceClearance.clearPriorShaft(bar, other, chord, flag, flags, dx);
                            }
                        } while (dx > previous);
                    }
                }
                if (shared.isEmpty()) dx = VoiceClearance.shafts(bar, chord, chords, column, j, flags, separate, dx);
                if (dx != 0 || !shared.isEmpty()) chords.set(index, chord.displace(dx, shared));
            }
            var glyphs = new ArrayList<Scene.Glyph>();
            for (int index : column) {
                Chord chord = chords.get(index);
                Scene.Glyph flag = flags.flag(bar, chord);
                if (flag != null) glyphs.add(flag);
            }
            VoiceMarks.resolve(bar, chords, column, separate, glyphs);
        }
        for (var entry : rests.entrySet()) {
            var column = entry.getValue();
            var attacks = simultaneous.getOrDefault(new AttackTime(entry.getKey(), 0), List.of());
            for (int index : column) {
                Chord rest = chords.get(index);
                if (!positioned(rest.event()) && rest.event().value() != 1)
                    chords.set(index, clearRestShafts(bar, rest, chords, attacks, flags));
            }
            if (column.size() > 1) separateRests(chords, column, bar.pitchedSpacing());
        }
    }

    private static Chord clearRestShafts(Bar bar, Chord rest, List<Chord> chords, List<Integer> attacks,
                                         VoiceClearance.Flags flags) {
        Event event = rest.event();
        double spacing = bar.pitchedSpacing();
        double origin = rest.origin(0) + event.style().placement().headX();
        double left = origin - Chord.restOrigin(event) * rest.size();
        double right = origin + DotStyle.restRight(event) * rest.size();
        double offset = event.style().placement().chord().y() + event.style().placement().headY();
        double y = rest.high() + offset;
        double previous;
        do {
            previous = y;
            for (int index : attacks) {
                Chord chord = chords.get(index);
                if (!flags.singleton(chord)) continue;
                Scene.Line stem = flags.rawShaft(bar, chord);
                if (stem != null && left < stem.x() + stem.thickness() / 2 && right > stem.x() - stem.thickness() / 2)
                    y = clearRest(rest, y, Math.min(stem.y(), stem.endY()), Math.max(stem.y(), stem.endY()), spacing);
                Scene.Glyph flag = flags.flag(bar, chord);
                if (flag != null && left < VoiceClearance.flagRight(flag) && right > flag.x())
                    y = clearRest(rest, y, flag.y() - flag.reach(-1), flag.y() + flag.reach(1), spacing);
            }
        } while (y != previous);
        return y == rest.high() + offset ? rest : rest.moveRest(y - offset, spacing);
    }

    private static double clearRest(Chord rest, double y, double top, double bottom, double spacing) {
        double above = top - reach(rest, 1) - .1;
        double below = bottom + reach(rest, -1) + .1;
        if (y <= above || y >= below) return y;
        return rest.direction() > 0 ? Math.floor(above / spacing) * spacing : Math.ceil(below / spacing) * spacing;
    }

    private static boolean positioned(Event e) {
        var placement = e.style().placement();
        return placement.restStep() != null || placement.head().y() != 0;
    }

    private static double reach(Chord chord, int side) {
        int value = chord.event().headValue();
        if (chord.event().style().headType().longStem()) return 1;
        if (value == 0) return side < 0 ? 1 : 0;
        if (value <= 2) return (value == 1) == (side > 0) ? .55 : 0;
        return new Scene.Glyph(chord.event().restGlyph(), 0, 0, chord.size()).reach(side);
    }

    private static void separateRests(List<Chord> chords, List<Integer> column, double spacing) {
        // Place fixed positions first, retaining voice order for the automatic rows.
        column.sort(Comparator.comparing(i -> !positioned(chords.get(i).event())));
        for (int i = 1; i < column.size(); i++) {
            int index = column.get(i);
            Chord chord = chords.get(index);
            if (positioned(chord.event())) continue;
            int side = chord.direction();
            double y = chord.high();
            // Walk outwards. Each move permanently clears at least one occupied row.
            for (int j = 0; j < i; j++) {
                Chord other = chords.get(column.get(j));
                double row = other.high() + other.event().style().placement().head().y();
                double above = row - reach(other, -1) - reach(chord, 1) - .2;
                double below = row + reach(other, 1) + reach(chord, -1) + .2;
                if (y <= above || y >= below) continue;
                y = side > 0 ? Math.floor(above / spacing) * spacing : Math.ceil(below / spacing) * spacing;
                j = -1;
            }
            if (y != chord.high()) chords.set(index, chord.moveRest(y, spacing));
        }
    }

    private static Chord rest(Chord rest, List<Chord> chords, double spacing) {
        Event event = rest.event();
        if (event.style().placement().restStep() != null) return rest;
        int side = rest.direction();
        double y = switch (event.value()) {
            case 1 -> side > 0 ? 0 : 4;
            case 4 -> 2 - 2 * side;
            default -> 2 - side;
        } * spacing;
        double clearance = event.value() == 4 ? 2.25 : 1.5;
        if (event.value() >= 16) clearance = Math.max(clearance, reach(rest, side) + .75);
        for (Chord other : chords) {
            if (other.event().step() == null || !other.event().visible() || other.event().grace()) continue;
            if (!event.onset().equals(other.event().onset()) && event.value() != 1) continue;
            if (side > 0) y = Math.min(y, Math.floor((other.high() - clearance) / spacing) * spacing);
            else y = Math.max(y, Math.ceil((other.low() + clearance) / spacing) * spacing);
        }
        return rest.moveRest(y, spacing);
    }
}
