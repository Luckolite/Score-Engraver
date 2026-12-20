package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Absolute native chord baselines are measured from the nearest outer staff rule. */
record HarmonyPositions(Map<String, Offset> positions) {
    private static final Map<String, Offset> BASE = Map.of(
            "chordSymbolAPosAbove", new Offset(0, -2.5),
            "chordSymbolAPosBelow", new Offset(0, 3.5),
            "chordSymbolBPosAbove", new Offset(0, -5),
            "chordSymbolBPosBelow", new Offset(0, 3.5),
            "nashvilleNumberPosAbove", new Offset(0, -2.5),
            "nashvilleNumberPosBelow", new Offset(0, 3.5),
            "romanNumeralPosAbove", new Offset(0, -3.5),
            "romanNumeralPosBelow", new Offset(0, 2.5));
    static final HarmonyPositions DEFAULT = new HarmonyPositions(BASE);

    HarmonyPositions { positions = Map.copyOf(positions); }

    static HarmonyPositions read(Element style) {
        var positions = new HashMap<>(BASE);
        for (Element item : children(style, null)) {
            String property = switch (item.getTagName()) {
                case "chordSymbolPosAbove" -> "chordSymbolAPosAbove";
                case "chordSymbolPosBelow" -> "chordSymbolAPosBelow";
                default -> item.getTagName();
            };
            Offset previous = positions.get(property);
            if (previous != null) positions.put(property, point(item, previous));
        }
        return new HarmonyPositions(positions);
    }

    LabelPlacement forItem(Element item, boolean below) {
        String prefix = HarmonyFonts.prefix(item);
        Offset position = positions.get(prefix + (below ? "PosBelow" : "PosAbove"));
        var offset = children(item, "offset").stream().findFirst().orElse(null);
        if (offset != null) position = point(offset, position);
        return new LabelPlacement(null, position.y(), position.x(), 0, null, LabelPlacement.Vertical.BASELINE, below);
    }

    private static Offset point(Element item, Offset fallback) {
        return new Offset(coordinate(item, "x", fallback.x()), coordinate(item, "y", fallback.y()));
    }

    private static double coordinate(Element item, String name, double fallback) {
        String value = item.getAttribute(name);
        return value.isBlank() ? fallback : Double.parseDouble(value);
    }
}
