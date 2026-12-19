package org.scoreengraver;

import org.w3c.dom.Element;

/** MusicXML permits up to three parallel rules for each text decoration. */
public record TextDecoration(int underline, int overline, int strike) {
    public static final TextDecoration NONE = new TextDecoration(0, 0, 0);

    public TextDecoration {
        if (underline < 0 || underline > 3 || overline < 0 || overline > 3 || strike < 0 || strike > 3)
            throw new IllegalArgumentException("Invalid text decoration count");
    }

    boolean visible() { return underline != 0 || overline != 0 || strike != 0; }

    static TextDecoration musicXml(Element item) {
        int u = count(item, "underline"), o = count(item, "overline"), s = count(item, "line-through");
        return u == 0 && o == 0 && s == 0 ? NONE : new TextDecoration(u, o, s);
    }

    static TextDecoration nativeFlags(int flags) {
        return (flags & 12) == 0 ? NONE : new TextDecoration((flags & 4) == 0 ? 0 : 1, 0, (flags & 8) == 0 ? 0 : 1);
    }

    private static int count(Element item, String attribute) {
        if (!item.hasAttribute(attribute)) return 0;
        try {
            int value = Integer.parseInt(item.getAttribute(attribute).strip());
            return value >= 0 && value <= 3 ? value : 0;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    TextDecoration withTag(String tag) {
        return switch (tag) {
            case "u" -> new TextDecoration(Math.max(1, underline), overline, strike);
            case "s", "strike" -> new TextDecoration(underline, overline, Math.max(1, strike));
            default -> this;
        };
    }
}
