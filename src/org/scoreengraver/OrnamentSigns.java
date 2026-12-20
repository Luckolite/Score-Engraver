package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import static org.scoreengraver.Scene.*;

/** Auxiliary accidentals are positioned relative to an ornament, independent of the written pitch. */
public record OrnamentSigns(List<Sign> signs) {
    public record Sign(Accidental accidental, boolean below) {}
    static final OrnamentSigns NONE = new OrnamentSigns(List.of());
    static final double SIZE = .65;

    public OrnamentSigns {
        signs = List.copyOf(signs);
    }

    // Only immediately following accidentals modify this ornament. One group
    // may contain several ornaments, each with its own upper and lower signs.
    static OrnamentSigns following(Element... ornaments) {
        ArrayList<Sign> found = null;
        for (Element ornament : ornaments) {
            if (ornament == null) continue;
            for (Node node = ornament.getNextSibling(); node != null; node = node.getNextSibling()) {
                if (!(node instanceof Element mark)) continue;
                if (!mark.getTagName().equals("accidental-mark")) break;
                if ("no".equals(mark.getAttribute("print-object"))) continue;
                var sign = Accidental.explicit(mark.getTextContent().strip());
                if (sign.code() == 0) continue;
                if (found == null) found = new ArrayList<>();
                found.add(new Sign(sign, "below".equals(mark.getAttribute("placement"))));
            }
        }
        return found == null ? NONE : new OrnamentSigns(found);
    }

    static String standalone(Element mark) {
        String side = mark.getAttribute("placement");
        String prefix = "below".equals(side) ? "|-" : "|+";
        return Articulations.placed("accidental-mark" + prefix + mark.getTextContent().strip(), side);
    }

    // Chord marks use a compact string key so identical signs on multiple
    // tones of one chord print once. Keep the accidentals with their mark.
    String attach(String name) {
        if (signs.isEmpty()) return name;
        var result = new StringBuilder(name);
        for (Sign s : signs) result.append(s.below ? "|-" : "|+").append(s.accidental.name());
        return result.toString();
    }

    static OrnamentSigns parse(String value, int start) {
        if (start < 0) return NONE;
        var found = new ArrayList<Sign>();
        for (String part : value.substring(start + 1).split("\\|")) {
            if (part.length() < 2) continue;
            var sign = Accidental.explicit(part.substring(1));
            if (sign.code() != 0) found.add(new Sign(sign, part.charAt(0) == '-'));
        }
        return new OrnamentSigns(found);
    }

    double width() {
        double width = 0;
        for (Sign s : signs) width = Math.max(width, s.accidental.width() * SIZE);
        return width;
    }

    double depth(boolean below) {
        return signs.isEmpty() ? 0 : stack(null, 0, 0, below);
    }

    void draw(List<Ink> ink, double center, double top, double bottom) {
        if (signs.isEmpty()) return;
        stack(ink, center, top, false);
        stack(ink, center, bottom, true);
    }

    private double stack(List<Ink> ink, double center, double edge, boolean below) {
        double depth = 0;
        for (Sign sign : signs) {
            if (sign.below != below) continue;
            var accidental = sign.accidental;
            var glyph = new Glyph(accidental.code(), 0, 0, SIZE, true);
            double up = glyph.reach(-1), down = glyph.reach(1);
            depth += .2;
            if (ink != null) accidental.draw(ink, center - accidental.width() * SIZE / 2,
                    below ? edge + depth + up : edge - depth - down, SIZE);
            depth += up + down;
        }
        return depth;
    }
}
