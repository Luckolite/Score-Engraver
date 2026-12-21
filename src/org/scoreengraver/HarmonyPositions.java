package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Native chord anchors and vertical alignment are measured from the nearest outer staff rule. */
record HarmonyPositions(Map<String, Offset> positions, Map<String, LabelPlacement.Vertical> verticals,
                        HarmonyStructure.Baselines baselines, double minimumDistance, double minimumSpacing) {
    private static final Map<String, Offset> BASE = Map.of(
            "chordSymbolAPosAbove", new Offset(0, -2.5),
            "chordSymbolAPosBelow", new Offset(0, 3.5),
            "chordSymbolBPosAbove", new Offset(0, -5),
            "chordSymbolBPosBelow", new Offset(0, 3.5),
            "nashvilleNumberPosAbove", new Offset(0, -2.5),
            "nashvilleNumberPosBelow", new Offset(0, 3.5),
            "romanNumeralPosAbove", new Offset(0, -3.5),
            "romanNumeralPosBelow", new Offset(0, 2.5));
    static final HarmonyPositions DEFAULT = new HarmonyPositions(BASE, Map.of(), HarmonyStructure.Baselines.ALIGNED, .5, HarmonyStructure.DEFAULT_CHORD_SPACING);

    HarmonyPositions {
        positions = Map.copyOf(positions);
        verticals = Map.copyOf(verticals);
    }

    static HarmonyPositions read(Element style) {
        var positions = new HashMap<>(BASE);
        var verticals = new HashMap<String, LabelPlacement.Vertical>();
        for (Element item : children(style, null)) {
            String property = switch (item.getTagName()) {
                case "chordSymbolPosAbove" -> "chordSymbolAPosAbove";
                case "chordSymbolPosBelow" -> "chordSymbolAPosBelow";
                default -> item.getTagName();
            };
            Offset previous = positions.get(property);
            if (previous != null) positions.put(property, point(item, previous));
            else if (property.endsWith("Align")) {
                String prefix = property.substring(0, property.length() - 5);
                if (BASE.containsKey(prefix + "PosAbove")) verticals.put(prefix, vertical(item.getTextContent()));
            }
        }
        return new HarmonyPositions(positions, verticals, number(style, "verticallyAlignChordSymbols", 1) == 0
                ? HarmonyStructure.Baselines.INDEPENDENT : HarmonyStructure.Baselines.ALIGNED,
                Math.max(0, decimal(style, "minHarmonyDistance", .5)),
                Math.max(0, decimal(style, "harmonyHarmonyDistance", HarmonyStructure.DEFAULT_CHORD_SPACING)));
    }

    LabelPlacement forItem(Element item, boolean below) {
        String prefix = HarmonyFonts.prefix(item);
        Offset position = positions.get(prefix + (below ? "PosBelow" : "PosAbove"));
        var offset = children(item, "offset").stream().findFirst().orElse(null);
        if (offset != null) position = point(offset, new Offset(0, 0));
        String local = text(item, "align");
        var vertical = local.isBlank() ? verticals.getOrDefault(prefix, LabelPlacement.Vertical.BASELINE) : vertical(local);
        // Harmony horizontal alignment follows chordSymPosition, independently of the text's vertical alignment.
        var placement = new LabelPlacement(null, position.y(), position.x(), 0, null, vertical,
                below, number(item, "autoplace", 1) != 0, Math.max(0, decimal(item, "minDistance", minimumDistance)));
        return offset == null ? placement : placement.withScoreCoordinates();
    }

    private static LabelPlacement.Vertical vertical(String align) {
        String[] parts = align.split(",", -1);
        if (parts.length < 2) return LabelPlacement.Vertical.BASELINE;
        return switch (parts[1].strip()) {
            case "baseline" -> LabelPlacement.Vertical.BASELINE;
            case "center" -> LabelPlacement.Vertical.MIDDLE;
            case "bottom" -> LabelPlacement.Vertical.BOTTOM;
            default -> LabelPlacement.Vertical.TOP;
        };
    }

    private static Offset point(Element item, Offset fallback) {
        return new Offset(coordinate(item, "x", fallback.x()), coordinate(item, "y", fallback.y()));
    }

    private static double coordinate(Element item, String name, double fallback) {
        String value = item.getAttribute(name);
        return value.isBlank() ? fallback : Double.parseDouble(value);
    }
}
