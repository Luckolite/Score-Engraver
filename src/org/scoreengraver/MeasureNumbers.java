package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.w3c.dom.Element;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Xml.*;

/** Measure-number rules retain their source cadence, part association and presentation. */
public record MeasureNumbers(List<Track> tracks, List<PartSpan> parts, SectionBreaks sections) {
    public MeasureNumbers(List<Track> tracks, List<PartSpan> parts) { this(tracks, parts, SectionBreaks.NONE); }
    enum Mode {
        NONE, SYSTEM, EVERY, INTERVAL;

        static Mode xml(String value) {
            return switch (value) {
                case "none" -> NONE;
                case "system" -> SYSTEM;
                case "measure" -> EVERY;
                default -> null;
            };
        }
    }

    enum Relation {
        TOP, BOTTOM, PART, PART_AND_TOP, PART_AND_BOTTOM;

        static Relation xml(String value) {
            return switch (value) {
                case "only-top" -> TOP;
                case "only-bottom" -> BOTTOM;
                case "also-top" -> PART_AND_TOP;
                case "also-bottom" -> PART_AND_BOTTOM;
                default -> PART;
            };
        }
    }

    enum Visibility { AUTO, SHOW, HIDE }

    record PartSpan(int first, int count) {
        boolean includes(int staff) { return first <= staff && staff < first + count; }

        int target(int number) { return first + Math.min(count - 1, Math.max(0, number - 1)); }
    }

