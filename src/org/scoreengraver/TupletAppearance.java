package org.scoreengraver;

import org.w3c.dom.Element;
import java.util.List;

/** Independent appearance of the notation bracket and its displayed ratio. */
public record TupletAppearance(int color, int numberColor, double numberScale, boolean curved,
                               boolean bold, boolean italic, LabelPlacement position,
                               double bracketWidth, double hookHeight, List<String> families, TupletGeometry geometry, double symbolScale) {
    public TupletAppearance(int color, int numberColor, double numberScale, boolean curved,
                            boolean bold, boolean italic, LabelPlacement position) {
        this(color, numberColor, numberScale, curved, bold, italic, position, .12, .65, List.of());
    }
    public TupletAppearance(int color, int numberColor, double numberScale, boolean curved, boolean bold,
                            boolean italic, LabelPlacement position, double bracketWidth, double hookHeight,
                            List<String> families) {
        this(color, numberColor, numberScale, curved, bold, italic, position, bracketWidth, hookHeight, families, null);
    }
    public TupletAppearance(int color, int numberColor, double numberScale, boolean curved, boolean bold,
                            boolean italic, LabelPlacement position, double bracketWidth, double hookHeight,
                            List<String> families, TupletGeometry geometry) {
        this(color, numberColor, numberScale, curved, bold, italic, position, bracketWidth, hookHeight, families, geometry, 0);
    }
    public TupletAppearance { families = List.copyOf(families); }
    static final TupletAppearance DEFAULT = new TupletAppearance(NoteColors.BLACK, NoteColors.BLACK, 1,
            false, true, true, LabelPlacement.AUTO);

    TupletAppearance scaled(double factor) {
        if (factor == 1) return this;
        return new TupletAppearance(color, numberColor, numberScale * factor, curved, bold, italic, position,
                bracketWidth * factor, hookHeight * factor, families, geometry, symbolScale * factor);
    }

    static TupletAppearance musicXml(Element item) {
        int color = NoteColors.color(item, NoteColors.BLACK);
        Element actual = Xml.children(item, "tuplet-actual").stream().findFirst().orElse(null);
        Element number = actual == null ? null : Xml.children(actual, "tuplet-number").stream().findFirst().orElse(null);
        int numberColor = number == null ? color : NoteColors.color(number, color);
        Element styled = number != null && number.hasAttribute("font-size") ? number : item;
        // Tuplet digits are normally 1.85 staff spaces in the engraving typeface.
        double size = MarkAppearance.fontScale(styled, 1.85 / 4);
        boolean bold = font(item, number, "font-weight", "bold");
        boolean italic = font(item, number, "font-style", "italic");
        return new TupletAppearance(color, numberColor, size, "curved".equals(item.getAttribute("line-shape")),
                bold, italic, LabelPlacement.musicXml(item), .12, .65,
                TextFonts.parse(number != null && number.hasAttribute("font-family") ? number.getAttribute("font-family")
                        : item.getAttribute("font-family")));
    }

    private static boolean font(Element item, Element number, String name, String enabled) {
        String value = number == null ? "" : number.getAttribute(name);
        if (value.isBlank()) value = item.getAttribute(name);
        return value.isBlank() || value.equals(enabled);
    }

    record Native(TupletAppearance appearance, String bracket, String direction, String numberType) {
        static final Native STANDARD = new Native(DEFAULT, "0", "0", "0");
        static final Native MODERN = new Native(new TupletAppearance(NoteColors.BLACK, NoteColors.BLACK,
                1.8 / 1.85, false, false, true, LabelPlacement.AUTO, .1, .75, List.of("Edwin"), TupletGeometry.NATIVE), "0", "0", "0");

        static Native read(Element styles, boolean savedModern) {
            Native fallback = savedModern ? MODERN : STANDARD;
            var style = Xml.children(styles, "Style").stream().findFirst().orElse(null);
            if (style == null) return fallback;
            var a = fallback.appearance;
            var font = NativeText.font(style, "tupletFont", new Score.TextStyle(a.bold, a.italic, 1.85 * a.numberScale)
                    .withFamilies(a.families).withColor(a.numberColor), false);
            int color = NoteColors.nativeColor(style, "tupletColor", a.color);
            double width = positive(Xml.decimal(style, "tupletBracketWidth", a.bracketWidth), a.bracketWidth, false);
            double hook = positive(Xml.decimal(style, "tupletBracketHookHeight", a.hookHeight), a.hookHeight, true);
            return new Native(new TupletAppearance(color, font.argb(), font.size() / 1.85, false,
                    font.bold(), font.italic(), LabelPlacement.AUTO, width, hook, font.families(),
                    TupletGeometry.read(style, a.geometry),
                    List.of("1", "true").contains(Xml.text(style, "tupletUseSymbols")) ? 1 : 0),
                    Xml.text(style, "tupletBracketType", fallback.bracket), Xml.text(style, "tupletDirection", fallback.direction),
                    Xml.text(style, "tupletNumberType", fallback.numberType));
        }

        private static double positive(double value, double fallback, boolean allowZero) {
            return Double.isFinite(value) && (value > 0 || allowZero && value == 0) ? value : fallback;
        }
    }

    static TupletAppearance nativeScore(Element item, Native defaults) {
        var appearance = defaults.appearance;
        int color = NoteColors.nativeColor(item, appearance.color);
        Element number = Xml.children(item, "Number").stream().findFirst().orElse(null);
        var font = new Score.TextStyle(appearance.bold, appearance.italic, appearance.numberScale * 1.85)
                .withFamilies(appearance.families).withColor(NoteColors.nativeColor(item, appearance.numberColor));
        if (number != null) font = NativeText.font(number, "", font, false);
        return new TupletAppearance(color, font.argb(), font.size() / 1.85, false, font.bold(), font.italic(),
                LabelPlacement.nativeItem(item), appearance.bracketWidth, appearance.hookHeight, font.families(), appearance.geometry, appearance.symbolScale);
    }
}
