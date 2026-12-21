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
import org.scoreengraver.Score.Offset;
import static org.scoreengraver.Xml.*;

/** Native running text and page-specific MusicXML credits, resolved after page turns. */
public final class PageText {
    private record Field(boolean footer, Align align, StyledText content, double points, boolean number,
                         LabelPlacement position, TextStyle macroBase) {
        Field(boolean footer, Align align, StyledText content, double points, boolean number, LabelPlacement position) {
            this(footer, align, content, points, number, position, null);
        }
        Field(boolean footer, Align align, StyledText content, double points, boolean number) {
            this(footer, align, content, points, number, LabelPlacement.AUTO);
        }
        Field(boolean footer, Align align, String text, double points) {
            this(footer, align, new StyledText(text), points, false);
        }
    }
    private record PageRaster(RasterMark image, LabelPlacement position) {
        Raster placed(Paper paper) {
            double scale = Math.min(1, Math.min(paper.width() / image.width(), paper.height() / image.height()));
            double width = image.width() * scale, height = image.height() * scale;
            double x = position.left((paper.width() - width) / 2, paper.width() / 2,
                    0, width, Align.LEFT);
            double y = position.staffY() == null ? paper.top() : paper.height() + position.staffY();
            y += position.y();
            y -= switch (position.vertical()) {
                case MIDDLE -> height / 2;
                case BOTTOM -> height;
                default -> 0;
            };
            return new Raster(Math.max(0, Math.min(x, paper.width() - width)),
                    Math.max(0, Math.min(y, paper.height() - height)), width, height, image.asset(), true);
        }
    }

    private record Band(boolean first, List<Field> odd, List<Field> even,
                        boolean physical, double lineSpacing, Offset offset, Enclosure enclosure, boolean fixedFont) {
        List<Field> at(int page, int parity) {
            if (page == 1 && !first) return List.of();
            return parity == 1 ? even : odd;
        }
    }
    private static final Pattern TOKEN = Pattern.compile("\\$(?::([^:]+):|[pPNncCfFdDmMvriI$])");
    static final PageText EMPTY = new PageText(null, null, Map.of(), Map.of());
    private final Band header, footer;
    private final Map<String, String> metadata, macros;
    private final Map<Integer, List<Field>> credits;
    private final Map<Integer, List<PageRaster>> images;
    private final TextStyle pageNumberStyle;
    private final double staffPadding;

    private PageText(Band header, Band footer, Map<String, String> metadata, Map<Integer, List<Field>> credits) {
        this(header, footer, metadata, credits, Map.of());
    }

    private PageText(Band header, Band footer, Map<String, String> metadata, Map<Integer, List<Field>> credits,
                     Map<String, String> macros) {
        this(header, footer, metadata, credits, macros, Map.of());
    }

    private PageText(Band header, Band footer, Map<String, String> metadata, Map<Integer, List<Field>> credits,
                     Map<String, String> macros, Map<Integer, List<PageRaster>> images) {
        this(header, footer, metadata, credits, macros, images, null, 0);
    }

    private PageText(Band header, Band footer, Map<String, String> metadata, Map<Integer, List<Field>> credits,
                     Map<String, String> macros, Map<Integer, List<PageRaster>> images, TextStyle pageNumberStyle,
                     double staffPadding) {
        this.header = header;
        this.footer = footer;
        this.metadata = Map.copyOf(metadata);
        this.credits = Map.copyOf(credits);
        this.macros = Map.copyOf(macros);
        this.images = Map.copyOf(images);
        this.pageNumberStyle = pageNumberStyle;
        this.staffPadding = staffPadding;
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
        boolean modern = document.getAttribute("version").startsWith("4.");
        Band top = band(style, "Header", false, modern);
        Band bottom = band(style, "Footer", true, modern);
        if (top == null && bottom == null) return EMPTY;
        Map<String, String> meta = new HashMap<>();
        for (Element tag : children(score, "metaTag")) meta.put(tag.getAttribute("name"), tag.getTextContent());
        var macros = new HashMap<>(source);
        macros.put("$v", text(document, "programVersion"));
        String revision = text(document, "programRevision");
        macros.put("$r", revision.isEmpty() || revision.matches("[0-9a-fA-F]+") ? revision : "0");
        TextStyle pageNumber = modern ? NativeText.font(style, "pageNumberFont", new TextStyle(true, false, 11), true) : null;
        return new PageText(top, bottom, meta, Map.of(), macros, Map.of(), pageNumber,
                Math.max(0, decimal(style, "staffHeaderFooterPadding", 1)));
    }

