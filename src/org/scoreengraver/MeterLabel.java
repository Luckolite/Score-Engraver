package org.scoreengraver;

/** Printed overrides for a time signature. An empty lower row centers the upper row. */
public record MeterLabel(String upper, String lower) {
    public MeterLabel {
        if (!valid(upper) || !lower.isEmpty() && !valid(lower))
            throw new IllegalArgumentException("Unsupported meter label");
    }

    // Reject an entire unrecognized expression instead of silently dropping characters.
    private static boolean valid(String row) {
        int depth = 0;
        boolean operand = false;
        for (int i = 0; i < row.length(); i++) {
            char c = row.charAt(i);
            switch (c) {
                case '(' -> {
                    if (operand) return false;
                    depth++;
                }
                case ')' -> {
                    if (!operand || --depth < 0) return false;
                }
                case '+', '×' -> {
                    if (!operand) return false;
                    operand = false;
                }
                default -> {
                    if (glyph(c) == 0) return false;
                    operand = true;
                }
            }
        }
        return operand && depth == 0;
    }

    static int glyph(char c) {
        return switch (c) {
            case '+' -> 0xe08d;
            case '×' -> 0xe091;
            case '(' -> 0xe092;
            case ')' -> 0xe093;
            case '¼' -> 0xe097;
            case '½' -> 0xe098;
            case '¾' -> 0xe099;
            case '⅓' -> 0xe09a;
            case '⅔' -> 0xe09b;
            case 'C' -> 0xe08a;
            case '¢' -> 0xe08b;
            default -> c >= '0' && c <= '9' ? 0xe080 + c - '0' : 0;
        };
    }
}
