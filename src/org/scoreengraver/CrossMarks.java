package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.scoreengraver.Scene.*;

/** Reposition marks whose local row could not see the final cross-staff shafts. */
final class CrossMarks {
    private record Request(int staff, int bar, double top, double factor, int side, boolean horizontal, List<Glyph> glyphs) {}
    private record Group(int side, double scale, boolean horizontal, List<Obstacle> members) {}
    private record Shift(double x, double y) {
        double cost() { return Math.abs(y) + 2.5 * Math.abs(x); }
    }
    private record Address(int index, int part) {}
    private static final class Obstacle {
        final Address address;
        final Ink ink;
        BeamClearance box;

        Obstacle(Address address, Ink ink, BeamClearance box) {
            this.address = address;
            this.ink = ink;
            this.box = box;
        }
    }

    record Extent(double top, double bottom) {
        static final Extent EMPTY = new Extent(Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY);
    }

    record Recorder(CrossMarks owner, int staff, int bar, double top, double factor) {
        void add(List<Ink> ink, int first, int end, int side, LabelPlacement position) {
            List<Glyph> glyphs = ink.subList(first, end).stream().filter(Glyph.class::isInstance)
                    .map(Glyph.class::cast).collect(JavaCompat.immutableList());
            if (!glyphs.isEmpty()) owner.requests.add(new Request(staff, bar, top, factor, side, position.measureX() == null && position.x() == 0, glyphs));
        }
    }

    private final Map<Integer, Integer> rows = new HashMap<>();
    private final Set<Integer> bridging = new HashSet<>();
    private final List<Request> requests = new ArrayList<>();

    void startRow(int staff, int index) { rows.put(staff, index); }
    Recorder recorder(int staff, int bar, double top, double factor) {
        bridging.add(staff);
        return new Recorder(this, staff, bar, top, factor);
    }

    private static BeamClearance bounds(Ink item) {
        if (item instanceof Glyph glyph) return BeamClearance.bounds(glyph, true);
        if (item instanceof Beam beam) return BeamClearance.beam(beam);
        if (item instanceof Line line && (line.stem() || line.role() == LineRole.LEDGER)) {
            double half = line.thickness() / 2;
            double left = Math.min(line.x(), line.endX()), right = Math.max(line.x(), line.endX());
            return new BeamClearance(left - half, right + half, Math.min(line.y(), line.endY()) - (line.stem() ? 0 : half),
                    Math.max(line.y(), line.endY()) + (line.stem() ? 0 : half), true, 0);
        }
        if (item instanceof Curve curve) {
            var range = CurveGeometry.verticalRange(curve, curve.x(), curve.endX());
            return range == null ? null : new BeamClearance(curve.x() - curve.strokeWidth() / 2,
                    curve.endX() + curve.strokeWidth() / 2, range.top(), range.bottom(), true, 0);
        }
        if (item instanceof TupletMark mark) {
            double center = (mark.left() + mark.right()) / 2;
            double left = mark.bracket() ? mark.left() : center - mark.halfLabel();
            double right = mark.bracket() ? mark.right() : center + mark.halfLabel();
            return new BeamClearance(left, right, mark.top(), mark.bottom(), true, 0);
        }
        return null;
    }

    private static void add(List<Obstacle> obstacles, Map<Address, Obstacle> index, Address address, Ink ink) {
        if (ink == null) return;
        BeamClearance box = bounds(ink);
        if (box == null) return;
        var obstacle = new Obstacle(address, ink, box);
        obstacles.add(obstacle);
        index.put(address, obstacle);
    }

