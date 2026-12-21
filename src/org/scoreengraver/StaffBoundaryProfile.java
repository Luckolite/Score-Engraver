package org.scoreengraver;

import static org.scoreengraver.Score.Time;

/** Staff geometry on one side of a written rule or profile transition, in page staff spaces. */
final class StaffBoundaryProfile {
    record Edge(double top, double bottom, double unit, double repeatOffset, double singleRuleOverhang,
                int lines, double topHalfStroke, double bottomHalfStroke) {
        double repeatCenter(double origin) { return origin + (top + bottom) / 2; }
        double barlineTop() { return barlineTop(false); }
        double barlineBottom() { return barlineBottom(false); }
        double barlineTop(boolean ordinaryReduced) {
            return top - (lines == 1 ? singleRuleOverhang : ordinaryReduced && lines != 5 ? topHalfStroke : 0);
        }
        double barlineBottom(boolean ordinaryReduced) {
            return bottom + (lines == 1 ? singleRuleOverhang : ordinaryReduced && lines != 5 ? bottomHalfStroke : 0);
        }
    }

    private StaffBoundaryProfile() {}

    static Edge at(Score score, int staff, int measure, Time time) {
        var bar = score.staves().get(staff).get(measure);
        double size = score.systemLayout().staffSize(staff, measure, time);
        return edge(bar, time, size, score.systemLayout().rulesAt(staff, measure), score.systemLayout().lines().staff());
    }

    static Edge before(Score score, int staff, int measure, Time time) {
        var bar = score.staves().get(staff).get(measure);
        double size = score.systemLayout().staffSizeBeforeEnd(staff, measure, time);
        Time prior = bar.priorTime(time);
        return edge(bar, prior, size, score.systemLayout().rulesAt(staff, measure), score.systemLayout().lines().staff());
    }

    private static Edge edge(Score.Bar bar, Time time, double size, StaffRules fallback, double ruleWidth) {
        int lines = bar.linesAt(time);
        double distance = bar.ruleSpacing() * size;
        double offset = lines % 2 == 0 ? distance : distance / 2;
        double top = bar.ruleInsetAt(time) * size;
        // A one-line staff needs a visible barline extending above and below its only rule.
        var rules = bar.lineRulesAt(time, fallback);
        double topHalf = rules.width(lines, ruleWidth) * size / 2;
        double bottomHalf = rules.width(1, ruleWidth) * size / 2;
        double overhang = lines == 1 ? 2 * size + topHalf : 0;
        return new Edge(top, top + (lines - 1) * distance, size, offset, overhang, lines, topHalf, bottomHalf);
    }
}
