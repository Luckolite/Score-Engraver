package org.scoreengraver;

import java.util.regex.Pattern;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Printed beat units, including metric modulations with no numeric playback tempo. */
final class Metronome {
    private Metronome() {}

    static final int SIZE = 3;
    // Use the music font's narrow space before a centered augmentation dot.
    private static final String DOT = " \uecb7";
    static final Pattern MUSIC = Pattern.compile("(?:[\ueca0-\uecb6]| ?\uecb7)+");

    private static final String[] UNITS = {"breve", "whole", "half", "quarter", "eighth",
            "16th", "32nd", "64th", "128th", "256th", "512th", "1024th"};

    private static String beat(int index) {
        return Character.toString(index == 0 ? 0xeca0 : index == 1 ? 0xeca2 : 0xeca3 + (index - 2) * 2);
    }

    static String symbol(String name) {
        if (name.equals("metAugmentationDot")) return DOT;
        if (name.equals("metNoteDoubleWhole")) return beat(0);
        if (name.equals("metNoteWhole")) return beat(1);
        String prefix = name.startsWith("unicodeNote") ? "unicodeNote" : "metNote";
        if (!name.startsWith(prefix) || !name.endsWith("Up")) return "";
        String unit = name.substring(prefix.length(), name.length() - 2);
        if (unit.equals("8th")) unit = "eighth";
        for (int i = 2; i < UNITS.length; i++)
            if (UNITS[i].equalsIgnoreCase(unit)) return beat(i);
        return "";
    }

    static String equation(Element item) {
        String left = "", right = "";
        for (Element part : children(item, null)) {
            switch (part.getTagName()) {
                case "beat-unit" -> {
                    String unit = part.getTextContent().strip();
                    for (int i = 0; i < UNITS.length; i++)
                        if (UNITS[i].equals(unit)) { unit = beat(i); break; }
                    if (left.isEmpty()) left = unit;
                    else right = unit;
                }
                case "beat-unit-dot" -> {
                    if (!right.isEmpty()) right += DOT;
                    else if (!left.isEmpty()) left += DOT;
                }
                case "per-minute" -> right = part.getTextContent().strip();
            }
        }
        if (left.isEmpty() || right.isEmpty()) return "";
        String value = left + " = " + right;
        return "yes".equals(item.getAttribute("parentheses")) ? "(" + value + ")" : value;
    }

    static boolean contains(String value) {
        for (int i = 0; i < value.length(); i++)
            if (value.charAt(i) >= 0xeca0 && value.charAt(i) <= 0xecb7) return true;
        return false;
    }

    // Successive flags above a sixteenth add roughly half a staff space.
    static double ascent(String text) {
        int flags = -1;
        for (int i = 0; i < text.length(); i++) {
            int code = text.charAt(i);
            if (code >= 0xeca0 && code <= 0xecb6)
                flags = Math.max(flags, Math.max(0, (code - 0xeca9) / 2));
        }
        return flags < 0 ? 0 : 2.75 + .5 * flags;
    }

    // A tempo symbol's private font code has no meaning in copied PDF text.
    static String unicode(String cluster) {
        int c = cluster.charAt(0);
        if (c < 0xeca0 || c > 0xecb7) return cluster;
        if (c == 0xecb7) return "\ud834\udd6d";
        int index = c <= 0xeca1 ? 0 : c == 0xeca2 ? 1 : 2 + (c - 0xeca3) / 2;
        return index <= 8 ? Character.toString(0x1d15c + index) : UNITS[index];
    }
}
