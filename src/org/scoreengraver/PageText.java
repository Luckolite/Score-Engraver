package org.scoreengraver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.w3c.dom.Element;
import static org.scoreengraver.Scene.*;
import org.scoreengraver.Score.TextStyle;
import static org.scoreengraver.Xml.*;

/** Native running text and page-specific MusicXML credits, resolved after page turns. */
public final class PageText {
    private record Field(boolean footer, Align align, StyledText content, double points, boolean number) {
        Field(boolean footer, Align align, String text, double points) {
            this(footer, align, new StyledText(text), points, false);
        }
    }
    private record Band(boolean first, List<Field> odd, List<Field> even) {
        List<Field> at(int page) {
            if (page == 1 && !first) return List.of();
            return page % 2 == 0 ? even : odd;
        }
    }
    private static final Pattern TOKEN = Pattern.compile("\\$(?::([^:]+):|[pPNncCfFdDmMvriI$])");
    static final PageText EMPTY = new PageText(null, null, Map.of(), Map.of());
    private final Band header, footer;
    private final Map<String, String> metadata, macros;
    private final Map<Integer, List<Field>> credits;

    private PageText(Band header, Band footer, Map<String, String> metadata, Map<Integer, List<Field>> credits) {
        this(header, footer, metadata, credits, Map.of());
    }

    private PageText(Band header, Band footer, Map<String, String> metadata, Map<Integer, List<Field>> credits,
                     Map<String, String> macros) {
        this.header = header;
        this.footer = footer;
        this.metadata = Map.copyOf(metadata);
        this.credits = Map.copyOf(credits);
        this.macros = Map.copyOf(macros);
    }

