package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class BeamShapeTest {
    private static void close(double actual, double expected, String label) {
        if (!(Math.abs(actual - expected) < 1e-6))
            throw new AssertionError(label + " " + actual + " vs " + expected);
    }

    private static List<Beam> strips(Scene scene) {
        return scene.ink().stream().filter(Beam.class::isInstance).map(Beam.class::cast).toList();
    }

    private static Scene nativeGroup(String shape) throws Exception {
        String chord = "<Chord><BeamMode>mid</BeamMode><durationType>32nd</durationType>"
                + "<Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String xml = "<museScore><Score><Staff id='1'><Measure><voice><Beam>" + shape + "</Beam>"
                + chord.replace(">mid<", ">begin<").replace(">64<", ">72<").replace(">18<", ">14<")
                + chord.repeat(7) + "</voice></Measure></Staff></Score></museScore>";
        var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        return Layout.engrave(MuseScore.read(root, null), 125);
    }

    static void run() throws Exception {
        var score = ScoreFiles.read(Path.of("examples/feathered-beams.musicxml"));
        var scene = Layout.engrave(score, 140);
        close(scene.anchors().size(), 16, "written attacks");
        close(score.staves().get(0).get(1).events().get(7).onset().quarters(), 1.75, "written time");
        var beams = strips(scene);
        close(beams.size(), 5, "two primary and three secondary strips");
        var primary = beams.get(0);
        for (var fragment : beams.subList(1, 3)) {
            for (double x : new double[]{fragment.x(), fragment.endX()}) {
                double fraction = (x - primary.x()) / (primary.endX() - primary.x());
                close(fragment.yAt(x) - primary.yAt(x), .78 * fraction, "continuous gap across split");
            }
        }
        close(beams.get(4).y() - beams.get(3).y(), -.78, "down-stem ritardando start");
        close(beams.get(4).endY(), beams.get(3).endY(), "down-stem ritardando end");

        var wide = strips(nativeGroup("<StemDirection>up</StemDirection><noSlope>1</noSlope>"
                + "<growLeft>0.5</growLeft><growRight>1.5</growRight>"));
        close(wide.size(), 3, "three native levels");
        close(wide.get(0).y(), wide.get(0).endY(), "flat primary despite pitch contour");
        close(wide.get(2).y() - wide.get(0).y(), .78, "half gap on third level");
        close(wide.get(2).endY() - wide.get(0).endY(), 2.34, "wide gap on third level");

        var manual = nativeGroup("<StemDirection>down</StemDirection><Fragment><y1>6</y1><y2>5</y2></Fragment>");
        var strip = strips(manual).get(0);
        double top = manual.anchors().get(0).top();
        close(strip.thickness(), -.5, "group stem direction");
        close(strip.y() + strip.thickness() / 2 - top, 6, "saved left centre");
        close(strip.endY() + strip.thickness() / 2 - top, 5, "saved right centre");
    }
}