    record Appearance(boolean below, Align align, double x, double y, Score.TextStyle font,
                      boolean points, boolean xmlCoordinates, LabelPlacement.Vertical vertical, Enclosure enclosure, boolean alignToBarline, boolean automaticPosition, double minimumDistance) {
        static final Appearance DEFAULT = new Appearance(false, Align.LEFT, 0, -1.6,
                null, false, true, LabelPlacement.Vertical.BASELINE, Enclosure.NONE, true, true, .5);
        private static final Appearance NATIVE_DEFAULT = new Appearance(false, Align.LEFT, 0, -1.6,
                null, false, false, LabelPlacement.Vertical.BASELINE, Enclosure.NONE, true, true, .5);

        private double ascent(double size) { return size * (font == null ? 14.0 / 15 : .72); }

        boolean headerClearance() {
            // Retain the compact implicit numbering of older native scores.
            return font != null || below || enclosure.visible() || vertical != LabelPlacement.Vertical.BASELINE
                    || x != 0 || y != -1.6 || align != Align.LEFT || minimumDistance != .5;
        }

        double anchor(double barline, double contentLeft, double contentRight) {
            if (alignToBarline) return barline;
            return switch (align) {
                case LEFT -> contentLeft;
                case CENTER -> (contentLeft + contentRight) / 2;
                case RIGHT -> contentRight;
            };
        }

        Placed place(String label, double left, double top, double height, double factor, Paper paper) {
            double size = font == null ? 1.5 : font.size() * (points ? 25.4 / 72 / paper.spaceMm() : xmlCoordinates ? factor : 1);
            double frameStroke = enclosure.stroke() * (!xmlCoordinates && points ? TextMetrics.NATIVE_REFERENCE_SPACE_MM / paper.spaceMm() : 1);
            var content = font == null ? new StyledText(label)
                    : new StyledText(label, List.of(new StyledText.Run(label, font.withSize(size))));
            double rise = ascent(size), drop = size * .25;
            double inset = switch (vertical) {
                case TOP -> rise;
                case MIDDLE -> (rise - drop) / 2;
                case BOTTOM -> -drop;
                case BASELINE -> 0;
            };
            double rule = top + (below ? height : 0);
            var caption = new Caption(Credits.Role.MEASURE, content, left + x * (xmlCoordinates ? 1 : factor),
                    rule + y * (xmlCoordinates ? 1 : factor) + inset, size, align, enclosure, frameStroke);
            var frame = caption.measureFrame();
            if (!xmlCoordinates && (below || vertical != LabelPlacement.Vertical.BASELINE)) {
                var optical = NativeFrameMetrics.measure(content, size);
                double nativeInset = switch (vertical) {
                    case TOP -> optical.rise();
                    case MIDDLE -> (optical.rise() - optical.drop()) / 2;
                    case BOTTOM -> -optical.drop();
                    case BASELINE -> 0;
                };
                if (below) nativeInset += frame == null ? optical.rise() : frame.height() + frameStroke - optical.drop();
                if (nativeInset != inset) caption = (Caption) StaffShift.shift(caption, 0, nativeInset - inset);
            }
            Expressions.Range bounds;
            if (frame == null) {
                double width = caption.halfWidth() * 2;
                double start = caption.x() - switch (align) {
                    case LEFT -> 0;
                    case CENTER -> width / 2;
                    case RIGHT -> width;
                };
                bounds = new Expressions.Range(start, start + width,
                        Math.min(rule, caption.y() - rise), Math.max(rule, caption.y() + drop));
            } else {
                double halfStroke = frameStroke / 2;
                double frameLeft = caption.measureFrameLeft(frame);
                bounds = new Expressions.Range(frameLeft - halfStroke, frameLeft + frame.width() + halfStroke,
                        Math.min(rule, caption.y() - frame.ascent() - halfStroke),
                        Math.max(rule, caption.y() + frame.height() - frame.ascent() + halfStroke));
            }
            double systemTop = bounds.top();
            // Ordinary native left-edge numbers may extend slightly into the system gap.
            // Their full outline is retained in the skyline for clearance.
            if (!xmlCoordinates && alignToBarline && !below && font != null && align == Align.LEFT && x == 0 && y == -2
                    && frame == null && systemTop >= top - 3.5)
                systemTop = Math.max(systemTop, top - 3);
            return new Placed(caption, bounds, systemTop);
        }

        static Appearance xml(Element element) {
            var placement = LabelPlacement.musicXml(element);
            boolean styled = element.hasAttribute("font-size") || element.hasAttribute("font-family")
                    || element.hasAttribute("font-style") || element.hasAttribute("font-weight")
                    || element.hasAttribute("color");
            boolean points = element.hasAttribute("font-size");
            Score.TextStyle font = null;
            if (styled) {
                font = TextMetrics.musicXmlStyle(element, 1.5);
                if (points) font = font.withSize(xmlPointSize(element.getAttribute("font-size")));
            }
            double x = (placement.measureX() == null ? 0 : placement.measureX()) + placement.x();
            double y = (placement.staffY() == null ? -1.6 : placement.staffY()) + placement.y();
            return new Appearance(false, placement.align() == null ? Align.LEFT : placement.align(),
                    x, y, font, points, true, placement.vertical(), Enclosure.NONE, true, placement.staffY() == null && placement.y() == 0, 0);
        }

        private static double xmlPointSize(String size) {
            return switch (size) {
                case "xx-small" -> 4.6;
                case "x-small" -> 5.6;
                case "small" -> 6.7;
                case "medium" -> 8;
                case "large" -> 9.6;
                case "x-large" -> 11.5;
                case "xx-large" -> 13.8;
                default -> TextMetrics.points(size, 8);
            };
        }
        static Appearance nativeStyle(Element style, boolean alternate) {
            if (style == null) return alternate ? new Appearance(false, Align.LEFT, 0, -4,
                    new Score.TextStyle(true, true, 10), true, false, LabelPlacement.Vertical.BASELINE,
                    new Enclosure(Enclosure.Shape.RECTANGLE, .2, .1, 0).withNativeGeometry(), true, true, .5) : NATIVE_DEFAULT;
            String prefix = alternate ? "measureNumberAlternate" : "measureNumber";
            boolean below = text(style, "measureNumberPlacementMode").equals("below-system");
            Align align = switch (text(style, "measureNumberHPlacement")) {
                case "center" -> Align.CENTER;
                case "right" -> Align.RIGHT;
                default -> Align.LEFT;
            };
            var positions = children(style, prefix + (below ? "PosBelow" : "PosAbove"));
            Element position = positions.isEmpty() ? null : positions.get(0);
            double x = position == null ? 0 : value(position.getAttribute("x"), 0);
            double fallbackY = alternate ? (below ? 4 : -4) : (below ? 2 : -1.6);
            boolean explicit = has(style, prefix + "FontSize") || has(style, prefix + "FontFace")
                    || has(style, prefix + "FontStyle");
            boolean points = number(style, prefix + "FontSpatiumDependent", 0) == 0;
            var enclosure = Enclosure.nativeFrame(style, prefix + "Frame", alternate
                    ? new Enclosure(Enclosure.Shape.RECTANGLE, .2, .1, 0).withNativeGeometry() : Enclosure.NONE);
            if (!alternate && !below && enclosure.visible()) fallbackY = -2;
            double y = position == null ? fallbackY : value(position.getAttribute("y"), fallbackY);
            Score.TextStyle font = explicit || alternate || enclosure.visible() ? NativeText.font(style, prefix + "Font",
                    new Score.TextStyle(alternate, alternate, points ? (alternate ? 10 : 8) : (alternate ? 2 : 1.5)), points) : null;
            var vertical = nativeVertical(text(style, prefix + "Align"));
            return new Appearance(below, align, x, y, font, points, false, vertical, enclosure, number(style, "measureNumberAlignToBarline", 1) != 0, true,
                    Math.max(0, decimal(style, "measureNumberMinDistance", .5)));
        }

        private static LabelPlacement.Vertical nativeVertical(String alignment) {
            String[] parts = alignment.split(",");
            if (parts.length < 2) return LabelPlacement.Vertical.BASELINE;
            return switch (parts[1].strip()) {
                case "baseline" -> LabelPlacement.Vertical.BASELINE;
                case "bottom" -> LabelPlacement.Vertical.BOTTOM;
                case "center" -> LabelPlacement.Vertical.MIDDLE;
                default -> LabelPlacement.Vertical.TOP;
            };
        }

        Appearance local(Element item) {
            var placement = LabelPlacement.nativeItem(item);
            boolean offset = has(item, "offset");
            boolean alignment = has(item, "align");
            boolean scope = has(item, "sizeIsSpatiumDependent");
            boolean localPoints = scope ? number(item, "sizeIsSpatiumDependent", 1) == 0 : points;
            boolean styled = scope || has(item, "size") || has(item, "fontStyle") || has(item, "family") || has(item, "color");
            Score.TextStyle base = font == null ? new Score.TextStyle(false, false, points ? 8 : 1.5) : font;
            if (localPoints != points) base = base.withSize(base.size() * (localPoints ? 5 : 1.0 / 5));
            var frame = Enclosure.nativeFrame(item, "frame", enclosure);
            var local = styled ? NativeText.font(item, "", base, localPoints) : font;
            if (frame.visible() && local == null) local = base;
            double gap = decimal(item, "minDistance", minimumDistance);
            return new Appearance(below, alignment && placement.align() != null ? placement.align() : align,
                    offset ? placement.x() : x, offset ? placement.y() : y,
                    local, localPoints, xmlCoordinates, alignment ? nativeVertical(text(item, "align")) : vertical, frame, alignToBarline,
                    number(item, "autoplace", 1) != 0, gap >= 0 ? gap : minimumDistance);
        }
    }

