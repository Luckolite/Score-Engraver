package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class ClefDisplayTest {
    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        tabHeaders();
        Score xml = ScoreFiles.read(Path.of("examples/clef-registers.musicxml"));
        expect(xml, List.of(0xe054, 0xe051, 0xe063, 0xe066, 0xe05d, 0xe050, 0xe062, 0xe062),
                List.of(44, 16, 4, 32, 17, 32, 20, 16));

        StringBuilder nativeXml = new StringBuilder("<museScore><Score><Staff id='1'>");
        for (String type : List.of("G15ma", "G15mb", "F15mb", "F15ma", "G1", "F3", "F5"))
            nativeXml.append("<Measure><voice><Clef><concertClefType>").append(type)
                    .append("</concertClefType></Clef><Rest><durationType>measure</durationType></Rest></voice></Measure>");
        nativeXml.append("</Staff></Score></museScore>");
        expect(MuseScore.read(Xml.parse(stream(nativeXml.toString())), null),
                List.of(0xe054, 0xe051, 0xe063, 0xe066, 0xe050, 0xe062, 0xe062),
                List.of(44, 16, 4, 32, 32, 20, 16));

        String notes = "<note><pitch><step>F</step><alter>1</alter><octave>3</octave></pitch>"
                + "<duration>4</duration><type>whole</type></note>";
        String hidden = "<score-partwise><part><measure><attributes>"
                + "<key print-object='no'><fifths>1</fifths></key>"
                + "<clef print-object='no'><sign>F</sign></clef></attributes>" + notes
                + "</measure><measure><print new-system='yes'/>" + notes + "</measure></part></score-partwise>";
        expectHidden(MusicXml.read(Xml.parse(stream(hidden))));
        String nativeHidden = """
                <museScore><Score><Staff id="1"><Measure><voice>
                <Clef><concertClefType>F</concertClefType><visible>0</visible></Clef>
                <KeySig><concertKey>1</concertKey><visible>0</visible></KeySig>
                <Chord><durationType>whole</durationType><Note><pitch>54</pitch><tpc>20</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        expectHidden(MuseScore.read(Xml.parse(stream(nativeHidden)), null));

        Score none = MusicXml.read(Xml.parse(stream(hidden.replace("<sign>F</sign>", "<sign>none</sign>")
                .replace("<clef print-object='no'>", "<clef>"))));
        var clef = none.staves().get(0).get(0).opening().clef();
        if (!clef.hidden() || clef.bottomStep() != 30) throw new AssertionError("Legacy none needs hidden treble");
    }

    private static void tabHeaders() throws Exception {
        String note = "<note><pitch><step>G</step><octave>3</octave></pitch><duration>4</duration>"
                + "<type>whole</type><notations><technical><string>3</string><fret>0</fret></technical></notations></note>";
        for (String print : List.of("", " print-object='yes'", " print-object='no'")) {
            String xml = "<score-partwise><part><measure><attributes><clef" + print + "><sign>TAB</sign></clef>"
                    + "</attributes>" + note + "</measure><measure><print new-system='yes'/>"
                    + note + "</measure></part></score-partwise>";
            Score score = MusicXml.read(Xml.parse(stream(xml)));
            Scene scene = Layout.engrave(score, 100);
            expectTab(scene, print.isEmpty() ? 1 : print.contains("yes") ? 2 : 0);
            if (scene.anchors().size() != 2 || scene.anchors().stream().anyMatch(a -> Math.abs(a.y() - a.top() - 3) > .001))
                throw new AssertionError("TAB clef visibility changed string placement");
        }
        String rest = "<Rest><durationType>measure</durationType></Rest>";
        for (int firstOnly : List.of(0, 1)) {
            String xml = "<museScore><Score><Style><hideTabClefAfterFirst>" + firstOnly
                    + "</hideTabClefAfterFirst></Style><Staff id='1'><Measure><voice>"
                    + "<Clef><concertClefType>TAB</concertClefType></Clef>" + rest
                    + "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>"
                    + rest + "</voice></Measure></Staff></Score></museScore>";
            expectTab(Layout.engrave(MuseScore.read(Xml.parse(stream(xml)), null), 100), 2 - firstOnly);
        }
    }

    private static void expectTab(Scene scene, int expected) {
        long count = scene.ink().stream().filter(ink -> ink instanceof Glyph g && g.code() == 0xe06d).count();
        if (count != expected) throw new AssertionError("Expected " + expected + " TAB clefs, got " + count);
    }

    private static ByteArrayInputStream stream(String xml) {
        return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
    }

    private static void expectHidden(Score score) {
        for (var bar : score.staves().get(0)) {
            var signature = bar.opening();
            if (signature.clef().bottomStep() != 18 || signature.fifths() != 1)
                throw new AssertionError("Hidden signature lost its pitch defaults");
        }
        for (Ink ink : Layout.engrave(score, 105).ink())
            if (ink instanceof Glyph g && (g.clefWidth() > 0 || g.code() == 0xe262))
                throw new AssertionError("Hidden signature leaked into engraving " + g);
    }

    private static void expect(Score score, List<Integer> glyphs, List<Integer> steps) {
        var clefs = score.staves().get(0).stream().map(b -> b.opening().clef()).toList();
        if (!clefs.stream().map(Score.Clef::glyph).toList().equals(glyphs)
                || !clefs.stream().map(Score.Clef::bottomStep).toList().equals(steps))
            throw new AssertionError("Incorrect clef signs or staff positions " + clefs);
        var drawn = Layout.engrave(score, 230).ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.clefWidth() > 0).map(Glyph::code).toList();
        if (!drawn.equals(glyphs)) throw new AssertionError("Missing or misplaced clef " + drawn);
    }
}
