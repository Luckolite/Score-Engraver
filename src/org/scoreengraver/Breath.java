package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

/** Short pauses are printed at the release of the preceding note, without adding score time. */
enum Breath {
    COMMA("comma", "breathMarkComma", 0xe4ce, .61, 1.01),
    TICK("tick", "breathMarkTick", 0xe4cf, 2, 2.01),
    UPBOW("upbow", "breathMarkUpbow", 0xe4d0, 1, 1.98),
    SALZEDO("salzedo", "breathMarkSalzedo", 0xe4d5, 2.12, 1.74),
    NORMAL("normal", "caesura", 0xe4d1, 1.54, 2.13),
    THICK("thick", "caesuraThick", 0xe4d2, 2.66, 2.13),
    SHORT("short", "caesuraShort", 0xe4d3, .75, 2.14),
    CURVED("curved", "caesuraCurved", 0xe4d4, 1.5, 2.12);

    final String xml, symbol;
    final int code;
    final double width, height;

    Breath(String xml, String symbol, int code, double width, double height) {
        this.xml = xml;
        this.symbol = symbol;
        this.code = code;
        this.width = width;
        this.height = height;
    }

    static Breath from(Direction d) {
        for (Breath b : values()) if (b.symbol.equals(d.value())) return b;
        return COMMA;
    }

    static Direction musicXml(Element item, Time release) {
        boolean cut = item.getTagName().equals("caesura");
        Breath shape = cut ? NORMAL : COMMA;
        String text = item.getTextContent().strip();
        for (Breath b : values()) if (b.caesura() == cut && b.xml.equals(text)) shape = b;
        return new Direction(release, Mark.BREATH, shape.symbol, item.getAttribute("placement").equals("below"));
    }

    private boolean caesura() { return code >= 0xe4d1 && code <= 0xe4d4; }

    void draw(List<Ink> ink, List<Expressions.Range> ranges, double center, boolean below, double top, double staffHeight) {
        double x = center - width / 2;
        // Caesuras straddle the outside rule. Breaths sit just outside it.
        double rule = below ? top + staffHeight : top;
        double y = rule + (below ? 1 : -1) * (caesura() ? 0 : .5 + height / 2);
        for (var range : ranges) {
            if (!range.intersects(x - .15, x + width + .15)) continue;
            if (below) y = Math.max(y, range.bottom() + .35 + height / 2);
            else y = Math.min(y, range.top() - .35 - height / 2);
        }
        ink.add(new Glyph(code, x, y + height / 2, 1));
        ranges.add(new Expressions.Range(x, x + width, y - height / 2, y + height / 2));
    }
}