    record Placed(Caption caption, Expressions.Range bounds, double systemTop) {
        Placed clear(double limit, double rule, boolean below) {
            if (!Double.isFinite(limit)) return this;
            var frame = caption.measureFrame();
            var optical = TextMetrics.inkBounds(caption.content(), caption.size());
            double inward = below ? caption.y() - (frame == null ? optical.rise() : frame.ascent() + caption.frameStroke() / 2)
                    : caption.y() + (frame == null ? optical.drop() : frame.height() - frame.ascent() + caption.frameStroke() / 2);
            double shift = limit - inward;
            if (below ? shift <= 0 : shift >= 0) return this;
            var moved = (Caption) StaffShift.shift(caption, 0, shift);
            var extent = new Expressions.Range(bounds.left(), bounds.right(), Math.min(rule, bounds.top() + shift),
                    Math.max(rule, bounds.bottom() + shift));
            return new Placed(moved, extent, Math.min(systemTop, extent.top()));
        }
    }
    record Selection(String label, Appearance appearance) {}
    record Manual(Visibility visibility, Appearance appearance) {}

    record Rule(Mode mode, int interval, Appearance appearance, Relation relation, int staff,
                boolean restAlways, boolean restRange) {
        static final Rule DEFAULT = new Rule(Mode.SYSTEM, 1, Appearance.DEFAULT, Relation.TOP, 1, false, false);

        static Rule xml(Element item, Mode mode) {
            return new Rule(mode, 1, Appearance.xml(item), Relation.xml(item.getAttribute("system")),
                    Math.max(1, (int) value(item.getAttribute("staff"), 1)),
                    "yes".equals(item.getAttribute("multiple-rest-always")),
                    "yes".equals(item.getAttribute("multiple-rest-range")));
        }

        boolean shows(int index, boolean systemStart, int restCount, boolean firstMeasure, String label) {
            if (label.isEmpty() || mode == Mode.NONE) return false;
            if (mode == Mode.EVERY || restAlways && restCount > 1) return true;
            if (index == 0 && !firstMeasure && label.equals("1")) return false;
            if (mode == Mode.SYSTEM) return systemStart;
            int count = index + 1;
            try { count = Integer.parseInt(label); } catch (NumberFormatException ignored) {}
            return Math.floorMod(count - (firstMeasure ? 1 : 0), interval) == 0;
        }
    }

