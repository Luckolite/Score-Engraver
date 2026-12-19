package org.scoreengraver;

import java.util.Arrays;

/** Conservative column envelopes. Only horizontally overlapping ink constrains the gap. */
final class Skyline {
    private static final int COLUMNS = 256;
    private final double[] upper = new double[COLUMNS], lower = new double[COLUMNS];
    private final double scale;
    private double offset;

    Skyline(double width, double top, double bottom) {
        scale = COLUMNS / width;
        Arrays.fill(upper, top - .75);
        Arrays.fill(lower, bottom + .75);
    }

    void include(double left, double right, double top, double bottom) {
        int last = Math.min(COLUMNS - 1, (int) ((right + .45) * scale));
        for (int i = Math.max(0, (int) ((left - .45) * scale)); i <= last; i++) {
            upper[i] = Math.min(upper[i], top);
            lower[i] = Math.max(lower[i], bottom);
        }
    }

    void move(double dy) { offset += dy; }

    double separation(Skyline next) {
        double distance = Double.POSITIVE_INFINITY;
        for (int i = 0; i < COLUMNS; i++)
            distance = Math.min(distance, next.upper[i] - lower[i]);
        return distance + next.offset - offset;
    }
}
