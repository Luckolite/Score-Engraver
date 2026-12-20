package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.SlideStyle.Shape.*;

final class ChordLineTest {
    private static List<Slide> lines(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Slide.class::isInstance).map(Slide.class::cast).toList();
    }

    private static void nativePatterns() throws Exception {
        String xml = """
                <museScore><Score><Style><glissandoLineStyle>dashed</glissandoLineStyle>
                  <glissandoLineWidth>0.21</glissandoLineWidth><glissandoDashLineLen>3</glissandoDashLineLen>
                  <glissandoDashGapLen>2</glissandoDashGapLen><glissandoText>mark</glissandoText></Style>
                  <Staff><Measure><voice>
                    <Chord><durationType>half</durationType><Note><pitch>60</pitch>
                      <Spanner type="Glissando"><Glissando>%s</Glissando><next/></Spanner></Note></Chord>
                    <Chord><durationType>half</durationType><Note><pitch>67</pitch>
                      <Spanner type="Glissando"><prev/></Spanner></Note></Chord>
                  </voice></Measure></Staff>
                </Score></museScore>
                """;
        var inherited = lines(Layout.engrave(TestScores.nativeScore(xml.formatted("")), 90)).get(0).style();
        TestScores.check(inherited.line() == Score.SlideLine.DASHED && inherited.label().equals("mark")
                && inherited.width() == .21 && inherited.stroke().ink() == .63 && inherited.stroke().gap() == .42,
                "native glissando defaults");
        String local = "<lineStyle>dotted</lineStyle><lineWidth>0.27</lineWidth><text/>";
        var scene = Layout.engrave(TestScores.nativeScore(xml.formatted(local)), 90);
        var dotted = lines(scene).get(0).style();
        TestScores.check(dotted.line() == Score.SlideLine.DOTTED && dotted.label().isEmpty()
                && dotted.width() == .27 && Svg.render(scene, new byte[0]).contains("stroke-width='0.27'"),
                "native slide overrides");
        var waves = xml.replace("<Style>", "<Style><glissandoType>1</glissandoType>"
                + "<glissandoShowText>0</glissandoShowText>");
        var wave = lines(Layout.engrave(TestScores.nativeScore(waves.formatted("")), 90)).get(0).style();
        TestScores.check(wave.wavy() && wave.label().isEmpty(), "score-wide wavy glissando with hidden text");
    }

    private static void nativeSlides() throws Exception {
        String head = "<Note><pitch>%d</pitch>%s</Note>";
        String start = "<Spanner type='Glissando'><Glissando/><next><location><fractions>1/2</fractions>"
                + "<notes>%d</notes></location></next></Spanner>";
        String stop = "<Spanner type='Glissando'><prev><location><fractions>-1/2</fractions>"
                + "<notes>%d</notes></location></prev></Spanner>";
        String bar = "<museScore><Score><Staff><Measure><voice><Chord><durationType>half</durationType>%s</Chord>"
                + "<Chord><durationType>half</durationType>%s</Chord></voice></Measure></Staff></Score></museScore>";
        for (int offset : List.of(0, 1, -1)) {
            StringBuilder first = new StringBuilder(), last = new StringBuilder();
            for (int i = 0; i < 3; i++) {
                first.append(head.formatted(List.of(60, 64, 67).get(i), i + offset >= 0 && i + offset < 3 ? start.formatted(offset) : ""));
                last.append(head.formatted(List.of(62, 65, 69).get(i), i - offset >= 0 && i - offset < 3 ? stop.formatted(-offset) : ""));
            }
            var scene = Layout.engrave(TestScores.nativeScore(bar.formatted(first, last)), 90);
            var slides = lines(scene);
            double run = scene.anchors().get(3).headX() - scene.anchors().get(0).headX();
            TestScores.check(slides.size() == 3 - Math.abs(offset), "one slide per linked head");
            for (var slide : slides)
                TestScores.check(Math.abs(run * (slide.endY() - slide.y()) / (slide.endX() - slide.x()) + .5 + offset) < .001,
                        "simultaneous slides follow the native head index");
        }
    }

    private static void customDashes() throws Exception {
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type><notations>%s</notations></note>";
        String dash = " line-type='dashed' dash-length='4' space-length='2'";
        for (String name : List.of("slide", "glissando")) {
            String start = note.formatted("<" + name + " type='start'" + dash + ">gliss.</" + name + ">");
            String end = note.formatted("<" + name + " type='stop'/>").replace(">C<", ">G<");
            var score = TestScores.parse("<measure>" + start + "</measure><measure><print new-page='yes'/>"
                    + end + "</measure>");
            var pages = Layout.pages(score, 100, 80);
            TestScores.check(pages.size() == 2, "split slide");
            for (var page : pages) checkDashes(page.scene());
        }
        for (String name : List.of("plop", "scoop", "doit", "falloff"))
            for (String shape : List.of("straight", "curved")) {
                String mark = "<articulations><" + name + dash + " line-shape='" + shape + "'/></articulations>";
                var score = TestScores.parse("<measure>" + note.formatted(mark) + "</measure>");
                checkDashes(Layout.engrave(score, 80));
            }
        String malformed = "<articulations><falloff line-type='dashed' dash-length='-1' space-length='3'/></articulations>";
        var score = TestScores.parse("<measure>" + note.formatted(malformed) + "</measure>");
        var stroke = lines(Layout.engrave(score, 80)).get(0).style().stroke();
        TestScores.check(stroke.ink() == .43 && stroke.gap() == .3, "invalid dash keeps valid space length");
    }

    private static void checkDashes(Scene scene) {
        var line = lines(scene).get(0);
        var pattern = line.style().stroke();
        TestScores.check(pattern.ink() == .4 && pattern.gap() == .2, "MusicXML line lengths in tenths");
        String svg = Svg.render(scene, new byte[0]);
        TestScores.check(svg.contains("stroke-dasharray="), "printed slide dashes");
    }

    private static void authoredColors() throws Exception {
        String first = """
                <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><slide type="start" line-type="dashed" color="#804080C0"/>
                <articulations><scoop color="#105020"/></articulations></notations></note>
                """;
        String stop = """
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><slide type="stop"/></notations></note>
                """;
        var page = Layout.engrave(TestScores.parse("<measure>" + first + stop + "</measure>"), 90);
        var colored = lines(page);
        TestScores.check(colored.stream().map(Slide::argb).toList().equals(List.of(0xff105020, 0x804080c0)),
                "Authored MusicXML inflection and slide colors");
        String svg = Svg.render(page, new byte[0]);
        TestScores.check(svg.contains("color='#105020'") && svg.contains("color='#4080c0'"),
                "SVG draws authored slide colors");
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <Chord><durationType>half</durationType><Note><pitch>60</pitch>
                <Spanner type="Glissando"><Glissando><subtype>1</subtype><color r="16" g="80" b="32"/>%s</Glissando>
                <next/></Spanner></Note><ChordLine><subtype>4</subtype><color r="30" g="60" b="90"/></ChordLine></Chord>
                <Chord><durationType>half</durationType><Note><pitch>67</pitch><Spanner type="Glissando"><prev/></Spanner></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var visible = lines(Layout.engrave(TestScores.nativeScore(nativeXml.formatted("")), 90));
        TestScores.check(visible.stream().map(Slide::argb).toList().equals(List.of(0xff1e3c5a, 0xff105020)),
                "Authored native glissando and chord line colors");
        var hidden = lines(Layout.engrave(TestScores.nativeScore(nativeXml.formatted("<visible>0</visible>")), 90));
        TestScores.check(hidden.size() == 1 && hidden.get(0).argb() == 0xff1e3c5a, "Hidden native glissando");
    }

    private static void authoredPosition() throws Exception {
        String xml = "<measure><note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type><notations><articulations><scoop %s/></articulations></notations></note></measure>";
        Scene plain = Layout.engrave(TestScores.parse(xml.formatted("")), 90);
        Scene moved = Layout.engrave(TestScores.parse(xml.formatted("relative-x='-15' relative-y='20'")), 90);
        Slide a = lines(plain).get(0), b = lines(moved).get(0);
        double dx = (b.endX() - moved.anchors().get(0).headX()) - (a.endX() - plain.anchors().get(0).headX());
        double dy = (b.endY() - moved.anchors().get(0).y()) - (a.endY() - plain.anchors().get(0).y());
        TestScores.check(Math.abs(dx + 1.5) < 1e-6 && Math.abs(dy + 2) < 1e-6,
                "MusicXML relative chord-line position");
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                  <Note><pitch>60</pitch></Note><ChordLine><subtype>4</subtype>%s</ChordLine>
                </Chord></voice></Measure></Staff></Score></museScore>
                """;
        plain = Layout.engrave(TestScores.nativeScore(nativeXml.formatted("")), 90);
        moved = Layout.engrave(TestScores.nativeScore(nativeXml.formatted("<offset x='-1.5' y='2'/>")), 90);
        a = lines(plain).get(0);
        b = lines(moved).get(0);
        dx = (b.endX() - moved.anchors().get(0).headX()) - (a.endX() - plain.anchors().get(0).headX());
        dy = (b.endY() - moved.anchors().get(0).y()) - (a.endY() - plain.anchors().get(0).y());
        TestScores.check(Math.abs(dx + 1.5) < 1e-6 && Math.abs(dy - 2) < 1e-6,
                "Native relative chord-line position");
    }

    private static void denseWaves() throws Exception {
        String prefix = "<museScore version='4.70'><Score><Part><Staff id='1'><StaffType group='pitched'><lines>5</lines>"
                + "<lineDistance>1</lineDistance></StaffType><defaultClef>G</defaultClef></Staff><trackName>Piano</trackName>"
                + "</Part><Staff id='1'><Measure><voice>";
        String chord = "<Chord><durationType>32nd</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note>"
                + "<ChordLine><subtype>%d</subtype><wavy>1</wavy></ChordLine></Chord>";
        var source = new StringBuilder(prefix);
        for (int i = 0; i < 32; i++) source.append(chord.formatted(i % 4 + 1));
        var score = TestScores.nativeScore(source.append("</voice></Measure></Staff></Score></museScore>").toString());
        var scene = Layout.prepare(score, score.paper()).pages().get(0).scene();
        var marks = lines(scene);
        TestScores.check(marks.size() == 32 && scene.anchors().size() == 32, "Dense rough chord lines remain printable");
        for (int i = 0; i < marks.size() - 1; i++) {
            double gap = scene.anchors().get(i + 1).headX() - scene.anchors().get(i).headX();
            if (i % 4 == 1) TestScores.check(marks.get(i + 1).x() - marks.get(i).endX() >= .14,
                    "Opposing rough chord-line glyphs retain full ink clearance");
            else if (i % 4 != 3) TestScores.check(gap >= 2.2, "Rough glyphs clear their same-pitch neighboring heads");
            else TestScores.check(gap >= 1.3, "Dense noteheads remain separate");
        }
    }

    static void run() throws Exception {
        denseWaves();
        authoredPosition();
        authoredColors();
        customDashes();
        nativeSlides();
        nativePatterns();
        var scene = Layout.engrave(ScoreFiles.read(Path.of("examples/inflections.musicxml")), 190);
        var lines = lines(scene);
        if (lines.size() != 16) throw new AssertionError("Missing jazz inflections " + lines);
        for (int i = 0; i < lines.size(); i++) {
            Slide line = lines.get(i);
            Anchor anchor = scene.anchors().get(i);
            boolean before = i % 4 < 2, upper = i % 4 == 1 || i % 4 == 2;
            if (before ? line.endX() >= anchor.headX() : line.x() <= anchor.headX())
                throw new AssertionError("Line on wrong side of head " + i);
            double tip = before ? line.y() : line.endY();
            if (upper ? tip >= anchor.y() : tip <= anchor.y())
                throw new AssertionError("Wrong inflection direction " + i);
            if (i > 0 && lines.get(i - 1).endX() >= line.x())
                throw new AssertionError("Adjacent jazz lines overlap " + i);
            var expected = i / 4 % 2 == 1 ? STRAIGHT : before ? APPROACH : RELEASE;
            if (line.style().shape() != expected || line.style().wavy() != (i >= 12))
                throw new AssertionError("Wrong inflection style " + line);
        }
        if (lines.get(4).length() <= lines.get(0).length() || lines.get(8).length() >= lines.get(0).length()
                || lines.get(8).style().line() != Score.SlideLine.DASHED || lines.get(9).style().line() != Score.SlideLine.DOTTED)
            throw new AssertionError("Line length and dash style");
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>
                  <ChordLine><subtype>4</subtype></ChordLine></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>65</pitch></Note>
                  <ChordLine><subtype>3</subtype><straight>1</straight></ChordLine></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>64</pitch></Note>
                  <ChordLine><subtype>2</subtype><wavy>1</wavy></ChordLine></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>65</pitch></Note>
                  <ChordLine><subtype>1</subtype></ChordLine><ChordLine><subtype>4</subtype><visible>0</visible></ChordLine>
                </Chord></voice></Measure></Staff></Score></museScore>""";
        var root = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        var nativeLines = lines(Layout.engrave(MuseScore.read(root, null), 85));
        if (nativeLines.size() != 4 || nativeLines.get(0).style().shape() != APPROACH
                || nativeLines.get(1).style().shape() != STRAIGHT || !nativeLines.get(2).style().wavy()
                || nativeLines.get(3).style().shape() != RELEASE)
            throw new AssertionError("Native chord lines " + nativeLines);
        for (int i : new int[]{0, 1, 3}) {
            var stroke = nativeLines.get(i);
            TestScores.check(Math.abs(stroke.endX() - stroke.x() - 1.2) < 1e-6
                    && Math.abs(Math.abs(stroke.endY() - stroke.y()) - 1) < 1e-6
                    && stroke.style().width() == .16 && stroke.style().stroke().cap() == StrokePattern.Cap.SQUARE,
                    "Native ordinary chord-line dimensions and stroke");
        }
        var wave = nativeLines.get(2);
        TestScores.check(wave.style().chordGlyph() == 0xe5d1 && Math.abs(wave.endX() - wave.x() - 1.692) < 1e-6
                && Math.abs(Math.abs(wave.endY() - wave.y()) - 1.86) < 1e-6, "Native rough chord-line glyph dimensions");
        for (int i : new int[]{12, 13, 14, 15}) {
            var mark = lines.get(i);
            TestScores.check(mark.style().chordGlyph() == (i == 12 || i == 14 ? 0xe5d1 : 0xe5dd), "MusicXML rough chord-line glyph");
        }
        String svg = Svg.render(scene, new byte[0]);
        TestScores.check(svg.contains("class='ChordLine'") && svg.contains("&#" + 0xe5d1 + ";")
                && svg.contains("&#" + 0xe5dd + ";"), "Wavy chord lines draw complete music glyphs");
    }
}
