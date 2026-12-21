package org.scoreengraver;

final class TextMetrics {
    private TextMetrics() {}

    static final double NATIVE_REFERENCE_SPACE_MM = 1.75;

    static double nativePhysicalScale(double spaceMm, double staffScale) {
        return NATIVE_REFERENCE_SPACE_MM / (spaceMm * staffScale);
    }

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

    static double staffSize(String points, double fallback) {
        if (!points.isBlank()) {
            try {
                double value = Double.parseDouble(points);
                if (value > 0 && Double.isFinite(value)) return Math.min(8, value / 5);
            } catch (NumberFormatException ignored) {
                // Relative font names inherit the default staff text size.
            }
        }
        return fallback;
    }

    static Score.TextStyle musicXmlStyle(org.w3c.dom.Element item, double fallback) {
        return new Score.TextStyle("bold".equals(item.getAttribute("font-weight")),
                "italic".equals(item.getAttribute("font-style")), staffSize(item.getAttribute("font-size"), fallback)).withFamilies(TextFonts.parse(item.getAttribute("font-family")))
                .withDecoration(TextDecoration.musicXml(item)).withColor(NoteColors.color(item, NoteColors.BLACK));
    }

    // Syllables are separated by an explicit gap. Avoid adding the more
    // generous bearings used for isolated labels on every narrow letter.
    static double lyricEms(String text) {
        return text.codePoints().mapToDouble(c -> {
            if ("ijl.,:;!'| ".indexOf(c) >= 0) return .29;
            if ("frt".indexOf(c) >= 0) return .36;
            if ("acesz".indexOf(c) >= 0) return .46;
            if ("bdghknopquvxy".indexOf(c) >= 0) return .52;
            if (c == 'm') return .82;
            if (c == 'w') return .75;
            return advance(c);
        }).sum();
    }

    /** Optical prefix and suffix widths of native lyric punctuation and verse numbers. */
    static double lyricBoundaryEms(String text) {
        return text.codePoints().mapToDouble(c -> {
            if (c == '1') return .47;
            if (Character.isDigit(c)) return .57;
            if (Character.isWhitespace(c)) return .27;
            if (".,:;".indexOf(c) >= 0) return .27;
            if ("()[]{}".indexOf(c) >= 0) return .36;
            if ("-–".indexOf(c) >= 0) return .34;
            if ("!'’".indexOf(c) >= 0) return .21;
            return lyricEms(new String(Character.toChars(c)));
        }).sum();
    }

    // Conservative serif advances keep the layout independent of desktop font APIs.
    static double ems(String text) {
        return text.codePoints().mapToDouble(TextMetrics::advance).sum();
    }

    // Instrument names and staff words use ordinary proportional serif lettering,
    // with narrower side bearings than isolated notation labels.
    static double instrumentEms(String text) {
        return text.codePoints().mapToDouble(c -> switch (c) {
            case '.', ',', ':', ';', ' ', '!', '|', '\'' -> .28;
            case 'i', 'j', 'l' -> .32;
            case 'f', 't' -> .39;
            case 'r' -> .44;
            case 'c', 'e', 'o', 's' -> .50;
            case 'a' -> .55;
            case 'b', 'd', 'g', 'h', 'n', 'p', 'q', 'u' -> .60;
            case 'k', 'v', 'x', 'y', 'z' -> .54;
            case 'm' -> .94;
            case 'w' -> .85;
            case 'M', 'W' -> .95;
            case 'I' -> .37;
            case 'J' -> .50;
            case 'F', 'L', 'P', 'S', 'T' -> .66;
            case 'A', 'V', 'X', 'Y' -> .72;
            case 'B', 'C', 'D', 'E', 'G', 'H', 'K', 'N', 'O', 'Q', 'R', 'U', 'Z' -> .75;
            default -> advance(c);
        }).sum();
    }

    /** Approximate proportional-serif ink around the baseline, in ems. */
    static double inkAscent(String text) {
        return text.codePoints().anyMatch(c -> Character.isUpperCase(c) || Character.isDigit(c)
                || "bdfhklt".indexOf(c) >= 0) ? .75 : .5;
    }

    static double inkDescent(String text) {
        return text.codePoints().anyMatch(c -> "gjpqy".indexOf(c) >= 0) ? .2 : 0;
    }

    record InkBounds(double rise, double drop) {}

    static InkBounds inkBounds(StyledText text, double fallback) {
        return inkBounds(text, fallback, false, 1);
    }

    static InkBounds instrumentChangeBounds(StyledText text, Score.TextStyle style) {
        // The default native italic face has taller ascenders than its upright counterpart.
        return inkBounds(text, style.size(), style.italic(), 1.26);
    }

    private static InkBounds inkBounds(StyledText text, double fallback, boolean italic, double italicRise) {
        if (text.hasNativeMusic()) {
            if (text.value().isEmpty()) return new InkBounds(0, 0);
            double rise = 0, drop = 0;
            var runs = text.runs().isEmpty()
                    ? java.util.List.of(new StyledText.Run(text.value(), new Score.TextStyle(false, italic, fallback))) : text.runs();
            for (var run : runs) {
                String value = run.text();
                int start = 0;
                for (int i = 0; i <= value.length(); i++) {
                    var glyph = i == value.length() ? null : text.inline(value.charAt(i), run.style());
                    if (glyph == null && i < value.length()) continue;
                    if (i > start) {
                        String normal = value.substring(start, i);
                        if (!normal.isBlank()) {
                            rise = Math.max(rise, inkAscent(normal) * run.style().printedSize() * (run.style().italic() ? italicRise : 1) - run.style().baselineShift());
                            drop = Math.max(drop, inkDescent(normal) * run.style().printedSize() + run.style().baselineShift());
                        }
                    }
                    if (glyph != null) {
                        rise = Math.max(rise, glyph.rise() - run.style().baselineShift());
                        drop = Math.max(drop, glyph.drop() + run.style().baselineShift());
                    }
                    start = i + 1;
                }
            }
            return new InkBounds(rise, drop);
        }
        if (text.runs().isEmpty())
            return new InkBounds(inkAscent(text.value()) * fallback * (italic ? italicRise : 1),
                    inkDescent(text.value()) * fallback);
        double rise = 0, drop = 0;
        for (var run : text.runs()) {
            double factor = run.style().italic() ? italicRise : 1;
            rise = Math.max(rise, inkAscent(run.text()) * run.style().printedSize() * factor - run.style().baselineShift());
            drop = Math.max(drop, inkDescent(run.text()) * run.style().printedSize() + run.style().baselineShift());
        }
        return new InkBounds(rise, drop);
    }

    private static double advance(int c) {
        if ("ilj.,:;!'| ".indexOf(c) >= 0) return .34;
        if ("MWmw@%".indexOf(c) >= 0 || c >= 0x2e80) return 1;
        return Character.isUpperCase(c) ? .8 : .57;
    }
}
