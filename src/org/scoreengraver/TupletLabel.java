package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** MusicXML can independently print actual and normal ratios and their written beat units. */
final class TupletLabel {
    private TupletLabel() {}

    static boolean symbols(String label, TupletAppearance appearance) {
        return appearance.symbolScale() > 0 && !label.isEmpty()
                && label.chars().allMatch(c -> c >= '0' && c <= '9' || c == ':');
    }

    static InstrumentDirection.Symbol symbol(int character) {
        return InstrumentDirection.glyph(character == ':' ? 0xe88a : 0xe880 + character - '0');
    }

    static double symbolWidth(String label) {
        return label.chars().mapToDouble(c -> symbol(c).width()).sum();
    }

    static double symbolScale(String label, double width, TupletAppearance appearance) {
        return Math.min(appearance.symbolScale(), width * .8 / symbolWidth(label));
    }

    static double symbolHeight(String label) {
        return label.chars().mapToDouble(c -> symbol(c).height()).max().orElse(0);
    }

    static String musicXml(Element tuplet, int actual, int normal, Element note) {
        String numbers = tuplet.getAttribute("show-number");
        String types = tuplet.getAttribute("show-type");
        String a = numbers.equals("none") ? "" : Integer.toString(actual);
        String n = numbers.equals("both") ? Integer.toString(normal) : "";
        if (types.equals("actual") || types.equals("both")) {
            String unit = note == null ? "" : text(note, "type");
            int dots = note == null ? 0 : children(note, "dot").size();
            a = join(a, beat(tuplet, "tuplet-actual", unit, dots));
            if (types.equals("both")) {
                Element modification = note == null ? null
                        : children(note, "time-modification").stream().findFirst().orElse(null);
                String normalUnit = modification == null ? unit : text(modification, "normal-type", unit);
                int normalDots = modification != null && has(modification, "normal-type")
                        ? children(modification, "normal-dot").size() : dots;
                n = join(n, beat(tuplet, "tuplet-normal", normalUnit, normalDots));
            }
        }
        return a.isEmpty() || n.isEmpty() ? a + n : a + ":" + n;
    }

    private static String beat(Element tuplet, String tag, String fallback, int fallbackDots) {
        Element value = children(tuplet, tag).stream().findFirst().orElse(null);
        String type = value == null ? fallback : text(value, "tuplet-type", fallback);
        int dots = value != null && has(value, "tuplet-type") ? children(value, "tuplet-dot").size() : fallbackDots;
        String glyph = Metronome.unit(type);
        if (!Metronome.contains(glyph)) return "";
        return glyph + " \uecb7".repeat(Math.min(4, dots));
    }

    private static String join(String number, String beat) {
        return number.isEmpty() || beat.isEmpty() ? number + beat : number + " " + beat;
    }
}
