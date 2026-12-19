package org.scoreengraver;

import java.util.Arrays;

/** Conservative column envelopes. Only horizontally overlapping ink constrains the gap. */
final class Skyline {
    private static final int COLUMNS = 256;
    private final double[] upper = new double[COLUMNS], lower = new double[COLUMNS];
    private double scale;
    private double offset;
    private boolean highLedger, lowLedger;

    void note(double y, double top, double bottom) {
        highLedger |= y <= top - 3 + 1e-6;
        lowLedger |= y >= bottom + 3 - 1e-6;
    }

    // Notes on the third ledger line can sit halfway between ordinary staves.
    // Keep a wider gap there to disambiguate which staff they belong to.
    double staffClearance(Skyline next, double tighten) {
        return Math.max(.5, (lowLedger || next.highLedger ? 2 : 1) - tighten);
    }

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

    void scale(double factor) {
        for (int i = 0; i < COLUMNS; i++) {
            upper[i] *= factor;
            lower[i] *= factor;
        }
        offset *= factor;
        scale /= factor;
    }

    void merge(Skyline other) {
        for (int i = 0; i < COLUMNS; i++) {
            upper[i] = Math.min(upper[i], other.upper[i]);
            lower[i] = Math.max(lower[i], other.lower[i]);
        }
        highLedger |= other.highLedger;
        lowLedger |= other.lowLedger;
    }

    void move(double dy) { offset += dy; }

    double separation(Skyline next) {
        double distance = Double.POSITIVE_INFINITY;
        for (int i = 0; i < COLUMNS; i++)
            distance = Math.min(distance, next.upper[i] - lower[i]);
        return distance + next.offset - offset;
    }
}
