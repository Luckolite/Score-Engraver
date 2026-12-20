package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Scene.Glyph;

/** Written shape notes share a pitch and duration model with ordinary notes. */
final class NoteheadTest {
    private NoteheadTest() {}

    private static Scene render(String part) throws Exception {
        var score = MusicXml.read(new ByteArrayInputStream(part.getBytes(StandardCharsets.UTF_8)));
        if (!score.staves().get(0).get(0).events().get(1).onset().equals(new Score.Time(1, 1)))
            throw new AssertionError("Unexpected attack time");
        return Layout.engrave(score, 90);
    }

    static void run() throws Exception {
        namedHeads();
        shapeSchemes();
        headTypes();
        longValues();
        NoteColorTest.run();
        String[] names = {"do", "re", "mi", "fa", "fa up", "so", "la", "ti", "circle dot", "circled",
                "arrow up", "arrow down", "left triangle"};
        int[] filled = {0xe1bb, 0xe1bd, 0xe1b9, 0xe1b5, 0xe1b7, 0xe1b1, 0xe1b3, 0xe1bf, 0xe115, 0xe0e4,
                0xe0f0, 0xe0f4, 0xe0c0};
        for (int i = 0; i < names.length; i++) {
            Notehead head = Notehead.musicXml(names[i]);
            if (head.glyph(4) != filled[i] || Notehead.radius(head.glyph(2)) <= 0
                    || Notehead.radius(head.glyph(1)) <= 0) throw new AssertionError(names[i]);
        }
        if (Notehead.parse("sol") != Notehead.SOL || Notehead.parse("diamond-old").glyph(4) != 0xe0e2)
            throw new AssertionError("Native shape aliases");

        String part = """
                <score-partwise><part><measure>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>
                  <type>quarter</type><notehead>%s</notehead></note>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
                </measure></part></score-partwise>
                """;
        Scene visible = render(part.formatted("normal"));
        Scene hidden = render(part.formatted("none"));
        if (!visible.anchors().equals(hidden.anchors()) || hidden.anchors().size() != 2
                || hidden.ink().stream().filter(op -> op instanceof Scene.Line l && l.stem()).count() != 2
                || hidden.ink().stream().filter(op -> op instanceof Glyph g && Notehead.radius(g.code()) > 0).count() != 1)
            throw new AssertionError("Omitting a notehead must preserve stems and attack positions");

        String chord = """
                <Chord><durationType>quarter</durationType><StemDirection>%s</StemDirection>
                <Note><head>fa</head><pitch>67</pitch></Note></Chord>
                """;
        String xml = "<museScore><Score><Staff><Measure><voice>" + chord.formatted("up")
                + chord.formatted("down") + "</voice></Measure></Staff></Score></museScore>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var codes = Layout.engrave(score, 90).ink().stream().filter(Glyph.class::isInstance)
                .map(Glyph.class::cast).map(Glyph::code).filter(c -> Notehead.radius(c) > 0).toList();
        if (!codes.equals(List.of(0xe1b7, 0xe1b5))) throw new AssertionError("Stem-dependent fa: " + codes);
    }

