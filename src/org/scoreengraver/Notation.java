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
    private record Attack(String voice, Time onset, int grace) {}
    private record Stem(double x, double high, double low, int direction, double size, Event note) {
        double edge(int sign) { return sign > 0 ? high : low; }
        double axis(int sign) { return x + sign * .53 * size; }
    }

    void draw(Bar measure, ToDoubleFunction<Event> position) {
        Map<Attack, List<Integer>> chords = new LinkedHashMap<>();
        for (int i = 0; i < measure.events().size(); i++) {
            Event e = measure.events().get(i);
            var attack = new Attack(e.voice(), e.onset(), e.graceIndex());
            chords.computeIfAbsent(attack, k -> new ArrayList<>()).add(i);
        }
        Map<BeamLane, List<Stem>> groups = new LinkedHashMap<>();
        for (var indices : chords.values()) {
            Event e = measure.events().get(indices.get(0));
            double x = position.applyAsDouble(e);
            double high = Double.POSITIVE_INFINITY, low = Double.NEGATIVE_INFINITY;
            double size = e.grace() ? .68 : 1;
            for (int index : indices) {
                Event note = measure.events().get(index);
                double y = note.step() == null ? top + (note.value() == 1 ? 1 : 2)
                        : top + 4 - .5 * (note.step() - measure.bottomStep());
                anchors.add(new Anchor(staff, bar, index, x, y, top));
                if (!note.visible()) continue;
                if (!Double.isFinite(high)) e = note;
                high = Math.min(y, high);
                low = Math.max(y, low);
                head(note, x, y, size);
            }
            var lane = new BeamLane(e.voice(), e.grace() ? e.onset() : null);
            var group = groups.computeIfAbsent(lane, k -> new ArrayList<>());
            if (e.step() == null || e.value() < 8) flush(group);
            if (e.step() == null) continue;
            if (!Double.isFinite(high)) continue;
            for (double y = top - 1; y >= high; y--)
                ink.add(new Line(x - .92, y, x + .92, y, .16));
            for (double y = top + 5; y <= low; y++)
                ink.add(new Line(x - .92, y, x + .92, y, .16));
            int direction = e.stem() != 0 ? e.stem() : e.grace() ? 1 : high + low < 2 * top + 4 ? -1 : 1;
            marks(e, x, high, low, direction);
            if (e.value() == 1) continue;
            Stem stem = new Stem(x, high, low, direction, size, e);
            String beam = e.beams().isEmpty() ? "" : e.beams().get(0);
            if (beam.equals("begin") || (!group.isEmpty()
                    && !compatible(group.get(group.size() - 1).note, e, measure))) flush(group);
            group.add(stem);
            if (beam.equals("end") || e.value() < 8) flush(group);
        }
        groups.values().forEach(this::flush);
    }

    private void head(Event note, double x, double y, double size) {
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
            if (accidental != 0) ink.add(new Glyph(accidental, x - 1.88 * size, y, size));
        }
        for (int i = 0; i < note.dots(); i++)
            ink.add(new Glyph(0xe1e7, x + (.95 + i * .55) * size, y % 1 == 0 ? y - .5 : y, size));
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
        int pulse = bar.beats() > 3 && bar.beats() % 3 == 0 && bar.unit() >= 8 ? 3 : 1;
        return beat(a.onset(), bar.unit(), pulse) == beat(b.onset(), bar.unit(), pulse);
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
