package org.scoreengraver;

import java.util.BitSet;
import java.util.List;
import java.util.function.IntFunction;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Score-level policy for hiding completely silent staves within a system. */
public enum StaffVisibility {
    AUTHORED, ALL, HIDE_EMPTY, KEEP_FIRST_SYSTEM, FIT, NATIVE;

    static StaffVisibility nativeStyle(Element styles) {
        for (Element style : children(styles, "Style")) {
            if (number(style, "hideEmptyStaves", 0) != 0)
                return number(style, "dontHideStavesInFirstSystem", 1) == 0 ? HIDE_EMPTY : KEEP_FIRST_SYSTEM;
        }
        return ALL;
    }

    BitSet select(Score score, int first, int end, List<Curves> curves,
                  List<Expressions> marks, List<LyricLayout> lyrics) {
        return select(score, first, end, curves, marks, lyrics, bar -> TimedStaffDisplay.measureDuration(score, bar));
    }

    BitSet select(Score score, int first, int end, List<Curves> curves,
                  List<Expressions> marks, List<LyricLayout> lyrics, IntFunction<Score.Time> duration) {
        int count = score.staves().size();
        BitSet visible = new BitSet(count);
        visible.set(0, count);
        if (this == NATIVE) {
            BitSet active = new BitSet(count);
            for (int staff = 0; staff < count; staff++)
                if (!silentStaff(score, first, end, curves, marks, lyrics, staff)) active.set(staff);
            return score.systemLayout().nativeVisibility().select(score, first, active);
        }
        if (this == AUTHORED || this == FIT) {
            for (int staff = 0; staff < count; staff++)
                if (score.systemLayout().display(staff, first, end, duration) != SystemLayout.StaffDisplay.SHOW)
                    visible.clear(staff);
            return visible;
        }
        if (count > 1 && this != ALL && (first != 0 || this != KEEP_FIRST_SYSTEM))
            collapse(score, first, end, curves, marks, lyrics, visible);
        return visible;
    }

    void collapse(Score score, int first, int end, List<Curves> curves, List<Expressions> marks,
                  List<LyricLayout> lyrics, BitSet visible) {
        int count = score.staves().size();
        int fallback = visible.nextSetBit(0);
        for (int staff = 0; staff < count; staff++) {
            if (!visible.get(staff)) continue;
            // Automatic fitting protects grand staves and explicit display changes.
            if (this == FIT && (score.systemLayout().staffDisplay().containsKey(staff)
                    || score.systemLayout().timedStaffDisplay().hasStaff(staff)
                    || staff > 0 && score.braced(staff - 1, staff)
                    || staff + 1 < count && score.braced(staff, staff + 1))) continue;
            if (silentStaff(score, first, end, curves, marks, lyrics, staff)) visible.clear(staff);
        }
        if (visible.isEmpty() && fallback >= 0) visible.set(fallback);
    }

    private static boolean silentStaff(Score score, int first, int end, List<Curves> curves,
                                       List<Expressions> marks, List<LyricLayout> lyrics, int staff) {
        if (curves.get(staff).continues() || marks.get(staff).continues(staff) || lyrics.get(staff).continues()) return false;
        if (score.form().endings().stream().anyMatch(span -> span.first() < end && span.end() > first
                && span.route().local().contains(staff))) return false;
        return score.staves().get(staff).subList(first, end).stream().allMatch(StaffVisibility::silent);
    }

    private static boolean printsDirection(Score.Direction direction) {
        if (!SystemDirections.local(direction)) return false;
        if (direction.mark() == Score.Mark.OCTAVE_CONTINUE) {
            var update = direction.octaveSpan().continuation();
            return update != null && Boolean.TRUE.equals(update.printed());
        }
        return direction.octaveSpan() == null || direction.octaveSpan().printed();
    }

    static boolean silent(Score.Bar bar) {
        if (bar.repeat() != null || bar.directions().stream().anyMatch(StaffVisibility::printsDirection)
                || !bar.tuplets().isEmpty() || bar.signatures().size() > 1) return false;
        for (var note : bar.events()) {
            if (note.step() != null || !note.marks().isEmpty() || !note.style().lyrics().isEmpty()
                    || !note.style().endpoints().isEmpty()) return false;
        }
        return true;
    }
}
