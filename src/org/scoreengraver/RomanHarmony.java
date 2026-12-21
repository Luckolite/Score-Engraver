package org.scoreengraver;

import java.util.regex.Pattern;

/** Recognize an explicit Roman spelling without reinterpreting Nashville numbers. */
final class RomanHarmony {
    private RomanHarmony() {}

    private static final String NUMERAL_BODY = "(?:I{1,3}|IV|VI{0,2}|i{1,3}|iv|vi{0,2}|Cad\\.?)";
    private static final String ROOT = "(?:[♭♯]{0,2}|" + HarmonyLayout.MICRO_SIGN + ")" + NUMERAL_BODY
            + "(?:[♭♯]{0,2}|" + HarmonyLayout.MICRO_SIGN + ")";
    private static final Pattern NUMERAL = Pattern.compile(ROOT);
    // Keep authored 6/5 figures together while splitting secondary
    // dominants. Only compact inversions occupy a stacked column.
    static final Pattern SECONDARY = Pattern.compile("/(?![2-5](?:/|$))");
    private static final String HEAD = "([A-Ga-g][♭♯]?: )?(" + ROOT + ")";
    private static final String FIGURES = "(?:(64|65|43|42)|(6/[45]|4/[23]|6|7|9|11|13))?";
    static final Pattern FIGURED = Pattern.compile(HEAD + "(maj|min|mM|[M+°øm△Δ-]?)" + FIGURES);
    static final Pattern NATIVE_FIGURED = Pattern.compile(HEAD + "(maj|min|mM|aug|dim|[b#]{1,2}|[M+°øm△Δ0h-]?)" + FIGURES);

    private static final Pattern NATIVE_ACCIDENTAL = Pattern.compile("^((?:[A-Ga-g][♭♯]?: )?)([b#]{1,2})(?=" + NUMERAL_BODY + ")");
    private static final Pattern NATIVE_DIMINISHED = Pattern.compile("^((?:[A-Ga-g][♭♯]?: )?" + ROOT + ")o(?=(?:[0-9]|$))");

    static boolean root(String pitch) { return NUMERAL.matcher(pitch).matches(); }

    /** Campania's ASCII accidental and diminished aliases have the same printed forms. */
    static String nativeSpelling(String value) {
        String[] functions = SECONDARY.split(value, -1);
        for (int i = 0; i < functions.length; i++) {
            String normalized = functions[i];
            var accidental = NATIVE_ACCIDENTAL.matcher(normalized);
            if (accidental.find()) normalized = accidental.group(1) + accidental.group(2).replace('b', '♭').replace('#', '♯')
                    + normalized.substring(accidental.end());
            var diminished = NATIVE_DIMINISHED.matcher(normalized);
            if (diminished.find()) normalized = diminished.group(1) + "°" + normalized.substring(diminished.end());
            if (NATIVE_FIGURED.matcher(normalized).matches()) functions[i] = normalized;
        }
        return String.join("/", functions);
    }

    static String suffix(String root, String kind, int inversion, boolean customFigure, String fallback) {
        String minor = root.contains("i") || root.contains("v") ? "" : "m";
        String symbol = switch (kind) {
            case "major", "dominant" -> "";
            case "minor", "minor-seventh" -> minor;
            case "major-seventh" -> "M";
            case "major-minor" -> minor + "M";
            case "diminished", "diminished-seventh" -> "°";
            case "half-diminished" -> "ø";
            case "augmented", "augmented-seventh" -> "+";
            default -> null;
        };
        String figure = figure(kind, inversion, customFigure);
        return symbol == null || figure == null ? fallback : symbol + figure;
    }

    static String figure(String kind, int inversion, boolean customFigure) {
        boolean seventh = switch (kind) {
            case "major-seventh", "minor-seventh", "diminished-seventh", "augmented-seventh",
                    "half-diminished", "dominant", "major-minor" -> true;
            default -> false;
        };
        boolean triad = switch (kind) {
            case "major", "minor", "diminished", "augmented" -> true;
            default -> false;
        };
        if (!seventh && !triad) return null;
        if (customFigure) return "";
        return switch (inversion) {
            case 0 -> seventh ? "7" : "";
            case 1 -> seventh ? "65" : "6";
            case 2 -> seventh ? "43" : "64";
            case 3 -> seventh ? "42" : null;
            default -> null;
        };
    }
}
