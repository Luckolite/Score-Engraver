package org.scoreengraver;

import org.w3c.dom.Element;
import org.scoreengraver.Score.Direction;
import org.scoreengraver.Score.Extension;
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

    /** Explicit native note-style assignments reset earlier local font dependence. */
    static Scope localNoteScope(Element item, Scope inherited, Scope dependent) {
        Scope selected = inherited;
        for (Element child : Xml.children(item, null)) {
            if (child.getTagName().equals("style")) selected = inherited;
            else if (child.getTagName().equals("sizeIsSpatiumDependent"))
                selected = child.getTextContent().strip().equals("0") ? Scope.PHYSICAL : dependent;
        }
        return selected;
    }

    static Direction atStaff(Direction direction, double staffScale, double spaceMm) {
        // Spans keep their original typography until each system fragment is drawn.
        if (direction.extension() != null) return direction;
        if (direction.harmonyStructure().fixedFont() || direction.diagram() != null || direction.placement().scoreRelative())
            return HarmonySizing.atStaff(direction, staffScale, spaceMm);
        var text = direction.content();
        var scope = text.nativeScale().scope();
        if (scope == Scope.STAFF) return Navigation.nativeMark(direction.mark())
                ? direction.positioned(direction.placement().toStaffCoordinates(staffScale, false)) : direction;
        double factor = text.nativeScale().ratio(staffScale, spaceMm);
        var appearance = direction.style().withSize(direction.style().size() * factor)
                .withEnclosure(direction.style().enclosure().scaleRadius(factor));
        if (direction.mark() == Mark.REHEARSAL && staffScale != 1 && appearance.enclosure().visible()) {
            var enclosure = appearance.enclosure();
            appearance = appearance.withEnclosure(enclosure.withPadding(enclosure.padding() / staffScale)
                    .withStroke(enclosure.stroke() / staffScale));
        }
        var local = direction.withTextAppearance(text.atNativeStaff(staffScale, spaceMm), appearance);
        if (Navigation.nativeMark(direction.mark()) && staffScale != 1)
            local = local.positioned(direction.placement().toStaffCoordinates(staffScale, false));
        else if ((direction.mark() == Mark.SYSTEM_TEXT || direction.mark() == Mark.TEMPO) && staffScale != 1)
            local = local.positioned(direction.placement().toStaffCoordinates(staffScale, true));
        return local;
    }

    static Direction extensionAtStaff(Direction direction, double staffScale, double spaceMm) {
        var extension = direction.extension();
        if (extension == null) return direction;
        var content = direction.content();
        var labels = extension.text();
        boolean system = extension.kind() == Extension.Kind.NATIVE_TEXT
                && NativeInstructionLine.systemText(extension.number()) && staffScale != 1;
        if (!system && content.nativeScale().scope() == Scope.STAFF
                && labels.continuation().nativeScale().scope() == Scope.STAFF && labels.end().nativeScale().scope() == Scope.STAFF)
            return direction;
        double ratio = content.nativeScale().ratio(staffScale, spaceMm);
        var appearance = direction.style().withSize(direction.style().size() * ratio);
        var local = direction.withTextAppearance(content.atNativeStaff(staffScale, spaceMm), appearance);
        var localLabels = new Extension.LineText(labels.continuation().atNativeStaff(staffScale, spaceMm),
                labels.end().atNativeStaff(staffScale, spaceMm), labels.visible());
        var positions = extension.nativePositions();
        var line = extension.line();
        if (system) {
            positions = new Extension.NativePositions(position(positions.fallback(), staffScale),
                    position(positions.continuation(), staffScale), positions.segments().stream()
                    .map(segment -> position(segment, staffScale)).collect(JavaCompat.immutableList()));
            line = line.scaled(1 / staffScale);
            local = local.positioned(direction.placement().toStaffCoordinates(staffScale, true));
        }
        return local.withExtension(new Extension(extension.kind(), extension.action(), extension.number(), extension.sign(),
                line, localLabels, extension.ornamentSigns(), extension.appearance(), positions));
    }

    private static Extension.NativePosition position(Extension.NativePosition original, double staffScale) {
        return original == null ? null : new Extension.NativePosition(original.position().toStaffCoordinates(staffScale, true),
                original.endOffsetX() / staffScale);
    }

}
