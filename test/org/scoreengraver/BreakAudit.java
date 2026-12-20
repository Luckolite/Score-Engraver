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

    private static final class Turns {
        int free, sourceRests, selectedRests, changedCounts;

        void compare(Score score, Layout.Prepared prepared, java.util.List<Pagination.Page> original) {
            var windows = TurnWindows.measure(score);
            var selected = prepared.pages(Pagination.Fill.SOURCE, windows);
            if (selected.size() != original.size()) changedCounts++;
            var required = new BitSet();
            for (var box : prepared.boxes()) if (box.pageBreak()) required.set(box.first());
            free += original.size() - 1 - required.get(1, score.staves().get(0).size()).cardinality();
            int anchors = 0;
            for (var page : original) {
                anchors += page.scene().anchors().size();
                if (page.first() > 0 && !required.get(page.first()) && windows.quarters(page.first()) >= 1)
                    sourceRests++;
            }
            for (var page : selected) {
                anchors -= page.scene().anchors().size();
                if (page.first() > 0 && !required.get(page.first()) && windows.quarters(page.first()) >= 1)
                    selectedRests++;
                required.clear(page.first());
            }
            if (!required.isEmpty() || anchors != 0) throw new AssertionError("Turn lost a break or anchor");
        }

        void report() {
            System.out.printf("%d automatic turns, quarter rests %d to %d, %d scores changed page count%n",
                    free, sourceRests, selectedRests, changedCounts);
        }
    }

    private static void reflow(Path paths) throws Exception {
        var comparison = new Turns();
        int scores = 0, systems = 0, pages = 0, splits = 0, anchors = 0;
        for (String path : Files.readAllLines(paths)) {
            if (path.isBlank()) continue;
            var s = ScoreFiles.read(Path.of(path));
            var score = Reflow.ALL.apply(s, false);
            for (int i = 0; i < s.staves().size(); i++) {
                var staff = s.staves().get(i);
                var adjusted = score.staves().get(i);
                for (int bar = 0; bar < staff.size(); bar++) {
                    var a = staff.get(bar);
                    var b = adjusted.get(bar);
                    if (!a.events().equals(b.events()) || !a.directions().equals(b.directions())
                            || !a.tuplets().equals(b.tuplets()) || !a.signatures().equals(b.signatures()))
                        throw new AssertionError("Reflow changed music at bar " + bar);
                }
            }
            var prepared = Layout.prepare(score, score.paper());
            var crossings = new CrossSlurs(score).crossings(score.staves().get(0).size());
            for (var row : prepared.boxes()) splits += crossings[row.first()];
            systems += prepared.boxes().size();
            var original = prepared.pages();
            comparison.compare(score, prepared, original);
            for (var page : original) {
                pages++;
                anchors += page.scene().anchors().size();
            }
            scores++;
        }
        System.out.printf("%d scores, %d systems, %d pages, %d curve crossings, %d anchors%n",
                scores, systems, pages, splits, anchors);
        comparison.report();
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[1].equals("--reflow")) {
            reflow(Path.of(args[0]));
            return;
        }
        var comparison = new Turns();
        var lines = new Counts();
        var pages = new Counts();
        if (args.length < 1) throw new IllegalArgumentException("Missing paths file");
        String staves = "--staves=source";
        Double minimum = null;
        for (int i = 1; i < args.length; i++) {
            if (args[i].startsWith("--fit-staff-mm=")) minimum = Double.parseDouble(args[i].substring("--fit-staff-mm=".length()));
            else if (args[i].startsWith("--staves=")) staves = args[i];
            else throw new IllegalArgumentException("Unknown option " + args[i]);
        }
        int keeps = 0, split = 0;
        for (String path : Files.readAllLines(Path.of(args[0]))) {
            if (path.isBlank()) continue;
            Score score = Main.applyStaves(ScoreFiles.read(Path.of(path)), staves);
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
            var fit = minimum == null ? null : StaffFit.choose(score, score.paper(), minimum,
                    Pagination.Fill.SOURCE, Pagination.Turns.SOURCE);
            var prepared = fit == null ? Layout.prepare(score, score.paper()) : fit.prepared();
            var printed = new BitSet();
            var starts = new BitSet();
            for (var row : prepared.boxes()) if (row.first() > 0) printed.set(row.first());
            var original = fit == null ? prepared.pages() : fit.print().pages();
            comparison.compare(score, prepared, original);
            for (var page : original) if (page.first() > 0) starts.set(page.first());
            joined.andNot(systems);
            keeps += joined.cardinality();
            joined.and(printed);
            split += joined.cardinality();
            lines.compare(systems, printed);
            pages.compare(turns, starts);
        }
        comparison.report();
        lines.report("Systems");
        pages.report("Pages");
        System.out.printf("Kept together %d/%d boundaries%n", keeps - split, keeps);
        if (lines.missed + pages.missed != 0) throw new AssertionError("Missing written breaks");
    }
}
