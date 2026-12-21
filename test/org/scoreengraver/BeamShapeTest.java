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
        return nativeGroup("", "", shape);
    }

    private static Scene nativeGroup(String version, String style, String shape) throws Exception {
        String chord = "<Chord><BeamMode>mid</BeamMode><durationType>32nd</durationType>"
                + "<Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String xml = "<museScore version='" + version + "'><Score><Style>" + style + "</Style>"
                + "<Staff id='1'><Measure><voice><Beam>" + shape + "</Beam>"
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

    private static void authoredDimensions() throws Exception {
        var normal = strips(nativeGroup("4.7", "", "<StemDirection>up</StemDirection>"));
        close(normal.get(0).thickness(), .5, "native normal width");
        close(normal.get(1).y() - normal.get(0).y(), .75, "native normal beam spacing");
        var custom = nativeGroup("4.7", "<beamWidth>.8</beamWidth><useWideBeams>1</useWideBeams><beamNoSlope>1</beamNoSlope>",
                "<StemDirection>up</StemDirection>");
        var beams = strips(custom);
        close(beams.size(), 3, "native authored depth");
        var primary = beams.get(0);
        for (int i = 0; i < beams.size(); i++) {
            close(beams.get(i).thickness(), .8, "native authored width");
            close(beams.get(i).y(), beams.get(i).endY(), "flat authored beams");
            close(beams.get(i).y() - primary.y(), i, "native wide spacing");
        }
        for (var op : custom.ink()) if (op instanceof Line stem && stem.stem())
            close(stem.endY(), primary.yAt(stem.x()) + .4, "native stem ends at primary centre");

        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>16th</type><beam number='1'>%s</beam><beam number='2'>%s</beam></note>";
        String xml = "<score-partwise><defaults><appearance><line-width type='beam'>8</line-width>"
                + "</appearance></defaults><part-list><score-part id='P1'><part-name>Piano</part-name></score-part>"
                + "</part-list><part id='P1'><measure><attributes><divisions>4</divisions></attributes>"
                + note.formatted("begin", "begin") + note.formatted("end", "end")
                + "</measure></part></score-partwise>";
        var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var xmlScene = Layout.engrave(MusicXml.read(root), 125);
        var xmlBeams = strips(xmlScene);
        close(xmlBeams.size(), 2, "MusicXML beam levels");
        for (var beam : xmlBeams) close(Math.abs(beam.thickness()), .8, "MusicXML line-width in tenths");
        for (var op : xmlScene.ink()) if (op instanceof Line stem && stem.stem()) {
            var first = xmlBeams.get(0);
            close(stem.endY(), first.yAt(stem.x()) + first.thickness() / 2, "MusicXML authored beam stem centre");
        }
    }

    private static Scene nativeRhythm(String style, boolean cue, String... durations) throws Exception {
        StringBuilder xml = new StringBuilder("<museScore version='4.7'><Score><Style>" + style
                + "</Style><Staff id='1'><Measure><voice>");
        for (int i = 0; i < durations.length; i++) {
            xml.append("<Chord><durationType>").append(durations[i]).append("</durationType>");
            xml.append(i == 0 ? "<BeamMode>begin</BeamMode>" : "<BeamMode>mid</BeamMode>");
            if (cue) xml.append("<small>1</small>");
            xml.append("<StemDirection>up</StemDirection><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>");
        }
        xml.append("</voice></Measure></Staff></Score></museScore>");
        var root = Xml.parse(new ByteArrayInputStream(xml.toString().getBytes(StandardCharsets.UTF_8)));
        return Layout.engrave(MuseScore.read(root, null), 125);
    }

    private static List<Line> stems(Scene scene) {
        return scene.ink().stream().filter(op -> op instanceof Line s && s.stem()).map(Line.class::cast)
                .sorted(java.util.Comparator.comparingDouble(Line::x)).toList();
    }

    private static void authoredHooks() throws Exception {
        for (double length : new double[]{.7, 1.1, 2.2}) {
            for (boolean cue : new boolean[]{false, true}) {
                var scene = nativeRhythm("<beamMinLen>" + length + "</beamMinLen>", cue, "16th", "eighth", "16th");
                var beams = strips(scene);
                close(beams.size(), 3, "primary and two beamlets");
                var stems = stems(scene);
                close(Math.abs(beams.get(1).endX() - beams.get(1).x()), length * (cue ? .7 : 1), "forward beamlet length");
                close(Math.abs(beams.get(2).endX() - beams.get(2).x()), length * (cue ? .7 : 1), "backward beamlet length");
                if (beams.get(1).endX() >= stems.get(1).x() - stems.get(1).thickness() / 2
                        || beams.get(2).endX() <= stems.get(1).x() + stems.get(1).thickness() / 2)
                    throw new AssertionError("The authored beamlet reaches the next stem");
            }
        }
        var normal = strips(nativeRhythm("", false, "16th", "eighth", "16th"));
        close(Math.abs(normal.get(1).endX() - normal.get(1).x()), 1.1, "default native beamlet length");
        var ordinary = nativeRhythm("", false, "16th", "16th", "16th");
        var authored = nativeRhythm("<beamMinLen>2.2</beamMinLen>", false, "16th", "16th", "16th");
        if (!stems(ordinary).equals(stems(authored)))
            throw new AssertionError("A long-hook setting must not change spacing when the beam has no hook");
    }

    private static void frenchStyle() throws Exception {
        String french = "<frenchStyleBeams>1</frenchStyleBeams>";
        var uniform = nativeRhythm(french, false, "32nd", "32nd", "32nd", "32nd");
        var beams = strips(uniform);
        var stems = stems(uniform);
        close(beams.size(), 3, "three French beam levels");
        for (int i = 0; i < stems.size(); i++) {
            var stem = stems.get(i);
            var beam = beams.get(i > 0 && i + 1 < stems.size() ? 2 : 0);
            close(stem.endY(), beam.yAt(stem.x()) + beam.thickness() / 2,
                    "French inner stem vs outside stems");
        }
        var isolated = nativeRhythm(french, false, "16th", "16th", "eighth", "16th", "16th", "eighth");
        var primary = strips(isolated).get(0);
        for (Line stem : stems(isolated))
            close(stem.endY(), primary.yAt(stem.x()) + primary.thickness() / 2,
                    "Boundary of a secondary beam retains primary connection");
        String cross = "<museScore version='4.0'><Score><Style>" + french + "</Style><Staff id='1'><Measure><voice>";
        int[] pitches = {48, 52, 60, 64};
        for (int i = 0; i < pitches.length; i++) cross += "<Chord>" + (i < 2 ? "<staffMove>1</staffMove>" : "")
                + "<BeamMode>" + (i == 0 ? "begin" : "mid") + "</BeamMode><durationType>16th</durationType>"
                + "<Note><pitch>" + pitches[i] + "</pitch><tpc>" + (i % 2 == 0 ? 14 : 18) + "</tpc></Note></Chord>";
        cross += "</voice></Measure></Staff><Staff id='2'><Measure><voice><Clef><concertClefType>F</concertClefType>"
                + "</Clef></voice></Measure></Staff></Score></museScore>";
        var root = Xml.parse(new ByteArrayInputStream(cross.getBytes(StandardCharsets.UTF_8)));
        var crossScene = Layout.engrave(MuseScore.read(root, null), 96);
        var crossBeams = strips(crossScene);
        var crossStems = stems(crossScene);
        close(crossBeams.size(), 2, "French cross-staff beams");
        close(crossStems.size(), 4, "French cross-staff stems");
        for (int i = 0; i < crossStems.size(); i++) {
            var stem = crossStems.get(i);
            var a = crossBeams.get(0);
            var b = crossBeams.get(1);
            double first = a.yAt(stem.x()) + a.thickness() / 2;
            double second = b.yAt(stem.x()) + b.thickness() / 2;
            double near = Math.abs(stem.y() - first) < Math.abs(stem.y() - second) ? first : second;
            double far = near == first ? second : first;
            close(stem.endY(), i == 0 || i == 3 ? far : near, "French cross-staff interior and exterior tips");
        }
    }

    private static Beam ordinaryBeam(String duration, String direction, int[] pitches, int[] tonalNames) throws Exception {
        StringBuilder xml = new StringBuilder("<museScore version='4.60'><Score><Staff id='1'><Measure><voice>");
        for (int i = 0; i < pitches.length; i++) {
            xml.append("<Chord><BeamMode>").append(i == 0 ? "begin" : "mid").append("</BeamMode><durationType>")
                    .append(duration).append("</durationType>");
            if (i == 0) xml.append("<StemDirection>").append(direction).append("</StemDirection>");
            xml.append("<Note><pitch>").append(pitches[i]).append("</pitch><tpc>").append(tonalNames[i])
                    .append("</tpc></Note></Chord>");
        }
        xml.append("</voice></Measure></Staff></Score></museScore>");
        var root = Xml.parse(new ByteArrayInputStream(xml.toString().getBytes(StandardCharsets.UTF_8)));
        Scene scene = Layout.engrave(MuseScore.read(root, null), 125);
        var beam = strips(scene).get(0);
        double top = scene.anchors().get(0).top();
        return new Beam(beam.x(), beam.y() - top, beam.endX(), beam.endY() - top, beam.thickness());
    }

    private static void ordinaryBeamHeight(String duration, String direction, int pitch, int tonalName, double center) throws Exception {
        int[] pitches = {pitch, pitch, pitch, pitch}, names = {tonalName, tonalName, tonalName, tonalName};
        var beam = ordinaryBeam(duration, direction, pitches, names);
        close(beam.y() + beam.thickness() / 2, center, "automatic primary beam center");
        close(beam.endY(), beam.y(), "repeated notes form a level beam");
    }

    private static void ordinaryBeamGeometry() throws Exception {
        ordinaryBeamHeight("eighth", "up", 48, 14, 2.25);
        ordinaryBeamHeight("eighth", "up", 60, 14, 2.0);
        ordinaryBeamHeight("eighth", "up", 62, 16, 1.25);
        ordinaryBeamHeight("eighth", "up", 71, 19, -.75);
        ordinaryBeamHeight("eighth", "down", 88, 18, 1.75);
        ordinaryBeamHeight("16th", "up", 72, 14, -1.5);
        ordinaryBeamHeight("32nd", "up", 48, 14, 1.25);
        ordinaryBeamHeight("32nd", "down", 84, 14, 2.75);
        var arch = ordinaryBeam("eighth", "up", new int[]{59, 65, 59, 64}, new int[]{19, 13, 19, 18});
        close(arch.y() + arch.thickness() / 2, .25, "arch beam reaches the interior note");
        close(arch.endY(), arch.y(), "interior note sets the level beam");
        var ascending = ordinaryBeam("eighth", "up", new int[]{59, 60, 62, 64}, new int[]{19, 14, 16, 18});
        if (!(ascending.endY() < ascending.y() - .1)) throw new AssertionError("Ascending notes retain their beam slope");

        String note = "<note><pitch><step>C</step><octave>3</octave></pitch><duration>1</duration>"
                + "<type>16th</type><stem>up</stem><beam number='1'>%s</beam><beam number='2'>%s</beam></note>"
                + "<note><chord/><pitch><step>E</step><octave>3</octave></pitch><duration>1</duration><type>16th</type><stem>up</stem></note>";
        String notes = note.formatted("begin", "begin") + note.formatted("continue", "continue").repeat(2)
                + note.formatted("end", "end");
        var scene = Layout.engrave(TestScores.parse("<measure><attributes><divisions>4</divisions></attributes>"
                + notes + "</measure>"), 90);
        var beam = strips(scene).get(0);
        close(beam.y() + beam.thickness() / 2 - scene.anchors().get(0).top(), 2.25,
                "MusicXML inward chord beam reaches the middle rules");
    }

    private static void automaticSlopeCaps() throws Exception {
        double[] spans = {2.5, 3, 4.9, 5, 6.9, 7, 9.9, 10, 14.9, 15, 19.9, 20, 25};
        double[] limits = {.25, .5, .5, .75, .75, 1, 1, 1.25, 1.25, 1.5, 1.5, 1.75, 1.75};
        for (int i = 0; i < spans.length; i++) close(Notation.maximumBeamTilt(spans[i]), limits[i], "visible beam tilt limit");
        String[] durations = {"eighth", "16th", "32nd"};
        for (int i = 0; i < durations.length; i++) {
            var beam = ordinaryBeam(durations[i], "up", new int[]{72, 77, 81, 86}, new int[]{14, 13, 17, 16});
            double tilt = Math.abs(beam.endY() - beam.y()), span = beam.endX() - beam.x();
            if (tilt < .4 || tilt > Notation.maximumBeamTilt(span) + .03)
                throw new AssertionError("Outward beam tilt follows the melody within its visible span: " + tilt);
            double upCenter = beam.endY() + beam.thickness() / 2;
            var down = ordinaryBeam(durations[i], "down", new int[]{60, 55, 52, 48}, new int[]{14, 15, 18, 14});
            double downCenter = down.endY() + down.thickness() / 2;
            if (Math.abs(upCenter - (-5 - .5 * i)) > .03 || Math.abs(downCenter - (11 + .5 * i)) > .03)
                throw new AssertionError("Sloped outermost shaft uses the calibrated primary beam height");
        }
    }

    private static void inwardBeamSlopes() throws Exception {
        String[] values = {"eighth", "16th", "32nd", "64th", "128th"};
        double[] limits = {.5, .25, .125, 0, 0};
        for (int i = 0; i < values.length; i++) {
            var up = ordinaryBeam(values[i], "up", new int[]{48, 50, 52, 53}, new int[]{14, 16, 18, 13});
            var down = ordinaryBeam(values[i], "down", new int[]{84, 86, 88, 89}, new int[]{14, 16, 18, 13});
            for (var beam : List.of(up, down)) {
                double tilt = Math.abs(beam.endY() - beam.y());
                if (tilt < limits[i] - .02 || tilt > limits[i] + .03)
                    throw new AssertionError("Inward beam has excessive staff-interior slope: " + tilt);
            }
        }
        var outward = ordinaryBeam("eighth", "up", new int[]{72, 74, 76, 79}, new int[]{14, 16, 18, 15});
        if (Math.abs(outward.endY() - outward.y()) < .6) throw new AssertionError("Outward beam still follows melodic contour");
    }

    private static void rhythmAuditTags() throws Exception {
        var scene = nativeRhythm("", false, "16th", "16th", "16th", "16th");
        String ordinary = Svg.render(scene, new byte[0]);
        String diagnostic = Svg.renderRhythm(scene, new byte[0]);
        if (!diagnostic.contains("class='Stem'") || !diagnostic.contains("class='Beam'")
                || !ordinary.equals(diagnostic.replace("class='Stem' ", "").replace("class='Beam' ", "")))
            throw new AssertionError("Rhythm diagnostic adds metadata without changing ordinary rendering");
    }

    static void run() throws Exception {
        rhythmAuditTags();
        inwardBeamSlopes();
        automaticSlopeCaps();
        ordinaryBeamGeometry();
        authoredHooks();
        frenchStyle();
        authoredDimensions();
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
