package org.scoreengraver;

/** Conservative measured ink profiles of heads whose strokes extend outside their ordinary advance.
 * Each of the eight horizontal bands records the farthest ink in staff spaces.
 * The profile is relative to the centre of the written head, not its bounding box origin. */
final class HeadContour {
    private HeadContour() {}
    static final int BANDS = 8;

    record Profile(double[] up, double[] down) {
        double reach(int side, int band) {
            return Math.max(0, ink(side, band));
        }

        double ink(int side, int band) {
            return (side < 0 ? up : down)[band];
        }

        double reach(int side, double from, double to) {
            int first = Math.max(0, Math.min(BANDS - 1, (int) Math.floor((from + 1) * BANDS / 2)));
            int last = Math.max(0, Math.min(BANDS - 1, (int) Math.floor((to + 1) * BANDS / 2)));
            double depth = 0;
            for (int i = first; i <= last; i++) depth = Math.max(depth, reach(side, i));
            return depth;
        }
    }

    private static final Profile ROUND_SLASH_LARGE_BLACK = new Profile(
            new double[]{-1.52, -1.01, .86, 1, 1, 1.05, 1.57, 1.96},
            new double[]{1.96, 1.78, 1.27, 1, 1, .86, -.79, -1.31});
    private static final Profile ROUND_SLASH_LARGE_WHITE = new Profile(
            new double[]{-1.33, .20, .87, 1, 1, 1.13, 1.62, 1.96},
            new double[]{1.96, 1.59, 1.11, 1, 1, .88, .19, -1.36});
    private static final Profile ROUND_SLASH = new Profile(
            new double[]{-1.25, -.79, .20, .50, .59, 1.05, 1.51, 1.85},
            new double[]{1.85, 1.51, 1.05, .59, .50, .21, -.79, -1.25});
    private static final Profile VERTICAL_SLASH = new Profile(
            new double[]{-.44, -.24, -.03, .18, .39, .60, .80, 1},
            new double[]{1, .80, .59, .38, .17, -.04, -.24, -.45});
    private static final Profile VERTICAL_SLASH_MUTED = new Profile(
            new double[]{1.04, .91, .64, .37, .40, .62, .85, 1},
            new double[]{1, .84, .62, .39, .39, .66, .93, 1.05});
    private static final Profile HORIZONTAL_SLASH_MUTED = new Profile(
            new double[]{-.69, 1.04, .83, .47, .54, .85, 1, 1},
            new double[]{1, 1, .86, .55, .47, .84, 1.04, -.68});
    private static final Profile WHITE_SLASH_MUTED = new Profile(
            new double[]{-.54, -.09, 1.04, .82, 1, 1, 1, 1},
            new double[]{1, 1, 1, 1, .82, 1.04, .97, -.54});
    private static final Profile LARGE_SQUARE = symmetric(1, 1, 1, 1, 1, 1, 1, 1);
    private static final Profile LARGE_CIRCLED_BLACK = new Profile(
            new double[]{.55, .72, .81, .83, .83, .80, .72, .54},
            new double[]{.56, .73, .81, .83, .83, .81, .73, .56});
    private static final Profile LARGE_CIRCLED_HALF = symmetric(.53, .70, .79, .82, .82, .79, .71, .54);
    private static final Profile LARGE_CIRCLED_WHOLE = new Profile(
            new double[]{.62, .77, .83, .85, .85, .83, .76, .61},
            new double[]{.61, .74, .80, .82, .82, .80, .74, .61});
    private static final Profile LARGE_CIRCLED_BREVE = new Profile(
            new double[]{.63, .78, .85, .86, .86, .85, .78, .63},
            new double[]{.61, .76, .82, .83, .83, .82, .76, .62});
    private static final Profile LARGE_CIRCLED_X = symmetric(.61, .79, .88, .91, .91, .88, .79, .61);
    private static final Profile SLASH_DIAMOND = symmetric(.25, .50, .75, 1, 1, .75, .50, .25);
    private static final Profile LARGE_ROUND_DOT = new Profile(
            new double[]{.66, .87, .97, 1, 1, .97, .87, .67},
            new double[]{.67, .88, .98, 1, 1, .98, .88, .68});
    private static final Profile ROUND_DOUBLE_SLASH = new Profile(
            new double[]{.05, .35, .47, .72, .75, .61, .66, .69},
            new double[]{.68, .64, .61, .75, .71, .47, .35, .04});

    /** Required centre separation when a head with exceptional ink is moved to the right of another voice. */
    static double separation(int movingCode, double movingScale, int fixedCode, double fixedScale, double deltaY) {
        return separation(movingCode, movingScale, movingScale, fixedCode, fixedScale, fixedScale, deltaY);
    }

