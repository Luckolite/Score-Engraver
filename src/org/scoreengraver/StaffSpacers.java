package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.SystemLayout.Position;
import static org.scoreengraver.Xml.*;

/** Distances between facing staff rules in staff spaces. */
public record StaffSpacers(Map<Integer, Double> offsets, Map<Position, Spacer> measures) {
    public record Spacer(double up, double down, Double fixed) {
        public Spacer {
            if (!Double.isFinite(up) || !Double.isFinite(down) || up < 0 || down < 0
                    || fixed != null && (!Double.isFinite(fixed) || fixed < 0))
                throw new IllegalArgumentException("Invalid staff spacer");
        }
    }
    /** Distances from the first and last visible staff to neighbouring systems or the page top. */
    record Edge(double up, double down, Double fixed) {
        static final Edge NONE = new Edge(0, 0, null);
    }

    static final StaffSpacers EMPTY = new StaffSpacers(Map.of(), Map.of());

    public StaffSpacers {
        for (double offset : offsets.values())
            if (!Double.isFinite(offset)) throw new IllegalArgumentException("Invalid staff offset");
        offsets = Map.copyOf(offsets);
        measures = Map.copyOf(measures);
    }

    boolean isEmpty() { return offsets.isEmpty() && measures.isEmpty(); }

    // Resolve after line breaking. A spacer belongs to its staff even if
    // intervening empty staves disappear or the measure moves to a new row.
    Double gap(int above, int below, int first, int end, double base) {
        Double offset = offsets.get(below);
        double minimum = 0;
        Double fixed = null;
        if (!measures.isEmpty()) {
            for (int bar = first; bar < end; bar++) {
                var upper = measures.get(new Position(bar, above));
                var lower = measures.get(new Position(bar, below));
                if (upper != null) {
                    minimum = Math.max(minimum, upper.down);
                    if (upper.fixed != null && (fixed == null || upper.fixed > fixed)) fixed = upper.fixed;
                }
                if (lower != null) minimum = Math.max(minimum, lower.up);
            }
        }
        if (fixed != null) return fixed;
        if (minimum == 0 && offset == null) return null;
        return Math.max(minimum, base + (offset == null ? 0 : offset));
    }

    Edge edge(int leading, int trailing, int first, int end) {
        if (measures.isEmpty()) return Edge.NONE;
        double up = 0, down = 0;
        Double fixed = null;
        for (int bar = first; bar < end; bar++) {
            Spacer top = measures.get(new Position(bar, leading));
            Spacer bottom = measures.get(new Position(bar, trailing));
            if (top != null) up = Math.max(up, top.up());
            if (bottom != null) {
                down = Math.max(down, bottom.down());
                if (bottom.fixed() != null && (fixed == null || bottom.fixed() > fixed)) fixed = bottom.fixed();
            }
        }
        return up == 0 && down == 0 && fixed == null ? Edge.NONE : new Edge(up, down, fixed);
    }

    static final class Reader {
        private final Map<Integer, Double> offsets = new HashMap<>();
        private final Map<Position, Spacer> measures = new HashMap<>();

        void staff(int staff, Element definition) {
            double offset = decimal(definition, "distOffset", 0);
            if (offset != 0) offsets.put(staff, offset);
        }

        void measure(int staff, int bar, Element measure) {
            double up = 0, down = 0, fixed = -1;
            for (var node = measure.getFirstChild(); node != null; node = node.getNextSibling()) {
                switch (node.getNodeName()) {
                    case "vspacerUp" -> up = Double.parseDouble(node.getTextContent());
                    case "vspacerDown" -> down = Double.parseDouble(node.getTextContent());
                    case "vspacerFixed" -> fixed = Double.parseDouble(node.getTextContent());
                }
            }
            if (up > 0 || down > 0 || fixed >= 0)
                measures.put(new Position(bar, staff), new Spacer(up, down, fixed >= 0 ? fixed : null));
        }

        StaffSpacers build() {
            return offsets.isEmpty() && measures.isEmpty() ? EMPTY : new StaffSpacers(offsets, measures);
        }
    }
}
