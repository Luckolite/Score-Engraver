package org.scoreengraver;

import java.util.Locale;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.TextStyle;
import static org.scoreengraver.Xml.*;

/** Frame dimensions in staff spaces. Native roundness is a radius; generic roundness is a percentage. */
public record Enclosure(Shape shape, double padding, double stroke, double roundness,
                        Integer foreground, Integer background, boolean nativeGeometry) {
    public Enclosure(Shape shape, double padding, double stroke, double roundness, Integer foreground, Integer background) {
        this(shape, padding, stroke, roundness, foreground, background, false);
    }
    public Enclosure(Shape shape, double padding, double stroke, double roundness) {
        this(shape, padding, stroke, roundness, null, null);
    }
    public enum Shape {
        NONE, RECTANGLE, SQUARE, OVAL, CIRCLE, BRACKET, INVERTED_BRACKET,
        TRIANGLE, DIAMOND, PENTAGON, HEXAGON, HEPTAGON, OCTAGON, NONAGON, DECAGON;

        int sides() {
            return switch (this) {
                case TRIANGLE -> 3;
                case DIAMOND -> 4;
                case PENTAGON -> 5;
                case HEXAGON -> 6;
                case HEPTAGON -> 7;
                case OCTAGON -> 8;
                case NONAGON -> 9;
                case DECAGON -> 10;
                default -> 0;
            };
        }
    }

    public static final Enclosure NONE = new Enclosure(Shape.NONE, 0, 0, 0);
    static final Enclosure BOX = new Enclosure(Shape.RECTANGLE, .5, .16, 0);
    private static final Enclosure NATIVE_HIDDEN = new Enclosure(Shape.NONE, .2, .1, 0, null, null, true);

    public Enclosure {
        if (shape == null || !(padding >= 0 && stroke >= 0 && roundness >= 0 && (nativeGeometry || roundness <= 100))
                || !Double.isFinite(padding + stroke + roundness)) throw new IllegalArgumentException("Invalid text frame");
    }

    boolean visible() { return shape != Shape.NONE; }

    Enclosure withStroke(double value) { return new Enclosure(shape, padding, value, roundness, foreground, background, nativeGeometry); }
    Enclosure withPadding(double value) { return new Enclosure(shape, value, stroke, roundness, foreground, background, nativeGeometry); }
    Enclosure withoutBackground() { return new Enclosure(shape, padding, stroke, roundness, foreground, null, nativeGeometry); }

    Enclosure withNativeGeometry() {
        return nativeGeometry ? this : new Enclosure(shape, padding, stroke, roundness, foreground, background, true);
    }

    Enclosure scaleRadius(double factor) {
        return !nativeGeometry || roundness == 0 || factor == 1 ? this
                : new Enclosure(shape, padding, stroke, roundness * factor, foreground, background, true);
    }

    static TextStyle musicXml(Element item, boolean rehearsal) {
        var style = TextMetrics.musicXmlStyle(item, rehearsal ? 2.8 : 1.8);
        Shape shape = rehearsal ? Shape.RECTANGLE : Shape.NONE;
        if (item.hasAttribute("enclosure")) {
            try {
                shape = Shape.valueOf(item.getAttribute("enclosure").replace('-', '_').toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // Unknown extensions inherit the element's default enclosure.
            }
        }
        boolean bold = style.bold();
        return new TextStyle(bold, style.italic(), style.size(),
                shape == Shape.NONE ? NONE : new Enclosure(shape, rehearsal ? .5 : .45, rehearsal ? .16 : .13, 0), style.families(), style.decoration(), style.argb());
    }

    static TextStyle rehearsalStyle(Element styles, boolean modern) {
        var base = TextStyle.standard(Score.Mark.REHEARSAL);
        if (modern) base = base.withSize(2.8).withEnclosure(base.enclosure().withNativeGeometry());
        for (Element style : children(styles, "Style")) {
            base = NativeText.font(style, "rehearsalMarkFont", base, false)
                    .withEnclosure(nativeFrame(style, "rehearsalMarkFrame", base.enclosure()));
        }
        return base;
    }

    static TextStyle nativeItem(Element item, TextStyle base) {
        base = NativeText.font(item, "", base, false);
        return base.withEnclosure(nativeFrame(item, "frame", base.enclosure()));
    }

    static Enclosure nativeFrame(Element e, String prefix, Enclosure base) {
        Shape shape = switch (number(e, prefix + "Type", -1)) {
            case 0 -> Shape.NONE;
            case 1 -> Shape.RECTANGLE;
            case 2 -> Shape.CIRCLE;
            default -> base.shape;
        };
        String version = e.getOwnerDocument().getDocumentElement().getAttribute("version");
        boolean nativeGeometry = base.nativeGeometry || !version.isBlank();
        if (base.equals(NONE)) {
            if (!nativeGeometry && shape == Shape.NONE) return NONE;
            base = nativeGeometry ? NATIVE_HIDDEN : BOX;
        }
        Integer foreground = base.foreground;
        Integer background = base.background;
        if (has(e, prefix + "FgColor")) foreground = NoteColors.nativeColor(e, prefix + "FgColor", NoteColors.BLACK);
        if (has(e, prefix + "BgColor")) background = NoteColors.nativeColor(e, prefix + "BgColor", 0);
        double rounding = decimal(e, prefix + "Round", base.roundness);
        if (nativeGeometry && !text(e, prefix + "Round").isBlank() && legacyRadius(version)) rounding /= 50;
        var frame = new Enclosure(shape, decimal(e, prefix + "Padding", base.padding),
                decimal(e, prefix + "Width", base.stroke), nativeGeometry ? rounding : Math.min(100, rounding),
                foreground, background, nativeGeometry);
        // A standard hidden frame can be recovered when a local item enables it.
        return nativeGeometry && shape == Shape.NONE && frame.padding == .2 && frame.stroke == .1 && frame.roundness == 0
                && (foreground == null || foreground == NoteColors.BLACK) && (background == null || background == 0) ? NONE : frame;
    }
    // Older score files store the radius in fiftieths of a staff space.
    private static boolean legacyRadius(String version) {
        try {
            return Double.parseDouble(version) < 4.70;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

}
