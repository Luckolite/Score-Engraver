package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Score.Bar;
import static org.scoreengraver.Score.Break;

/** Which authored layout boundaries may move when fitting new paper. */
public enum Reflow {
    SOURCE, PAGES, ALL;

    /** Keep written rhythms, staff changes and the original score intact.
     * Resetting manual measure stretch is independent of moving breaks. */
    public Score apply(Score score, boolean resetStretch) {
        if (this == SOURCE && !resetStretch) return score;
        var staves = new ArrayList<List<Bar>>(score.staves().size());
        for (var staff : score.staves()) {
            var copy = new ArrayList<Bar>(staff.size());
            for (var bar : staff) {
                Break before = bar.before();
                if (this != SOURCE && before.forced()) {
                    // A frame between systems needs its own vertical space.
                    boolean frame = !score.systemLayout().framesAt(copy.size()).isEmpty();
                    before = this == PAGES || frame || score.systemLayout().sections().at(copy.size()) ? Break.SYSTEM : Break.AUTO;
                }
                double stretch = resetStretch ? 1 : bar.stretch();
                copy.add(before == bar.before() && stretch == bar.stretch() ? bar
                        : new Bar(bar.signatures(), before, bar.tabLines(), bar.events(), bar.directions(),
                                bar.tuplets(), bar.lines(), stretch, bar.courtesy(), bar.repeat(), bar.tabStyle(), bar.pitchedSpacing(), bar.lineProfiles()));
            }
            staves.add(copy);
        }
        return new Score(staves, score.groups(), score.joinedBarlines(),
                this == SOURCE ? score.paper() : score.paper().withoutLocalPages(), score.form(), score.credits(),
                score.numbering(), score.names(), score.visibility(), score.spacingRatio(), score.lastSystemFillLimit(),
                score.systemLayout(), score.mensurstriche(), score.horizontalStyle(), score.forwardExtents());
    }
}
