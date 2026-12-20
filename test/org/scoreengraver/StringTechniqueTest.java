package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Technical signs must remain attached to their own note and side. */
final class StringTechniqueTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static List<Glyph> signs(Scene scene) {
        return scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> StringTechnique.isSign(g.code())).toList();
    }

    static void run() throws Exception {
        FingeringTest.run();
        TechniqueSignsTest.run();
        var score = ScoreFiles.read(Path.of("examples/string-techniques.musicxml"));
        var study = Layout.engrave(score, 110);
        var marks = signs(study);
        var expected = List.of(0xe614, 0xe5e5, 0xe624, 0xe631, 0xe614, 0xe612, 0xe610, 0xe5e7,
                0xe625, 0xe630, 0xe633, 0xe632, 0xe620, 0xe628, 0xe623, 0xe626);
        check(marks.stream().map(Glyph::code).toList().equals(expected), "technical sign sequence");
        for (int i = 0; i < marks.size(); i++) {
            Glyph mark = marks.get(i);
            Anchor note = study.anchors().get(i);
            boolean lower = i == 8 || i == 9;
            check(lower ? mark.y() > note.top() + 4 : mark.y() < note.top(), "sign placement " + i);
            if (i == 13 || i == 14)
                check(Math.abs(mark.x() - note.headX()) < .001, "centre-origin technical glyph");
        }

        String note = """
                <note><pitch><step>D</step><octave>5</octave></pitch>
                <duration>1</duration><type>quarter</type><notehead>diamond</notehead>
                <notations><technical>%s</technical></notations></note>
                """;
        String source = "<score-partwise><part><measure>"
                + note.formatted("<harmonic print-object='no'><artificial/></harmonic>")
                + note.formatted("<harmonic print-object='yes'><natural/></harmonic>")
                + note.formatted("<open-string/><harmonic/>")
                + note.formatted("<harmonic/><open-string/><other-technical smufl='unknown'/>")
                + "</measure></part></score-partwise>";
        var diamonds = Layout.engrave(MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), 90);
        check(diamonds.ink().stream().filter(i -> i instanceof Glyph g && g.code() == 0xe0db).count() == 4,
                "diamond heads are independent of harmonic circles");
        check(signs(diamonds).size() == 3 && signs(diamonds).get(0).x() > diamonds.anchors().get(0).x(),
                "hidden and duplicate harmonic circles");

        String nativeSource = """
                <museScore><Score><Staff><Measure><voice>
                <Chord><durationType>quarter</durationType>
                <Articulation><subtype>stringsHarmonic</subtype></Articulation>
                <Articulation><subtype>stringsThumbPosition</subtype></Articulation>
                <Articulation><subtype>pluckedSnapPizzicatoBelow</subtype></Articulation>
                <Articulation><subtype>stringsHalfHarmonic</subtype><visible>0</visible></Articulation>
                <Note><pitch>69</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var root = Xml.parse(new ByteArrayInputStream(nativeSource.getBytes(StandardCharsets.UTF_8)));
        var nativeScene = Layout.engrave(MuseScore.read(root, null), 80);
        var stack = signs(nativeScene);
        check(stack.size() == 3 && stack.get(2).code() == 0xe630, "native direction and visibility");
        check(stack.get(1).y() < stack.get(0).y() - 1.2, "stacked signs keep clearance");
        check(stack.get(2).y() > nativeScene.anchors().get(0).top() + 4, "lower snap pizzicato");
    }
}
