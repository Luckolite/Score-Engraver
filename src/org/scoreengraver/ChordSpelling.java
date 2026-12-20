package org.scoreengraver;

import java.util.Locale;
import org.w3c.dom.Element;

/** Native chord names and inversions. Relative numbers use the original tonal pitch classes. */
enum ChordSpelling {
    STANDARD, GERMAN, GERMAN_PURE, SOLFEGGIO, FRENCH;

    private static final String[] SYLLABLES = {"Do", "Re", "Mi", "Fa", "Sol", "La", "Si"};

    static ChordSpelling read(Element style) {
        String spelling = Xml.text(style, "chordSymbolSpelling");
        if (!spelling.isEmpty()) return switch (spelling) {
            case "german" -> GERMAN;
            case "germanPure" -> GERMAN_PURE;
            case "solfeggio" -> SOLFEGGIO;
            case "french" -> FRENCH;
            default -> STANDARD;
        };
        // Older scores stored mutually exclusive style flags before the
        // dedicated chord spelling setting was introduced.
        if (enabled(style, "useFullGermanNoteNames")) return GERMAN_PURE;
        if (enabled(style, "useGermanNoteNames")) return GERMAN;
        if (enabled(style, "useSolfeggioNoteNames")) return SOLFEGGIO;
        if (enabled(style, "useFrenchNoteNames")) return FRENCH;
        return STANDARD;
    }

    private static boolean enabled(Element style, String name) {
        String value = Xml.text(style, name);
        return value.equals("1") || value.equalsIgnoreCase("true");
    }

    String pitch(int degree, int alter, String suffix, int letterCase) {
        String base;
        if (this == FRENCH || this == SOLFEGGIO) {
            base = this == FRENCH && degree == 1 ? "Ré" : SYLLABLES[degree];
        } else {
            boolean german = this == GERMAN || this == GERMAN_PURE;
            char note = german && degree == 6 && alter != -1 ? 'H' : "CDEFGAB".charAt(degree);
            // Keep double alterations explicit, as doubled letters alone are ambiguous.
            if (this == GERMAN_PURE) {
                if (alter == 1) suffix = "is";
                if (alter == -1) suffix = switch (note) {
                    case 'B' -> "";
                    case 'E', 'A' -> "s";
                    default -> "es";
                };
            }
            return (letterCase == 1 ? Character.toLowerCase(note) : note) + suffix;
        }
        return switch (letterCase) {
            case 1 -> base.toLowerCase(Locale.ROOT);
            case 2 -> base.toUpperCase(Locale.ROOT);
            default -> base;
        } + suffix;
    }
}
