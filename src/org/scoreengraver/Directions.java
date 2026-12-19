package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Score.Mark.*;
import static org.scoreengraver.Xml.*;

/** Normalize performance directions without turning them into time-consuming events. */
final class Directions {
    private Directions() {}

    static void musicXml(Element direction, Time cursor, int divisions, List<Direction> result) {
        if ("no".equals(direction.getAttribute("print-object"))) return;
        Time time = cursor.plus(new Time(number(direction, "offset", 0), divisions));
        String placement = direction.getAttribute("placement");
        for (Element type : children(direction, "direction-type")) {
            for (Element item : children(type, null)) {
                if ("no".equals(item.getAttribute("print-object"))) continue;
                switch (item.getTagName()) {
                    case "dynamics" -> {
                        for (Element symbol : children(item, null)) {
                            String value = symbol.getTagName().equals("other-dynamics")
                                    ? symbol.getTextContent() : symbol.getTagName();
                            add(result, time, DYNAMIC, value, placement);
                        }
                    }
                    case "words" -> {
                        boolean italic = "italic".equals(item.getAttribute("font-style"));
                        boolean bold = "bold".equals(item.getAttribute("font-weight"));
                        Mark mark = italic && placement.equals("below") ? EXPRESSION : WORDS;
                        add(result, time, mark, item.getTextContent(), placement,
                                new TextStyle(bold, italic, size(item.getAttribute("font-size"))));
                    }
                    case "rehearsal" -> add(result, time, REHEARSAL, item.getTextContent(), placement);
                    case "metronome" -> {
                        String bpm = text(item, "per-minute");
                        if (bpm.isBlank()) continue;
                        String beat = beat(text(item, "beat-unit"));
                        if (has(item, "beat-unit-dot")) beat += ".";
                        add(result, time, TEMPO, beat + " = " + bpm, placement);
                    }
                    case "octave-shift" -> {
                        String typeName = item.getAttribute("type");
                        if (typeName.equals("stop")) add(result, time, OCTAVE_END, "stop", placement);
                        if (typeName.equals("up") || typeName.equals("down")) {
                            boolean lower = typeName.equals("up");
                            String size = item.getAttribute("size");
                            if (size.isEmpty()) size = "8";
                            String suffix = size.equals("8") ? lower ? "vb" : "va" : lower ? "mb" : "ma";
                            result.add(new Direction(time, OCTAVE, size + suffix, lower));
                        }
                    }
                    case "wedge" -> {
                        Mark mark = switch (item.getAttribute("type")) {
                            case "crescendo" -> CRESCENDO;
                            case "diminuendo" -> DIMINUENDO;
                            case "stop" -> STOP;
                            default -> null;
                        };
                        if (mark != null) add(result, time, mark, item.getAttribute("number"), placement);
                    }
                }
            }
        }
    }

    /** Attach note-specific markings to their head even when a grace and main note share a beat. */
    static void attach(List<Direction> result, int start, int eventIndex) {
        for (int i = start; i < result.size(); i++) {
            Direction d = result.get(i);
            result.set(i, d.attached(eventIndex));
        }
    }

    static void note(Element note, Time time, List<Direction> result, int eventIndex) {
        int start = result.size();
        for (Element notation : children(note, "notations")) {
            for (Element fermata : children(notation, "fermata")) {
                if (!"no".equals(fermata.getAttribute("print-object")))
                    result.add(new Direction(time, FERMATA, "", "inverted".equals(fermata.getAttribute("type"))));
            }
            for (Element group : children(notation, "technical")) {
                for (Element mark : children(group, null)) {
                    if ("no".equals(mark.getAttribute("print-object"))) continue;
                    String placement = mark.getAttribute("placement");
                    switch (mark.getTagName()) {
                        case "fingering" -> add(result, time, FINGERING, mark.getTextContent(), placement);
                        case "up-bow", "down-bow" -> add(result, time, BOW, mark.getTagName(), placement);
                    }
                }
            }
        }
        attach(result, start, eventIndex);
    }

