package org.scoreengraver;

import java.util.BitSet;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Score-level policy for hiding completely silent staves within a system. */
public enum StaffVisibility {
    AUTHORED, ALL, HIDE_EMPTY, KEEP_FIRST_SYSTEM, FIT;

    static StaffVisibility nativeStyle(Element styles) {
        for (Element style : children(styles, "Style")) {
            if (number(style, "hideEmptyStaves", 0) != 0)
                return number(style, "dontHideStavesInFirstSystem", 1) == 0 ? HIDE_EMPTY : KEEP_FIRST_SYSTEM;
        }
        return ALL;
    }

    BitSet select(Score score, int first, int end, List<Curves> curves,
                  List<Expressions> marks, List<LyricLayout> lyrics) {
        int count = score.staves().size();
        BitSet visible = new BitSet(count);
        visible.set(0, count);
        if (this == AUTHORED || this == FIT) {
            for (int staff = 0; staff < count; staff++)
                if (score.systemLayout().display(staff, first, end) != SystemLayout.StaffDisplay.SHOW)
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
                    || staff > 0 && score.braced(staff - 1, staff)
                    || staff + 1 < count && score.braced(staff, staff + 1))) continue;
            if (curves.get(staff).continues() || marks.get(staff).continues() || lyrics.get(staff).continues())
                continue;
            var bars = score.staves().get(staff).subList(first, end);
            if (bars.stream().allMatch(StaffVisibility::silent)) visible.clear(staff);
        }
        if (visible.isEmpty() && fallback >= 0) visible.set(fallback);
    }

    private static boolean silent(Score.Bar bar) {
        if (bar.repeat() != null || !bar.directions().isEmpty() || !bar.tuplets().isEmpty() || bar.signatures().size() > 1) return false;
        for (var note : bar.events()) {
            if (note.step() != null || !note.marks().isEmpty() || !note.style().lyrics().isEmpty()
                    || !note.style().endpoints().isEmpty()) return false;
        }
        return true;
    }
}
