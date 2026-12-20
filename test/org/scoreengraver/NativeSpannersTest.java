package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Score.*;

final class NativeSpannersTest {
    private static String chord(String marks) {
        return "<Chord><durationType>quarter</durationType>" + marks
                + "<Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
    }

    private static String start(String direction, String target) {
        return "<Spanner type='Slur'><Slur><up>" + direction + "</up></Slur><next>" + target + "</next></Spanner>";
    }

    private static String stop(String source) {
        return "<Spanner type='Slur'><prev>" + source + "</prev></Spanner>";
    }

    private static Score read(Path file, String measures) throws Exception {
        Files.writeString(file, "<museScore version='4.0'><Score><Staff><Measure><voice>" + measures
                + "</voice></Measure></Staff></Score></museScore>");
        return ScoreFiles.read(file);
    }

    private static List<Endpoint> marks(Score score, int bar, int event) {
        return score.staves().get(0).get(bar).events().get(event).style().endpoints();
    }

    static void run(Path file) throws Exception {
        crossVoice(file);
        manualPlacement(file);
        crossStaff(file);
        afterGraces(file);
        String next = "<location><fractions>1/2</fractions></location>";
        String prev = "<location><fractions>-1/2</fractions></location>";
        var score = read(file, chord(start("up", next)) + chord(start("down", next))
                + chord(stop(prev)) + chord(stop(prev)));
        var curves = Layout.engrave(score, 110).ink().stream().filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).sorted(java.util.Comparator.comparingDouble(Scene.Curve::x)).toList();
        require(curves.size() == 2 && curves.get(0).endX() < curves.get(1).endX());
        require(curves.get(0).leftLift() < 0 && curves.get(1).leftLift() > 0);

        String bar = "</voice></Measure><Measure><voice>";
        String forward = "<location><measures>1</measures></location>";
        String reverse = "<location><measures>-1</measures></location>";
        var across = read(file, chord(start("up", forward)) + chord(start("down", forward))
                + chord("") + chord("") + bar + chord(stop(reverse)) + chord(stop(reverse)));
        for (int i = 0; i < 2; i++)
            require(marks(across, 0, i).get(0).number() == marks(across, 1, i).get(0).number());

        String longSpan = "<location><fractions>3/4</fractions></location>";
        var sameStart = read(file, chord(start("up", next) + start("down", longSpan))
                + chord("") + chord(stop("")) + chord(stop("")));
        require(marks(sameStart, 0, 0).get(0).number() == marks(sameStart, 0, 2).get(0).number());
        require(marks(sameStart, 0, 0).get(1).number() == marks(sameStart, 0, 3).get(0).number());

        String grace = "<acciaccatura/>";
        var shared = read(file, chord(grace + start("up", "<location/>"))
                + chord(grace + start("down", "<location/>"))
                + chord(stop("<location><grace>0</grace></location>") + stop("<location><grace>1</grace></location>")));
        for (int i = 0; i < 2; i++)
            require(marks(shared, 0, i).get(0).number() == marks(shared, 0, 2).get(i).number());

