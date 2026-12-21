package org.scoreengraver;

import org.w3c.dom.Element;
import org.scoreengraver.Score.Direction;
import org.scoreengraver.Score.Mark;
import org.scoreengraver.StyledText.NativeScale.Scope;

/** Resolve native text and chord typography at the staff and paper that print it. */
final class NativeTextSizing {
    private NativeTextSizing() {}

    static Scope scope(Element style, String prefix, Scope dependent) {
        return style != null && Xml.number(style, prefix + "FontSpatiumDependent", 1) == 0 ? Scope.PHYSICAL : dependent;
    }

    static Scope localScope(Element item, Scope inherited, Scope dependent) {
        if (!Xml.has(item, "sizeIsSpatiumDependent")) return inherited;
        return Xml.number(item, "sizeIsSpatiumDependent", 1) == 0 ? Scope.PHYSICAL : dependent;
    }

    static Direction atStaff(Direction direction, double staffScale, double spaceMm) {
        if (direction.harmonyStructure().fixedFont() || direction.diagram() != null || direction.placement().scoreRelative())
            return HarmonySizing.atStaff(direction, staffScale, spaceMm);
        var text = direction.content();
        var scope = text.nativeScale().scope();
        if (scope == Scope.STAFF) return direction;
        double factor = text.nativeScale().ratio(staffScale, spaceMm);
        var appearance = direction.style().withSize(direction.style().size() * factor);
        if (direction.mark() == Mark.REHEARSAL && staffScale != 1 && appearance.enclosure().visible()) {
            var enclosure = appearance.enclosure();
            appearance = appearance.withEnclosure(new Enclosure(enclosure.shape(), enclosure.padding() / staffScale,
                    enclosure.stroke() / staffScale, enclosure.roundness()));
        }
        var local = direction.withTextAppearance(text.atNativeStaff(staffScale, spaceMm), appearance);
        if ((direction.mark() == Mark.SYSTEM_TEXT || direction.mark() == Mark.TEMPO) && staffScale != 1)
            local = local.positioned(direction.placement().toStaffCoordinates(staffScale, true));
        return local;
    }

}
