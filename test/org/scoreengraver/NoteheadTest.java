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
}
