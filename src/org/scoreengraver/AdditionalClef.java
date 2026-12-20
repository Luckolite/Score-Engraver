package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.tenths;

/** A local cue sign. Its position is independent of the active pitch reference. */
public record AdditionalClef(int code, double size, double offsetX, double offsetY, boolean afterBarline) {
    public AdditionalClef {
        if (!(size > 0 && size <= 4) || !Double.isFinite(offsetX) || !Double.isFinite(offsetY))
            throw new IllegalArgumentException("Invalid additional clef");
    }

    static AdditionalClef musicXml(Element item, Score.Clef sign, NoteSize.Appearance appearance) {
        double size = switch (item.getAttribute("size")) {
            case "cue" -> appearance.cue().chord();
            case "grace-cue" -> appearance.graceCue();
            case "large" -> appearance.large().chord();
            default -> 1;
        };
        Double baseline = tenths(item, "default-y");
        double y = baseline == null ? 5 - sign.line() : -baseline;
        return new AdditionalClef(sign.glyph(), size, delta(item, "relative-x"), y - delta(item, "relative-y"),
                "yes".equals(item.getAttribute("after-barline")));
    }

    private static double delta(Element item, String name) {
        Double distance = tenths(item, name);
        return distance == null ? 0 : distance;
    }

    Scene.Glyph glyph(double left, double top) {
        return new Scene.Glyph(code, left + .25 + offsetX, top + offsetY, size);
    }

    double width() { return glyph(0, 0).clefWidth() + .5 + Math.max(0, offsetX); }
}