    private static Band band(Element style, String name, boolean footer, boolean modern) {
        String key = footer ? "footer" : "header";
        if (!has(style, "show" + name) && !has(style, "odd" + name + "L")
                && !has(style, "odd" + name + "C") && !has(style, "odd" + name + "R")) return null;
        if (number(style, "show" + name, 1) == 0)
            return new Band(false, List.of(), List.of(), modern, 1, Offset.ZERO, Enclosure.NONE, true);
        var base = NativeText.font(style, key + "Font", new TextStyle(false, false, 9), true);
        double musicPoints = NativeText.musicPoints(style, key + "MusicalSymbolSize", 9);
        var odd = fields(style, "odd" + name, footer, base, musicPoints);
        var even = number(style, key + "OddEven", 1) == 0 ? odd : fields(style, "even" + name, footer, base, musicPoints);
        return new Band(number(style, key + "FirstPage", footer ? 1 : 0) != 0, odd, even, modern,
                Math.max(.1, decimal(style, key + "LineSpacing", 1)), NativeNotes.offset(style, key + "Offset", Offset.ZERO),
                Enclosure.nativeFrame(style, key + "Frame", Enclosure.NONE), number(style, key + "FontSpatiumDependent", 0) == 0);
    }

    private static List<Field> fields(Element style, String prefix, boolean footer, TextStyle base, double musicPoints) {
        var fields = new ArrayList<Field>();
        for (Align align : Align.values()) {
            for (Element item : children(style, prefix + align.name().charAt(0))) {
                StyledText content = NativeText.creditField(item, base, musicPoints);
                if (!content.value().isBlank())
                    fields.add(new Field(footer, align, content, base.size(), false, LabelPlacement.AUTO, base));
            }
        }
        return List.copyOf(fields);
    }

    static PageText musicXml(Element root, RasterSources.Resolver resolver, boolean initialBlank) {
        Map<Integer, List<Field>> pages = new HashMap<>();
        Map<Integer, List<PageRaster>> images = new HashMap<>();
        for (Element c : children(root, "credit")) {
            String type = text(c, "credit-type");
            int page = c.hasAttribute("page") ? Integer.parseInt(c.getAttribute("page")) : 1;
            for (var element : children(c, "credit-image")) {
                var image = RasterMark.musicXml(element, resolver);
                if (image != null) images.computeIfAbsent(page, key -> new ArrayList<>())
                        .add(new PageRaster(image, LabelPlacement.musicXml(element)));
            }
            boolean running = type.equals("page number") || type.equals("header") || type.equals("footer");
            if (!initialBlank && !running && page == 1 && Credits.role(type) != null) continue;
            var runs = CreditWords.elements(c);
            if (runs.isEmpty()) continue;
            for (var block : CreditWords.read(runs, 9)) {
                Element first = block.anchor();
                boolean bottom = type.equals("footer") || type.equals("rights") || type.equals("copyright")
                        || !type.equals("header") && first.getAttribute("valign").equals("bottom");
                Align align = Credits.alignment(first, type.equals("page number")
                        ? (page % 2 == 0 ? Align.LEFT : Align.RIGHT) : Align.CENTER);
                pages.computeIfAbsent(page, k -> new ArrayList<>()).add(new Field(bottom, align, block.content(), block.points(),
                        type.equals("page number"), LabelPlacement.musicXml(first)));
            }
        }
        pages.replaceAll((page, fields) -> List.copyOf(fields));
        images.replaceAll((page, list) -> List.copyOf(list));
        return pages.isEmpty() && images.isEmpty() ? EMPTY : new PageText(null, null, Map.of(), pages, Map.of(), images);
    }

