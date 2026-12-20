package org.scoreengraver;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.w3c.dom.Element;
import org.scoreengraver.Score.TextStyle;
import static org.scoreengraver.Xml.*;

/** Printed credits take precedence over catalogue metadata, independently for each role. */
public final class Credits {
    public enum Role { TITLE, SUBTITLE, COMPOSER, LYRICIST, ARRANGER, RIGHTS, PAGE, FOOTER, MEASURE, INSTRUMENT, LYRIC }
    static Scene.Align alignment(Element words, Scene.Align fallback) {
        return switch (words.hasAttribute("halign") ? words.getAttribute("halign") : words.getAttribute("justify")) {
            case "left" -> Scene.Align.LEFT;
            case "center" -> Scene.Align.CENTER;
            case "right" -> Scene.Align.RIGHT;
            default -> fallback;
        };
    }

    /** Page coordinates in staff spaces, measured from the upper left. */
    public record Position(Double x, Double y, Scene.Align align, double baselineFraction) {
        static Position read(Element words, Paper paper) {
            Double x = tenths(words, "default-x"), y = tenths(words, "default-y");
            Double dx = tenths(words, "relative-x"), dy = tenths(words, "relative-y");
            if (x == null && y == null) return null;
            if (x != null && dx != null) x += dx;
            if (y != null) y = paper.height() - y - (dy == null ? 0 : dy);
            Scene.Align align = alignment(words, null);
            double fraction = switch (words.getAttribute("valign")) {
                case "top" -> 0;
                case "middle" -> .5;
                case "bottom" -> 1;
                default -> .91;
            };
            return new Position(x, y, align, fraction);
        }
    }

    /** Sizes stay in physical points until the destination paper is known. */
    public record Entry(Role role, StyledText content, double points, Position position) {
        public Entry(Role role, StyledText content, double points) { this(role, content, points, null); }
        public Entry(Role role, String text, double points) { this(role, new StyledText(text), points); }
        public String text() { return content.value(); }
    }

    private final Map<Role, List<Entry>> entries = new EnumMap<>(Role.class);

