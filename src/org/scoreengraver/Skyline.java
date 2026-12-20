package org.scoreengraver;

import java.util.Arrays;

/** Conservative column envelopes. Only horizontally overlapping ink constrains the gap. */
final class Skyline {
    private static final int COLUMNS = 256;
    private final double[] upper = new double[COLUMNS], lower = new double[COLUMNS];
    private double scale;
    private double offset;
    private static final byte HIGH = 1, LOW = 2;
    private byte[] ledgers;

    void note(double left, double right, double y, double top, double bottom) {
        byte side;
        if (y <= top - 3 + 1e-6) side = HIGH;
        else if (y >= bottom + 3 - 1e-6) side = LOW;
        else return;
        if (ledgers == null) ledgers = new byte[COLUMNS];
        int last = lastColumn(right);
        for (int i = firstColumn(left); i <= last; i++) ledgers[i] |= side;
    }

    // A third-ledger note can sit halfway between the staves. Keep its
    // wider clearance local so it cannot enlarge a distant text gap.
    double staffShift(Skyline next, double tighten, double normal) {
        double wide = 2 - tighten;
        if (normal >= wide || ledgers == null && next.ledgers == null) return normal - separation(next);
        double shift = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < COLUMNS; i++) {
            boolean ledger = ledgers != null && (ledgers[i] & LOW) != 0
                    || next.ledgers != null && (next.ledgers[i] & HIGH) != 0;
            shift = Math.max(shift, (ledger ? wide : normal) - (next.upper[i] - lower[i]));
        }
        return shift + offset - next.offset;
    }

    Skyline(double width, double top, double bottom) {
        this(width, top, bottom, .75);
    }

    Skyline(double width, double top, double bottom, double padding) {
        scale = COLUMNS / width;
        Arrays.fill(upper, top - padding);
        Arrays.fill(lower, bottom + padding);
    }

    private int firstColumn(double left) { return Math.max(0, (int) ((left - .45) * scale)); }
    private int lastColumn(double right) { return Math.min(COLUMNS - 1, (int) ((right + .45) * scale)); }

    double upper(double left, double right) {
        double edge = Double.POSITIVE_INFINITY;
        int last = lastColumn(right);
        for (int i = firstColumn(left); i <= last; i++) edge = Math.min(edge, upper[i]);
        return edge + offset;
    }

    double lower(double left, double right) {
        double edge = Double.NEGATIVE_INFINITY;
        int last = lastColumn(right);
        for (int i = firstColumn(left); i <= last; i++) edge = Math.max(edge, lower[i]);
        return edge + offset;
    }

    void include(double left, double right, double top, double bottom) {
        int last = lastColumn(right);
        for (int i = firstColumn(left); i <= last; i++) {
            upper[i] = Math.min(upper[i], top);
            lower[i] = Math.max(lower[i], bottom);
        }
    }

    void include(Expressions.Range range) {
        if (range.slope() == 0) {
            include(range.left(), range.right(), range.top(), range.bottom());
            return;
        }
        int last = lastColumn(range.right());
        for (int i = firstColumn(range.left()); i <= last; i++) {
            double start = Math.max(range.left(), i / scale - .45);
            double end = Math.min(range.right(), (i + 1) / scale + .45);
            upper[i] = Math.min(upper[i], range.localTop(start, end));
            lower[i] = Math.max(lower[i], range.localBottom(start, end));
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
        if (other.ledgers != null) {
            if (ledgers == null) ledgers = other.ledgers.clone();
            else for (int i = 0; i < COLUMNS; i++) ledgers[i] |= other.ledgers[i];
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
