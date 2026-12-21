package org.scoreengraver;

import static org.scoreengraver.Score.*;

/** Convert a locally sized direction to the common staff-row coordinate system. */
final class StaffDirectionSizing {
    private StaffDirectionSizing() {}

    static Direction atRow(Direction direction, double rowScale, double effectiveScale, double spaceMm) {
        var local = NativeTextSizing.atStaff(direction, effectiveScale, spaceMm);
        double factor = effectiveScale / rowScale;
        if (factor == 1) return local;
        var appearance = textStyle(local.style(), factor);
        var content = local.content().scaledForStaff(factor);
        var structure = local.harmonyStructure().scaleText(factor);
        var frame = frame(local.diagram(), appearance, structure, factor);
        var raster = local.raster();
        if (raster != null) raster = new RasterMark(raster.asset(), raster.width() * factor, raster.height() * factor);
        var tremolo = local.tremoloBar();
        if (tremolo != null) tremolo = new TremoloBar(tremolo.points().stream().map(point -> offset(point, factor))
                .collect(JavaCompat.immutableList()), tremolo.width() * factor, tremolo.argb(), offset(tremolo.offset(), factor));
        return new Direction(local.time(), local.mark(), content, local.below(), appearance, local.eventIndex(),
                frame, extension(local.extension(), factor), local.modulation(), local.stacks(), wedge(local.wedge(), factor),
                local.harmonyAlign(), position(local.placement(), factor), raster, octave(local.octave(), factor), local.octaveSpan(),
                figure(local.figureStyle(), factor), structure, local.systemRelation(), local.systemSource(), tremolo);
    }

    private static TextStyle textStyle(TextStyle style, double factor) {
        var scaled = style.withSize(style.size() * factor);
        var enclosure = style.enclosure();
        if (enclosure.visible()) scaled = scaled.withEnclosure(enclosure.withPadding(enclosure.padding() * factor).withStroke(enclosure.stroke() * factor).scaleRadius(factor));
        return scaled;
    }

    private static LabelPlacement position(LabelPlacement value, double factor) {
        return value.toStaffCoordinates(1 / factor, true);
    }

    private static Offset offset(Offset value, double factor) { return new Offset(value.x() * factor, value.y() * factor); }
    private static Double length(Double value, double factor) { return value == null ? null : value * factor; }

    private static FretDiagram frame(FretDiagram frame, TextStyle appearance, HarmonyStructure structure, double factor) {
        if (frame == null) return null;
        var placed = frame.position();
        var scaled = new FretDiagram(frame.firstFret(), frame.rows(), frame.markers(), frame.dots(), frame.barres(),
                frame.horizontal(), frame.legend(), frame.scale() * factor, frame.nut(), frame.geometry(), frame.spacing(),
                new FretDiagram.Position(position(placed.coordinates(), factor), placed.gridBottom(), placed.automatic()),
                frame.argb(), frame.fingerings());
        return scaled.withChordStyle(appearance).withHarmonyStructure(structure);
    }

    private static WedgeStyle wedge(WedgeStyle value, double factor) {
        if (value == null) return null;
        var stroke = value.stroke();
        if (!stroke.solid()) stroke = new StrokePattern(stroke.ink() * factor, stroke.gap() * factor, stroke.cap());
        var change = value.update();
        if (change != null) change = new WedgeStyle.Update(length(change.spread(), factor), change.lineType(),
                length(change.dash(), factor), length(change.space(), factor), change.color());
        var placement = value.nativePlacement();
        placement = new WedgeStyle.NativePlacement(wedgePosition(placement.fallback(), factor), placement.segments().stream()
                .map(segment -> wedgePosition(segment, factor)).collect(JavaCompat.immutableList()));
        return new WedgeStyle(value.height() * factor, value.continuation() * factor, value.niente(), value.width() * factor,
                stroke, value.wavy(), value.dynamicGap() * factor, value.argb(), value.noteEdgeAnchors(), change, placement);
    }

    private static WedgeStyle.NativeSegment wedgePosition(WedgeStyle.NativeSegment value, double factor) {
        return value == null ? null : new WedgeStyle.NativeSegment(value.x() * factor, length(value.y(), factor),
                value.endX() * factor, value.autoplace());
    }

    private static Extension extension(Extension value, double factor) {
        if (value == null) return null;
        var text = value.text();
        var labels = new Extension.LineText(text.continuation().scaledForStaff(factor), text.end().scaledForStaff(factor), text.visible());
        var positions = value.nativePositions();
        var placed = new Extension.NativePositions(extensionPosition(positions.fallback(), factor),
                extensionPosition(positions.continuation(), factor), positions.segments().stream()
                .map(segment -> extensionPosition(segment, factor)).collect(JavaCompat.immutableList()));
        var appearance = value.appearance();
        return new Extension(value.kind(), value.action(), value.number(), value.sign(), value.line().scaled(factor), labels,
                value.ornamentSigns(), new Extension.SymbolAppearance(appearance.scale() * factor, appearance.distanceDelta() * factor), placed);
    }

    private static Extension.NativePosition extensionPosition(Extension.NativePosition value, double factor) {
        return value == null ? null : new Extension.NativePosition(position(value.position(), factor), value.endOffsetX() * factor);
    }

    private static OctaveStyle octave(OctaveStyle value, double factor) {
        if (value == null) return null;
        var text = value.textAppearance();
        if (text != null) text = new OctaveStyle.TextAppearance(textStyle(text.opening(), factor), textStyle(text.continuation(), factor), text.scope());
        return new OctaveStyle(value.line().scaled(factor), value.visible(), value.start(), value.continuation(),
                value.endOffsetX() * factor, value.glyphScale() * factor, value.edgeAligned(), octavePosition(value.fallback(), factor),
                value.nativeSegments().stream().map(segment -> octavePosition(segment, factor)).collect(JavaCompat.immutableList()), text);
    }

    private static OctaveStyle.NativeSegment octavePosition(OctaveStyle.NativeSegment value, double factor) {
        return value == null ? null : new OctaveStyle.NativeSegment(position(value.position(), factor),
                value.endOffsetX() * factor, value.authoredStaff());
    }

    private static FigureStyle figure(FigureStyle value, double factor) {
        if (value == null) return null;
        var anchor = value.nativeAnchor();
        if (anchor != null) anchor = new FigureStyle.NativeAnchor(anchor.staffY() * factor, anchor.row(), anchor.automatic());
        var components = value.components().stream().map(component -> new FigureStyle.Component(component.row(), component.start(), component.end(),
                textStyle(component.style(), factor), component.x() * factor, component.lift() * factor, component.number(), component.textFont(),
                length(component.defaultX(), factor), length(component.defaultY(), factor), component.resolved()))
                .collect(JavaCompat.immutableList());
        return new FigureStyle(value.scale() * factor, value.leading() * factor, anchor, value.alternateGlyphs(), components);
    }
}
