package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;

/** Maintain staff-space rows while separating the ink of differently magnified augmentation dots. */
final class DotRows {
    private record Row(double y, double radius) {}
    private final List<Row> rows = new ArrayList<>();

    double place(double y, double radius, double step) {
        double previous;
        do {
            previous = y;
            for (Row row : rows) y = clear(y, radius, row.y, row.radius, step);
        } while (y != previous);
        rows.add(new Row(y, radius));
        return y;
    }

    /** Jump to the first clear authored staff-space row in the requested direction. */
    static double clear(double y, double radius, double otherY, double otherRadius, double step) {
        double gap = radius + otherRadius + .1;
        if (Math.abs(y - otherY) >= gap - 1e-8) return y;
        double target = otherY + Math.copySign(gap, step);
        return y + Math.max(1, Math.ceil((target - y) / step - 1e-8)) * step;
    }
}
