package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Printed return signs and instructions. Sound-only jumps never create ink. */
final class Navigation {
    private Navigation() {}

    // Pure music split by formatting tags uses the music-text line baseline.
    private static final double FORMATTED_MUSIC_LINE_SIZE = 2.367;

    // Some conversions keep only staff text at the closing beat.
    private static final java.util.regex.Pattern INSTRUCTION = java.util.regex.Pattern.compile(
            "(?i)(?:Fine|To\\s+Coda|D\\.?\\s*[CS]\\.?(?:\\s+al\\s+(?:Fine|Coda))?)\\.?");

    static boolean instruction(Time time, String text) {
        return time.compareTo(Time.ZERO) > 0 && INSTRUCTION.matcher(text).matches();
    }

    static String symbol(String name) {
        return switch (name) {
            case "segno" -> "\ue047";
            case "coda" -> "\ue048";
            case "codaSquare" -> "\ue049";
            case "segnoSerpent1" -> "\ue04a";
            case "segnoSerpent2" -> "\ue04b";
            default -> "";
        };
    }

    static boolean hasSign(String value) {
        for (int i = 0; i < value.length(); i++) if (sign(value.charAt(i))) return true;
        return false;
    }

    private static boolean sign(char c) { return c >= 0xe047 && c <= 0xe04b; }

    static boolean jumpWords(Element direction) {
        for (var sound : children(direction, "sound"))
            if (sound.hasAttribute("dalsegno") || sound.hasAttribute("tocoda")
                    || sound.hasAttribute("fine") || "yes".equals(sound.getAttribute("dacapo"))) return true;
        return false;
    }

    private static String xmlSymbol(Element item) {
        String name = item.getAttribute("smufl");
        String value = symbol(name.startsWith(item.getTagName()) ? name : "");
        return value.isEmpty() ? symbol(item.getTagName()) : value;
    }

    /** A barline sign belongs to the boundary; its full-size repeat glyph is independent of text size. */
    static Direction musicXml(Element item, Time time, boolean below, boolean closing) {
        String value = xmlSymbol(item);
        TextStyle style = new TextStyle(false, false, 2).withColor(NoteColors.color(item, NoteColors.BLACK));
        var words = new StyledText(value, List.of(new StyledText.Run(value, style))).nativeNavigationMusic();
        var source = LabelPlacement.musicXml(item);
        double x = source.x() + (source.measureX() == null ? 0 : source.measureX());
        var position = new LabelPlacement(null, source.staffY(), x, source.y(), Align.CENTER,
                source.vertical(), false, true, .5);
        return new Direction(time, closing ? Mark.REPEAT_MARKER : Mark.REPEAT_OPEN_MARKER, words,
                below, style, -1, null).positioned(position);
    }

    /** A direction-type sign is staff text attached to the written beat, not a barline marker. */
    static Direction musicXmlDirection(Element item, Time time, boolean below) {
        String value = xmlSymbol(item);
        TextStyle style = new TextStyle(false, false, 2).withColor(NoteColors.color(item, NoteColors.BLACK));
        var words = new StyledText(value, List.of(new StyledText.Run(value, style))).nativeMusic(false);
        return new Direction(time, Mark.WORDS, words, below, style, -1, null)
                .positioned(musicXmlTextPosition(item, below, .5));
    }

    static LabelPlacement musicXmlWordsPosition(Element item, boolean below) {
        return musicXmlTextPosition(item, below, .555);
    }

    private static LabelPlacement musicXmlTextPosition(Element item, boolean below, double clearance) {
        var source = LabelPlacement.musicXml(item);
        boolean defaultBelow = below && source.staffY() == null;
        return new LabelPlacement(source.measureX(), defaultBelow ? Double.valueOf(2.5) : source.staffY(),
                source.x() + (source.measureX() == null ? .10 : 0), source.y(), source.align(),
                defaultBelow ? LabelPlacement.Vertical.TOP : source.vertical(), defaultBelow, true, clearance);
    }

    static boolean nativeMark(Mark mark) { return mark == Mark.REPEAT_MARKER || mark == Mark.REPEAT_OPEN_MARKER || mark == Mark.REPEAT_JUMP; }

    static boolean closing(Mark mark) { return mark == Mark.REPEAT_MARKER || mark == Mark.REPEAT_JUMP || mark == Mark.JUMP; }

