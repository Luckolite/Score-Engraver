package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;
import static org.scoreengraver.Score.*;

/** Successive string tensions in semitones. A nonzero first value is a pre-bend. */
public record Bend(List<Double> levels, List<Printed> printed) {
    public record Printed(BendAppearance appearance, LabelPlacement position, boolean angled) {
        static final Printed DEFAULT = new Printed(BendAppearance.standard(Scene.BendStroke.Shape.LOCAL), LabelPlacement.AUTO, false);
    }

    public Bend(List<Double> levels) { this(levels, java.util.Collections.nCopies(levels.size(), Printed.DEFAULT)); }

    public Bend {
        levels = List.copyOf(levels);
        printed = List.copyOf(printed);
        if (levels.size() != printed.size()) throw new IllegalArgumentException("Missing bend appearance");
        if (levels.isEmpty() || levels.stream().anyMatch(v -> !Double.isFinite(v) || v < 0)
                || levels.size() == 1 && levels.get(0) == 0)
            throw new IllegalArgumentException("Invalid bend levels");
    }

    static Bend musicXml(Element technical) {
        List<Double> values = new ArrayList<>();
        List<Printed> printed = new ArrayList<>();
        for (Element item : children(technical, "bend")) {
            if ("no".equals(item.getAttribute("print-object")) || !barGlyph(item).isEmpty()) continue;
            double signed = decimal(item, "bend-alter", 0);
            boolean release = has(item, "release"), preBend = has(item, "pre-bend");
            if (!Double.isFinite(signed) || signed == 0 || signed < 0 && !release && !preBend) continue;
            // MusicXML encodes pre-bends and releases as negative changes. Older
            // writers also use a positive magnitude with the explicit technique.
            double amount = Math.abs(signed);
            var mark = xmlAppearance(item);
            if (values.isEmpty()) {
                values.add(release || preBend ? amount : 0);
                printed.add(mark);
            }
            double previous = values.get(values.size() - 1);
            append(values, printed, release ? Math.max(0, previous - amount) : amount, mark, false);
        }
        return finish(values, printed);
    }

    private static String barGlyph(Element bend) {
        return switch (text(bend, "with-bar")) {
            case "scoop" -> "guitarVibratoBarScoop";
            case "dip" -> "guitarVibratoBarDip";
            default -> "";
        };
    }

    static void musicXmlBar(Element bend, Time time, List<Direction> directions) {
        String glyph = barGlyph(bend);
        for (Element bar : children(bend, "with-bar")) {
            boolean below = "below".equals(bar.getAttribute("placement"));
            var position = LabelPlacement.musicXml(bar);
            int color = NoteColors.color(bar, NoteColors.color(bend, NoteColors.BLACK));
            if (!glyph.isEmpty()) {
                var style = MarkAppearance.symbolStyle(bar, Mark.STRING_TECHNIQUE, 1, false).withColor(color);
                directions.add(new Direction(time, Mark.STRING_TECHNIQUE, glyph, below, style).positioned(position));
            } else if (!bar.getTextContent().isBlank()) {
                var style = TextMetrics.musicXmlStyle(bar, 1.8).withColor(color);
                directions.add(new Direction(time, Mark.WORDS, bar.getTextContent().strip(), below, style).positioned(position));
            }
        }
    }

    private static Printed xmlAppearance(Element mark) {
        int color = NoteColors.color(mark, NoteColors.BLACK);
        TextStyle font = TextMetrics.musicXmlStyle(mark, 1.45);
        var stroke = new BendAppearance(.12, .54, .58, font, color);
        return new Printed(stroke, LabelPlacement.musicXml(mark), mark.getAttribute("shape").equals("angled"));
    }

    static Bend nativeNote(Element note) {
        for (Element item : children(note, "Bend")) {
            if ("0".equals(text(item, "visible"))) continue;
            var mark = nativeAppearance(item);
            List<Double> values = new ArrayList<>();
            List<Printed> printed = new ArrayList<>();
            int previousTime = -1;
            for (Element point : children(item, "point")) {
                if (!point.hasAttribute("pitch")) continue;
                // Native pitch steps divide a whole tone into 100 units.
                double level = Double.parseDouble(point.getAttribute("pitch")) / 50;
                String timestamp = point.getAttribute("time");
                int time = timestamp.isBlank() ? previousTime + 1 : Integer.parseInt(timestamp);
                if (Double.isFinite(level) && level >= 0)
                    append(values, printed, level, mark, level > 0 && time > previousTime);
                previousTime = time;
            }
            return finish(values, printed);
        }
        return null;
    }

    private static Printed nativeAppearance(Element item) {
        int color = NoteColors.nativeColor(item, NoteColors.BLACK);
        TextStyle font = TextStyle.standard(Mark.WORDS).withSize(1.6).withFamilies(List.of("Edwin")).withColor(color);
        double width = .15, arrow = .5;
        Element root = item.getOwnerDocument().getDocumentElement();
        for (Element score : children(root, "Score")) for (Element style : children(score, "Style")) {
            double w = decimal(style, "bendLineWidth", width), a = decimal(style, "bendArrowWidth", arrow);
            if (w > 0 && Double.isFinite(w)) width = w;
            if (a > 0 && Double.isFinite(a)) arrow = a;
            font = NativeText.font(style, "bendFont", font, false);
        }
        if (has(item, "color")) font = font.withColor(color);
        var appearance = new BendAppearance(width, arrow, arrow, font, color, true);
        return new Printed(appearance, LabelPlacement.nativeItem(item), false);
    }

    private static void append(List<Double> values, List<Printed> printed, double level, Printed mark, boolean hold) {
        if (values.isEmpty() || values.get(values.size() - 1) != level || hold) {
            values.add(level);
            printed.add(mark);
        }
    }

    private static Bend finish(List<Double> values, List<Printed> printed) {
        return values.isEmpty() || values.stream().allMatch(level -> level == 0) ? null : new Bend(values, printed);
    }

    static String label(double semitones, boolean compact) {
        if (semitones == 2) return compact ? "1" : "full";
        double quarters = semitones * 2;
        if (quarters != Math.rint(quarters)) return Double.toString(semitones / 2);
        int n = (int) quarters;
        String fraction = switch (n % 4) {
            case 1 -> "1/4";
            case 2 -> "1/2";
            case 3 -> "3/4";
            default -> "";
        };
        if (compact && n >= 4) return (n / 4) + switch (n % 4) {
            case 1 -> "¼";
            case 2 -> "½";
            case 3 -> "¾";
            default -> "";
        };
        return n < 4 ? fraction : (n / 4) + (fraction.isEmpty() ? "" : " " + fraction);
    }
}
