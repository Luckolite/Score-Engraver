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
        var face = TextFonts.parse(text(style, prefix + "FontFace"));
        var result = points == standard && (flags & 3) == 0 ? BASE
                : new TextStyle((flags & 1) != 0, (flags & 2) != 0, BASE.size() * (points / standard));
        return face.isEmpty() ? result : result.withFamilies(face);
    }

    TextStyle forItem(Element item) {
        return switch (text(item, "harmonyType")) {
            case "1" -> roman;
            case "2" -> nashville;
            default -> chord;
        };
    }

    static TextStyle musicXml(Element harmony) {
        boolean bold = "bold".equals(harmony.getAttribute("font-weight"));
        boolean italic = "italic".equals(harmony.getAttribute("font-style"));
        String size = harmony.getAttribute("font-size");
        // MusicXML css-font-size ratios use the default root as medium.
        double ratio = switch (size) {
            case "xx-small" -> .6;
            case "x-small" -> .75;
            case "small" -> 8.0 / 9;
            case "", "medium" -> 1;
            case "large" -> 1.2;
            case "x-large" -> 1.5;
            case "xx-large" -> 2;
            default -> TextMetrics.staffSize(size, HarmonyLayout.ROOT_SIZE) / HarmonyLayout.ROOT_SIZE;
        };
        var style = ratio == 1 && !bold && !italic ? BASE : new TextStyle(bold, italic, BASE.size() * ratio);
        var families = TextFonts.parse(harmony.getAttribute("font-family"));
        return families.isEmpty() ? style : style.withFamilies(families);
    }

    static double scale(TextStyle style) { return style.size() / BASE.size(); }
}
