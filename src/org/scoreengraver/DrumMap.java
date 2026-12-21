package org.scoreengraver;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** MuseScore drum lines count half-spaces down from the top staff rule.
 *  Kit direction applies to automatic percussion beam groups; isolated written chords keep their own direction. */
final class DrumMap {
    static final int CENTER = 34; // B4 on the MusicXML percussion display grid
    record Hit(int step, Notehead head, int beamStem) {}
    private static final Hit DEFAULT = new Hit(CENTER, Notehead.NORMAL, 0);
    // The same instrument may be shared by staves with different line counts.
    private record Drum(Integer line, Notehead whole, Notehead half, Notehead filled, int beamStem) {
        Drum(Integer line, Notehead head, int beamStem) { this(line, head, head, head, beamStem); }

        Notehead head(int value) { return value == 1 ? whole : value == 2 ? half : filled; }
    }
    private final Map<Integer, Drum> drums = new HashMap<>();
    private final boolean standardKit;

    DrumMap(Element instrument) {
        for (Element drum : children(instrument, "Drum")) {
            int pitch = Integer.parseInt(drum.getAttribute("pitch"));
            Integer line = has(drum, "line") ? number(drum, "line", 0) : null;
            int beamStem = switch (text(drum, "stem")) {
                case "1", "up" -> 1;
                default -> -1;
            };
            Notehead base = Notehead.parse(text(drum, "head"));
            Drum definition = new Drum(line, base, beamStem);
            for (Element heads : children(drum, "noteheads")) {
                definition = new Drum(line, custom(heads, "whole", base), custom(heads, "half", base),
                        custom(heads, "quarter", base), beamStem);
            }
            drums.put(pitch, definition);
        }
        // An authored kit replaces the standard map, even if it contains just one drum.
        standardKit = drums.isEmpty() && number(instrument, "useDrumset", 0) != 0;
    }

    private static Notehead custom(Element heads, String duration, Notehead base) {
        String name = text(heads, duration);
        if (name.isEmpty()) return base;
        return switch (name) {
            case "noteheadBlack", "noteheadHalf", "noteheadWhole" -> Notehead.NORMAL;
            default -> {
                Notehead shape = Notehead.parse(name);
                yield shape == Notehead.NORMAL ? base : shape;
            }
        };
    }

    Hit lookup(int pitch, int lines, int value) {
        Drum drum = standardKit ? standardDrum(pitch) : drums.get(pitch);
        if (drum == null) return DEFAULT;
        int step = drum.line == null ? CENTER : CENTER + lines - 1 - drum.line;
        return new Hit(step, drum.head(value), drum.beamStem);
    }

    static Map<String, Set<String>> musicXmlKits(Element root) {
        var kits = new HashMap<String, Set<String>>();
        for (Element list : children(root, "part-list")) for (Element part : children(list, "score-part")) {
            var instruments = new HashSet<String>();
            for (Element midi : children(part, "midi-instrument")) {
                String id = midi.getAttribute("id");
                if (!id.isBlank() && has(midi, "midi-unpitched")) instruments.add(id);
            }
            if (instruments.size() > 1) kits.put(part.getAttribute("id"), Set.copyOf(instruments));
        }
        return kits;
    }

    static int musicXmlBeamStem(Set<String> kit, Element note, Integer displayStep) {
        if (displayStep == null || kit.isEmpty()) return 0;
        for (Element instrument : children(note, "instrument"))
            if (kit.contains(instrument.getAttribute("id"))) return displayStep >= CENTER ? 1 : -1;
        return 0;
    }

    // Standard kit display positions and automatic grouped stem direction.
    private static Drum standardDrum(int pitch) {
        if (pitch < 27 || pitch > 87) return null;
        int line = switch (pitch) {
            case 55 -> -4;
            case 52, 57, 71, 72 -> -3;
            case 39, 49, 67 -> -2;
            case 31, 42, 46, 60, 68, 73, 74 -> -1;
            case 50, 51, 53, 56, 58, 61, 75, 80, 81 -> 0;
            case 48, 62, 63 -> 1;
            case 47, 59, 64, 69, 84, 85 -> 2;
            case 37, 38, 40, 83 -> 3;
            case 28, 45, 70, 86, 87 -> 4;
            case 43, 65, 76, 82 -> 5;
            case 29, 30, 41, 54 -> 6;
            case 36, 66, 77 -> 7;
            case 27, 35, 78, 79 -> 8;
            case 44 -> 9;
            default -> 10;
        };
        Notehead head = switch (pitch) {
            case 31, 32, 39 -> Notehead.PLUS;
            case 27, 29, 30, 40, 87 -> Notehead.SLASH;
            case 28, 86 -> Notehead.SLASH_X;
            case 33, 42, 44, 49, 51, 55, 57, 59, 71, 73, 78, 80 -> Notehead.CROSS;
            case 37, 74 -> Notehead.SLASHED;
            case 52 -> Notehead.HEAVY_X_HAT;
            case 58, 72, 84 -> Notehead.TI;
            case 62 -> Notehead.ORNATE_X;
            case 79 -> Notehead.BACK_SLASHED;
            case 46 -> Notehead.CIRCLE_X;
            case 53, 54, 69, 70, 82 -> Notehead.DIAMOND;
            case 34, 81 -> Notehead.TRIANGLE;
            case 56, 67, 68, 83 -> Notehead.INVERTED_TRIANGLE;
            case 75, 76, 77, 85 -> Notehead.SQUARE;
            default -> Notehead.NORMAL;
        };
        return new Drum(line, head, pitch == 36 ? -1 : 1);
    }
}
