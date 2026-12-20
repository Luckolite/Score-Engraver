package org.scoreengraver;

import java.util.List;
import org.scoreengraver.Scene.Glyph;
import org.scoreengraver.Scene.Line;
import static org.scoreengraver.TestScores.check;

final class NoteColorTest {
    private NoteColorTest() {}

    static void run() throws Exception {
        String bar = """
                <measure>
                  <note color="#80FF0000"><pitch><step>G</step><alter>1</alter><octave>4</octave></pitch>
                    <duration>1</duration><type>quarter</type><dot/><dot color="#880099"/>
                    <accidental color="#008888">sharp</accidental><stem>up</stem>
                    <notehead color="#0000FF">normal</notehead></note>
                  <note color="#112244"><pitch><step>A</step><octave>4</octave></pitch>
                    <duration>1</duration><type>quarter</type><stem color="#009900">up</stem></note>
                  <note color="#1199DD"><rest/><duration>1</duration><type>quarter</type></note>
                  <note color="#12345X"><pitch><step>B</step><octave>4</octave></pitch>
                    <duration>1</duration><type>quarter</type></note>
                </measure>
                """;
        var score = TestScores.parse(bar);
        var events = score.staves().get(0).get(0).events();
        check(events.get(3).style().colors() == NoteColors.DEFAULT, "Invalid colors should use the default");
        var scene = Layout.engrave(score, 90);
        var plain = Layout.engrave(TestScores.parse(bar.replaceAll(" color=\\\"#[^\\\"]+\\\"", "")), 90);
        check(plain.anchors().equals(scene.anchors()), "Color must not change musical timing or placement");
        var glyphs = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
        check(glyphs.stream().filter(g -> Notehead.radius(g.code()) > 0).map(Glyph::argb).toList()
                .equals(List.of(0xff0000ff, 0xff112244, NoteColors.BLACK)), "XML head color and override");
        check(glyphs.stream().filter(g -> g.code() == 0xe1e7).map(Glyph::argb).toList()
                .equals(List.of(NoteColors.BLACK, 0xff880099)), "Independent dot colors");
        check(glyphs.stream().anyMatch(g -> g.noteAccidental() && g.argb() == 0xff008888)
                && glyphs.stream().anyMatch(g -> g.code() == 0xe4e5 && g.argb() == 0xff1199dd), "Rest and accidental colors");
        var stems = Scene.leaves(scene.ink()).filter(Line.class::isInstance).map(Line.class::cast).filter(Line::stem).toList();
        check(stems.stream().map(Line::argb).toList().equals(List.of(0x80ff0000, 0xff009900, NoteColors.BLACK)),
                "Stem override and fallback");
        var svg = Svg.render(scene, new byte[0]);
        check(svg.contains("fill='#0000ff'") && svg.contains("color='#ff0000' opacity='0.50196")
                && svg.contains("stroke='currentColor'"), "SVG color and alpha");
        var pdf = new PdfDrawing(new java.awt.Font("Serif", 0, 12));
        String lines = pdf.page(new Scene(100, 100, List.of(stems.get(0), stems.get(2)), List.of()), 1);
        check(lines.contains("1 0 0 RG /A128 gs") && pdf.colors().contains("/CA 0.50196"),
                "Translucent PDF strokes");

        var tab = TestScores.parse("""
                <measure><attributes><clef><sign>TAB</sign></clef></attributes>
                <note color="#0000AA"><pitch><step>E</step><octave>5</octave></pitch>
                  <duration>1</duration><type>quarter</type>
                  <notations><technical><string>1</string><fret>12</fret></technical></notations></note>
                </measure>
                """);
        check(Scene.leaves(Layout.engrave(tab, 90).ink()).anyMatch(e -> e instanceof Scene.TabNumber t
                && t.argb() == 0xff0000aa && t.fret() == 12), "TAB fret color");

        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                  <Chord><durationType>quarter</durationType><dots>1</dots>
                    <Stem><color r="0" g="153" b="0"/></Stem><Note>
                    <pitch>67</pitch><color r="0" g="0" b="255" a="128"/>
                    <NoteDot><color r="136" g="0" b="153"/></NoteDot></Note></Chord>
                  <Rest><durationType>quarter</durationType><color r="17" g="153" b="221"/></Rest>
                </voice></Measure></Staff></Score></museScore>
                """);
        var nativeScene = Layout.engrave(nativeScore, 90);
        var colors = Scene.leaves(nativeScene.ink()).filter(Glyph.class::isInstance)
                .map(Glyph.class::cast).map(Glyph::argb).toList();
        check(colors.containsAll(List.of(0x800000ff, 0xff880099, 0xff1199dd)), "Native note, dot and rest colors");
        check(nativeScene.ink().stream().anyMatch(e -> e instanceof Line l && l.stem() && l.argb() == 0xff009900),
                "Native stem color");
    }
}
