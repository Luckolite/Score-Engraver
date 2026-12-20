package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Relative sizing keeps letter, numeral and number-chart defaults independent. */
record HarmonyFonts(TextStyle chord, TextStyle roman, TextStyle nashville) {
    static final TextStyle BASE = TextStyle.standard(Mark.HARMONY);
    static final HarmonyFonts DEFAULT = new HarmonyFonts(BASE, BASE, BASE);

    static HarmonyFonts read(Element style) {
        return new HarmonyFonts(read(style, "chordSymbolA", 10),
                read(style, "romanNumeral", 12), read(style, "nashvilleNumber", 12));
    }

    private static TextStyle read(Element style, String prefix, double standard) {
        double points = TextMetrics.points(text(style, prefix + "FontSize"), standard);
        int flags = number(style, prefix + "FontStyle", 0);
        if (points == standard && (flags & 3) == 0) return BASE;
        return new TextStyle((flags & 1) != 0, (flags & 2) != 0, BASE.size() * (points / standard));
    }

    TextStyle forItem(Element item) {
        return switch (text(item, "harmonyType")) {
            case "1" -> roman;
            case "2" -> nashville;
            default -> chord;
        };
    }

    static double scale(TextStyle style) { return style.size() / BASE.size(); }
}
