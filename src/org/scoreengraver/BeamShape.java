package org.scoreengraver;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Growth is relative to normal beam separation. Heights locate the primary strip's centre. */
public record BeamShape(double left, double right, boolean flat, Heights heights, Map<Integer, Integer> colors, Fan fan,
                        Dimensions dimensions, int drumStem) {
    public record Dimensions(double width, double gap, double hook, boolean french) {
        public Dimensions {
            if (!(width > 0 && Double.isFinite(width) && gap > 0 && Double.isFinite(gap)
                    && hook > 0 && Double.isFinite(hook)))
                throw new IllegalArgumentException("Invalid beam dimensions");
        }

        static final Dimensions STANDARD = new Dimensions(.5, .78, 1.26, false);
        static final Dimensions NATIVE = new Dimensions(.5, .75, 1.1, false);
    }

    public BeamShape(double left, double right, boolean flat, Heights heights, Map<Integer, Integer> colors, Fan fan,
                     Dimensions dimensions) {
        this(left, right, flat, heights, colors, fan, dimensions, 0);
    }

    BeamShape withDrumStem(int direction) {
        return direction == drumStem ? this : new BeamShape(left, right, flat, heights, colors, fan, dimensions, direction);
    }

    public BeamShape(double left, double right, boolean flat, Heights heights, Map<Integer, Integer> colors, Fan fan) {
        this(left, right, flat, heights, colors, fan, Dimensions.STANDARD);
    }
    public enum Fan { ACCEL, RIT, NONE }

    public BeamShape(double left, double right, boolean flat, Heights heights, Map<Integer, Integer> colors) {
        this(left, right, flat, heights, colors, null);
    }
    public BeamShape(double left, double right, boolean flat, Heights heights) {
        this(left, right, flat, heights, Map.of());
    }

    public BeamShape {
        colors = Map.copyOf(colors);
        if (drumStem < -1 || drumStem > 1) throw new IllegalArgumentException("Invalid percussion beam direction");
    }
    public record Heights(double start, double end) {}
    static final BeamShape AUTO = new BeamShape(1, 1, false, null);
    private static final BeamShape ACCEL = new BeamShape(0, 1, false, null, Map.of(), Fan.ACCEL);
    private static final BeamShape RIT = new BeamShape(1, 0, false, null, Map.of(), Fan.RIT);
    private static final BeamShape NORMAL = new BeamShape(1, 1, false, null, Map.of(), Fan.NONE);
    static BeamShape nativeDefaults(Element styles, String version) {
        Dimensions source = version.isBlank() ? Dimensions.STANDARD : Dimensions.NATIVE;
        double width = source.width(), gap = source.gap(), hook = source.hook();
        boolean flat = false, french = false;
        for (Element style : children(styles, "Style")) {
            // Wide beams are measured from one staff-line centre to the next.
            try {
                double authored = decimal(style, "beamWidth", width);
                if (authored > 0 && Double.isFinite(authored)) width = authored;
            } catch (NumberFormatException ignored) { }
            try {
                double authored = decimal(style, "beamMinLen", hook);
                if (authored > 0 && Double.isFinite(authored)) hook = authored;
            } catch (NumberFormatException ignored) { }
            if (has(style, "useWideBeams")) gap = number(style, "useWideBeams", 0) != 0 ? 1 : Dimensions.NATIVE.gap;
            if (has(style, "beamNoSlope")) flat = number(style, "beamNoSlope", 0) != 0;
            if (has(style, "frenchStyleBeams")) french = number(style, "frenchStyleBeams", 0) != 0;
        }
        Dimensions dimensions = new Dimensions(width, gap, hook, french);
        if (dimensions.equals(Dimensions.STANDARD) && !flat) return AUTO;
        return new BeamShape(1, 1, flat, null, Map.of(), null, dimensions);
    }

    static BeamShape musicXmlDefaults(Element root) {
        double width = appearanceWidth(root, "beam", Dimensions.STANDARD.width);
        return width == Dimensions.STANDARD.width ? AUTO
                : new BeamShape(1, 1, false, null, Map.of(), null,
                        new Dimensions(width, Dimensions.STANDARD.gap, Dimensions.STANDARD.hook, false));
    }

    static BeamShape musicXml(List<Element> beams, BeamShape defaults) {
        BeamShape geometry = AUTO;
        Map<Integer, Integer> colors = null;
        for (Element beam : beams) {
            if (geometry == AUTO) geometry = switch (beam.getAttribute("fan")) {
                case "accel" -> ACCEL;
                case "rit" -> RIT;
                case "none" -> NORMAL;
                default -> AUTO;
            };
            if (!beam.hasAttribute("color")) continue;
            String number = beam.getAttribute("number");
            try {
                int level = number.isEmpty() ? 0 : Integer.parseInt(number) - 1;
                if (level < 0 || level >= 8) continue;
                if (colors == null) colors = new HashMap<>();
                colors.put(level, NoteColors.color(beam, NoteColors.BLACK));
            } catch (NumberFormatException ignored) { }
        }
        if (colors == null) {
            if (geometry == AUTO) return defaults;
            if (defaults == AUTO) return geometry;
        }
        return new BeamShape(geometry.left, geometry.right, geometry.flat, geometry.heights,
                colors == null ? Map.of() : colors, geometry.fan, defaults.dimensions);
    }

    static BeamShape nativeBeam(Element beam, BeamShape defaults) {
        double left = growth(beam, "growLeft"), right = growth(beam, "growRight");
        boolean flat = number(beam, "noSlope", defaults.flat ? 1 : 0) != 0;
        Heights heights = null;
        for (Element fragment : children(beam, "Fragment")) {
            double a = decimal(fragment, "y1", Double.NaN), b = decimal(fragment, "y2", Double.NaN);
            if (Double.isFinite(a) && Double.isFinite(b)) heights = new Heights(a, b);
        }
        int color = NoteColors.nativeColor(beam, NoteColors.BLACK);
        if (left == 1 && right == 1 && flat == defaults.flat && heights == null && color == NoteColors.BLACK) return defaults;
        return new BeamShape(left, right, flat, heights, color == NoteColors.BLACK ? Map.of() : Map.of(-1, color),
                null, defaults.dimensions);
    }

    Integer levelColor(int level) { return colors.get(level); }
    int uniformColor() { return colors.getOrDefault(-1, NoteColors.BLACK); }

    private static double growth(Element beam, String name) {
        double value = decimal(beam, name, 1);
        return Double.isFinite(value) && value >= 0 ? value : 1;
    }

    /** Split segments and hooks sample the same uninterrupted fan as the primary beam. */
    double growthAt(double x, double start, double end) {
        if (left == right || end <= start) return left;
        double fraction = Math.max(0, Math.min(1, (x - start) / (end - start)));
        return left + (right - left) * fraction;
    }

    boolean expanded() { return left > 1 || right > 1; }

    double clearance(int levels, double scale) {
        return dimensions.gap * Math.max(0, levels - 1) * Math.max(1, Math.max(left, right)) * scale;
    }

    double width(double scale) { return dimensions.width * scale; }

    double depth(int levels, double scale) { return width(scale) + clearance(levels, scale); }

    boolean wide() { return dimensions.width > Dimensions.STANDARD.width || dimensions.gap > Dimensions.STANDARD.gap; }

    boolean longHooks() { return dimensions.hook > Dimensions.STANDARD.hook; }

    double hookLength(double scale) { return dimensions.hook * scale; }

    boolean french() { return dimensions.french; }
}
