package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** A stroke count is independent of the event's written value and performed duration. */
public record Tremolo(Kind kind, int strokes) {
    /** PAIR names the native two-chord form with an implicit end on the following chord. */
    public enum Kind { SINGLE, BUZZ, PAIR, START, STOP }

    boolean paired() { return kind == Kind.START || kind == Kind.PAIR; }

    public Tremolo {
        if (kind == null || strokes < 1 || strokes > 8) throw new IllegalArgumentException("Invalid tremolo");
    }

    static Tremolo musicXml(Element mark) {
        if ("unmeasured".equals(mark.getAttribute("type"))) return new Tremolo(Kind.BUZZ, 1);
        String count = mark.getTextContent().strip();
        if (count.isEmpty() && "stop".equals(mark.getAttribute("type"))) return new Tremolo(Kind.STOP, 1);
        if (count.length() != 1 || count.charAt(0) < '1' || count.charAt(0) > '8') return null;
        Kind kind = switch (mark.getAttribute("type")) {
            case "start" -> Kind.START;
            case "stop" -> Kind.STOP;
            default -> Kind.SINGLE;
        };
        return new Tremolo(kind, count.charAt(0) - '0');
    }

    static Tremolo nativeChord(Element chord) {
        for (var node = chord.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element item)) continue;
            String tag = item.getTagName();
            if (!tag.equals("TremoloSingleChord") && !tag.equals("TremoloTwoChord") && !tag.equals("Tremolo"))
                continue;
            if (text(item, "visible").equals("0")) continue;
            String type = text(item, "subtype");
            if (type.equals("buzzroll")) return new Tremolo(Kind.BUZZ, 1);
            if (!type.startsWith("r") && !type.startsWith("c")) continue;
            int count = switch (type.substring(1)) {
                case "8" -> 1;
                case "16" -> 2;
                case "32" -> 3;
                case "64" -> 4;
                case "128" -> 5;
                default -> 0;
            };
            if (count > 0) return new Tremolo(type.startsWith("c") ? Kind.PAIR : Kind.SINGLE, count);
        }
        return null;
    }
}
