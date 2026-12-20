package org.scoreengraver;

import java.util.ArrayList;
import java.util.Collections;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.w3c.dom.Element;
import static org.scoreengraver.FretDiagram.*;
import static org.scoreengraver.Xml.*;

/** Normalize MusicXML absolute frets and MSCX relative dots to a single printed grid. */
final class DiagramReader {
    private final int first, rows;
    private final List<Marker> markers;
    private final Marker unused;
    private final List<Dot> dots = new ArrayList<>();
    private final List<Barre> barres = new ArrayList<>();

    private DiagramReader(int strings, int rows, int first, Marker unused) {
        if (strings < 2 || strings > 24) throw new IllegalArgumentException("Invalid string count");
        this.first = first;
        this.rows = rows;
        this.unused = unused;
        markers = new ArrayList<>(Collections.nCopies(strings, unused));
    }

    static FretDiagram musicXml(Element frame) {
        int strings = number(frame, "frame-strings", 6);
        int first = number(frame, "first-fret", 1);
        String unplayed = frame.hasAttribute("unplayed") ? frame.getAttribute("unplayed").strip() : "x";
        String label = Legend.standard(first).position();
        boolean right = false;
        for (var fret : children(frame, "first-fret")) {
            if (fret.hasAttribute("text")) label = fret.getAttribute("text").strip();
            right = "right".equals(fret.getAttribute("location"));
        }
        var reader = new DiagramReader(strings, number(frame, "frame-frets", 4), first,
                unplayed.isEmpty() ? Marker.NONE : Marker.MUTED);
        Map<Integer, List<BarEndpoint>> ends = new LinkedHashMap<>();
        var openFingers = new ArrayList<>(Collections.nCopies(strings, ""));
        Map<Integer, Element> openSources = new LinkedHashMap<>();
        Geometry geometry = reader.dimensions(frame);
        int boardColor = NoteColors.color(frame, NoteColors.BLACK);
        for (Element note : children(frame, "frame-note")) {
            int index = strings - number(note, "string", 0);
            int fret = number(note, "fret", 0);
            reader.marker(index, fret == 0 ? Marker.OPEN : Marker.NONE);
            Element fingerSource = children(note, "fingering").stream().findFirst().orElse(null);
            String finger = fingerSource == null ? "" : fingerSource.getTextContent().strip();
            if (!finger.isBlank() && "yes".equals(fingerSource.getAttribute("alternate"))) finger = "(" + finger + ")";
            if (fret == 0) {
                if (!finger.isBlank()) {
                    openFingers.set(index, finger);
                    openSources.put(index, fingerSource);
                }
                continue;
            }
            int row = fret - reader.first + 1;
            var fingerStyle = finger.isBlank() ? null : fingerStyle(fingerSource, standardFingerSize(finger, geometry), boardColor);
            reader.dots.add(new Dot(index, row, finger, DotShape.ROUND, fingerStyle, finger.isBlank() ? FingerOffset.NONE : fingerOffset(fingerSource)));
            for (var barre : children(note, "barre")) {
                Integer color = barre.hasAttribute("color") ? NoteColors.color(barre, NoteColors.BLACK) : null;
                ends.computeIfAbsent(row, ignored -> new ArrayList<>())
                        .add(new BarEndpoint(index, barre.getAttribute("type"), color));
            }
        }
        reader.musicXmlBarres(ends);
        double widestFinger = openFingers.stream().mapToDouble(TextMetrics::ems).max().orElse(0);
        Fingerings fingers = Fingerings.NONE;
        if (widestFinger != 0) {
            double size = Math.min(.95, .93 * geometry.stringGap() / widestFinger);
            Map<Integer, Score.TextStyle> overrides = new LinkedHashMap<>();
            Map<Integer, FingerOffset> offsets = new LinkedHashMap<>();
            for (var entry : openSources.entrySet()) {
                var style = fingerStyle(entry.getValue(), size, boardColor);
                if (style != null) overrides.put(entry.getKey(), style);
                var offset = fingerOffset(entry.getValue());
                if (offset.visible()) offsets.put(entry.getKey(), offset);
            }
            fingers = new Fingerings(openFingers, new Score.TextStyle(false, false, size), overrides, offsets);
        }
        return reader.finish(false, new Legend(label, right, unplayed), 1, true, geometry, Spacing.DEFAULT)
                .withPosition(new Position(LabelPlacement.musicXml(frame), false, true))
                .withBoardColor(boardColor).withFingerings(fingers);
    }