    record Track(PartSpan part, List<String> labels, NavigableMap<Integer, Rule> changes,
                 Map<Integer, Manual> manual) {
        Track {
            labels = List.copyOf(labels);
            changes = java.util.Collections.unmodifiableNavigableMap(new TreeMap<>(changes));
            manual = Map.copyOf(manual);
        }

        static Track global(Rule rule, Map<Integer, Manual> manual) {
            return new Track(null, List.of(), new TreeMap<>(Map.of(0, rule)), manual);
        }

        Rule at(int measure) {
            var entry = changes.floorEntry(measure);
            return entry == null ? null : entry.getValue();
        }
    }

    static final MeasureNumbers DEFAULT = new MeasureNumbers(List.of(Track.global(Rule.DEFAULT, Map.of())), List.of());

    public MeasureNumbers {
        tracks = List.copyOf(tracks);
        parts = List.copyOf(parts);
        java.util.Objects.requireNonNull(sections);
    }

    record XmlResult(List<String> labels, MeasureNumbers numbers) {}

    static XmlResult musicXml(Element root, List<Integer> partCounts) {
        List<String> primary = List.of();
        List<Track> tracks = new ArrayList<>();
        List<PartSpan> parts = new ArrayList<>();
        int earliest = Integer.MAX_VALUE, offset = 0, partIndex = 0;
        for (Element part : children(root, "part")) {
            int count = partIndex < partCounts.size() ? partCounts.get(partIndex) : 1;
            var span = new PartSpan(offset, count);
            parts.add(span);
            offset += count;
            List<String> labels = new ArrayList<>();
            var changes = new TreeMap<Integer, Rule>();
            for (Element measure : children(part, "measure")) {
                String label = measure.hasAttribute("text") ? measure.getAttribute("text") : measure.getAttribute("number");
                if ("yes".equals(measure.getAttribute("implicit"))) label = "";
                labels.add(label);
                for (Element print : children(measure, "print"))
                    for (Element item : children(print, "measure-numbering")) {
                        var mode = Mode.xml(item.getTextContent().trim());
                        if (mode != null) changes.put(labels.size() - 1, Rule.xml(item, mode));
                    }
            }
            if (partIndex++ == 0) primary = List.copyOf(labels);
            if (!changes.isEmpty()) {
                earliest = Math.min(earliest, changes.firstKey());
                tracks.add(new Track(span, labels, changes, Map.of()));
            }
        }
        if (tracks.isEmpty()) return new XmlResult(primary, DEFAULT);
        if (earliest > 0) {
            var changes = new TreeMap<Integer, Rule>();
            changes.put(0, Rule.DEFAULT);
            changes.put(earliest, new Rule(Mode.NONE, 1, Appearance.DEFAULT, Relation.TOP, 1, false, false));
            tracks.add(0, new Track(null, List.of(), changes, Map.of()));
        }
        return new XmlResult(primary, new MeasureNumbers(tracks, parts));
    }

