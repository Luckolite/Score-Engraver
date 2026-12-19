package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.w3c.dom.Element;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Xml.*;

/** Native running text and page-specific MusicXML credits, resolved after page turns. */
public final class PageText {
    private record Field(boolean footer, Align align, String text, double points, boolean number) {
        Field(boolean footer, Align align, String text, double points) {
            this(footer, align, text, points, false);
        }
    }
    private record Band(boolean first, List<Field> odd, List<Field> even) {
        List<Field> at(int page) {
            if (page == 1 && !first) return List.of();
            return page % 2 == 0 ? even : odd;
        }
    }
    private static final Pattern TOKEN = Pattern.compile("\\$(?::([^:]+):|[pPNncC$])");
    static final PageText EMPTY = new PageText(null, null, Map.of(), Map.of());
    private final Band header, footer;
    private final Map<String, String> metadata;
    private final Map<Integer, List<Field>> credits;

    private PageText(Band header, Band footer, Map<String, String> metadata, Map<Integer, List<Field>> credits) {
        this.header = header;
        this.footer = footer;
        this.metadata = Map.copyOf(metadata);
        this.credits = Map.copyOf(credits);
    }

    static PageText nativeScore(Element score, Element style) {
        Band top = band(style, "Header", false);
        Band bottom = band(style, "Footer", true);
        if (top == null && bottom == null) return EMPTY;
        Map<String, String> meta = new HashMap<>();
        for (Element tag : children(score, "metaTag")) meta.put(tag.getAttribute("name"), tag.getTextContent());
        return new PageText(top, bottom, meta, Map.of());
    }

    private static Band band(Element style, String name, boolean footer) {
        String key = footer ? "footer" : "header";
        if (!has(style, "show" + name) && !has(style, "odd" + name + "L")
                && !has(style, "odd" + name + "C") && !has(style, "odd" + name + "R")) return null;
        if (number(style, "show" + name, 1) == 0) return new Band(false, List.of(), List.of());
        double points = TextMetrics.points(text(style, key + "FontSize"), 9);
        var odd = fields(style, "odd" + name, footer, points);
        var even = number(style, key + "OddEven", 1) == 0 ? odd : fields(style, "even" + name, footer, points);
        return new Band(number(style, key + "FirstPage", footer ? 1 : 0) != 0, odd, even);
    }

    private static List<Field> fields(Element style, String prefix, boolean footer, double size) {
        var fields = new ArrayList<Field>();
        for (Align align : Align.values()) {
            String value = text(style, prefix + align.name().charAt(0));
            if (!value.isBlank()) fields.add(new Field(footer, align, value, size));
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
            Align align = switch (first.hasAttribute("halign") ? first.getAttribute("halign") : first.getAttribute("justify")) {
                case "left" -> Align.LEFT;
                case "right" -> Align.RIGHT;
                case "center" -> Align.CENTER;
                default -> type.equals("page number") ? (page % 2 == 0 ? Align.LEFT : Align.RIGHT) : Align.CENTER;
            };
            var value = new StringBuilder();
            for (Element run : runs) value.append(run.getTextContent());
            pages.computeIfAbsent(page, k -> new ArrayList<>()).add(
                    new Field(bottom, align, value.toString(), TextMetrics.points(first.getAttribute("font-size"), 9),
                            type.equals("page number")));
        }
        pages.replaceAll((page, fields) -> List.copyOf(fields));
        return pages.isEmpty() ? EMPTY : new PageText(null, null, Map.of(), pages);
    }

    boolean suppliesRights() {
        if (footer == null || metadata.getOrDefault("copyright", "").isBlank()) return false;
        return java.util.stream.Stream.concat(footer.odd.stream(), footer.even.stream())
                .anyMatch(f -> f.text.contains("$C") || f.text.contains("$c") || f.text.contains("$:copyright:"));
    }

    private String expand(String text, int page, int total) {
        String current = Integer.toString(page);
        return TOKEN.matcher(text).replaceAll(match -> java.util.regex.Matcher.quoteReplacement(switch (match.group()) {
            case "$p" -> page == 1 ? "" : current;
            case "$P" -> current;
            case "$N" -> total == 1 ? "" : current;
            case "$n" -> Integer.toString(total);
            case "$c", "$C" -> page > 1 && match.group().equals("$C") ? "" : metadata.getOrDefault("copyright", "");
            case "$$" -> "$";
            default -> metadata.getOrDefault(match.group(1), "");
        }));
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
            String text = header == null && footer == null ? f.text : expand(f.text, page, total);
            for (String line : text.split("\\R"))
                if (!line.isBlank()) columns.computeIfAbsent(f.align, k -> new ArrayList<>())
                        .add(new Field(below, f.align, line.strip(), f.points));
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
                double size = Math.min(step * .65, Math.min(span / TextMetrics.ems(f.text),
                        f.points * 25.4 / (72 * paper.spaceMm())));
                ink.add(new Caption(below ? Credits.Role.FOOTER : Credits.Role.PAGE, f.text,
                        x, y + step / 2 + size * .32, size, align));
                y += step;
            }
        }
    }
}