    private static FingerOffset fingerOffset(Element item) {
        if (item == null) return FingerOffset.NONE;
        var position = LabelPlacement.musicXml(item);
        var origin = position.measureX() == null && position.staffY() == null ? null
                : new FingerOrigin(position.measureX(), position.staffY());
        return new FingerOffset(position.x(), position.y(), origin, null);
    }

    private static Score.TextStyle fingerStyle(Element item, double size, int boardColor) {
        if (item == null || !item.hasAttribute("font-size") && !item.hasAttribute("font-family")
                && !item.hasAttribute("font-weight") && !item.hasAttribute("font-style") && !item.hasAttribute("color")) return null;
        var style = TextMetrics.musicXmlStyle(item, size);
        return item.hasAttribute("color") ? style : style.withColor(boardColor);
    }

    private record BarEndpoint(int string, String type, Integer argb) {
        boolean start() { return "start".equals(type); }
        boolean typed() { return start() || "stop".equals(type); }
    }

    private void musicXmlBarres(Map<Integer, List<BarEndpoint>> groups) {
        for (var row : groups.entrySet()) {
            List<BarEndpoint> ends = row.getValue();
            if (ends.stream().anyMatch(e -> !e.typed())) {
                // Retain the historical pairing for documents that omit a required endpoint type.
                for (int i = 1; i < ends.size(); i += 2) barre(ends.get(i - 1), ends.get(i), row.getKey());
                continue;
            }
            // MusicXML defines a start at the lower-pitched string, independent of file order.
            ends.sort(Comparator.comparingInt(BarEndpoint::string).thenComparing(BarEndpoint::start));
            var starts = new ArrayDeque<BarEndpoint>();
            var orphanStops = new ArrayList<BarEndpoint>();
            for (var endpoint : ends) {
                if (endpoint.start()) starts.addLast(endpoint);
                else if (!starts.isEmpty()) barre(starts.removeLast(), endpoint, row.getKey());
                else orphanStops.add(endpoint);
            }
            // A single reversed pair is unambiguous in some older malformed exports.
            if (starts.size() == 1 && orphanStops.size() == 1) barre(starts.removeLast(), orphanStops.get(0), row.getKey());
        }
    }

    private void barre(BarEndpoint first, BarEndpoint second, int row) {
        if (first.string == second.string) return;
        BarEndpoint authoredStart = second.start() && !first.start() ? second : first;
        BarEndpoint other = authoredStart == first ? second : first;
        Integer color = authoredStart.argb != null ? authoredStart.argb : other.argb;
        barres.add(new Barre(Math.min(first.string, second.string), Math.max(first.string, second.string), row, color));
    }

    // Frame dimensions describe the grid. Markers, position labels and
    // fingerings are additional ink outside the requested rectangle.
    private Geometry dimensions(Element frame) {
        Double width = tenths(frame, "width"), height = tenths(frame, "height");
        var standard = Geometry.DEFAULT;
        if (width == null && height == null) return standard;
        double strings = width != null && width > 0 ? width / (markers.size() - 1) : standard.stringGap();
        double frets = standard.fretGap(), nut = standard.nutWidth();
        if (height != null && height > 0 && rows > 0) {
            nut = Math.max(.08, Math.min(nut, .3 * height / rows));
            double inset = first == 1 ? (nut - .08) / 2 : 0;
            frets = (height - inset) / rows;
        }
        double dot = Math.min(standard.dotDiameter(), .75 * Math.min(strings, frets));
        return new Geometry(strings, frets, dot, nut);
    }

    private static boolean horizontal(String value, boolean fallback) {
        return switch (value) {
            case "horizontal", "1" -> true;
            case "vertical", "0" -> false;
            default -> fallback;
        };
    }

