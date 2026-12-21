package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.TestScores.check;

/** The freely flowing end of a native ensemble preserves its actual skyline and page borders. */
final class FinalEnsembleTurnTest {
    static void run() {
        var spacing = new Paper.VerticalSpacing(7, 7, 8.5, 32, 6, 2.5,
                new Paper.StaffSpacing(6.5, 6.5, 3.5, .5, 20), true, 2.9, Paper.GroupSpread.DEFAULT);
        var paper = new Paper(100, 140, 10, 10, 10, 10, 1.75, null, spacing);
        var profile = new EnsembleSpacing.Profile(3, false, 1,
                List.of(new EnsembleSpacing.Gap(1, false, 6), new EnsembleSpacing.Gap(1, false, 6)), null);
        var rows = new ArrayList<Pagination.SystemBox>();
        for (int i = 0; i < 6; i++) rows.add(row(i, i == 1, profile));
        var free = Pagination.sourceTurns(rows, paper, PageNumbers.NONE, SystemLayout.EMPTY);
        check(free.stream().map(Pagination.SourceTurn::end).toList().equals(List.of(1, 4, 6)),
                "final native ensemble overflow protects measured staff and page borders");
        rows.add(row(6, true, profile));
        var written = Pagination.sourceTurns(rows, paper, PageNumbers.NONE, SystemLayout.EMPTY);
        check(written.stream().map(Pagination.SourceTurn::end).toList().equals(List.of(1, 5, 6, 7)),
                "written ending preserves earlier page section while splitting impossible overflow");
    }

    private static Pagination.SystemBox row(int i, boolean page, EnsembleSpacing.Profile profile) {
        return new Pagination.SystemBox(i, i + 1, page, 0, 28, 1, 0, 0, 0, 0, 3, 2, 2, 2,
                false, 3, null, StaffSpacers.Edge.NONE, null, null, 1, profile);
    }

    public static void main(String[] args) { run(); }
}