    static MeasureNumbers nativeScore(Element style, List<Element> measures, SectionBreaks sections) {
        var ordinary = Appearance.nativeStyle(style, false);
        var alternate = Appearance.nativeStyle(style, true);
        var appearance = style != null && text(style, "measureNumberTextStyle").equals("measure_number_alternate")
                ? alternate : ordinary;
        Mode mode = style != null && number(style, "measureNumberSystem", 1) == 0 ? Mode.INTERVAL : Mode.SYSTEM;
        int interval = style == null ? 5 : Math.max(1, number(style, "measureNumberInterval", 5));
        var rule = new Rule(mode, interval, appearance, appearance.below ? Relation.BOTTOM : Relation.TOP, 1, false, false);
        var manual = new TreeMap<Integer, Manual>();
        for (int i = 0; i < measures.size(); i++) {
            Element measure = measures.get(i);
            Visibility visibility = nativeVisibility(measure);
            var items = children(measure, "MeasureNumber");
            Element item = items.isEmpty() ? null : items.get(0);
            if (item != null && number(item, "visible", 1) == 0) visibility = Visibility.HIDE;
            if (visibility != Visibility.AUTO || item != null)
                manual.put(i, new Manual(visibility, item == null ? null : switch (text(item, "style")) {
                    case "measure_number_alternate" -> alternate.local(item);
                    case "measure_number" -> ordinary.local(item);
                    default -> appearance.local(item);
                }));
        }
        return new MeasureNumbers(List.of(Track.global(rule, manual)), List.of(), sections);
    }

    static Visibility nativeVisibility(Element measure) {
        int mode = (int) value(text(measure, "measureNumberMode"), 0);
        return mode == 0 ? Visibility.AUTO : mode == 1 ? Visibility.SHOW : Visibility.HIDE;
    }

    private static double value(String text, double fallback) {
        try {
            double value = Double.parseDouble(text);
            return Double.isFinite(value) ? value : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    List<Selection> select(List<String> global, int measure, boolean systemStart, int restCount,
                           boolean enabled, boolean first, Integer staff, BitSet visible) {
        List<Selection> selected = null;
        for (Track track : tracks) {
            var rule = track.at(measure);
            if (rule == null || staff != null && !matches(track, rule, staff, visible)) continue;
            List<String> labels = track.part == null ? global : track.labels;
            String label = label(labels, measure);
            var manual = track.manual.get(measure);
            Visibility override = manual == null ? Visibility.AUTO : manual.visibility;
            if (label.isEmpty() || override == Visibility.HIDE || (override != Visibility.SHOW
                    && (!enabled || sections.at(measure) && !first || !rule.shows(measure, systemStart, restCount, first, label)))) continue;
            if (restCount > 1 && rule.restRange) {
                String end = label(labels, measure + restCount - 1);
                if (!end.isEmpty() && !end.equals(label)) label += "\u2013" + end;
            }
            var appearance = manual != null && manual.appearance != null ? manual.appearance : rule.appearance;
            var selection = new Selection(label, appearance);
            if (selected == null) selected = new ArrayList<>();
            if (!selected.contains(selection)) selected.add(selection);
        }
        return selected == null ? List.of() : List.copyOf(selected);
    }

    private static String label(List<String> labels, int measure) {
        return measure < labels.size() ? labels.get(measure) : Integer.toString(measure + 1);
    }

    private boolean matches(Track track, Rule rule, int staff, BitSet visible) {
        int leading = visible.nextSetBit(0), last = visible.length() - 1;
        int part = track.part == null ? -1 : track.part.target(rule.staff);
        return switch (rule.relation) {
            case PART -> staff == part;
            case TOP -> staff == systemTarget(leading, rule.staff, visible);
            case BOTTOM -> staff == systemTarget(last, rule.staff, visible);
            case PART_AND_TOP -> staff == part || staff == systemTarget(leading, rule.staff, visible);
            case PART_AND_BOTTOM -> staff == part || staff == systemTarget(last, rule.staff, visible);
        };
    }

    private int systemTarget(int edge, int staff, BitSet visible) {
        for (PartSpan span : parts)
            if (span.includes(edge)) {
                int target = span.target(staff);
                return visible.get(target) ? target : edge;
            }
        return edge;
    }
}
