package org.scoreengraver;

import org.w3c.dom.Element;
import org.scoreengraver.Score.Mark;
import static org.scoreengraver.Score.Mark.*;

/** MusicXML shapes, native subtypes and rounded Bravura ink bounds in staff spaces. */
enum Fermata {
    NORMAL("normal", "fermata", 0xe4c0, 2.42, 1.34),
    VERY_SHORT("double-angled", "fermataVeryShort", 0xe4c2, 2.91, 1.80),
    SHORT("angled", "fermataShort", 0xe4c4, 2.42, 1.37),
    LONG("square", "fermataLong", 0xe4c6, 2.42, 1.34),
    VERY_LONG("double-square", "fermataVeryLong", 0xe4c8, 2.86, 1.64),
    LONG_HENZE("double-dot", "fermataLongHenze", 0xe4ca, 2.95, 1.62),
    SHORT_HENZE("half-curve", "fermataShortHenze", 0xe4cc, 1.74, 1.62),
    CURLEW("curlew", "curlewSign", 0xe4d6, 2.81, .80);

    private final String xml, nativeName;
    private final int code;
    final double width, height;

    Fermata(String xml, String nativeName, int code, double width, double height) {
        this.xml = xml;
        this.nativeName = nativeName;
        this.code = code;
        this.width = width;
        this.height = height;
    }

    static boolean isHold(Mark mark) {
        return mark == FERMATA || mark == LEFT_FERMATA || mark == RIGHT_FERMATA;
    }

    static Fermata shape(String value) {
        for (Fermata f : values()) if (value.equals(f.xml)) return f;
        return NORMAL;
    }

    static Score.Direction musicXml(Element item, Score.Time time, Mark mark) {
        return MarkAppearance.symbolDirection(time, mark, shape(item.getTextContent().strip()).xml,
                "inverted".equals(item.getAttribute("type")), item, 1, false);
    }

    record Native(boolean authored, double distance, Score.Offset above, Score.Offset below) {
        static final Native STANDARD = new Native(false, .42, new Score.Offset(0, -.5), new Score.Offset(0, .5));

        static Native read(Element styles, String version) {
            boolean authored = version.startsWith("4.");
            double distance = .4;
            Score.Offset above = STANDARD.above, below = STANDARD.below;
            for (Element style : Xml.children(styles, "Style")) {
                authored |= Xml.has(style, "fermataMinDistance") || Xml.has(style, "fermataPosAbove") || Xml.has(style, "fermataPosBelow");
                try {
                    double gap = Xml.decimal(style, "fermataMinDistance", distance);
                    if (gap >= 0 && Double.isFinite(gap)) distance = gap;
                } catch (NumberFormatException ignored) { }
                above = NativeNotes.offset(style, "fermataPosAbove", above);
                below = NativeNotes.offset(style, "fermataPosBelow", below);
            }
            return authored ? new Native(true, distance, above, below) : STANDARD;
        }

        LabelPlacement placement(Element item, boolean lower) {
            LabelPlacement local = LabelPlacement.nativeItem(item);
            if (!authored) return local;
            boolean automatic = Xml.number(item, "autoplace", 1) != 0;
            if (Xml.has(item, "offset"))
                return new LabelPlacement(null, null, local.x(), local.y(), local.align(), local.vertical(), false, automatic, distance);
            Score.Offset source = lower ? below : above;
            return new LabelPlacement(null, source.y(), source.x(), 0, local.align(), local.vertical(), lower, automatic, distance);
        }
    }

    static Score.Direction nativeMark(Element item, String subtype, String placement, Score.Time time, Native style) {
        String name = subtype.replace("Above", "").replace("Below", "");
        Fermata shape = NORMAL;
        for (Fermata f : values()) if (name.equals(f.nativeName)) shape = f;
        boolean below = subtype.endsWith("Below") || placement.equals("below") || placement.equals("down");
        Mark mark = FERMATA;
        if (item.getTagName().equals("Fermata")) {
            // A barline can carry both an upper and a lower hold before its native BarLine element.
            var next = item.getNextSibling();
            while (next != null && (!(next instanceof Element) || next.getNodeName().equals("Fermata")))
                next = next.getNextSibling();
            if (next != null && next.getNodeName().equals("BarLine"))
                mark = time.equals(Score.Time.ZERO) ? LEFT_FERMATA : RIGHT_FERMATA;
        }
        var direction = MarkAppearance.symbolDirection(time, mark, shape.xml, below, item, 1, true);
        return style.authored ? direction.positioned(style.placement(item, below)) : direction;
    }

    double baseline(double top, boolean below, double scale) {
        return below && this != CURLEW ? top : top + height * scale;
    }

    Scene.Glyph glyph(double x, double top, boolean below, double scale, int color) {
        // The curlew has a single upright sign on either side of the staff.
        boolean inverted = below && this != CURLEW;
        return new Scene.Glyph(code + (inverted ? 1 : 0), x, baseline(top, below, scale), scale, false, scale, color);
    }
}
