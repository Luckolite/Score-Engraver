package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import static org.scoreengraver.HorizontalLayout.*;

/** Restore the duration spring where a safe justified width makes its natural collision floor unnecessary. */
final class JustifiedDurationSpacing {
    private JustifiedDurationSpacing() {}

    static double restore(List<Grid> grids, int first, int end, double available, double rhythmic,
                          double originalScale) {
        if (grids.subList(first, end).stream().noneMatch(grid -> !grid.durationSprings().isEmpty()))
            return originalScale;
        var replacement = new ArrayList<Grid>(end - first);
        double correction = 0, minimumScale = originalScale;
        for (int i = first; i < end; i++) {
            Grid grid = grids.get(i);
            if (!grid.changes().isEmpty() || grid.words() != null || !grid.pauseInsets().isEmpty()) return originalScale;
            if (grid.durationSprings().isEmpty()) {
                replacement.add(grid);
                continue;
            }
            var offsets = new TreeMap<Column, Space>();
            Space previous = null;
            double removed = 0;
            for (var entry : grid.spacingOffsets().entrySet()) {
                Column column = entry.getKey(); Space space = entry.getValue();
                Double desired = grid.durationSprings().get(column);
                if (desired != null && previous != null) {
                    double width = space.rhythmic() - previous.rhythmic();
                    double reserve = space.reserve() - previous.reserve();
                    removed += width - desired;
                    minimumScale = Math.max(minimumScale, reserve / desired);
                }
                offsets.put(column, space.withRhythmic(space.rhythmic() - removed));
                previous = space;
            }
            correction += removed;
            var width = grid.width();
            replacement.add(removed == 0 ? grid : new Grid(offsets, grid.chords(), grid.changes(), grid.pauseInsets(), grid.prefix(),
                    width.withRhythmic(width.rhythmic() - removed),
                    grid.duration(), grid.before(), grid.words(), grid.minimumScale(), grid.spacingCredit(), grid.hiddenAttacks()));
        }
        if (correction == 0 || rhythmic <= correction) return originalScale;
        double scale = available / (rhythmic - correction);
        if (scale + 1e-9 < minimumScale) return originalScale;
        for (int i = first; i < end; i++) grids.set(i, replacement.get(i - first));
        return scale;
    }
}
