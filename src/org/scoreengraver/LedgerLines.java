package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Share ledger lines across voices and separate consecutive attacks on each row. */
final class LedgerLines {
    private record Segment(double column, double left, double right, double y, double size, double staffScale) {}
    private final List<Segment> segments = new ArrayList<>();

    void add(double column, double left, double right, double y, double size) {
        add(column, left, right, y, size, 1);
    }

    void add(double column, double left, double right, double y, double size, double staffScale) {
        segments.add(new Segment(column, left, right, y, size, staffScale));
    }

    void draw(List<Ink> ink, int start) { draw(ink, start, SystemLayout.StaffLines.DEFAULT); }

    void draw(List<Ink> ink, int start, SystemLayout.StaffLines style) {
        if (segments.isEmpty()) return;
        segments.sort(Comparator.comparingDouble(Segment::y).thenComparingDouble(Segment::left));
        int end = ink.size();
        double trim = Math.max(0, style.extension() - .08);
        Segment previous = null;
        double left = 0, right = 0;
        for (Segment s : segments) {
            double next = s.left;
            // Keep a short overhang past the notehead even at the tightest spacing.
            double limit = s.left + trim * s.size;
            for (int i = start; i < end; i++) {
                if (!(ink.get(i) instanceof Glyph g) || g.x() >= s.left) continue;
                double width;
                if (g.noteAccidental()) width = Accidental.advance(g.code());
                else if (g.flag() && (g.code() & 1) == 0) width = Chord.FLAG_WIDTH;
                else continue;
                if (g.y() - g.reach(-1) > s.y + style.ledger() * s.staffScale / 2
                        || g.y() + g.reach(1) < s.y - style.ledger() * s.staffScale / 2) continue;
                next = Math.max(next, Math.min(limit, g.x() + width * g.scale() + .08));
            }
            if (previous != null) {
                if (previous.y == s.y && previous.staffScale == s.staffScale && previous.column == s.column && next <= right) {
                    right = Math.max(right, s.right);
                    continue;
                }
                if (previous.y == s.y && next < right + .14) {
                    double cut = (right + next) / 2;
                    right = Math.max(right - trim * previous.size, cut - .07);
                    next = Math.min(limit, cut + .07);
                }
                ink.add(Line.ledger(left, right, previous.y, style.ledger() * previous.staffScale));
            }
            previous = s;
            left = next;
            right = s.right;
        }
        ink.add(Line.ledger(left, right, previous.y, style.ledger() * previous.staffScale));
    }
}
