package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Pagination.*;

/** A single print scale shared by every page, with physical sheet and margins preserved. */
public record StaffFit(Paper paper, List<Page> pages) {
    public StaffFit {
        pages = List.copyOf(pages);
    }

    static final class NoRoom extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        NoRoom(String message) { super(message); }
    }

    /** Keep the largest tested size that minimizes extra page turns.
     * Scores without authored page breaks keep their scale if they already print. */
    public static StaffFit fit(Score score, Paper paper, double minimumMm, Fill fill, Turns turns) {
        return choose(score, paper, minimumMm, fill, turns).print();
    }

    record Choice(Layout.Prepared prepared, StaffFit print) {}

    static Choice choose(Score score, Paper paper, double minimumMm, Fill fill, Turns turns) {
        if (!(minimumMm > 0) || !Double.isFinite(minimumMm))
            throw new IllegalArgumentException("Minimum staff height must be positive and finite");
        double initial = paper.spaceMm() * 4;
        double floor = Math.min(minimumMm, initial);
        var windows = turns == Turns.RESTS ? TurnWindows.measure(score) : TurnWindows.NONE;
        Choice best = null;
        // Break choices need not be monotone under reflow. Walk descending
        // tenths of a millimetre and bound work for unusually large formats.
        double step = Math.max(.1, Math.ceil((initial - floor) * 10 / 32) / 10);
        double mm = initial;
        for (int attempt = 0;; attempt++) {
            Paper candidate = paper.withStaffHeightMm(mm);
            try {
                var layout = Layout.prepare(score, candidate, fill, windows);
                var pages = layout.pages(fill, windows);
                if (best == null || pages.size() < best.print.pages.size())
                    best = new Choice(layout, new StaffFit(candidate, pages));
                long turnsWritten = layout.boxes().stream().skip(1).filter(SystemBox::pageBreak)
                        .filter(box -> candidate.localPages().isEmpty() || score.staves().stream()
                                .anyMatch(staff -> box.first() < staff.size() && staff.get(box.first()).before() == Score.Break.PAGE)).count();
                if (turnsWritten == 0 || pages.size() == turnsWritten + 1) return best;
            } catch (NoRoom ex) {
                if (mm == floor && best == null) throw ex;
            }
            if (mm == floor) return best;
            double next = Math.floor((mm - 1e-8) / step) * step;
            mm = attempt >= 32 ? floor : Math.max(floor, Math.round(next * 10) / 10.0);
        }
    }
}