    Extent place(List<Ink> ink, int crossStart, double[] tops, StaffSections sections) {
        if (bridging.isEmpty()) {
            rows.clear();
            return Extent.EMPTY;
        }
        int first = rows.values().stream().mapToInt(Integer::intValue).min().orElse(crossStart);
        List<Obstacle> obstacles = new ArrayList<>();
        Map<Address, Obstacle> index = new HashMap<>();
        for (int i = first; i < ink.size(); i++) {
            Ink item = ink.get(i);
            if (item instanceof Scaled row) {
                for (int j = 0; j < row.parts().size(); j++)
                    add(obstacles, index, new Address(i, j), ScaledObstacles.place(row.parts().get(j), row));
            } else add(obstacles, index, new Address(i, -1), item);
        }
        List<Group> groups = new ArrayList<>();
        Set<Address> handled = new HashSet<>();
        for (Request request : requests) {
            if (!sections.prints(request.staff, request.bar)) continue;
            List<Obstacle> group = new ArrayList<>();
            double dy = tops[request.staff] - request.top * request.factor;
            for (Glyph glyph : request.glyphs) {
                Glyph expected = glyph.placed(glyph.x() * request.factor, glyph.y() * request.factor + dy, request.factor);
                for (Obstacle obstacle : obstacles) {
                    if (!handled.contains(obstacle.address) && obstacle.ink instanceof Glyph actual && sameGlyph(expected, actual)) {
                        handled.add(obstacle.address);
                        group.add(obstacle);
                        break;
                    }
                }
            }
            if (!group.isEmpty()) groups.add(new Group(request.side, request.factor, request.horizontal, group));
        }

        // Standalone trill directions are placed after the rhythmic row. Keep
        // their auxiliary accidentals with the symbol if a cross shaft forces it away.
        for (Obstacle obstacle : obstacles) {
            if (handled.contains(obstacle.address) || obstacle.address.index >= crossStart
                    || !(obstacle.ink instanceof Glyph glyph) || glyph.code() != 0xe566) continue;
            int staff = staffAt(obstacle.address.index);
            if (!bridging.contains(staff)) continue;
            int side = glyph.y() < tops[staff] + 1 ? -1 : 1;
            var group = new ArrayList<Obstacle>();
            group.add(obstacle);
            handled.add(obstacle.address);
            int next = obstacle.address.part < 0 ? obstacle.address.index + 1 : obstacle.address.part + 1;
            for (int count = 0; count < 4; count++, next++) {
                Address address = obstacle.address.part < 0 ? new Address(next, -1) : new Address(obstacle.address.index, next);
                Obstacle sign = index.get(address);
                if (sign == null || handled.contains(address) || !(sign.ink instanceof Glyph g) || !g.noteAccidental()
                        || sign.box.x() > obstacle.box.endX() || sign.box.endX() < obstacle.box.x()) break;
                group.add(sign);
                handled.add(address);
            }
            groups.add(new Group(side, glyph.scale(), true, group));
        }

        Map<Integer, List<Ink>> replacements = new HashMap<>();
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        for (Group placed : groups) {
            List<Obstacle> group = placed.members;
            Set<Address> owned = new HashSet<>();
            for (Obstacle member : group) owned.add(member.address);
            boolean collision = false;
            for (Obstacle member : group) for (Obstacle obstacle : obstacles) {
                if (owned.contains(obstacle.address)) continue;
                if (obstacle.address.index < crossStart && !(obstacle.ink instanceof TupletMark) && !(obstacle.ink instanceof Curve)) continue;
                if (clear(member.box, obstacle, placed.side, 0) != 0) {
                    collision = true;
                    break;
                }
            }
            if (!collision) continue;
            Shift best = new Shift(0, verticalShift(group, obstacles, owned, placed.side, 0));
            if (placed.horizontal && Math.abs(best.y) > .9 * placed.scale) {
                double left = group.stream().mapToDouble(member -> member.box.x()).min().orElseThrow();
                double right = group.stream().mapToDouble(member -> member.box.endX()).max().orElseThrow();
                int steps = Math.max(4, Math.min(8, (int) Math.ceil((right - left) / (.32 * placed.scale))));
                for (int step = 1; step <= steps; step++) {
                    for (int side : new int[]{-1, 1}) {
                        double dx = side * .16 * placed.scale * step;
                        Shift alternative = new Shift(dx, verticalShift(group, obstacles, owned, placed.side, dx));
                        if (alternative.cost() < best.cost()) best = alternative;
                    }
                }
            }
            for (Obstacle member : group) {
                Address address = member.address;
                if (address.part < 0) {
                    ink.set(address.index, StaffShift.shift(ink.get(address.index), best.x, best.y));
                } else {
                    Scaled row = (Scaled) ink.get(address.index);
                    var parts = replacements.computeIfAbsent(address.index, ignored -> new ArrayList<>(row.parts()));
                    parts.set(address.part, StaffShift.shift(parts.get(address.part), best.x / row.factor(), best.y / row.factor()));
                }
                member.box = shifted(member.box, best.x, best.y);
                top = Math.min(top, member.box.top());
                bottom = Math.max(bottom, member.box.bottom());
            }
        }
        for (var entry : replacements.entrySet()) {
            Scaled row = (Scaled) ink.get(entry.getKey());
            ink.set(entry.getKey(), new Scaled(row.x(), row.y(), row.factor(), entry.getValue()));
        }
        requests.clear();
        bridging.clear();
        rows.clear();
        return new Extent(top, bottom);
    }

    private static double verticalShift(List<Obstacle> group, List<Obstacle> obstacles, Set<Address> owned,
                                        int side, double dx) {
        double shift = 0, previous;
        do {
            previous = shift;
            for (Obstacle member : group) {
                BeamClearance mark = shifted(member.box, dx, 0);
                for (Obstacle obstacle : obstacles)
                    if (!owned.contains(obstacle.address)) shift = clear(mark, obstacle, side, shift);
            }
        } while (Math.abs(shift - previous) > 1e-8);
        return shift;
    }

    private static BeamClearance shifted(BeamClearance box, double dx, double dy) {
        return new BeamClearance(box.x() + dx, box.endX() + dx, box.top() + dy, box.bottom() + dy,
                box.twoSided(), box.slope());
    }

    private int staffAt(int index) {
        int staff = -1, best = -1;
        for (var row : rows.entrySet()) {
            if (row.getValue() <= index && (row.getValue() > best || row.getValue() == best && row.getKey() > staff)) {
                best = row.getValue();
                staff = row.getKey();
            }
        }
        return staff;
    }

    private static boolean sameGlyph(Glyph a, Glyph b) {
        return a.code() == b.code() && a.argb() == b.argb() && a.noteAccidental() == b.noteAccidental()
                && Math.abs(a.x() - b.x()) < 1e-6 && Math.abs(a.y() - b.y()) < 1e-6
                && Math.abs(a.scale() - b.scale()) < 1e-6;
    }

    private static double clear(BeamClearance mark, Obstacle item, int side, double shift) {
        BeamClearance obstacle = item.box;
        double left = Math.max(mark.x(), obstacle.x()), right = Math.min(mark.endX(), obstacle.endX());
        if (left >= right) return shift;
        double top = Math.min(obstacle.topAt(left), obstacle.topAt(right));
        double bottom = Math.max(obstacle.bottomAt(left), obstacle.bottomAt(right));
        if (item.ink instanceof Curve curve) {
            var range = CurveGeometry.verticalRange(curve, left, right);
            if (range == null) return shift;
            top = range.top();
            bottom = range.bottom();
        }
        if (mark.top() + shift >= bottom || mark.bottom() + shift <= top) return shift;
        return side > 0 ? bottom - mark.top() + .08 : top - mark.bottom() - .08;
    }
}