    record Defaults(int strings, int rows, boolean horizontal, boolean right, String suffix, double scale,
                    boolean nut, boolean below, Geometry geometry, Scene.Align chordAlign, Spacing spacing, Score.TextStyle numberStyle, Score.TextStyle fingerStyle) {
        Defaults(int strings, int rows, boolean horizontal) {
            this(strings, rows, horizontal, false, "", 1, true, false, Geometry.DEFAULT, Scene.Align.CENTER, Spacing.NATIVE, NUMBER_STYLE, NUMBER_STYLE);
        }

        static Defaults read(Element root) {
            return read(root, root.getAttribute("version"));
        }

        static Defaults read(Element root, String version) {
            Geometry base = version.startsWith("2.") || version.startsWith("3.")
                    ? Geometry.NATIVE_LEGACY : Geometry.DEFAULT;
            for (Element style : children(root, "Style"))
                return new Defaults(number(style, "fretStrings", 6), number(style, "fretFrets", 4),
                        DiagramReader.horizontal(text(style, "fretOrientation"), false),
                        Set.of("1", "right").contains(text(style, "fretNumPos")),
                        number(style, "fretUseCustomSuffix", 0) == 1 ? text(style, "fretCustomSuffix", "fr") : "",
                        decimal(style, "fretMag", 1), number(style, "fretNut", 1) != 0,
                        Set.of("1", "below").contains(text(style, "fretPlacement")),
                        new Geometry(decimal(style, "fretStringSpacing", base.stringGap()),
                                decimal(style, "fretFretSpacing", base.fretGap()),
                                decimal(style, "fretDotSpatiumSize", base.dotDiameter()),
                                decimal(style, "fretNutThickness", base.nutWidth()),
                                decimal(style, "barreLineWidth", base.barreLineWidth()),
                                number(style, "barreAppearanceSlur", 0) != 0,
                                number(style, "fretStyleExtended", 0) != 0),
                        switch (text(style, "chordAlignmentToFretboard")) {
                            case "left" -> Scene.Align.LEFT;
                            case "right" -> Scene.Align.RIGHT;
                            default -> Scene.Align.CENTER;
                        },
                        new Spacing(decimal(style, "harmonyFretDist", Spacing.NATIVE.chord()), decimal(style, "fretY", Spacing.NATIVE.staff()),
                                decimal(style, "fretMinDistance", Spacing.NATIVE.clearance())), DiagramReader.labelStyle(style, "FretNumber"), DiagramReader.labelStyle(style, "Fingering"));
            return new Defaults(6, 4, false, false, "", 1, true, false, base, Scene.Align.CENTER, Spacing.NATIVE, NUMBER_STYLE, NUMBER_STYLE);
        }
    }

    private static Score.TextStyle labelStyle(Element style, String category) {
        String prefix = "fretDiagram" + category;
        double points = TextMetrics.points(text(style, prefix + "FontSize"), 6);
        int flags = number(style, prefix + "FontStyle", 0);
        var family = TextFonts.parse(text(style, prefix + "FontFace"));
        if (points == 6 && flags == 0 && family.isEmpty()) return NUMBER_STYLE;
        return new Score.TextStyle((flags & 1) != 0, (flags & 2) != 0, NUMBER_STYLE.size() * points / 6,
                Enclosure.NONE, family, TextDecoration.nativeFlags(flags));
    }

