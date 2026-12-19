package org.scoreengraver;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

record Notation(List<Ink> ink, List<Anchor> anchors, int staff, int bar, double top) {
    private record BeamLane(String voice, Time graceOnset) {}
    private record Stem(double x, double high, double low, int direction, double size, Event note, boolean division) {
        double edge(int sign) { return sign > 0 ? high : low; }
        double axis(int sign) { return x + sign * .53 * size; }
    }

    void draw(Bar measure, List<Chord> chords, ToDoubleFunction<Event> position) {
        int inkStart = ink.size();
        Map<BeamLane, List<Stem>> groups = new LinkedHashMap<>();
        for (Chord chord : chords) {
            Event e = chord.event();
            double x = position.applyAsDouble(e);
            double high = top + chord.high(), low = top + chord.low();
            double size = chord.size();
            for (Chord.Head h : chord.heads()) {
                Event note = measure.events().get(h.index());
                double y = top + h.y();
                anchors.add(new Anchor(staff, bar, h.index(), x, y, top, x + h.offset()));
                if (!note.visible()) continue;
                if (measure.tab() && note.step() != null)
                    ink.add(new TabNumber(x, y, note.style().fret().number()));
                else head(note, chord, h, x);
            }
            var lane = new BeamLane(e.voice(), e.grace() ? e.onset() : null);
            var group = groups.computeIfAbsent(lane, k -> new ArrayList<>());
            if (e.step() == null || e.value() < 8) flush(group);
            if (e.step() == null) continue;
            if (!Double.isFinite(high)) continue;
            if (measure.tab()) {
                if (e.value() > 1) {
                    double base = top + measure.height() + .75;
                    for (int i = 0; i < e.dots(); i++)
                        ink.add(new Glyph(0xe1e7, x + .65 + .55 * i, base + 1.4, 1));
                    if (e.value() == 2) {
                        ink.add(new Line(x, base, x, base + 1.75, .12));
                        continue;
                    }
                    Stem rhythm = new Stem(x + .53, base, base, -1, 1, e, Tuplets.division(measure, e));
                    append(group, rhythm, measure);
                }
                continue;
            }
            for (double y = top - 1; y >= high; y--)
                ink.add(new Line(x + chord.left() - .92 * size, y, x + chord.right() + .92 * size, y, .16));
            for (double y = top + 5; y <= low; y++)
                ink.add(new Line(x + chord.left() - .92 * size, y, x + chord.right() + .92 * size, y, .16));
            int direction = chord.direction();
            marks(e, x, high, low, direction);
            if (e.value() == 1) continue;
            append(group, new Stem(x, high, low, direction, size, e, Tuplets.division(measure, e)), measure);
        }
        groups.values().forEach(this::flush);
        Tuplets.draw(measure, chords, position, ink, inkStart, top);
    }

    private void append(List<Stem> group, Stem stem, Bar measure) {
        Event e = stem.note;
        String beam = e.beams().isEmpty() ? "" : e.beams().get(0);
        if (beam.equals("begin") || (!group.isEmpty()
                && !compatible(group.get(group.size() - 1).note, e, measure))) flush(group);
        group.add(stem);
        if (beam.equals("end") || e.value() < 8) flush(group);
    }

    private void head(Event note, Chord chord, Chord.Head h, double origin) {
        double x = origin + h.offset(), y = top + h.y(), size = chord.size();
        int value = note.value();
        if (note.step() == null) {
            ink.add(new Glyph(0xe4e3 + Integer.numberOfTrailingZeros(value), x - .55 * size, y, size));
        } else {
            int glyph = value == 1 ? 0xe0a2 : value == 2 ? 0xe0a3 : 0xe0a4;
            ink.add(new Glyph(glyph, x - (value == 1 ? .85 : .59) * size, y, size));
            int accidental = switch (note.accidental()) {
                case "sharp" -> 0xe262;
                case "flat" -> 0xe260;
                case "natural" -> 0xe261;
                case "double-sharp" -> 0xe263;
                case "flat-flat" -> 0xe264;
                default -> 0;
            };
            if (accidental != 0) ink.add(new Glyph(accidental, origin + chord.left() + h.accidental(), y, size));
        }
        for (int i = 0; i < note.dots(); i++)
            ink.add(new Glyph(0xe1e7, origin + chord.right() + (.95 + i * .55) * size,
                    top + h.dotY(), size));
    }

