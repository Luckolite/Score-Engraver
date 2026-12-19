package org.scoreengraver;

final class Durations {
    private Durations() {}

    static int value(String type) {
        return switch (type) {
            case "whole", "", "measure" -> 1;
            case "half" -> 2;
            case "quarter" -> 4;
            case "eighth" -> 8;
            case "16th" -> 16;
            case "32nd" -> 32;
            case "64th" -> 64;
            case "128th" -> 128;
            default -> throw new IllegalArgumentException("Unsupported note type");
        };
    }
}
