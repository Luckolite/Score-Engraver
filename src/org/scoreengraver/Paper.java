package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Page geometry in staff spaces. The physical scale is millimetres per space. */
public record Paper(double width, double height, double left, double right,
                    double top, double bottom, double spaceMm) {
    public static final Paper A4 = new Paper(Layout.DEFAULT_WIDTH, Layout.DEFAULT_WIDTH * 297 / 210,
            4, 4, 6, 6, 210 / Layout.DEFAULT_WIDTH);

    public Paper {
        if (!Double.isFinite(width + height + left + right + top + bottom + spaceMm)
                || spaceMm <= 0 || left < 0 || right < 0 || top < 0 || bottom < 0
                || width - left - right < 22 || height - top - bottom <= 0)
            throw new IllegalArgumentException("Invalid paper dimensions");
    }

    static Paper musicXml(Element root) {
        for (Element defaults : children(root, "defaults")) {
            double mm = A4.spaceMm;
            for (Element scale : children(defaults, "scaling"))
                mm = value(scale, "millimeters", 7) * 10 / value(scale, "tenths", 40);
            for (Element page : children(defaults, "page-layout")) return layout(page, mm);
            return new Paper(210 / mm, 297 / mm, 4, 4, 6, 6, mm);
        }
        return A4;
    }

    /** MusicXML and legacy MuseScore layouts use tenths of a staff space. */
    private static Paper layout(Element page, double mm) {
        double w = value(page, "page-width", 2100 / mm) / 10;
        double h = value(page, "page-height", 2970 / mm) / 10;
        for (Element m : children(page, "page-margins")) {
            if ("even".equals(m.getAttribute("type"))) continue;
            return new Paper(w, h, value(m, "left-margin", 40) / 10,
                    value(m, "right-margin", 40) / 10, value(m, "top-margin", 60) / 10,
                    value(m, "bottom-margin", 60) / 10, mm);
        }
        return new Paper(w, h, 4, 4, 6, 6, mm);
    }

    static Paper nativeStyle(Element root) {
        for (Element style : children(root, "Style")) {
            double mm = value(style, "spatium", value(style, "Spatium", 1.75));
            for (Element page : children(style, "page-layout")) return layout(page, mm);
            double unit = 25.4 / mm;
            double w = value(style, "pageWidth", 210 / 25.4);
            double h = value(style, "pageHeight", 297 / 25.4);
            double left = value(style, "pageOddLeftMargin", 4 / unit);
            double right = w - left - value(style, "pagePrintableWidth", w - 2 * left);
            return new Paper(w * unit, h * unit, left * unit, Math.max(0, right * unit),
                    value(style, "pageOddTopMargin", 6 / unit) * unit,
                    value(style, "pageOddBottomMargin", 6 / unit) * unit, mm);
        }
        return A4;
    }

    private static double value(Element element, String name, double fallback) {
        String value = text(element, name);
        return value.isBlank() ? fallback : Double.parseDouble(value);
    }
}
