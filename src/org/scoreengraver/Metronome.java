package org.scoreengraver;

import java.util.regex.Pattern;

/** Printed beat units, including metric modulations with no numeric playback tempo. */
final class Metronome {
    private Metronome() {}

    static final int SIZE = 3;
    // Beat units and instrument cues share the music font in mixed text runs.
    // Use its narrow space before a centered augmentation dot.
    private static final String DOT = " \uecb7";
    static final Pattern MUSIC = Pattern.compile("(?:[\ueca0-\uecb6" + InstrumentDirection.characterClass() + "]| ?\uecb7)+");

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

    static String unit(String name) {
        for (int i = 0; i < UNITS.length; i++)
            if (UNITS[i].equals(name)) return beat(i);
        return name;
    }

    static String equation(MetricModulation rhythm) {
        String left = beatText(rhythm.left());
        String right = rhythm.rate().isEmpty() ? beatText(rhythm.right()) : displayRate(rhythm.rate());
        if (left.isEmpty() || right.isEmpty()) return "";
        String value = left + " = " + right;
        return rhythm.parentheses() ? "(" + value + ")" : value;
    }

    /** Keep the written caption readable without changing the imported tempo. */
    static String displayRate(String rate) {
        if (!rate.matches("[0-9]+\\.[0-9]{3,}")) return rate;
        var rounded = new java.math.BigDecimal(rate).setScale(2, java.math.RoundingMode.HALF_UP);
        return rounded.signum() == 0 ? rate : rounded.stripTrailingZeros().toPlainString();
    }

    private static String beatText(MetricModulation.Group group) {
        if (group.notes().isEmpty()) return "";
        var note = group.notes().get(0);
        return unit(note.unit()) + DOT.repeat(note.dots());
    }

    static boolean contains(String value) {
        for (int i = 0; i < value.length(); i++) {
            int code = value.charAt(i);
            if (code >= 0xeca0 && code <= 0xecb7 || InstrumentDirection.glyph(code) != null) return true;
        }
        return false;
    }

    // Successive flags above a sixteenth add roughly half a staff space.
    static double ascent(String text) {
        int flags = -1;
        double ascent = 0;
        for (int i = 0; i < text.length(); i++) {
            int code = text.charAt(i);
            var symbol = InstrumentDirection.glyph(code);
            if (symbol != null) ascent = Math.max(ascent, (symbol.height() - symbol.descent()) * SIZE / 4);
            if (code >= 0xeca0 && code <= 0xecb6)
                flags = Math.max(flags, Math.max(0, (code - 0xeca9) / 2));
        }
        return flags < 0 ? ascent : Math.max(ascent, 2.75 + .5 * flags);
    }

    // A music symbol's private font code has no meaning in copied PDF text.
    static String unicode(String cluster) {
        int c = cluster.charAt(0);
        if (InstrumentDirection.glyph(c) != null) return InstrumentDirection.caption(c);
        if (c < 0xeca0 || c > 0xecb7) return cluster;
        if (c == 0xecb7) return "\ud834\udd6d";
        int index = c <= 0xeca1 ? 0 : c == 0xeca2 ? 1 : 2 + (c - 0xeca3) / 2;
        return index <= 8 ? Character.toString(0x1d15c + index) : UNITS[index];
    }
}
