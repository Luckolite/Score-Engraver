package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.scoreengraver.Drawing.Face;
import static org.scoreengraver.Drawing.Type;
import static org.scoreengraver.Scene.Align;
import static org.scoreengraver.Score.TextStyle;

/** Measure and place chord symbols identically over a staff and over a fret diagram. */
final class HarmonyLayout {
    static final double ASCENT = 1.95;

    private HarmonyLayout() {}

    // Keep functions and free text intact. A slash before a
    // number belongs to the extension (6/9), not the inversion.
    // A number chart may join the root and extension (e.g. 57).
    // Restrict adjacent digits to chord intervals to keep unrelated numbers intact.
    private static final String KEY = "[A-Ga-g][♭♯]?: ";
    private static final String PITCH = "[♭♯]{0,2}(?:(?iu:do|re|ré|mi|fa|sol|la|si|[ac-h]is|[cdfg]es|[ae]s)|[A-Ha-h])";
    private static final Pattern CHORD = Pattern.compile(
            "(" + KEY + ")?(" + PITCH + "|[♭♯]{0,3}[1-7]"
            + "(?=(?:[245679]|11|13)?(?:[^0-9/]|/" + PITCH + "|$)))"
            + "([♭♯#b]{0,2})((?i:maj|min|dim|aug|sus|(?:ma|mi|o)(?=[0-9]))|m|M|ø|°|△|Δ|[-+])?"
            + "((?:(?i:add|omit|no|maj|sus|alt)|[0-9♯♭#b+°△(),\\[\\]-]|/(?=\\d))*+)"
            + "(?:(/| on )(" + PITCH + ")([♭♯#b]{0,2}))?");
    private static final Pattern NUMERIC_BASS = Pattern.compile(
            "((?:" + KEY + ")?[♭♯]{0,3}[1-7][^/]*)(/| on )([♭♯]{0,3}[1-7])([♭♯]{0,3})");
    private static final Pattern DEGREE_SIGN = Pattern.compile("[b#]{1,2}(?=[0-9])");

    // Native files use ASCII accidentals in altered intervals, including
    // 7(b9#11). Leave free text and explicitly written MusicXML labels alone.
    static String nativeQuality(String root, String name) {
        if (name.indexOf('b') < 0 && name.indexOf('#') < 0) return name;
        if (root.isEmpty() || !CHORD.matcher(root + name).matches()) return name;
        return JavaCompat.replaceAll(DEGREE_SIGN.matcher(name), m -> m.group().replace('b', '♭').replace('#', '♯'));
    }

    static final double ROOT_SIZE = 2.15;
    private static final Type ROOT = new Type(Face.SANS, ROOT_SIZE, false, false);
    private static final Type ALTER = new Type(Face.SANS, 1.85, false, false);
    private static final Type QUALITY = new Type(Face.SANS, 1.96, false, false);
    private static final Type EXTENSION = new Type(Face.SANS, 1.55, false, false);
    private static final Type DEGREE = new Type(Face.SANS, 1.32, false, false);
    private static final Type FIGURE = new Type(Face.SANS, 1.18, false, false);

    private record Run(String text, Type type, double x, double lift) {}
    private record Frame(DegreeStack.Frame style, double left, double right, double half) {
        void draw(Drawing pen, double x, double y) {
            for (int side = 1; side >= -1; side -= 2) {
                double at = x + (side > 0 ? left : right);
                pen.begin("DegreeFrame", .105, false, false);
                if (style == DegreeStack.Frame.ROUND) {
                    pen.move(at + side * .36, y - half);
                    pen.cubic(at - side * .12, y - half * .52, at - side * .12, y + half * .52,
                            at + side * .36, y + half);
                } else {
                    pen.move(at + side * .28, y - half);
                    pen.line(at, y - half);
                    pen.line(at, y + half);
                    pen.line(at + side * .28, y + half);
                }
                pen.end();
            }
        }
    }

    private static final class Line {
        final ArrayList<Run> runs;
        ArrayList<Frame> frames;
        double width;

        final double weight, slashAdvance;
        final boolean fixed, fixedFallback, serif;

        Line(boolean painting, TextStyle style) {
            runs = painting ? new ArrayList<>(6) : null;
            weight = style.bold() ? 1.1 : 1;
            fixed = !style.families().isEmpty() && style.families().get(0).equals("monospace");
            serif = !fixed && !style.families().isEmpty() && !style.families().contains("sans-serif")
                    && !style.families().contains("system-ui");
            slashAdvance = style.families().isEmpty() ? .29 : serif ? .48 : .35;
            fixedFallback = !fixed && !style.families().isEmpty() && fixedPitch(style.families());
        }

        void add(String text, Type type, double lift) {
            if (text == null || text.isEmpty()) return;
            if (runs != null) runs.add(new Run(text, type, width, lift));
            for (int i = 0; i < text.length(); i++) {
                width += ems(text.charAt(i)) * type.size() * weight;
            }
        }

