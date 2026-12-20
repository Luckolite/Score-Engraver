package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class BeamedRestTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static List<Beam> beams(Scene scene) {
        return scene.ink().stream().filter(Beam.class::isInstance).map(Beam.class::cast).toList();
    }

    private static Scene nativeGroup(String elements) throws Exception {
        String xml = "<museScore><Score><Staff id='1'><Measure><voice>" + elements
                + "</voice></Measure></Staff></Score></museScore>";
        var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        return Layout.engrave(MuseScore.read(root, null), 100);
    }

    static void run() throws Exception {
        var score = ScoreFiles.read(Path.of("examples/beamed-rests.musicxml"));
        var scene = Layout.engrave(score, 140);
        check(scene.anchors().size() == 16, "all written notes and rests keep their positions");
        check(scene.ink().stream().filter(op -> op instanceof Line l && l.stem()).count() == 10,
                "no extra shafts at rests");
        check(scene.ink().stream().noneMatch(op -> op instanceof Glyph g && g.flag()), "no isolated flags");
        var strips = beams(scene);
        check(strips.size() == 6, "both levels cross two consecutive rests");
        for (var rest : scene.anchors()) {
            var event = score.staves().get(0).get(rest.bar()).events().get(rest.index());
            if (event.step() != null) continue;
            var crossing = strips.stream().filter(b -> b.x() <= rest.x() && b.endX() >= rest.x()).toList();
            check(crossing.size() == (event.value() == 16 ? 2 : 1), "beam extends to rest");
            for (var beam : crossing) {
                int side = beam.thickness() > 0 ? -1 : 1;
                var glyph = new Glyph(event.value() == 16 ? 0xe4e7 : 0xe4e6, 0, 0, 1);
                check(side * (beam.yAt(rest.x()) + beam.thickness() - rest.y()) > glyph.reach(side),
                        "rest clears innermost beam");
            }
        }

        String eighth = "<Chord><BeamMode>mid</BeamMode><durationType>eighth</durationType>"
                + "<Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String first = eighth.replace(">mid<", ">begin<");
        String rest = "<Rest><BeamMode>mid</BeamMode><durationType>eighth</durationType></Rest>";
        check(beams(nativeGroup(first + rest + eighth)).size() == 1, "native interior rest");
        check(beams(nativeGroup(first + rest.replace("<BeamMode>mid</BeamMode>", "") + eighth)).isEmpty(),
                "automatic rest interrupts a beam");
        check(beams(nativeGroup(rest.repeat(3))).isEmpty(), "no floating beams over silence");
        var single = nativeGroup(rest.replace(">mid<", ">begin<") + eighth + rest);
        check(beams(single).size() == 1 && single.ink().stream().filter(i -> i instanceof Line l && l.stem()).count() == 1,
                "one attack surrounded by beamed rests");
        String shortNote = eighth.replace("eighth", "16th");
        var hooks = beams(nativeGroup(first + shortNote + eighth + shortNote));
        check(hooks.size() == 3 && hooks.get(1).x() < hooks.get(1).endX() && hooks.get(2).x() > hooks.get(2).endX(),
                "inner hook points into its subdivision, terminal hook back");
    }
}
