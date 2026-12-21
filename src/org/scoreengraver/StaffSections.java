package org.scoreengraver;

import java.util.BitSet;

/** The printed portions of each staff within one system. */
final class StaffSections {
    private final Score score;
    private final int first, end;
    private final BitSet visible, required;

    StaffSections(Score score, int first, int end, BitSet visible, BitSet required) {
        this.score = score;
        this.first = first;
        this.end = end;
        this.visible = visible;
        this.required = required;
    }

    boolean prints(int staff, int bar) {
        if (!visible.get(staff) || bar < first || bar >= end) return false;
        return required.get(staff) || !authored(score)
                || score.systemLayout().display(staff, bar, bar + 1) == SystemLayout.StaffDisplay.SHOW;
    }

    boolean boundary(int staff, int bar) { return prints(staff, bar - 1) || prints(staff, bar); }

    int topAt(int bar) {
        for (int staff = visible.nextSetBit(0); staff >= 0; staff = visible.nextSetBit(staff + 1))
            if (prints(staff, bar)) return staff;
        return -1;
    }

    BitSet opening() {
        var result = new BitSet();
        for (int staff = visible.nextSetBit(0); staff >= 0; staff = visible.nextSetBit(staff + 1))
            if (prints(staff, first)) result.set(staff);
        return result;
    }

    int runEnd(int staff, int start) {
        boolean printed = prints(staff, start);
        int at = start + 1;
        while (at < end && prints(staff, at) == printed) at++;
        return at;
    }

    static boolean authored(Score score) {
        return !score.systemLayout().staffDisplay().isEmpty()
                && (score.visibility() == StaffVisibility.AUTHORED || score.visibility() == StaffVisibility.FIT
                || score.visibility() == StaffVisibility.NATIVE);
    }

    static boolean reentry(Score score, int staff, int bar) {
        return bar > 0 && authored(score) && !score.systemLayout().nativeVisibility().rule(staff).cutaway()
                && score.systemLayout().display(staff, bar - 1, bar) != SystemLayout.StaffDisplay.SHOW
                && score.systemLayout().display(staff, bar, bar + 1) == SystemLayout.StaffDisplay.SHOW;
    }
}
