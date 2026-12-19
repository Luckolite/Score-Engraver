package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;

/** Page breaks operate on complete systems after all vertical collisions have been resolved. */
public final class Pagination {
    private static final double GAP = 4;

    private Pagination() {}

    /** Zero-based measure interval [first, end). Coordinates belong to this page. */
    public record Page(int first, int end, Scene scene) {}

    record SystemBox(int first, int end, boolean pageBreak, double top, double bottom,
                     int firstInk, int endInk, int firstAnchor, int endAnchor) {
        double height() { return bottom - top; }
    }

    static List<Page> fit(Scene scene, List<SystemBox> systems, Paper paper) {
        double height = paper.height();
        double capacity = height - paper.top() - paper.bottom();
        int n = systems.size();
        int[] next = new int[n];
        double[] best = new double[n + 1];
        for (int i = n - 1; i >= 0; i--) {
            best[i] = Double.POSITIVE_INFINITY;
            double used = 0;
            for (int j = i; j < n; j++) {
                var box = systems.get(j);
                if (j > i && box.pageBreak) break;
                used += box.height() + (j == i ? 0 : GAP);
                if (used > capacity) break;
                // Penalize large gaps and isolated final systems. A short last page
                // is preferable to stretching the preceding pages excessively.
                double spare = (capacity - used) / capacity;
                double penalty = spare * spare * (j == n - 1 ? .65 : 1);
                if (i == j && i > 0 && !box.pageBreak) penalty += .25;
                double cost = 1 + penalty + best[j + 1];
                if (cost <= best[i]) {
                    best[i] = cost;
                    next[i] = j + 1;
                }
            }
            if (next[i] == 0)
                throw new IllegalArgumentException("System at measure " + (systems.get(i).first + 1)
                        + " needs page height of at least " + Math.ceil(systems.get(i).height() + paper.top() + paper.bottom()));
        }
        List<Page> pages = new ArrayList<>();
        for (int i = 0; i < n; i = next[i]) {
            var rows = systems.subList(i, next[i]);
            double music = rows.stream().mapToDouble(SystemBox::height).sum();
            double gap = rows.size() == 1 ? 0 : Math.min(14, (capacity - music) / (rows.size() - 1));
            double y = paper.top();
            var ink = new ArrayList<Scene.Ink>();
            var anchors = new ArrayList<Scene.Anchor>();
            for (var row : rows) {
                int op = ink.size(), note = anchors.size();
                ink.addAll(scene.ink().subList(row.firstInk, row.endInk));
                anchors.addAll(scene.anchors().subList(row.firstAnchor, row.endAnchor));
                StaffShift.move(ink.subList(op, ink.size()), anchors.subList(note, anchors.size()), y - row.top);
                y += row.height() + gap;
            }
            pages.add(new Page(rows.get(0).first, rows.get(rows.size() - 1).end,
                    new Scene(scene.width(), height, ink, anchors)));
        }
        return List.copyOf(pages);
    }
}