    static Role role(String type) {
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "title", "worktitle" -> Role.TITLE;
            case "subtitle" -> Role.SUBTITLE;
            case "composer" -> Role.COMPOSER;
            case "lyricist", "poet" -> Role.LYRICIST;
            case "arranger" -> Role.ARRANGER;
            case "rights", "copyright" -> Role.RIGHTS;
            default -> null;
        };
    }

    private static double points(Role role) {
        return switch (role) {
            case TITLE -> 24;
            case SUBTITLE -> 13;
            case RIGHTS -> 9;
            default -> 11;
        };
    }

    private void add(String type, String value) {
        Role role = role(type);
        if (role != null) add(role, new StyledText(value.strip()), points(role));
    }

    private void add(Role role, StyledText content, double points) {
        add(role, content, points, null);
    }

    private void add(Role role, StyledText content, double points, Position position) {
        if (content.value().isBlank()) return;
        if (content.runs().size() == 1) {
            var style = content.runs().get(0).style();
            points = style.size();
            if (!style.bold() && !style.italic() && !style.hasExplicitAppearance())
                content = new StyledText(content.value());
        }
        var lines = entries.computeIfAbsent(role, key -> new ArrayList<>());
        var entry = new Entry(role, content, points, position);
        if (!lines.contains(entry)) lines.add(entry);
    }

    private List<Entry> lines() {
        return entries.values().stream().flatMap(List::stream).collect(JavaCompat.immutableList());
    }

    private List<Entry> finish(Credits fallback) {
        fallback.entries.forEach(entries::putIfAbsent);
        return lines();
    }

    static StyledText words(List<Element> runs, double points) {
        var text = new StyledText.Builder();
        for (Element run : runs) {
            var style = new TextStyle("bold".equals(run.getAttribute("font-weight")),
                    "italic".equals(run.getAttribute("font-style")),
                    TextMetrics.points(run.getAttribute("font-size"), points))
                    .withFamilies(TextFonts.parse(run.getAttribute("font-family")))
                    .withDecoration(TextDecoration.musicXml(run)).withColor(NoteColors.color(run, NoteColors.BLACK));
            text.append(run.getTextContent(), style);
        }
        return text.build(new TextStyle(false, false, points));
    }

    static List<Entry> musicXml(Element root) {
        return musicXml(root, Paper.musicXml(root));
    }

    static List<Entry> musicXml(Element root, Paper paper) {
        return musicXml(root, paper, false);
    }

    static List<Entry> musicXml(Element root, Paper paper, boolean initialBlank) {
        if (!initialBlank) paper = paper.localPages().getOrDefault(0, paper);
        var printed = new Credits();
        for (Element credit : children(root, "credit")) {
            String page = credit.getAttribute("page");
            if (!page.isEmpty() && !page.equals("1")) continue;
            var runs = children(credit, "credit-words");
            if (runs.isEmpty()) continue;
            Role role = role(text(credit, "credit-type"));
            if (role == null) continue;
            double size = TextMetrics.points(runs.get(0).getAttribute("font-size"), points(role));
            printed.add(role, words(runs, size), size,
                    role == Role.RIGHTS ? null : Position.read(runs.get(0), paper));
        }
        var fallback = new Credits();
        for (Element work : children(root, "work")) fallback.add("title", text(work, "work-title"));
        if (!fallback.entries.containsKey(Role.TITLE)) fallback.add("title", text(root, "movement-title"));
        for (Element identification : children(root, "identification")) {
            for (Element creator : children(identification, "creator"))
                fallback.add(creator.getAttribute("type"), creator.getTextContent());
            for (Element rights : children(identification, "rights"))
                fallback.add("rights", rights.getTextContent());
        }
        if (initialBlank) {
            printed.entries.keySet().forEach(fallback.entries::remove);
            return fallback.lines();
        }
        return printed.finish(fallback);
    }

    static SystemLayout.Frame nativeFrame(Element item, Element styles, boolean pageBefore,
                                          RasterSources.Resolver resolver, Paper paper) {
        var printed = new Credits();
        for (Element label : children(item, "Text")) {
            if (text(label, "visible").equals("0")) continue;
            Role role = role(text(label, "style"));
            if (role == null) role = Role.SUBTITLE;
            String key = role == Role.SUBTITLE ? "subTitle" : role.name().toLowerCase(Locale.ROOT);
            var base = new TextStyle(false, false, points(role));
            for (Element style : children(styles, "Style"))
                base = NativeText.font(style, key + "Font", base, true);
            base = NativeText.font(label, "", base, true);
            for (Element run : children(label, "text"))
                printed.add(role, NativeText.credit(run, base), base.size());
        }
        var images = new ArrayList<SystemLayout.FrameImage>();
        double nextY = 0;
        for (var element : children(item, "Image")) {
            var image = RasterMark.nativeItem(element, resolver, paper);
            if (image == null) continue;
            Double x = null;
            double y = nextY;
            for (var offset : children(element, "offset")) {
                if (offset.hasAttribute("x")) x = Double.parseDouble(offset.getAttribute("x"));
                if (offset.hasAttribute("y")) y = Double.parseDouble(offset.getAttribute("y"));
            }
            images.add(new SystemLayout.FrameImage(image, x, Math.max(0, y)));
            nextY = Math.max(nextY, y + image.height());
        }
        var horizontal = children(item, "HBox").stream().filter(child -> number(child, "visible", 1) != 0)
                .map(child -> HorizontalFrame.read(child, styles, resolver, paper)).collect(JavaCompat.immutableList());
        double height = Math.max(0, decimal(item, "height", 0));
        String version = item.getOwnerDocument().getDocumentElement().getAttribute("version");
        var gapMode = version.startsWith("1.") || version.startsWith("2.") ? SystemLayout.FrameGapMode.LEGACY
                : version.startsWith("3.") ? SystemLayout.FrameGapMode.VERSION_THREE
                : version.startsWith("4.") ? SystemLayout.FrameGapMode.VERSION_FOUR : SystemLayout.FrameGapMode.GENERIC;
        boolean hasContent = !printed.entries.isEmpty() || !horizontal.isEmpty() || !images.isEmpty();
        boolean autoSize = hasContent && number(item, "boxAutoSize", 1) != 0;
        if (!hasContent && number(item, "boxAutoSize", 1) != 0
                && (gapMode == SystemLayout.FrameGapMode.VERSION_THREE || gapMode == SystemLayout.FrameGapMode.VERSION_FOUR))
            height = 10;
        var margins = new Paper.Margins(decimal(item, "leftMargin", 0), decimal(item, "rightMargin", 0),
                decimal(item, "topMargin", 0), decimal(item, "bottomMargin", 0));
        boolean pageAfter = children(item, "LayoutBreak").stream()
                .anyMatch(breakMark -> text(breakMark, "subtype").equals("page"));
        double interFrameGap = 7;
        for (Element style : children(styles, "Style"))
            interFrameGap = Math.max(0, decimal(style, "frameSystemDistance", interFrameGap));
        boolean authoredGaps = gapMode != SystemLayout.FrameGapMode.GENERIC;
        double topGap = Math.max(0, decimal(item, "topGap", authoredGaps ? interFrameGap : 0));
        double bottomGap = Math.max(0, decimal(item, "bottomGap", authoredGaps ? interFrameGap : 2));
        if (!authoredGaps && has(item, "bottomGap")) interFrameGap = bottomGap;
        return new SystemLayout.Frame(height, topGap, bottomGap, autoSize, margins, printed.lines(), pageBefore, pageAfter, images, horizontal)
                .withInterFrameGap(interFrameGap, gapMode);
    }

    static List<Entry> nativeScore(Element score, List<SystemLayout.Frame> opening) {
        var printed = new Credits();
        for (var frame : opening)
            for (var entry : frame.entries()) printed.add(entry.role(), entry.content(), entry.points());
        var fallback = new Credits();
        String movement = "";
        for (Element meta : children(score, "metaTag")) {
            String name = meta.getAttribute("name");
            if (name.equals("movementTitle")) movement = meta.getTextContent();
            else fallback.add(name, meta.getTextContent());
        }
        if (!fallback.entries.containsKey(Role.TITLE)) fallback.add("title", movement);
        return printed.finish(fallback);
    }
}
