package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/** Exercise a private list of inputs without logging file paths or score content. */
public final class Corpus {
    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2)
            throw new IllegalArgumentException("Expected a UTF-8 list of local paths and optional last system mode");
        var ending = args.length == 2 ? Main.LastSystem.valueOf(args[1]) : Main.LastSystem.SOURCE;
        int total = 0, passed = 0, anchors = 0, pages = 0;
        Map<String, Integer> failures = new TreeMap<>();
        for (String path : Files.readAllLines(Path.of(args[0]))) {
            if (path.isBlank()) continue;
            total++;
            try {
                var score = ending.apply(ScoreFiles.read(Path.of(path)));
                anchors += Regression.verify(score);
                pages += Regression.verifyPages(score);
                passed++;
            } catch (Exception | AssertionError error) {
                String cause = error.getClass().getSimpleName();
                for (var frame : error.getStackTrace()) {
                    if (frame.getClassName().startsWith("org.scoreengraver.")) {
                        cause += " " + frame.getFileName() + ":" + frame.getLineNumber();
                        break;
                    }
                }
                failures.merge(cause, 1, Integer::sum);
                System.err.printf("Input %d: %s%n", total, cause);
            }
        }
        System.out.printf("%d/%d scores passed, %d anchors, %d pages%n", passed, total, anchors, pages);
        failures.forEach((cause, count) -> System.out.printf("%d %s%n", count, cause));
        if (passed != total || total == 0) throw new AssertionError("Corpus incomplete");
    }
}
