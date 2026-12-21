package org.scoreengraver;

import org.scoreengraver.Score.Direction;

/** Resolve fixed native chord text against the physical output and its actual staff. */
final class HarmonySizing {
    private HarmonySizing() {}

    static Direction atStaff(Direction direction, double staffScale, double spaceMm) {
        if (direction.placement().scoreRelative())
            direction = direction.positioned(direction.placement().toStaffCoordinates(staffScale, false));
        var structure = direction.harmonyStructure();
        var frame = direction.diagram();
        var local = frame == null ? null : frame.nativeStaffGeometry(staffScale);
        if (!structure.fixedFont()) {
            return local == frame ? direction : direction.withHarmonyAppearance(direction.style(), structure, local);
        }
        double factor = TextMetrics.nativePhysicalScale(spaceMm, staffScale);
        var style = direction.style().withSize(direction.style().size() * factor)
                .withEnclosure(direction.style().enclosure().scaleRadius(factor));
        return direction.withHarmonyAppearance(style, structure.scaleText(factor), local);
    }
}