    static double separation(int movingCode, double movingScale, double movingVertical, int fixedCode,
                             double fixedScale, double fixedVertical, double deltaY) {
        Profile moving = glyph(movingCode), fixed = glyph(fixedCode);
        if (moving == null && fixed == null) return 0;
        double movingRadius = Notehead.protrusionRadius(movingCode) * movingScale;
        double fixedRadius = Notehead.protrusionRadius(fixedCode) * fixedScale;
        int movingBands = moving == null ? 1 : BANDS, fixedBands = fixed == null ? 1 : BANDS;
        double movingStep = 2 * movingRadius / movingBands, fixedStep = 2 * fixedRadius / fixedBands;
        double separation = 0;
        for (int i = 0; i < movingBands; i++) {
            double upper = deltaY - depth(moving, movingCode, -1, i) * movingVertical;
            double lower = deltaY + depth(moving, movingCode, 1, i) * movingVertical;
            for (int j = 0; j < fixedBands; j++) {
                double fixedTop = -depth(fixed, fixedCode, -1, j) * fixedVertical;
                double fixedBottom = depth(fixed, fixedCode, 1, j) * fixedVertical;
                if (upper >= fixedBottom + .05 || lower <= fixedTop - .05) continue;
                double movingLeft = -movingRadius + i * movingStep;
                double fixedRight = -fixedRadius + (j + 1) * fixedStep;
                separation = Math.max(separation, fixedRight - movingLeft + .1);
            }
        }
        return separation;
    }

    private static double depth(Profile profile, int code, int side, int band) {
        return profile == null ? Notehead.verticalReach(code, side) : profile.reach(side, band);
    }

    private static final Profile STANDARD_BLACK = new Profile(
            new double[]{.21, .35, .43, .48, .50, .50, .50, .45},
            new double[]{.44, .50, .50, .50, .47, .42, .33, .19});
    private static final Profile STANDARD_HALF = new Profile(
            new double[]{.23, .37, .45, .49, .50, .50, .50, .44},
            new double[]{.44, .50, .50, .50, .49, .44, .36, .23});

    /** Approximate the overlap of two heads outside their common shaft. */
    static double chordOverlap(int firstCode, double firstScale, double firstVertical, double firstX, double firstY,
                               int secondCode, double secondScale, double secondVertical, double secondX, double secondY,
                               double shaft) {
        Profile first = glyph(firstCode), second = glyph(secondCode);
        if (first == null && second == null) return 0;
        if (first == null) first = standard(firstCode);
        if (second == null) second = standard(secondCode);
        int firstBands = first == null ? 1 : BANDS, secondBands = second == null ? 1 : BANDS;
        double firstRadius = Notehead.protrusionRadius(firstCode) * firstScale;
        double secondRadius = Notehead.protrusionRadius(secondCode) * secondScale;
        double firstStep = 2 * firstRadius / firstBands, secondStep = 2 * secondRadius / secondBands;
        double area = 0;
        for (int i = 0; i < firstBands; i++) {
            double a = firstX - firstRadius + i * firstStep;
            double top = firstY - ink(first, firstCode, -1, i) * firstVertical;
            double bottom = firstY + ink(first, firstCode, 1, i) * firstVertical;
            for (int j = 0; j < secondBands; j++) {
                double b = secondX - secondRadius + j * secondStep;
                double overlapLeft = Math.max(a, b);
                double overlapRight = Math.min(a + firstStep, b + secondStep);
                if (overlapRight <= overlapLeft) continue;
                double secondTop = secondY - ink(second, secondCode, -1, j) * secondVertical;
                double secondBottom = secondY + ink(second, secondCode, 1, j) * secondVertical;
                double height = Math.min(bottom, secondBottom) - Math.max(top, secondTop);
                if (height <= 0) continue;
                double shared = Math.max(0, Math.min(overlapRight, shaft + .09) - Math.max(overlapLeft, shaft - .09));
                area += height * (overlapRight - overlapLeft - shared);
            }
        }
        return area;
    }

    private static Profile standard(int code) {
        return switch (code) {
            case 0xe0a4 -> STANDARD_BLACK;
            case 0xe0a3 -> STANDARD_HALF;
            default -> null;
        };
    }

    static Profile measured(int code) {
        Profile special = glyph(code);
        return special == null ? standard(code) : special;
    }

    private static double ink(Profile profile, int code, int side, int band) {
        return profile == null ? Notehead.verticalReach(code, side) : profile.ink(side, band);
    }

    private static Profile symmetric(double... values) { return new Profile(values, values); }

    static Profile glyph(int code) {
        return switch (code) {
            case 0xe116 -> ROUND_SLASH_LARGE_BLACK;
            case 0xe117 -> ROUND_SLASH_LARGE_WHITE;
            case 0xe118, 0xe119 -> ROUND_SLASH;
            case 0xe100 -> VERTICAL_SLASH;
            case 0xe107 -> VERTICAL_SLASH_MUTED;
            case 0xe108 -> HORIZONTAL_SLASH_MUTED;
            case 0xe109 -> WHITE_SLASH_MUTED;
            case 0xe11a, 0xe11b -> LARGE_SQUARE;
            case 0xe0e8 -> LARGE_CIRCLED_BLACK;
            case 0xe0e9 -> LARGE_CIRCLED_HALF;
            case 0xe0ea -> LARGE_CIRCLED_WHOLE;
            case 0xe0eb -> LARGE_CIRCLED_BREVE;
            case 0xe0ec -> LARGE_CIRCLED_X;
            case 0xe104 -> SLASH_DIAMOND;
            case 0xe112 -> LARGE_ROUND_DOT;
            case 0xe11c, 0xe11d -> ROUND_DOUBLE_SLASH;
            default -> null;
        };
    }
}
