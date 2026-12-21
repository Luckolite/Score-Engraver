package org.scoreengraver;

import org.w3c.dom.Element;
import java.util.HashSet;
import java.util.Set;
import org.scoreengraver.HarmonyStructure.Typography;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Relative sizing keeps letter, numeral and number-chart defaults independent. */
record HarmonyFonts(TextStyle chord, TextStyle alternate, TextStyle roman, TextStyle nashville, Typography typography,
                    boolean musicalParentheses, boolean stackModifiers, double stackedModifierScale, double bassScale, boolean staggerBass,
                    HarmonyStructure.Divider divider, HarmonyStructure.JazzStyle jazzStyle, Set<String> fixedFonts) {
    HarmonyFonts { fixedFonts = Set.copyOf(fixedFonts); }
    static final TextStyle BASE = TextStyle.standard(Mark.HARMONY);
    // Native number and Roman chart defaults are 12pt on the same 10pt chord scale.
    private static final TextStyle ROMAN = BASE.withSize(BASE.size() * 1.2).withFamilies(java.util.List.of("Campania", "serif"));
    private static final TextStyle NASHVILLE = ROMAN.withFamilies(java.util.List.of("Edwin", "serif"));
    static final HarmonyFonts DEFAULT = defaults(BASE, Typography.STANDARD);
    private static final HarmonyFonts MODERN_DEFAULT = defaults(BASE.withFamilies(java.util.List.of("Edwin", "serif")), Typography.NATIVE_STANDARD);

    private static TextStyle letterBase(String version) {
        return version.startsWith("3.") ? BASE.withSize(BASE.size() * 1.1) : BASE;
    }

    private static HarmonyFonts defaults(TextStyle chord, Typography typography) {
        return new HarmonyFonts(chord, chord.withFlags(false, true), ROMAN, NASHVILLE, typography, false, false,
                .75, 1, false, HarmonyStructure.Divider.NATIVE, HarmonyStructure.JazzStyle.STANDARD, Set.of());
    }

    static HarmonyFonts forVersion(String version) {
        if (version.startsWith("4.")) return MODERN_DEFAULT;
        TextStyle chord = letterBase(version);
        return chord == BASE ? DEFAULT : defaults(chord, Typography.STANDARD);
    }

    static HarmonyFonts read(Element style, String version) {
        String description = text(style, "chordDescriptionFile").replace('\\', '/');
        String file = description.substring(description.lastIndexOf('/') + 1);
        Typography typography = switch (file) {
            case "chords_std.xml" -> Typography.NATIVE_STANDARD;
            case "chords_jazz.xml" -> Typography.JAZZ;
            case "" -> version.startsWith("4.") ? Typography.NATIVE_STANDARD : Typography.STANDARD;
            default -> Typography.STANDARD;
        };
        TextStyle base = letterBase(version);
        TextStyle chord = switch (typography) {
            case NATIVE_STANDARD, NATIVE_CHART_TEXT -> base.withFamilies(java.util.List.of("Edwin", "serif"));
            case JAZZ -> base.withFamilies(java.util.List.of("MuseJazz Text", "cursive", "Comic Sans MS", "sans-serif"));
            case STANDARD, NATIVE_ROMAN -> base;
        };
        double stackedSize = decimal(style, "chordStackedModifierMag", .75);
        // The native standard preset fixes stacked modifiers at three-quarter size.
        if (typography == Typography.NATIVE_STANDARD && !"custom".equals(text(style, "chordStyle"))) stackedSize = .75;
        if (!(stackedSize > .1 && stackedSize <= 2 && Double.isFinite(stackedSize))) stackedSize = .75;
        Set<String> fixed = new HashSet<>();
        for (String prefix : java.util.List.of("chordSymbolA", "chordSymbolB", "romanNumeral", "nashvilleNumber"))
            if (number(style, prefix + "FontSpatiumDependent", 1) == 0) fixed.add(prefix);
        return new HarmonyFonts(read(style, "chordSymbolA", chord), read(style, "chordSymbolB", chord.withFlags(false, true)),
                read(style, "romanNumeral", ROMAN), read(style, "nashvilleNumber", NASHVILLE), typography,
                number(style, "harmonyParenUseSmuflSym", 0) != 0, number(style, "verticallyStackModifiers", 0) != 0, stackedSize,
                bassScale(decimal(style, "chordBassNoteScale", 1), 1), number(style, "chordBassNoteStagger", 0) != 0,
                HarmonyStructure.Divider.nativeStyle(decimal(style, "polychordDividerThickness", .11),
                        decimal(style, "polychordDividerSpacing", .4)), jazzStyle(style, typography), fixed);
    }

    private static TextStyle read(Element item, String prefix, TextStyle inherited) {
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
                points == 0 ? inherited.size() : BASE.size() * (points / 10), frame,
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

    Typography typography(Element item, TextStyle style) {
        String type = prefix(item);
        if (type.equals("nashvilleNumber")) return Typography.NATIVE_CHART_TEXT;
        // Campania supplies compact harmonic figures. Ordinary text fonts print
        // the authored Roman spelling without that font's ligature arrangement.
        if (type.equals("romanNumeral")) return !style.families().isEmpty()
                && !style.families().get(0).equalsIgnoreCase("Campania") ? Typography.NATIVE_CHART_TEXT : Typography.NATIVE_ROMAN;
        return type.startsWith("chordSymbol") ? typography : Typography.STANDARD;
    }

    java.util.List<DegreeStack> stacks(Element item, String root, String suffix) {
        if (!stackModifiers || !prefix(item).startsWith("chordSymbol") || number(item, "harmonyDoNotStackModifiers", 0) != 0)
            return java.util.List.of();
        return NativeChordModifiers.stacks(root, suffix, stackedModifierScale);
    }

    private static HarmonyStructure.JazzStyle jazzStyle(Element style, Typography typography) {
        if (typography != Typography.JAZZ) return HarmonyStructure.JazzStyle.STANDARD;
        return new HarmonyStructure.JazzStyle(bassScale(decimal(style, "chordExtensionMag", 1), 1),
                finite(decimal(style, "chordExtensionAdjust", 0)), bassScale(decimal(style, "chordModifierMag", 1), 1),
                finite(decimal(style, "chordModifierAdjust", 0)));
    }

    private static double finite(double value) { return Double.isFinite(value) ? value : 0; }

    private static double bassScale(double value, double fallback) {
        return value > .05 && value <= 3 && Double.isFinite(value) ? value : fallback;
    }

    HarmonyStructure.NativeBass bass(Element item) {
        return prefix(item).startsWith("chordSymbol")
                ? new HarmonyStructure.NativeBass(bassScale(decimal(item, "harmonyBassScale", bassScale), bassScale), staggerBass)
                : HarmonyStructure.NativeBass.STANDARD;
    }

    boolean fixedFont(Element item) {
        var staff = StyledText.NativeScale.Scope.STAFF;
        var physical = StyledText.NativeScale.Scope.PHYSICAL;
        return NativeTextSizing.localScope(item, fixedFonts.contains(prefix(item)) ? physical : staff, staff) == physical;
    }

    TextStyle forItem(Element item) {
        return switch (prefix(item)) {
            case "romanNumeral" -> read(item, "", roman);
            case "nashvilleNumber" -> read(item, "", nashville);
            case "chordSymbolB" -> read(item, "", alternate);
            default -> read(item, "", chord);
        };
    }

    static TextStyle musicXml(Element harmony) { return musicXml(harmony, BASE); }

    static boolean hasXmlStyle(Element item) {
        return item.hasAttribute("font-weight") || item.hasAttribute("font-style") || item.hasAttribute("font-size")
                || item.hasAttribute("font-family") || item.hasAttribute("color");
    }

    static TextStyle musicXml(Element harmony, TextStyle inherited) {
        boolean bold = harmony.hasAttribute("font-weight") ? "bold".equals(harmony.getAttribute("font-weight")) : inherited.bold();
        boolean italic = harmony.hasAttribute("font-style") ? "italic".equals(harmony.getAttribute("font-style")) : inherited.italic();
        String size = harmony.getAttribute("font-size");
        // MusicXML css-font-size ratios use the default root as medium.
        double ratio = switch (size) {
            case "xx-small" -> .6;
            case "x-small" -> .75;
            case "small" -> 8.0 / 9;
            case "" -> scale(inherited);
            case "medium" -> 1;
            case "large" -> 1.2;
            case "x-large" -> 1.5;
            case "xx-large" -> 2;
            default -> TextMetrics.staffSize(size, HarmonyLayout.ROOT_SIZE * scale(inherited)) / HarmonyLayout.ROOT_SIZE;
        };
        double points = size.isEmpty() ? inherited.size() : BASE.size() * ratio;
        var style = points == inherited.size() && bold == inherited.bold() && italic == inherited.italic() ? inherited
                : new TextStyle(bold, italic, points, inherited.enclosure(), inherited.families(), inherited.decoration(), inherited.argb());
        var families = TextFonts.parse(harmony.getAttribute("font-family"));
        if (!families.isEmpty()) style = style.withFamilies(families);
        int color = NoteColors.color(harmony, style.argb());
        return color == style.argb() ? style : style.withColor(color);
    }

    static double scale(TextStyle style) { return style.size() / BASE.size(); }
}
