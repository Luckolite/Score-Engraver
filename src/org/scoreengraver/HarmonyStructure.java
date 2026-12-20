package org.scoreengraver;

import java.util.List;
import java.util.Objects;

/** Authored arrangement of chord and bass ranges over an unchanged harmonic label. */
public record HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles, Typography typography,
                               Baselines baselines, boolean musicalParentheses, String capo, double minimumSpacing) {
    static final double DEFAULT_CHORD_SPACING = .5;

    public HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles, Typography typography,
                            Baselines baselines, boolean musicalParentheses, String capo) {
        this(arrangement, groups, styles, typography, baselines, musicalParentheses, capo, DEFAULT_CHORD_SPACING);
    }

    public HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles, Typography typography,
                            Baselines baselines, boolean musicalParentheses) {
        this(arrangement, groups, styles, typography, baselines, musicalParentheses, "");
    }
    public HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles, Typography typography,
                            Baselines baselines) {
        this(arrangement, groups, styles, typography, baselines, false);
    }
    public HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles, Typography typography) {
        this(arrangement, groups, styles, typography, Baselines.DEFAULT);
    }
    public HarmonyStructure(Arrangement arrangement, List<Group> groups) { this(arrangement, groups, List.of()); }
    public HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles) {
        this(arrangement, groups, styles, Typography.STANDARD);
    }

    public enum Typography { STANDARD, NATIVE_STANDARD, JAZZ }
    public enum Baselines { DEFAULT, ALIGNED, INDEPENDENT }

    public enum QualitySymbol {
        MAJOR("△", "csymMajorSeventh"), MINOR("-", "csymMinor"), AUGMENTED("+", "csymAugmented"),
        DIMINISHED("°", "csymDiminished"), HALF_DIMINISHED("ø", "csymHalfDiminished");

        final String text, smufl;
        QualitySymbol(String text, String smufl) { this.text = text; this.smufl = smufl; }

        static QualitySymbol read(String type) {
            return switch (type) {
                case "major" -> MAJOR;
                case "minor", "major-minor" -> MINOR;
                case "augmented" -> AUGMENTED;
                case "diminished" -> DIMINISHED;
                case "half-diminished" -> HALF_DIMINISHED;
                default -> null;
            };
        }

        static QualitySymbol forKind(String type) {
            return read(type.equals("major-minor") || type.equals("half-diminished") ? type : type.split("-", 2)[0]);
        }
    }


    /** A source component may specify an origin relative to its note and staff top. */
    public record ComponentOrigin(int anchor, Double defaultX, Double defaultY, double shiftX, double shiftLift, boolean resolved) {
        public ComponentOrigin(int anchor, Double defaultX, Double defaultY) { this(anchor, defaultX, defaultY, 0, 0, false); }
        public ComponentOrigin {
            if (anchor < 0 || defaultX == null && defaultY == null || defaultX != null && !Double.isFinite(defaultX)
                    || defaultY != null && !Double.isFinite(defaultY) || !Double.isFinite(shiftX) || !Double.isFinite(shiftLift))
                throw new IllegalArgumentException("Invalid absolute chord component origin");
        }
        ComponentOrigin resolved(double x, double lift) { return new ComponentOrigin(anchor, defaultX, defaultY, x, lift, true); }
    }

    public record StyleRange(int start, int end, Score.TextStyle style, double x, double lift, QualitySymbol symbol, ComponentOrigin origin) {
        public StyleRange(int start, int end, Score.TextStyle style) { this(start, end, style, 0, 0); }
        public StyleRange(int start, int end, Score.TextStyle style, double x, double lift) {
            this(start, end, style, x, lift, null);
        }
        public StyleRange(int start, int end, Score.TextStyle style, double x, double lift, QualitySymbol symbol) {
            this(start, end, style, x, lift, symbol, null);
        }

        public StyleRange {
            if (start < 0 || end <= start || !Double.isFinite(x) || !Double.isFinite(lift)
                    || symbol != null && end - start != symbol.text.length())
                throw new IllegalArgumentException("Invalid harmony style range");
            Objects.requireNonNull(style);
        }
    }
    public enum Arrangement {
        DEFAULT, HORIZONTAL, VERTICAL, DIAGONAL;

        static Arrangement read(String value) {
            return switch (value) {
                case "horizontal" -> HORIZONTAL;
                case "vertical" -> VERTICAL;
                case "diagonal" -> DIAGONAL;
                default -> DEFAULT;
            };
        }
    }

    static final HarmonyStructure NONE = new HarmonyStructure(Arrangement.DEFAULT, List.of());

    public record Group(int start, int end, int separatorStart, int bassStart, Arrangement bassArrangement,
                        boolean textSeparator, Scene.Align align, LabelPlacement.Vertical vertical) {
        public Group(int start, int end, int separatorStart, int bassStart, Arrangement bassArrangement, boolean textSeparator) {
            this(start, end, separatorStart, bassStart, bassArrangement, textSeparator, null, null);
        }
        public Group {
            Objects.requireNonNull(bassArrangement);
            if (start < 0 || end <= start || (separatorStart < 0) != (bassStart < 0)
                    || separatorStart >= 0 && (separatorStart < start || bassStart < separatorStart || bassStart >= end))
                throw new IllegalArgumentException("Invalid chord and bass ranges");
        }

        boolean arrangedBass() { return bassStart >= 0 && bassArrangement != Arrangement.DEFAULT; }
    }

    public HarmonyStructure {
        Objects.requireNonNull(arrangement);
        Objects.requireNonNull(typography);
        Objects.requireNonNull(baselines);
        Objects.requireNonNull(capo);
        if (!(minimumSpacing >= 0 && Double.isFinite(minimumSpacing)))
            throw new IllegalArgumentException("Invalid chord spacing");
        if (!capo.isEmpty() && groups.isEmpty()) throw new IllegalArgumentException("Capo shape needs a printed chord");
        groups = List.copyOf(groups);
        styles = List.copyOf(styles);
        int previous = 0;
        for (Group group : groups) {
            if (group.start < previous) throw new IllegalArgumentException("Overlapping harmony groups");
            previous = group.end;
        }
        previous = 0;
        for (StyleRange range : styles) {
            if (range.start < previous) throw new IllegalArgumentException("Overlapping harmony style ranges");
            previous = range.end;
        }
    }

    static HarmonyStructure authored(Arrangement arrangement, List<Group> groups) { return authored(arrangement, groups, List.of()); }

    static HarmonyStructure authored(Arrangement arrangement, List<Group> groups, List<StyleRange> styles) {
        if (groups.isEmpty() || styles.isEmpty() && arrangement == Arrangement.DEFAULT && groups.stream().noneMatch(Group::arrangedBass)) return NONE;
        return new HarmonyStructure(arrangement, groups, styles);
    }

    static HarmonyStructure nativeTypography(String value, Typography typography) {
        return nativeTypography(value, typography, Baselines.ALIGNED);
    }

    static HarmonyStructure nativeTypography(String value, Typography typography, Baselines baselines) {
        return nativeTypography(value, typography, baselines, false);
    }

    static HarmonyStructure nativeTypography(String value, Typography typography, Baselines baselines, boolean musicalParentheses) {
        if (value.isEmpty()) return NONE;
        boolean parentheses = musicalParentheses && (value.indexOf('(') >= 0 || value.indexOf(')') >= 0);
        var groups = typography == Typography.STANDARD && !parentheses ? List.<Group>of()
                : List.of(new Group(0, value.length(), -1, -1, Arrangement.DEFAULT, false));
        return new HarmonyStructure(Arrangement.DEFAULT, groups, List.of(), typography, baselines, musicalParentheses);
    }

    HarmonyStructure withCapo(String value, String shape) {
        if (shape.isBlank()) return this;
        var groups = this.groups.isEmpty()
                ? List.of(new Group(0, value.length(), -1, -1, Arrangement.DEFAULT, false)) : this.groups;
        return new HarmonyStructure(arrangement, groups, styles, typography, baselines, musicalParentheses, shape, minimumSpacing);
    }

    HarmonyStructure withSpacing(double spacing) {
        return spacing == minimumSpacing ? this
                : new HarmonyStructure(arrangement, groups, styles, typography, baselines, musicalParentheses, capo, spacing);
    }

    boolean arranged() { return !groups.isEmpty(); }
    boolean absoluteComponents() { return styles.stream().anyMatch(range -> range.origin != null && !range.origin.resolved); }

    HarmonyStructure checked(String value) {
        if (!groups.isEmpty() && groups.get(groups.size() - 1).end > value.length())
            throw new IllegalArgumentException("Harmony ranges exceed the label");
        if (!styles.isEmpty() && styles.get(styles.size() - 1).end > value.length())
            throw new IllegalArgumentException("Harmony style ranges exceed the label");
        for (var range : styles)
            if (range.symbol != null && !value.startsWith(range.symbol.text, range.start))
                throw new IllegalArgumentException("Harmony symbol range does not match its spelling");
        return this;
    }
}
