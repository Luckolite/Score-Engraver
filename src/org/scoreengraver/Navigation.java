package org.scoreengraver;

import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Printed return signs and instructions. Sound-only jumps never create ink. */
final class Navigation {
    private Navigation() {}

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

    static Direction musicXml(Element item, Time time, boolean below, boolean closing) {
        String name = item.getAttribute("smufl");
        String value = symbol(name.startsWith(item.getTagName()) ? name : "");
        if (value.isEmpty()) value = symbol(item.getTagName());
        return new Direction(time, closing ? Mark.JUMP : Mark.SIGN, value, below);
    }

    static boolean nativeMark(Mark mark) { return mark == Mark.REPEAT_MARKER || mark == Mark.REPEAT_JUMP; }

    static boolean closing(Mark mark) { return nativeMark(mark) || mark == Mark.JUMP; }

    static void nativeItem(Element item, boolean below, List<Direction> result, Element defaults) {
        var root = item.getOwnerDocument().getDocumentElement();
        boolean modern = root.getAttribute("version").startsWith("4.") && !text(root, "programVersion").isEmpty();
        if (modern) {
            if (item.getParentNode() instanceof Element parent && parent.getTagName().equals("voice")) return;
            nativeRepeat(item, below, result, defaults);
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

    private static void nativeRepeat(Element item, boolean below, List<Direction> result, Element defaults) {
        boolean jump = item.getTagName().equals("Jump");
        Mark mark = jump ? Mark.REPEAT_JUMP : Mark.REPEAT_MARKER;
        var named = NativeAnnotationStyle.named(item);
        String prefix = named == null ? jump ? "repeatRight" : "repeatLeft" : named.prefix();
        TextStyle style = named == null ? new TextStyle(false, false, 2) : named.appearance();
        if (defaults != null) {
            style = NativeText.font(defaults, prefix + "Font", style, false)
                    .withEnclosure(Enclosure.nativeFrame(defaults, prefix + "Frame", style.enclosure()));
            if (text(item, "placement").isBlank() && number(defaults, prefix + "Placement", 0) == 1) below = true;
        }
        style = Enclosure.nativeItem(item, style);
        var words = NativeText.readAnnotation(item, style, true);
        if (words.value().isBlank()) {
            String label = text(item, "label");
            String fallback = jump ? jumpText(item) : switch (label) {
                case "fine" -> "Fine";
                case "tocoda" -> "To Coda";
                case "codab" -> symbol("coda");
                default -> symbol(label);
            };
            if (fallback.isEmpty()) return;
            words = new StyledText(fallback);
        }
        if (words.runs().isEmpty()) words = words.withRuns(List.of(new StyledText.Run(words.value(), style)));
        var dependent = StyledText.NativeScale.Scope.SCORE;
        var inherited = named == null ? NativeTextSizing.scope(defaults, prefix, dependent) : named.scope(defaults, dependent);
        words = words.nativeScope(NativeTextSizing.localScope(item, inherited, dependent)).nativeNavigationMusic();
        var position = LabelPlacement.nativeRepeat(item, defaults, prefix, below);
        result.add(new Direction(Time.ZERO, mark, words, below, style, -1, null).positioned(position));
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
        int count = 0;
        boolean words = false;
        for (int i = 0; i < text.value().length(); i++) {
            char c = text.value().charAt(i);
            if (text.inline(c) != null) {
                if (words) count++;
                words = false;
                count++;
            } else if (!Character.isWhitespace(c)) words = true;
        }
        return count + (words ? 1 : 0);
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
            for (int i = 0; i < d.value().length(); i++) {
                char code = d.value().charAt(i);
                if (!sign(code)) continue;
                var glyph = content.inline(code);
                if (glyph == null) continue;
                var prefix = content.slice(0, i);
                double leading = prefix.width(style.size(), TextMetrics::instrumentEms);
                double inset = framed ? (width - content.width(style.size(), TextMetrics::instrumentEms)) / 2 : 0;
                x = at + placement.x() - leading - glyph.advance() / 2 - inset;
                break;
            }
        }
        x = Math.max(left - 1, x);
        double natural = top + (d.below() ? height + 2 / staffScale : -2 / staffScale) + placement.y();
        double y = natural + placement.verticalInset(rise, drop);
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
