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
    }

    Hit lookup(int pitch, int lines) {
        Drum drum = drums.get(pitch);
        if (drum == null) return DEFAULT;
        int step = drum.line == null ? CENTER : CENTER + lines - 1 - drum.line;
        return new Hit(step, drum.head, drum.stem);
    }
}
