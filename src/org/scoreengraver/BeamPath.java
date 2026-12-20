package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Score.*;

/** Shared secondary beam connectivity, used for horizontal bearings and final geometry. */
final class BeamPath {
    private BeamPath() {}

    interface Attack {
        Event note();
        boolean division();
    }

    static int levels(Attack stem) {
        return Math.max(Integer.numberOfTrailingZeros(stem.note().value()) - 2, stem.note().beams().size());
    }

    private static boolean linked(Attack next, int level) {
        return levels(next) > level && switch (next.note().style().mode()) {
            case BREAK_SECONDARY -> level < 1;
            case BREAK_TERTIARY -> level < 2;
            default -> true;
        };
    }

    // At a subdivision boundary a shorter terminal note starts its own beamlets.
    // Keep the primary beam continuous across the subdivision.
    private static boolean terminalBreak(List<? extends Attack> group, int index, int level) {
        if (level < 1 || index < 2 || index + 1 != group.size()) return false;
        Attack last = group.get(index), previous = group.get(index - 1);
        if (levels(last) <= level + 1 || levels(previous) != level + 1
                || levels(group.get(index - 2)) <= level) return false;
        Time onset = last.note().onset();
        return onset.numerator() != 0 && (1L << level) % onset.denominator() == 0;
    }

    static String segment(List<? extends Attack> group, int index, int level) {
        Attack current = group.get(index);
        if (level > 0 && index + 1 < group.size() && group.get(index + 1).division()
                && index > 0 && levels(group.get(index - 1)) > level) return "end";
        if (terminalBreak(group, index, level)) return "backward hook";
        if (terminalBreak(group, index + 1, level)) return "end";
        if (current.note().beams().size() > level) return current.note().beams().get(level);
        if (index + 1 < group.size() && linked(group.get(index + 1), level)) return "continue";
        if (index > 0 && linked(current, level) && levels(group.get(index - 1)) > level) return "end";
        if (index == 0) return "forward hook";
        // At an exact subdivision start, point an isolated inner hook into its beat.
        if (index + 1 < group.size() && (1L << level) % current.note().onset().denominator() == 0)
            return "forward hook";
        return "backward hook";
    }

}
