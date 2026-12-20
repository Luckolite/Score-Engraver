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

    private static void authoredColors() throws Exception {
        String note = "<note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>16th</type><stem>up</stem><beam number='1' %s>%s</beam><beam number='2' %s>%s</beam></note>";
        String notes = note.formatted("color='#FF0000'", "begin", "color='#804080C0'", "begin")
                + note.formatted("", "continue", "", "continue")
                + note.formatted("color='#008000'", "continue", "", "continue")
                + note.formatted("", "end", "", "end");
        var score = TestScores.parse("<measure><attributes><divisions>4</divisions></attributes>" + notes + "</measure>");
        var scene = Layout.engrave(score, 90);
        var colors = strips(scene);
        if (!colors.stream().map(Beam::argb).toList().equals(List.of(0xffff0000, 0xff008000, 0x804080c0)))
            throw new AssertionError("Authored beam strip colors " + colors);
        close(colors.get(0).endX(), colors.get(1).x(), "Color changes at single stem junction");
        close(colors.get(0).endY(), colors.get(1).y(), "Painted beam polygons meet exactly");
        if (!Svg.render(scene, new byte[0]).contains("color='#4080c0'"))
            throw new AssertionError("Rendered secondary beam color");
        var nativeColored = strips(nativeGroup("<color r='18' g='52' b='86'/>"));
        if (nativeColored.size() != 3 || nativeColored.stream().anyMatch(beam -> beam.argb() != 0xff123456))
            throw new AssertionError("Native beam color applies across all levels");
    }

    private static void changingFan(String first, String middle, double start, double peak) throws Exception {
        String note = "<note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>16th</type><stem>up</stem><beam number='1' %s>%s</beam><beam number='2'>%s</beam></note>";
        String notes = note.formatted("fan='" + first + "'", "begin", "begin")
                + note.formatted("", "continue", "continue")
                + note.formatted("fan='" + middle + "'", "continue", "continue")
                + note.formatted("", "continue", "continue")
                + note.formatted("", "end", "end");
        var scene = Layout.engrave(TestScores.parse("<measure><attributes><divisions>4</divisions></attributes>"
                + notes + "</measure>"), 90);
        var strips = strips(scene);
        if (strips.size() != 3) throw new AssertionError("Changing fan strips " + strips);
        var primary = strips.get(0);
        var left = strips.get(1);
        var right = strips.get(2);
        close(left.y() - primary.yAt(left.x()), start, "Initial fan gap");
        close(left.endY() - primary.yAt(left.endX()), peak, "Fan gap at the change");
        close(left.endX(), right.x(), "Fan changes at one junction");
        close(left.endY(), right.y(), "Strip gap remains continuous");
        close(right.endY() - primary.yAt(right.endX()), start, "Final fan gap");
    }

    static void run() throws Exception {
        authoredColors();
        changingFan("accel", "rit", 0, .78);
        changingFan("rit", "accel", .78, 0);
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
