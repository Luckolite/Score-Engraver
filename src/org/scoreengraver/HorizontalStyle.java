package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Authored horizontal spacing controls. Values are expressed in staff spaces. */
public record HorizontalStyle(double density, double noteDistance, double barNoteDistance, double minimumMeasureWidth,
                              double firstSystemIndent) {
    public HorizontalStyle(double density, double noteDistance, double barNoteDistance, double minimumMeasureWidth) {
        this(density, noteDistance, barNoteDistance, minimumMeasureWidth, 0);
    }
    static final HorizontalStyle DEFAULT = new HorizontalStyle(1, .35, 1.25, 0);

    public HorizontalStyle {
        if (!(density > 0 && Double.isFinite(density)) || !Double.isFinite(noteDistance + barNoteDistance + minimumMeasureWidth + firstSystemIndent)
                || noteDistance < 0 || barNoteDistance < 0 || minimumMeasureWidth < 0 || firstSystemIndent < 0)
            throw new IllegalArgumentException("Invalid horizontal spacing");
    }

    static HorizontalStyle musicXml(Element root) {
        boolean paper = false, explicitLeft = false;
        for (Element defaults : children(root, "defaults")) {
            paper |= has(defaults, "page-layout");
            explicitLeft |= leftMargin(defaults);
        }
        for (Element part : children(root, "part")) {
            var measures = children(part, "measure");
            if (!measures.isEmpty())
                for (Element print : children(measures.get(0), "print")) explicitLeft |= leftMargin(print);
        }
        double indent = !children(root, "part-list").isEmpty() && !explicitLeft ? 5 : 0;
        return !paper && indent == 0 ? DEFAULT
                : new HorizontalStyle(DEFAULT.density, DEFAULT.noteDistance, DEFAULT.barNoteDistance, paper ? 8 : 0, indent);
    }

    private static boolean leftMargin(Element source) {
        for (Element layout : children(source, "system-layout"))
            for (Element margins : children(layout, "system-margins"))
                if (has(margins, "left-margin")) return true;
        return false;
    }

    static HorizontalStyle nativeScore(Element styles) {
        var document = styles.getOwnerDocument().getDocumentElement();
        boolean saved = !text(document, "programVersion").isEmpty()
                || children(styles, "Style").stream().anyMatch(style -> has(style, "pageWidth") || has(style, "page-layout"));
        double defaultWidth = Paper.modernNativeDefaults(styles) && saved ? 8 : DEFAULT.minimumMeasureWidth;
        String version = document.getAttribute("version");
        double defaultIndent = saved && (version.startsWith("4.") || version.startsWith("3.")) ? 5 : 0;
        for (Element style : children(styles, "Style"))
            return new HorizontalStyle(setting(style, "spacingDensity", .1, Double.MAX_VALUE, DEFAULT.density),
                    setting(style, "minNoteDistance", 0, 8, DEFAULT.noteDistance),
                    setting(style, "barNoteDistance", 0, 16, DEFAULT.barNoteDistance),
                    setting(style, "minMeasureWidth", 0, 120, defaultWidth),
                    number(style, "enableIndentationOnFirstSystem", defaultIndent > 0 ? 1 : 0) == 0 ? 0
                            : setting(style, "firstSystemIndentationValue", 0, 120, 5));
        return defaultWidth == DEFAULT.minimumMeasureWidth && defaultIndent == 0 ? DEFAULT
                : new HorizontalStyle(DEFAULT.density, DEFAULT.noteDistance, DEFAULT.barNoteDistance, defaultWidth, defaultIndent);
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
