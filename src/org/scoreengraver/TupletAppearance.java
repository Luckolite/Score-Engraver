package org.scoreengraver;

import org.w3c.dom.Element;

/** Independent appearance of the notation bracket and its displayed ratio. */
public record TupletAppearance(int color, int numberColor, double numberScale, boolean curved,
                               boolean bold, boolean italic, LabelPlacement position) {
    static final TupletAppearance DEFAULT = new TupletAppearance(NoteColors.BLACK, NoteColors.BLACK, 1,
            false, true, true, LabelPlacement.AUTO);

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
                bold, italic, LabelPlacement.musicXml(item));
    }

    private static boolean font(Element item, Element number, String name, String enabled) {
        String value = number == null ? "" : number.getAttribute(name);
        if (value.isBlank()) value = item.getAttribute(name);
        return value.isBlank() || value.equals(enabled);
    }

    static TupletAppearance nativeScore(Element item) {
        int color = NoteColors.nativeColor(item, NoteColors.BLACK);
        Element number = Xml.children(item, "Number").stream().findFirst().orElse(null);
        var font = new Score.TextStyle(true, true, 1.85).withColor(color);
        if (number != null) font = NativeText.font(number, "", font, false);
        return new TupletAppearance(color, font.argb(), font.size() / 1.85, false, font.bold(), font.italic(),
                LabelPlacement.nativeItem(item));
    }
}