        private double ems(char c) {
            if (fixed) return .65;
            if (c == '/') return fixedFallback ? .65 : slashAdvance;
            double width = serif ? serifAdvance(c) : advance(c);
            return fixedFallback ? Math.max(.65, width) : width;
        }

        private void slash() {
            width += .12;
            add("/", ROOT, 0);
            width += .12;
        }

        private boolean roman(String name) {
            String[] parts = RomanHarmony.SECONDARY.split(name, -1);
            var symbols = new Matcher[parts.length];
            for (int i = 0; i < parts.length; i++) {
                symbols[i] = RomanHarmony.FIGURED.matcher(parts[i]);
                if (!symbols[i].matches()) return false;
            }
            for (int i = 0; i < symbols.length; i++) {
                if (i > 0) slash();
                var m = symbols[i];
                add(m.group(1), QUALITY, 0);
                add(m.group(2), ROOT, 0);
                add(m.group(3), QUALITY, 0);
                String figures = m.group(4);
                if (figures != null) {
                    double left = width;
                    add(figures.substring(0, 1), FIGURE, .89);
                    width = left;
                    add(figures.substring(1), FIGURE, -.12);
                } else add(m.group(5), EXTENSION, .66);
            }
            return true;
        }

        void stack(DegreeStack column) {
            boolean framed = column.frame() != DegreeStack.Frame.NONE;
            double left = width + .14;
            double start = left + (framed ? .43 : 0);
            double right = start;
            double half = column.degrees().size() * .62;
            double lift = .8 + half - 1.08;
            for (String degree : column.degrees()) {
                width = start;
                add(degree, DEGREE, lift);
                right = Math.max(right, width);
                lift -= 1.24;
            }
            if (framed && runs != null) {
                if (frames == null) frames = new ArrayList<>();
                frames.add(new Frame(column.frame(), left, right + .43, half));
            }
            width = right + (framed ? .57 : .14);
        }

        private void pitch(String name, String suffix) {
            int start = 0;
            while (start < name.length() && (name.charAt(start) == '♭' || name.charAt(start) == '♯')) start++;
            if (start > 0) add(name.substring(0, start), ALTER, .32);
            add(name.substring(start), ROOT, 0);
            add(suffix, ALTER, .32);
        }

        void chord(String name) {
            if (name.isEmpty()) return;
            if (name.startsWith("/") && CHORD.matcher(name.substring(1)).matches()) {
                slash();
                name = name.substring(1);
            } else if (name.startsWith(" on ") && CHORD.matcher(name.substring(4)).matches()) {
                add(" on ", QUALITY, 0);
                name = name.substring(4);
            }
            var numeric = name.indexOf('/') >= 0 || name.contains(" on ") ? NUMERIC_BASS.matcher(name) : null;
            boolean numbered = numeric != null && numeric.matches();
            var chord = CHORD.matcher(numbered ? numeric.group(1) : name);
            if (!chord.matches()) {
                if (roman(name)) return;
                if (runs != null) runs.add(new Run(name, ROOT, width, 0));
                double ems = TextMetrics.ems(name);
                if (fixed || fixedFallback) {
                    double mono = .65 * name.codePointCount(0, name.length());
                    ems = fixed ? mono : Math.max(mono, ems);
                }
                width += ems * ROOT.size() * weight;
                return;
            }
            add(chord.group(1), QUALITY, 0);
            pitch(chord.group(2), chord.group(3));
            add(chord.group(4), QUALITY, 0);
            add(chord.group(5), EXTENSION, .66);
            var bass = numbered ? numeric : chord;
            int separator = numbered ? 2 : 6;
            if (bass.group(separator) != null) {
                if (bass.group(separator).equals("/")) slash();
                else add(bass.group(separator), QUALITY, 0);
                pitch(bass.group(separator + 1), bass.group(separator + 2));
            }
        }
    }

    // Staff-space planning stays independent of desktop font APIs. Use
    // sans-serif bearings for the compact vocabulary of a chord symbol.
    private static double advance(int c) {
        return switch (c) {
            case 'A', 'B', 'E', 'V' -> .68;
            case 'H' -> .78;
            case 'L' -> .62;
            case 'R', 'É' -> .71;
            case 'h', 'o', 'é' -> .62;
            case 'I' -> .29;
            case 'v' -> .51;
            case 'C', 'D' -> .73;
            case 'N', 'U' -> .75;
            case 'O' -> .79;
            case 'S' -> .64;
            case 'a', 'b', 'd', 'e', 'g' -> .63;
            case 'c' -> .55;
            case 'f' -> .36;
            case 'F', 'ø' -> .62;
            case 'G' -> .79;
            case 'm', 'M', '△' -> .86;
            case 'Δ' -> .69;
            case '♭', '♯', 's' -> .5;
            case 'i', 'j', 'l', 't', '/', ':', ',', ' ', '|', '[', ']' -> .29;
            case '(', ')', '-' -> .35;
            case '°' -> .42;
            case '+' -> .6;
            default -> .57;
        };
    }

