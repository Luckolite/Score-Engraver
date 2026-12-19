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
    }

    private static void checkVoices(Score score) {
        var scene = Layout.engrave(score, 110);
        var curves = scene.ink().stream().filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast).toList();
        require(curves.size() == 2 && curves.get(0).endX() < curves.get(1).x());
        require(curves.get(0).leftLift() < 0 && curves.get(1).leftLift() > 0);
        require(score.staves().get(0).get(1).events().get(1).voice().equals("1"));
    }

    private static void require(boolean valid) {
        if (!valid) throw new AssertionError("Wrong native slur endpoint");
    }
}
