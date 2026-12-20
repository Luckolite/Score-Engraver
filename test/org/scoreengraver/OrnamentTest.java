package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class OrnamentTest {
    private static ByteArrayInputStream input(String xml) {
        return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
    }

    private static Scene engrave(String notes, int width) throws Exception {
        return Layout.engrave(MusicXml.read(input("<score-partwise><part><measure>" + notes
                + "</measure></part></score-partwise>")), width);
    }

    private static List<Glyph> marks(Scene scene) {
        return scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> Articulations.symbol(g.code()) != null).toList();
    }

    static void run() throws Exception {
        String[] signs = {"shake", "schleifer", "haydn", "mordent long='yes'",
                "inverted-mordent long='yes' approach='above'", "inverted-mordent long='yes' approach='below'",
                "inverted-mordent long='yes' departure='above'", "inverted-mordent long='yes' departure='below'",
                "mordent long='yes' approach='above'", "mordent long='yes' approach='below'",
                "spiccato", "stress", "unstress", "soft-accent", "other-articulation smufl='articStaccatissimoWedgeAbove'"};
        String[] ids = {"ornamentTremblementCouperin", "ornamentPrecompSlide", "ornamentHaydn", "ornamentPrallMordent",
                "ornamentPrecompMordentUpperPrefix", "ornamentUpPrall", "ornamentPrallUp", "ornamentPrallDown",
                "ornamentDownMordent", "ornamentUpMordent", "articStaccatissimoStrokeAbove", "articStressAbove",
                "articUnstressAbove", "articSoftAccentAbove", "articStaccatissimoWedgeAbove"};
        for (boolean below : List.of(false, true)) {
            var xml = new StringBuilder();
            var nativeBar = new StringBuilder("<museScore><Score><Staff><Measure><voice>");
            for (int i = 0; i < signs.length; i++) {
                boolean ornament = ids[i].startsWith("ornament");
                String group = ornament ? "ornaments" : "articulations";
                String item = ornament ? "Ornament" : "Articulation";
                xml.append("<note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration>"
                        + "<type>quarter</type><notations><" + group + "><" + signs[i] + " placement='"
                        + (below ? "below" : "above") + "'/></" + group + "></notations></note>");
                nativeBar.append("<Chord><durationType>quarter</durationType><" + item + "><subtype>" + ids[i]
                        + "</subtype><direction>" + (below ? "down" : "up") + "</direction></" + item
                        + "><Note><pitch>69</pitch></Note></Chord>");
            }
            nativeBar.append("</voice></Measure></Staff></Score></museScore>");
            var nativeScore = MuseScore.read(Xml.parse(input(nativeBar.toString())), null);
            int b = below ? 1 : 0;
            var expected = List.of(0xe589, 0xe5b0, 0xe56f, 0xe5bd, 0xe5c6, 0xe5b5, 0xe5c5, 0xe5c8, 0xe5c7,
                    0xe5b5, 0xe59f, 0xe4aa + b, 0xe4b6 + b, 0xe4b8 + b, 0xed40 + b, 0xe4a8 + b);
            for (Scene scene : List.of(engrave(xml.toString(), 165), Layout.engrave(nativeScore, 165))) {
                var glyphs = marks(scene);
                if (!glyphs.stream().map(Glyph::code).toList().equals(expected))
                    throw new AssertionError("Ornament or articulation " + glyphs);
                double top = scene.anchors().get(0).top();
                for (Glyph g : glyphs) {
                    if (below ? g.y() - g.reach(-1) <= top + 4 : g.y() + g.reach(1) >= top)
                        throw new AssertionError("Sign extends into staff " + g);
                }
            }
        }
        delayed();
        accidentals();
    }

    private static List<Glyph> signs(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(Glyph::noteAccidental).toList();
    }

    private static void accidentals() throws Exception {
        var file = Path.of("examples/ornament-accidentals.musicxml");
        var scene = Layout.engrave(ScoreFiles.read(file), 145);
        var signs = signs(scene);
        if (signs.size() != 13 || signs.stream().filter(g -> g.code() == 0xe262).count() != 6
                || signs.stream().filter(g -> g.code() == 0xe260).count() != 7)
            throw new AssertionError("Unexpected auxiliary accidentals " + signs);
        for (Glyph mark : marks(scene)) {
            if (mark.code() != 0xe568 && mark.code() != 0xe567) continue;
            double x = mark.x() + .92;
            if (x > scene.anchors().get(2).headX()) continue;
            var pair = signs.stream().filter(g -> Math.abs(g.x() + Accidental.advance(g.code()) * g.scale() / 2 - x) < .01)
                    .toList();
            if (pair.size() != 2 || pair.stream().noneMatch(g -> g.code() == 0xe262
                    && g.y() + g.reach(1) < mark.y() - mark.reach(-1))
                    || pair.stream().noneMatch(g -> g.code() == 0xe260 && g.y() - g.reach(-1) > mark.y()))
                throw new AssertionError("Accidentals must stay above and below their own turn " + pair);
        }
        var last = scene.anchors().get(11);
        if (signs.stream().noneMatch(g -> Math.abs(g.x() + Accidental.advance(g.code()) * g.scale() / 2 - last.headX()) < .01
                && g.y() - g.reach(-1) > last.top() + 4)) throw new AssertionError("Standalone flat below staff");

        String note = "<note><pitch><step>A</step><octave>4</octave></pitch><duration>4</duration><type>whole</type>";
        String xml = "<score-partwise><part><measure>" + note + """
                <notations><ornaments><trill-mark/><accidental-mark>natural</accidental-mark>
                  <wavy-line type="start"/><accidental-mark placement="below">quarter-flat</accidental-mark>
                </ornaments></notations></note></measure><measure><print new-page="yes"/>
                """ + note + """
                <notations><ornaments><wavy-line type="stop"/></ornaments></notations>
                <notations print-object="no"><accidental-mark>sharp</accidental-mark></notations></note>
                </measure></part></score-partwise>""";
        var pages = Layout.pages(MusicXml.read(input(xml)), 80, 90);
        if (pages.size() != 2 || !signs(pages.get(0).scene()).stream().map(Glyph::code).toList().equals(List.of(0xe261, 0xe280))
                || !signs(pages.get(1).scene()).isEmpty())
            throw new AssertionError("Trill accidentals must print once at the opening");
    }

    private static void delayed() throws Exception {
        Scene scene = engrave("""
                <attributes><divisions>2</divisions></attributes>
                <note><pitch><step>E</step><octave>5</octave></pitch><duration>4</duration><voice>1</voice>
                  <type>half</type><notations><ornaments><delayed-turn slash="yes"/></ornaments></notations></note>
                <note><pitch><step>F</step><octave>5</octave></pitch><duration>4</duration><voice>1</voice>
                  <type>half</type><notations><ornaments><delayed-inverted-turn/></ornaments></notations></note>
                <backup><duration>8</duration></backup>
                <forward><duration>1</duration></forward>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><voice>2</voice>
                  <type>eighth</type></note>
                """, 100);
        var glyphs = marks(scene);
        var anchors = scene.anchors();
        double first = anchors.stream().filter(a -> a.index() == 0).findFirst().orElseThrow().headX();
        double last = anchors.stream().filter(a -> a.index() == 1).findFirst().orElseThrow().headX();
        if (glyphs.size() != 2 || glyphs.get(0).code() != 0xe569 || glyphs.get(1).code() != 0xe568
                || Math.abs(glyphs.get(0).x() + .92 - (first + last) / 2) > .01
                || glyphs.get(1).x() <= last || glyphs.get(1).x() + 1.84 >= scene.width())
            throw new AssertionError("Delayed turns should stay in voice and within the final bar " + glyphs);
    }
}
