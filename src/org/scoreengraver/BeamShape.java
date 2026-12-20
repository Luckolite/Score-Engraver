package org.scoreengraver;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Growth is relative to normal beam separation. Heights locate the primary strip's centre. */
public record BeamShape(double left, double right, boolean flat, Heights heights, Map<Integer, Integer> colors, Fan fan) {
    public enum Fan { ACCEL, RIT, NONE }

    public BeamShape(double left, double right, boolean flat, Heights heights, Map<Integer, Integer> colors) {
        this(left, right, flat, heights, colors, null);
    }
    public BeamShape(double left, double right, boolean flat, Heights heights) {
        this(left, right, flat, heights, Map.of());
    }

    public BeamShape { colors = Map.copyOf(colors); }
    public record Heights(double start, double end) {}
    static final BeamShape AUTO = new BeamShape(1, 1, false, null);
    private static final BeamShape ACCEL = new BeamShape(0, 1, false, null, Map.of(), Fan.ACCEL);
    private static final BeamShape RIT = new BeamShape(1, 0, false, null, Map.of(), Fan.RIT);
    private static final BeamShape NORMAL = new BeamShape(1, 1, false, null, Map.of(), Fan.NONE);
    static final double GAP = .78;

    static BeamShape musicXml(List<Element> beams) {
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
        return colors == null ? geometry : new BeamShape(geometry.left, geometry.right, geometry.flat, geometry.heights, colors, geometry.fan);
    }

    static BeamShape nativeBeam(Element beam) {
        double left = growth(beam, "growLeft"), right = growth(beam, "growRight");
        boolean flat = number(beam, "noSlope", 0) != 0;
        Heights heights = null;
        for (Element fragment : children(beam, "Fragment")) {
            double a = decimal(fragment, "y1", Double.NaN), b = decimal(fragment, "y2", Double.NaN);
            if (Double.isFinite(a) && Double.isFinite(b)) heights = new Heights(a, b);
        }
        int color = NoteColors.nativeColor(beam, NoteColors.BLACK);
        if (left == 1 && right == 1 && !flat && heights == null && color == NoteColors.BLACK) return AUTO;
        return new BeamShape(left, right, flat, heights, color == NoteColors.BLACK ? Map.of() : Map.of(-1, color));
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
        return GAP * (levels - 1) * Math.max(1, Math.max(left, right)) * scale;
    }
}
