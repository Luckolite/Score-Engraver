package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;
import static org.scoreengraver.Score.*;

/** Distances are measured from the ink edge and between dot origins. */
public record DotStyle(boolean authored, double gap, double advance, double magnification) {
    static final DotStyle STANDARD = new DotStyle(false, .36, .55, 1);
    static final DotStyle LEGACY = new DotStyle(true, .35, .5, 1);
    static final DotStyle NATIVE = new DotStyle(true, .5, .65, 1);

    public DotStyle {
        if (!(gap >= 0 && advance > 0 && magnification > 0 && Double.isFinite(gap + advance + magnification)))
            throw new IllegalArgumentException("Invalid dot style");
    }

    static DotStyle nativeScore(Element styles, String version) {
        DotStyle fallback = version.isBlank() ? STANDARD : version.startsWith("2.") ? LEGACY : NATIVE;
        double gap = fallback.gap, advance = fallback.advance, magnification = fallback.magnification;
        boolean authored = fallback.authored;
        for (Element style : children(styles, "Style")) {
            authored |= has(style, "dotNoteDistance") || has(style, "dotDotDistance") || has(style, "dotMag");
            gap = value(style, "dotNoteDistance", gap, true);
            advance = value(style, "dotDotDistance", advance, false);
            magnification = value(style, "dotMag", magnification, false);
        }
        if (!authored) return STANDARD;
        return new DotStyle(true, gap, advance, magnification);
    }

    private static double value(Element e, String tag, double fallback, boolean zero) {
        try {
            double v = decimal(e, tag, fallback);
            return Double.isFinite(v) && (v > 0 || zero && v == 0) ? v : fallback;
        } catch (NumberFormatException ignored) { return fallback; }
    }

    static DotStyle of(Event note) { return note.style().placement().dotStyle(); }

    double extent(int dots, double scale, double headScale) {
        return advance * Math.max(0, dots - 1) * scale + .4 * magnification * headScale;
    }

    static double restRight(Event note) {
        // Bravura rest ink widths, paired with the renderer's rest origin.
        return restWidth(note.restGlyph()) - Chord.restOrigin(note);
    }

    static double restWidth(int glyph) {
        return switch (glyph) {
            case 0xe4e0 -> 1.524;
            case 0xe4e1, 0xe4e2 -> .5;
            case 0xe4e3, 0xe4e4 -> 1.128;
            case 0xe4e5 -> 1.08;
            case 0xe4e6 -> .988;
            case 0xe4e7 -> 1.28;
            case 0xe4e8 -> 1.452;
            case 0xe4e9 -> 1.692;
            case 0xe4ea -> 1.94;
            case 0xe4eb -> 2.164;
            case 0xe4ec -> 2.416;
            case 0xe4ed -> 2.672;
            default -> 1.1;
        };
    }

    double glyphScale(Event note) { return note.headScale() * magnification; }
}
