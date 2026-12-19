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
    private final Map<Integer, Hit> drums = new HashMap<>();

    DrumMap(Element instrument, int lines) {
        for (Element drum : children(instrument, "Drum")) {
            int pitch = Integer.parseInt(drum.getAttribute("pitch"));
            int line = number(drum, "line", lines - 1);
            int stem = switch (text(drum, "stem")) {
                case "1", "up" -> 1;
                case "2", "down" -> -1;
                default -> 0;
            };
            drums.put(pitch, new Hit(CENTER + lines - 1 - line, Notehead.parse(text(drum, "head")), stem));
        }
    }

    Hit lookup(int pitch) {
        return drums.getOrDefault(pitch, DEFAULT);
    }
}
