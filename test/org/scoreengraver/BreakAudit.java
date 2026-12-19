package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;

/** Compare printed boundaries to explicit source instructions without recording titles or paths. */
public final class BreakAudit {
    private static final class Counts {
        int scores, matched, required, inserted, missed;

        void compare(BitSet written, BitSet actual) {
            if (written.isEmpty()) return;
            scores++;
            if (written.equals(actual)) matched++;
            required += written.cardinality();
            var common = (BitSet) written.clone();
            common.and(actual);
            inserted += actual.cardinality() - common.cardinality();
            missed += written.cardinality() - common.cardinality();
        }

        void report(String name) {
            System.out.printf("%s %d/%d scores match, %d required, %d missed, %d additional%n",
                    name, matched, scores, required, missed, inserted);
        }
    }

    private static Score.Bar release(Score.Bar bar) {
        if (!bar.before().forced()) return bar;
        return new Score.Bar(bar.signatures(), Score.Break.AUTO, bar.tabLines(), bar.events(), bar.directions(),
                bar.tuplets(), bar.lines(), bar.stretch(), bar.courtesy());
    }

    private static void reflow(Path paths) throws Exception {
        int scores = 0, systems = 0, pages = 0, splits = 0, anchors = 0;
        for (String path : Files.readAllLines(paths)) {
            if (path.isBlank()) continue;
            var s = ScoreFiles.read(Path.of(path));
            var staves = s.staves().stream().map(st -> st.stream().map(BreakAudit::release).toList()).toList();
            var score = new Score(staves, s.groups(), s.joinedBarlines(), s.paper(), s.form(), s.credits(),
                    s.numbering(), s.names(), s.visibility(), s.spacingRatio(), s.lastSystemFillLimit(), s.systemLayout());
            var prepared = Layout.prepare(score, score.paper());
            var crossings = Curves.crossings(staves.stream().map(Curves::new).toList(), staves.get(0).size());
            for (var row : prepared.boxes()) splits += crossings[row.first()];
            systems += prepared.boxes().size();
            for (var page : prepared.pages()) {
                pages++;
                anchors += page.scene().anchors().size();
            }
            scores++;
        }
        System.out.printf("%d scores, %d systems, %d pages, %d curve crossings, %d anchors%n",
                scores, systems, pages, splits, anchors);
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[1].equals("--reflow")) {
            reflow(Path.of(args[0]));
            return;
        }
        var lines = new Counts();
        var pages = new Counts();
        int keeps = 0, split = 0;
        for (String path : Files.readAllLines(Path.of(args[0]))) {
            if (path.isBlank()) continue;
            Score score = ScoreFiles.read(Path.of(path));
            var systems = new BitSet();
            var turns = new BitSet();
            var joined = new BitSet();
            for (var staff : score.staves()) {
                for (int i = 1; i < staff.size(); i++) {
                    var before = staff.get(i).before();
                    if (before.forced()) systems.set(i);
                    if (before == Score.Break.KEEP) joined.set(i);
                    if (before == Score.Break.PAGE) turns.set(i);
                }
            }
            var prepared = Layout.prepare(score, score.paper());
            var printed = new BitSet();
            var starts = new BitSet();
            for (var row : prepared.boxes()) if (row.first() > 0) printed.set(row.first());
            for (var page : prepared.pages()) if (page.first() > 0) starts.set(page.first());
            joined.andNot(systems);
            keeps += joined.cardinality();
            joined.and(printed);
            split += joined.cardinality();
            lines.compare(systems, printed);
            pages.compare(turns, starts);
        }
        lines.report("Systems");
        pages.report("Pages");
        System.out.printf("Kept together %d/%d boundaries%n", keeps - split, keeps);
        if (lines.missed + pages.missed != 0) throw new AssertionError("Missing written breaks");
    }
}
