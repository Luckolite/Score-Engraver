package org.scoreengraver;

final class TextMetrics {
    private TextMetrics() {}

    static double points(String value, double fallback) {
        if (value.isBlank()) return fallback;
        try {
            double size = Double.parseDouble(value);
            if (size > 0 && size < 100) return size;
        } catch (NumberFormatException ignored) {
            // Named MusicXML sizes use the default.
        }
        return fallback;
    }

    // Conservative serif advances keep the layout independent of desktop font APIs.
    static double ems(String text) {
        return text.codePoints().mapToDouble(c -> {
            if ("ilj.,:;!'| ".indexOf(c) >= 0) return .34;
            if ("MWmw@%".indexOf(c) >= 0 || c >= 0x2e80) return 1;
            return Character.isUpperCase(c) ? .8 : .57;
        }).sum();
    }
}
