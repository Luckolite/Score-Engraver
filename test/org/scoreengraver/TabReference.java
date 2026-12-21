package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.TreeSet;
import java.util.stream.Collectors;
import static org.scoreengraver.Scene.*;

/** Stream printed numeric frets by string row for flattened reference comparisons. */
public final class TabReference {
    private static void print(Scene scene) {
        var levels = new TreeSet<Double>();
        var frets = new ArrayList<TabNumber>();
        for (var ink : scene.ink()) {
            if (ink instanceof Line line && line.role() == LineRole.STAFF) levels.add(line.y());
            else if (ink instanceof TabNumber fret) frets.add(fret);
        }
        var positions = new ArrayList<>(levels);
        var rows = new ArrayList<ArrayList<TabNumber>>();
        for (int i = 0; i < positions.size(); i++) rows.add(new ArrayList<>());
        for (var fret : frets) {
            if (!fret.style().numbers() || fret.dead())
                throw new IllegalArgumentException("Expected numbered tablature");
            int nearest = -1;
            double distance = Double.POSITIVE_INFINITY;
            for (int i = 0; i < positions.size(); i++) {
                double delta = Math.abs(positions.get(i) - fret.y());
                if (delta < distance) {
                    distance = delta;
                    nearest = i;
                }
            }
            if (distance > .015) throw new IllegalArgumentException("Fret outside its string row");
            rows.get(nearest).add(fret);
        }
        System.out.println("PAGE " + rows.size());
        for (var row : rows) {
            row.sort(Comparator.comparingDouble(TabNumber::x));
            System.out.println(row.stream().map(fret -> Integer.toString(fret.fret()))
                    .collect(Collectors.joining(",")));
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected a reference TSV manifest");
        for (String row : Files.readAllLines(Path.of(args[0]))) {
            if (row.isBlank()) continue;
            var score = ScoreFiles.read(Path.of(row.split("\t", 2)[0]));
            if (score.staves().stream().flatMap(java.util.Collection::stream).anyMatch(bar -> !bar.tab()))
                throw new IllegalArgumentException("Expected tablature-only score");
            var pages = Layout.pages(score, score.paper());
            System.out.println("SCORE " + pages.size());
            for (var page : pages) print(page.scene());
        }
    }
}
