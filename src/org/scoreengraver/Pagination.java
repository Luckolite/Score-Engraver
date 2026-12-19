package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;

/** Page breaks operate on complete systems after all vertical collisions have been resolved. */
public final class Pagination {
    private static final double PREFERRED_GAP = 4;

    private Pagination() {}

    /** Zero-based measure interval [first, end). Coordinates belong to this page. */
    public record Page(int first, int end, Scene scene) {}

    record SystemBox(int first, int end, boolean pageBreak, double top, double bottom, double minimumGap,
                     int firstInk, int endInk, int firstAnchor, int endAnchor) {
        double height() { return bottom - top; }
    }

    static List<Page> fit(Scene scene, List<SystemBox> systems, Paper paper, Numbering numbering) {
        double height = paper.height();
        double capacity = height - paper.top() - paper.bottom();
        int n = systems.size();
        int[] next = new int[n];
        double[] best = new double[n + 1];
        for (int i = n - 1; i >= 0; i--) {
            best[i] = Double.POSITIVE_INFINITY;
            double used = 0, minimum = 0;
            for (int j = i; j < n; j++) {
                var box = systems.get(j);
                if (j > i && box.pageBreak) break;
                used += box.height();
                int gaps = j - i;
                if (gaps > 0) minimum += box.minimumGap;
                if (used + minimum > capacity) break;
                double available = capacity - used - gaps * PREFERRED_GAP;
                // Penalize large gaps and isolated final systems. A short last page
                // is preferable to stretching the preceding pages excessively.
                double spare = Math.max(0, available) / capacity;
                double penalty = spare * spare * (j == n - 1 ? .65 : 1);
                // Keep existing turns when the inter-system whitespace can absorb a small deficit.
                if (available < 0) {
                    double compression = -available / (gaps * PREFERRED_GAP - minimum);
                    penalty += compression * compression * .55;
                }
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
            double minimum = rows.stream().skip(1).mapToDouble(SystemBox::minimumGap).sum();
            double ideal = PREFERRED_GAP * (rows.size() - 1);
            double spare = capacity - music;
            double factor = ideal > minimum ? Math.min(1, (spare - minimum) / (ideal - minimum)) : 1;
            double extra = rows.size() == 1 ? 0 : Math.min(10, Math.max(0, spare - ideal) / (rows.size() - 1));
            double y = paper.top();
            var ink = new ArrayList<Scene.Ink>();
            var anchors = new ArrayList<Scene.Anchor>();
            for (var row : rows) {
                if (row != rows.get(0))
                    y += row.minimumGap + factor * (PREFERRED_GAP - row.minimumGap) + extra;
                int op = ink.size(), note = anchors.size();
                ink.addAll(scene.ink().subList(row.firstInk, row.endInk));
                anchors.addAll(scene.anchors().subList(row.firstAnchor, row.endAnchor));
                StaffShift.move(ink.subList(op, ink.size()), anchors.subList(note, anchors.size()), y - row.top);
                y += row.height();
            }
            numbering.page(ink, paper, pages.size() + 1);
            pages.add(new Page(rows.get(0).first, rows.get(rows.size() - 1).end,
                    new Scene(scene.width(), height, ink, anchors)));
        }
        return List.copyOf(pages);
    }
}