    private void marks(Event note, double x, double high, double low, int sign) {
        double y = sign == 1 ? Math.max(top + 4, low) + 1 : Math.min(top, high) - 1;
        for (String mark : note.marks()) {
            int glyph = switch (mark) {
                case "accent" -> 0xe4a0;
                case "staccato" -> 0xe4a2;
                case "tenuto" -> 0xe4a4;
                case "strong-accent" -> 0xe4ac;
                case "inverted-mordent" -> 0xe56c;
                default -> 0;
            };
            if (glyph == 0) continue;
            boolean ornament = glyph >= 0xe500;
            ink.add(new Glyph(glyph + (sign == 1 && !ornament ? 1 : 0),
                    x - (ornament ? 1 : glyph == 0xe4a2 ? .2 : .62),
                    ornament ? Math.min(high, top) - 1.8 : y, 1));
            y += sign;
        }
    }

    private static boolean compatible(Event a, Event b, Bar bar) {
        if (a.style().mode() == BeamMode.SINGLE) return false;
        switch (b.style().mode()) {
            case START, SINGLE -> { return false; }
            case JOIN, BREAK_SECONDARY, BREAK_TERTIARY -> { return true; }
            default -> { }
        }
        if (a.style().mode() != BeamMode.AUTO) return true;
        if (!a.beams().isEmpty() || !b.beams().isEmpty())
            return !a.beams().isEmpty() && !b.beams().isEmpty();
        if (!a.onset().plus(a.duration()).equals(b.onset())) return false;
        Meter meter = bar.at(a.onset()).meter();
        if (!meter.equals(bar.at(b.onset()).meter())) return false;
        if (meter.beats() == 4 && meter.unit() == 4 && a.value() == 8 && b.value() == 8
                && b.onset().denominator() == 1 && b.onset().numerator() % 2 == 1
                && regularEighths(bar, b)) return true;
        int pulse = meter.beats() > 3 && meter.beats() % 3 == 0 && meter.unit() >= 8 ? 3 : 1;
        return beat(a.onset(), meter.unit(), pulse) == beat(b.onset(), meter.unit(), pulse);
    }

    // Four plain eighths may share a beam within either half of a common-time bar.
    private static boolean regularEighths(Bar bar, Event middle) {
        Time start = middle.onset().plus(new Time(-1, 1));
        Time half = new Time(1, 2);
        int found = 0;
        for (Event e : bar.events()) {
            if (!e.voice().equals(middle.voice()) || e.step() == null || e.grace() || e.value() != 8
                    || e.style().mode() != BeamMode.AUTO || !e.beams().isEmpty() || !e.duration().equals(half)) continue;
            for (int i = 0; i < 4; i++)
                if (e.onset().equals(start.plus(new Time(i, 2)))) found |= 1 << i;
        }
        return found == 15;
    }

    private static long beat(Time time, int unit, int pulse) {
        return Math.multiplyExact(time.numerator(), unit) / Math.multiplyExact(time.denominator(), 4L * pulse);
    }

    private static int levels(Stem stem) {
        return Math.max(Integer.numberOfTrailingZeros(stem.note.value()) - 2, stem.note.beams().size());
    }

    private static boolean linked(Stem next, int level) {
        return levels(next) > level && switch (next.note.style().mode()) {
            case BREAK_SECONDARY -> level < 1;
            case BREAK_TERTIARY -> level < 2;
            default -> true;
        };
    }

