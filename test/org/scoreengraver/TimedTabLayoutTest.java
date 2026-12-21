package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class TimedTabLayoutTest {
    private static final String OPEN = "<measure><attributes><divisions>2</divisions><time><beats>4</beats>"
            + "<beat-type>4</beat-type></time><clef><sign>TAB</sign><line>5</line></clef>"
            + "<staff-details><staff-lines>6</staff-lines></staff-details></attributes>";
    private static final String CLOSE = "</measure>";
    private static String size(int percent) {
        return "<attributes><staff-details><staff-size>" + percent + "</staff-size></staff-details></attributes>";
    }
    private static String fret(String duration, String type, int string, int fret, String beam, String ornament) {
        return "<note><pitch><step>E</step><octave>4</octave></pitch><duration>" + duration + "</duration><type>"
                + type + "</type>" + beam + "<notations>" + ornament + "<technical><string>" + string
                + "</string><fret>" + fret + "</fret></technical></notations></note>";
    }
    private static String tremolo(String type) { return "<ornaments><tremolo type='" + type + "'>2</tremolo></ornaments>"; }
    private static String beam(String type) { return "<beam number='1'>" + type + "</beam>"; }

    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        for (int first : new int[]{70, 100, 130}) for (int last : new int[]{60, 100, 150}) {
            paired(first, last);
            beamed(first, last);
        }
        centeredRest();
    }

    private static void paired(int first, int last) throws Exception {
        var score = parse(OPEN + size(first) + fret("2", "half", 1, 0, "", tremolo("start"))
                + size(last) + fret("2", "half", 3, 3, "", tremolo("stop")) + CLOSE);
        Scene scene = Layout.engrave(score, 110);
        var ink = ScaledObstacles.collect(scene.ink());
        var shafts = ink.stream().filter(Line.class::isInstance).map(Line.class::cast).filter(Line::stem).toList();
        var strips = ink.stream().filter(Beam.class::isInstance).map(Beam.class::cast)
                .filter(beam -> beam.stroke() == Stroke.ALTERNATING).toList();
        check(scene.anchors().size() == 2 && shafts.size() == 2 && strips.size() == 2,
                "actual TAB pair retains two frets, shafts and Tremolo strokes");
        actualScale(scene, ink, List.of(first / 100., last / 100.));
        for (int i = 0; i < shafts.size(); i++) {
            var anchor = scene.anchors().get(i);
            check(Math.abs(anchor.stemX() - shafts.get(i).x()) < 1e-8
                    && Math.abs(anchor.stemWidth() - shafts.get(i).thickness()) < 1e-8,
                    "paired TAB shaft stays with its own scaled attack");
        }
    }

    private static void beamed(int first, int last) throws Exception {
        var score = parse(OPEN + size(first) + fret("1", "eighth", 1, 0, beam("begin"), "")
                + fret("1", "eighth", 2, 3, beam("continue"), "") + size(last)
                + fret("1", "eighth", 3, 5, beam("continue"), "") + fret("1", "eighth", 4, 7, beam("end"), "") + CLOSE);
        Scene scene = Layout.engrave(score, 110);
        var ink = ScaledObstacles.collect(scene.ink());
        var shafts = ink.stream().filter(Line.class::isInstance).map(Line.class::cast).filter(Line::stem).toList();
        var beams = ink.stream().filter(Beam.class::isInstance).map(Beam.class::cast)
                .filter(beam -> beam.stroke() == Stroke.BEAM).toList();
        check(shafts.size() == 4 && beams.size() == 1, "mixed-size TAB attacks retain one authored beam");
        actualScale(scene, ink, List.of(first / 100., first / 100., last / 100., last / 100.));
        for (int i = 0; i < shafts.size(); i++) {
            var anchor = scene.anchors().get(i);
            var shaft = shafts.get(i);
            double middle = beams.get(0).yAt(shaft.x()) + beams.get(0).thickness() / 2;
            check(Math.abs(anchor.stemX() - shaft.x()) < 1e-8 && Math.abs(anchor.stemWidth() - shaft.thickness()) < 1e-8
                    && Math.abs(shaft.endY() - middle) <= Math.abs(beams.get(0).thickness()), "physical TAB shaft joins its beam");
        }
    }

    private static void actualScale(Scene scene, List<Ink> ink, List<Double> scales) {
        var numbers = ink.stream().filter(TabNumber.class::isInstance).map(TabNumber.class::cast).toList();
        check(numbers.size() == scales.size() && scene.anchors().size() == scales.size(), "all source frets remain printed");
        for (int i = 0; i < scales.size(); i++) {
            Anchor anchor = scene.anchors().get(i);
            TabNumber number = numbers.get(i);
            check(Math.abs(anchor.staffScale() - scales.get(i)) < 1e-8 && Math.abs(number.scale() - scales.get(i)) < 1e-8
                    && Math.abs(number.y() - anchor.y()) < 1e-8 && Math.abs(number.x() - anchor.headX()) < 1e-8,
                    "actual fret glyph and anchor use authored local scale");
        }
    }

    private static void centeredRest() throws Exception {
        String opening = OPEN.replace("<sign>TAB</sign><line>5</line>", "<sign>G</sign><line>2</line>")
                .replace("<staff-lines>6</staff-lines>", "<staff-lines>5</staff-lines>");
        var score = parse(opening + "<note><rest measure='yes'/><duration>8</duration><type>whole</type></note>"
                + "<backup><duration>4</duration></backup>" + size(70) + CLOSE);
        Scene scene = Layout.engrave(score, 110);
        var glyph = ScaledObstacles.collect(scene.ink()).stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(Glyph::rest).findFirst().orElseThrow();
        check(scene.anchors().size() == 1 && Math.abs(scene.anchors().get(0).staffScale() - .7) < 1e-8
                && Math.abs(glyph.scale() - .7) < 1e-8, "centered full rest uses its local print-time size");
    }
}