    static boolean opening(Mark mark) { return mark == Mark.SIGN || mark == Mark.REPEAT_OPEN_MARKER; }

    private static double format(Element root) {
        try { return Double.parseDouble(root.getAttribute("version")); }
        catch (NumberFormatException ignored) { return 0; }
    }

    static void nativeItem(Element item, boolean below, List<Direction> result, Element defaults) {
        var root = item.getOwnerDocument().getDocumentElement();
        double format = format(root);
        boolean typed = format >= 3 && (!text(root, "programVersion").isEmpty() || format >= 4.60);
        if (typed) {
            if (item.getParentNode() instanceof Element parent && parent.getTagName().equals("voice")) return;
            nativeRepeat(item, below, result, defaults, format < 4.60);
            return;
        }
        boolean jump = item.getTagName().equals("Jump");
        String label = text(item, "label");
        boolean closing = jump || label.equals("fine") || label.equals("tocoda");
        Mark mark = closing ? Mark.JUMP : Mark.SIGN;
        TextStyle style = TextStyle.standard(mark);
        StyledText words = NativeText.read(item, style);
        if (words.value().isBlank()) {
            String fallback = jump ? jumpText(item) : switch (label) {
                case "fine" -> "Fine";
                case "tocoda" -> "To Coda";
                case "codab" -> symbol("coda");
                default -> symbol(label);
            };
            if (fallback.isEmpty()) return;
            words = new StyledText(fallback);
        }
        result.add(new Direction(Time.ZERO, mark, words, below, style, -1, null));
    }

    private static void nativeRepeat(Element item, boolean below, List<Direction> result, Element defaults, boolean oldAnchor) {
        boolean jump = item.getTagName().equals("Jump");
        String type = oldAnchor ? text(item, "label") : text(item, "markerType");
        boolean typed = oldAnchor || !type.isBlank();
        boolean right = type.equals("coda") || type.equals("fine");
        Mark mark = jump ? Mark.REPEAT_JUMP : typed && !right ? Mark.REPEAT_OPEN_MARKER : Mark.REPEAT_MARKER;
        var named = oldAnchor || typed && !afterMarkerType(item, "style") ? null : NativeAnnotationStyle.named(item);
        String prefix = named == null ? jump || typed && right ? "repeatRight" : "repeatLeft" : named.prefix();
        TextStyle style = named == null ? new TextStyle(false, false, 2) : named.appearance();
        if (defaults != null) {
            style = NativeText.font(defaults, prefix + "Font", style, false)
                    .withEnclosure(Enclosure.nativeFrame(defaults, prefix + "Frame", style.enclosure()));
            if (text(item, "placement").isBlank() && number(defaults, prefix + "Placement", 0) == 1) below = true;
        }
        style = Enclosure.nativeItem(item, style);
        var words = NativeText.readAnnotation(item, style, true);
        if (words.value().isBlank()) {
            if (jump || !typed || !oldAnchor && afterMarkerType(item, "text")) return;
            String fallback = defaultMarker(type);
            if (fallback.isEmpty()) return;
            words = new StyledText(fallback);
        }
        if (words.runs().isEmpty()) words = words.withRuns(List.of(new StyledText.Run(words.value(), style)));
        var dependent = StyledText.NativeScale.Scope.SCORE;
        var inherited = named == null ? NativeTextSizing.scope(defaults, prefix, dependent) : named.scope(defaults, dependent);
        words = normalizeText(words, style).nativeScope(NativeTextSizing.localScope(item, inherited, dependent)).nativeNavigationMusic();
        if (named != null && !prefix.equals("repeatLeft") && !prefix.equals("repeatRight"))
            words = NativeText.musicSize(words, defaults, prefix, named.musicPoints(), 18);
        var position = LabelPlacement.nativeRepeat(item, defaults, prefix, below);
        result.add(new Direction(Time.ZERO, mark, words, below, style, -1, null).positioned(position));
    }

    private static boolean afterMarkerType(Element item, String property) {
        boolean typeSeen = false;
        for (Element child : children(item, null)) {
            if (child.getTagName().equals("markerType")) typeSeen = true;
            else if (typeSeen && child.getTagName().equals(property)) return true;
        }
        return false;
    }

