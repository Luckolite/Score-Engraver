package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** One nontraditional key sign. Its display octave does not restrict pitch defaults. */
public record KeyStep(int degree, int quarterSteps, int glyph, Integer octave, int octaveShift) {
    public KeyStep {
        if (degree < 0 || degree > 6) throw new IllegalArgumentException("Invalid key degree");
        if (octave != null && (octave < 0 || octave > 9) || octaveShift < -9 || octaveShift > 9)
            throw new IllegalArgumentException("Invalid key octave");
    }

    double width() { return Accidental.advance(glyph) + .2; }

    private static KeyStep mark(int degree, int pitch, String sign, Integer octave, int shift) {
        int glyph = Accidental.explicit(sign).code();
        if (glyph == 0) glyph = Accidental.explicit(Accidentals.sign(pitch)).code();
        return new KeyStep(degree, pitch, glyph, octave, shift);
    }

    static List<KeyStep> musicXml(Element key) {
        var marks = new ArrayList<KeyStep>();
        var items = children(key, null);
        for (int i = 0; i < items.size(); i++) {
            Element item = items.get(i);
            if ("key-step".equals(item.getTagName())) {
                int degree = "CDEFGAB".indexOf(item.getTextContent().strip());
                if (++i >= items.size() || !"key-alter".equals(items.get(i).getTagName()))
                    throw new IllegalArgumentException("Missing key alteration");
                double pitch = 2 * Double.parseDouble(items.get(i).getTextContent().strip());
                if (pitch != (int) pitch) throw new IllegalArgumentException("Unsupported key alteration");
                String sign = i + 1 < items.size() && "key-accidental".equals(items.get(i + 1).getTagName())
                        ? items.get(++i).getTextContent().strip() : "";
                marks.add(mark(degree, (int) pitch, sign, null, 0));
            } else if ("key-octave".equals(item.getTagName()) && !"yes".equals(item.getAttribute("cancel"))) {
                int index = Integer.parseInt(item.getAttribute("number")) - 1;
                if (index < 0 || index >= marks.size()) continue;
                KeyStep old = marks.get(index);
                int octave = Integer.parseInt(item.getTextContent().strip());
                marks.set(index, new KeyStep(old.degree, old.quarterSteps, old.glyph, octave, 0));
            }
        }
        return marks;
    }

    static List<KeyStep> nativeScore(Element item, int fifths) {
        // Native custom degrees are relative to the tonic. Transpose the
        // modifications and retain only unmodified signs from the base key.
        if (fifths < -7 || fifths > 7) throw new IllegalArgumentException("Invalid base key");
        var marks = new ArrayList<KeyStep>();
        int[] base = new int[7];
        int[] order = new int[Math.abs(fifths)];
        for (int i = 0; i < order.length; i++) {
            order[i] = Math.floorMod(fifths > 0 ? 3 + 4 * i : 6 - 4 * i, 7);
            base[order[i]] = 2 * Integer.signum(fifths);
        }
        for (Element child : children(item, "CustDef")) {
            int pitch = Accidental.nativeAlteration(text(child, "sym"));
            if (pitch == Integer.MIN_VALUE) continue;
            for (Element def : children(child, "def")) {
                int degree = Math.floorMod(Integer.parseInt(def.getAttribute("degree")) + 4 * fifths, 7);
                String shift = def.getAttribute("octAlt");
                int altered = pitch + base[degree];
                base[degree] = 0;
                if (altered != 0 || pitch == 0)
                    marks.add(mark(degree, altered, "", null, shift.isEmpty() ? 0 : Integer.parseInt(shift)));
            }
        }
        if (order.length == 0) return marks;
        var result = new ArrayList<KeyStep>();
        for (int degree : order) if (base[degree] != 0) result.add(mark(degree, base[degree], "", null, 0));
        result.addAll(marks);
        return result;
    }
}
