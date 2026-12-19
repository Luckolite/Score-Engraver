package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;

public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        boolean paged = args.length == 4 && args[3].equals("--pages");
        if (args.length != 3 && !paged)
            throw new IllegalArgumentException("input-score Bravura.otf output.svg [--pages]");
        var score = ScoreFiles.read(Path.of(args[0]));
        byte[] font = Files.readAllBytes(Path.of(args[1]));
        if (paged) {
            var pages = Layout.pages(score, score.paper());
            String base = args[2].replaceFirst("(?i)[.]svg$", "");
            for (int i = 0; i < pages.size(); i++)
                Files.writeString(Path.of(base + "-" + (i + 1) + ".svg"), Svg.render(pages.get(i).scene(), font, score.paper().spaceMm()));
            System.out.printf("%d pages%n", pages.size());
            return;
        }
        var scene = Layout.engrave(score, Layout.DEFAULT_WIDTH);
        Files.writeString(Path.of(args[2]), Svg.render(scene, font));
        System.out.printf("%d staves, %d measures, %d anchors%n",
                score.staves().size(), score.staves().get(0).size(), scene.anchors().size());
    }
}
