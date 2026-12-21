package org.scoreengraver;

import java.util.List;
import java.util.Objects;

/** Authored arrangement of chord and bass ranges over an unchanged harmonic label. */
public record HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles, Typography typography,
                               Baselines baselines, boolean musicalParentheses, String capo, double minimumSpacing, NativeBass nativeBass,
                               Divider nativeDivider, JazzStyle jazzStyle, boolean fixedFont) {
    static final double DEFAULT_CHORD_SPACING = .5;

    public record JazzStyle(double extensionScale, double extensionAdjust, double modifierScale, double modifierAdjust) {
        static final JazzStyle STANDARD = new JazzStyle(1, 0, 1, 0);
        public JazzStyle {
            if (!(extensionScale > 0 && modifierScale > 0 && Double.isFinite(extensionScale + extensionAdjust + modifierScale + modifierAdjust)))
                throw new IllegalArgumentException("Invalid native jazz sizing");
        }
        boolean styled() { return !equals(STANDARD); }
    }

    public HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles, Typography typography,
                            Baselines baselines, boolean musicalParentheses, String capo, double minimumSpacing,
                            NativeBass nativeBass, Divider nativeDivider, JazzStyle jazzStyle) {
        this(arrangement, groups, styles, typography, baselines, musicalParentheses, capo, minimumSpacing, nativeBass,
                nativeDivider, jazzStyle, false);
    }

    public HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles, Typography typography,
                            Baselines baselines, boolean musicalParentheses, String capo, double minimumSpacing,
                            NativeBass nativeBass, Divider nativeDivider) {
        this(arrangement, groups, styles, typography, baselines, musicalParentheses, capo, minimumSpacing, nativeBass,
                nativeDivider, JazzStyle.STANDARD);
    }

    public record Divider(double thickness, double spacing) {
        static final Divider NATIVE = new Divider(.11, .4);
        public Divider {
            if (!(thickness >= 0 && spacing >= 0 && Double.isFinite(thickness + spacing)))
                throw new IllegalArgumentException("Invalid polychord divider");
        }
        static Divider nativeStyle(double thickness, double spacing) {
            return new Divider(thickness >= 0 && Double.isFinite(thickness) ? thickness : NATIVE.thickness,
                    spacing >= 0 && Double.isFinite(spacing) ? spacing : NATIVE.spacing);
        }
    }

    public record NativeBass(double scale, boolean stagger) {
        static final NativeBass STANDARD = new NativeBass(1, false);
        public NativeBass {
            if (!(scale > 0 && Double.isFinite(scale))) throw new IllegalArgumentException("Invalid native bass size");
        }
        boolean styled() { return scale != 1 || stagger; }
    }

    public HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles, Typography typography,
                            Baselines baselines, boolean musicalParentheses, String capo, double minimumSpacing, NativeBass nativeBass) {
        this(arrangement, groups, styles, typography, baselines, musicalParentheses, capo, minimumSpacing, nativeBass, null);
    }

    public HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles, Typography typography,
                            Baselines baselines, boolean musicalParentheses, String capo, double minimumSpacing) {
        this(arrangement, groups, styles, typography, baselines, musicalParentheses, capo, minimumSpacing, NativeBass.STANDARD);
    }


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

    public enum Typography {
        STANDARD, NATIVE_STANDARD, JAZZ, NATIVE_CHART_TEXT, NATIVE_ROMAN;

        boolean baselineText() { return this == NATIVE_STANDARD || this == NATIVE_CHART_TEXT; }
    }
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
                        boolean textSeparator, Scene.Align align, LabelPlacement.Vertical vertical, String capoShape) {
        public Group(int start, int end, int separatorStart, int bassStart, Arrangement bassArrangement,
                     boolean textSeparator, Scene.Align align, LabelPlacement.Vertical vertical) {
            this(start, end, separatorStart, bassStart, bassArrangement, textSeparator, align, vertical, "");
        }
        public Group(int start, int end, int separatorStart, int bassStart, Arrangement bassArrangement, boolean textSeparator) {
            this(start, end, separatorStart, bassStart, bassArrangement, textSeparator, null, null);
        }
        public Group {
            Objects.requireNonNull(bassArrangement);
            Objects.requireNonNull(capoShape);
            if (start < 0 || end <= start || (separatorStart < 0) != (bassStart < 0)
                    || separatorStart >= 0 && (separatorStart < start || bassStart < separatorStart || bassStart >= end))
                throw new IllegalArgumentException("Invalid chord and bass ranges");
        }

        boolean arrangedBass() { return bassStart >= 0 && bassArrangement != Arrangement.DEFAULT; }
        Group withCapoShape(String shape) { return new Group(start, end, separatorStart, bassStart, bassArrangement,
                textSeparator, align, vertical, shape); }
    }

    public HarmonyStructure {
        Objects.requireNonNull(arrangement);
        Objects.requireNonNull(typography);
        Objects.requireNonNull(baselines);
        Objects.requireNonNull(capo);
        Objects.requireNonNull(nativeBass);
        Objects.requireNonNull(jazzStyle);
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
        return nativeTypography(value, typography, baselines, musicalParentheses, false);
    }

    static HarmonyStructure nativeTypography(String value, Typography typography, Baselines baselines, boolean musicalParentheses,
                                              boolean forceLayout) {
        if (value.isEmpty()) return NONE;
        boolean parentheses = musicalParentheses && (value.indexOf('(') >= 0 || value.indexOf(')') >= 0);
        var groups = typography == Typography.STANDARD && !parentheses && !forceLayout ? List.<Group>of()
                : List.of(new Group(0, value.length(), -1, -1, Arrangement.DEFAULT, false));
        return new HarmonyStructure(Arrangement.DEFAULT, groups, List.of(), typography, baselines, musicalParentheses);
    }

    HarmonyStructure withCapo(String value, String shape) {
        if (shape.isBlank()) return this;
        var groups = this.groups.isEmpty()
                ? List.of(new Group(0, value.length(), -1, -1, Arrangement.DEFAULT, false)) : this.groups;
        return new HarmonyStructure(arrangement, groups, styles, typography, baselines, musicalParentheses, shape, minimumSpacing, nativeBass, nativeDivider, jazzStyle, fixedFont);
    }

    HarmonyStructure withSpacing(double spacing) {
        return spacing == minimumSpacing ? this
                : new HarmonyStructure(arrangement, groups, styles, typography, baselines, musicalParentheses, capo, spacing, nativeBass, nativeDivider, jazzStyle, fixedFont);
    }

    HarmonyStructure withNativeBass(String value, int separator, Score.TextStyle style, NativeBass bass) {
        if (!bass.styled() || separator < 0 || separator + 1 >= value.length()) return this;
        var group = nativeGroup(0, value.length(), separator, bass);
        var appearance = new java.util.ArrayList<>(styles);
        nativeBassAppearance(appearance, group, style, bass);
        return new HarmonyStructure(arrangement, List.of(group), appearance, typography, baselines,
                musicalParentheses, capo, minimumSpacing, bass, nativeDivider, jazzStyle, fixedFont);
    }

    static Group nativeGroup(int start, int end, int separator, NativeBass bass) {
        var arrangement = bass.stagger() && separator >= 0 ? Arrangement.DIAGONAL : Arrangement.DEFAULT;
        return new Group(start, end, separator, separator < 0 ? -1 : separator + 1, arrangement, false);
    }

    private static void nativeBassAppearance(List<StyleRange> appearance, Group group, Score.TextStyle style, NativeBass bass) {
        if (group.separatorStart() >= 0 && bass.scale() != 1)
            appearance.add(new StyleRange(group.separatorStart() + (bass.stagger() ? 1 : 0), group.end(),
                    style.withSize(style.size() * bass.scale()), 0, 0, null));
    }

    static HarmonyStructure nativePolychord(List<Group> groups, Score.TextStyle style, Typography typography, Baselines baselines,
                                            boolean musicalParentheses, NativeBass bass, Divider divider) {
        var appearance = new java.util.ArrayList<StyleRange>();
        for (var group : groups) nativeBassAppearance(appearance, group, style, bass);
        return new HarmonyStructure(Arrangement.VERTICAL, groups, appearance, typography, baselines,
                musicalParentheses, "", DEFAULT_CHORD_SPACING, bass, divider);
    }

    HarmonyStructure withJazz(String value, Score.TextStyle style, JazzStyle profile) {
        if (!profile.styled() || typography != Typography.JAZZ || groups.isEmpty()) return this;
        var appearance = new java.util.ArrayList<>(styles);
        for (Group group : groups)
            appearance.addAll(HarmonyLayout.jazzStyles(value.substring(group.start(), group.end()), group.start(), style, profile));
        appearance.sort(java.util.Comparator.comparingInt(StyleRange::start));
        return new HarmonyStructure(arrangement, groups, appearance, typography, baselines, musicalParentheses,
                capo, minimumSpacing, nativeBass, nativeDivider, profile, fixedFont);
    }

    HarmonyStructure withFixedFont(boolean value) {
        return fixedFont == value ? this : new HarmonyStructure(arrangement, groups, styles, typography, baselines,
                musicalParentheses, capo, minimumSpacing, nativeBass, nativeDivider, jazzStyle, value);
    }

    HarmonyStructure scaleText(double factor) {
        if (styles.isEmpty() || factor == 1) return this;
        var scaled = styles.stream().map(range -> new StyleRange(range.start(), range.end(),
                range.style().withSize(range.style().size() * factor), range.x() * factor, range.lift() * factor,
                range.symbol(), range.origin())).collect(JavaCompat.immutableList());
        return new HarmonyStructure(arrangement, groups, scaled, typography, baselines, musicalParentheses,
                capo, minimumSpacing, nativeBass, nativeDivider, jazzStyle, fixedFont);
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
