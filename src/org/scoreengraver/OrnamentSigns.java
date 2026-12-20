package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import static org.scoreengraver.Scene.*;

/** Auxiliary accidentals are positioned relative to an ornament, independent of the written pitch. */
public record OrnamentSigns(List<Sign> signs) {
    public record Sign(Accidental accidental, boolean below, int argb) {
        public Sign(Accidental accidental, boolean below) { this(accidental, below, NoteColors.BLACK); }
    }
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
                var sign = written(mark);
                if (sign.code() == 0) continue;
                if (found == null) found = new ArrayList<>();
                found.add(new Sign(sign, "below".equals(mark.getAttribute("placement")), NoteColors.color(mark, NoteColors.BLACK)));
            }
        }
        return found == null ? NONE : new OrnamentSigns(found);
    }

    static String standalone(Element mark) {
        String side = mark.getAttribute("placement");
        String prefix = "below".equals(side) ? "|-" : "|+";
        return Articulations.placed("accidental-mark" + prefix + key(written(mark), NoteColors.color(mark, NoteColors.BLACK)), side);
    }

    // Chord marks use a compact string key so identical signs on multiple
    // tones of one chord print once. Keep the accidentals with their mark.
    String attach(String name) {
        if (signs.isEmpty()) return name;
        var result = new StringBuilder(name);
        for (Sign s : signs) result.append(s.below ? "|-" : "|+").append(key(s.accidental, s.argb));
        return result.toString();
    }

    static OrnamentSigns parse(String value, int start) {
        if (start < 0) return NONE;
        var found = new ArrayList<Sign>();
        for (String part : value.substring(start + 1).split("\\|")) {
            if (part.length() < 2) continue;
            var appearance = MarkAppearance.read(part.substring(1));
            var sign = decoded(appearance);
            if (sign.code() != 0) found.add(new Sign(sign, part.charAt(0) == '-', appearance.argb()));
        }
        return new OrnamentSigns(found);
    }

    private static Accidental written(Element mark) {
        double normal = SIZE;
        String size = mark.getAttribute("size");
        if (!size.isBlank()) {
            var appearance = NoteSize.Appearance.read(mark.getOwnerDocument().getDocumentElement());
            normal = switch (size) {
                case "full" -> 1;
                case "cue" -> appearance.cue().chord();
                case "grace-cue" -> appearance.graceCue();
                case "large" -> appearance.large().chord();
                default -> SIZE;
            };
        }
        double magnification = Math.min(4, normal / SIZE * MarkAppearance.fontScale(mark, normal));
        return new Accidental(Accidental.xmlName(mark), Accidental.xmlDisplay(mark), 0, magnification, NoteOffsets.relative(mark));
    }

    private static String key(Accidental accidental, int color) {
        String name = accidental.name();
        name = switch (accidental.display()) {
            case ROUND -> "(" + name + ")";
            case SQUARE -> "[" + name + "]";
            default -> name;
        };
        var offset = accidental.offset();
        var position = offset.equals(Score.Offset.ZERO) ? LabelPlacement.AUTO
                : new LabelPlacement(null, null, offset.x(), offset.y(), null, LabelPlacement.Vertical.BASELINE);
        return MarkAppearance.write(name, color, accidental.magnification(), position);
    }

    private static Accidental decoded(MarkAppearance appearance) {
        String name = appearance.name();
        var display = Accidental.Display.PLAIN;
        if (name.startsWith("(") && name.endsWith(")")) display = Accidental.Display.ROUND;
        else if (name.startsWith("[") && name.endsWith("]")) display = Accidental.Display.SQUARE;
        if (display != Accidental.Display.PLAIN) name = name.substring(1, name.length() - 1);
        return new Accidental(name, display, 0, appearance.scale(),
                new Score.Offset(appearance.position().x(), appearance.position().y()));
    }

    double width() {
        double width = 0;
        for (Sign s : signs) width = Math.max(width, s.accidental.width() * SIZE + 2 * Math.abs(s.accidental.offset().x()));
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
            var glyph = new Glyph(accidental.code(), 0, 0, SIZE * accidental.magnification(), true);
            double up = glyph.reach(-1), down = glyph.reach(1);
            double enclosure = switch (accidental.display()) {
                case ROUND -> glyph.scale();
                case SQUARE -> .76 * glyph.scale();
                default -> 0;
            };
            up = Math.max(up, enclosure);
            down = Math.max(down, enclosure);
            depth += .2;
            int side = below ? 1 : -1;
            double outward = side * accidental.offset().y();
            // Authored spacing may extend the stack. Keep inwards offsets from crossing its preceding sign.
            double correction = side * Math.max(0, -outward);
            if (ink != null) accidental.draw(ink, center - accidental.width() * SIZE / 2,
                    (below ? edge + depth + up : edge - depth - down) + correction, SIZE, sign.argb);
            depth += up + down + Math.max(0, outward);
        }
        return depth;
    }
}
