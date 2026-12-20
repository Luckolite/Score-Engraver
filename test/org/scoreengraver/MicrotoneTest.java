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

    static void run() throws Exception {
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
