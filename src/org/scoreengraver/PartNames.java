package org.scoreengraver;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.TextStyle;
import static org.scoreengraver.Xml.*;

/** Instrument captions are centered between the outside staff lines of each part. */
public record PartNames(List<Part> parts, LabelStyle full, LabelStyle shortLabel, double clearance,
                        List<Part> groupLabels, SectionBreaks sections) {
    public PartNames(List<Part> parts, LabelStyle full, LabelStyle shortLabel, double clearance, List<Part> groupLabels) {
        this(parts, full, shortLabel, clearance, groupLabels, SectionBreaks.NONE);
    }
    public PartNames(List<Part> parts, LabelStyle full, LabelStyle shortLabel, double clearance) {
        this(parts, full, shortLabel, clearance, List.of());
    }
    private static final double DEFAULT_CLEARANCE = 1;

    public PartNames(List<Part> parts) { this(parts, LabelStyle.DEFAULT, LabelStyle.DEFAULT, DEFAULT_CLEARANCE); }

    /** Font size is authored in points, either scaled with the staff or physically fixed. */
    public record LabelStyle(TextStyle font, boolean staffDependent) {
        static final LabelStyle DEFAULT = new LabelStyle(new TextStyle(false, false, 10), true);

        public LabelStyle {
            java.util.Objects.requireNonNull(font);
            if (!(font.size() > 0 && Double.isFinite(font.size()))) throw new IllegalArgumentException("Invalid instrument name size");
        }

        double size(Paper paper) { return staffDependent ? font.size() / 5 : font.size() * 25.4 / (72 * paper.spaceMm()); }

        double ems(String text) { return ems(font, text); }

        private static double ems(TextStyle font, String text) {
            String family = font.families().isEmpty() ? "serif" : font.families().get(0).toLowerCase(java.util.Locale.ROOT);
            double width = family.equals("monospace") || family.endsWith("mono") || family.startsWith("courier")
                    ? .65 * text.codePointCount(0, text.length())
                    : family.equals("sans-serif") || family.contains("arial") || family.contains("helvetica")
                    ? TextMetrics.ems(text) : TextMetrics.instrumentEms(text);
            return width * (font.bold() ? 1.08 : 1);
        }

        StyledText text(String value, double size) {
            var style = font.withSize(size);
            return style.bold() || style.italic() || style.hasExplicitAppearance()
                    ? new StyledText(value, List.of(new StyledText.Run(value, style))) : new StyledText(value);
        }

        static LabelStyle nativeStyle(Element styles, String prefix) {
            TextStyle font = DEFAULT.font;
            boolean dependent = true;
            for (Element style : children(styles, "Style")) {
                font = NativeText.font(style, prefix + "Font", font, true);
                dependent = number(style, prefix + "FontSpatiumDependent", dependent ? 1 : 0) != 0;
            }
            return new LabelStyle(font, dependent);
        }

        static LabelStyle xml(Element label, LabelStyle fallback) {
            if (label == null) return fallback;
            var font = fallback.font;
            var families = TextFonts.parse(label.getAttribute("font-family"));
            if (!families.isEmpty()) font = font.withFamilies(families);
            if (label.hasAttribute("font-size")) font = font.withSize(TextMetrics.points(label.getAttribute("font-size"), font.size()));
            font = font.withFlags(label.hasAttribute("font-weight") ? "bold".equals(label.getAttribute("font-weight")) : font.bold(),
                    label.hasAttribute("font-style") ? "italic".equals(label.getAttribute("font-style")) : font.italic());
            if (label.hasAttribute("color")) font = font.withColor(NoteColors.color(label, font.argb()));
            if (label.hasAttribute("underline") || label.hasAttribute("overline") || label.hasAttribute("line-through"))
                font = font.withDecoration(TextDecoration.musicXml(label));
            return new LabelStyle(font, fallback.staffDependent);
        }
    }
    public record Names(String name, String abbreviation) {
        static Names read(Element instrument) {
            return new Names(text(instrument, "longName"), text(instrument, "shortName"));
        }
    }

    /** Independently authored MusicXML display strings; null retains the ordinary part name. */
    public record DisplayNames(StyledText full, StyledText abbreviated) {}

    public record Part(int first, int last, String name, String abbreviation, NavigableMap<Integer, Names> changes,
                       LabelStyle fullStyle, LabelStyle shortStyle, NavigableMap<Integer, DisplayNames> displays) {
        public Part(int first, int last, String name, String abbreviation, NavigableMap<Integer, Names> changes,
                    LabelStyle fullStyle, LabelStyle shortStyle) {
            this(first, last, name, abbreviation, changes, fullStyle, shortStyle, Collections.emptyNavigableMap());
        }
        public Part(int first, int last, String name, String abbreviation, NavigableMap<Integer, Names> changes) {
            this(first, last, name, abbreviation, changes, null, null);
        }
        public Part(int first, int last, String name, String abbreviation) {
            this(first, last, name, abbreviation, Collections.emptyNavigableMap());
        }

        public Part {
            changes = changes.isEmpty() ? Collections.emptyNavigableMap()
                    : Collections.unmodifiableNavigableMap(new TreeMap<>(changes));
            displays = displays.isEmpty() ? Collections.emptyNavigableMap()
                    : Collections.unmodifiableNavigableMap(new TreeMap<>(displays));
        }

        StyledText display(int start, boolean full) {
            var entry = displays.floorEntry(start);
            if (entry == null) return null;
            return full ? entry.getValue().full() : entry.getValue().abbreviated();
        }

        String label(int start, boolean full) {
            var entry = changes.floorEntry(start);
            if (entry == null) return full ? name : abbreviation;
            return full ? entry.getValue().name : entry.getValue().abbreviation;
        }
    }

    public PartNames {
        parts = List.copyOf(parts);
        groupLabels = List.copyOf(groupLabels);
        java.util.Objects.requireNonNull(sections);
        java.util.Objects.requireNonNull(full);
        java.util.Objects.requireNonNull(shortLabel);
        if (!(clearance >= 0 && Double.isFinite(clearance))) throw new IllegalArgumentException("Invalid instrument name distance");
    }

    static PartNames nativeScore(Element score, Element styles, int count, Map<Element, InstrumentTrack> tracks, SectionBreaks sections) {
        List<Part> parts = new ArrayList<>();
        int offset = 0;
        for (Element part : children(score, "Part")) {
            int end = offset + children(part, "Staff").size();
            if (end > count) break;
            for (Element instrument : children(part, "Instrument")) {
                if (end > offset) {
                    Names names = Names.read(instrument);
                    InstrumentTrack track = tracks.get(part);
                    parts.add(new Part(offset, end - 1, names.name, names.abbreviation,
                            track == null ? Collections.emptyNavigableMap() : track.names()));
                }
                break;
            }
            offset = end;
        }
        if (parts.size() == 1 && offset == count) {
            boolean hide = score.getParentNode() instanceof Element root && root.getAttribute("version").startsWith("2.");
            for (Element style : children(styles, "Style"))
                hide = number(style, "hideInstrumentNameIfOneInstrument", hide ? 1 : 0) != 0;
            if (hide) parts.clear();
        }
        double clearance = DEFAULT_CLEARANCE;
        for (Element style : children(styles, "Style")) clearance = Math.max(0, decimal(style, "instrumentNameOffset", clearance));
        return new PartNames(parts, LabelStyle.nativeStyle(styles, "longInstrument"),
                LabelStyle.nativeStyle(styles, "shortInstrument"), clearance, List.of(), sections);
    }

    static PartNames musicXml(Element root, Map<String, StaffGroups.Part> bounds, List<StaffGroups.Named> groups) {
        List<Part> parts = new ArrayList<>();
        LabelStyle defaults = LabelStyle.DEFAULT;
        for (Element header : children(root, "defaults"))
            for (Element font : children(header, "word-font")) defaults = LabelStyle.xml(font, defaults);
        var sources = new HashMap<String, Element>();
        for (Element source : children(root, "part")) sources.put(source.getAttribute("id"), source);
        for (Element list : children(root, "part-list"))
            for (Element part : children(list, "score-part")) {
                var range = bounds.get(part.getAttribute("id"));
                if (range != null) {
                    var name = children(part, "part-name");
                    var shortName = children(part, "part-abbreviation");
                    var nameStyle = name.isEmpty() ? defaults : LabelStyle.xml(name.get(0), defaults);
                    var shortStyle = shortName.isEmpty() ? defaults : LabelStyle.xml(shortName.get(0), defaults);
                    parts.add(new Part(range.first(), range.last(), visible(part, "part-name"), visible(part, "part-abbreviation"),
                            Collections.emptyNavigableMap(), nameStyle, shortStyle, displays(sources.get(part.getAttribute("id")), part, nameStyle, shortStyle)));
                }
            }
        var labels = new ArrayList<Part>();
        for (var group : groups) {
            Element item = group.definition();
            var name = children(item, "group-name");
            var shortName = children(item, "group-abbreviation");
            var nameStyle = name.isEmpty() ? defaults : LabelStyle.xml(name.get(0), defaults);
            var shortStyle = shortName.isEmpty() ? defaults : LabelStyle.xml(shortName.get(0), defaults);
            var changes = new TreeMap<Integer, DisplayNames>();
            StyledText displayName = display(item, "group-name-display", nameStyle);
            StyledText displayShort = display(item, "group-abbreviation-display", shortStyle);
            if (displayName != null || displayShort != null) changes.put(0, new DisplayNames(displayName, displayShort));
            labels.add(new Part(group.first(), group.last(), visible(item, "group-name"), visible(item, "group-abbreviation"),
                    Collections.emptyNavigableMap(), nameStyle, shortStyle, changes));
        }
        // Equal-span groups open from outside to inside; labels are allocated inside first.
        Collections.reverse(labels);
        labels.sort(Comparator.comparingInt(part -> part.last - part.first));
        return new PartNames(parts, defaults, defaults, DEFAULT_CLEARANCE, labels);
    }

    private static NavigableMap<Integer, DisplayNames> displays(Element source, Element definition,
                                                               LabelStyle full, LabelStyle abbreviated) {
        var changes = new TreeMap<Integer, DisplayNames>();
        StyledText name = display(definition, "part-name-display", full);
        StyledText shortName = display(definition, "part-abbreviation-display", abbreviated);
        if (name != null || shortName != null) changes.put(0, new DisplayNames(name, shortName));
        if (source != null) {
            int measure = 0;
            for (Element bar : children(source, "measure")) {
                for (Element print : children(bar, "print")) {
                    var nextName = display(print, "part-name-display", full);
                    var nextShort = display(print, "part-abbreviation-display", abbreviated);
                    if (nextName == null && nextShort == null) continue;
                    if (nextName != null) name = nextName;
                    if (nextShort != null) shortName = nextShort;
                    changes.put(measure, new DisplayNames(name, shortName));
                }
                measure++;
            }
        }
        return changes;
    }

    private static StyledText display(Element source, String field, LabelStyle fallback) {
        for (Element display : children(source, field)) {
            if ("no".equals(display.getAttribute("print-object"))) return new StyledText("");
            var content = new StyledText.Builder();
            for (Element piece : children(display, null)) {
                String text = switch (piece.getTagName()) {
                    case "display-text" -> piece.getTextContent();
                    case "accidental-text" -> accidentalText(piece);
                    default -> "";
                };
                var style = LabelStyle.xml(piece, fallback);
                content.append(text, style.font().withSize(style.size(Paper.LETTER)));
            }
            return content.buildLine();
        }
        return null;
    }

    private static String accidentalText(Element item) {
        return switch (Accidental.xmlName(item)) {
            case "sharp" -> "\u266f";
            case "flat" -> "\u266d";
            case "natural" -> "\u266e";
            case "double-sharp", "sharp-sharp" -> "\ud834\udd2a";
            case "flat-flat", "double-flat" -> "\ud834\udd2b";
            case "natural-flat" -> "\u266e\u266d";
            case "natural-sharp" -> "\u266e\u266f";
            case "quarter-sharp" -> "\ud834\udd32";
            case "quarter-flat" -> "\ud834\udd33";
            default -> item.getTextContent().strip();
        };
    }

    private static String visible(Element part, String field) {
        for (Element node : children(part, field))
            if (!"no".equals(node.getAttribute("print-object"))) return node.getTextContent().strip();
        return "";
    }

    private boolean longName(int measure) { return measure == 0 || sections.longNames(measure); }

    private LabelStyle style(Part part, int first) {
        return longName(first) ? (part.fullStyle == null ? full : part.fullStyle)
                : (part.shortStyle == null ? shortLabel : part.shortStyle);
    }

    private boolean visible(Part part, int first) {
        var display = part.display(first, longName(first));
        return display == null ? !part.label(first, longName(first)).isEmpty() : !display.value().isBlank();
    }

    boolean hasLabel(int first) {
        return parts.stream().anyMatch(part -> visible(part, first)) || hasGroups(first);
    }

    private boolean hasGroups(int first) { return groupLabels.stream().anyMatch(group -> visible(group, first)); }

    private Label label(Part part, int first, Paper paper) {
        var style = style(part, first);
        double size = style.size(paper);
        StyledText display = part.display(first, longName(first));
        return new Label((display == null ? style.text(part.label(first, longName(first)), size) : display).lines(), size, style);
    }

    /** The label's line breaks, font runs and measured width share the same scale. */
    private record Label(List<StyledText> lines, double fallback, LabelStyle style) {
        double width() {
            double width = 0;
            for (var line : lines) {
                double measured = 0;
                if (line.runs().isEmpty()) measured = style.ems(line.value()) * fallback;
                else for (var run : line.runs()) measured += LabelStyle.ems(run.style(), run.text()) * run.style().printedSize();
                width = Math.max(width, measured);
            }
            return width;
        }

        double size(StyledText line) { return line.height(fallback); }
        double largestSize() { return lines.stream().mapToDouble(this::size).max().orElse(fallback); }

        void centered(List<Scene.Ink> ink, double x, double middle, double scale) {
            if (lines.size() == 1) {
                var line = lines.get(0);
                caption(ink, line, x, middle + size(line) * scale * .32, scale, Scene.Align.RIGHT);
                return;
            }
            double extent = lines.stream().mapToDouble(this::size).sum() * 1.15 * scale;
            double y = middle - extent / 2;
            for (var line : lines) {
                double size = size(line) * scale;
                caption(ink, line, x, y + size * .895, scale, Scene.Align.RIGHT);
                y += size * 1.15;
            }
        }

        double above(List<Scene.Ink> ink, double x, double bottom, double scale) {
            if (lines.size() == 1) {
                var line = lines.get(0);
                caption(ink, line, x, bottom, scale, Scene.Align.LEFT);
                return bottom - size(line) * scale;
            }
            double height = lines.stream().mapToDouble(this::size).sum() * 1.15 * scale;
            double last = size(lines.get(lines.size() - 1)) * scale;
            double y = bottom - height + last * 1.15;
            for (var line : lines) {
                caption(ink, line, x, y, scale, Scene.Align.LEFT);
                y += size(line) * 1.15 * scale;
            }
            return bottom - height + last * .15;
        }

        private void caption(List<Scene.Ink> ink, StyledText line, double x, double y, double scale, Scene.Align align) {
            if (!line.value().isBlank())
                ink.add(new Scene.Caption(Credits.Role.INSTRUMENT, line.scaled(scale), x, y, size(line) * scale, align));
        }
    }

    private record NamedLabel(Part part, Label label) {}

    private static final class LabelColumn {
        private final List<NamedLabel> labels = new ArrayList<>();
        private double width;

        void add(Part part, Label label) {
            labels.add(new NamedLabel(part, label));
            width = Math.max(width, label.width());
        }

        boolean fits(Part part) {
            return labels.stream().noneMatch(item -> item.part.first <= part.last && part.first <= item.part.last);
        }
    }

    private List<LabelColumn> columns(int first, Paper paper) {
        var columns = new ArrayList<LabelColumn>();
        var instruments = new LabelColumn();
        for (var part : parts) if (visible(part, first)) instruments.add(part, label(part, first, paper));
        if (!instruments.labels.isEmpty()) columns.add(instruments);
        int groupStart = columns.size();
        for (var group : groupLabels) {
            if (!visible(group, first)) continue;
            int i = groupStart;
            while (i < columns.size() && !columns.get(i).fits(group)) i++;
            if (i == columns.size()) columns.add(new LabelColumn());
            columns.get(i).add(group, label(group, first, paper));
        }
        return columns;
    }

    private void drawColumns(List<Scene.Ink> ink, int first, double x, double indent, double[] tops, double[] bottoms,
                             java.util.BitSet visible, Paper paper) {
        var columns = columns(first, paper);
        double total = columns.stream().mapToDouble(column -> column.width + clearance).sum();
        double scale = Math.min(1, indent / total);
        for (var column : columns) {
            double edge = x - clearance * scale;
            for (var item : column.labels) {
                int start = visible.nextSetBit(item.part.first), end = visible.previousSetBit(item.part.last);
                if (start < 0 || end < start) continue;
                item.label.centered(ink, edge, (tops[start] + bottoms[end]) / 2, scale);
            }
            x -= (column.width + clearance) * scale;
        }
    }

    double indent(int first, double available) { return indent(first, available, Paper.LETTER); }

    double indent(int first, double available, Paper paper) {
        if (hasGroups(first)) {
            double width = 0;
            for (var column : columns(first, paper)) width += column.width + clearance;
            return Math.min(width, available * .27);
        }
        double width = 0;
        for (Part part : parts)
            if (visible(part, first)) width = Math.max(width, label(part, first, paper).width() + clearance);
        return Math.min(width, available * .27);
    }

    // A lone part can use a caption above the music on pocket-size pages.
    boolean above(int first, double indent, Paper paper) {
        if (parts.size() != 1 || hasGroups(first) || !visible(parts.get(0), first)) return false;
        var label = label(parts.get(0), first, paper);
        return indent < clearance + Math.min(1, 1.2 / label.largestSize()) * label.width();
    }

    double drawAbove(List<Scene.Ink> ink, int first, double left, double right, double edge, Paper paper) {
        var label = label(parts.get(0), first, paper);
        return label.above(ink, left, edge - 1, Math.min(1, (right - left) / label.width()));
    }

    void draw(List<Scene.Ink> ink, int first, double x, double indent, double[] tops, double[] bottoms,
              java.util.BitSet visible, Paper paper) {
        if (indent <= clearance || above(first, indent, paper)) return;
        if (hasGroups(first)) {
            drawColumns(ink, first, x, indent, tops, bottoms, visible, paper);
            return;
        }
        for (Part part : parts) {
            if (!visible(part, first)) continue;
            var label = label(part, first, paper);
            double scale = Math.min(1, (indent - clearance) / label.width());
            int start = visible.nextSetBit(part.first), end = visible.previousSetBit(part.last);
            if (start < 0 || end < start) continue;
            double middle = (tops[start] + bottoms[end]) / 2;
            label.centered(ink, x - clearance, middle, scale);
        }
    }
}
