package org.scoreengraver;

import java.util.Locale;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.TextStyle;
import static org.scoreengraver.Xml.*;

/** Frame dimensions in staff spaces. Roundness is a percentage of the short side's half-length. */
public record Enclosure(Shape shape, double padding, double stroke, double roundness,
                        Integer foreground, Integer background) {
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

    public Enclosure {
        if (shape == null || !(padding >= 0 && stroke >= 0 && roundness >= 0 && roundness <= 100)
                || !Double.isFinite(padding + stroke)) throw new IllegalArgumentException("Invalid text frame");
    }

    boolean visible() { return shape != Shape.NONE; }

    Enclosure withStroke(double value) { return new Enclosure(shape, padding, value, roundness, foreground, background); }
    Enclosure withPadding(double value) { return new Enclosure(shape, value, stroke, roundness, foreground, background); }
    Enclosure withoutBackground() { return new Enclosure(shape, padding, stroke, roundness, foreground, null); }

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
        if (modern) base = base.withSize(2.8);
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
        if (base.equals(NONE) && shape == Shape.NONE) return NONE;
        if (base.equals(NONE)) base = BOX;
        Integer foreground = base.foreground;
        Integer background = base.background;
        if (has(e, prefix + "FgColor")) foreground = NoteColors.nativeColor(e, prefix + "FgColor", NoteColors.BLACK);
        if (has(e, prefix + "BgColor")) background = NoteColors.nativeColor(e, prefix + "BgColor", 0);
        return new Enclosure(shape, decimal(e, prefix + "Padding", base.padding),
                decimal(e, prefix + "Width", base.stroke),
                Math.min(100, decimal(e, prefix + "Round", base.roundness)), foreground, background);
    }
}
