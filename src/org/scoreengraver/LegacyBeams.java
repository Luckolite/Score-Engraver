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

    private record Group(String id, String staff) {}

    static Map<Element, List<String>> read(Element layer) {
        var tags = layer.getElementsByTagName("Beam");
        if (tags.getLength() == 0) return Map.of();
        Map<Group, List<Element>> groups = new HashMap<>();
        for (int i = 0; i < tags.getLength(); i++) {
            Element beam = (Element) tags.item(i);
            if (!(beam.getParentNode() instanceof Element chord) || !chord.getTagName().equals("Chord")) continue;
            String id = beam.getTextContent().trim();
            if (id.isEmpty()) continue;
            Group group = new Group(id, text(chord, "move"));
            groups.computeIfAbsent(group, k -> new ArrayList<>()).add(chord);
        }
        Map<Element, List<String>> markers = new HashMap<>();
        for (var chords : groups.values()) {
            if (chords.size() < 2) continue;
            for (int i = 0; i < chords.size(); i++)
                markers.put(chords.get(i), List.of(i == 0 ? "begin" : i + 1 == chords.size() ? "end" : "continue"));
        }
        return markers;
    }
}
