package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Xml.*;

/** Native string-tuning lists, with the actual string numbers and written pitches in aligned columns. */
final class StringTunings {
    private StringTunings() {}

    private static final double SYMBOL_WIDTH = 2.17;
    private static final double SYMBOL_HEIGHT = 2.16;
    private static final double TEXT_BASELINE = 1.81;
    private static final double COLUMN_GAP = 1.55;
    private static final String[] PITCHES = {"C\u266e", "C\u266f", "D\u266e", "D\u266f", "E\u266e", "F\u266e",
            "F\u266f", "G\u266e", "G\u266f", "A\u266e", "A\u266f", "B\u266e"};

    static void nativeItem(Element item, Time time, List<Direction> out) {
        if (number(item, "visible", 1) == 0) return;
        var style = NativeText.font(item, "", TextStyle.standard(Mark.STRING_TUNINGS).withSize(2), false);
        var data = children(item, "StringData");
        Set<Integer> shown = new HashSet<>();
        for (String index : text(item, "visibleStrings").split(",")) {
            try { shown.add(Integer.parseInt(index.strip())); }
            catch (NumberFormatException ignored) { }
        }
        List<String> strings = new ArrayList<>();
        if (!data.isEmpty()) {
            var pitches = children(data.get(0), "string");
            for (int i = pitches.size() - 1; i >= 0; i--) {
                if (!shown.contains(i)) continue;
                try {
                    int pitch = Integer.parseInt(pitches.get(i).getTextContent().strip());
                    if (pitch < 0 || pitch > 127) continue;
                    int string = pitches.size() - i;
                    var number = InstrumentDirection.inline("guitarString" + string);
                    if (number.isEmpty()) number = "(" + string + ")";
                    strings.add(number + " \u2013 " + PITCHES[Math.floorMod(pitch, 12)]);
                } catch (NumberFormatException ignored) { }
            }
        }
        int rows = strings.size() >= 4 ? (strings.size() + 1) / 2 : strings.size();
        StringBuilder content = new StringBuilder();
        for (int row = 0; row < rows; row++) {
            if (row > 0) content.append('\n');
            content.append(strings.get(row));
            if (row + rows < strings.size()) content.append('\t').append(strings.get(row + rows));
        }
        out.add(new Direction(time, Mark.STRING_TUNINGS, content.toString(), text(item, "placement").equals("below"),
                style).positioned(LabelPlacement.nativeItem(item)));
    }

    private record Cell(String number, String pitch) {
        static Cell read(String text) {
            int separator = text.indexOf(" \u2013 ");
            return new Cell(text.substring(0, separator), text.substring(separator + 1));
        }
    }

    private record Metrics(List<List<Cell>> rows, double firstWidth, double width, double ascent, double height,
                           double textX, double leading) {
        static Metrics of(String content, TextStyle style) {
            if (content.isEmpty()) return new Metrics(List.of(), 1.15, 1.15, .075, 2.575, 0, 0);
            var rows = new ArrayList<List<Cell>>();
            double textX = SYMBOL_WIDTH + .5 + .34 * (style.size() - 2);
            double leading = Math.max(2.706, 2.706 + .92 * (style.size() - 2));
            double firstWidth = 0, secondWidth = 0;
            for (String line : content.split("\n")) {
                var cells = new ArrayList<Cell>();
                for (String entry : line.split("\t")) {
                    var cell = Cell.read(entry);
                    cells.add(cell);
                    double width = textX + pitchWidth(cell.pitch, style);
                    if (cells.size() == 1) firstWidth = Math.max(firstWidth, width);
                    else secondWidth = Math.max(secondWidth, width);
                }
                rows.add(List.copyOf(cells));
            }
            double width = firstWidth + (secondWidth == 0 ? 0 : COLUMN_GAP + secondWidth);
            // The pitch names contain capitals and accidentals, without text descenders.
            double ascent = Math.max(0, .73 * style.size() - TEXT_BASELINE);
            double height = (rows.size() - 1) * leading + Math.max(SYMBOL_HEIGHT, TEXT_BASELINE + .07 * style.size());
            return new Metrics(List.copyOf(rows), firstWidth, width, ascent, height, textX, leading);
        }
    }

    private static double pitchWidth(String pitch, TextStyle style) {
        double regular = switch (pitch.charAt(pitch.length() - 2)) {
            case 'E' -> 2.72;
            case 'B' -> 2.73;
            case 'G' -> 2.92;
            default -> 2.84;
        };
        if (pitch.endsWith("\u266f")) regular += .12;
        if (!style.families().isEmpty() && !style.families().get(0).equalsIgnoreCase("Edwin"))
            return new StyledText(pitch, List.of(new StyledText.Run(pitch, style))).width(style.size());
        return regular * style.size() / 2 * (style.bold() ? 1.1 : 1);
    }

    static double gap(Direction direction) {
        if (direction.below()) return 1.3;
        return direction.value().isEmpty() ? 2.27 : .74 + .30 * Math.max(0, direction.style().size() - 2);
    }

    static void place(Expressions.Located item, List<Ink> ink, Expressions.MarkRows rows, double left, double right) {
        var d = item.direction();
        var bounds = Metrics.of(d.value(), d.style());
        double origin = Double.isFinite(item.measureStart()) ? item.measureStart() : item.x();
        double x = d.placement().left(origin + 1, origin, item.measureStart(), bounds.width, Align.LEFT);
        x = Math.max(Math.min(origin, left), Math.min(x, right - bounds.width));
        double y = rows.reserve(x, x + bounds.width, .1, d.below(), bounds.ascent, bounds.height, d.placement());
        ink.add(new Label(Mark.STRING_TUNINGS, d.content(), x, y, d.style()));
    }

    static void draw(Drawing out, Label label) {
        var style = label.style();
        var bounds = Metrics.of(label.value(), style);
        if (style.argb() != NoteColors.BLACK) out.color(style.argb());
        if (bounds.rows.isEmpty()) {
            fork(out, label.x(), label.y());
        } else {
            for (int row = 0; row < bounds.rows.size(); row++) {
                var cells = bounds.rows.get(row);
                double y = label.y() + row * bounds.leading;
                for (int col = 0; col < cells.size(); col++) {
                    var cell = cells.get(col);
                    double x = label.x() + (col == 0 ? 0 : bounds.firstWidth + COLUMN_GAP);
                    boolean glyph = cell.number.length() == 1;
                    var type = new Drawing.Type(glyph ? Drawing.Face.MUSIC : Drawing.Face.SERIF, glyph ? 4 : 1.6, false, false);
                    out.text(cell.number, x, y + SYMBOL_HEIGHT, Align.LEFT, type, false);
                    out.styled(new StyledText(cell.pitch, List.of(new StyledText.Run(cell.pitch, style))),
                            x + bounds.textX, y + TEXT_BASELINE, Align.LEFT);
                }
            }
        }
        if (style.argb() != NoteColors.BLACK) out.restore();
    }

    private static void fork(Drawing out, double x, double y) {
        out.begin("StringTunings", .15, false, StrokePattern.SOLID);
        out.move(x, y);
        out.line(x, y + 1.4);
        out.cubic(x, y + 1.54, x + .11, y + 1.65, x + .25, y + 1.65);
        out.line(x + .75, y + 1.65);
        out.cubic(x + .89, y + 1.65, x + 1, y + 1.54, x + 1, y + 1.4);
        out.line(x + 1, y);
        out.move(x + .5, y + 1.65);
        out.line(x + .5, y + 2.5);
        out.end();
    }
}
