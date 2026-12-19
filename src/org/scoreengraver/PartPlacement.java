package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Cross-staff hints in partwise MusicXML. Never infer a move from pitch alone. */
final class PartPlacement {
    private final Map<String, Integer> origins = new HashMap<>();
    private final Map<Integer, Double> distances = new HashMap<>();

    void layout(Element print) {
        if (print.hasAttribute("new-system") || print.hasAttribute("new-page")) distances.clear();
        for (Element staff : children(print, "staff-layout")) {
            String number = staff.getAttribute("number"), gap = text(staff, "staff-distance");
            if (!number.isEmpty() && !gap.isEmpty())
                distances.put(Integer.parseInt(number) - 1, Double.parseDouble(gap));
        }
    }

    int origin(String voice) { return origins.getOrDefault(voice, -1); }

    int staff(Element note, Score.Event event, int count) {
        int staff = number(note, "staff", 1) - 1;
        if (count == 1) return staff;
        // MuseScore exports four numbered voices per staff. Require an attack
        // on the corresponding staff before using that convention for ottavas.
        if (!event.voice().isEmpty()) origins.computeIfAbsent(event.voice(), voice -> {
            try {
                int track = Integer.parseInt(voice) - 1;
                return track >= 0 && track / 4 == staff ? staff : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        });
        if (event.step() != null || !note.hasAttribute("default-y") || staff + 1 >= count) return staff;
        // A displaced whole-bar rest may retain its original staff tag. Require
        // exact alignment with the next staff's second line in tenths.
        Double gap = distances.get(staff + 1);
        if (gap != null && gap > 0 && children(note, "rest").stream()
                .anyMatch(r -> "yes".equals(r.getAttribute("measure")))) {
            double y = Double.parseDouble(note.getAttribute("default-y"));
            if (Math.abs(y + 40 + gap + 10) < .05) return staff + 1;
        }
        return staff;
    }
}