    static Map<String, String> fileMacros(Path path) throws IOException {
        var modified = Files.getLastModifiedTime(path).toInstant().atZone(ZoneId.systemDefault());
        String filename = path.getFileName().toString();
        int dot = filename.lastIndexOf('.');
        String stem = dot <= 0 ? filename : filename.substring(0, dot);
        return Map.of("$f", stem, "$F", path.toString(), "$M", modified.toLocalDate().toString(),
                "$m", modified.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm:ss")));
    }

    static PageText nativeScore(Element score, Element style, Element document, Map<String, String> source) {
        Band top = band(style, "Header", false);
        Band bottom = band(style, "Footer", true);
        if (top == null && bottom == null) return EMPTY;
        Map<String, String> meta = new HashMap<>();
        for (Element tag : children(score, "metaTag")) meta.put(tag.getAttribute("name"), tag.getTextContent());
        var macros = new HashMap<>(source);
        macros.put("$v", text(document, "programVersion"));
        String revision = text(document, "programRevision");
        macros.put("$r", revision.isEmpty() || revision.matches("[0-9a-fA-F]+") ? revision : "0");
        return new PageText(top, bottom, meta, Map.of(), macros);
    }

    private static Band band(Element style, String name, boolean footer) {
        String key = footer ? "footer" : "header";
        if (!has(style, "show" + name) && !has(style, "odd" + name + "L")
                && !has(style, "odd" + name + "C") && !has(style, "odd" + name + "R")) return null;
        if (number(style, "show" + name, 1) == 0) return new Band(false, List.of(), List.of());
        var base = NativeText.font(style, key + "Font", new TextStyle(false, false, 9), true);
        var odd = fields(style, "odd" + name, footer, base);
        var even = number(style, key + "OddEven", 1) == 0 ? odd : fields(style, "even" + name, footer, base);
        return new Band(number(style, key + "FirstPage", footer ? 1 : 0) != 0, odd, even);
    }

    private static List<Field> fields(Element style, String prefix, boolean footer, TextStyle base) {
        var fields = new ArrayList<Field>();
        for (Align align : Align.values()) {
            for (Element item : children(style, prefix + align.name().charAt(0))) {
                StyledText content = NativeText.credit(item, base);
                if (!content.value().isBlank()) fields.add(new Field(footer, align, content, base.size(), false));
            }
        }
        return List.copyOf(fields);
    }

    static PageText musicXml(Element root) {
        Map<Integer, List<Field>> pages = new HashMap<>();
        for (Element c : children(root, "credit")) {
            String type = text(c, "credit-type");
            if (!type.equals("page number") && !type.equals("header") && !type.equals("footer")) continue;
            int page = c.hasAttribute("page") ? Integer.parseInt(c.getAttribute("page")) : 1;
            var runs = children(c, "credit-words");
            if (runs.isEmpty()) continue;
            Element first = runs.get(0);
            boolean bottom = type.equals("footer") || type.equals("page number")
                    && first.getAttribute("valign").equals("bottom");
            Align align = Credits.alignment(first, type.equals("page number")
                    ? (page % 2 == 0 ? Align.LEFT : Align.RIGHT) : Align.CENTER);
            double points = TextMetrics.points(first.getAttribute("font-size"), 9);
            pages.computeIfAbsent(page, k -> new ArrayList<>()).add(
                    new Field(bottom, align, Credits.words(runs, points), points,
                            type.equals("page number")));
        }
        pages.replaceAll((page, fields) -> List.copyOf(fields));
        return pages.isEmpty() ? EMPTY : new PageText(null, null, Map.of(), pages);
    }

    boolean suppliesRights() {
        if (footer == null || metadata.getOrDefault("copyright", "").isBlank()) return false;
        // Only replace first-page rights when that page actually prints the credit.
        return footer.at(1).stream().flatMap(f -> TOKEN.matcher(f.content.value()).results())
                .anyMatch(m -> switch (m.group()) {
                    case "$C", "$c", "$:copyright:" -> true;
                    default -> false;
                });
    }

    private String replacement(java.util.regex.MatchResult match, int page, int total) {
        String current = Integer.toString(page);
        return switch (match.group()) {
            case "$p" -> page == 1 ? "" : current;
            case "$P" -> current;
            case "$N" -> total == 1 ? "" : current;
            case "$n" -> Integer.toString(total);
            case "$c", "$C" -> page > 1 && match.group().equals("$C") ? "" : metadata.getOrDefault("copyright", "");
            case "$$" -> "$";
            case "$D" -> metadata.getOrDefault("creationDate", "");
            case "$d" -> LocalDate.now().toString();
            case "$I" -> metadata.getOrDefault("partName", "");
            case "$i" -> page == 1 ? "" : metadata.getOrDefault("partName", "");
            default -> match.group(1) == null ? macros.getOrDefault(match.group(), "")
                    : metadata.getOrDefault(match.group(1), "");
        };
    }

    private StyledText expand(StyledText content, int page, int total) {
        if (content.value().indexOf('$') < 0) return content;
        var matcher = TOKEN.matcher(content.value());
        if (content.runs().isEmpty())
            return new StyledText(matcher.replaceAll(m -> java.util.regex.Matcher.quoteReplacement(replacement(m, page, total))));
        // Match against the entire field. A placeholder split across font changes
        // inherits the style of its dollar sign, even when the replacement is empty.
        var result = new StyledText.Builder();
        int offset = 0, consumed = 0;
        boolean found = matcher.find();
        for (var run : content.runs()) {
            int end = offset + run.text().length();
            while (found && matcher.start() < end) {
                result.append(content.value().substring(Math.max(offset, consumed), matcher.start()), run.style());
                result.append(replacement(matcher, page, total), run.style());
                consumed = matcher.end();
                found = matcher.find();
            }
            if (consumed < end) result.append(content.value().substring(Math.max(offset, consumed), end), run.style());
            offset = end;
        }
        return result.buildLine();
    }

    void draw(List<Ink> ink, Paper paper, int page, int total, Align automatic) {
        var fields = new ArrayList<Field>();
        if (header != null) fields.addAll(header.at(page));
        if (footer != null) fields.addAll(footer.at(page));
        fields.addAll(credits.getOrDefault(page, List.of()));
        if (automatic != null && header == null && paper.top() >= 3
                && fields.stream().noneMatch(f -> f.number || (!f.footer && f.align == automatic)))
            fields.add(new Field(false, automatic, Integer.toString(page), 11));
        if (fields.isEmpty()) return;
        drawBand(ink, paper, page, total, fields, false);
        drawBand(ink, paper, page, total, fields, true);
    }

    private void drawBand(List<Ink> ink, Paper paper, int page, int total, List<Field> fields, boolean below) {
        var columns = new java.util.EnumMap<Align, List<Field>>(Align.class);
        for (Field f : fields) {
            if (below != f.footer) continue;
            StyledText content = header == null && footer == null ? f.content
                    : expand(f.content, page, total);
            for (var line : content.lines())
                if (!line.value().isBlank()) columns.computeIfAbsent(f.align, k -> new ArrayList<>())
                        .add(new Field(below, f.align, line.strip(), f.points, f.number));
        }
        double width = paper.width() - paper.left() - paper.right();
        double margin = below ? paper.bottom() : paper.top();
        if (margin <= 0) return;
        for (var entry : columns.entrySet()) {
            Align align = entry.getKey();
            double x = switch (align) {
                case LEFT -> paper.left();
                case CENTER -> paper.left() + width / 2;
                case RIGHT -> paper.width() - paper.right();
            };
            double span = columns.size() == 1 ? width : columns.containsKey(Align.CENTER) ? width * .32 : width * .48;
            var lines = entry.getValue();
            double step = margin / lines.size();
            double y = below ? paper.height() - margin : 0;
            for (Field f : lines) {
                double points = f.content.height(f.points);
                double scale = Math.min(25.4 / (72 * paper.spaceMm()),
                        Math.min(step * .65 / points, span / f.content.width(f.points)));
                double size = points * scale;
                ink.add(new Caption(below ? Credits.Role.FOOTER : Credits.Role.PAGE, f.content.scaled(scale),
                        x, y + step / 2 + size * .32, size, align));
                y += step;
            }
        }
    }
}
