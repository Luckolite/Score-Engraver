package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;

/** Assign stem sides and rest positions before beaming. Displace heads after beam sides are fixed. */
final class VoicePlan {
    private final Map<String, Integer> sides = new HashMap<>();

    VoicePlan(Bar bar) {
        if (bar.tab()) return;
        for (Event note : bar.events()) {
            if (note.visible() && !note.grace())
                sides.computeIfAbsent(note.voice(), voice -> voiceSide(voice, sides.size()));
        }
        if (sides.size() < 2) sides.clear();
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

    int direction(Event event, int fallback) {
        if (event.stem() != 0) return event.stem();
        return event.grace() ? fallback : sides.getOrDefault(event.voice(), fallback);
    }

    void resolve(Bar bar, List<Chord> chords) {
        if (sides.isEmpty()) return;
        Map<Time, List<Integer>> simultaneous = new HashMap<>();
        Map<Time, List<Integer>> rests = new HashMap<>();
        for (int i = 0; i < chords.size(); i++) {
            Chord chord = chords.get(i);
            Event event = chord.event();
            if (!event.visible() || event.grace()) continue;
            if (event.step() == null) {
                chords.set(i, rest(chord, chords, bar.pitchedSpacing()));
                rests.computeIfAbsent(event.onset(), t -> new ArrayList<>()).add(i);
            } else simultaneous.computeIfAbsent(event.onset(), t -> new ArrayList<>()).add(i);
        }
        var members = new HashMap<Integer, Integer>();
        for (Chord chord : chords) members.merge(chord.group(), 1, Integer::sum);
        for (var column : rests.values()) if (column.size() > 1) separateRests(chords, column, bar.pitchedSpacing());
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
                                : Math.max(contourSpacing, whole ? 1.85 : second ? secondGap : 1.32);
                        if (distance <= .5 && (note.headWidthFactor() > 1 || other.headWidthFactor() > 1))
                            width = Math.max(width, note.inkHeadRadius() * note.headScale() + other.inkHeadRadius() * other.headScale() + .1);
                        if (note.style().parentheses().left()) width += HeadParentheses.PAD * note.headScale();
                        if (other.style().parentheses().right()) width += HeadParentheses.PAD * other.headScale();
                        dx = Math.max(dx, width - separation);
                    }
                }
                for (int k = 0; k < j; k++) {
                    Chord prior = chords.get(column.get(k));
                    if (members.get(prior.group()) != 1) continue;
                    Scene.Glyph flag = Notation.isolatedFlag(bar, prior);
                    if (flag == null) continue;
                    for (Chord.Head head : chord.heads()) {
                        Event note = bar.events().get(head.index());
                        if (!note.visible() || shared.contains(head.index())) continue;
                        var placement = note.style().placement();
                        double y = head.y() + placement.headY() + chord.event().style().placement().chord().y();
                        if (!flagOverlap(flag, y, .55 * note.headScale())) continue;
                        double x = head.offset() + placement.headX() + chord.event().style().placement().chord().x();
                        dx = Math.max(dx, flagRight(flag) + note.inkHeadRadius() * note.headScale() + .08 - x);
                    }
                }
                if (separate.get(index)) dx = Math.max(dx, VoiceMarks.splitOffset(bar, chords, column, j));
                if (members.get(chord.group()) == 1 && shared.isEmpty()) {
                    var flag = Notation.isolatedFlag(bar, chord);
                    if (flag != null) {
                        double previous;
                        do {
                            previous = dx;
                            for (int k = 0; k < j; k++) {
                                int prior = column.get(k);
                                var other = chords.get(prior);
                                if (separate.get(prior)) dx = VoiceMarks.clearSplitSigns(bar, other, chord, flag, dx);
                                dx = clearPriorHeads(bar, other, flag, dx);
                                if (members.get(other.group()) == 1)
                                    dx = clearPriorShaft(bar, other, chord, flag, dx);
                            }
                        } while (dx > previous);
                    }
                }
                if (dx != 0 || !shared.isEmpty()) chords.set(index, chord.displace(dx, shared));
            }
            var flags = new ArrayList<Scene.Glyph>();
            for (int index : column) {
                Chord chord = chords.get(index);
                if (members.get(chord.group()) != 1) continue;
                Scene.Glyph flag = Notation.isolatedFlag(bar, chord);
                if (flag != null) flags.add(flag);
            }
            VoiceMarks.resolve(bar, chords, column, separate, flags);
        }
    }

    private static double clearPriorHeads(Bar bar, Chord chord, Scene.Glyph flag, double dx) {
        for (Chord.Head head : chord.heads()) {
            Event note = bar.events().get(head.index());
            if (!note.visible()) continue;
            var placement = note.style().placement();
            double y = head.y() + placement.headY() + chord.event().style().placement().chord().y();
            if (!flagOverlap(flag, y, .55 * note.headScale())) continue;
            double x = chord.origin(0) + head.offset() + placement.headX();
            double radius = note.inkHeadRadius() * note.headScale();
            if (flag.x() + dx < x + radius && flagRight(flag) + dx > x - radius)
                dx = x + radius + .08 - flag.x();
        }
        return dx;
    }

    private static double clearPriorShaft(Bar bar, Chord other, Chord moving, Scene.Glyph flag, double dx) {
        Scene.Line shaft = Notation.isolatedShaft(bar, other);
        if (shaft == null) return dx;
        double movingAxis = flag.x() + Chord.stemWidth(moving.stemNote(bar)) * moving.size() / 2 + dx;
        if (other.direction() == moving.direction() && Math.abs(shaft.x() - movingAxis) < .001) return dx;
        double left = shaft.x() - shaft.thickness() / 2, right = shaft.x() + shaft.thickness() / 2;
        double top = Math.min(shaft.y(), shaft.endY()), bottom = Math.max(shaft.y(), shaft.endY());
        if (bottom > flag.y() - flag.reach(-1) && top < flag.y() + flag.reach(1)
                && flag.x() + dx < right && flagRight(flag) + dx > left) dx = right + .08 - flag.x();
        for (Chord.Head head : moving.heads()) {
            Event note = bar.events().get(head.index());
            if (!note.visible()) continue;
            var placement = note.style().placement();
            double y = head.y() + placement.headY() + moving.event().style().placement().chord().y();
            if (y + .55 * note.headScale() <= top || y - .55 * note.headScale() >= bottom) continue;
            double x = moving.origin(0) + head.offset() + placement.headX();
            double radius = note.inkHeadRadius() * note.headScale();
            if (x + dx - radius < right && x + dx + radius > left) dx = right + radius + .08 - x;
        }
        return dx;
    }

    static boolean flagOverlap(Scene.Glyph flag, double y, double radius) {
        return y + radius > flag.y() - flag.reach(-1) && y - radius < flag.y() + flag.reach(1);
    }

    static double flagRight(Scene.Glyph flag) {
        double width = (flag.code() & 1) == 0 ? Chord.FLAG_WIDTH : 1.224;
        return flag.x() + width * flag.scale();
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
