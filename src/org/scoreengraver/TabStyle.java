package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.EnumSet;
import java.util.Set;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Native tablature presentation. String and fret numbers retain their musical meaning. */
public record TabStyle(double distance, boolean reversed, boolean onLines, boolean linesThrough,
                       boolean numbers, boolean showRests, boolean stemsDown,
                       boolean stemsThrough, boolean stemless, Minim minim, FretFont font, Durations durations,
                       Visibility visibility) {
    public enum Repeat { CHANGE, SYSTEM, MEASURE, ALWAYS }

    /** Native marks that have separate show/hide settings for TAB presets. */
    public enum MarkFamily {
        SLUR("slur"), FERMATA("fermata"), DYNAMIC("dynamics"), HAIRPIN("hairpin"),
        ACCENT("accent"), STACCATO("staccato"), MORDENT("mordent"), TURN("turn"), GOLPE("golpe"),
        LET_RING("letRing"), PALM_MUTE("palmMute"), HARMONIC_MARK("harmonicMark"), RASGUEADO("rasgueado"), WAH("wah");

        private final String field;
        MarkFamily(String field) { this.field = field; }
    }

    public record Visibility(Set<MarkFamily> hidden) {
        static final Visibility ALL = new Visibility(Set.of());

        public Visibility { hidden = Set.copyOf(hidden); }

        static Visibility nativeScore(Element type, Element styles) {
            // Simple presets share one style family. Custom names use the common settings.
            String preset = text(type, "name");
            String suffix = preset.matches("tab[4-8]StrSimple") ? "ShowTabSimple" : "ShowTabCommon";
            var hidden = EnumSet.noneOf(MarkFamily.class);
            for (Element style : children(styles, "Style"))
                for (MarkFamily family : MarkFamily.values()) {
                    String value = text(style, family.field + suffix);
                    if (value.equals("0") || value.equals("false")) hidden.add(family);
                    else if (value.equals("1") || value.equals("true")) hidden.remove(family);
                }
            return hidden.isEmpty() ? ALL : new Visibility(hidden);
        }

        boolean shows(MarkFamily family) { return !hidden.contains(family); }

        boolean shows(Element item) {
            if (hidden.isEmpty()) return true;
            return switch (item.getTagName()) {
                case "Fermata" -> shows(MarkFamily.FERMATA);
                case "Dynamic" -> shows(MarkFamily.DYNAMIC);
                case "Articulation", "Ornament" -> {
                    String subtype = text(item, "subtype");
                    if (subtype.startsWith("fermata")) yield shows(MarkFamily.FERMATA);
                    if (subtype.equals("guitarGolpe")) yield shows(MarkFamily.GOLPE);
                    if (subtype.equals("brassMuteOpen") || subtype.equals("brassMuteClosed")) yield shows(MarkFamily.WAH);
                    String mark = Articulations.nativeMark(subtype);
                    if (mark == null) yield true;
                    yield switch (mark) {
                        case "accent", "strong-accent", "accent-staccato", "marcato-staccato", "marcato-tenuto" ->
                                shows(MarkFamily.ACCENT);
                        case "staccato", "tenuto-staccato" -> shows(MarkFamily.STACCATO);
                        case "mordent", "inverted-mordent" -> shows(MarkFamily.MORDENT);
                        case "turn", "inverted-turn" -> shows(MarkFamily.TURN);
                        default -> true;
                    };
                }
                default -> true;
            };
        }
    }

    public TabStyle(double distance, boolean reversed, boolean onLines, boolean linesThrough,
                    boolean numbers, boolean showRests, boolean stemsDown, boolean stemsThrough,
                    boolean stemless, Minim minim, FretFont font, Durations durations) {
        this(distance, reversed, onLines, linesThrough, numbers, showRests, stemsDown, stemsThrough,
                stemless, minim, font, durations, Visibility.ALL);
    }

    /** Rhythm signs above the strings are independent of the ordinary stems. */
    public enum DurationFace { MODERN, FRENCH, ITALIAN }

    public record Durations(double size, double offset, Repeat repeat, DurationFace face) {
        public Durations(double size, double offset, Repeat repeat) {
            this(size, offset, repeat, DurationFace.MODERN);
        }
        static final Durations NONE = new Durations(0, 0, Repeat.CHANGE);

        public Durations {
            java.util.Objects.requireNonNull(repeat);
            java.util.Objects.requireNonNull(face);
            if (!Double.isFinite(size) || size < 0 || !Double.isFinite(offset))
                throw new IllegalArgumentException("Invalid tablature duration signs");
        }

        static Durations nativeScore(Element type) {
            if (number(type, "durations", 0) == 0) return NONE;
            return new Durations(decimal(type, "durationFontSize", 9), decimal(type, "durationFontY", 0),
                    switch (number(type, "symbolRepeat", 0)) {
                        case 1 -> Repeat.SYSTEM;
                        case 2 -> Repeat.MEASURE;
                        case 3 -> Repeat.ALWAYS;
                        default -> Repeat.CHANGE;
                    }, switch (text(type, "durationFontName")) {
                        case "MuseScore Tab French" -> DurationFace.FRENCH;
                        case "MuseScore Tab Italian" -> DurationFace.ITALIAN;
                        default -> DurationFace.MODERN;
                    });
        }
    }

    public TabStyle(double distance, boolean reversed, boolean onLines, boolean linesThrough,
                    boolean numbers, boolean showRests, boolean stemsDown,
                    boolean stemsThrough, boolean stemless, Minim minim, FretFont font) {
        this(distance, reversed, onLines, linesThrough, numbers, showRests, stemsDown, stemsThrough, stemless,
                minim, font, Durations.NONE);
    }

    public record FretFont(double size, double offset, boolean bold, boolean italic, double padding, List<String> families) {
        public FretFont(double size, double offset, boolean bold, boolean italic, double padding) {
            this(size, offset, bold, italic, padding, List.of());
        }
        public FretFont(double size, double offset, boolean bold, boolean italic) {
            this(size, offset, bold, italic, .1);
        }

        static final FretFont STANDARD = new FretFont(1.48, 0, false, false);

        public FretFont {
            families = List.copyOf(families);
            if (!Double.isFinite(size) || size <= 0 || !Double.isFinite(offset) || !Double.isFinite(padding) || padding < 0)
                throw new IllegalArgumentException("Invalid fret font");
        }

        static FretFont nativeScore(Element type, Element styles) {
            double points = 9;
            int flags = 0;
            List<String> families = List.of();
            // A text style resets earlier local values. Later staff overrides still apply.
            for (Element tag : children(type, null)) {
                switch (tag.getTagName()) {
                    case "fretTextStyle" -> {
                        points = 9;
                        flags = 0;
                        families = List.of();
                        for (Element style : children(styles, "Style")) {
                            points = decimal(style, "tabFretNumberFontSize", points);
                            flags = number(style, "tabFretNumberFontStyle", flags);
                            families = families(text(style, "tabFretNumberFontFace"));
                        }
                    }
                    case "fretFontSize" -> points = Double.parseDouble(tag.getTextContent().strip());
                }
            }
            double padding = .1;
            for (Element style : children(styles, "Style")) padding = decimal(style, "tabFretPadding", padding);
            // Nine native points give 1.8 spaces per em at standard staff size.
            return new FretFont(points / 5, decimal(type, "fretFontY", 0), (flags & 1) != 0, (flags & 2) != 0, padding, families);
        }

        private static List<String> families(String value) {
            var names = TextFonts.parse(value);
            if (names.isEmpty() || names.stream().anyMatch(TextFonts::generic)) return names;
            var ordered = new ArrayList<>(names);
            ordered.add(fallback(names.get(0)));
            return List.copyOf(ordered);
        }

        private static String fallback(String name) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("mono") || lower.contains("courier")) return "monospace";
            if (lower.contains("serif") && !lower.contains("sans") || lower.contains("times")
                    || lower.equals("georgia") || lower.equals("cambria") || lower.equals("edwin")) return "serif";
            return "sans-serif";
        }

        private String metricFamily() { return families.isEmpty() ? "sans-serif" : fallback(families.get(0)); }
        boolean monospaced() { return metricFamily().equals("monospace"); }
        double baseline(boolean digits) {
            if (families.isEmpty()) return digits ? .358 : .28;
            return switch (metricFamily()) {
                case "monospace" -> digits ? .308 : .22;
                case "serif" -> digits ? .333 : .233;
                default -> digits ? .352 : .268;
            };
        }
    }

    public TabStyle(double distance, boolean reversed, boolean onLines, boolean linesThrough,
                    boolean numbers, boolean showRests, boolean stemsDown,
                    boolean stemsThrough, boolean stemless, Minim minim) {
        this(distance, reversed, onLines, linesThrough, numbers, showRests, stemsDown, stemsThrough, stemless,
                minim, FretFont.STANDARD);
    }

    public enum Minim { STANDARD, NONE, SHORT, SLASHED }

    public TabStyle(double distance, boolean reversed, boolean onLines, boolean linesThrough,
                    boolean numbers, boolean showRests, boolean stemsDown,
                    boolean stemsThrough, boolean stemless) {
        this(distance, reversed, onLines, linesThrough, numbers, showRests, stemsDown, stemsThrough, stemless,
                Minim.STANDARD);
    }

    public TabStyle(double distance, boolean reversed, boolean onLines, boolean linesThrough,
                    boolean numbers, boolean showRests) {
        this(distance, reversed, onLines, linesThrough, numbers, showRests, true, false, false);
    }

    public static final TabStyle STANDARD = new TabStyle(1.5, false, true, false, true, true);
    private static final String FRETS = "abcdefghijklmnopqrstuvwxyz";

    public TabStyle {
        java.util.Objects.requireNonNull(minim);
        java.util.Objects.requireNonNull(font);
        java.util.Objects.requireNonNull(durations);
        java.util.Objects.requireNonNull(visibility);
        if (!Double.isFinite(distance) || distance <= 0)
            throw new IllegalArgumentException("Invalid tablature line distance");
    }

    static TabStyle nativeScore(Element type, Element styles) {
        return new TabStyle(decimal(type, "lineDistance", STANDARD.distance), number(type, "upsideDown", 0) != 0,
                number(type, "onLines", 1) != 0, number(type, "linesThrough", 0) != 0,
                number(type, "useNumbers", 1) != 0, number(type, "showRests", 0) != 0,
                number(type, "stemsDown", 1) != 0, number(type, "stemsThrough", 1) != 0,
                number(type, "stemless", 0) != 0, switch (number(type, "minimStyle", 0)) {
                    case 1 -> Minim.SHORT;
                    case 2 -> Minim.SLASHED;
                    default -> Minim.NONE;
                }, FretFont.nativeScore(type, styles), Durations.nativeScore(type), Visibility.nativeScore(type, styles));
    }

    // Native stemsDown controls detached stems. Through-stems follow
    // the individual chord direction and otherwise point downward.
    int direction() { return stemsDown || stemsThrough && minim != Minim.STANDARD ? -1 : 1; }

    int direction(int explicit) {
        return stemsThrough && explicit != 0 ? explicit : direction();
    }

    double stemStart(double top, double bottom, double high, double low, int sign) {
        return stemStart(top, bottom, high, low, sign, stemsThrough);
    }

    double stemStart(double top, double bottom, double high, double low, int sign, boolean through) {
        double edge = sign < 0 ? bottom : top;
        if (!through) {
            if (!onLines && sign > 0) edge -= distance / 2;
            return edge - sign;
        }
        // A through-stem starts clear of the outermost fret label.
        return (sign < 0 ? low : high) - sign * .7 * distance;
    }

    double reach(double base, int sign, double edge) {
        return reach(base, sign, edge, stemsThrough);
    }

    double reach(double base, int sign, double edge, boolean through) {
        if (!through) return 3;
        // The tip follows the string row even when letters sit above the rule.
        double row = base + sign * .7 * distance + (onLines ? 0 : distance / 2);
        double inward = sign * (row - edge);
        double length = 4.25 + Math.min(1, Math.max(0, (inward - 2.5) / 2));
        return Math.max(1.5, length + sign * (base - row));
    }

    double position(int string, int lines) {
        int row = reversed ? lines - string : string - 1;
        return (onLines ? row : row - .5) * distance;
    }

    String label(int fret) {
        return !numbers && fret >= 0 && fret < FRETS.length()
                ? Character.toString(FRETS.charAt(fret)) : Integer.toString(fret);
    }
}
