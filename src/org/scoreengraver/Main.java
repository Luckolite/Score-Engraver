package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;

public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("input-score Bravura.otf output.svg");
        var score = ScoreFiles.read(Path.of(args[0]));
        var scene = Layout.engrave(score, Layout.DEFAULT_WIDTH);
        Files.writeString(Path.of(args[2]), Svg.render(scene, Files.readAllBytes(Path.of(args[1]))));
        System.out.printf("%d staves, %d measures, %d anchors%n",
                score.staves().size(), score.staves().get(0).size(), scene.anchors().size());
    }
}
