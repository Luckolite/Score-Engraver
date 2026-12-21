package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Optional authored offsets for text labels, expressed in staff spaces. */
public record LabelPlacement(Double measureX, Double staffY, double x, double y, Scene.Align align, Vertical vertical,
                             boolean staffBottom, boolean automatic, Double minimumDistance, boolean scoreRelative) {
    public LabelPlacement(Double measureX, Double staffY, double x, double y, Scene.Align align, Vertical vertical,
                          boolean staffBottom, boolean automatic, Double minimumDistance) {
        this(measureX, staffY, x, y, align, vertical, staffBottom, automatic, minimumDistance, false);
    }
    public LabelPlacement(Double measureX, Double staffY, double x, double y, Scene.Align align, Vertical vertical,
                          boolean staffBottom, boolean automatic) {
        this(measureX, staffY, x, y, align, vertical, staffBottom, automatic, null);
    }
    public LabelPlacement(Double measureX, Double staffY, double x, double y, Scene.Align align, Vertical vertical,
                          boolean staffBottom) {
        this(measureX, staffY, x, y, align, vertical, staffBottom, true);
    }
    public LabelPlacement(Double measureX, Double staffY, double x, double y, Scene.Align align, Vertical vertical) {
        this(measureX, staffY, x, y, align, vertical, false);
    }
    public enum Vertical { BASELINE, TOP, MIDDLE, BOTTOM }

    static final LabelPlacement AUTO = new LabelPlacement(null, null, 0, 0, null, Vertical.BASELINE);

    public LabelPlacement {
        if (vertical == null) vertical = Vertical.BASELINE;
        if (!Double.isFinite(x + y) || staffY != null && !Double.isFinite(staffY)
                || measureX != null && !Double.isFinite(measureX)
                || minimumDistance != null && (!(minimumDistance >= 0) || !Double.isFinite(minimumDistance)))
            throw new IllegalArgumentException("Invalid text placement");
    }

    double minimumDistance(double fallback) { return minimumDistance == null ? fallback : minimumDistance; }

    LabelPlacement withScoreCoordinates() {
        return scoreRelative ? this : new LabelPlacement(measureX, staffY, x, y, align, vertical,
                staffBottom, automatic, minimumDistance, true);
    }

    LabelPlacement toStaffCoordinates(double staffScale, boolean scaleClearance) {
        if (staffScale == 1 && !scoreRelative) return this;
        Double measure = measureX == null ? null : measureX / staffScale;
        Double staff = staffY == null ? null : staffY / staffScale;
        Double minimum = minimumDistance;
        if (scaleClearance && minimum != null) minimum /= staffScale;
        return new LabelPlacement(measure, staff, x / staffScale, y / staffScale, align, vertical,
                staffBottom, automatic, minimum);
    }

    static LabelPlacement musicXml(Element element) {
        Double measure = tenths(element, "default-x"), staff = tenths(element, "default-y");
        Double x = tenths(element, "relative-x"), y = tenths(element, "relative-y");
        var align = Credits.alignment(element, null);
        var vertical = vertical(element.getAttribute("valign"));
        return new LabelPlacement(measure, staff == null ? null : -staff,
                x == null ? 0 : x, y == null ? 0 : -y, align, vertical);
    }

    static LabelPlacement nativeItem(Element item) { return nativeItem(item, ""); }

    static LabelPlacement nativeItem(Element item, String inheritedAlignment) {
        var offset = children(item, "offset").stream().findFirst().orElse(null);
        double x = offset == null ? 0 : coordinate(offset, "x");
        double y = offset == null ? 0 : coordinate(offset, "y");
        String value = text(item, "align");
        String[] alignment = (value.isBlank() ? inheritedAlignment : value).split(",");
        Scene.Align align = switch (alignment[0].strip()) {
            case "left" -> Scene.Align.LEFT;
            case "center" -> Scene.Align.CENTER;
            case "right" -> Scene.Align.RIGHT;
            default -> null;
        };
        return new LabelPlacement(null, null, x, y, align,
                alignment.length > 1 ? vertical(alignment[1].strip()) : Vertical.BASELINE);
    }

    static LabelPlacement nativeDynamic(Element item, Element style, boolean below) {
        Element offset = children(item, "offset").stream().findFirst().orElse(null);
        if (offset == null && style != null)
            offset = children(style, below ? "dynamicsPosBelow" : "dynamicsPosAbove").stream().findFirst().orElse(null);
        boolean automatic = number(item, "autoplace", 1) != 0;
        var position = nativeItem(item);
        Element root = item.getOwnerDocument().getDocumentElement();
        boolean modern = root.getAttribute("version").startsWith("4.") && !text(root, "programVersion").isEmpty();
        if (offset == null && automatic && !modern) return position;
        double x = offset == null ? 0 : coordinate(offset, "x");
        double y = offset == null ? (below ? 2 : -1) : coordinate(offset, "y");
        Double minimum = null;
        if (modern) {
            double inherited = style == null ? .5 : Math.max(0, decimal(style, "dynamicsMinDistance", .5));
            double local = decimal(item, "minDistance", inherited);
            minimum = local >= 0 ? local : inherited;
        }
        return new LabelPlacement(null, y, x, 0, position.align(), position.vertical(), below, automatic, minimum);
    }

    static LabelPlacement nativeRepeat(Element item, Element style, String prefix, boolean below) {
        var definition = NativeAnnotationStyle.NotePosition.forStyle(prefix);
        boolean canonical = prefix.equals("repeatLeft") || prefix.equals("repeatRight");
        Element offset = children(item, "offset").stream().findFirst().orElse(null);
        if (offset == null && !canonical) offset = definition.offset(style, prefix);
        double x = offset == null ? 0 : coordinate(offset, "x");
        Double y = offset == null ? null : coordinate(offset, "y");
        String alignment = style == null ? "" : text(style, prefix + "Align");
        if (alignment.isBlank()) alignment = "left," + definition.vertical();
        var p = nativeItem(item, alignment);
        boolean right = canonical ? prefix.equals("repeatRight") : item.getTagName().equals("Jump");
        double minimum = decimal(item, "minDistance", .5);
        if (minimum < 0) minimum = .5;
        return new LabelPlacement(null, y, x, 0, right ? Scene.Align.RIGHT : Scene.Align.LEFT, p.vertical(), below,
                number(item, "autoplace", 1) != 0, minimum);
    }

    static LabelPlacement nativeRehearsal(Element item, Element style, boolean below) {
        var offset = children(item, "offset").stream().findFirst().orElse(null);
        if (offset == null && style != null)
            offset = children(style, below ? "rehearsalMarkPosBelow" : "rehearsalMarkPosAbove").stream().findFirst().orElse(null);
        double x = offset == null ? 0 : coordinate(offset, "x");
        boolean automatic = number(item, "autoplace", 1) != 0;
        Double y = null;
        if (offset != null) y = coordinate(offset, "y");
        else if (!automatic) y = 0.0;
        double minimum = Math.max(0, decimal(item, "minDistance", style == null ? .5
                : decimal(style, "rehearsalMarkMinDistance", .5)));
        return new LabelPlacement(null, y, x, 0, null, Vertical.BASELINE, below, automatic, minimum);
    }

    static LabelPlacement nativeInstrumentChange(Element item, Element style, boolean below) {
        var offset = has(item, "offset") || has(item, "pos") ? NativeNotes.offset(item) : null;
        double x = offset == null ? 0 : offset.x();
        boolean automatic = number(item, "autoplace", 1) != 0;
        Double y = null;
        if (offset != null) y = offset.y();
        else if (!automatic) y = 0.0;
        double minimum = Math.max(0, decimal(item, "minDistance", style == null ? .5
                : decimal(style, "instrumentChangeMinDistance", .5)));
        // Instrument changes attach to the played head and use authored local displacement.
        return new LabelPlacement(null, y, x, 0, null, Vertical.BASELINE, below, automatic, minimum);
    }

    static LabelPlacement nativeStyledFinger(Element item, Element style, NativeAnnotationStyle named) {
        var defaults = named.notePosition();
        String prefix = named.prefix();
        String alignment = style == null ? "" : text(style, prefix + "Align");
        if (alignment.isBlank()) alignment = "left," + defaults.vertical();
        var local = nativeItem(item, alignment);
        var offset = children(item, "offset").stream().findFirst().orElse(null);
        if (offset == null) offset = defaults.offset(style, prefix);
        double x = offset == null ? 0 : coordinate(offset, "x");
        double y = offset == null ? defaults.y() : coordinate(offset, "y");
        Scene.Align horizontal = defaults.horizontal();
        if (style != null) horizontal = switch (text(style, prefix + "Position")) {
            case "left" -> Scene.Align.LEFT;
            case "center" -> Scene.Align.CENTER;
            case "right" -> Scene.Align.RIGHT;
            default -> horizontal;
        };
        return new LabelPlacement(null, null, x, y, horizontal, local.vertical(), false, false, null);
    }

    static LabelPlacement nativeHammerFinger(Element item, Element style, String prefix) {
        var position = nativeGuitarFinger(item, style, prefix, false);
        return new LabelPlacement(null, null, position.x(), position.y(), Scene.Align.CENTER,
                Vertical.BASELINE, false, false, null);
    }

    static LabelPlacement nativeGuitarFinger(Element item, Element style, String prefix, boolean left) {
        Element offset = children(item, "offset").stream().findFirst().orElse(null);
        if (offset == null && style != null)
            offset = children(style, prefix + "Offset").stream().findFirst().orElse(null);
        double x = offset == null ? left ? -.5 : 0 : coordinate(offset, "x");
        double y = offset == null ? 0 : coordinate(offset, "y");
        return new LabelPlacement(null, null, x, y, left ? Scene.Align.RIGHT : Scene.Align.CENTER,
                left ? Vertical.MIDDLE : Vertical.BASELINE, false, number(item, "autoplace", 1) != 0,
                left ? null : .5);
    }

    static LabelPlacement nativeSticking(Element item, Element style, boolean below) {
        var p = nativeText(item, style, "sticking", below);
        boolean positioned = has(item, "offset") || style != null && has(style, below ? "stickingPosBelow" : "stickingPosAbove");
        double baseline = positioned ? p.staffY() : below ? 2 : -1;
        return new LabelPlacement(null, baseline, p.x(), 0, Scene.Align.CENTER, Vertical.BASELINE,
                below, p.automatic(), p.minimumDistance());
    }

    static LabelPlacement nativeText(Element item, Element style, String prefix, boolean below) {
        Element offset = children(item, "offset").stream().findFirst().orElse(null);
        if (offset == null && style != null)
            offset = children(style, prefix + (below ? "PosBelow" : "PosAbove")).stream().findFirst().orElse(null);
        boolean system = prefix.equals("systemText"), tempo = prefix.equals("tempo");
        double defaultY = below ? (system ? 3.5 : tempo ? 3 : 2.5) : (system || tempo ? -2 : -1);
        if (!below && prefix.equals("expression")) defaultY = -1.5;
        double x = offset == null ? 0 : coordinate(offset, "x");
        double y = offset == null ? defaultY : coordinate(offset, "y");
        double minimum = Math.max(0, decimal(item, "minDistance", style == null ? .5
                : decimal(style, prefix + "MinDistance", .5)));
        var position = nativeItem(item, style == null ? "" : text(style, prefix + "Align"));
        Scene.Align align = position.align();
        if (align == null && prefix.equals("sticking")) align = Scene.Align.CENTER;
        if (align == Scene.Align.LEFT && !has(item, "align")) align = null;
        return new LabelPlacement(null, y, x, 0, align, position.vertical(), below,
                number(item, "autoplace", 1) != 0, minimum);
    }

    private static double coordinate(Element offset, String name) {
        String value = offset.getAttribute(name);
        return value.isBlank() ? 0 : Double.parseDouble(value);
    }

    private static Vertical vertical(String value) {
        return switch (value) {
            case "top" -> Vertical.TOP;
            case "middle", "center" -> Vertical.MIDDLE;
            case "bottom" -> Vertical.BOTTOM;
            default -> Vertical.BASELINE;
        };
    }

    double left(double natural, double beat, double measureStart, double width, Scene.Align fallback) {
        boolean absolute = measureX != null && Double.isFinite(measureStart);
        if (!absolute && align == null) return natural + x;
        double anchor = absolute ? measureStart + measureX : beat;
        var alignment = align == null ? fallback : align;
        double inset = switch (alignment) {
            case LEFT -> 0;
            case CENTER -> width / 2;
            case RIGHT -> width;
        };
        return anchor - inset + x;
    }

    double baseline(double natural, double top, boolean below, double rise, double drop) {
        return baseline(natural, top, 0, below, rise, drop);
    }

    double verticalInset(double rise, double drop) {
        return switch (vertical) {
            case TOP -> rise;
            case MIDDLE -> (rise - drop) / 2;
            case BOTTOM -> -drop;
            case BASELINE -> 0;
        };
    }

    double baseline(double natural, double top, double height, boolean below, double rise, double drop) {
        double requested = (staffY == null ? natural : top + (staffBottom ? height : 0) + staffY + verticalInset(rise, drop)) + y;
        // Respect the authored position wherever the notation leaves space.
        return automatic ? (below ? Math.max(natural, requested) : Math.min(natural, requested)) : requested;
    }
}
