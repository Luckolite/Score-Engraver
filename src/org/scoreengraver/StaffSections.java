package org.scoreengraver;

import java.util.BitSet;
import java.util.List;
import java.util.function.IntFunction;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.SystemLayout.StaffDisplay;

/** The printed portions of each staff within one system. */
final class StaffSections {
    private final Score score;
    private final int first, end;
    private final BitSet visible, required;
    private final IntFunction<Time> duration;

    StaffSections(Score score, int first, int end, BitSet visible, BitSet required) {
        this(score, first, end, visible, required, bar -> TimedStaffDisplay.measureDuration(score, bar));
    }

    StaffSections(Score score, int first, int end, BitSet visible, BitSet required, IntFunction<Time> duration) {
        this.score = score;
        this.first = first;
        this.end = end;
        this.visible = visible;
        this.required = required;
        this.duration = duration;
    }

    StaffDisplay coverage(int staff) {
        return score.systemLayout().display(staff, first, end, duration);
    }

    boolean hasTimed() {
        return authored(score) && !score.systemLayout().timedStaffDisplay().isEmpty();
    }

    boolean timed(int staff) { return timed(score, staff); }

    static boolean timed(Score score, int staff) {
        return authored(score) && score.systemLayout().timedStaffDisplay().hasStaff(staff);
    }

    static boolean hasTimedGap(Score score, int first, int end) {
        if (!authored(score)) return false;
        var layout = score.systemLayout();
        for (int staff = 0; staff < score.staves().size(); staff++) {
            if (!timed(score, staff)) continue;
            for (int bar = first; bar < end; bar++)
                for (var run : layout.displayRuns(staff, bar, score.measureDuration(bar)))
                    if (run.display() != StaffDisplay.SHOW) return true;
        }
        return false;
    }

    static boolean sourceAttack(Score score, int staff, int bar, Time time) {
        if (!timed(score, staff)) return true;
        Time endTime = TimedStaffDisplay.measureDuration(score, bar);
        var layout = score.systemLayout();
        return (time.compareTo(endTime) >= 0 ? layout.displayBeforeEnd(staff, bar, endTime)
                : layout.displayAt(staff, bar, time)) == StaffDisplay.SHOW;
    }

    boolean prints(int staff, int bar) {
        if (!visible.get(staff) || bar < first || bar >= end) return false;
        if (timed(staff))
            return score.systemLayout().display(staff, bar, bar + 1, duration) == StaffDisplay.SHOW;
        return required.get(staff) || !authored(score)
                || score.systemLayout().display(staff, bar, bar + 1) == StaffDisplay.SHOW;
    }

    boolean prints(int staff, int bar, Time time) {
        if (!visible.get(staff) || bar < first || bar >= end) return false;
        return timed(staff) ? score.systemLayout().displayAt(staff, bar, time) == StaffDisplay.SHOW
                : prints(staff, bar);
    }

    /** A final attack or direction at the measure edge remains on the outgoing staff. */
    boolean printsAtEvent(int staff, int bar, Time time) {
        if (!visible.get(staff) || bar < first || bar >= end) return false;
        if (timed(staff) && time.compareTo(duration.apply(bar)) >= 0)
            return printsBeforeEnd(staff, bar);
        return prints(staff, bar, time);
    }

    boolean printsBeforeEnd(int staff, int bar) {
        if (!visible.get(staff) || bar < first || bar >= end) return false;
        return timed(staff) ? score.systemLayout().displayBeforeEnd(staff, bar, duration.apply(bar)) == StaffDisplay.SHOW
                : prints(staff, bar);
    }

    List<TimedStaffDisplay.Run> runs(int staff, int bar) {
        if (bar < first || bar >= end) return List.of();
        Time endTime = duration.apply(bar);
        if (endTime.compareTo(Time.ZERO) <= 0) return List.of();
        if (!visible.get(staff))
            return List.of(new TimedStaffDisplay.Run(Time.ZERO, endTime, StaffDisplay.HIDE));
        if (timed(staff)) return score.systemLayout().displayRuns(staff, bar, endTime);
        return List.of(new TimedStaffDisplay.Run(Time.ZERO, endTime,
                prints(staff, bar) ? StaffDisplay.SHOW : StaffDisplay.HIDE));
    }

    boolean partiallyPrinted(int staff, int start, int stop) {
        if (!timed(staff)) return false;
        for (int bar = start; bar < stop; bar++)
            if (prints(staff, bar) && runs(staff, bar).size() > 1) return true;
        return false;
    }

    static int printedRun(List<TimedStaffDisplay.Run> runs, Time onset) {
        if (runs.isEmpty()) return 0;
        for (int i = 0; i < runs.size(); i++) {
            var run = runs.get(i);
            if (onset.compareTo(run.from()) >= 0 && (onset.compareTo(run.to()) < 0
                    || i == runs.size() - 1 && onset.equals(run.to())))
                return run.display() == StaffDisplay.SHOW ? i : -1;
        }
        return -1;
    }

    boolean boundary(int staff, int bar) {
        return printsBeforeEnd(staff, bar - 1) || prints(staff, bar, Time.ZERO);
    }

    int topAt(int bar) {
        for (int staff = visible.nextSetBit(0); staff >= 0; staff = visible.nextSetBit(staff + 1))
            if (prints(staff, bar)) return staff;
        return -1;
    }

    int topAt(int bar, Time time) {
        for (int staff = visible.nextSetBit(0); staff >= 0; staff = visible.nextSetBit(staff + 1))
            if (prints(staff, bar, time)) return staff;
        return -1;
    }

    int topAtEvent(int bar, Time time) { return atOrAfterEvent(0, bar, time); }

    int atOrAfterEvent(int start, int bar, Time time) {
        for (int staff = visible.nextSetBit(start); staff >= 0; staff = visible.nextSetBit(staff + 1))
            if (printsAtEvent(staff, bar, time)) return staff;
        return -1;
    }

    BitSet opening() {
        var result = new BitSet();
        for (int staff = visible.nextSetBit(0); staff >= 0; staff = visible.nextSetBit(staff + 1))
            if (prints(staff, first, Time.ZERO)) result.set(staff);
        return result;
    }

    int runEnd(int staff, int start) {
        boolean printed = prints(staff, start);
        int at = start + 1;
        while (at < end && prints(staff, at) == printed) at++;
        return at;
    }

    static boolean authored(Score score) {
        return (!score.systemLayout().staffDisplay().isEmpty() || !score.systemLayout().timedStaffDisplay().isEmpty())
                && (score.visibility() == StaffVisibility.AUTHORED || score.visibility() == StaffVisibility.FIT
                || score.visibility() == StaffVisibility.NATIVE);
    }

    static boolean reentry(Score score, int staff, int bar) {
        if (bar <= 0 || !authored(score) || score.systemLayout().nativeVisibility().rule(staff).cutaway()) return false;
        var layout = score.systemLayout();
        if (layout.timedStaffDisplay().hasStaff(staff))
            return layout.displayBeforeEnd(staff, bar - 1, TimedStaffDisplay.measureDuration(score, bar - 1)) != StaffDisplay.SHOW
                    && layout.displayAt(staff, bar, Time.ZERO) == StaffDisplay.SHOW;
        return layout.display(staff, bar - 1, bar) != StaffDisplay.SHOW
                && layout.display(staff, bar, bar + 1) == StaffDisplay.SHOW;
    }
}
