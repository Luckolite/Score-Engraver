package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

final class SlashTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static long stems(Scene scene) {
        return scene.ink().stream().filter(i -> i instanceof Scene.Line l && l.stem()).count();
    }

    static void run() throws Exception {
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>eighth</type></note>";
        String hidden = note.replace("</note>", "<stem>none</stem></note>");
        String start = "<attributes><measure-style><slash type='start' use-stems='%s'/></measure-style></attributes>";
        String stop = "<attributes><measure-style><slash type='stop'/></measure-style></attributes>";
        String second = note.replace("<note>", "<note><chord/>").replace(">C<", ">G<");
        for (String use : new String[]{"yes", "no"}) {
            String xml = "<score-partwise><part><measure><attributes><divisions>2</divisions></attributes>"
                    + start.formatted(use) + note + second + note + "</measure><measure>" + note
                    + "<note><rest/><duration>1</duration><type>eighth</type></note></measure><measure>"
                    + stop + hidden.repeat(2) + note.repeat(2) + "</measure></part></score-partwise>";
            var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            var scene = Layout.engrave(score, 120);
            var chord = score.staves().get(0).get(0).events();
            check(chord.get(0).step() == 28 && chord.get(1).step() == 32 && !chord.get(1).visible()
                    && chord.get(0).duration().equals(new Score.Time(1, 2)), "slash preserves pitch and duration");
            check(scene.anchors().size() == 9 && scene.ink().stream().filter(i -> i instanceof Scene.Glyph g
                    && g.code() == 0xe101).count() == 3, "one slash per chord across the barline");
            var first = scene.anchors().get(0);
            check(first.y() == first.top() + 2, "slash centered on staff");
            check(stems(scene) == (use.equals("yes") ? 5 : 2), "slash stems and ordinary stem suppression");
            check(scene.ink().stream().filter(Scene.Beam.class::isInstance).count() == (use.equals("yes") ? 2 : 1),
                    "stemless chords break beams");
        }
        String xml = """
                <museScore><Score><Staff id="1"><Measure><voice><Chord><durationType>eighth</durationType>
                <noStem>1</noStem><Note><pitch>60</pitch><tpc>14</tpc><head>slash</head>
                <fixed>1</fixed><fixedLine>3</fixedLine></Note></Chord></voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.engrave(score, 120);
        var anchor = scene.anchors().get(0);
        check(anchor.y() == anchor.top() + 1.5 && stems(scene) == 0, "native fixed line and stem suppression");
        check(scene.ink().stream().noneMatch(i -> i instanceof Scene.Glyph g && g.code() >= 0xe240
                && g.code() <= 0xe24f), "no detached flag");
    }
}
