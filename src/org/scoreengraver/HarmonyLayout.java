package org.scoreengraver;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.scoreengraver.Drawing.Face;
import static org.scoreengraver.Drawing.Type;
import static org.scoreengraver.Scene.Align;

/** Measure and place chord symbols identically over a staff and over a fret diagram. */
final class HarmonyLayout {
    static final double ASCENT = 1.95;

    private HarmonyLayout() {}

    // Keep functions and free text intact. A slash before a
    // number belongs to the extension (6/9), not the inversion.
    private static final Pattern CHORD = Pattern.compile(
            "([A-G])([♭♯#b]{0,2})(maj|min|dim|aug|sus|m|M|ø|°|△|[-+])?"
            + "((?:add|omit|no|maj|sus|alt|[0-9♯♭#b+°△(),\\[\\]-]|/(?=\\d))*+)"
            + "(?:/([A-G])([♭♯#b]{0,2}))?");
    private static final Type ROOT = new Type(Face.SANS, 2.15, false, false);
    private static final Type ALTER = new Type(Face.SANS, 1.85, false, false);
    private static final Type QUALITY = new Type(Face.SANS, 1.96, false, false);
    private static final Type EXTENSION = new Type(Face.SANS, 1.55, false, false);

    private static final Type FIGURE = new Type(Face.SANS, 1.18, false, false);

    private record Run(String text, Type type, double x, double lift) {}
    private static final class Line {
        final ArrayList<Run> runs;
        double width;

        Line(boolean painting) {
            runs = painting ? new ArrayList<>(6) : null;
        }

        void add(String text, Type type, double lift) {
            if (text == null || text.isEmpty()) return;
            if (runs != null) runs.add(new Run(text, type, width, lift));
            for (int i = 0; i < text.length(); i++) width += advance(text.charAt(i)) * type.size();
        }

        private void slash() {
            width += .12;
            add("/", ROOT, 0);
            width += .12;
        }

        private boolean roman(String name) {
            String[] parts = name.split("/", -1);
            var symbols = new Matcher[parts.length];
            for (int i = 0; i < parts.length; i++) {
                symbols[i] = RomanHarmony.FIGURED.matcher(parts[i]);
                if (!symbols[i].matches()) return false;
            }
            for (int i = 0; i < symbols.length; i++) {
                if (i > 0) slash();
                var m = symbols[i];
                add(m.group(1), ROOT, 0);
                add(m.group(2), QUALITY, 0);
                String figures = m.group(3);
                if (figures != null && figures.length() == 2) {
                    double left = width;
                    add(figures.substring(0, 1), FIGURE, .89);
                    width = left;
                    add(figures.substring(1), FIGURE, -.12);
                } else add(figures, EXTENSION, .66);
            }
            return true;
        }

        void chord(String name) {
            var chord = CHORD.matcher(name);
            if (!chord.matches()) {
                if (roman(name)) return;
                if (runs != null) runs.add(new Run(name, ROOT, width, 0));
                width += TextMetrics.ems(name) * ROOT.size();
                return;
            }
            add(chord.group(1), ROOT, 0);
            add(chord.group(2), ALTER, .32);
            add(chord.group(3), QUALITY, 0);
            add(chord.group(4), EXTENSION, .66);
            if (chord.group(5) != null) {
                slash();
                add(chord.group(5), ROOT, 0);
                add(chord.group(6), ALTER, .32);
            }
        }
    }

    // Staff-space planning stays independent of desktop font APIs. Use
    // sans-serif bearings for the compact vocabulary of a chord symbol.
    private static double advance(int c) {
        return switch (c) {
            case 'A', 'B', 'E', 'V' -> .68;
            case 'I' -> .29;
            case 'v' -> .51;
            case 'C', 'D' -> .73;
            case 'F', 'ø' -> .62;
            case 'G' -> .79;
            case 'm', 'M', '△' -> .86;
            case '♭', '♯', 's' -> .5;
            case 'i', 'j', 'l', 't', '/', ',', ' ', '|', '[', ']' -> .29;
            case '(', ')', '-' -> .35;
            case '°' -> .42;
            case '+' -> .6;
            default -> .57;
        };
    }

    private static Line layout(String name, boolean painting) {
        var line = new Line(painting);
        int offset = 0;
        for (int at; (at = name.indexOf(" | ", offset)) >= 0; offset = at + 3) {
            line.chord(name.substring(offset, at));
            line.add(" | ", ROOT, 0);
        }
        line.chord(name.substring(offset));
        return line;
    }

    static double width(String name) { return layout(name, false).width; }

    static void draw(Drawing pen, String name, double x, double y, Align align) {
        var line = layout(name, true);
        double left = switch (align) {
            case CENTER -> x - line.width / 2;
            case RIGHT -> x - line.width;
            case LEFT -> x;
        };
        for (Run run : line.runs)
            pen.text(run.text, left + run.x, y - run.lift, Align.LEFT, run.type, false);
    }
}