    // Native scores often specify just a face, without a generic fallback.
    private static boolean fixedPitch(List<String> families) {
        for (String family : families) {
            String name = family.toLowerCase(java.util.Locale.ROOT);
            if (name.equals("monospace") || name.endsWith("mono") || name.startsWith("courier")
                    || name.equals("lucida console") || name.equals("consolas")) return true;
        }
        return false;
    }

    // Wider capitals and diagonal strokes in serif faces can reach the next
    // raised extension, particularly after a repeated Roman numeral or slash.
    private static double serifAdvance(int c) {
        return switch (c) {
            case 'v', 's' -> .62;
            case '(', ')' -> .43;
            case '0', '1', '2', '3', '4', '5', '6', '7', '8', '9' -> .64;
            case 'u', 'n' -> .67;
            case '+' -> .78;
            case 'A' -> .74;
            case 'B', 'C' -> .78;
            case 'H' -> .88;
            case 'D' -> .82;
            case 'V' -> .9;
            case 'M' -> .99;
            case 'm' -> 1.02;
            case 'i', 'j' -> .37;
            case 'I' -> .46;
            default -> advance(c);
        };
    }

    private static void groups(Line line, String name) {
        int offset = 0;
        for (int at; (at = name.indexOf(" | ", offset)) >= 0; offset = at + 3) {
            line.chord(name.substring(offset, at));
            line.add(" | ", ROOT, 0);
        }
        line.chord(name.substring(offset));
    }

    private static Line layout(String name, boolean painting, List<DegreeStack> stacks, TextStyle style) {
        var line = new Line(painting, style);
        int offset = 0;
        for (DegreeStack stack : stacks) {
            groups(line, name.substring(offset, stack.start()));
            line.stack(stack);
            offset = stack.end();
        }
        groups(line, name.substring(offset));
        return line;
    }

    static double width(String name, List<DegreeStack> stacks) {
        return width(name, stacks, HarmonyFonts.BASE);
    }

    static double width(String name, List<DegreeStack> stacks, TextStyle style) {
        double width = layout(name, false, stacks, style).width * HarmonyFonts.scale(style);
        return style.enclosure().visible() ? frame(width, stacks, style).width() : width;
    }

    static TextFrame frame(String name, List<DegreeStack> stacks, TextStyle style) {
        return frame(layout(name, false, stacks, style).width * HarmonyFonts.scale(style), stacks, style);
    }

    // Raised extensions and inversion figures need the same vertical allowance
    // as an unframed chord. Frame padding and stroke stay in staff units.
    private static TextFrame frame(double width, List<DegreeStack> stacks, TextStyle style) {
        double scale = HarmonyFonts.scale(style);
        double height = (ASCENT + .65 + 2 * DegreeStack.padding(stacks)) * scale;
        double stroke = style.enclosure().stroke();
        return TextFrame.fit(style.enclosure(), width + stroke, height + stroke,
                (ASCENT - .65) * scale / 2, 0, List.of());
    }

    static void draw(Drawing pen, String name, double x, double y, Align align, List<DegreeStack> stacks, TextStyle style) {
        var line = layout(name, true, stacks, style);
        double scale = HarmonyFonts.scale(style);
        if (style.enclosure().visible()) {
            var frame = frame(line.width * scale, stacks, style);
            double half = frame.width() / 2;
            if (align == Align.LEFT) x += half;
            if (align == Align.RIGHT) x -= half;
            frame.border(pen, style.enclosure(), x - half, y);
            align = Align.CENTER;
        }
        boolean colored = style.argb() != NoteColors.BLACK;
        if (colored) pen.color(style.argb());
        if (scale != 1) {
            pen.scale(x, y, scale);
            x = y = 0;
        }
        double left = switch (align) {
            case CENTER -> x - line.width / 2;
            case RIGHT -> x - line.width;
            case LEFT -> x;
        };
        if (line.frames != null) for (var frame : line.frames) frame.draw(pen, left, y - .8);
        // The styled text backend defaults to serif. Preserve the chord face
        // when only an underline or strike was requested.
        if (style.families().isEmpty() && style.decoration().visible()) style = style.withFamilies(List.of("sans-serif"));
        for (Run run : line.runs) {
            Type type = run.type;
            if (!style.families().isEmpty()) {
                var span = new StyledText.Run(run.text, style.withSize(type.size()));
                pen.styled(new StyledText(run.text, List.of(span)), left + run.x, y - run.lift, Align.LEFT);
            } else {
                if (style.bold() || style.italic()) type = new Type(type.face(), type.size(), style.bold(), style.italic());
                pen.text(run.text, left + run.x, y - run.lift, Align.LEFT, type, false);
            }
        }
        if (scale != 1) pen.restore();
        if (colored) pen.restore();
    }
}
