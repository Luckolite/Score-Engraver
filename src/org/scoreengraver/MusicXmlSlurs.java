package org.scoreengraver;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;

/** Read part-scoped slur marks, including intermediate cubic segments. */
final class MusicXmlSlurs {
    private record Appearance(String voice, int direction, StrokePattern stroke, CurveAppearance ink) {}
    private final Map<Integer, ArrayDeque<Appearance>> active = new HashMap<>();
    private final Map<Element, String> identities;

    MusicXmlSlurs(Element part) {
        identities = MusicXmlSpanNumbers.disambiguate(part, "slur", java.util.Set.of("start"));
    }

    static int direction(Element mark) {
        return switch (mark.getAttribute("placement")) {
            case "above" -> 1;
            case "below" -> -1;
            default -> switch (mark.getAttribute("orientation")) {
                case "over" -> 1;
                case "under" -> -1;
                default -> 0;
            };
        };
    }

    private Appearance take(int number, String voice) {
        var starts = active.get(number);
        if (starts == null || starts.isEmpty()) return null;
        for (var it = starts.iterator(); it.hasNext();) {
            Appearance style = it.next();
            if (style.voice.equals(voice)) {
                it.remove();
                return style;
            }
        }
        return starts.pop();
    }

    void read(Element mark, String voice, int part, double divisions, List<Endpoint> result) {
        String type = mark.getAttribute("type");
        int number = Integer.parseInt(MusicXmlSpanNumbers.number(mark, identities));
        int direction = direction(mark);
        StrokePattern stroke = StrokePattern.musicXml(mark);
        CurveAppearance ink = CurveAppearance.musicXml(mark, CurveAppearance.DEFAULT);
        if (type.equals("continue")) {
            Appearance previous = take(number, voice);
            if (previous != null) {
                if (direction == 0) direction = previous.direction;
                if (!mark.hasAttribute("line-type")) stroke = previous.stroke;
                ink = CurveAppearance.musicXml(mark, previous.ink);
            }
            var incoming = SlurPlacement.musicXml(mark, true, false, direction, divisions);
            var outgoing = SlurPlacement.musicXml(mark, true, true, direction, divisions);
            // A plain continuation does not create a new control point.
            if (geometry(mark)) {
                result.add(endpoint(false, number, direction, stroke, part, incoming, ink));
                result.add(endpoint(true, number, direction, stroke, part, outgoing, ink));
            }
            active.computeIfAbsent(number, k -> new ArrayDeque<>()).push(new Appearance(voice, direction, stroke, ink));
        } else if (type.equals("start")) {
            active.computeIfAbsent(number, k -> new ArrayDeque<>()).push(new Appearance(voice, direction, stroke, ink));
            result.add(endpoint(true, number, direction, stroke, part, SlurPlacement.musicXml(mark, divisions), ink));
        } else if (type.equals("stop")) {
            take(number, voice);
            result.add(endpoint(false, number, direction, stroke, part, SlurPlacement.musicXml(mark, divisions), ink));
        }
    }

    private static boolean geometry(Element mark) {
        for (String attribute : List.of("default-x", "default-y", "relative-x", "relative-y",
                "bezier-x", "bezier-y", "bezier-x2", "bezier-y2", "bezier-offset", "bezier-offset2", "line-type", "placement", "orientation", "color", "print-object"))
            if (mark.hasAttribute(attribute)) return true;
        return false;
    }

    private static Endpoint endpoint(boolean start, int number, int direction, StrokePattern stroke,
                                     int part, SlurPlacement placement, CurveAppearance ink) {
        return new Endpoint(CurveKind.SLUR, start, number, direction, SlideStyle.PLAIN, "", null,
                stroke, part, placement, ink);
    }
}
