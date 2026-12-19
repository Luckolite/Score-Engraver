package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** MuseScore drum lines count half-spaces down from the top staff rule. */
final class DrumMap {
    static final int CENTER = 34; // B4 on the MusicXML percussion display grid
    record Hit(int step, Notehead head, int stem) {}
    private static final Hit DEFAULT = new Hit(CENTER, Notehead.NORMAL, 0);
    // The same instrument may be shared by staves with different line counts.
    private record Drum(Integer line, Notehead head, int stem) {}
    private final Map<Integer, Drum> drums = new HashMap<>();
    private final boolean standardKit;

    DrumMap(Element instrument) {
        for (Element drum : children(instrument, "Drum")) {
            int pitch = Integer.parseInt(drum.getAttribute("pitch"));
            Integer line = has(drum, "line") ? number(drum, "line", 0) : null;
            int stem = switch (text(drum, "stem")) {
                case "1", "up" -> 1;
                case "2", "down" -> -1;
                default -> 0;
            };
            drums.put(pitch, new Drum(line, Notehead.parse(text(drum, "head")), stem));
        }
        // An authored kit replaces the standard map, even if it contains just one drum.
        standardKit = drums.isEmpty() && number(instrument, "useDrumset", 0) != 0;
    }

    Hit lookup(int pitch, int lines) {
        Drum drum = standardKit ? standardDrum(pitch) : drums.get(pitch);
        if (drum == null) return DEFAULT;
        int step = drum.line == null ? CENTER : CENTER + lines - 1 - drum.line;
        return new Hit(step, drum.head, drum.stem);
    }

    // MIDI percussion positions relative to the top rule. Keep stems automatic
    // so voice placement, beams and the active staff size can determine direction.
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
            case 28, 33, 42, 44, 49, 51, 52, 55, 57, 59, 62, 71, 73, 78, 80, 86 -> Notehead.CROSS;
            case 46 -> Notehead.CIRCLE_X;
            case 53, 54, 69, 70, 82 -> Notehead.DIAMOND;
            case 34, 81 -> Notehead.TRIANGLE;
            case 56, 67, 68, 83 -> Notehead.INVERTED_TRIANGLE;
            case 75, 76, 77, 85 -> Notehead.SQUARE;
            default -> Notehead.NORMAL;
        };
        return new Drum(line, head, 0);
    }
}
