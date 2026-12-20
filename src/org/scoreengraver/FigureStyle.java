package org.scoreengraver;

/** Figured-bass glyph size, row spacing and native vertical anchor. */
public record FigureStyle(double scale, double leading, NativeAnchor nativeAnchor, boolean alternateGlyphs,
                          java.util.List<Component> components) {
    public FigureStyle(double scale, double leading, NativeAnchor nativeAnchor, boolean alternateGlyphs) {
        this(scale, leading, nativeAnchor, alternateGlyphs, java.util.List.of());
    }
    public FigureStyle(double scale, double leading, NativeAnchor nativeAnchor) {
        this(scale, leading, nativeAnchor, false);
    }
    private static final double DEFAULT_SIZE = Score.TextStyle.standard(Score.Mark.FIGURED_BASS).size();
    static final FigureStyle STANDARD = new FigureStyle(1, FiguredBass.LEADING, null);
    private static final double NATIVE_LEADING = 1.61;

    public FigureStyle {
        if (!(scale > 0 && leading > 0 && Double.isFinite(scale + leading)))
            throw new IllegalArgumentException("Invalid figured bass metrics");
        components = java.util.List.copyOf(components);
        int row = -1, end = 0;
        for (Component component : components) {
            if (component.row < row || component.row == row && component.start < end)
                throw new IllegalArgumentException("Overlapping figured bass appearance ranges");
            row = component.row;
            end = component.end;
        }
    }

    /** Source row and character range for individual figure signs and numbers. */
    public record Component(int row, int start, int end, Score.TextStyle style, double x, double lift,
                            boolean number, boolean textFont, Double defaultX, Double defaultY, boolean resolved) {
        public Component(int row, int start, int end, Score.TextStyle style, double x, double lift, boolean number, boolean textFont) {
            this(row, start, end, style, x, lift, number, textFont, null, null);
        }
        public Component(int row, int start, int end, Score.TextStyle style, double x, double lift,
                         boolean number, boolean textFont, Double defaultX, Double defaultY) {
            this(row, start, end, style, x, lift, number, textFont, defaultX, defaultY, false);
        }
        public Component {
            if (row < 0 || start < 0 || end <= start || !Double.isFinite(x) || !Double.isFinite(lift)
                    || defaultX != null && !Double.isFinite(defaultX) || defaultY != null && !Double.isFinite(defaultY))
                throw new IllegalArgumentException("Invalid figured bass component");
            java.util.Objects.requireNonNull(style);
        }
        double scale() { return style.size() / DEFAULT_SIZE; }
        boolean absolute() { return !resolved && (defaultX != null || defaultY != null); }
        Component resolved(double x, double lift) {
            return new Component(row, start, end, style, x, lift, number, textFont, defaultX, defaultY, true);
        }
    }

    boolean absoluteComponents() { return components.stream().anyMatch(Component::absolute); }
    FigureStyle resolved(java.util.List<Component> values) { return new FigureStyle(scale, leading, nativeAnchor, alternateGlyphs, values); }

    Component component(int row, int column) {
        for (Component component : components) {
            if (component.row > row) break;
            if (component.row == row && column >= component.start && column < component.end) return component;
        }
        return null;
    }

    public record NativeAnchor(double staffY, int row, boolean automatic) {
        public NativeAnchor {
            if (!Double.isFinite(staffY) || row < 1) throw new IllegalArgumentException("Invalid figured bass anchor");
        }
    }

    static FigureStyle musicXml(Score.TextStyle style) { return musicXml(style, java.util.List.of()); }

    static FigureStyle musicXml(Score.TextStyle style, java.util.List<Component> components) {
        double scale = style.size() / DEFAULT_SIZE;
        if (components.isEmpty()) return scale == 1 ? STANDARD : new FigureStyle(scale, FiguredBass.LEADING * scale, null);
        var appearance = new FigureStyle(scale, FiguredBass.LEADING * scale, null, false, components);
        return new FigureStyle(scale, Math.max(appearance.leading, appearance.ascent() + appearance.descent()),
                null, false, components);
    }

    static FigureStyle nativeStyle(double points, double lineHeight, NativeAnchor anchor, boolean alternateGlyphs) {
        double scale = points / 8;
        return new FigureStyle(scale, NATIVE_LEADING * scale * lineHeight, anchor, alternateGlyphs);
    }

    double ascent() {
        double result = FiguredBass.ASCENT * scale;
        for (var component : components)
            result = Math.max(result, FiguredBass.ASCENT * component.scale() + component.lift);
        return result;
    }

    private double descent() {
        double descent = nativeAnchor == null ? FiguredBass.LEADING - FiguredBass.ASCENT : .06;
        double result = descent * scale;
        for (var component : components)
            result = Math.max(result, descent * component.scale() - component.lift);
        return result;
    }
    double ascent(String value) {
        if (nativeAnchor == null) {
            double result = FiguredBass.ASCENT * scale;
            for (var component : components)
                result = Math.max(result, FiguredBass.ASCENT * component.scale() + component.lift - component.row * leading);
            return result;
        }
        int line = value.indexOf('\n');
        String first = line < 0 ? value : value.substring(0, line);
        return FiguredBass.hasAlteredDigit(first) ? 1.63 * scale : ascent();
    }
    double height(String value) {
        if (nativeAnchor == null) {
            if (components.isEmpty()) return height(rows(value));
            double bottom = (rows(value) - 1) * leading + (FiguredBass.LEADING - FiguredBass.ASCENT) * scale;
            for (var component : components)
                bottom = Math.max(bottom, component.row * leading + (FiguredBass.LEADING - FiguredBass.ASCENT)
                        * component.scale() - component.lift);
            return ascent(value) + bottom;
        }
        String last = value.substring(value.lastIndexOf('\n') + 1);
        double descent = FiguredBass.hasAlteredDigit(last) ? .24 : .06;
        return ascent(value) + (rows(value) - 1) * leading + descent * scale;
    }
    double height(int rows) {
        return ascent() + (rows - 1) * leading + descent();
    }
    double lineInset() { return (nativeAnchor == null ? .52 : .1) * scale; }
    double lineInset(int row) {
        for (var component : components)
            if (component.row == row - 1 && component.number) return .52 * component.scale() + component.lift;
        return lineInset();
    }
    private int rows(String value) { return 1 + (int) value.chars().filter(c -> c == '\n').count(); }

    double baseline(LabelPlacement position, double natural, double top, double bottom, boolean below, String value) {
        if (nativeAnchor == null) return position.baseline(natural, top, bottom - top, below, ascent(value), height(value) - ascent(value));
        double requested = below ? top + nativeAnchor.staffY + 1.51 * scale - (nativeAnchor.row - 1) * leading : natural;
        requested += position.y();
        if (!nativeAnchor.automatic) return requested;
        return below ? Math.max(natural, requested) : Math.min(natural, requested);
    }
}
