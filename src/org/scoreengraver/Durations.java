package org.scoreengraver;

import org.scoreengraver.Score.Time;

final class Durations {
    record Written(int value, int dots, HeadType headType) {}

    static Time length(int value, int dots) {
        return new Time(4 * ((2L << dots) - 1), (long) value << dots);
    }

    private static final java.util.Map<Time, Written> WRITTEN = new java.util.HashMap<>();
    static {
        for (int value = 1; value <= 1024; value *= 2)
            for (int dots = 0; dots <= 4; dots++)
                WRITTEN.put(length(value, dots), new Written(value, dots, HeadType.AUTO));
        for (var type : new HeadType[]{HeadType.BREVE, HeadType.LONGA, HeadType.MAXIMA})
            for (int dots = 0; dots <= 4; dots++)
                WRITTEN.put(length(1, dots).scaled(type.wholeNotes(), 1), new Written(1, dots, type));
    }

    static Written infer(Time duration) { return WRITTEN.get(duration); }

    private Durations() {}

    static int value(String type) {
        return switch (type) {
            // Keep a positive denominator. Longer written values use a whole-note multiplier.
            case "whole", "breve", "long", "longa", "maxima", "", "measure" -> 1;
            case "half" -> 2;
            case "quarter" -> 4;
            case "eighth" -> 8;
            case "16th" -> 16;
            case "32nd" -> 32;
            case "64th" -> 64;
            case "128th" -> 128;
            case "256th" -> 256;
            case "512th" -> 512;
            case "1024th" -> 1024;
            default -> throw new IllegalArgumentException("Unsupported note type");
        };
    }
}