    boolean suppliesRights() { return suppliesRights(0); }

    boolean suppliesRights(int parity) {
        if (footer == null || metadata.getOrDefault("copyright", "").isBlank()) return false;
        // Only replace first-page rights when that page actually prints the credit.
        for (var field : footer.at(1, parity)) {
            var tokens = TOKEN.matcher(field.content.value());
            while (tokens.find()) {
                String token = tokens.group();
                if (token.equals("$C") || token.equals("$c") || token.equals("$:copyright:")) return true;
            }
        }
        return false;
    }

    private String replacement(java.util.regex.MatchResult match, int page, int total, String current, long displayTotal) {
        return switch (match.group()) {
            case "$p" -> page == 1 ? "" : current;
            case "$P" -> current;
            case "$N" -> total == 1 ? "" : current;
            case "$n" -> Long.toString(displayTotal);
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

    private StyledText expand(Field field, int page, int total, String label, long displayTotal) {
        StyledText content = field.content;
        if (content.value().indexOf('$') < 0) return content;
        var matcher = TOKEN.matcher(content.value());
        if (content.runs().isEmpty() && (pageNumberStyle == null || field.macroBase == null))
            return new StyledText(JavaCompat.replaceAll(matcher, m -> java.util.regex.Matcher.quoteReplacement(replacement(m, page, total, label, displayTotal))));
        // Match against the entire field. A placeholder split across font changes
        // inherits the style of its dollar sign, even when the replacement is empty.
        var result = new StyledText.Builder();
        int offset = 0, consumed = 0;
        boolean found = matcher.find();
        var runs = content.runs().isEmpty() ? List.of(new StyledText.Run(content.value(), field.macroBase)) : content.runs();
        for (var run : runs) {
            int end = offset + run.text().length();
            while (found && matcher.start() < end) {
                result.append(content.value().substring(Math.max(offset, consumed), matcher.start()), run.style());
                TextStyle style = run.style();
                if (pageNumberStyle != null && field.macroBase != null && style.equals(field.macroBase)
                        && pageNumberMacro(matcher.group())) style = pageNumberStyle;
                result.append(replacement(matcher, page, total, label, displayTotal), style);
                consumed = matcher.end();
                found = matcher.find();
            }
            if (consumed < end) result.append(content.value().substring(Math.max(offset, consumed), end), run.style());
            offset = end;
        }
        var expanded = result.buildLine();
        return new StyledText(expanded.value(), expanded.runs(), content.musicContext(), content.nativeScale());
    }

    private static boolean pageNumberMacro(String token) {
        return token.equals("$p") || token.equals("$P") || token.equals("$N") || token.equals("$n");
    }

    void draw(List<Ink> ink, Paper paper, int page, int total, String label, long displayTotal, int parity, Align automatic) {
        var fields = new ArrayList<Field>();
        if (header != null) fields.addAll(header.at(page, parity));
        if (footer != null) fields.addAll(footer.at(page, parity));
        fields.addAll(credits.getOrDefault(page, List.of()));
        if (automatic != null && header == null && paper.top() >= 3
                && fields.stream().noneMatch(f -> f.number || (!f.footer && f.align == automatic)))
            fields.add(new Field(false, automatic, label, 11));
        for (var image : images.getOrDefault(page, List.of())) ink.add(image.placed(paper));
        if (fields.isEmpty()) return;
        for (Field f : fields) {
            if (f.position.staffY() != null)
                drawPositioned(ink, paper, f);
        }
        fields.removeIf(f -> f.position.staffY() != null);
        drawBand(ink, paper, page, total, label, displayTotal, fields, false);
        drawBand(ink, paper, page, total, label, displayTotal, fields, true);
    }

    private static void drawPositioned(List<Ink> ink, Paper paper, Field field) {
        LabelPlacement pos = field.position;
        double units = 25.4 / (72 * paper.spaceMm());
        double x = (pos.measureX() == null ? switch (field.align) {
            case LEFT -> paper.left();
            case CENTER -> (paper.left() + paper.width() - paper.right()) / 2;
            case RIGHT -> paper.width() - paper.right();
        } : pos.measureX()) + pos.x();
        double y = paper.height() + pos.staffY() + pos.y();
        for (var line : field.content.lines()) {
            if (line.value().isBlank()) continue;
            double scale = Math.min(units, paper.width() / line.width(field.points));
            double size = line.height(field.points) * scale;
            double width = line.width(field.points) * scale;
            var content = line.scaled(scale);
            var optical = content.hasCreditMusic() || content.hasScript() ? TextMetrics.inkBounds(content, size) : null;
            double baseline = y + (optical == null ? verticalInset(pos, size) : verticalInset(pos, optical));
            double bounded = optical == null ? boundedBaseline(paper, baseline, size) : boundedBaseline(paper, baseline, optical);
            ink.add(new Caption(field.footer ? Credits.Role.FOOTER : Credits.Role.PAGE, content,
                    boundedAnchor(paper, field.align, x, width), bounded, size, field.align));
            y += optical == null ? size * 1.15 : Math.max(size * 1.15, optical.rise() + optical.drop() + size * .15);
        }
    }

    private static double boundedAnchor(Paper paper, Align align, double x, double width) {
        return switch (align) {
            case LEFT -> Math.max(0, Math.min(x, paper.width() - width));
            case CENTER -> Math.max(width / 2, Math.min(x, paper.width() - width / 2));
            case RIGHT -> Math.max(width, Math.min(x, paper.width()));
        };
    }

    private static double boundedBaseline(Paper paper, double baseline, double size) {
        return Math.max(size * .91, Math.min(baseline, paper.height() - size * .23));
    }

    private static double boundedBaseline(Paper paper, double baseline, TextMetrics.InkBounds bounds) {
        return Math.max(bounds.rise(), Math.min(baseline, paper.height() - bounds.drop()));
    }

    private static double verticalInset(LabelPlacement pos, TextMetrics.InkBounds bounds) {
        return switch (pos.vertical()) {
            case TOP -> bounds.rise();
            case MIDDLE -> (bounds.rise() - bounds.drop()) / 2;
            case BOTTOM -> -bounds.drop();
            case BASELINE -> 0;
        };
    }

    private static double verticalInset(LabelPlacement pos, double size) {
        return switch (pos.vertical()) {
            case TOP -> size * .91;
            case MIDDLE -> size * .34;
            case BOTTOM -> -size * .23;
            case BASELINE -> 0;
        };
    }

    private Map<Align, List<Field>> columns(Paper paper, int page, int total, String label, long displayTotal,
                                            List<Field> fields, boolean below) {
        var columns = new java.util.EnumMap<Align, List<Field>>(Align.class);
        Band band = below ? footer : header;
        double fontScale = band == null || !band.physical || band.fixedFont ? 1
                : paper.spaceMm() / TextMetrics.NATIVE_REFERENCE_SPACE_MM;
        for (Field f : fields) {
            if (below != f.footer) continue;
            StyledText content = header == null && footer == null ? f.content
                    : expand(f, page, total, label, displayTotal);
            for (var line : content.scaled(fontScale).lines())
                if (!line.value().isBlank()) columns.computeIfAbsent(f.align, k -> new ArrayList<>())
                        .add(new Field(below, f.align, line.strip(), f.points * fontScale, f.number, f.position));
        }
        return columns;
    }

    private void drawBand(List<Ink> ink, Paper paper, int page, int total, String label, long displayTotal, List<Field> fields, boolean below) {
        var columns = columns(paper, page, total, label, displayTotal, fields, below);
        Band band = below ? footer : header;
        if (band != null && band.physical) {
            for (var placed : nativeBand(paper, columns, band, below)) ink.add(placed.ink);
            return;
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
                var optical = f.content.hasCreditMusic() || f.content.hasScript() ? TextMetrics.inkBounds(f.content, points) : null;
                double height = optical == null ? points : Math.max(points, optical.rise() + optical.drop());
                double scale = Math.min(25.4 / (72 * paper.spaceMm()),
                        Math.min(step * .65 / height, span / f.content.width(f.points)));
                double size = points * scale;
                LabelPlacement pos = f.position;
                double anchor = (pos.measureX() == null ? x : pos.measureX()) + pos.x();
                double baseline = y + step / 2 + (optical == null ? size * .32 : (optical.rise() - optical.drop()) * scale / 2) + pos.y();
                var content = f.content.scaled(scale);
                double bounded = optical == null ? boundedBaseline(paper, baseline, size)
                        : boundedBaseline(paper, baseline, TextMetrics.inkBounds(content, size));
                ink.add(new Caption(below ? Credits.Role.FOOTER : Credits.Role.PAGE, content,
                        boundedAnchor(paper, align, anchor, f.content.width(f.points) * scale), bounded, size, align));
                y += step;
            }
        }
    }

    private record NativeLine(StyledText content, double size, double width, double rise, double drop,
                              LabelPlacement position) {}

    private record NativePlacement(Ink ink, double top, double bottom) {}

    private static List<NativePlacement> nativeBand(Paper paper, Map<Align, List<Field>> columns,
                                                     Band band, boolean below) {
        var result = new ArrayList<NativePlacement>();
        double width = paper.width() - paper.left() - paper.right();
        double units = 25.4 / (72 * paper.spaceMm());
        double offsetScale = band.fixedFont ? 1 / paper.spaceMm() : 1;
        double offsetX = band.offset.x() * offsetScale, offsetY = band.offset.y() * offsetScale;
        for (var entry : columns.entrySet()) {
            Align align = entry.getKey();
            double x = switch (align) {
                case LEFT -> paper.left();
                case CENTER -> paper.left() + width / 2;
                case RIGHT -> paper.width() - paper.right();
            };
            double span = columns.size() == 1 ? width : columns.containsKey(Align.CENTER) ? width * .32 : width * .48;
            var lines = new ArrayList<NativeLine>();
            for (Field field : entry.getValue()) {
                double points = field.content.height(field.points);
                double measure = field.content.width(field.points);
                double scale = Math.min(units, span / measure);
                var bounds = pageInkBounds(field.content, field.points);
                lines.add(new NativeLine(field.content.scaled(scale), points * scale, measure * scale,
                        bounds.rise() * scale, bounds.drop() * scale, field.position));
            }
            if (lines.isEmpty()) continue;
            double[] baselines = new double[lines.size()];
            if (below) {
                int last = lines.size() - 1;
                baselines[last] = paper.height() - paper.bottom() + offsetY - lines.get(last).drop;
                for (int i = last - 1; i >= 0; i--)
                    baselines[i] = baselines[i + 1] - lineStep(lines.get(i), lines.get(i + 1), band.lineSpacing);
            } else {
                baselines[0] = paper.top() + offsetY + lines.get(0).rise;
                for (int i = 1; i < lines.size(); i++)
                    baselines[i] = baselines[i - 1] + lineStep(lines.get(i - 1), lines.get(i), band.lineSpacing);
            }
            boolean framed = band.enclosure.visible();
            var group = framed ? new ArrayList<NativePlacement>() : result;
            for (int i = 0; i < lines.size(); i++) {
                var line = lines.get(i);
                double anchor = (line.position.measureX() == null ? x + offsetX : line.position.measureX()) + line.position.x();
                double baseline = boundedBaseline(paper, baselines[i] + line.position.y(), line.size);
                var caption = new Caption(below ? Credits.Role.FOOTER : Credits.Role.PAGE, line.content,
                        boundedAnchor(paper, align, anchor, line.width), baseline, line.size, align);
                group.add(new NativePlacement(caption, baseline - line.rise, baseline + line.drop));
            }
            if (framed) {
                result.add(nativeFrame(group, band, paper, below));
                result.addAll(group);
            }
        }
        return result;
    }

    private static NativePlacement nativeFrame(List<NativePlacement> group, Band band, Paper paper, boolean below) {
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        for (var placement : group) {
            var caption = (Caption) placement.ink;
            var optical = NativeFrameMetrics.measure(caption.content(), caption.size());
            double x = caption.x() - switch (caption.align()) {
                case LEFT -> 0;
                case CENTER -> optical.width() / 2;
                case RIGHT -> optical.width();
            };
            left = Math.min(left, x);
            right = Math.max(right, x + optical.width());
            top = Math.min(top, caption.y() - optical.rise());
            bottom = Math.max(bottom, caption.y() + optical.drop());
        }
        var enclosure = band.enclosure;
        var padded = enclosure.withPadding(enclosure.padding() + enclosure.stroke() / 2);
        var box = TextFrame.fit(padded, right - left, bottom - top, 0, 0, List.of());
        double strokeScale = band.fixedFont ? TextMetrics.NATIVE_REFERENCE_SPACE_MM / paper.spaceMm() : 1;
        var frame = new PageFrame(below ? Credits.Role.FOOTER : Credits.Role.PAGE,
                (left + right - box.width()) / 2, (top + bottom - box.height()) / 2,
                box.width(), box.height(), enclosure.withStroke(enclosure.stroke() * strokeScale));
        return new NativePlacement(frame, frame.top(), frame.bottom());
    }

    record Clearance(Double header, Double footer) {}

    Clearance nativeClearance(Paper paper, int page, int total, String label, long displayTotal, int parity) {
        return new Clearance(bandClearance(header, paper, page, total, label, displayTotal, parity, false),
                bandClearance(footer, paper, page, total, label, displayTotal, parity, true));
    }

    private Double bandClearance(Band band, Paper paper, int page, int total, String label, long displayTotal,
                                 int parity, boolean below) {
        if (band == null || !band.physical) return null;
        var columns = columns(paper, page, total, label, displayTotal, band.at(page, parity), below);
        var placements = nativeBand(paper, columns, band, below);
        double clearance = 0;
        for (var placed : placements) {
            double edge = below ? paper.height() - paper.bottom() : paper.top();
            double reach = below ? edge - placed.top : placed.bottom - edge;
            // Native page layout reserves the complete bordered field, including the
            // portion of its box that extends outward into the page margin.
            if (placed.ink instanceof PageFrame) reach += Math.max(0, below ? placed.bottom - edge : edge - placed.top);
            clearance = Math.max(clearance, reach + staffPadding);
        }
        return Math.max(0, clearance);
    }

    private static double lineStep(NativeLine first, NativeLine second, double spacing) {
        return 1.2 * Math.max(first.size, second.size) * spacing;
    }

    private static TextMetrics.InkBounds pageInkBounds(StyledText content, double fallback) {
        if (content.hasScript() && !content.hasNativeMusic()) {
            var measured = NativeFrameMetrics.measure(content, fallback);
            return new TextMetrics.InkBounds(measured.rise(), measured.drop());
        }
        var bounds = TextMetrics.inkBounds(content, fallback);
        double rise = bounds.rise();
        var runs = content.runs().isEmpty() ? List.of(new StyledText.Run(content.value(),
                new TextStyle(false, false, fallback))) : content.runs();
        // Dotted letters have the ascender-height ink of the native header font.
        for (var run : runs) if (run.text().contains("i") || run.text().contains("j"))
            rise = Math.max(rise, .75 * run.style().printedSize() - run.style().baselineShift());
        return new TextMetrics.InkBounds(rise, bounds.drop());
    }
}
