package org.scoreengraver;

import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Page geometry in staff spaces. The physical scale is millimetres per space. */
public record Paper(double width, double height, double left, double right,
                    double top, double bottom, double spaceMm, Margins even, VerticalSpacing spacing,
                    Map<Integer, Paper> localPages) {
    public Paper(double width, double height, double left, double right, double top, double bottom,
                 double spaceMm, Margins even, VerticalSpacing spacing) {
        this(width, height, left, right, top, bottom, spaceMm, even, spacing, Map.of());
    }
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

    /** Relative gaps outside bracketed and braced staff groups. */
    public record GroupSpread(double bracket, double brace, double braceMaximum) {
        static final GroupSpread DEFAULT = new GroupSpread(1.2, 1.1, 6.5);

        public GroupSpread {
            if (!(bracket > 0 && brace > 0 && braceMaximum >= 0 && Double.isFinite(bracket + brace + braceMaximum)))
                throw new IllegalArgumentException("Invalid ensemble spread weights");
        }

        static GroupSpread read(Element style) {
            return new GroupSpread(Math.max(.1, decimal(style, "spreadSquareBracket", DEFAULT.bracket)),
                    Math.max(.1, decimal(style, "spreadCurlyBracket", DEFAULT.brace)),
                    Math.max(0, decimal(style, "maxAkkoladeDistance", DEFAULT.braceMaximum)));
        }
    }

    /** Page-edge insets and system spacing in staff spaces, measured between staff rules. */
    public record VerticalSpacing(double upper, double lower, double systemGap, double maxGap,
                                  double fill, double systemWeight, StaffSpacing staves, boolean spread, Double continuationClearance, GroupSpread groupSpread) {
        public VerticalSpacing(double upper, double lower, double systemGap, double maxGap,
                               double fill, double systemWeight, StaffSpacing staves, boolean spread, Double continuationClearance) {
            this(upper, lower, systemGap, maxGap, fill, systemWeight, staves, spread, continuationClearance, null);
        }

        public VerticalSpacing(double upper, double lower, double systemGap, double maxGap,
                               double fill, double systemWeight, StaffSpacing staves, boolean spread) {
            this(upper, lower, systemGap, maxGap, fill, systemWeight, staves, spread, null);
        }

        public VerticalSpacing(double upper, double lower, double systemGap, double maxGap,
                               double fill, double systemWeight, StaffSpacing staves) {
            this(upper, lower, systemGap, maxGap, fill, systemWeight, staves, fill > 0);
        }

        public VerticalSpacing(double upper, double lower, double systemGap, double maxGap,
                               double fill, double systemWeight) {
            this(upper, lower, systemGap, maxGap, fill, systemWeight, null);
        }

        static final VerticalSpacing DEFAULT = new VerticalSpacing(7, 7, 8.5, 32, 6, 2.5);

        public VerticalSpacing {
            if (!Double.isFinite(upper + lower + systemGap + maxGap + fill + systemWeight)
                    || upper < 0 || lower < 0 || systemGap < 0 || maxGap < systemGap || fill < 0 || systemWeight < 0
                    || continuationClearance != null && (!(continuationClearance >= 0) || !Double.isFinite(continuationClearance)))
                throw new IllegalArgumentException("Invalid vertical spacing");
        }

        static VerticalSpacing nativeStyle(Element style, boolean modern, boolean legacy) {
            boolean spread = number(style, "enableVerticalSpread", legacy ? 0 : 1) != 0;
            double gap = decimal(style, spread ? "minSystemSpread" : "minSystemDistance", DEFAULT.systemGap);
            double max = decimal(style, spread ? "maxSystemSpread" : "maxSystemDistance", spread ? DEFAULT.maxGap : 15);
            return new VerticalSpacing(decimal(style, "staffUpperBorder", DEFAULT.upper),
                    decimal(style, "staffLowerBorder", DEFAULT.lower), gap, Math.max(max, gap),
                    spread ? decimal(style, "maxPageFillSpread", DEFAULT.fill) : 0,
                    decimal(style, "spreadSystem", DEFAULT.systemWeight), StaffSpacing.read(style, spread, modern || legacy), spread, modern ? 2.9 : null, modern ? GroupSpread.read(style) : null);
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
        Map<Integer, Paper> scaledPages = Map.of();
        if (!localPages.isEmpty()) {
            scaledPages = new TreeMap<>();
            for (var entry : localPages.entrySet()) scaledPages.put(entry.getKey(), entry.getValue().withStaffHeightMm(heightMm));
        }
        return new Paper(width * ratio, height * ratio, left * ratio, right * ratio,
                top * ratio, bottom * ratio, space, reverse, spacing, scaledPages);
    }

    Paper withoutLocalPages() {
        return localPages.isEmpty() ? this : new Paper(width, height, left, right, top, bottom, spaceMm, even, spacing);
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
        localPages = Map.copyOf(localPages);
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
        Paper base = musicXmlDefaults(root);
        record Local(int measure, Element element) {}
        var local = new ArrayList<Local>();
        var starts = new TreeSet<Integer>();
        starts.add(0);
        for (Element part : children(root, "part")) {
            int measure = 0;
            for (Element bar : children(part, "measure")) {
                for (Element print : children(bar, "print")) {
                    if ("yes".equals(print.getAttribute("new-page"))) starts.add(measure);
                    for (Element layout : children(print, "page-layout")) local.add(new Local(measure, layout));
                }
                measure++;
            }
        }
        if (local.isEmpty()) return base;
        var pages = new TreeMap<Integer, Paper>();
        for (var markup : local)
            pages.computeIfAbsent(starts.floor(markup.measure()), key -> localLayout(markup.element(), base));
        return new Paper(base.width, base.height, base.left, base.right, base.top, base.bottom,
                base.spaceMm, base.even, base.spacing, pages);
    }

    private static Paper musicXmlDefaults(Element root) {
        for (Element defaults : children(root, "defaults")) {
            double mm = LETTER.spaceMm;
            for (Element scale : children(defaults, "scaling"))
                mm = decimal(scale, "millimeters", 7) * 10 / decimal(scale, "tenths", 40);
            for (Element page : children(defaults, "page-layout")) return layout(page, mm);
            return new Paper(LETTER_WIDTH_MM / mm, LETTER_HEIGHT_MM / mm, 4, 4, 6, 6, mm);
        }
        return LETTER;
    }

    private static Paper localLayout(Element page, Paper base) {
        double width = decimal(page, "page-width", base.width * 10) / 10;
        double height = decimal(page, "page-height", base.height * 10) / 10;
        Margins odd = new Margins(base.left, base.right, base.top, base.bottom);
        Margins even = base.even;
        for (Element m : children(page, "page-margins")) {
            var margins = new Margins(decimal(m, "left-margin", odd.left * 10) / 10,
                    decimal(m, "right-margin", odd.right * 10) / 10,
                    decimal(m, "top-margin", odd.top * 10) / 10,
                    decimal(m, "bottom-margin", odd.bottom * 10) / 10);
            switch (m.getAttribute("type")) {
                case "even" -> even = margins;
                case "odd" -> { if (even == null) even = odd; odd = margins; }
                default -> { odd = margins; even = null; }
            }
        }
        return new Paper(width, height, odd.left, odd.right, odd.top, odd.bottom, base.spaceMm, even, base.spacing);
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
        boolean legacy = root.getOwnerDocument().getDocumentElement().getAttribute("version").startsWith("2.");
        for (Element style : children(root, "Style")) {
            double mm = decimal(style, "spatium", decimal(style, "Spatium", 1.75));
            var spacing = VerticalSpacing.nativeStyle(style, modern, legacy);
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
                new StaffSpacing(6.5, 6.5, 3.5, .5, 20), true, 2.9, GroupSpread.DEFAULT) : legacy
                ? new VerticalSpacing(7, 7, 8.5, 15, 0, 2.5, new StaffSpacing(6.5, 6.5, 0, .5))
                : VerticalSpacing.DEFAULT;
        return new Paper(LETTER_WIDTH_MM / space, LETTER_HEIGHT_MM / space, margin, margin, margin, margin, space, null, spacing);
    }
}
