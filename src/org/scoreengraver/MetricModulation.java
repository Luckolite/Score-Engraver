package org.scoreengraver;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Written pulse groups. Indices and ties are local to each side of the relation. */
public record MetricModulation(Group left, Group right, String rate, boolean parentheses, boolean arrows) {
    public record Note(String unit, int dots, List<String> beams, boolean tied) {
        public Note { beams = List.copyOf(beams); }
        String beam(int level) { return level < beams.size() ? beams.get(level) : ""; }
    }

    public record Tuplet(int first, int last, int actual, Score.TupletStyle style) {}
    public record Group(List<Note> notes, List<Tuplet> tuplets) {
        public Group {
            notes = List.copyOf(notes);
            tuplets = List.copyOf(tuplets);
        }
    }

    static MetricModulation read(Element item) {
        var left = new Reader();
        var right = new Reader();
        Reader side = left;
        for (var part : children(item, null)) {
            switch (part.getTagName()) {
                case "metronome-relation" -> side = right;
                case "metronome-note" -> side.note(part);
                case "beat-unit" -> {
                    if (!left.notes.isEmpty()) side = right;
                    side.add(part.getTextContent().strip(), 0, List.of(), false);
                }
                case "beat-unit-dot" -> side.extend(false);
                case "beat-unit-tied" -> {
                    side.extend(true);
                    side.add(text(part, "beat-unit"), children(part, "beat-unit-dot").size(), List.of(), false);
                }
            }
        }
        if (left.notes.isEmpty()) return null;
        return new MetricModulation(left.group(), right.group(), text(item, "per-minute"),
                "yes".equals(item.getAttribute("parentheses")), has(item, "metronome-arrows"));
    }

    private static final class Reader {
        final List<Note> notes = new ArrayList<>();
        final List<Tuplet> tuplets = new ArrayList<>();
        final ArrayDeque<Tuplet> open = new ArrayDeque<>();

        Group group() { return new Group(notes, tuplets); }

        void add(String unit, int dots, List<String> beams, boolean tied) {
            if (!unit.isEmpty()) notes.add(new Note(unit, dots, beams, tied));
        }

        void extend(boolean tie) {
            int i = notes.size() - 1;
            if (i < 0) return;
            Note n = notes.get(i);
            notes.set(i, new Note(n.unit, n.dots + (tie ? 0 : 1), n.beams, tie || n.tied));
        }

        void note(Element item) {
            var beams = new ArrayList<String>();
            for (var b : children(item, "metronome-beam")) {
                String number = b.getAttribute("number");
                int level = number.isEmpty() ? 1 : Integer.parseInt(number);
                if (level < 1 || level > 8) continue;
                while (beams.size() < level) beams.add("");
                beams.set(level - 1, b.getTextContent().strip());
            }
            int index = notes.size();
            boolean tie = children(item, "metronome-tied").stream()
                    .anyMatch(t -> "start".equals(t.getAttribute("type")));
            add(text(item, "metronome-type"), children(item, "metronome-dot").size(), beams, tie);
            if (notes.size() == index) return;
            for (var t : children(item, "metronome-tuplet")) {
                if ("start".equals(t.getAttribute("type"))) {
                    int actual = number(t, "actual-notes", 3);
                    var style = Tuplets.xmlStyle(t, actual, number(t, "normal-notes", 2));
                    open.push(new Tuplet(index, index, actual, style));
                } else if ("stop".equals(t.getAttribute("type")) && !open.isEmpty()) {
                    var start = open.pop();
                    tuplets.add(new Tuplet(start.first, index, start.actual, start.style));
                }
            }
        }
    }
}
