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

    private static void styledTechniques() throws Exception {
        String xml = """
                <measure><direction placement="above"><direction-type>
                <other-direction smufl="pictXylTenor" color="#0C243C" font-size="x-large"/>
                </direction-type></direction>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><technical><down-bow color="#804080C0" font-size="xx-large"/>
                <other-technical smufl="stringsThumbPosition" color="#FF0000" font-size="small"/></technical>
                <other-notation type="single" smufl="stringsMuteOn" color="#105010" font-size="x-small"/>
                </notations></note></measure>
                """;
        var score = TestScores.parse(xml);
        var colored = Scene.leaves(Layout.engrave(score, 90).ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.argb() != NoteColors.BLACK).toList();
        if (!colored.stream().map(Glyph::code).toList().containsAll(List.of(0xe610, 0xe624, 0xe616, 0xe6a2)))
            throw new AssertionError("Styled technical/instrument symbols " + colored);
        int[] codes = {0xe610, 0xe624, 0xe616, 0xe6a2};
        int[] colors = {0x804080c0, 0xffff0000, 0xff105010, 0xff0c243c};
        double[] scales = {2, 8.0 / 9, .75, .78 * 1.5};
        for (int i = 0; i < codes.length; i++) {
            int code = codes[i];
            var sign = colored.stream().filter(g -> g.code() == code).findFirst().orElseThrow();
            check(sign.argb() == colors[i] && Math.abs(sign.scale() - scales[i]) < 1e-9, "Authored symbol appearance");
        }
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Articulation><subtype>stringsThumbPosition</subtype><color r="200" g="20" b="30"/></Articulation>
                <Articulation><subtype>stringsDownBow</subtype><color r="15" g="30" b="45"/></Articulation>
                <Articulation><subtype>stringsOpenString</subtype><color r="45" g="30" b="15"/></Articulation>
                <Note><pitch>69</pitch><Symbol><name>stringsMuteOn</name><color r="12" g="34" b="56"/></Symbol></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """);
        var nativeSigns = signs(Layout.engrave(nativeScore, 90));
        check(nativeSigns.stream().map(Glyph::argb).toList().equals(List.of(0xffc8141e, 0xff0f1e2d, 0xff2d1e0f, 0xff0c2238)),
                "Native technical symbol colors");
    }

    private static void positionedTechniques() throws Exception {
        String note = """
                <measure><note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><technical><down-bow %s placement="above"/></technical></notations></note></measure>
                """;
        var normal = signs(Layout.engrave(TestScores.parse(note.formatted("")), 90)).get(0);
        var displaced = signs(Layout.engrave(TestScores.parse(note.formatted("relative-x='8' relative-y='12'")), 90)).get(0);
        check(Math.abs(displaced.x() - normal.x() - .8) < 1e-9 && Math.abs(displaced.y() - normal.y() + 1.2) < 1e-9,
                "MusicXML technical offsets");
        var absoluteScore = TestScores.parse(note.formatted("default-y='100'"));
        var absoluteScene = Layout.engrave(absoluteScore, 90);
        var absolute = signs(absoluteScene).get(0);
        check(Math.abs(absolute.y() - absoluteScene.anchors().get(0).top() + 10) < 1e-9,
                "MusicXML absolute technical staff anchor");
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Articulation><subtype>stringsDownBow</subtype><direction>up</direction>
                <offset x=".8" y="-1.2"/></Articulation><Note><pitch>69</pitch></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """);
        var nativeMark = signs(Layout.engrave(nativeScore, 90)).get(0);
        check(Math.abs(nativeMark.x() - displaced.x()) < 1e-9 && Math.abs(nativeMark.y() - displaced.y()) < 1e-9,
                "Native technical offsets");
        String direction = """
                <measure><note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
                <direction placement="above"><direction-type>
                <other-direction smufl="pictXylTenor" %s/>
                </direction-type></direction><note><pitch><step>A</step><octave>4</octave></pitch>
                <duration>1</duration><type>quarter</type></note></measure>
                """;
        var first = signs(Layout.engrave(TestScores.parse(direction.formatted("")), 90)).get(0);
        var second = signs(Layout.engrave(TestScores.parse(direction.formatted("relative-x='8' relative-y='12'")), 90)).get(0);
        check(Math.abs(second.x() - first.x() - .8) < 1e-9 && Math.abs(second.y() - first.y() + 1.2) < 1e-9,
                "Authored instrument symbol offsets " + first + " to " + second);
    }

    static void run() throws Exception {
        styledTechniques();
        positionedTechniques();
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

        var harmonics = new StringBuilder();
        for (String kind : List.of("natural", "artificial")) {
            for (String role : List.of("", "<base-pitch/>", "<touching-pitch/>", "<sounding-pitch/>"))
                harmonics.append(note.formatted("<harmonic><" + kind + "/>" + role + "</harmonic>"));
        }
        var kinds = Layout.engrave(TestScores.parse("<measure>" + harmonics + "</measure>"), 90);
        check(signs(kinds).size() == 4, "only natural harmonics use the open circle");
        check(kinds.ink().stream().filter(i -> i instanceof Glyph g && g.code() == 0xe0db).count() == 8,
                "artificial harmonic noteheads remain authored independently");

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