    static void nativeItem(Element item, Time time, List<Direction> result) {
        if ("0".equals(text(item, "visible"))) return;
        String placement = text(item, "placement");
        if (placement.isBlank()) placement = text(item, "direction");
        switch (item.getTagName()) {
            case "Fingering" -> add(result, time, FINGERING, richText(item), placement);
            case "Fermata", "Articulation" -> {
                String subtype = text(item, "subtype");
                if (subtype.startsWith("fermata")) {
                    Direction hold = new Direction(time, FERMATA, "", subtype.endsWith("Below") || placement.equals("below"));
                    if (!result.contains(hold)) result.add(hold);
                } else if (subtype.equals("stringsUpBow") || subtype.equals("stringsDownBow"))
                    add(result, time, BOW, subtype.equals("stringsUpBow") ? "up-bow" : "down-bow", placement);
            }
            case "Dynamic" -> add(result, time, DYNAMIC, text(item, "subtype"), placement);
            case "Expression", "StaffText" -> {
                Mark mark = item.getTagName().equals("Expression") ? EXPRESSION
                        : text(item, "style").equals("System") ? SYSTEM_TEXT : WORDS;
                var font = (Element) item.getElementsByTagName("font").item(0);
                boolean bold = item.getElementsByTagName("b").getLength() > 0;
                boolean italic = mark == EXPRESSION || item.getElementsByTagName("i").getLength() > 0;
                add(result, time, mark, richText(item), placement,
                        new TextStyle(bold, italic, font == null ? 1.8 : size(font.getAttribute("size"))));
            }
            case "Tempo" -> {
                // Older scores often hide playback-only tempo ramps with white ink.
                for (Element color : children(item, "color")) {
                    if ("0".equals(color.getAttribute("a")) || ("255".equals(color.getAttribute("r"))
                            && "255".equals(color.getAttribute("g")) && "255".equals(color.getAttribute("b")))) return;
                }
                add(result, time, TEMPO, richText(item), placement);
            }
            case "RehearsalMark" -> add(result, time, REHEARSAL, richText(item), placement);
            case "Ottava" -> {
                String label = text(item, "subtype");
                if (label.matches("(8v|15m|22m)[ab]"))
                    result.add(new Direction(time, OCTAVE, label, label.endsWith("b")));
            }
            case "Spanner" -> {
                if ("Ottava".equals(item.getAttribute("type"))) {
                    if (has(item, "prev")) add(result, time, OCTAVE_END, "stop", placement);
                    for (Element ottava : children(item, "Ottava")) nativeItem(ottava, time, result);
                    return;
                }
                if (!item.getAttribute("type").equalsIgnoreCase("HairPin")) return;
                if (has(item, "prev")) add(result, time, STOP, "1", placement);
                for (Element pin : children(item, "HairPin")) {
                    String side = text(pin, "direction");
                    switch (text(pin, "subtype")) {
                        case "0", "" -> add(result, time, CRESCENDO, "1", side);
                        case "1" -> add(result, time, DIMINUENDO, "1", side);
                    }
                }
            }
        }
    }

    private static String richText(Element parent) {
        StringBuilder value = new StringBuilder();
        for (Element text : children(parent, "text")) appendText(text, value);
        return value.toString();
    }

    private static void appendText(Node parent, StringBuilder value) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeName().equals("sym")) {
                value.append(switch (n.getTextContent()) {
                    case "metNoteHalfUp" -> beat("half");
                    case "unicodeNoteQuarterUp", "metNoteQuarterUp" -> beat("quarter");
                    case "metNote8thUp" -> beat("eighth");
                    case "metAugmentationDot" -> ".";
                    default -> "";
                });
            } else if (n.getNodeName().equals("br")) value.append('\n');
            else if (n instanceof Element) appendText(n, value);
            else if (n.getNodeType() == Node.TEXT_NODE || n.getNodeType() == Node.CDATA_SECTION_NODE)
                value.append(n.getNodeValue());
        }
    }

    private static String beat(String unit) {
        return switch (unit) {
            case "half" -> "\ueca3";
            case "quarter" -> "\ueca5";
            case "eighth" -> "\ueca7";
            case "16th" -> "\ueca9";
            default -> unit;
        };
    }

    private static void add(List<Direction> result, Time time, Mark mark, String text, String placement) {
        add(result, time, mark, text, placement, TextStyle.standard(mark));
    }

    private static double size(String points) {
        if (!points.isBlank()) {
            try {
                double value = Double.parseDouble(points);
                if (value > 0 && Double.isFinite(value)) return Math.min(8, value / 5);
            } catch (NumberFormatException ignored) {
                // Relative font names inherit the default staff text size.
            }
        }
        return 1.8;
    }

    private static void add(List<Direction> result, Time time, Mark mark, String text, String placement, TextStyle style) {
        boolean below = switch (placement) {
            case "above", "up" -> false;
            case "below", "down" -> true;
            default -> mark == DYNAMIC || mark == CRESCENDO || mark == DIMINUENDO;
        };
        String value = text.strip();
        if (value.isEmpty() && (mark == CRESCENDO || mark == DIMINUENDO || mark == STOP)) value = "1";
        if (!value.isEmpty()) result.add(new Direction(time, mark, value, below, style));
    }
}
