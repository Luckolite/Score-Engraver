package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Layout hints in staff spaces. Frames are anchored before a zero-based measure. */
public record SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                           Map<Integer, List<Frame>> frames) {
    /** Height and gaps follow staff size. Frame margins stay in millimetres. */
    public record Frame(double height, double topGap, double bottomGap, boolean autoSize,
                        Paper.Margins marginsMm, List<Credits.Entry> entries) {
        public Frame {
            checkDistance(height);
            checkDistance(topGap);
            checkDistance(bottomGap);
            checkDistance(marginsMm.left());
            checkDistance(marginsMm.right());
            checkDistance(marginsMm.top());
            checkDistance(marginsMm.bottom());
            entries = List.copyOf(entries);
        }
    }

    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps) {
        this(systems, gaps, Map.of());
    }

    public List<Frame> framesAt(int measure) { return frames.getOrDefault(measure, List.of()); }

    public static final SystemLayout EMPTY = new SystemLayout(Map.of(), Map.of());
    /** Zero-based measure and staff indices use -1 for score-wide defaults. */
    public static final int DEFAULT = -1;

    public record Position(int measure, int staff) {}
    public record Insets(double left, double right, Double top, Double distance) {
        public Insets {
            checkDistance(left);
            checkDistance(right);
            if (top != null) checkDistance(top);
            if (distance != null) checkDistance(distance);
        }

        static final Insets NONE = new Insets(0, 0, null, null);
    }

    public SystemLayout {
        systems = Map.copyOf(systems);
        gaps = Map.copyOf(gaps);
        if (frames.isEmpty()) frames = Map.of();
        else {
            var copy = new HashMap<Integer, List<Frame>>();
            frames.forEach((index, list) -> copy.put(index, List.copyOf(list)));
            frames = Map.copyOf(copy);
        }
        gaps.values().forEach(SystemLayout::checkDistance);
    }

    private static void checkDistance(double value) {
        if (value < 0 || !Double.isFinite(value)) throw new IllegalArgumentException("Invalid layout distance");
    }

    public Insets at(int measure) {
        return systems.getOrDefault(measure, systems.getOrDefault(DEFAULT, Insets.NONE));
    }

    public Double staffGap(int measure, int staff) {
        if (gaps.isEmpty()) return null;
        Double gap = gaps.get(new Position(measure, staff));
        if (gap == null) gap = gaps.get(new Position(DEFAULT, staff));
        return gap == null ? gaps.get(new Position(DEFAULT, DEFAULT)) : gap;
    }

    static final class Reader {
        private final Map<Integer, Insets> systems = new HashMap<>();
        private final Map<Position, Double> gaps = new HashMap<>();

        private static Double distance(Element element, String tag, Double fallback) {
            double tenths = decimal(element, tag, -1);
            if (tenths < 0 || !Double.isFinite(tenths)) return fallback;
            return tenths / 10;
        }

        Reader(Element root) {
            for (Element defaults : children(root, "defaults")) read(defaults, DEFAULT, 0, null);
        }

        void read(Element source, int measure, int firstStaff, PartPlacement placement) {
            if (placement != null && ("yes".equals(source.getAttribute("new-system"))
                    || "yes".equals(source.getAttribute("new-page")))) placement.newSystem();
            for (Element layout : children(source, "system-layout")) {
                Insets base = systems.getOrDefault(measure, systems.getOrDefault(DEFAULT, Insets.NONE));
                double left = base.left, right = base.right;
                for (Element margins : children(layout, "system-margins")) {
                    left = distance(margins, "left-margin", left);
                    right = distance(margins, "right-margin", right);
                }
                systems.put(measure, new Insets(left, right, distance(layout, "top-system-distance", base.top),
                        distance(layout, "system-distance", base.distance)));
            }
            for (Element layout : children(source, "staff-layout")) {
                int number = attributeNumber(layout);
                int staff = number == 0 && measure == DEFAULT ? DEFAULT : firstStaff + Math.max(0, number - 1);
                Double gap = distance(layout, "staff-distance", null);
                if (gap == null) continue;
                gaps.put(new Position(measure, staff), gap);
                if (placement != null) placement.distance(staff - firstStaff, gap);
            }
        }

        private static int attributeNumber(Element layout) {
            String number = layout.getAttribute("number");
            return number.isBlank() ? 0 : Integer.parseInt(number);
        }

        SystemLayout finish() {
            return systems.isEmpty() && gaps.isEmpty() ? EMPTY : new SystemLayout(systems, gaps);
        }
    }
}
