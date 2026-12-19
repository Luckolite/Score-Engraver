package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Page geometry in staff spaces. The physical scale is millimetres per space. */
public record Paper(double width, double height, double left, double right,
                    double top, double bottom, double spaceMm, Margins even) {
    public record Margins(double left, double right, double top, double bottom) {}

    public Paper(double width, double height, double left, double right, double top, double bottom, double spaceMm) {
        this(width, height, left, right, top, bottom, spaceMm, null);
    }

    Paper side(int parity) {
        if (even == null || parity == 0) return this;
        return new Paper(width, height, even.left, even.right, even.top, even.bottom, spaceMm);
    }

    // System widths are chosen before page turns. Use a common printable width
    // so that a turn can never push a system into the binding.
    Paper systemArea() {
        if (even == null || left + right >= even.left + even.right) return this;
        return new Paper(width, height, left, even.left + even.right - left, top, bottom, spaceMm);
    }

    double capacity() { return height - top - bottom; }

    public static final Paper A4 = new Paper(Layout.DEFAULT_WIDTH, Layout.DEFAULT_WIDTH * 297 / 210,
            4, 4, 6, 6, 210 / Layout.DEFAULT_WIDTH);

    public Paper {
        if (!Double.isFinite(width + height + spaceMm) || spaceMm <= 0)
            throw new IllegalArgumentException("Invalid paper dimensions");
        Margins odd = new Margins(left, right, top, bottom);
        validate(width, height, odd);
        if (odd.equals(even)) even = null;
        if (even != null) validate(width, height, even);
    }

    private static void validate(double width, double height, Margins m) {
        if (!Double.isFinite(m.left + m.right + m.top + m.bottom)
                || m.left < 0 || m.right < 0 || m.top < 0 || m.bottom < 0
                || width - m.left - m.right < 22 || height - m.top - m.bottom <= 0)
            throw new IllegalArgumentException("Invalid paper margins");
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
        Margins common = new Margins(4, 4, 6, 6), odd = null, even = null;
        for (Element m : children(page, "page-margins")) {
            var margins = new Margins(value(m, "left-margin", 40) / 10, value(m, "right-margin", 40) / 10,
                    value(m, "top-margin", 60) / 10, value(m, "bottom-margin", 60) / 10);
            switch (m.getAttribute("type")) {
                case "even" -> even = margins;
                case "odd" -> odd = margins;
                default -> common = margins;
            }
        }
        if (odd == null) odd = common;
        return new Paper(w, h, odd.left, odd.right, odd.top, odd.bottom, mm, even);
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
            Margins even = null;
            if (value(style, "pageTwosided", 0) != 0) {
                double inner = value(style, "pageEvenLeftMargin", right);
                even = new Margins(inner * unit, Math.max(0, left + right - inner) * unit,
                        value(style, "pageEvenTopMargin", value(style, "pageOddTopMargin", 6 / unit)) * unit,
                        value(style, "pageEvenBottomMargin", value(style, "pageOddBottomMargin", 6 / unit)) * unit);
            }
            return new Paper(w * unit, h * unit, left * unit, Math.max(0, right * unit),
                    value(style, "pageOddTopMargin", 6 / unit) * unit,
                    value(style, "pageOddBottomMargin", 6 / unit) * unit, mm, even);
        }
        return A4;
    }

    private static double value(Element element, String name, double fallback) {
        String value = text(element, name);
        return value.isBlank() ? fallback : Double.parseDouble(value);
    }
}
