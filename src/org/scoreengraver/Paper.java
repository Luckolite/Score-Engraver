package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Page geometry in staff spaces. The physical scale is millimetres per space. */
public record Paper(double width, double height, double left, double right,
                    double top, double bottom, double spaceMm, Margins even, VerticalSpacing spacing) {
    /** Distances between the nearest rules of two staves in a system. */
    public record StaffSpacing(double ordinary, double brace, double minimum, double clearance, double maximum) {
        public StaffSpacing(double ordinary, double brace, double minimum, double clearance) {
            this(ordinary, brace, minimum, clearance, Double.MAX_VALUE);
        }

        public StaffSpacing {
            if (!Double.isFinite(maximum) || maximum < ordinary || maximum < brace
                    || !Double.isFinite(ordinary + brace + minimum + clearance)
                    || ordinary < minimum || brace < minimum || minimum < 0 || clearance < 0)
                throw new IllegalArgumentException("Invalid staff spacing");
        }

        static StaffSpacing read(Element style, boolean spread, boolean modern) {
            if (!modern && text(style, spread ? "minSystemSpread" : "minSystemDistance").isEmpty()
                    && text(style, "staffDistance").isEmpty() && text(style, "akkoladeDistance").isEmpty()
                    && text(style, "minStaffSpread").isEmpty() && text(style, "maxStaffSpread").isEmpty()
                    && text(style, "maxAkkoladeDistance").isEmpty() && text(style, "minVerticalDistance").isEmpty()) return null;
            double minimum = spread ? decimal(style, "minStaffSpread", 3.5) : 0;
            double maximum = spread ? decimal(style, "maxStaffSpread", 20) : Double.MAX_VALUE;
            double pair = spread ? Math.min(maximum, decimal(style, "maxAkkoladeDistance", 6.5)) : maximum;
            return new StaffSpacing(Math.max(minimum, Math.min(maximum, decimal(style, "staffDistance", modern ? 6.5 : 6))),
                    Math.max(minimum, Math.min(pair, decimal(style, "akkoladeDistance", modern ? 6.5 : 6))), minimum,
                    decimal(style, "minVerticalDistance", modern ? .5 : 2), Math.max(minimum, maximum));
        }

        double gap(boolean braced, double tighten) {
            return Math.max(minimum, (braced ? brace : ordinary) - tighten);
        }
    }

    /** Page-edge insets and system spacing in staff spaces, measured between staff rules. */
    public record VerticalSpacing(double upper, double lower, double systemGap, double maxGap,
                                  double fill, double systemWeight, StaffSpacing staves) {
        public VerticalSpacing(double upper, double lower, double systemGap, double maxGap,
                               double fill, double systemWeight) {
            this(upper, lower, systemGap, maxGap, fill, systemWeight, null);
        }

        static final VerticalSpacing DEFAULT = new VerticalSpacing(7, 7, 8.5, 32, 6, 2.5);

        public VerticalSpacing {
            if (!Double.isFinite(upper + lower + systemGap + maxGap + fill + systemWeight)
                    || upper < 0 || lower < 0 || systemGap < 0 || maxGap < systemGap || fill < 0 || systemWeight < 0)
                throw new IllegalArgumentException("Invalid vertical spacing");
        }

        static VerticalSpacing nativeStyle(Element style, boolean modern) {
            boolean spread = number(style, "enableVerticalSpread", 1) != 0;
            double gap = decimal(style, spread ? "minSystemSpread" : "minSystemDistance", DEFAULT.systemGap);
            double max = decimal(style, spread ? "maxSystemSpread" : "maxSystemDistance", spread ? DEFAULT.maxGap : 15);
            return new VerticalSpacing(decimal(style, "staffUpperBorder", DEFAULT.upper),
                    decimal(style, "staffLowerBorder", DEFAULT.lower), gap, Math.max(max, gap),
                    spread ? decimal(style, "maxPageFillSpread", DEFAULT.fill) : 0,
                    decimal(style, "spreadSystem", DEFAULT.systemWeight), StaffSpacing.read(style, spread, modern));
        }
    }

    public Paper(double width, double height, double left, double right,
                 double top, double bottom, double spaceMm, Margins even) {
        this(width, height, left, right, top, bottom, spaceMm, even, VerticalSpacing.DEFAULT);
    }

    public record Margins(double left, double right, double top, double bottom) {}

    public Paper(double width, double height, double left, double right, double top, double bottom, double spaceMm) {
        this(width, height, left, right, top, bottom, spaceMm, null);
    }

    /** Set the distance between the outer rules of a five-line staff.
     * Preserve the physical sheet and both sets of page margins. */
    public Paper withStaffHeightMm(double heightMm) {
        if (!(heightMm > 0) || !Double.isFinite(heightMm))
            throw new IllegalArgumentException("Staff height must be positive and finite");
        double space = heightMm / 4;
        if (space == spaceMm) return this;
        double ratio = spaceMm / space;
        Margins reverse = even == null ? null : new Margins(even.left * ratio, even.right * ratio,
                even.top * ratio, even.bottom * ratio);
        return new Paper(width * ratio, height * ratio, left * ratio, right * ratio,
                top * ratio, bottom * ratio, space, reverse, spacing);
    }

    Paper side(int parity) {
        if (even == null || parity == 0) return this;
        return new Paper(width, height, even.left, even.right, even.top, even.bottom, spaceMm, null, spacing);
    }

    // System widths are chosen before page turns. Use a common printable width
    // so that a turn can never push a system into the binding.
    Paper systemArea() {
        if (even == null || left + right >= even.left + even.right) return this;
        return new Paper(width, height, left, even.left + even.right - left, top, bottom, spaceMm, null, spacing);
    }

    double capacity() { return height - top - bottom; }

    private static final double LETTER_WIDTH_MM = 215.9, LETTER_HEIGHT_MM = 279.4;
    public static final Paper A4 = new Paper(Layout.DEFAULT_WIDTH, Layout.DEFAULT_WIDTH * 297 / 210,
            4, 4, 6, 6, 210 / Layout.DEFAULT_WIDTH);
    public static final Paper LETTER = new Paper(LETTER_WIDTH_MM / A4.spaceMm, LETTER_HEIGHT_MM / A4.spaceMm,
            4, 4, 6, 6, A4.spaceMm);

    public Paper {
        java.util.Objects.requireNonNull(spacing);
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
            double mm = LETTER.spaceMm;
            for (Element scale : children(defaults, "scaling"))
                mm = decimal(scale, "millimeters", 7) * 10 / decimal(scale, "tenths", 40);
            for (Element page : children(defaults, "page-layout")) return layout(page, mm);
            return new Paper(LETTER_WIDTH_MM / mm, LETTER_HEIGHT_MM / mm, 4, 4, 6, 6, mm);
        }
        return LETTER;
    }

    /** MusicXML and legacy MuseScore layouts use tenths of a staff space. */
    private static Paper layout(Element page, double mm) {
        double w = decimal(page, "page-width", 10 * LETTER_WIDTH_MM / mm) / 10;
        double h = decimal(page, "page-height", 10 * LETTER_HEIGHT_MM / mm) / 10;
        Margins common = new Margins(4, 4, 6, 6), odd = null, even = null;
        for (Element m : children(page, "page-margins")) {
            var margins = new Margins(decimal(m, "left-margin", 40) / 10, decimal(m, "right-margin", 40) / 10,
                    decimal(m, "top-margin", 60) / 10, decimal(m, "bottom-margin", 60) / 10);
            switch (m.getAttribute("type")) {
                case "even" -> even = margins;
                case "odd" -> odd = margins;
                default -> common = margins;
            }
        }
        if (odd == null) odd = common;
        return new Paper(w, h, odd.left, odd.right, odd.top, odd.bottom, mm, even);
    }

    static boolean modernNativeDefaults(Element root) {
        return root.getOwnerDocument().getDocumentElement().getAttribute("version").startsWith("4.");
    }

    static Paper nativeStyle(Element root) {
        boolean modern = modernNativeDefaults(root);
        for (Element style : children(root, "Style")) {
            double mm = decimal(style, "spatium", decimal(style, "Spatium", 1.75));
            var spacing = VerticalSpacing.nativeStyle(style, modern);
            for (Element page : children(style, "page-layout")) {
                Paper p = layout(page, mm);
                return new Paper(p.width, p.height, p.left, p.right, p.top, p.bottom, mm, p.even, spacing);
            }
            double unit = 25.4 / mm;
            double w = decimal(style, "pageWidth", LETTER_WIDTH_MM / 25.4);
            double h = decimal(style, "pageHeight", LETTER_HEIGHT_MM / 25.4);
            double nativeMargin = 15 / 25.4;
            double left = decimal(style, "pageOddLeftMargin", nativeMargin);
            double right = w - left - decimal(style, "pagePrintableWidth", w - 2 * left);
            Margins even = null;
            if (decimal(style, "pageTwosided", 1) != 0) {
                double inner = decimal(style, "pageEvenLeftMargin", nativeMargin);
                even = new Margins(inner * unit, Math.max(0, left + right - inner) * unit,
                        decimal(style, "pageEvenTopMargin", decimal(style, "pageOddTopMargin", nativeMargin)) * unit,
                        decimal(style, "pageEvenBottomMargin", decimal(style, "pageOddBottomMargin", nativeMargin)) * unit);
            }
            return new Paper(w * unit, h * unit, left * unit, Math.max(0, right * unit),
                    decimal(style, "pageOddTopMargin", nativeMargin) * unit,
                    decimal(style, "pageOddBottomMargin", nativeMargin) * unit, mm, even, spacing);
        }
        double space = 1.75, margin = 15 / space;
        var spacing = modern ? new VerticalSpacing(7, 7, 8.5, 32, 6, 2.5,
                new StaffSpacing(6.5, 6.5, 3.5, .5, 20)) : VerticalSpacing.DEFAULT;
        return new Paper(LETTER_WIDTH_MM / space, LETTER_HEIGHT_MM / space, margin, margin, margin, margin, space, null, spacing);
    }
}