    static FretDiagram nativeItem(Element item, Defaults defaults) {
        int strings = number(item, "strings", defaults.strings);
        var reader = new DiagramReader(strings, number(item, "frets", defaults.rows), number(item, "fretOffset", 0) + 1, Marker.NONE);
        var nested = children(item, "fretDiagram");
        Element grid = nested.isEmpty() ? item : nested.get(0);
        for (Element string : children(grid, "string")) {
            int index = Integer.parseInt(string.getAttribute("no"));
            String mark = text(string, "marker");
            reader.marker(index, switch (mark) {
                case "circle", "79" -> Marker.OPEN;
                case "cross", "88" -> Marker.MUTED;
                // Direct legacy grids used character codes: X was muted,
                // any other numeric marker indicated an open string.
                default -> grid == item && !mark.isEmpty() && mark.chars().allMatch(Character::isDigit)
                        ? Marker.OPEN : Marker.NONE;
            });
            for (Element dot : children(string, "dot")) {
                String value = dot.hasAttribute("fret") ? dot.getAttribute("fret") : dot.getTextContent().strip();
                int fret = Integer.parseInt(value);
                // Native zero clears earlier stops on this string. Markers
                // survive the reset, and later dots can still add new stops.
                if (fret == 0) reader.dots.removeIf(previous -> previous.string() == index);
                if (fret <= 0) continue;
                DotShape shape = switch (dot.getTextContent().strip()) {
                    case "cross" -> DotShape.CROSS;
                    case "square" -> DotShape.SQUARE;
                    case "triangle" -> DotShape.TRIANGLE;
                    default -> DotShape.ROUND;
                };
                reader.dots.add(new Dot(index, fret, text(string, "fingering"), shape));
            }
        }
        for (Element barre : children(grid, "barre")) {
            if (!barre.hasAttribute("start")) {
                // Older files store only an enabled flag. The first stopped string sets
                // both the start and the fret, independent of XML element order.
                if (grid == item && number(item, "barre", 0) > 0) {
                    Dot start = null;
                    for (Dot dot : reader.dots)
                        if (start == null || dot.string() < start.string()) start = dot;
                    if (start != null && start.string() < strings - 1)
                        reader.barres.add(new Barre(start.string(), strings - 1, start.fret()));
                }
                continue;
            }
            int left = Integer.parseInt(barre.getAttribute("start"));
            int right = Integer.parseInt(barre.getAttribute("end"));
            reader.barres.add(new Barre(left, right == -1 ? strings - 1 : right,
                    Integer.parseInt(barre.getTextContent().strip())));
        }
        String label = reader.first == 1 ? "" : reader.first + defaults.suffix;
        return reader.finish(horizontal(text(item, "orientation"), defaults.horizontal),
                new Legend(label, defaults.right, "x", defaults.chordAlign, HarmonyFonts.BASE, false, defaults.numberStyle),
                decimal(item, "mag", defaults.scale),
                number(item, "showNut", defaults.nut ? 1 : 0) != 0, defaults.geometry, defaults.spacing)
                .withPosition(nativePosition(item, defaults.spacing))
                .withBoardColor(NoteColors.nativeColor(item, NoteColors.BLACK))
                .withFingerings(nativeFingers(item, strings, defaults.fingerStyle));
    }

    private static Fingerings nativeFingers(Element item, int strings, Score.TextStyle style) {
        if (number(item, "fretShowFingering", 0) == 0) return Fingerings.NONE;
        String[] values = text(item, "fretFingering").split(",");
        if (values.length != strings) return Fingerings.NONE;
        var labels = new ArrayList<String>();
        for (int i = strings - 1; i >= 0; i--) {
            try {
                int finger = Integer.parseInt(values[i].strip());
                labels.add(finger > 0 ? Integer.toString(finger) : "");
            } catch (NumberFormatException invalid) {
                return Fingerings.NONE;
            }
        }
        return new Fingerings(labels, style);
    }

    private static Position nativePosition(Element item, Spacing spacing) {
        boolean automatic = number(item, "autoplace", 1) != 0;
        var offset = LabelPlacement.nativeItem(item);
        var origin = new LabelPlacement(null, offset.y() - spacing.staff(), offset.x(), 0, null, LabelPlacement.Vertical.BASELINE);
        return new Position(origin, true, automatic);
    }

    private void marker(int index, Marker value) {
        if (index < 0 || index >= markers.size()) throw new IllegalArgumentException("Invalid diagram string");
        markers.set(index, value);
    }

    private FretDiagram finish(boolean horizontal, Legend legend, double scale, boolean nut, Geometry geometry, Spacing spacing) {
        for (Barre b : barres) {
            dots.removeIf(d -> d.fret() == b.fret() && d.string() >= b.left() && d.string() <= b.right()
                    && d.shape() == DotShape.ROUND && d.finger().isBlank());
            // Only inferred unplayed strings are covered by a barre. Preserve explicit native mutes.
            if (unused == Marker.MUTED)
                for (int i = Math.max(0, b.left()); i <= b.right() && i < markers.size(); i++)
                    if (markers.get(i) == Marker.MUTED) marker(i, Marker.NONE);
        }
        return new FretDiagram(first, rows, markers, dots, barres, horizontal, legend, scale, nut, geometry, spacing);
    }
}
