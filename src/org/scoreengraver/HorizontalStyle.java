package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Authored horizontal spacing controls. Values are expressed in staff spaces. */
public record HorizontalStyle(double density, double noteDistance, double barNoteDistance, double minimumMeasureWidth) {
    static final HorizontalStyle DEFAULT = new HorizontalStyle(1, .35, 1.25, 0);

    public HorizontalStyle {
        if (!(density > 0 && density <= 1) || !Double.isFinite(noteDistance + barNoteDistance + minimumMeasureWidth)
                || noteDistance < 0 || barNoteDistance < 0 || minimumMeasureWidth < 0)
            throw new IllegalArgumentException("Invalid horizontal spacing");
    }

    static HorizontalStyle musicXml(Element root) {
        for (Element defaults : children(root, "defaults"))
            if (has(defaults, "page-layout"))
                return new HorizontalStyle(DEFAULT.density, DEFAULT.noteDistance, DEFAULT.barNoteDistance, 8);
        return DEFAULT;
    }

    static HorizontalStyle nativeScore(Element styles) {
        var document = styles.getOwnerDocument().getDocumentElement();
        boolean saved = !text(document, "programVersion").isEmpty()
                || children(styles, "Style").stream().anyMatch(style -> has(style, "pageWidth") || has(style, "page-layout"));
        double defaultWidth = Paper.modernNativeDefaults(styles) && saved ? 8 : DEFAULT.minimumMeasureWidth;
        for (Element style : children(styles, "Style"))
            return new HorizontalStyle(setting(style, "spacingDensity", .1, 1, DEFAULT.density),
                    setting(style, "minNoteDistance", 0, 8, DEFAULT.noteDistance),
                    setting(style, "barNoteDistance", 0, 16, DEFAULT.barNoteDistance),
                    setting(style, "minMeasureWidth", 0, 120, defaultWidth));
        return defaultWidth == DEFAULT.minimumMeasureWidth ? DEFAULT
                : new HorizontalStyle(DEFAULT.density, DEFAULT.noteDistance, DEFAULT.barNoteDistance, defaultWidth);
    }

    private static double setting(Element style, String key, double min, double max, double fallback) {
        double raw = decimal(style, key, fallback);
        return Double.isFinite(raw) ? Math.max(min, Math.min(max, raw)) : fallback;
    }

    double initialAttack(double normal) {
        return Math.max(.8, normal + barNoteDistance - DEFAULT.barNoteDistance);
    }

    double noteClearance(double pulse) {
        // The model already reserves two spaces between ordinary short attacks.
        // Add the authored clearance only when the requested head plus gap exceeds that.
        return Math.max(0, 1.3 + noteDistance - Math.max(2, pulse));
    }

}