    private static void namedHeads() throws Exception {
        String[] blocks = {"Do Re Mi Fa So La Ti Si", "Ab A A# Bb B B# Cb C C# Db D D# Eb E E# Fb F F# Gb G G# H H#",
                "Di Ri Ra Me Fi Se Li Le Te"};
        int[] starts = {0xe150, 0xe168, 0xeee0};
        String note = "<note><pitch><step>B</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type>%s<notehead-text><display-text>%s</display-text>%s</notehead-text></note>";
        for (int block = 0; block < blocks.length; block++) {
            String[] labels = blocks[block].split(" ");
            for (int i = 0; i < labels.length; i++) {
                var score = TestScores.parse("<measure>" + note.formatted("", labels[i], "") + "</measure>");
                var head = score.staves().get(0).get(0).events().get(0).style().head();
                for (int j = 0; j < 3; j++) {
                    int code = head.glyph(1 << j);
                    if (code != starts[block] + j * labels.length + i || Notehead.radius(code) <= 0
                            || Notehead.backing(code) != 0xe1ad + j)
                        throw new AssertionError("Named head " + labels[i] + " duration " + (1 << j));
                }
            }
        }
        var control = TestScores.parse("<measure>" + note.formatted("", "B", "<accidental-text>flat</accidental-text>")
                + note.formatted("<notehead>none</notehead>", "C", "") + note.formatted("<notehead>do</notehead>", "Re", "")
                + note.formatted("", "unknown", "") + "</measure>");
        var heads = control.staves().get(0).get(0).events().stream().map(e -> e.style().head()).toList();
        if (!heads.equals(List.of(Notehead.NAME_B_FLAT, Notehead.NONE, Notehead.DO, Notehead.NORMAL)))
            throw new AssertionError("Named and shaped heads " + heads);
        var scene = Layout.engrave(control, 90);
        var svg = Svg.render(scene, new byte[0]);
        if (svg.split("aria-hidden='true'").length != 2 || svg.split("data-head-radius=").length != 4)
            throw new AssertionError("The backing must not duplicate a note");

        String lower = note.formatted("", "B", "");
        String upper = lower.replace("<note>", "<note><chord/>").replace(">B<", ">D<").replace(">4<", ">5<");
        var thirds = Layout.engrave(TestScores.parse("<measure>" + lower + upper + "</measure>"), 90);
        if (thirds.ink().stream().filter(e -> e instanceof Glyph g && Notehead.backing(g.code()) != 0
                && g.verticalScale() < .9).count() != 2) throw new AssertionError("Named chord clearance");

        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>70</pitch><tpc>12</tpc>"
                + "<headScheme>%s</headScheme></Note></Chord>";
        var nativeScore = TestScores.nativeScore("<museScore><Score><Staff><Measure><voice>"
                + chord.formatted("name-pitch") + chord.formatted("name-pitch-german") + chord.formatted("solfege-fixed")
                + chord.formatted("solfege-movable") + "</voice></Measure><Measure><voice>"
                + "<KeySig><accidental>1</accidental></KeySig>" + chord.formatted("solfege-movable")
                + "</voice></Measure></Staff></Score></museScore>");
        var nativeHeads = nativeScore.staves().get(0).stream().flatMap(bar -> bar.events().stream())
                .map(e -> e.style().head()).toList();
        if (!nativeHeads.equals(List.of(Notehead.NAME_B_FLAT, Notehead.NAME_B, Notehead.NAME_SI,
                Notehead.NAME_TE, Notehead.NAME_ME))) throw new AssertionError("Native spelling " + nativeHeads);
    }