    private static String defaultMarker(String type) {
        return switch (type) {
            case "segno" -> symbol("segno");
            case "varsegno" -> symbol("segnoSerpent1");
            case "coda" -> "To Coda";
            case "varcoda" -> symbol("codaSquare");
            case "codab" -> symbol("coda");
            case "codetta" -> symbol("coda") + symbol("coda");
            case "fine" -> "Fine";
            default -> "";
        };
    }

    private static boolean music(char c) { return NativeTextSymbol.inline(c, false) != null; }

    /** Repeat text typeset music glyphs at a common baseline regardless of inline text font tags. */
    private static StyledText normalizeText(StyledText source, TextStyle base) {
        String value = source.value();
        if (!value.chars().anyMatch(c -> music((char) c))) return source;
        boolean text = value.chars().anyMatch(c -> !Character.isWhitespace(c) && !music((char) c));
        double size = text ? source.runs().stream().filter(run -> run.text().chars()
                        .anyMatch(c -> !Character.isWhitespace(c) && !music((char) c)))
                .findFirst().map(run -> run.style().size()).orElse(base.size())
                : source.runs().size() > 1 ? FORMATTED_MUSIC_LINE_SIZE : base.size();
        boolean[] omit = new boolean[value.length()];
        for (int i = 1; i + 1 < value.length(); i++) {
            if (!music(value.charAt(i - 1)) || value.charAt(i) != ' ') continue;
            int end = i;
            while (end < value.length() && value.charAt(end) == ' ') end++;
            if (end < value.length() && music(value.charAt(end))) java.util.Arrays.fill(omit, i, end, true);
        }
        var runs = new java.util.ArrayList<StyledText.Run>();
        var result = new StringBuilder();
        int offset = 0;
        for (var run : source.runs()) {
            var part = new StringBuilder();
            for (int i = 0; i < run.text().length(); i++) {
                if (!omit[offset + i]) part.append(run.text().charAt(i));
            }
            offset += run.text().length();
            for (int i = 0; i < part.length();) {
                boolean glyphs = music(part.charAt(i));
                int end = i + 1;
                while (end < part.length() && glyphs == music(part.charAt(end))) end++;
                String fragment = part.substring(i, end);
                if (!glyphs && !fragment.isBlank()) size = run.style().size();
                runs.add(new StyledText.Run(fragment, glyphs ? run.style().withSize(size) : run.style()));
                result.append(fragment);
                i = end;
            }
        }
        return new StyledText(result.toString(), runs);
    }

    private static String jumpText(Element item) {
        String start = switch (text(item, "jumpTo")) {
            case "start" -> "D.C.";
            case "segno" -> "D.S.";
            default -> "";
        };
        if (start.isEmpty()) return "";
        return start + switch (text(item, "playUntil")) {
            case "fine" -> " al Fine";
            case "coda" -> " al Coda";
            default -> "";
        };
    }

    // Bravura ink extents in staff spaces relative to each glyph's baseline.
    private record Bounds(double width, double ascent, double descent) {}
    private static final Bounds[] SIGNS = {
        new Bounds(2.20, 3.04, .11), new Bounds(3.82, 3.60, .64), new Bounds(3.29, 3.62, .62),
        new Bounds(1.62, 4.13, .14), new Bounds(1.62, 4.13, .14)
    };

    private record Part(StyledText.Run run, Bounds box) {}
    private record Block(List<Part> parts, double width, double ascent, double descent) {}

    static double width(Direction d) {
        if (!nativeMark(d.mark())) return layout(d).width;
        if (d.style().enclosure().visible()) return TextFrame.rehearsal(d.content(), d.style()).width();
        return d.content().width(d.style().size(), TextMetrics::instrumentEms);
    }

    static int pathCount(StyledText text) {
        if (text.runs().isEmpty()) return text.value().isBlank() ? 0 : 1;
        int count = 0;
        for (var run : text.runs()) {
            boolean music = false, visible = false;
            for (int i = 0; i < run.text().length(); i++) {
                char c = run.text().charAt(i);
                if (Character.isWhitespace(c)) continue;
                boolean glyph = text.inline(c) != null;
                if (!visible || glyph != music) count++;
                visible = true;
                music = glyph;
            }
        }
        return count;
    }

