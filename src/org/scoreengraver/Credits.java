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
    public enum Role { TITLE, SUBTITLE, COMPOSER, LYRICIST, ARRANGER, RIGHTS, PAGE, FOOTER, MEASURE, INSTRUMENT, LYRIC, HORIZONTAL_FRAME }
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

    /** Native title frames use physical offsets and separately authored alignment. */
    public record FramePosition(Scene.Align align, Vertical vertical, double xMm, double yMm, boolean staffDependent, Enclosure enclosure) {
        public FramePosition(Scene.Align align, Vertical vertical, double xMm, double yMm, boolean staffDependent) {
            this(align, vertical, xMm, yMm, staffDependent, Enclosure.NONE);
        }
        public enum Vertical { TOP, MIDDLE, BOTTOM, BASELINE }
        static final double REFERENCE_SPACE_MM = TextMetrics.NATIVE_REFERENCE_SPACE_MM;

        public FramePosition {
            java.util.Objects.requireNonNull(align);
            java.util.Objects.requireNonNull(vertical);
            java.util.Objects.requireNonNull(enclosure);
            if (!Double.isFinite(xMm) || !Double.isFinite(yMm))
                throw new IllegalArgumentException("Invalid title frame offset");
        }

        private static Scene.Align horizontal(String text, Scene.Align fallback) {
            return switch (text) {
                case "left" -> Scene.Align.LEFT;
                case "center" -> Scene.Align.CENTER;
                case "right" -> Scene.Align.RIGHT;
                default -> fallback;
            };
        }

        private static Vertical vertical(String align, Vertical fallback) {
            if (!align.contains(",")) return fallback;
            return switch (align.substring(align.indexOf(',') + 1)) {
                case "top" -> Vertical.TOP;
                case "center", "middle" -> Vertical.MIDDLE;
                case "bottom" -> Vertical.BOTTOM;
                case "baseline" -> Vertical.BASELINE;
                default -> fallback;
            };
        }

        static FramePosition defaults(Role role) {
            Scene.Align align = switch (role) {
                case LYRICIST -> Scene.Align.LEFT;
                case COMPOSER, ARRANGER -> Scene.Align.RIGHT;
                default -> Scene.Align.CENTER;
            };
            boolean attribution = role == Role.COMPOSER || role == Role.ARRANGER || role == Role.LYRICIST;
            return new FramePosition(align, attribution ? Vertical.BOTTOM : Vertical.TOP,
                    0, role == Role.SUBTITLE ? 10 : 0, false);
        }

        static FramePosition read(Element label, Element styles, Role role, String key, boolean dependent) {
            FramePosition defaults = defaults(role);
            Scene.Align align = defaults.align;
            Vertical vertical = defaults.vertical;
            double x = defaults.xMm, y = defaults.yMm;
            var enclosure = Enclosure.NONE;
            for (Element style : children(styles, "Style")) {
                align = horizontal(text(style, key + "Position"), align);
                vertical = vertical(text(style, key + "Align"), vertical);
                enclosure = Enclosure.nativeFrame(style, key + "Frame", enclosure);
                for (Element offset : children(style, key + "Offset")) {
                    if (offset.hasAttribute("x")) x = Double.parseDouble(offset.getAttribute("x"));
                    if (offset.hasAttribute("y")) y = Double.parseDouble(offset.getAttribute("y"));
                }
            }
            align = horizontal(text(label, "position"), align);
            vertical = vertical(text(label, "align"), vertical);
            for (Element offset : children(label, "offset")) {
                if (offset.hasAttribute("x")) x = Double.parseDouble(offset.getAttribute("x"));
                if (offset.hasAttribute("y")) y = Double.parseDouble(offset.getAttribute("y"));
            }
            enclosure = Enclosure.nativeFrame(label, "frame", enclosure);
            return new FramePosition(align, vertical, x, y, dependent, enclosure);
        }
    }

    /** Sizes stay in physical points until the destination paper is known. */
    public record Entry(Role role, StyledText content, double points, Position position, FramePosition framePosition) {
        public Entry(Role role, StyledText content, double points, Position position) {
            this(role, content, points, position, null);
        }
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
        add(role, content, points, position, null);
    }

    private void add(Role role, StyledText content, double points, Position position, FramePosition framePosition) {
        if (content.value().isBlank()) return;
        if (content.runs().size() == 1) {
            var style = content.runs().get(0).style();
            points = style.size();
            if (!content.hasCreditMusic() && !style.bold() && !style.italic() && !style.hasExplicitAppearance())
                content = content.withRuns(List.of());
        }
        var lines = entries.computeIfAbsent(role, key -> new ArrayList<>());
        var entry = new Entry(role, content, points, position, framePosition);
        if (!lines.contains(entry)) lines.add(entry);
    }

    private List<Entry> lines() {
        return entries.values().stream().flatMap(List::stream).collect(JavaCompat.immutableList());
    }

    private List<Entry> finish(Credits fallback) {
        fallback.entries.forEach(entries::putIfAbsent);
        return lines();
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
            var runs = CreditWords.elements(credit);
            if (runs.isEmpty()) continue;
            Role role = role(text(credit, "credit-type"));
            if (role == null) continue;
            for (var block : CreditWords.read(runs, points(role)))
                printed.add(role, block.content(), block.points(),
                        role == Role.RIGHTS ? null : Position.read(block.anchor(), paper));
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
        Element root = item.getOwnerDocument().getDocumentElement();
        String version = root.getAttribute("version");
        boolean positioned = version.startsWith("4.") && (!text(root, "programVersion").isEmpty()
                || children(item, "Text").stream().anyMatch(label -> has(label, "position") || has(label, "offset")
                        || has(label, "align") || has(label, "sizeIsSpatiumDependent"))
                || children(styles, "Style").stream().anyMatch(style ->
                        List.of("title", "subTitle", "composer", "lyricist", "arranger", "rights").stream()
                                .anyMatch(key -> has(style, key + "Position") || has(style, key + "Align")
                                        || has(style, key + "Offset") || has(style, key + "FontSpatiumDependent"))));
        for (Element label : children(item, "Text")) {
            if (text(label, "visible").equals("0")) continue;
            Role role = role(text(label, "style"));
            if (role == null) role = Role.SUBTITLE;
            String key = role == Role.SUBTITLE ? "subTitle" : role.name().toLowerCase(Locale.ROOT);
            var base = new TextStyle(false, false, points(role));
            double musicPoints = switch (role) {
                case TITLE -> 22;
                case SUBTITLE -> 14;
                case RIGHTS, FOOTER, PAGE -> 9;
                default -> 10;
            };
            var dependentScope = StyledText.NativeScale.Scope.SCORE;
            var scope = StyledText.NativeScale.Scope.PHYSICAL;
            for (Element style : children(styles, "Style")) {
                base = NativeText.font(style, key + "Font", base, true);
                musicPoints = NativeText.musicPoints(style, key + "MusicalSymbolSize", musicPoints);
                if (has(style, key + "FontSpatiumDependent"))
                    scope = NativeTextSizing.scope(style, key, dependentScope);
            }
            base = NativeText.font(label, "", base, true);
            musicPoints = NativeText.musicPoints(label, "musicSymbolSize", musicPoints);
            scope = NativeTextSizing.localScope(label, scope, dependentScope);
            boolean dependent = scope == dependentScope;
            var place = positioned ? FramePosition.read(label, styles, role, key, dependent) : null;
            for (Element run : children(label, "text")) {
                var content = NativeText.credit(run, base, musicPoints);
                if (dependent) content = content.nativeScope(dependentScope);
                printed.add(role, content, base.size(), null, place);
            }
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
        if (positioned && !printed.entries.isEmpty() && horizontal.isEmpty() && images.isEmpty()) {
            // Modern vertical text boxes save heights at the nominal page
            // scale. Their title text offsets and physical point sizes are
            // independent of the current music staff size.
            double scale = TextMetrics.nativePhysicalScale(paper.spaceMm(), 1);
            if (autoSize) {
                boolean anchored = printed.lines().stream().anyMatch(entry ->
                        entry.framePosition().vertical() == FramePosition.Vertical.BOTTOM
                        || entry.framePosition().vertical() == FramePosition.Vertical.MIDDLE);
                height = anchored ? Math.max(10, height) : 10;
            }
            height *= scale;
            double adjust = 7 * (scale - 1);
            bottomGap = Math.max(0, bottomGap + adjust);
        }
        if (!authoredGaps && has(item, "bottomGap")) interFrameGap = bottomGap;
        return new SystemLayout.Frame(height, topGap, bottomGap, autoSize, margins, printed.lines(), pageBefore, pageAfter, images, horizontal)
                .withInterFrameGap(interFrameGap, gapMode);
    }

    static List<Entry> nativeScore(Element score, List<SystemLayout.Frame> opening) {
        var printed = new Credits();
        for (var frame : opening)
            for (var entry : frame.entries()) printed.add(entry.role(), entry.content(), entry.points(), entry.position(), entry.framePosition());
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
