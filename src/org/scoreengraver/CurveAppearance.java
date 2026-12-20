package org.scoreengraver;

import org.w3c.dom.Element;

/** Authored visibility and color of connecting notation. */
public record CurveAppearance(boolean visible, int argb) {
    static final CurveAppearance DEFAULT = new CurveAppearance(true, NoteColors.BLACK);

    static CurveAppearance musicXml(Element mark, CurveAppearance fallback) {
        boolean visible = mark.hasAttribute("print-object")
                ? !"no".equals(mark.getAttribute("print-object")) : fallback.visible;
        int color = NoteColors.color(mark, fallback.argb);
        return visible == fallback.visible && color == fallback.argb ? fallback : new CurveAppearance(visible, color);
    }

    static CurveAppearance nativeItem(Element mark) { return nativeItem(mark, DEFAULT); }

    static CurveAppearance nativeItem(Element mark, CurveAppearance fallback) {
        boolean visible = fallback.visible && !Xml.text(mark, "visible").equals("0");
        int color = NoteColors.nativeColor(mark, fallback.argb);
        return visible == fallback.visible && color == fallback.argb ? fallback : new CurveAppearance(visible, color);
    }
}
