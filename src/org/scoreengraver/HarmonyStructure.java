package org.scoreengraver;

import java.util.List;
import java.util.Objects;

/** Authored arrangement of chord and bass ranges over an unchanged harmonic label. */
public record HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles, Typography typography) {
    public HarmonyStructure(Arrangement arrangement, List<Group> groups) { this(arrangement, groups, List.of()); }
    public HarmonyStructure(Arrangement arrangement, List<Group> groups, List<StyleRange> styles) {
        this(arrangement, groups, styles, Typography.STANDARD);
    }

    public enum Typography { STANDARD, JAZZ }


    public record StyleRange(int start, int end, Score.TextStyle style, double x, double lift) {
        public StyleRange(int start, int end, Score.TextStyle style) { this(start, end, style, 0, 0); }

        public StyleRange {
            if (start < 0 || end <= start || !Double.isFinite(x) || !Double.isFinite(lift))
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

    static HarmonyStructure jazz(String value) {
        return value.isEmpty() ? NONE : new HarmonyStructure(Arrangement.DEFAULT,
                List.of(new Group(0, value.length(), -1, -1, Arrangement.DEFAULT, false)), List.of(), Typography.JAZZ);
    }

    boolean arranged() { return !groups.isEmpty(); }

    HarmonyStructure checked(String value) {
        if (!groups.isEmpty() && groups.get(groups.size() - 1).end > value.length())
            throw new IllegalArgumentException("Harmony ranges exceed the label");
        if (!styles.isEmpty() && styles.get(styles.size() - 1).end > value.length())
            throw new IllegalArgumentException("Harmony style ranges exceed the label");
        return this;
    }
}
