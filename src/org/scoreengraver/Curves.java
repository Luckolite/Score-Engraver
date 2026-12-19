package org.scoreengraver;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** Resolve spans after line breaking so a single musical connection can cross systems. */
final class Curves {
    private record Key(int staff, String voice, CurveKind kind, int number, Integer pitch) {}
    private record Start(Anchor anchor, int direction, int system) {}
    record SystemLine(double left, double right, double top, List<Anchor> notes) {}

    private final Map<Key, ArrayDeque<Start>> pending = new HashMap<>();
    private final Map<Integer, List<SystemLine>> lines = new HashMap<>();
    private final List<Ink> ink;

    Curves(List<Ink> ink) { this.ink = ink; }

    void add(int staff, double left, double right, double top, List<Anchor> anchors) {
        lines.computeIfAbsent(staff, k -> new ArrayList<>()).add(new SystemLine(left, right, top, List.copyOf(anchors)));
    }

    void draw(Score score) {
        for (int staff = 0; staff < score.staves().size(); staff++) {
            List<SystemLine> systems = lines.get(staff);
            for (int i = 0; i < systems.size(); i++) {
                for (Anchor a : systems.get(i).notes) {
                    Event event = score.staves().get(staff).get(a.bar()).events().get(a.index());
                    for (Endpoint end : event.style().endpoints()) {
                        boolean tie = end.kind() == CurveKind.TIE;
                        Key key = new Key(staff, event.voice(), end.kind(), end.number(), tie ? event.step() : null);
                        var starts = pending.computeIfAbsent(key, k -> new ArrayDeque<>());
                        if (end.start()) {
                            int dir = end.direction() != 0 ? end.direction()
                                    : event.stem() != 0 ? -event.stem() : a.y() < a.top() + 2 ? 1 : -1;
                            starts.push(new Start(a, dir, i));
                        } else if (!starts.isEmpty()) {
                            connect(systems, starts.pop(), a, i, end.kind());
                        }
                    }
                }
            }
        }
    }

    private void connect(List<SystemLine> systems, Start start, Anchor end, int last, CurveKind kind) {
        boolean tie = kind == CurveKind.TIE;
        double pad = tie ? .68 : .22;
        int dir = start.direction;
        for (int i = start.system; i <= last; i++) {
            SystemLine line = systems.get(i);
            double x = i == start.system ? start.anchor.headX() + pad : line.left;
            double right = i == last ? end.headX() - pad : line.right;
            if (right <= x) continue;
            double outer = dir > 0 ? -.6 : 4.6;
            double y = i == start.system ? endpoint(line, start.anchor, dir, tie)
                    : line.top + (tie ? start.anchor.y() - start.anchor.top() : outer);
            double bottom = i == last ? endpoint(line, end, dir, tie)
                    : line.top + (tie ? end.y() - end.top() : outer);
            double lift = Math.min(tie ? 1.25 : 2.6, .48 + Math.sqrt(right - x) * .44);
            if (!tie) {
                for (Anchor obstacle : line.notes) {
                    double t = (obstacle.headX() - x) / (right - x);
                    if (obstacle.x() == start.anchor.x() && i == start.system
                            || obstacle.x() == end.x() && i == last || t <= 0 || t >= 1) continue;
                    double gap = dir * (y + (bottom - y) * t - obstacle.y()) + .9;
                    lift = Math.max(lift, Math.min(5.5, gap / (3 * t * (1 - t))));
                }
            }
            ink.add(new Curve(kind, x, y, right, bottom, -dir * lift, dir * (tie ? .16 : .21)));
        }
    }

    private static double endpoint(SystemLine line, Anchor anchor, int dir, boolean tie) {
        double y = anchor.y();
        if (!tie) {
            for (Anchor other : line.notes)
                if (other.x() == anchor.x()) y = dir > 0 ? Math.min(y, other.y()) : Math.max(y, other.y());
        }
        return y - dir * (tie ? .32 : .82);
    }
}
