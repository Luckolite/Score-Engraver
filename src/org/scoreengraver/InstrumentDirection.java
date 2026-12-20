package org.scoreengraver;

import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static java.util.Map.entry;
import static org.scoreengraver.Expressions.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Instrument directions that use a music glyph or a composed registration diagram. */
final class InstrumentDirection {
    private InstrumentDirection() {}

    record Symbol(int code, double width, double height, double descent) {
        Symbol(int code, double width, double height) { this(code, width, height, 0); }
    }
    private static final Map<String, Symbol> SYMBOLS = Map.ofEntries(
            entry("stringsMuteOn", new Symbol(0xe616, 1.56, .79)),
            entry("stringsMuteOff", new Symbol(0xe617, 1.56, .79)),
            entry("pluckedDamp", new Symbol(0xe638, 1.3, 1.3)),
            entry("pluckedDampAll", new Symbol(0xe639, 1.39, 1.38)),
            entry("miscEyeglasses", new Symbol(0xec62, 4.66, 2)),
            entry("analyticsHauptstimme", new Symbol(0xe860, 2.83, 3)),
            entry("analyticsNebenstimme", new Symbol(0xe861, 2.83, 3.01)),
            entry("analyticsStartStimme", new Symbol(0xe862, 1.2, 3)),
            entry("analyticsEndStimme", new Symbol(0xe863, 1.2, 3)));

    private static Symbol find(String name) {
        return name.startsWith("pict") ? Percussion.symbol(name) : SYMBOLS.get(name);
    }

    static void musicXml(Element item, Time time, List<Direction> out, String placement) {
        String symbol = switch (item.getTagName()) {
            case "harp-pedals" -> pedals(item, false);
            case "accordion-registration" -> "accordion:" + (has(item, "accordion-high") ? 1 : 0)
                    + Math.max(0, Math.min(3, number(item, "accordion-middle", 0)))
                    + (has(item, "accordion-low") ? 1 : 0);
            case "damp" -> "pluckedDamp";
            case "damp-all" -> "pluckedDampAll";
            case "string-mute" -> "off".equals(item.getAttribute("type")) ? "stringsMuteOff" : "stringsMuteOn";
            case "eyeglasses" -> "miscEyeglasses";
            case "principal-voice" -> {
                String sign = item.getAttribute("symbol");
                if (sign.equals("none")) yield "";
                if (item.getAttribute("type").equals("stop")) yield "analyticsEndStimme";
                yield switch (sign) {
                    case "Hauptstimme" -> "analyticsHauptstimme";
                    case "Nebenstimme" -> "analyticsNebenstimme";
                    default -> "analyticsStartStimme";
                };
            }
            default -> "";
        };
        String override = item.getAttribute("smufl");
        if (find(override) != null) symbol = override;
        if (!symbol.isEmpty()) out.add(new Direction(time, Mark.INSTRUMENT_SYMBOL, symbol, placement.equals("below")));
        else if (item.getTagName().equals("other-direction") && !item.getTextContent().isBlank())
            out.add(new Direction(time, Mark.WORDS, item.getTextContent().strip(), placement.equals("below"),
                    Enclosure.musicXml(item, false)));
    }

    static boolean nativeItem(Element item, Time time, List<Direction> out, String placement) {
        String symbol;
        if (item.getTagName().equals("HarpPedalDiagram")) {
            if (number(item, "isDiagram", 1) == 0) return false;
            symbol = pedals(item, true);
        } else if (item.getTagName().equals("Symbol")) {
            symbol = text(item, "name");
            if (find(symbol) == null) return false;
        } else {
            List<Element> fields = children(item, "text");
            if (fields.size() != 1) return false;
            var field = fields.get(0);
            symbol = text(field, "sym");
            if (find(symbol) == null || !field.getTextContent().strip().equals(symbol)) return false;
        }
        if (symbol.isEmpty()) return false;
        out.add(new Direction(time, Mark.INSTRUMENT_SYMBOL, symbol, placement.equals("below") || placement.equals("down")));
        return true;
    }

    // Left foot D C B, divider, right foot E F G A. Do not invent a
    // tuning for omitted pedals or collapse the space of a missing pedal.
    private static String pedals(Element item, boolean nativeFormat) {
        char[] states = "-------".toCharArray();
        if (nativeFormat) {
            for (Element state : children(item, "pedalState"))
                for (Element pedal : children(state, "string")) {
                    String key = pedal.getAttribute("name"), value = pedal.getTextContent().strip();
                    if (key.length() == 1 && key.charAt(0) >= '0' && key.charAt(0) <= '6'
                            && value.length() == 1 && "012".contains(value))
                        states[key.charAt(0) - '0'] = value.charAt(0);
                }
        } else {
            for (Element pedal : children(item, "pedal-tuning")) {
                String step = text(pedal, "pedal-step");
                int index = step.length() == 1 ? "DCBEFGA".indexOf(step) : -1;
                double alter = decimal(pedal, "pedal-alter", Double.NaN);
                if (index >= 0 && (alter == -1 || alter == 0 || alter == 1)) states[index] = (char) ('1' + (int) alter);
            }
        }
        String value = new String(states);
        return value.equals("-------") ? "" : "harp:" + value;
    }

    static void draw(Located item, List<Ink> ink, List<Range> ranges,
                     double left, double right, double top, double height) {
        var direction = item.direction();
        String key = direction.value();
        var symbol = find(key);
        boolean harp = key.startsWith("harp:") && key.length() == 12;
        boolean accordion = key.startsWith("accordion:") && key.length() == 13;
        if (symbol == null && !harp && !accordion) return;
        double scale = key.startsWith("pict") ? .78 : 1;
        double width = harp ? 8 : accordion ? 3.13 : symbol.width * scale;
        double depth = harp ? 3 : accordion ? 3.13 : symbol.height * scale;
        double x = Math.max(left, Math.min(right - width, item.x() - width / 2));
        double limit = edge(ranges, x - .2, x + width + .2, direction.below(), top, height);
        double y = direction.below() ? limit + .55 + depth : limit - .55;
        if (harp) {
            ink.add(new Glyph(0xe683, x + 3, y, 1));
            for (int i = 0; i < 7; i++) {
                int value = key.charAt(i + 5) - '0';
                if (value >= 0 && value <= 2) ink.add(new Glyph(0xe680 + value, x + i + (i >= 3 ? 1 : 0), y, 1));
            }
        } else if (accordion) {
            ink.add(new Glyph(0xe8c6, x, y, 1));
            for (int row = 0; row < 3; row++) {
                int dots = key.charAt(10 + row) - '0';
                for (int i = 0; i < dots && i < 3; i++) {
                    double dx = (i - (dots - 1) / 2.0) * .74;
                    ink.add(new Glyph(0xe8ca, x + 1.316 + dx, y - 1.316 + (row - 1) * .97, 1));
                }
            }
        } else ink.add(new Glyph(symbol.code, x, y - symbol.descent * scale, scale));
        ranges.add(new Range(x - .15, x + width + .15, y - depth, y));
    }
}