    private static Block layout(Direction d) {
        var parts = new java.util.ArrayList<Part>();
        var runs = d.content().runs();
        if (runs.isEmpty()) runs = List.of(new StyledText.Run(d.value(), d.style()));
        double width = 0, ascent = 0, descent = 0;
        for (var run : runs) {
            String value = run.text();
            for (int i = 0; i < value.length();) {
                int end = i + 1;
                char c = value.charAt(i);
                if (!sign(c)) while (end < value.length() && !sign(value.charAt(end))) end++;
                var part = new StyledText.Run(value.substring(i, end), run.style());
                Bounds b = sign(c) ? SIGNS[c - 0xe047]
                        : new Bounds(part.width(), run.style().size() * .85, run.style().size() * .25);
                width += b.width;
                ascent = Math.max(ascent, b.ascent);
                descent = Math.max(descent, b.descent);
                parts.add(new Part(part, b));
                i = end;
            }
        }
        return new Block(parts, width, ascent, descent);
    }

    /** Place mixed labels such as “To” followed by a coda sign as a single obstacle. */
    static void draw(Direction d, double at, List<Ink> ink, List<Expressions.Range> ranges,
                     double left, double right, double top, double height, double staffScale) {
        if (nativeMark(d.mark())) {
            drawNative(d, at, ink, ranges, left, right, top, height, staffScale);
            return;
        }
        Block block = layout(d);
        double width = block.width;
        double start = at - (d.mark() == Mark.JUMP ? width : width / 2);
        double x = Math.max(left - 1, Math.min(start, right - width));
        double edge = Expressions.edge(ranges, x - .3, x + width + .3, d.below(), top, height);
        double y = d.below() ? edge + .9 + block.ascent : edge - .9 - block.descent;
        ranges.add(new Expressions.Range(x - .3, x + width + .3, y - block.ascent, y + block.descent));
        for (var part : block.parts) {
            var run = part.run();
            char c = run.text().charAt(0);
            if (sign(c)) ink.add(new Glyph(c, x, y, 1));
            else ink.add(new Label(d.mark(), run.text(), x, y, run.style()));
            x += part.box().width;
        }
    }

    private static void drawNative(Direction d, double at, List<Ink> ink, List<Expressions.Range> ranges,
                                   double left, double right, double top, double height, double staffScale) {
        var content = d.content();
        var style = d.style();
        boolean framed = style.enclosure().visible();
        var frame = framed ? TextFrame.rehearsal(content, style) : null;
        var bounds = TextMetrics.inkBounds(content, style.size());
        double rise = framed ? frame.ascent() : bounds.rise();
        double drop = framed ? frame.height() - frame.ascent() : bounds.drop();
        double width = width(d), margin = framed ? style.enclosure().stroke() / 2 : 0;
        var placement = d.placement();
        double x = placement.left(at, at, Double.NaN, width,
                d.mark() == Mark.REPEAT_JUMP ? Align.RIGHT : Align.LEFT);
        if (content.hasNativeMusic()) {
            boolean pureSign = content.runs().size() == 1 && d.value().chars().allMatch(c -> sign((char) c));
            if (pureSign) x = at + placement.x() - width / 2;
            else for (int i = 0; i < d.value().length(); i++) {
                char code = d.value().charAt(i);
                if (!sign(code)) continue;
                var glyph = content.inlineAt(i);
                if (glyph == null) continue;
                var prefix = content.slice(0, i);
                double leading = prefix.width(style.size(), TextMetrics::instrumentEms);
                double inset = framed ? (width - content.width(style.size(), TextMetrics::instrumentEms)) / 2 : 0;
                x = at + placement.x() - leading - glyph.advance() / 2 - inset;
                break;
            }
        }
        if (d.mark() != Mark.REPEAT_OPEN_MARKER) x = Math.max(left - 1, x);
        double anchor = placement.staffY() == null ? (d.below() ? height + 2 / staffScale : -2 / staffScale)
                : (placement.staffBottom() ? height : 0) + placement.staffY();
        double y = top + anchor + placement.y() + placement.verticalInset(rise, drop);
        if (placement.automatic()) {
            double gap = placement.minimumDistance(.5);
            double edge = Expressions.localEdge(ranges, x - margin, x + width + margin, d.below(), top, height);
            edge = d.below() ? Math.max(edge, top + height + .055) : Math.min(edge, top - .055);
            y = d.below() ? Math.max(y, edge + gap + rise + margin) : Math.min(y, edge - gap - drop - margin);
        }
        ink.add(new Label(d.mark(), content, x, y, style));
        ranges.add(new Expressions.Range(x - margin, x + width + margin, y - rise - margin, y + drop + margin));
    }

}