    // At a subdivision boundary a shorter terminal note starts its own beamlets.
    // Keep the primary beam continuous across the subdivision.
    private static boolean terminalBreak(List<Stem> group, int index, int level) {
        if (level < 1 || index < 2 || index + 1 != group.size()) return false;
        Stem last = group.get(index), previous = group.get(index - 1);
        if (levels(last) <= level + 1 || levels(previous) != level + 1
                || levels(group.get(index - 2)) <= level) return false;
        Time onset = last.note.onset();
        return onset.numerator() != 0 && (1L << level) % onset.denominator() == 0;
    }

    private static String segment(List<Stem> group, int index, int level) {
        Stem current = group.get(index);
        if (level > 0 && index + 1 < group.size() && group.get(index + 1).division
                && index > 0 && levels(group.get(index - 1)) > level) return "end";
        if (terminalBreak(group, index, level)) return "backward hook";
        if (terminalBreak(group, index + 1, level)) return "end";
        if (current.note.beams().size() > level) return current.note.beams().get(level);
        if (index + 1 < group.size() && linked(group.get(index + 1), level)) return "continue";
        if (index > 0 && linked(current, level) && levels(group.get(index - 1)) > level) return "end";
        return index == 0 ? "forward hook" : "backward hook";
    }

    private void flush(List<Stem> group) {
        if (group.isEmpty()) return;
        Stem first = group.get(0), last = group.get(group.size() - 1);
        int sign = first.direction;
        double start = first.axis(sign);
        double slope = last.x == first.x ? 0 : Math.max(-.22, Math.min(.22,
                (last.edge(sign) - first.edge(sign)) * .5 / (last.x - first.x)));
        double baseline = sign * Double.POSITIVE_INFINITY;
        for (Stem s : group) {
            double ideal = s.edge(sign) - sign * 3.4 * s.size - slope * (s.axis(sign) - start);
            baseline = sign > 0 ? Math.min(baseline, ideal) : Math.max(baseline, ideal);
        }
        for (int i = 0; i < group.size(); i++) {
            Stem s = group.get(i);
            double x = s.axis(sign), y = baseline + slope * (x - start);
            ink.add(new Line(x, s.edge(-sign), x, y, .12 * s.size));
            if (group.size() == 1 && s.note.value() >= 8)
                ink.add(new Glyph(0xe240 + 2 * (Integer.numberOfTrailingZeros(s.note.value()) - 3)
                        + (sign < 0 ? 1 : 0), x - .06 * s.size, y, s.size));
            if (s.note.style().slash()) {
                double center = y + sign * 1.1;
                ink.add(new Line(x - .55, center + .43, x + .75, center - .43, .13));
            }
        }
        if (group.size() > 1) drawBeams(group, sign, start, slope, baseline);
        group.clear();
    }

    private void drawBeams(List<Stem> group, int sign, double start, double slope, double baseline) {
        int depth = group.stream().mapToInt(Notation::levels).max().orElseThrow();
        for (int level = 0; level < depth; level++) {
            for (int i = 0; i < group.size(); i++) {
                Stem s = group.get(i);
                if (level >= levels(s)) continue;
                double x = s.axis(sign);
                double y = baseline + slope * (x - start);
                String type = segment(group, i, level);
                double end;
                if (type.equals("forward hook")) end = x + 1.2;
                else if (type.equals("backward hook")) end = x - 1.2;
                else if (type.equals("end") || i + 1 == group.size()) continue;
                else {
                    int j = i + 1;
                    while (j + 1 < group.size() && levels(group.get(j)) > level
                            && segment(group, j, level).equals("continue")) j++;
                    end = group.get(j).axis(sign);
                    i = j - 1;
                }
                double edge = y + sign * level * .78 * s.size;
                ink.add(new Beam(x, edge, end, edge + slope * (end - x), sign * .5 * s.size));
            }
        }
    }
}
