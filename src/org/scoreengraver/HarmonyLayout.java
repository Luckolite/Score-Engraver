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
    static final String MICRO_SIGN = "\\([+-]\\d+\\.\\d+\\)";
    private static final Pattern MICRO = Pattern.compile(MICRO_SIGN);
    private static final String KEY = "[A-Ga-g](?:[♭♯]?|" + MICRO_SIGN + "): ";
    private static final String PITCH = "(?:[♭♯]{0,2}|" + MICRO_SIGN + ")(?:(?iu:do|re|ré|mi|fa|sol|la|si|[ac-h]is|[cdfg]es|[ae]s)|[A-Ha-h])";
    private static final String NUMBER = "(?:[♭♯]{0,3}|" + MICRO_SIGN + ")[1-7]";
    private static final String ALTERATION = "(?:[♭♯#b]{0,2}|" + MICRO_SIGN + ")";
    private static final Pattern CHORD = Pattern.compile(
            "(" + KEY + ")?(" + PITCH + "|" + NUMBER
            + "(?=(?:[245679]|11|13)?(?:[^0-9/]|/" + PITCH + "|$)))"
            + "(" + ALTERATION + ")((?i:maj|min|dim|aug|sus|(?:ma|mi|o)(?=[0-9]))|m|M|ø|°|△|Δ|[-+])?"
            + "((?:(?i:add|omit|no|maj|sus|alt)|M(?=[0-9])|" + MICRO_SIGN + "|[0-9♯♭#b+°△Δ(),\\[\\]-]|/(?=\\d))*+)"
            + "(?:(/| on )(" + PITCH + ")(" + ALTERATION + "))?");
    private static final Pattern NUMERIC_BASS = Pattern.compile(
            "((?:" + KEY + ")?" + NUMBER + "[^/]*)(/| on )(" + NUMBER + ")((?:[♭♯]{0,3}|" + MICRO_SIGN + "))");
    private static final Pattern JAZZ_SUSPENSION = Pattern.compile("sus", Pattern.CASE_INSENSITIVE);
    private static final Pattern DEGREE_SIGN = Pattern.compile("[b#]{1,2}(?=[0-9])");

    // Native files use ASCII accidentals in altered intervals, including
    // 7(b9#11). Leave free text and explicitly written MusicXML labels alone.
    static String nativeQuality(String root, String name) {
        if (name.indexOf('b') < 0 && name.indexOf('#') < 0) return name;
        if (root.isEmpty() || !CHORD.matcher(root + name).matches()) return name;
        return JavaCompat.replaceAll(DEGREE_SIGN.matcher(name), m -> m.group().replace('b', '♭').replace('#', '♯'));
    }

    private static int principalExtension(String quality, String extension) {
        if ("sus".equalsIgnoreCase(quality)) return 0;
        int end = 0;
        while (end < extension.length()) {
            char c = extension.charAt(end);
            if (Character.isDigit(c) || c == '/' && end > 0 && end + 1 < extension.length()
                    && Character.isDigit(extension.charAt(end + 1))) end++;
            else break;
        }
        return end;
    }

    static List<HarmonyStructure.StyleRange> jazzStyles(String value, int offset, TextStyle style, HarmonyStructure.JazzStyle profile) {
        var chord = CHORD.matcher(value);
        if (!chord.matches()) return List.of();
        String extension = chord.group(5);
        int start = offset + chord.start(5), principal = principalExtension(chord.group(4), extension);
        List<HarmonyStructure.StyleRange> ranges = new ArrayList<>();
        jazzRange(ranges, start, start + principal, style, profile.extensionScale(), profile.extensionAdjust());
        int modifierStart = "sus".equalsIgnoreCase(chord.group(4)) ? offset + chord.start(4) : start + principal;
        jazzRange(ranges, modifierStart, start + extension.length(), style, profile.modifierScale(), profile.modifierAdjust());
        return ranges;
    }

    private static void jazzRange(List<HarmonyStructure.StyleRange> ranges, int start, int end, TextStyle style, double scale, double adjustment) {
        if (end <= start || scale == 1 && adjustment == 0) return;
        // Native jazz adjustments move by the nominal extension-glyph height, which follows the chord font.
        double lift = -1.45 * adjustment * HarmonyFonts.scale(style);
        ranges.add(new HarmonyStructure.StyleRange(start, end, style.withSize(style.size() * scale), 0, lift, null));
    }

    static final double ROOT_SIZE = 2.15;
    private static final Type ROOT = new Type(Face.SANS, ROOT_SIZE, false, false);
    private static final Type ALTER = new Type(Face.SANS, 1.85, false, false);
    private static final Type QUALITY = new Type(Face.SANS, 1.96, false, false);
    private static final Type EXTENSION = new Type(Face.SANS, 1.55, false, false);
    private static final Type DEGREE = new Type(Face.SANS, 1.32, false, false);
    private static final Type FIGURE = new Type(Face.SANS, 1.18, false, false);

    private record Run(String text, Type type, double x, double lift, TextStyle appearance,
                       HarmonyStructure.ComponentOrigin origin, double anchorLift, double inkWidth, double bearing) {}
    private record Frame(DegreeStack.Frame style, double left, double right, double half, double centerOffset) {
        Frame(DegreeStack.Frame style, double left, double right, double half) { this(style, left, right, half, -.8); }
        void draw(Drawing pen, double x, double y) {
            y += centerOffset;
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

    // Named native text fonts use proportional text advances,
    // unlike compact Roman figures and conservatively spaced generic chord runs.
    private enum NativeFace {
        NONE(""), EDWIN("serif"), SANS("sans-serif"), SERIF("serif"), GEORGIA("serif"), MONO("monospace");

        final String fallback;
        NativeFace(String fallback) { this.fallback = fallback; }

        static NativeFace of(List<String> families) {
            if (families.isEmpty()) return NONE;
            NativeFace face = switch (families.get(0).toLowerCase(java.util.Locale.ROOT)) {
                case "edwin" -> EDWIN;
                case "arial", "helvetica", "liberation sans", "sans-serif", "system-ui" -> SANS;
                case "times new roman", "times", "liberation serif", "serif" -> SERIF;
                case "georgia" -> GEORGIA;
                case "courier new", "courier", "liberation mono", "monospace" -> MONO;
                default -> NONE;
            };
            for (int i = 1; i < families.size(); i++)
                if (!families.get(i).equals(face.fallback)) return NONE;
            return face;
        }

        double advance(char c) {
            if (this == MONO) return .62;
            if (this == EDWIN) return switch (c) {
                case 'V' -> .76;
                case 'I' -> .39;
                case 'v' -> .55;
                case '/' -> .27;
                default -> nativeSerifAdvance(c);
            };
            if (this == SANS) return switch (c) {
                case 'V' -> .72;
                case 'I' -> .30;
                case 'i', 'j', 'l' -> .28;
                case 'v', 's', 'c', 'x' -> .57;
                case 'a', 'o', 'u', 'n' -> .61;
                case '0', '1', '2', '3', '4', '5', '6', '7', '8', '9' -> .60;
                case '/' -> .34;
                case '♭', '♯' -> .58;
                default -> nativeSerifAdvance(c);
            };
            return switch (c) {
                case 'V' -> this == GEORGIA ? .78 : .76;
                case 'I' -> this == GEORGIA ? .40 : .38;
                case 'i', 'j', 'l' -> this == GEORGIA ? .34 : .31;
                case 'v' -> .56;
                case 'o' -> .56;
                case '0', '1', '2', '3', '4', '5', '6', '7', '8', '9' -> this == GEORGIA ? .60 : .55;
                case '/' -> this == GEORGIA ? .40 : .34;
                case '♭', '♯' -> .58;
                default -> nativeSerifAdvance(c);
            };
        }

        TextStyle withFallback(TextStyle style) {
            if ((this != SANS && this != MONO) || style.families().contains(fallback)) return style;
            List<String> families = new ArrayList<>(style.families());
            families.add(fallback);
            return style.withFamilies(families);
        }
    }

    private record Profile(double weight, double slashAdvance, boolean fixed, boolean fixedFallback, boolean serif,
                           boolean nativeDefault, NativeFace namedFace, boolean nativeRoman) {
        static Profile of(TextStyle style, HarmonyStructure.Typography typography) {
            boolean fixed = !style.families().isEmpty() && style.families().get(0).equals("monospace");
            boolean serif = !fixed && !style.families().isEmpty() && !style.families().contains("sans-serif")
                    && !style.families().contains("system-ui");
            boolean nativeDefault = typography.baselineText()
                    && !style.families().isEmpty() && style.families().get(0).equalsIgnoreCase("Edwin");
            double slash = nativeDefault ? .27 : style.families().isEmpty() ? .29 : serif ? .48 : .35;
            boolean fixedFallback = !fixed && !style.families().isEmpty() && fixedPitch(style.families());
            NativeFace namedFace = typography.baselineText() ? NativeFace.of(style.families()) : NativeFace.NONE;
            if (typography == HarmonyStructure.Typography.NATIVE_STANDARD && namedFace == NativeFace.EDWIN)
                namedFace = NativeFace.NONE;
            return new Profile(style.bold() ? 1.1 : 1, slash, fixed, fixedFallback, serif, nativeDefault, namedFace,
                    typography == HarmonyStructure.Typography.NATIVE_ROMAN);
        }

        double ems(char c) {
            if (namedFace != NativeFace.NONE) return namedFace.advance(c);
            if (nativeRoman) return nativeRomanAdvance(c);
            if (fixed) return .65;
            if (c == '/') return fixedFallback ? .65 : slashAdvance;
            double width = nativeDefault ? nativeSerifAdvance(c) : serif ? serifAdvance(c) : advance(c);
            return fixedFallback ? Math.max(.65, width) : width;
        }

        double fallback(String text) {
            if (namedFace != NativeFace.NONE) return text.chars().mapToDouble(c -> namedFace.advance((char) c)).sum();
            if (nativeRoman) return text.chars().mapToDouble(c -> nativeRomanAdvance((char) c)).sum();
            double ems = TextMetrics.ems(text);
            if (fixed || fixedFallback) {
                double mono = .65 * text.codePointCount(0, text.length());
                ems = fixed ? mono : Math.max(mono, ems);
            }
            return ems;
        }
    }

    private static final class Line {
        final ArrayList<Run> runs;
        ArrayList<Frame> frames;
        double width, inkLeft, inkRight, rise = ASCENT, drop = .65;
        double opticalRise, opticalDrop;
        final TextStyle style;
        final Profile profile;
        final List<HarmonyStructure.StyleRange> overrides;
        final HarmonyStructure.Typography typography;
        final boolean musicalParentheses, measureOptical;

        Line(boolean painting, TextStyle style, List<HarmonyStructure.StyleRange> overrides, HarmonyStructure.Typography typography,
             boolean musicalParentheses) {
            this(painting, style, overrides, typography, musicalParentheses, false);
        }

        Line(boolean painting, TextStyle style, List<HarmonyStructure.StyleRange> overrides, HarmonyStructure.Typography typography,
             boolean musicalParentheses, boolean measureOptical) {
            this.typography = typography;
            this.measureOptical = measureOptical;
            this.musicalParentheses = musicalParentheses;
            if (typography.baselineText()) {
                rise = .05;
                drop = .05;
            }
            runs = painting ? new ArrayList<>(6) : null;
            this.style = style;
            this.overrides = overrides;
            profile = Profile.of(style, typography);
        }

        void add(String text, Type type, double lift) { add(text, type, lift, -1, false); }

        void add(String text, Type type, double lift, int source) { add(text, type, lift, source, false); }

        private void add(String text, Type type, double lift, int source, boolean fallback) {
            if (text == null || text.isEmpty()) return;
            if (source < 0 || overrides.isEmpty()) {
                uniform(text, type, lift, null, fallback);
                return;
            }
            int offset = 0;
            for (var range : overrides) {
                if (range.end() <= source) continue;
                if (range.start() >= source + text.length()) break;
                int start = Math.max(0, range.start() - source), end = Math.min(text.length(), range.end() - source);
                uniform(text.substring(offset, start), type, lift, null, fallback);
                uniform(text.substring(start, end), type, lift, range, fallback);
                offset = end;
            }
            uniform(text.substring(offset), type, lift, null, fallback);
        }

        private double leftEdge() { return Math.min(0, inkLeft); }
        private double extentWidth() { return Math.max(width, inkRight) - leftEdge(); }

        private double offsetX(HarmonyStructure.StyleRange range) { return range == null ? 0 : range.x() / HarmonyFonts.scale(style); }
        private double offsetLift(HarmonyStructure.StyleRange range) { return range == null ? 0 : range.lift() / HarmonyFonts.scale(style); }

        private double absoluteX(HarmonyStructure.StyleRange range) {
            return range == null || range.origin() == null ? 0 : range.origin().shiftX() / HarmonyFonts.scale(style);
        }
        private double absoluteLift(HarmonyStructure.StyleRange range) {
            return range == null || range.origin() == null ? 0 : range.origin().shiftLift() / HarmonyFonts.scale(style);
        }
        private HarmonyStructure.ComponentOrigin origin(HarmonyStructure.StyleRange range) {
            return range == null ? null : range.origin();
        }

        private void extend(double start, double end) {
            inkLeft = Math.min(inkLeft, start);
            inkRight = Math.max(inkRight, end);
        }

        private void optical(double rise, double drop) {
            if (!measureOptical || !profile.nativeDefault() && typography != HarmonyStructure.Typography.STANDARD) return;
            opticalRise = Math.max(opticalRise, rise);
            opticalDrop = Math.max(opticalDrop, drop);
        }

        private void opticalText(String text, Type type, double lift, Profile metrics) {
            if (!measureOptical || !profile.nativeDefault() && typography != HarmonyStructure.Typography.STANDARD) return;
            double ascent = 0, descent = 0;
            if (metrics.nativeDefault()) {
                for (int i = 0; i < text.length();) {
                    int code = text.codePointAt(i);
                    i += Character.charCount(code);
                    double top, bottom = 0;
                    if (code == '♯' || code == '#') { top = .775; bottom = .065; }
                    else if (code == '♭') { top = .765; bottom = .028; }
                    else if (code == '♮') { top = .78; bottom = .05; }
                    else if (code == 'C' || code == 'G') top = .707;
                    else if (Character.isUpperCase(code)) top = .69;
                    else if (Character.isDigit(code)) top = .675;
                    else if ("bdfhklt".indexOf(code) >= 0) top = .70;
                    else if (code == '/' || code == '(' || code == ')' || code == '[' || code == ']') {
                        top = .71; bottom = code == '/' ? 0 : .035;
                    } else if (code == ',') { top = .17; bottom = .10; }
                    else {
                        top = .46;
                        if ("gjpqy".indexOf(code) >= 0) bottom = .17;
                    }
                    ascent = Math.max(ascent, top * type.height());
                    descent = Math.max(descent, bottom * type.height());
                }
            } else {
                ascent = TextMetrics.inkAscent(text) * type.height();
                descent = TextMetrics.inkDescent(text) * type.height();
                if (typography == HarmonyStructure.Typography.STANDARD
                        && text.codePoints().anyMatch(code -> "♭♯♮#()[]/".indexOf(code) >= 0)) {
                    ascent = Math.max(ascent, .85 * type.height());
                    descent = Math.max(descent, .10 * type.height());
                }
            }
            optical(lift + ascent, descent - lift);
        }

        private void uniform(String text, Type type, double lift, HarmonyStructure.StyleRange range, boolean fallback) {
            if (text.isEmpty()) return;
            if (musicalParentheses && range == null && (text.indexOf('(') >= 0 || text.indexOf(')') >= 0)) {
                int start = 0;
                for (int i = 0; i < text.length(); i++) {
                    char mark = text.charAt(i);
                    if (mark != '(' && mark != ')') continue;
                    uniform(text.substring(start, i), type, lift, null, fallback);
                    parenthesis(mark, type, lift);
                    start = i + 1;
                }
                uniform(text.substring(start), type, lift, null, fallback);
                return;
            }
            TextStyle appearance = range == null ? null : range.style();
            double factor = appearance == null ? 1 : HarmonyFonts.scale(appearance) / HarmonyFonts.scale(style);
            double dx = offsetX(range), dy = offsetLift(range);
            double start = width;
            lift += dy;
            if (factor != 1) type = new Type(type.face(), type.size() * factor, type.bold(), type.italic(), type.height() * factor);
            if (range != null && range.symbol() != null && qualityGlyph(range, type, lift, dx, appearance)) return;
            Profile metrics = appearance == null ? profile : Profile.of(appearance, typography);
            opticalText(text, type, lift, metrics);
            if (fallback) width += metrics.fallback(text) * type.size() * metrics.weight;
            else for (int i = 0; i < text.length(); i++) width += metrics.ems(text.charAt(i)) * type.size() * metrics.weight;
            if (runs != null) runs.add(new Run(text, type, start + dx + absoluteX(range), lift + absoluteLift(range),
                    appearance, origin(range), lift, width - start, 0));
            if (dx != 0) extend(start + dx, width + dx);
            if (typography.baselineText()) {
                rise = Math.max(rise, lift + TextMetrics.inkAscent(text) * type.size() + .05);
                drop = Math.max(drop, TextMetrics.inkDescent(text) * type.size() - lift + .05);
            } else if (factor != 1 || dy != 0) {
                rise = Math.max(rise, lift + .9 * type.size());
                drop = Math.max(drop, .28 * type.size() - lift);
            }
        }

        private void parenthesis(char mark, Type type, double lift) {
            var symbol = InstrumentDirection.find(mark == '(' ? "csymParensLeftTall" : "csymParensRightTall");
            double scale = .77 * type.size() / symbol.height();
            double origin = lift - .046 * type.size() + symbol.descent() * scale;
            double advance = symbol.width() * scale;
            if (runs != null) runs.add(new Run(Character.toString(symbol.code()), new Type(Face.MUSIC, 4 * scale, false, false),
                    width - symbol.left() * scale, origin, null, null, lift, advance, symbol.left() * scale));
            width += advance + .06;
            rise = Math.max(rise, origin + (symbol.height() - symbol.descent()) * scale);
            drop = Math.max(drop, symbol.descent() * scale - origin);
            optical(origin + (symbol.height() - symbol.descent()) * scale, symbol.descent() * scale - origin);
        }

        private boolean qualityGlyph(HarmonyStructure.StyleRange range, Type type, double lift, double dx, TextStyle appearance) {
            var quality = range.symbol();
            var symbol = InstrumentDirection.find(quality.smufl);
            if (symbol == null) return false;
            double scale = .78 * type.size() / 4;
            double center = switch (quality) {
                case DIMINISHED -> .66;
                case MAJOR -> .55;
                default -> .42;
            };
            double origin = lift + center * type.size() + (symbol.descent() - symbol.height() / 2) * scale;
            double advance = symbol.width() * scale + .08;
            if (runs != null) runs.add(new Run(Character.toString(symbol.code()),
                    new Type(Face.MUSIC, 4 * scale, false, false),
                    width + dx + absoluteX(range) - symbol.left() * scale, origin + absoluteLift(range), appearance,
                    origin(range), lift, symbol.width() * scale, symbol.left() * scale));
            if (dx != 0) extend(width + dx, width + dx + advance);
            width += advance;
            rise = Math.max(rise, origin + (symbol.height() - symbol.descent()) * scale);
            drop = Math.max(drop, symbol.descent() * scale - origin);
            optical(origin + (symbol.height() - symbol.descent()) * scale, symbol.descent() * scale - origin);
            return true;
        }

        private HarmonyStructure.StyleRange rangeAt(int source) {
            for (var range : overrides) {
                if (range.start() > source) break;
                if (range.end() > source) return range;
            }
            return null;
        }

        private void altered(String text, Type type, double lift, int source) {
            if (text == null || text.isEmpty()) return;
            if (!text.contains("(+") && !text.contains("(-")) {
                add(text, type, lift, source);
                return;
            }
            Matcher marks = MICRO.matcher(text);
            int offset = 0;
            while (marks.find()) {
                add(text.substring(offset, marks.start()), type, lift, source < 0 ? -1 : source + offset);
                Microtone sign;
                try {
                    double alteration = Double.parseDouble(marks.group().substring(1, marks.group().length() - 1));
                    String name = alteration == .5 ? "quarter-sharp" : alteration == -.5 ? "quarter-flat"
                            : alteration == 1.5 ? "three-quarters-sharp" : alteration == -1.5 ? "three-quarters-flat"
                            : Microtone.spelling(alteration);
                    sign = Microtone.named(name);
                } catch (IllegalArgumentException unknown) {
                    sign = null;
                }
                int position = source < 0 ? -1 : source + marks.start();
                if (sign == null) add(marks.group(), type, lift, position);
                else {
                    var range = rangeAt(position);
                    TextStyle appearance = range == null ? null : range.style();
                    double dx = offsetX(range), dy = offsetLift(range);
                    double factor = appearance == null ? 1 : HarmonyFonts.scale(appearance) / HarmonyFonts.scale(style);
                    double size = type.size() * factor;
                    double scale = .75 * size / (sign.ascent() + sign.descent());
                    double origin = lift + dy + .35 * size + (sign.descent() - sign.ascent()) * scale / 2;
                    if (runs != null) runs.add(new Run(Character.toString(sign.code()), new Type(Face.MUSIC, 4 * scale, false, false),
                            width + dx + absoluteX(range) - sign.left() * scale, origin + absoluteLift(range), appearance,
                            origin(range), lift + dy, sign.width() * scale, sign.left() * scale));
                    if (dx != 0) extend(width + dx, width + dx + sign.width() * scale);
                    width += sign.width() * scale + .08;
                    if (factor != 1 || dy != 0 || typography.baselineText()) {
                        rise = Math.max(rise, origin + sign.ascent() * scale);
                        drop = Math.max(drop, sign.descent() * scale - origin);
                    }
                    optical(origin + sign.ascent() * scale, sign.descent() * scale - origin);
                }
                offset = marks.end();
            }
            add(text.substring(offset), type, lift, source < 0 ? -1 : source + offset);
        }

        private void slash(int source) {
            width += .12;
            add("/", ROOT, 0, source);
            width += .12;
        }

        private void group(Matcher matcher, int index, Type type, double lift, int source, boolean micro) {
            String value = matcher.group(index);
            if (value == null || value.isEmpty()) return;
            int position = source + matcher.start(index);
            if (micro) altered(value, type, lift, position);
            else add(value, type, lift, position);
        }

        private boolean roman(String name, int source) {
            boolean nativeRoman = typography == HarmonyStructure.Typography.NATIVE_ROMAN;
            String[] parts = RomanHarmony.SECONDARY.split(name, -1);
            var symbols = new Matcher[parts.length];
            var pattern = nativeRoman ? RomanHarmony.NATIVE_FIGURED : RomanHarmony.FIGURED;
            for (int i = 0; i < parts.length; i++) {
                symbols[i] = pattern.matcher(parts[i]);
                if (!symbols[i].matches()) return false;
            }
            int at = source;
            for (int i = 0; i < symbols.length; i++) {
                if (i > 0) slash(at++);
                var m = symbols[i];
                group(m, 1, QUALITY, 0, at, true);
                if (nativeRoman) {
                    romanRoot(m.group(2), at + m.start(2));
                    romanQuality(m.group(3), at + m.start(3));
                } else {
                    group(m, 2, ROOT, 0, at, true);
                    group(m, 3, QUALITY, 0, at, false);
                }
                String figures = m.group(4);
                if (figures != null) {
                    double left = width;
                    int position = at + m.start(4);
                    add(figures.substring(0, 1), FIGURE, .89, position);
                    double upperEnd = width;
                    width = left;
                    add(figures.substring(1), FIGURE, nativeRoman ? 0 : -.12, position + 1);
                    width = Math.max(width, upperEnd);
                } else if (nativeRoman && m.group(5) != null && m.group(5).contains("/")) {
                    int position = at + m.start(5);
                    String figure = m.group(5);
                    add(figure.substring(0, 1), EXTENSION, .66, position);
                    add(figure.substring(1), ROOT, 0, position + 1);
                } else group(m, 5, EXTENSION, .66, at, true);
                at += parts[i].length();
            }
            return true;
        }

        private void romanRoot(String root, int source) {
            int prefix = 0;
            while (prefix < root.length() && (root.charAt(prefix) == '♭' || root.charAt(prefix) == '♯')) prefix++;
            if (prefix > 0) romanAccidentals(root.substring(0, prefix), 1.45, .78);
            altered(root.substring(prefix), ROOT, 0, source + prefix);
        }

        private void romanQuality(String quality, int source) {
            if (quality.isEmpty()) return;
            char first = quality.charAt(0);
            if (first == 'b' || first == '#' || first == 'h') {
                romanAccidentals(quality, .95, first == 'h' ? 1 : 1.26);
            } else {
                var component = switch (quality) {
                    case "0" -> HarmonyStructure.QualitySymbol.HALF_DIMINISHED;
                    case "°" -> HarmonyStructure.QualitySymbol.DIMINISHED;
                    case "+" -> HarmonyStructure.QualitySymbol.AUGMENTED;
                    default -> null;
                };
                if (component == null) add(quality, QUALITY, 0, source);
                else {
                    var symbol = InstrumentDirection.find(component.smufl);
                    boolean augmented = component == HarmonyStructure.QualitySymbol.AUGMENTED;
                    romanGlyph(symbol.code(), symbol.left(), symbol.width(), symbol.height() - symbol.descent(), symbol.descent(),
                            augmented ? .95 : .75, augmented ? .95 : 1.02);
                }
            }
        }

        private void romanAccidentals(String signs, double height, double center) {
            for (int i = 0; i < signs.length(); i++) {
                char sign = signs.charAt(i);
                var accidental = Accidental.explicit(switch (sign) {
                    case 'b', '♭' -> "flat";
                    case '#', '♯' -> "sharp";
                    default -> "natural";
                });
                int code = accidental.code();
                romanGlyph(code, 0, Accidental.inkWidth(code), accidental.inkReach(-1), accidental.inkReach(1), height, center);
            }
        }

        private void romanGlyph(int code, double left, double inkWidth, double ascent, double descent, double height, double center) {
            double scale = height / (ascent + descent);
            double origin = center + (descent - ascent) * scale / 2;
            if (runs != null) runs.add(new Run(Character.toString(code), new Type(Face.MUSIC, 4 * scale, false, false),
                    width - left * scale, origin, null, null, center, inkWidth * scale, left * scale));
            width += inkWidth * scale + .06;
            rise = Math.max(rise, origin + ascent * scale);
            drop = Math.max(drop, descent * scale - origin);
        }

        void stack(DegreeStack column, String source) {
            boolean framed = column.frame() != DegreeStack.Frame.NONE;
            double left = width + .14;
            double start = left + (framed ? .43 : 0);
            double right = start;
            boolean nativeStack = column.nativeModifierStack();
            double growth = 1, frameLeft = 0, frameRight = 0, frameLift = 0, nativeLift = 0;
            for (var range : overrides) if (range.start() < column.end() && range.end() > column.start()) {
                double factor = HarmonyFonts.scale(range.style()) / HarmonyFonts.scale(style);
                boolean uniformNative = nativeStack && range.start() <= column.start() && range.end() >= column.end();
                growth = uniformNative ? factor : Math.max(growth, factor);
                frameLeft = Math.min(frameLeft, offsetX(range));
                frameRight = Math.max(frameRight, offsetX(range));
                if (uniformNative) nativeLift = offsetLift(range);
                else frameLift = Math.max(frameLift, Math.abs(offsetLift(range)));
            }
            double rowHeight = (nativeStack ? 2.05 * column.nativeScale() : 1.24) * growth;
            double half = nativeStack ? (column.degrees().size() - 1) * rowHeight / 2 + .85 * column.nativeScale() * growth
                    : column.degrees().size() * .62 * growth;
            double centerLift = .4 + (1 - column.nativeScale() / .75 * growth) * .5;
            double lift = nativeStack ? centerLift + (column.degrees().size() - 1) * rowHeight / 2 : .8 + half - 1.08 * growth;
            Type type = nativeStack ? new Type(ROOT.face(), ROOT.size() * column.nativeScale(), false, false) : DEGREE;
            int at = column.start();
            for (String degree : column.degrees()) {
                width = start;
                int position = overrides.isEmpty() ? -1 : source.indexOf(degree, at);
                if (position >= 0 && position + degree.length() <= column.end()) at = position + degree.length();
                else position = -1;
                altered(degree, type, lift, position);
                right = Math.max(right, width);
                lift -= rowHeight;
            }
            if (framed) {
                right += frameRight;
                half += frameLift;
                if (frameLeft != 0) extend(left + frameLeft, right);
                if (runs != null) {
                    if (frames == null) frames = new ArrayList<>();
                    frames.add(new Frame(column.frame(), left + frameLeft, right + .43, half, -.8 - nativeLift));
                }
                optical(.8 + half + nativeLift, half - .8 - nativeLift);
            }
            if (nativeStack || growth > 1 || frameLift != 0) {
                rise = Math.max(rise, .8 + half + nativeLift);
                drop = Math.max(drop, half - .8 - nativeLift);
            }
            width = right + (framed ? .57 : .14);
        }

        private void pitch(String name, String suffix, int source, int suffixSource) {
            int start = 0;
            var micro = MICRO.matcher(name);
            if (micro.lookingAt()) start = micro.end();
            else while (start < name.length() && (name.charAt(start) == '♭' || name.charAt(start) == '♯')) start++;
            if (start > 0) altered(name.substring(0, start), ALTER, .32, source);
            add(name.substring(start), ROOT, 0, source + start);
            altered(suffix, ALTER, .32, suffixSource);
        }

        void chord(String name, int source) {
            if (name.isEmpty()) return;
            if (typography.baselineText()) {
                altered(name, ROOT, 0, source);
                return;
            }
            if (name.startsWith("/") && CHORD.matcher(name.substring(1)).matches()) {
                slash(source++);
                name = name.substring(1);
            } else if (name.startsWith(" on ") && CHORD.matcher(name.substring(4)).matches()) {
                add(" on ", QUALITY, 0, source);
                source += 4;
                name = name.substring(4);
            }
            var numeric = name.indexOf('/') >= 0 || name.contains(" on ") ? NUMERIC_BASS.matcher(name) : null;
            boolean numbered = numeric != null && numeric.matches();
            var chord = CHORD.matcher(numbered ? numeric.group(1) : name);
            if (!chord.matches()) {
                if (roman(name, source)) return;
                add(name, ROOT, 0, source, true);
                return;
            }
            group(chord, 1, QUALITY, 0, source, true);
            boolean jazz = typography == HarmonyStructure.Typography.JAZZ;
            String root = chord.group(2), sign = chord.group(3);
            boolean joinPrincipal = jazz && sign.isEmpty() && !root.startsWith("♭") && !root.startsWith("♯") && !root.startsWith("(");
            if (!joinPrincipal) pitch(root, sign, source + chord.start(2), source + chord.start(3));
            if (jazz) jazzExtension(chord, source, joinPrincipal ? root : "");
            else {
                group(chord, 4, QUALITY, 0, source, false);
                group(chord, 5, EXTENSION, .66, source, true);
            }
            var bass = numbered ? numeric : chord;
            int separator = numbered ? 2 : 6;
            if (bass.group(separator) != null) {
                if (bass.group(separator).equals("/")) slash(source + bass.start(separator));
                else group(bass, separator, QUALITY, 0, source, false);
                pitch(bass.group(separator + 1), bass.group(separator + 2), source + bass.start(separator + 1), source + bass.start(separator + 2));
            }
        }

        private void jazzExtension(Matcher chord, int source, String root) {
            String extension = chord.group(5);
            String quality = chord.group(4);
            int position = source + chord.start(5);
            int end = principalExtension(quality, extension);
            // The primary interval, including compound spellings such as 6/9,
            // shares the quality baseline. Suspensions use a compact lower label.
            if ("sus".equalsIgnoreCase(quality)) {
                add(root, ROOT, 0, source + chord.start(2));
                add(quality, DEGREE, 0, source + chord.start(4));
            } else {
                String principal = root + (quality == null ? "" : quality) + extension.substring(0, end);
                int start = !root.isEmpty() ? source + chord.start(2) : quality == null ? position : source + chord.start(4);
                add(principal, ROOT, 0, start);
            }
            var suspensions = JAZZ_SUSPENSION.matcher(extension);
            int at = end;
            while (suspensions.find()) {
                if (suspensions.start() < at) continue;
                altered(extension.substring(at, suspensions.start()), EXTENSION, .66, position + at);
                add(suspensions.group(), DEGREE, 0, position + suspensions.start());
                at = suspensions.end();
            }
            altered(extension.substring(at), EXTENSION, .66, position + at);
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

    private static double nativeRomanAdvance(int c) {
        return switch (c) {
            case 'V' -> .74;
            case 'I' -> .38;
            case 'v' -> .54;
            case 'i', 'j', 'l' -> .30;
            case '/' -> .27;
            default -> nativeSerifAdvance(c);
        };
    }

    // Default native standard chord advances use measured proportional-serif
    // chord outlines. A small reserve accounts for fallback faces and bearings.
    private static double nativeSerifAdvance(int c) {
        return switch (c) {
            case 'A', 'D', 'G' -> .74;
            case 'B', 'E' -> .68;
            case 'C' -> .69;
            case 'F' -> .65;
            case 'm' -> .84;
            case 'a' -> .51;
            case 'd', 'o' -> .53;
            case 'g', 'u' -> .56;
            case 's' -> .46;
            case 'i' -> .30;
            case 'j' -> .26;
            case 't' -> .29;
            case '(', ')' -> .28;
            case '0', '1', '3', '8', '9' -> .52;
            case '2' -> .50;
            case '4', '5', '6', '7' -> .51;
            case '♭' -> .42;
            case '♯' -> .48;
            default -> serifAdvance(c);
        };
    }

    private static void groups(Line line, String name, int source) {
        int offset = 0;
        for (int at; (at = name.indexOf(" | ", offset)) >= 0; offset = at + 3) {
            line.chord(name.substring(offset, at), source + offset);
            line.add(" | ", ROOT, 0, source + at);
        }
        line.chord(name.substring(offset), source + offset);
    }

    private static Line layout(String name, boolean painting, List<DegreeStack> stacks, TextStyle style) {
        return layout(name, painting, stacks, style, List.of(), HarmonyStructure.Typography.STANDARD, false);
    }

    private static Line layout(String name, boolean painting, List<DegreeStack> stacks, TextStyle style,
                               List<HarmonyStructure.StyleRange> overrides, HarmonyStructure.Typography typography,
                               boolean musicalParentheses) {
        return layout(name, painting, stacks, style, overrides, typography, musicalParentheses, false);
    }

    private static Line layout(String name, boolean painting, List<DegreeStack> stacks, TextStyle style,
                               List<HarmonyStructure.StyleRange> overrides, HarmonyStructure.Typography typography,
                               boolean musicalParentheses, boolean measureOptical) {
        var line = new Line(painting, style, overrides, typography, musicalParentheses, measureOptical);
        appendStacks(line, name, stacks);
        return line;
    }

    private static void appendStacks(Line line, String name, List<DegreeStack> stacks) {
        int offset = 0;
        for (DegreeStack stack : stacks) {
            groups(line, name.substring(offset, stack.start()), offset);
            line.stack(stack, name);
            offset = stack.end();
        }
        groups(line, name.substring(offset), offset);
    }

    private record Part(Block block, double x, double y) {}
    private record Rule(double x, double y, double endX, double endY, double thickness) {
        Rule(double x, double y, double endX, double endY) { this(x, y, endX, endY, .10); }
    }
    private record Block(Line line, double width, double rise, double drop, List<Part> parts, List<Rule> rules) {
        static Block leaf(Line line, double rise, double drop) {
            return new Block(line, line.extentWidth(), rise, drop, List.of(), List.of());
        }

        double opticalRise() {
            if (line != null) return line.measureOptical && line.profile.nativeDefault() ? line.opticalRise : rise;
            double extent = 0;
            for (Part part : parts) extent = Math.max(extent, part.block.opticalRise() - part.y);
            for (Rule rule : rules) extent = Math.max(extent, -Math.min(rule.y, rule.endY) + rule.thickness / 2);
            return extent;
        }
        double opticalDrop() {
            if (line != null) return line.measureOptical && line.profile.nativeDefault() ? line.opticalDrop : drop;
            double extent = 0;
            for (Part part : parts) extent = Math.max(extent, part.block.opticalDrop() + part.y);
            for (Rule rule : rules) extent = Math.max(extent, Math.max(rule.y, rule.endY) + rule.thickness / 2);
            return extent;
        }
    }

    record Metrics(double width, double rise, double drop) {
        double height() { return rise + drop; }
    }

    private static List<HarmonyStructure.StyleRange> localStyles(List<HarmonyStructure.StyleRange> styles, int from, int to) {
        if (styles.isEmpty()) return List.of();
        var local = new ArrayList<HarmonyStructure.StyleRange>();
        for (var range : styles) {
            int start = Math.max(from, range.start()), end = Math.min(to, range.end());
            if (start < end) local.add(new HarmonyStructure.StyleRange(start - from, end - from, range.style(), range.x(), range.lift(), range.symbol(), range.origin()));
        }
        return local;
    }

    private static Block leaf(String name, int from, int to, List<DegreeStack> stacks, boolean painting, TextStyle style,
                              HarmonyStructure structure, boolean measureOptical) {
        var local = localStacks(stacks, from, to);
        double padding = DegreeStack.padding(local);
        var line = layout(name.substring(from, to), painting, local, style, localStyles(structure.styles(), from, to),
                structure.typography(), structure.musicalParentheses(), measureOptical);
        return structure.typography().baselineText() ? Block.leaf(line, line.rise + padding, line.drop + padding)
                : Block.leaf(line, Math.max(ASCENT + padding, line.rise), Math.max(.65 + padding, line.drop));
    }

    private static List<DegreeStack> localStacks(List<DegreeStack> stacks, int from, int to) {
        List<DegreeStack> local = new ArrayList<>();
        for (DegreeStack stack : stacks)
            if (stack.start() >= from && stack.end() <= to) local.add(stack.shifted(-from));
        return local;
    }

    private static Block separator(String value, boolean bass, boolean painting, TextStyle style,
                                   List<HarmonyStructure.StyleRange> styles) {
        var line = new Line(painting, style, styles, HarmonyStructure.Typography.STANDARD, false);
        if (value.equals("/")) line.slash(0);
        else line.add(value, bass ? QUALITY : ROOT, 0, 0);
        double rise = value.isEmpty() ? 0 : styles.isEmpty() ? 1.45 : Math.max(1.45, line.rise);
        double drop = value.isEmpty() ? 0 : styles.isEmpty() ? .45 : Math.max(.45, line.drop);
        return Block.leaf(line, rise, drop);
    }

    private static Block arranged(String name, List<DegreeStack> stacks, TextStyle style, HarmonyStructure structure,
                                  boolean painting) {
        return arranged(name, stacks, style, structure, painting, structure.nativeDivider() != null);
    }

    private static Block arranged(String name, List<DegreeStack> stacks, TextStyle style, HarmonyStructure structure,
                                  boolean painting, boolean measureOptical) {
        structure.checked(name);
        boolean vertical = structure.arrangement() == HarmonyStructure.Arrangement.VERTICAL
                && (structure.nativeDivider() != null || structure.groups().stream().anyMatch(group -> group.align() != null));
        boolean horizontal = structure.arrangement() == HarmonyStructure.Arrangement.HORIZONTAL
                && structure.groups().stream().anyMatch(group -> group.vertical() != null);
        List<Block> aligned = vertical || horizontal ? new ArrayList<>() : null;
        Block combined = null;
        int previous = 0;
        for (var group : structure.groups()) {
            Block next;
            if (group.arrangedBass() && group.separatorStart() > group.start()) {
                var first = leaf(name, group.start(), group.separatorStart(), stacks, painting, style, structure, measureOptical);
                var second = leaf(name, group.bassStart(), group.end(), stacks, painting, style, structure, measureOptical);
                String text = group.textSeparator() ? name.substring(group.separatorStart(), group.bassStart()) : null;
                next = structure.nativeBass().stagger() ? nativeStagger(first, second, structure.nativeBass().scale())
                        : join(first, second, group.bassArrangement(), text, true, painting, style,
                                localStyles(structure.styles(), group.separatorStart(), group.bassStart()));
            } else next = leaf(name, group.start(), group.end(), stacks, painting, style, structure, measureOptical);
            // Native polychords display each capo shape on its own chord row, sharing one divider.
            if (structure.nativeDivider() != null && !group.capoShape().isEmpty()) {
                var shape = capoRow(name.substring(group.start(), group.end()), group.capoShape(),
                        localStacks(stacks, group.start(), group.end()), group.separatorStart() >= 0, style, structure, painting, measureOptical);
                next = horizontal(next, shape, separator("", false, painting, style, List.of()));
            }
            if (aligned != null) aligned.add(next);
            else if (combined == null) combined = next;
            else {
                String text = structure.arrangement() == HarmonyStructure.Arrangement.DEFAULT
                        ? name.substring(previous, group.start()) : null;
                combined = join(combined, next, structure.arrangement(), text, false, painting, style, List.of());
            }
            previous = group.end();
        }
        Block chord = aligned == null || aligned.isEmpty() ? combined
                : aligned.size() == 1 ? aligned.get(0)
                : vertical ? alignedStack(aligned, structure.groups(), structure.nativeDivider(), HarmonyFonts.scale(style))
                : alignedRow(aligned, structure.groups(), separator("/", false, painting, style, List.of()));
        if (structure.capo().isEmpty() || structure.nativeDivider() != null) return chord;
        boolean hasBass = structure.groups().stream().anyMatch(group -> group.separatorStart() >= 0);
        var shape = capoRow(name, structure.capo(), stacks, hasBass, style, structure, painting, measureOptical);
        return horizontal(chord, shape, separator("", false, painting, style, List.of()));
    }

    private static Block capoRow(String name, String text, List<DegreeStack> stacks, boolean hasBass,
                                 TextStyle style, HarmonyStructure structure, boolean painting, boolean measureOptical) {
        var capoStacks = capoStacks(name, text, stacks);
        var capoStructure = HarmonyStructure.nativeTypography(text, structure.typography(), structure.baselines(),
                structure.musicalParentheses(), !capoStacks.isEmpty());
        if (hasBass && structure.nativeBass().styled()) capoStructure = capoStructure.withNativeBass(text, text.lastIndexOf('/'), style, structure.nativeBass());
        capoStructure = capoStructure.withJazz(text, style, structure.jazzStyle());
        if (!capoStacks.isEmpty() || capoStructure.nativeBass().stagger()) {
            var body = arranged(text, capoStacks, style, capoStructure, painting, true);
            return framedCapo(body, style, structure.typography(), painting);
        }
        var shape = new Line(painting, style, capoStructure.styles(), structure.typography(), structure.musicalParentheses(), measureOptical);
        shape.add("(", ROOT, 0);
        shape.chord(text, 0);
        shape.add(")", ROOT, 0);
        return Block.leaf(shape, shape.rise, shape.drop);
    }

    private static Block framedCapo(Block body, TextStyle style, HarmonyStructure.Typography typography, boolean painting) {
        double rim = .64, width = body.width + 2 * rim;
        double frameRise = body.opticalRise() + .03, frameDrop = body.opticalDrop() + .03;
        double rise = Math.max(body.rise, frameRise), drop = Math.max(body.drop, frameDrop);
        var border = new Line(painting, style, List.of(), typography, false, true);
        border.width = width;
        border.optical(frameRise, frameDrop);
        if (painting) {
            border.frames = new ArrayList<>();
            border.frames.add(new Frame(DegreeStack.Frame.ROUND, .05, width - .05, (frameRise + frameDrop) / 2, (frameDrop - frameRise) / 2));
        }
        return new Block(null, width, rise, drop, List.of(new Part(Block.leaf(border, frameRise, frameDrop), 0, 0),
                new Part(body, rim, 0)), List.of());
    }

    private static List<DegreeStack> capoStacks(String original, String shape, List<DegreeStack> stacks) {
        List<DegreeStack> relocated = new ArrayList<>();
        int offset = 0;
        for (var stack : stacks) {
            if (!stack.nativeModifierStack()) continue;
            int start = shape.indexOf(original.substring(stack.start(), stack.end()), offset);
            if (start >= 0) {
                relocated.add(stack.shifted(start - stack.start()));
                offset = start + stack.end() - stack.start();
            }
        }
        return relocated;
    }

    private static Block alignedStack(List<Block> blocks, List<HarmonyStructure.Group> groups, HarmonyStructure.Divider divider, double scale) {
        double padding = divider == null ? .24 : 0;
        double clearance = divider == null ? .325 : (divider.spacing() + divider.thickness() / 2) / scale;
        double thickness = divider == null ? .10 : divider.thickness() / scale;
        double width = blocks.stream().mapToDouble(Block::width).max().orElseThrow() + padding;
        var parts = new ArrayList<Part>();
        var rules = new ArrayList<Rule>();
        double y = 0;
        for (int i = blocks.size() - 1; i >= 0; i--) {
            var block = blocks.get(i);
            var alignment = groups.get(i).align();
            double x = alignment == Align.LEFT ? padding / 2 : alignment == Align.RIGHT ? width - block.width - padding / 2 : (width - block.width) / 2;
            parts.add(new Part(block, x, y));
            if (i > 0) {
                double lowerRise = divider == null ? block.rise : block.opticalRise();
                double upperDrop = divider == null ? blocks.get(i - 1).drop : blocks.get(i - 1).opticalDrop();
                double line = y - lowerRise - clearance;
                if (thickness > 0) rules.add(new Rule(0, line, width, line, thickness));
                y = line - clearance - upperDrop;
            }
        }
        java.util.Collections.reverse(parts);
        double rise = blocks.get(0).rise - y, drop = blocks.get(blocks.size() - 1).drop;
        if (divider != null) for (Part part : parts) {
            rise = Math.max(rise, part.block.rise - part.y);
            drop = Math.max(drop, part.block.drop + part.y);
        }
        return new Block(null, width, rise, drop, parts, rules);
    }

    private static Block alignedRow(List<Block> blocks, List<HarmonyStructure.Group> groups, Block separator) {
        double rise = Math.max(separator.rise, blocks.stream().mapToDouble(Block::rise).max().orElseThrow());
        double drop = Math.max(separator.drop, blocks.stream().mapToDouble(Block::drop).max().orElseThrow());
        var parts = new ArrayList<Part>();
        double x = 0;
        for (int i = 0; i < blocks.size(); i++) {
            if (i > 0) {
                parts.add(new Part(separator, x, 0));
                x += separator.width;
            }
            var block = blocks.get(i);
            var alignment = groups.get(i).vertical();
            double y = alignment == null ? 0 : switch (alignment) {
                case BASELINE -> 0;
                case TOP -> block.rise - rise;
                case MIDDLE -> (block.rise - block.drop - rise + drop) / 2;
                case BOTTOM -> drop - block.drop;
            };
            parts.add(new Part(block, x, y));
            x += block.width;
        }
        return new Block(null, x, rise, drop, parts, List.of());
    }

    private static Block join(Block first, Block second, HarmonyStructure.Arrangement arrangement, String text,
                              boolean bass, boolean painting, TextStyle style, List<HarmonyStructure.StyleRange> styles) {
        return switch (arrangement) {
            case DEFAULT, HORIZONTAL -> horizontal(first, second, separator(text == null ? "/" : text, bass, painting, style, styles));
            case VERTICAL -> vertical(first, second, text == null ? null : separator(text, bass, painting, style, styles));
            case DIAGONAL -> diagonal(first, second, text == null ? null : separator(text, bass, painting, style, styles));
        };
    }

    private static Block horizontal(Block first, Block second, Block join) {
        double right = first.width + join.width;
        return new Block(null, right + second.width, Math.max(Math.max(first.rise, second.rise), join.rise),
                Math.max(Math.max(first.drop, second.drop), join.drop),
                List.of(new Part(first, 0, 0), new Part(join, first.width, 0), new Part(second, right, 0)), List.of());
    }

    private static Block vertical(Block upper, Block lower, Block join) {
        double width = Math.max(upper.width, lower.width) + .24;
        double y;
        var parts = new ArrayList<Part>();
        Part connector = null;
        List<Rule> rules = List.of();
        if (join == null) {
            double line = -lower.rise - .325;
            y = line - .325 - upper.drop;
            rules = List.of(new Rule(0, line, width, line));
        } else {
            width = Math.max(width, join.width + .24);
            double baseline = -lower.rise - .25 - join.drop;
            y = baseline - join.rise - .25 - upper.drop;
            connector = new Part(join, (width - join.width) / 2, baseline);
        }
        parts.add(new Part(upper, (width - upper.width) / 2, y));
        if (connector != null) parts.add(connector);
        parts.add(new Part(lower, (width - lower.width) / 2, 0));
        return new Block(null, width, upper.rise - y, lower.drop, parts, rules);
    }

    private static Block nativeStagger(Block chord, Block bass, double scale) {
        double start = chord.width - .55 * scale - .06;
        double end = start + 1.53 * scale;
        double bassX = chord.width + .42 * scale, bassY = 1.96 * scale;
        double half = .075 * scale;
        var slash = new Rule(start, .70 * scale, end, -.39 * scale, 2 * half);
        double width = Math.max(chord.width, Math.max(end + half, bassX + bass.width));
        double rise = Math.max(chord.rise, Math.max(bass.rise - bassY, .39 * scale + half));
        double drop = Math.max(chord.drop, Math.max(bassY + bass.drop, .70 * scale + half));
        return new Block(null, width, rise, drop, List.of(new Part(chord, 0, 0), new Part(bass, bassX, bassY)), List.of(slash));
    }

    private static Block diagonal(Block upper, Block lower, Block join) {
        double y = -Math.max(1.1, Math.min(2.2, (upper.rise + upper.drop + lower.rise + lower.drop) / 4));
        double gap = join == null ? 1.15 : join.width + .24;
        double rise = Math.max(upper.rise - y, lower.rise), drop = Math.max(lower.drop, upper.drop + y);
        var parts = new ArrayList<Part>();
        parts.add(new Part(upper, 0, y));
        List<Rule> rules = List.of();
        if (join == null) rules = List.of(new Rule(upper.width + .16, -.15, upper.width + gap - .16, y - .8));
        else {
            parts.add(new Part(join, upper.width + .12, y / 2));
            rise = Math.max(rise, join.rise - y / 2);
            drop = Math.max(drop, join.drop + y / 2);
        }
        parts.add(new Part(lower, upper.width + gap, 0));
        return new Block(null, upper.width + gap + lower.width, rise, drop, parts, rules);
    }

    private record PlacedRun(Run run, double x, double y) {}

    private static void visitRuns(Block block, double x, double y, java.util.function.Consumer<PlacedRun> visitor) {
        if (block.line != null) {
            double left = x - block.line.leftEdge();
            for (var run : block.line.runs) visitor.accept(new PlacedRun(run, left + run.x, y));
        }
        for (var part : block.parts) visitRuns(part.block, x + part.x, y + part.y, visitor);
    }

    record Resolved(HarmonyStructure structure, double left, double right, double rise, double drop) {}
    private record OriginPoint(double x, double y) {}

    /**
     * Explicit child origins belong to the beat/staff, independently of the
     * harmony's anchor. Resolve them after normal chord arrangement so they
     * move their own runs without changing the positions of other components.
     */
    static Resolved resolveAbsolute(String name, List<DegreeStack> stacks, TextStyle style, HarmonyStructure structure,
                                    double x, double baseline, double beat, double staffTop) {
        var block = arranged(name, stacks, style, structure, true);
        double scale = HarmonyFonts.scale(style);
        var metrics = new Metrics(block.width * scale, block.rise * scale, block.drop * scale);
        TextFrame frame = style.enclosure().visible() ? frame(metrics, style) : null;
        double width = frame == null ? metrics.width : frame.width();
        double content = (width - metrics.width) / (2 * scale);
        var points = new java.util.HashMap<HarmonyStructure.ComponentOrigin, OriginPoint>();
        visitRuns(block, content, 0, located -> {
            var run = located.run;
            if (run.origin != null && !run.origin.resolved())
                points.putIfAbsent(run.origin, new OriginPoint((located.x + run.bearing) * scale,
                        (located.y - run.anchorLift) * scale));
        });
        var origins = new java.util.HashMap<HarmonyStructure.ComponentOrigin, HarmonyStructure.ComponentOrigin>();
        var styles = new ArrayList<HarmonyStructure.StyleRange>();
        for (var range : structure.styles()) {
            var origin = range.origin();
            OriginPoint point = points.get(origin);
            if (point != null) {
                origin = origins.computeIfAbsent(origin, key -> key.resolved(
                        key.defaultX() == null ? 0 : beat + key.defaultX() + range.x() - x - point.x,
                        key.defaultY() == null ? 0 : baseline + point.y - staffTop + key.defaultY() + range.lift()));
            }
            styles.add(new HarmonyStructure.StyleRange(range.start(), range.end(), range.style(), range.x(), range.lift(),
                    range.symbol(), origin));
        }
        var resolved = new HarmonyStructure(structure.arrangement(), structure.groups(), styles, structure.typography(), structure.baselines(),
                structure.musicalParentheses(), structure.capo(), structure.minimumSpacing(), structure.nativeBass(), structure.nativeDivider(), structure.jazzStyle(),
                structure.fixedFont());
        var placed = arranged(name, stacks, style, resolved, true);
        var bounds = new double[]{0, width, frame == null ? metrics.rise : frame.ascent(),
                frame == null ? metrics.drop : frame.height() - frame.ascent()};
        visitRuns(placed, content, 0, located -> {
            var run = located.run;
            if (run.origin == null || !run.origin.resolved()) return;
            double left = (located.x + run.bearing) * scale;
            double y = (located.y - run.lift) * scale;
            bounds[0] = Math.min(bounds[0], left);
            bounds[1] = Math.max(bounds[1], left + run.inkWidth * scale);
            bounds[2] = Math.max(bounds[2], -y + .9 * run.type.size() * scale);
            bounds[3] = Math.max(bounds[3], y + .28 * run.type.size() * scale);
        });
        return new Resolved(resolved, bounds[0], bounds[1], bounds[2], bounds[3]);
    }

    record HorizontalReach(double left, double right) {}

    private static final class ComponentExtent {
        final double first;
        double left, right;
        ComponentExtent(double start, double end) { first = left = start; right = end; }
        void include(double start, double end) { left = Math.min(left, start); right = Math.max(right, end); }
    }

    /** Reserve the actual width of beat-relative components before systems are laid out. */
    static HorizontalReach absoluteReach(String name, List<DegreeStack> stacks, TextStyle style,
                                         HarmonyStructure structure, double left, double right) {
        double scale = HarmonyFonts.scale(style);
        var block = arranged(name, stacks, style, structure, true);
        var extents = new java.util.HashMap<HarmonyStructure.ComponentOrigin, ComponentExtent>();
        visitRuns(block, 0, 0, located -> {
            var run = located.run;
            if (run.origin == null || run.origin.defaultX() == null) return;
            double first = (located.x + run.bearing) * scale, end = first + run.inkWidth * scale;
            extents.computeIfAbsent(run.origin, ignored -> new ComponentExtent(first, end)).include(first, end);
        });
        for (var range : structure.styles()) {
            var origin = range.origin();
            var extent = extents.get(origin);
            if (extent == null) continue;
            double x = origin.defaultX() + range.x();
            left = Math.max(left, extent.first - extent.left - x);
            right = Math.max(right, x + extent.right - extent.first);
        }
        return new HorizontalReach(left, right);
    }

    static Metrics metrics(String name, List<DegreeStack> stacks, TextStyle style, HarmonyStructure structure) {
        double scale = HarmonyFonts.scale(style);
        if (!structure.arranged()) {
            double padding = DegreeStack.padding(stacks);
            return new Metrics(layout(name, false, stacks, style).width * scale,
                    (ASCENT + padding) * scale, (.65 + padding) * scale);
        }
        Block block = arranged(name, stacks, style, structure, false);
        return new Metrics(block.width * scale, block.rise * scale, block.drop * scale);
    }

    // Reserve the slightly deeper descenders of metric-compatible fallback serif faces.
    static double opticalDropForClearance(Metrics nominal, Metrics optical, double scale) {
        return Math.max(optical.drop(), Math.min(optical.drop() + .08, nominal.drop() - .05 * scale));
    }

    static boolean plainLetterChord(String name) {
        var match = CHORD.matcher(name);
        return match.matches() && Character.isLetter(match.group(2).codePointBefore(match.group(2).length()));
    }

    /** Ink bounds for an ordinary, unarranged chord in the generic text face. */
    static Metrics plainOpticalMetrics(String name, TextStyle style) {
        var line = layout(name, false, List.of(), style, List.of(), HarmonyStructure.Typography.STANDARD, false, true);
        double scale = HarmonyFonts.scale(style);
        // Retain a small allowance for platform fallback sans glyphs.
        return new Metrics(line.width * scale, (line.opticalRise + .12) * scale, (line.opticalDrop + .12) * scale);
    }

    static Metrics opticalMetrics(String name, List<DegreeStack> stacks, TextStyle style, HarmonyStructure structure) {
        if (!structure.arranged()) return metrics(name, stacks, style, structure);
        double scale = HarmonyFonts.scale(style);
        Block block = arranged(name, stacks, style, structure, false, true);
        return new Metrics(block.width * scale, block.opticalRise() * scale, block.opticalDrop() * scale);
    }

    static double width(String name, List<DegreeStack> stacks) {
        return width(name, stacks, HarmonyFonts.BASE);
    }

    static double width(String name, List<DegreeStack> stacks, TextStyle style) {
        double width = layout(name, false, stacks, style).width * HarmonyFonts.scale(style);
        return style.enclosure().visible() ? frame(width, stacks, style).width() : width;
    }

    static double width(String name, List<DegreeStack> stacks, TextStyle style, HarmonyStructure structure) {
        if (!structure.arranged()) return width(name, stacks, style);
        var metrics = metrics(name, stacks, style, structure);
        return style.enclosure().visible() ? frame(metrics, style).width() : metrics.width();
    }

    static TextFrame frame(String name, List<DegreeStack> stacks, TextStyle style) {
        return frame(layout(name, false, stacks, style).width * HarmonyFonts.scale(style), stacks, style);
    }

    static TextFrame frame(String name, List<DegreeStack> stacks, TextStyle style, HarmonyStructure structure) {
        if (!structure.arranged()) return frame(name, stacks, style);
        return frame(metrics(name, stacks, style, structure), style);
    }

    private static TextFrame frame(Metrics metrics, TextStyle style) {
        double stroke = style.enclosure().stroke();
        return TextFrame.fit(style.enclosure(), metrics.width + stroke, metrics.height() + stroke,
                (metrics.rise - metrics.drop) / 2, 0, List.of());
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
        draw(pen, name, x, y, align, stacks, style, HarmonyStructure.NONE);
    }

    static void draw(Drawing pen, String name, double x, double y, Align align, List<DegreeStack> stacks, TextStyle style,
                     HarmonyStructure structure) {
        Line line = structure.arranged() ? null : layout(name, true, stacks, style);
        Block block = structure.arranged() ? arranged(name, stacks, style, structure, true) : null;
        double width = block == null ? line.width : block.width;
        double scale = HarmonyFonts.scale(style);
        if (style.enclosure().visible()) {
            var frame = block == null ? frame(width * scale, stacks, style)
                    : frame(new Metrics(width * scale, block.rise * scale, block.drop * scale), style);
            double half = frame.width() / 2;
            if (align == Align.LEFT) x += half;
            if (align == Align.RIGHT) x -= half;
            var enclosure = style.enclosure();
            // Native circle chord frames draw their authored outline without a background.
            frame.border(pen, enclosure.shape() == Enclosure.Shape.CIRCLE ? enclosure.withoutBackground() : enclosure, x - half, y);
            align = Align.CENTER;
        }
        boolean colored = style.argb() != NoteColors.BLACK;
        if (colored) pen.color(style.argb());
        if (scale != 1) {
            pen.scale(x, y, scale);
            x = y = 0;
        }
        double left = switch (align) {
            case CENTER -> x - width / 2;
            case RIGHT -> x - width;
            case LEFT -> x;
        };
        // The styled text backend defaults to serif. Preserve the chord face
        // when only an underline or strike was requested.
        if (style.families().isEmpty() && style.decoration().visible()) style = style.withFamilies(List.of("sans-serif"));
        if (block == null) paintLine(pen, line, left, y, style);
        else paint(pen, block, left, y, style);
        if (scale != 1) pen.restore();
        if (colored) pen.restore();
    }

    private static void paint(Drawing pen, Block block, double left, double y, TextStyle style) {
        if (block.line != null) paintLine(pen, block.line, left, y, style);
        else {
            for (Rule rule : block.rules) {
                pen.begin("HarmonySeparator", rule.thickness, false, false);
                pen.move(left + rule.x, y + rule.y);
                pen.line(left + rule.endX, y + rule.endY);
                pen.end();
            }
            for (Part part : block.parts) paint(pen, part.block, left + part.x, y + part.y, style);
        }
    }

    private static void paintLine(Drawing pen, Line line, double left, double y, TextStyle style) {
        left -= line.leftEdge();
        if (line.frames != null) for (var frame : line.frames) frame.draw(pen, left, y);
        for (Run run : line.runs) {
            Type type = run.type;
            TextStyle appearance = run.appearance == null ? style : run.appearance;
            if (line.typography.baselineText()) {
                NativeFace face = run.appearance == null ? line.profile.namedFace : NativeFace.of(appearance.families());
                appearance = face.withFallback(appearance);
            }
            if (appearance.families().isEmpty() && appearance.decoration().visible()) appearance = appearance.withFamilies(List.of("sans-serif"));
            boolean ownColor = appearance.argb() != style.argb();
            if (ownColor) pen.color(appearance.argb());
            if (type.face() == Face.MUSIC) pen.text(run.text, left + run.x, y - run.lift, Align.LEFT, type, false);
            else if (!appearance.families().isEmpty()) {
                var span = new StyledText.Run(run.text, appearance.withSize(type.size()));
                pen.styled(new StyledText(run.text, List.of(span)), left + run.x, y - run.lift, Align.LEFT);
            } else {
                if (appearance.bold() || appearance.italic()) type = new Type(type.face(), type.size(), appearance.bold(), appearance.italic());
                pen.text(run.text, left + run.x, y - run.lift, Align.LEFT, type, false);
            }
            if (ownColor) pen.restore();
        }
    }
}
