package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Defaults are in staff spaces; MusicXML line-width values are in tenths. */
final class StemWidths {
    private StemWidths() {}
    static final double STANDARD = .12;
    static final double NATIVE_MODERN = .10;
    static final double NATIVE_LEGACY = .13;

    static double nativeScore(Element styles, String version) {
        double fallback = version.startsWith("2.") ? NATIVE_LEGACY
                : version.startsWith("4.") ? NATIVE_MODERN : STANDARD;
        for (Element style : children(styles, "Style")) {
            try {
                double width = decimal(style, "stemWidth", fallback);
                if (valid(width)) return width;
            } catch (NumberFormatException ignored) { }
        }
        return fallback;
    }

    static double musicXml(Element root) {
        return appearanceWidth(root, "stem", STANDARD);
    }

    static boolean valid(double width) { return width > 0 && Double.isFinite(width); }
}
