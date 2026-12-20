package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Relative sizing keeps letter, numeral and number-chart defaults independent. */
record HarmonyFonts(TextStyle chord, TextStyle alternate, TextStyle roman, TextStyle nashville) {
    static final TextStyle BASE = TextStyle.standard(Mark.HARMONY);
    static final HarmonyFonts DEFAULT = new HarmonyFonts(BASE, BASE, BASE, BASE);

    static HarmonyFonts read(Element style) {
        return new HarmonyFonts(read(style, "chordSymbolA", 10, BASE), read(style, "chordSymbolB", 10, BASE),
                read(style, "romanNumeral", 12, BASE), read(style, "nashvilleNumber", 12, BASE));
    }

    private static TextStyle read(Element item, String prefix, double standard, TextStyle inherited) {
        boolean local = prefix.isEmpty();
        double points = TextMetrics.points(text(item, local ? "size" : prefix + "FontSize"), 0);
        int flags = number(item, local ? "fontStyle" : prefix + "FontStyle", -1);
        var face = TextFonts.parse(text(item, local ? "family" : prefix + "FontFace"));
        var frame = Enclosure.nativeFrame(item, local ? "frame" : prefix + "Frame", inherited.enclosure());
        int color = NoteColors.nativeColor(item, local ? "color" : prefix + "Color", inherited.argb());
        if (points == 0 && flags < 0 && face.isEmpty() && frame.equals(inherited.enclosure())
                && color == inherited.argb()) return inherited;
        return new TextStyle(flags < 0 ? inherited.bold() : (flags & 1) != 0,
                flags < 0 ? inherited.italic() : (flags & 2) != 0,
                points == 0 ? inherited.size() : BASE.size() * (points / standard), frame,
                face.isEmpty() ? inherited.families() : face,
                flags < 0 ? inherited.decoration() : TextDecoration.nativeFlags(flags), color);
    }

    static String prefix(Element item) {
        return switch (text(item, "harmonyType")) {
            case "1" -> "romanNumeral";
            case "2" -> "nashvilleNumber";
            default -> "Chord Symbol (Alternate)".equals(text(item, "style")) ? "chordSymbolB" : "chordSymbolA";
        };
    }

    TextStyle forItem(Element item) {
        return switch (prefix(item)) {
            case "romanNumeral" -> read(item, "", 12, roman);
            case "nashvilleNumber" -> read(item, "", 12, nashville);
            case "chordSymbolB" -> read(item, "", 10, alternate);
            default -> read(item, "", 10, chord);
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
        if (!families.isEmpty()) style = style.withFamilies(families);
        int color = NoteColors.color(harmony, style.argb());
        return color == style.argb() ? style : style.withColor(color);
    }

    static double scale(TextStyle style) { return style.size() / BASE.size(); }
}
