package org.scoreengraver;

import java.util.List;

/** Placement metadata over an unchanged range of a chord label. */
public record DegreeStack(int start, int end, List<String> degrees, Frame frame) {
    public enum Frame { NONE, ROUND, SQUARE }

    public DegreeStack {
        degrees = List.copyOf(degrees);
        if (frame == null || start < 0 || end <= start || degrees.size() < 2)
            throw new IllegalArgumentException("Invalid degree stack");
    }

    static List<DegreeStack> checked(String text, List<DegreeStack> stacks) {
        stacks = List.copyOf(stacks);
        int previous = 0;
        for (DegreeStack stack : stacks) {
            if (stack.start < previous || stack.end > text.length())
                throw new IllegalArgumentException("Degree ranges must be ordered and within the chord");
            previous = stack.end;
        }
        return stacks;
    }

    static double padding(List<DegreeStack> stacks) {
        double extra = 0;
        for (var stack : stacks) extra = Math.max(extra, .62 * stack.degrees.size() - .9);
        return extra;
    }
}