    private static void headTypes() throws Exception {
        String bar = """
                <measure><attributes><time><beats>4</beats><beat-type>2</beat-type></time></attributes>
                <note><pitch><step>C</step><octave>5</octave></pitch><duration>8</duration>
                  <type>breve</type><notehead>diamond</notehead></note></measure>
                <measure><note><rest/><duration>8</duration><type>breve</type></note></measure>
                <measure><note><pitch><step>G</step><octave>4</octave></pitch><duration>8</duration></note></measure>
                <measure>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>2</duration><type>half</type>
                  <notehead filled="yes">normal</notehead></note>
                <note><pitch><step>B</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                  <notehead filled="no">normal</notehead></note>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                  <notehead filled="no">triangle</notehead></note></measure>
                """;
        var score = TestScores.parse(bar);
        var scene = Layout.engrave(score, 130);
        var glyphs = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.rest() || Notehead.radius(g.code()) > 0).map(Glyph::code).toList();
        if (!glyphs.equals(List.of(0xe0d7, 0xe4e2, 0xe0a0, 0xe0a4, 0xe0a3, 0xe0bc)))
            throw new AssertionError("Double-whole or fill override " + glyphs);
        if (Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.stem()).count() != 3
                || !score.staves().get(0).get(3).events().get(1).onset().equals(new Score.Time(2, 1)))
            throw new AssertionError("Visual overrides changed stems or onset");
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>67</pitch>"
                + "<headType>%s</headType></Note></Chord>";
        var mscx = TestScores.nativeScore("<museScore><Score><Staff><Measure><voice>" + note.formatted("breve")
                + note.formatted("whole") + note.formatted("half") + note.formatted("quarter")
                + "</voice></Measure><Measure><voice><Chord><durationType>breve</durationType><dots>1</dots>"
                + "<Note><pitch>67</pitch></Note></Chord></voice></Measure></Staff></Score></museScore>");
        var painted = Layout.engrave(mscx, 130);
        var printed = Scene.leaves(painted.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> Notehead.radius(g.code()) > 0).map(Glyph::code).toList();
        if (!printed.equals(List.of(0xe0a0, 0xe0a2, 0xe0a3, 0xe0a4, 0xe0a0))
                || !mscx.staves().get(0).get(1).events().get(0).duration().equals(new Score.Time(12, 1))
                || Scene.leaves(painted.ink()).filter(op -> op instanceof Scene.Line l && l.stem()).count() != 4)
            throw new AssertionError("Native head types " + printed);
    }

    private static void shapeSchemes() throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch>%s</Note></Chord>";
        var inherited = TestScores.nativeScore("<museScore><Score><Part><Staff id='1'><StaffType group='pitched'>"
                + "<noteheadScheme>shape-7-funk</noteheadScheme></StaffType></Staff></Part><Staff id='1'><Measure><voice>"
                + chord.formatted("") + chord.formatted("<head>diamond</head><headScheme>auto</headScheme>")
                + chord.formatted("<head>diamond</head><headScheme>normal</headScheme>")
                + chord.formatted("<headScheme>name-pitch</headScheme>") + "</voice></Measure></Staff></Score></museScore>");
        var heads = inherited.staves().get(0).get(0).events().stream().map(e -> e.style().head()).toList();
        if (!heads.equals(List.of(Notehead.MOON_LEFT, Notehead.MOON_LEFT, Notehead.DIAMOND, Notehead.NAME_C)))
            throw new AssertionError("Staff scheme and overrides " + heads);

        String[] names = {"shape-4", "shape-7-aikin", "shape-7-funk", "shape-7-walker"};
        int[][] expected = {
                {0xe1b5, 0xe1b1, 0xe1b3, 0xe1b5, 0xe1b1, 0xe1b3, 0xe1b9},
                {0xe1bb, 0xe1bd, 0xe1b9, 0xe1b5, 0xe1b1, 0xe1b3, 0xe1bf},
                {0xe1c7, 0xe1c5, 0xe1b9, 0xe1b5, 0xe1b1, 0xe1b3, 0xe1cb},
                {0xe1c1, 0xe1c3, 0xe1b9, 0xe1b5, 0xe1b1, 0xe1b3, 0xe1c9}
        };
        // G major with a lowered third. Written degree still controls the shape.
        int[] pitches = {67, 69, 70, 72, 74, 76, 78}, tpc = {15, 17, 12, 14, 16, 18, 20};
        for (int i = 0; i < names.length; i++) {
            var xml = new StringBuilder("<museScore><Score><Staff><Measure><voice><KeySig><accidental>1</accidental></KeySig>");
            for (int j = 0; j < pitches.length; j++) {
                xml.append("<Chord><durationType>eighth</durationType><Note><pitch>").append(pitches[j])
                        .append("</pitch><tpc>").append(tpc[j]).append("</tpc><headScheme>").append(names[i])
                        .append("</headScheme></Note></Chord>");
            }
            var score = TestScores.nativeScore(xml.append("</voice></Measure></Staff></Score></museScore>").toString());
            var events = score.staves().get(0).get(0).events();
            for (int j = 0; j < pitches.length; j++) {
                var head = events.get(j).style().head();
                if (head.glyph(4) != expected[i][j] || head.glyph(2) != expected[i][j] - 1
                        || Notehead.radius(head.glyph(2)) <= 0 || Notehead.radius(head.glyph(4)) <= 0)
                    throw new AssertionError(names[i] + " degree " + (j + 1));
            }
        }
    }

    private static void longValues() throws Exception {
        String pitch = "<pitch><step>B</step><octave>4</octave></pitch>";
        for (String type : List.of("long", "maxima")) {
            boolean maxima = type.equals("maxima");
            int length = maxima ? 32 : 16;
            String bar = "<measure><attributes><time><beats>" + length / 4 + "</beats><beat-type>1</beat-type>"
                    + "</time></attributes><note>%s<duration>" + length + "</duration><type>" + type + "</type></note></measure>";
            var score = TestScores.parse(bar.formatted(pitch) + bar.formatted("<rest/>")
                    + bar.formatted(pitch).replace("<type>" + type + "</type>", ""));
            int head = maxima ? 0xe933 : 0xe0a0;
            var ink = Layout.engrave(score, 110).ink();
            var glyphs = Scene.leaves(ink).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                    .filter(g -> g.rest() || Notehead.radius(g.code()) > 0).map(Glyph::code).toList();
            if (!glyphs.equals(List.of(head, maxima ? 0xe4e0 : 0xe4e1, head))
                    || Scene.leaves(ink).filter(e -> e instanceof Scene.Line l && l.stem()).count() != 2)
                throw new AssertionError(type + " note and rest " + glyphs);
        }
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                  <Chord><durationType>long</durationType><dots>1</dots><Note><pitch>71</pitch></Note></Chord>
                  <Rest><durationType>long</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """);
        var notes = nativeScore.staves().get(0).get(0).events();
        if (!notes.get(1).onset().equals(new Score.Time(24, 1)) || !notes.get(1).duration().equals(new Score.Time(16, 1)))
            throw new AssertionError("Native dotted longa timing");
    }
}
