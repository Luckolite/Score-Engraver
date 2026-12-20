package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Map MSCX 2 beam IDs to the same beam markers used by MusicXML. */
final class LegacyBeams {
    private LegacyBeams() {}

    static Map<Element, List<String>> read(Element layer) {
        var tags = layer.getElementsByTagName("Beam");
        if (tags.getLength() == 0) return Map.of();
        Map<String, List<Element>> groups = new HashMap<>();
        for (int i = 0; i < tags.getLength(); i++) {
            Element beam = (Element) tags.item(i);
            if (!(beam.getParentNode() instanceof Element chord)
                    || !(chord.getTagName().equals("Chord") || chord.getTagName().equals("Rest"))) continue;
            String id = beam.getTextContent().trim();
            if (id.isEmpty()) continue;
            groups.computeIfAbsent(id, k -> new ArrayList<>()).add(chord);
        }
        Map<Element, List<String>> markers = new HashMap<>();
        for (var chords : groups.values()) {
            if (chords.size() < 2) continue;
            // Older files cache automatic groups across several beats. A regular
            // run of sixteenths with no manual beam mode follows the meter.
            if (chords.size() > 4 && chords.stream().allMatch(c -> text(c, "durationType").equals("16th")
                    && !has(c, "dots") && !has(c, "BeamMode"))) continue;
            for (int i = 0; i < chords.size(); i++)
                markers.put(chords.get(i), List.of(i == 0 ? "begin" : i + 1 == chords.size() ? "end" : "continue"));
        }
        return markers;
    }
}
