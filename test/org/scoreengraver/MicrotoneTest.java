package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class MicrotoneTest {
    private static ByteArrayInputStream input(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private static List<Integer> signs(Score score) {
        return Layout.pages(score, 115, 160).stream().flatMap(p -> Scene.leaves(p.scene().ink()))
                .filter(Glyph.class::isInstance).map(Glyph.class::cast).filter(Glyph::noteAccidental)
                .map(Glyph::code).toList();
    }

    private static void accidentalSizes() throws Exception {
        String note = "<note>%s<pitch><step>%s</step><alter>1</alter><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type><accidental %s>sharp</accidental></note>";
        String source = "<score-partwise><defaults><appearance><note-size type='cue'>60</note-size>"
                + "<note-size type='large'>140</note-size></appearance></defaults><part><measure>"
                + note.formatted("", "C", "") + note.formatted("", "D", "size='cue'")
                + note.formatted("", "E", "size='large'") + note.formatted("<cue/>", "F", "size='cue'")
                + "</measure></part></score-partwise>";
        var xml = MusicXml.read(input(source));
        var signs = Scene.leaves(Layout.engrave(xml, 90).ink()).filter(op -> op instanceof Glyph g && g.noteAccidental())
                .map(Glyph.class::cast).toList();
        double[] expected = {1, .6, 1.4, .36};
        if (signs.size() != expected.length) throw new AssertionError("Accidental size sign count");
        for (int i = 0; i < expected.length; i++)
            if (Math.abs(signs.get(i).scale() - expected[i]) > 1e-6)
                throw new AssertionError("Accidental scale " + signs);
        String nativeSource = """
                <museScore><Score><Style><smallNoteMag>0.6</smallNoteMag></Style><Staff><Measure><voice>
                <Chord><durationType>quarter</durationType><Note><pitch>61</pitch><tpc>21</tpc>
                <Accidental><subtype>accidentalSharp</subtype><small>1</small><role>1</role></Accidental></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var nativeScore = TestScores.nativeScore(nativeSource);
        var glyph = Scene.leaves(Layout.engrave(nativeScore, 90).ink()).filter(op -> op instanceof Glyph g && g.noteAccidental())
                .map(Glyph.class::cast).findFirst().orElseThrow();
        if (Math.abs(glyph.scale() - .6) > 1e-6)
            throw new AssertionError("Native small accidental");
    }

    private static void alternateSigns() throws Exception {
        String[] names = {"accidentalNarrowReversedFlat", "accidentalWyschnegradsky1TwelfthsSharp",
                "accidentalWyschnegradsky11TwelfthsFlat", "accidentalThreeQuarterTonesSharpBusotti",
                "accidentalQuarterToneFlatPenderecki", "accidentalOneQuarterToneSharpFerneyhough",
                "accidentalThreeQuarterTonesSharpStockhausen"};
        double[] pitches = {-.5, .16667, -1.83333, 1.5, -.5, .5, 1.5};
        int[] codes = {0xe284, 0xe420, 0xe435, 0xe474, 0xe478, 0xe48e, 0xed5a};
        var notes = new StringBuilder("<measure>");
        for (int i = 0; i < names.length; i++) {
            notes.append("<note><pitch><step>C</step><alter>").append(pitches[i])
                    .append("</alter><octave>4</octave></pitch><duration>1</duration><type>quarter</type>")
                    .append("<accidental smufl='").append(names[i]).append("'>other</accidental></note>");
        }
        var score = TestScores.parse(notes.append("</measure>").toString());
        var events = score.staves().get(0).get(0).events();
        if (!signs(score).equals(java.util.Arrays.stream(codes).boxed().toList()))
            throw new AssertionError("Alternative sign glyphs " + signs(score));
        for (int i = 0; i < names.length; i++)
            if (events.get(i).alteration() != pitches[i] || Microtone.glyph(codes[i]).width() <= 0)
                throw new AssertionError("Alternative sign altered an authored pitch");
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Note><pitch>60</pitch><tpc>14</tpc><Accidental><subtype>accidentalWyschnegradsky11TwelfthsFlat</subtype>
                </Accidental><centOffset>-183.27</centOffset></Note></Chord></voice></Measure></Staff></Score></museScore>
                """);
        if (!signs(nativeScore).equals(List.of(0xe435))
                || Math.abs(nativeScore.staves().get(0).get(0).events().get(0).alteration() + 1.8327) > 1e-9)
            throw new AssertionError("Native alternate sign and authored tuning");
        if (!Microtone.spelling(.444).equals("sharp-2"))
            throw new AssertionError("Explicit alternatives changed default spelling");
    }

    private static void nativeStandardVariants() throws Exception {
        String[] types = {"accidentalSharpSharp", "accidentalNaturalSharp", "accidentalNaturalFlat",
                "accidentalTripleSharp", "accidentalTripleFlat"};
        int[] pitches = {62, 61, 59, 63, 57};
        int[] tpcs = {28, 21, 7, 35, -7};
        int[] expected = {0xe269, 0xe268, 0xe267, 0xe265, 0xe266};
        var voice = new StringBuilder("<museScore><Score><Staff><Measure><voice>");
        for (int i = 0; i < types.length; i++) {
            voice.append("<Chord><durationType>quarter</durationType><Note><pitch>").append(pitches[i])
                    .append("</pitch><tpc>").append(tpcs[i]).append("</tpc><Accidental><subtype>")
                    .append(types[i]).append("</subtype><role>1</role></Accidental></Note></Chord>");
        }
        var score = TestScores.nativeScore(voice.append("</voice></Measure></Staff></Score></museScore>").toString());
        if (!signs(score).equals(java.util.Arrays.stream(expected).boxed().toList()))
            throw new AssertionError("Native standard sign variants " + signs(score));
        var events = score.staves().get(0).get(0).events();
        for (int i = 0; i < events.size(); i++)
            if (events.get(i).alteration() != pitches[i] - 60)
                throw new AssertionError("Native standard sign variant changed sounding pitch");
    }

    private static double[] accidentalPosition(Score score) {
        var scene = Layout.engrave(score, 80);
        var glyphs = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
        var sign = glyphs.stream().filter(g -> g.noteAccidental() && g.code() == 0xe262).findFirst().orElseThrow();
        var head = glyphs.stream().filter(g -> Notehead.radius(g.code()) > 0).findFirst().orElseThrow();
        return new double[]{sign.x() - head.x(), sign.y() - head.y(),
                Chord.plan(score.staves().get(0).get(0)).get(0).before()};
    }

    private static void accidentalOffsets() throws Exception {
        String xml = """
                <measure><note><pitch><step>C</step><alter>1</alter><octave>4</octave></pitch><duration>1</duration>
                <type>quarter</type><accidental %s>sharp</accidental></note></measure>
                """;
        var baseline = accidentalPosition(TestScores.parse(xml.formatted("")));
        var shifted = accidentalPosition(TestScores.parse(xml.formatted("relative-x='-12' relative-y='-8'")));
        if (Math.abs(shifted[0] - baseline[0] + 1.2) > 1e-9 || Math.abs(shifted[1] - baseline[1] - .8) > 1e-9
                || Math.abs(shifted[2] - baseline[2] - 1.2) > 1e-9)
            throw new AssertionError("Accidental offset or horizontal reservation");
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Note><pitch>61</pitch><tpc>21</tpc><Accidental><subtype>accidentalSharp</subtype>
                <offset x="-1.2" y="0.8"/></Accidental></Note></Chord></voice></Measure></Staff></Score></museScore>
                """);
        var nativePosition = accidentalPosition(nativeScore);
        if (Math.abs(nativePosition[0] - shifted[0]) > 1e-9 || Math.abs(nativePosition[1] - shifted[1]) > 1e-9)
            throw new AssertionError("Native accidental offset");
    }

    static void run() throws Exception {
        accidentalSizes();
        alternateSigns();
        nativeStandardVariants();
        accidentalOffsets();
        var study = ScoreFiles.read(Path.of("examples/microtones.musicxml"));
        var expected = List.of(0xe262, 0xe261, 0xe260, 0xe263, 0xe269, 0xe264, 0xe268, 0xe267,
                0xe280, 0xe282, 0xe281, 0xe283, 0xe275, 0xe274, 0xe273, 0xe272, 0xe271, 0xe270,
                0xe277, 0xe276, 0xe279, 0xe278, 0xe27b, 0xe27a, 0xe265, 0xe266,
                0xe446, 0xe447, 0xe442, 0xe440, 0xe450, 0xe451, 0xe452, 0xe453,
                0xe454, 0xe455, 0xe456, 0xe457, 0xe461, 0xe460);
        if (!signs(study).equals(expected)) throw new AssertionError("Written accidentals " + signs(study));
        var events = study.staves().get(0).stream().flatMap(bar -> bar.events().stream()).toList();
        if (events.get(26).alteration() != .56 || events.get(30).alteration() != .222 || events.get(39).alteration() != -.67)
            throw new AssertionError("Explicit alterations must not be quantized");

        String pitch = "<note><pitch><step>F</step><alter>%s</alter><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type>%s</note>";
        String key = "<attributes><key><key-step>F</key-step><key-alter>0.3333</key-alter>"
                + "<key-accidental>sori</key-accidental></key></attributes>";
        var score = MusicXml.read(input("<score-partwise><part><measure>" + key + pitch.formatted("0.3333", "")
                + pitch.formatted("0", "") + pitch.formatted("0.3333", "") + pitch.formatted("0.3333", "")
                + "</measure></part></score-partwise>"));
        var keyStep = score.staves().get(0).get(0).opening().key().steps().get(0);
        if (keyStep.alteration() != .3333 || keyStep.glyph() != 0xe461 || !signs(score).equals(List.of(0xe261, 0xe461)))
            throw new AssertionError("Microtonal key and cancellation " + signs(score));
        var refined = TestScores.parse("""
                <measure><attributes><key><key-step>C</key-step><key-alter>0.5</key-alter>
                <key-accidental smufl="accidentalQuarterToneSharpArrowDown">quarter-sharp</key-accidental>
                </key></attributes><note><pitch><step>F</step><alter>0.5</alter><octave>4</octave></pitch>
                <duration>1</duration><type>quarter</type>
                <accidental smufl="accidentalQuarterToneSharpArrowDown">quarter-sharp</accidental>
                <notations><ornaments><turn/><accidental-mark smufl="accidentalQuarterToneFlatNaturalArrowDown">
                quarter-flat</accidental-mark></ornaments></notations></note>
                <note><pitch><step>G</step><alter>2</alter><octave>4</octave></pitch><duration>1</duration>
                <type>quarter</type><accidental smufl="accidentalSharpSharp">double-sharp</accidental></note>
                </measure>
                """);
        var refinedBar = refined.staves().get(0).get(0);
        if (refinedBar.opening().key().steps().get(0).glyph() != 0xe275
                || refinedBar.events().get(0).alteration() != .5
                || refinedBar.events().get(1).alteration() != 2
                || !signs(refined).containsAll(List.of(0xe275, 0xe273, 0xe269)))
            throw new AssertionError("SMuFL accidentals retain exact glyphs and authored pitches " + signs(refined));

        String nativeXml = """
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Note><pitch>60</pitch><tpc>14</tpc><Accidental><subtype>accidentalKoron</subtype></Accidental>
                <centOffset>-66.42</centOffset></Note></Chord><Chord><durationType>quarter</durationType>
                <Note><pitch>60</pitch><tpc>14</tpc><Accidental><subtype>accidental2CommaSharp</subtype></Accidental>
                </Note></Chord></voice></Measure></Staff></Score></museScore>""";
        var nativeScore = MuseScore.read(Xml.parse(input(nativeXml)), null);
        var notes = nativeScore.staves().get(0).get(0).events();
        if (Math.abs(notes.get(0).alteration() + .6642) > 1e-8 || Math.abs(notes.get(1).alteration() - .444) > 1e-8
                || !signs(nativeScore).equals(List.of(0xe460, 0xe451))) throw new AssertionError("Native sign and cent offset");

        var lanes = new Accidentals.Columns();
        double top = lanes.place(0, Accidental.explicit("sharp-down"), 0);
        double bottom = lanes.place(3, Accidental.explicit("flat-up"), 0);
        if (top - bottom < 1.16) throw new AssertionError("Overlapping accidental arrows");
    }
}