        var chain = read(file, chord(start("up", "")) + chord(start("down", "") + stop("")) + chord(stop("")));
        require(marks(chain, 0, 0).get(0).number() == marks(chain, 0, 1).get(0).number());
        require(marks(chain, 0, 1).get(1).number() == marks(chain, 0, 2).get(0).number());
    }

    private static void afterGraces(Path file) throws Exception {
        String after = "<Chord><durationType>eighth</durationType><grace8after/>%s<Note><pitch>%d</pitch></Note></Chord>";
        String before = after.replace("grace8after", "appoggiatura");
        var score = read(file, after.formatted(stop("<location/>"), 76) + after.formatted("", 74)
                + chord(start("up", "<location><grace>0</grace></location>")).replace(">60<", ">72<")
                        .replace("quarter", "half")
                + before.formatted("", 77) + before.formatted("", 79)
                + chord("").replace(">60<", ">72<").replace("quarter", "half"));
        var events = score.staves().get(0).get(0).events();
        require(events.stream().map(Event::step).toList().equals(List.of(35, 36, 37, 38, 39, 35)));
        require(events.stream().map(Event::graceIndex).toList().equals(List.of(0, 1, 2, 3, 4, 0)));
        require(events.get(1).style().afterGrace() && events.get(2).style().afterGrace()
                && !events.get(3).style().afterGrace() && !events.get(4).style().afterGrace());
        require(events.get(1).onset().equals(new Time(2, 1)) && events.get(4).onset().equals(new Time(2, 1)));
        require(marks(score, 0, 0).get(0).number() == marks(score, 0, 2).get(0).number());
        var scene = Layout.engrave(score, 100);
        require(scene.anchors().get(0).headX() < scene.anchors().get(1).headX()
                && scene.anchors().get(1).headX() < scene.anchors().get(2).headX());
        require(scene.ink().stream().filter(Scene.Beam.class::isInstance).count() == 2);
        require(scene.ink().stream().filter(Scene.Curve.class::isInstance).count() == 1);

        String grace = "<note><grace steal-time-previous='25'/><pitch><step>D</step><octave>5</octave></pitch>"
                + "<type>eighth</type></note>";
        String note = "<note><pitch><step>C</step><octave>5</octave></pitch><duration>2</duration><type>half</type></note>";
        var xml = TestScores.parse("<measure>" + note + grace.repeat(2)
                + grace.replace(" steal-time-previous='25'", "").repeat(2) + note + "</measure>");
        var xmlEvents = xml.staves().get(0).get(0).events();
        require(xmlEvents.get(1).style().afterGrace() && !xmlEvents.get(3).style().afterGrace());
        require(Layout.engrave(xml, 100).ink().stream().filter(Scene.Beam.class::isInstance).count() == 2);
    }

    private static void crossVoice(Path file) throws Exception {
        String across = "<location><voices>%d</voices><fractions>%d/4</fractions></location>";
        String forward = chord(start("up", across.formatted(1, 1))) + chord("")
                + "</voice><voice>" + chord("") + chord(stop(across.formatted(-1, -1)));
        String reverse = chord("") + chord(stop(across.formatted(1, -1)))
                + "</voice><voice>" + chord(start("down", across.formatted(-1, 1))) + chord("");
        var nativeScore = read(file, forward + "</voice></Measure><Measure><voice>" + reverse);
        require(marks(nativeScore, 0, 0).get(0).number() == marks(nativeScore, 0, 3).get(0).number());
        require(marks(nativeScore, 1, 1).get(0).number() == marks(nativeScore, 1, 2).get(0).number());
        checkVoices(nativeScore);
        var glides = read(file, (forward + "</voice></Measure><Measure><voice>" + reverse)
                .replace("Slur", "Glissando"));
        require(slides(glides).size() == 2);

        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>"
                + "<voice>%d</voice><type>quarter</type>%s</note>";
        String backup = "<backup><duration>2</duration></backup>";
        String begin = "<notations><slur type='start' placement='%s'/></notations>";
        String end = "<notations><slur type='stop'/></notations>";
        Files.writeString(file, "<score-partwise><part><measure>"
                + note.formatted(1, begin.formatted("above")) + note.formatted(1, "") + backup
                + note.formatted(2, "") + note.formatted(2, end) + "</measure><measure>"
                + note.formatted(1, "") + note.formatted(1, end) + backup
                + note.formatted(2, begin.formatted("below")) + note.formatted(2, "")
                + "</measure></part></score-partwise>");
        checkVoices(ScoreFiles.read(file));
        String voices = Files.readString(file);
        for (String type : List.of("slide", "glissando")) {
            Files.writeString(file, voices.replace("slur", type).replace(" placement='above'", "")
                    .replace(" placement='below'", ""));
            require(slides(ScoreFiles.read(file)).size() == 2);
        }

        // Reused numbers on simultaneous voices must still connect like voices.
        String pair = note.formatted(1, begin.formatted("above")) + note.formatted(1, end);
        pair = pair.replace("slur", "slide").replace(" placement='above'", "");
        String lower = pair.replace("<voice>1", "<voice>2").replace("<octave>4", "<octave>3");
        var parallel = slides(TestScores.parse("<measure>" + pair + backup + lower + "</measure>"));
        require(parallel.size() == 2 && parallel.stream().allMatch(s -> s.y() == s.endY()));
    }

    private static void crossStaff(Path file) throws Exception {
        String staff = "<Staff><Measure><voice>%s</voice></Measure></Staff>";
        String two = "<museScore version='4.0'><Score>" + staff + staff + "</Score></museScore>";
        String link = "<location><staves>%d</staves><fractions>%d/4</fractions></location>";
        // The lower staff is serialized last, so its outgoing slur arrives after its stop.
        Files.writeString(file, two.formatted(chord("") + chord(stop(link.formatted(1, -1))),
                chord(start("down", link.formatted(-1, 1))) + chord("")));
        var reverse = arcs(ScoreFiles.read(file));
        require(reverse.size() == 1 && reverse.get(0).leftLift() > 0 && reverse.get(0).y() > reverse.get(0).endY());

        Files.writeString(file, two.formatted(chord(start("up", link.formatted(0, 1)))
                + chord("<staffMove>1</staffMove>" + stop(link.formatted(0, -1))), ""));
        var moved = arcs(ScoreFiles.read(file));
        require(moved.size() == 1 && moved.get(0).y() < moved.get(0).endY());

        String source = chord("").replace("</Note>", "<Spanner type='Glissando'><Glissando/><next>"
                + link.formatted(-1, 1) + "</next></Spanner></Note>");
        String target = chord("").replace("</Note>", "<Spanner type='Glissando'><prev>"
                + link.formatted(1, -1) + "</prev></Spanner></Note>");
        var slide = slides(TestScores.nativeScore(two.formatted(chord("") + target, source + chord(""))));
        require(slide.size() == 1 && slide.get(0).y() > slide.get(0).endY());

        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type><staff>%d</staff><notations><slur type='%s'/></notations></note>";
        String open = note.formatted(1, "start");
        String close = note.formatted(2, "stop");
        String part = "<part><measure><attributes><staves>2</staves></attributes>%s</measure>"
                + "<measure><print new-system='yes'/>%s</measure></part>";
        Files.writeString(file, "<score-partwise>" + part.formatted(open, close) + "</score-partwise>");
        var split = ScoreFiles.read(file);
        require(new CrossSlurs(split).crossings(2)[1] == 1 && arcs(split).size() == 2);
        Files.writeString(file, "<score-partwise>" + part.formatted(open, "") + part.formatted("", close)
                + "</score-partwise>");
        require(arcs(ScoreFiles.read(file)).isEmpty());

        for (String line : List.of("slide", "glissando")) {
            String mark = open.replace("slur type='start'/>", line + " type='start'>gliss.</" + line + ">");
            String stop = close.replace("slur", line);
            Files.writeString(file, "<score-partwise>" + part.formatted(mark, stop) + "</score-partwise>");
            var fragments = slides(ScoreFiles.read(file));
            require(fragments.size() == 2 && fragments.get(0).style().label().equals("gliss.")
                    && fragments.get(1).style().label().isEmpty());
            for (var fragment : fragments)
                require(fragment.y() < fragment.endY() && fragment.style().wavy() == line.equals("glissando"));
            Files.writeString(file, "<score-partwise>" + part.formatted(mark, "") + part.formatted("", stop)
                    + "</score-partwise>");
            require(slides(ScoreFiles.read(file)).isEmpty());
        }
    }

    private static List<Scene.Slide> slides(Score score) {
        return Layout.engrave(score, 110).ink().stream().filter(Scene.Slide.class::isInstance)
                .map(Scene.Slide.class::cast).toList();
    }

    private static List<Scene.Curve> arcs(Score score) {
        return Layout.engrave(score, 110).ink().stream().filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).toList();
    }

    private static void manualPlacement(Path file) throws Exception {
        String next = "<location><fractions>3/4</fractions></location>";
        String prev = "<location><fractions>-3/4</fractions></location>";
        String original = chord(start("up", next)) + chord("") + chord("") + chord(stop(prev));
        Scene.Curve normal = arcs(read(file, original)).get(0);
        String control = "<SlurSegment no='0'><o2 x='0.3' y='-0.4'/><o3 x='-0.2' y='-0.7'/>"
                + "<offset x='0.15' y='-0.2'/></SlurSegment>";
        Scene.Curve edited = arcs(read(file, original.replace("</Slur>", control + "</Slur>"))).get(0);
        near(edited.x() - normal.x(), .15);
        near(edited.y() - normal.y(), -.2);
        near(edited.endX() - normal.endX(), .15);
        near(edited.endY() - normal.endY(), -.2);
        near(edited.arm() - normal.arm(), .3);
        near(edited.rightArm() - normal.rightArm(), .2);
        near(edited.leftY() - normal.leftY(), -.6);
        near(edited.rightY() - normal.rightY(), -.9);
        for (int i = 0; i <= 10; i++) {
            double t = i / 10.;
            near(edited.yAtX(edited.xAt(t)), edited.yAt(t));
        }
        String tips = "<SlurSegment no='0'><o1 x='0.2' y='-0.3'/><o4 x='-0.4' y='-0.5'/></SlurSegment>";
        Scene.Curve movedTips = arcs(read(file, original.replace("</Slur>", tips + "</Slur>"))).get(0);
        near(movedTips.x() - normal.x(), .2);
        near(movedTips.y() - normal.y(), -.3);
        near(movedTips.endX() - normal.endX(), -.4);
        near(movedTips.endY() - normal.endY(), -.5);

        String toward = "<location><measures>1</measures></location>";
        // Persist the second segment's separate translation over a written system break.
        String split = chord(start("up", toward)) + chord("") + chord("") + chord("")
                + "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>"
                + chord(stop("<location><measures>-1</measures></location>"));
        var base = arcs(read(file, split));
        var moved = arcs(read(file, split.replace("</Slur>",
                "<SlurSegment no='1'><offset x='0.2' y='-0.5'/></SlurSegment></Slur>")));
        require(base.size() == 2 && moved.size() == 2 && base.get(0).equals(moved.get(0)));
        near(moved.get(1).x() - base.get(1).x(), .2);
        near(moved.get(1).y() - base.get(1).y(), -.5);
    }

    private static void near(double a, double b) {
        require(Math.abs(a - b) < 1e-6);
    }

    private static void checkVoices(Score score) {
        var curves = arcs(score);
        require(curves.size() == 2 && curves.get(0).endX() < curves.get(1).x());
        require(curves.get(0).leftLift() < 0 && curves.get(1).leftLift() > 0);
        require(score.staves().get(0).get(1).events().get(1).voice().equals("1"));
    }

    private static void require(boolean valid) {
        if (!valid) throw new AssertionError("Wrong native slur endpoint");
    }
}
