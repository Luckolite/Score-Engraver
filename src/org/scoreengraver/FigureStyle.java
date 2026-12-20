package org.scoreengraver;

/** Figured-bass glyph size, row spacing and native vertical anchor. */
public record FigureStyle(double scale, double leading, NativeAnchor nativeAnchor, boolean alternateGlyphs) {
    public FigureStyle(double scale, double leading, NativeAnchor nativeAnchor) {
        this(scale, leading, nativeAnchor, false);
    }
    static final FigureStyle STANDARD = new FigureStyle(1, FiguredBass.LEADING, null);
    private static final double NATIVE_LEADING = 1.61;

    public FigureStyle {
        if (!(scale > 0 && leading > 0 && Double.isFinite(scale + leading)))
            throw new IllegalArgumentException("Invalid figured bass metrics");
    }

    public record NativeAnchor(double staffY, int row, boolean automatic) {
        public NativeAnchor {
            if (!Double.isFinite(staffY) || row < 1) throw new IllegalArgumentException("Invalid figured bass anchor");
        }
    }

    static FigureStyle musicXml(Score.TextStyle style) {
        double scale = style.size() / Score.TextStyle.standard(Score.Mark.FIGURED_BASS).size();
        return scale == 1 ? STANDARD : new FigureStyle(scale, FiguredBass.LEADING * scale, null);
    }

    static FigureStyle nativeStyle(double points, double lineHeight, NativeAnchor anchor, boolean alternateGlyphs) {
        double scale = points / 8;
        return new FigureStyle(scale, NATIVE_LEADING * scale * lineHeight, anchor, alternateGlyphs);
    }

    double ascent() { return FiguredBass.ASCENT * scale; }
    double ascent(String value) {
        if (nativeAnchor == null) return ascent();
        int line = value.indexOf('\n');
        String first = line < 0 ? value : value.substring(0, line);
        return FiguredBass.hasAlteredDigit(first) ? 1.63 * scale : ascent();
    }
    double height(String value) {
        if (nativeAnchor == null) return height(rows(value));
        String last = value.substring(value.lastIndexOf('\n') + 1);
        double descent = FiguredBass.hasAlteredDigit(last) ? .24 : .06;
        return ascent(value) + (rows(value) - 1) * leading + descent * scale;
    }
    double height(int rows) {
        double descent = nativeAnchor == null ? FiguredBass.LEADING - FiguredBass.ASCENT : .06;
        return ascent() + (rows - 1) * leading + descent * scale;
    }
    double lineInset() { return (nativeAnchor == null ? .52 : .1) * scale; }
    private int rows(String value) { return 1 + (int) value.chars().filter(c -> c == '\n').count(); }

    double baseline(LabelPlacement position, double natural, double top, double bottom, boolean below, String value) {
        if (nativeAnchor == null) return position.baseline(natural, top, bottom - top, below, ascent(value), height(value) - ascent(value));
        double requested = below ? top + nativeAnchor.staffY + 1.51 * scale - (nativeAnchor.row - 1) * leading : natural;
        requested += position.y();
        if (!nativeAnchor.automatic) return requested;
        return below ? Math.max(natural, requested) : Math.min(natural, requested);
    }
}
