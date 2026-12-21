package org.scoreengraver;

import java.util.Arrays;

/** Conservative column envelopes. Only horizontally overlapping ink constrains the gap. */
final class Skyline {
    private static final int COLUMNS = 256, PRECISE_COLUMNS = 512;
    private final double[] upper, lower;
    private double[] lyricLower;
    private final boolean precise;
    private double scale;
    private double offset;
    private static final byte HIGH = 1, LOW = 2;
    private byte[] ledgers;

    void note(double left, double right, double y, double top, double bottom) {
        byte side;
        if (y <= top - 3 + 1e-6) side = HIGH;
        else if (y >= bottom + 3 - 1e-6) side = LOW;
        else return;
        if (ledgers == null) ledgers = new byte[upper.length];
        int last = lastColumn(right);
        for (int i = firstColumn(left); i <= last; i++) ledgers[i] |= side;
    }

    // A third-ledger note can sit halfway between the staves. Keep its
    // wider clearance local so it cannot enlarge a distant text gap.
    double staffShift(Skyline next, double tighten, double normal) {
        double wide = 2 - tighten;
        if (normal >= wide || ledgers == null && next.ledgers == null) return normal - separation(next);
        double shift = Double.NEGATIVE_INFINITY;
        int columns = Math.max(upper.length, next.upper.length);
        // The two supported resolutions differ by exactly one binary shift.
        int shiftA = upper.length == columns ? 0 : 1, shiftB = next.upper.length == columns ? 0 : 1;
        for (int i = 0; i < columns; i++) {
            int a = i >> shiftA, b = i >> shiftB;
            boolean ledger = ledgers != null && (ledgers[a] & LOW) != 0
                    || next.ledgers != null && (next.ledgers[b] & HIGH) != 0;
            shift = Math.max(shift, (ledger ? wide : normal) - (next.upper[b] - lower[a]));
        }
        return shift + offset - next.offset;
    }

    Skyline(double width, double top, double bottom) {
        this(width, top, bottom, .75);
    }

    Skyline(double width, double top, double bottom, double padding) {
        this(width, top, bottom, padding, false);
    }

    Skyline(double width, double top, double bottom, double padding, boolean precise) {
        this.precise = precise;
        int columns = precise ? PRECISE_COLUMNS : COLUMNS;
        upper = new double[columns];
        lower = new double[columns];
        scale = columns / width;
        Arrays.fill(upper, top - padding);
        Arrays.fill(lower, bottom + padding);
    }

    private int firstColumn(double left) { return firstColumn(left, .45); }
    private int lastColumn(double right) { return lastColumn(right, .45); }
    private int firstColumn(double left, double padding) { return Math.max(0, (int) ((left - padding) * scale)); }
    private int lastColumn(double right, double padding) { return Math.min(upper.length - 1, (int) ((right + padding) * scale)); }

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

    // Below-staff lyrics retain the authored minimum distance from the next system.
    void includeLyric(double left, double right, double top, double bottom, double gap) {
        include(left, right, top, bottom);
        if (gap == 0) return;
        if (lyricLower == null) {
            lyricLower = new double[lower.length];
            Arrays.fill(lyricLower, Double.NEGATIVE_INFINITY);
        }
        int last = lastColumn(right);
        for (int i = firstColumn(left); i <= last; i++) lyricLower[i] = Math.max(lyricLower[i], bottom + gap);
    }

    double lyricSeparation(Skyline next) {
        if (lyricLower == null) return Double.POSITIVE_INFINITY;
        int columns = Math.max(upper.length, next.upper.length);
        int shiftA = upper.length == columns ? 0 : 1, shiftB = next.upper.length == columns ? 0 : 1;
        double distance = Double.POSITIVE_INFINITY;
        for (int i = 0; i < columns; i++) distance = Math.min(distance, next.upper[i >> shiftB] - lyricLower[i >> shiftA]);
        return distance + next.offset - offset;
    }

    void include(Expressions.Range range) {
        if (precise && !range.preciseParts().isEmpty()) {
            for (var part : range.preciseParts()) include(part);
            return;
        }
        double padding = precise ? range.precisePadding() : .45;
        if (range.slope() == 0 && padding == .45) {
            include(range.left(), range.right(), range.top(), range.bottom());
            return;
        }
        int last = lastColumn(range.right(), padding);
        for (int i = firstColumn(range.left(), padding); i <= last; i++) {
            double start = Math.max(range.left(), i / scale - Math.max(0, padding));
            double end = Math.min(range.right(), (i + 1) / scale + Math.max(0, padding));
            upper[i] = Math.min(upper[i], range.localTop(start, end));
            lower[i] = Math.max(lower[i], range.localBottom(start, end));
        }
    }

    void scale(double factor) {
        for (int i = 0; i < upper.length; i++) {
            upper[i] *= factor;
            lower[i] *= factor;
            if (lyricLower != null) lyricLower[i] *= factor;
        }
        offset *= factor;
        scale /= factor;
    }

    void merge(Skyline other) {
        for (int i = 0; i < upper.length; i++) {
            upper[i] = Math.min(upper[i], other.upper[i]);
            lower[i] = Math.max(lower[i], other.lower[i]);
        }
        if (other.lyricLower != null) {
            if (lyricLower == null) lyricLower = other.lyricLower.clone();
            else for (int i = 0; i < lower.length; i++) lyricLower[i] = Math.max(lyricLower[i], other.lyricLower[i]);
        }
        if (other.ledgers != null) {
            if (ledgers == null) ledgers = other.ledgers.clone();
            else for (int i = 0; i < upper.length; i++) ledgers[i] |= other.ledgers[i];
        }
    }

    void move(double dy) { offset += dy; }

    double separation(Skyline next) {
        double distance = Double.POSITIVE_INFINITY;
        if (upper.length == next.upper.length) {
            for (int i = 0; i < upper.length; i++) distance = Math.min(distance, next.upper[i] - lower[i]);
        } else {
            // Adjacent pages may have been packed with different staff resolutions.
            int columns = Math.max(upper.length, next.upper.length);
            int shiftA = upper.length == columns ? 0 : 1, shiftB = next.upper.length == columns ? 0 : 1;
            for (int i = 0; i < columns; i++)
                distance = Math.min(distance, next.upper[i >> shiftB] - lower[i >> shiftA]);
        }
        return distance + next.offset - offset;
    }
}
