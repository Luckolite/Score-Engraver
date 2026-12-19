package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;

public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("score.musicxml Bravura.otf output.svg");
        try (var input = Files.newInputStream(Path.of(args[0]))) {
            var score = MusicXml.read(input);
            var scene = Layout.engrave(score, 160);
            Files.writeString(Path.of(args[2]), Svg.render(scene, Files.readAllBytes(Path.of(args[1]))));
            System.out.printf("%d staves, %d measures, %d anchors%n",
                    score.staves().size(), score.staves().get(0).size(), scene.anchors().size());
        }
    }
}
