package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Convert chord spellings and inversions to display text independently of playback pitches. */
final class Harmony {
    private Harmony() {}

    // MuseScore tonal pitch classes ascend by fifths, starting at F natural for 13.
    static int degree(int tpc) { return Math.floorMod((tpc - 14) * 4, 7); }
    static int alteration(int tpc) { return Math.floorDiv(tpc - 13, 7); }

    private static String accidental(int alter) {
        return switch (alter) {
            case -2 -> "♭♭";
            case -1 -> "♭";
            case 0 -> "";
            case 1 -> "♯";
            case 2 -> "♯♯";
            default -> throw new IllegalArgumentException("Unsupported chord alteration");
        };
    }

    private static String nativePitch(Element item, String name) {
        int tpc = number(item, name, -1);
        return tpc < 0 ? "" : "CDEFGAB".charAt(degree(tpc)) + accidental(alteration(tpc));
    }

    private static String xmlPitch(Element item, String name) {
        for (Element pitch : children(item, name))
            return text(pitch, name + "-step") + accidental(number(pitch, name + "-alter", 0));
        return "";
    }

    static void nativeItem(Element item, Time time, List<Direction> result, DiagramReader.Defaults defaults) {
        if ("0".equals(text(item, "visible"))) return;
        FretDiagram diagram = null;
        boolean below = "below".equals(text(item, "placement"));
        if (item.getTagName().equals("FretDiagram")) {
            diagram = DiagramReader.nativeItem(item, defaults);
            var chords = children(item, "Harmony");
            if (chords.isEmpty() || "0".equals(text(chords.get(0), "visible"))) {
                add(result, time, "", "", "", below, diagram);
                return;
            }
            item = chords.get(0);
        }
        var nested = children(item, "harmonyInfo");
        Element info = nested.isEmpty() ? item : nested.get(0);
        add(result, time, nativePitch(info, "root"), text(info, "name"), nativePitch(info, "bass"),
                below, diagram);
    }

    static void musicXml(Element item, Time cursor, int divisions, List<Direction> result) {
        if ("no".equals(item.getAttribute("print-object"))) return;
        Time time = cursor.plus(new Time(number(item, "offset", 0), divisions));
        String root = xmlPitch(item, "root");
        StringBuilder suffix = new StringBuilder();
        for (Element kind : children(item, "kind")) {
            String explicit = kind.getAttribute("text");
            String type = kind.getTextContent().strip();
            if (type.equals("none")) root = "";
            suffix.append(explicit.isEmpty() ? quality(type) : explicit);
        }
        for (Element degree : children(item, "degree")) {
            if ("no".equals(degree.getAttribute("print-object"))) continue;
            suffix.append(switch (text(degree, "degree-type")) {
                case "add" -> "add";
                case "subtract" -> "no";
                default -> "";
            });
            suffix.append(accidental(number(degree, "degree-alter", 0))).append(text(degree, "degree-value"));
        }
        var frames = children(item, "frame");
        FretDiagram diagram = frames.isEmpty() || "no".equals(item.getAttribute("print-frame"))
                ? null : DiagramReader.musicXml(frames.get(0));
        add(result, time, root, suffix.toString(), xmlPitch(item, "bass"),
                "below".equals(item.getAttribute("placement")), diagram);
    }

    private static void add(List<Direction> result, Time time, String root, String suffix,
                            String bass, boolean below, FretDiagram diagram) {
        String value = root + suffix + (bass.isEmpty() ? "" : "/" + bass);
        if (!value.isBlank() || diagram != null)
            result.add(new Direction(time, Mark.HARMONY, value, below, TextStyle.standard(Mark.HARMONY), -1, diagram));
    }

    private static String quality(String kind) {
        return switch (kind) {
            case "major", "other" -> "";
            case "minor" -> "m";
            case "augmented" -> "aug";
            case "diminished" -> "dim";
            case "dominant" -> "7";
            case "major-seventh" -> "maj7";
            case "minor-seventh" -> "m7";
            case "diminished-seventh" -> "dim7";
            case "augmented-seventh" -> "aug7";
            case "half-diminished" -> "m7♭5";
            case "major-minor" -> "m(maj7)";
            case "major-sixth" -> "6";
            case "minor-sixth" -> "m6";
            case "dominant-ninth" -> "9";
            case "major-ninth" -> "maj9";
            case "minor-ninth" -> "m9";
            case "dominant-11th" -> "11";
            case "major-11th" -> "maj11";
            case "minor-11th" -> "m11";
            case "dominant-13th" -> "13";
            case "major-13th" -> "maj13";
            case "minor-13th" -> "m13";
            case "suspended-second" -> "sus2";
            case "suspended-fourth" -> "sus4";
            case "power" -> "5";
            case "none" -> "N.C.";
            default -> kind;
        };
    }
}
