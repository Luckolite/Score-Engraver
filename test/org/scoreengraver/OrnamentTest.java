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

    private static void markColors() throws Exception {
        String note = """
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration>
                <type>quarter</type><notations><articulations><detached-legato color="#804080C0" placement="above"/>
                <accent color="#FF0000" placement="above"/></articulations>
                <ornaments><turn color="#124567"/><accidental-mark color="#104020">flat</accidental-mark></ornaments>
                <accidental-mark placement="below" color="#123456">natural</accidental-mark>
                </notations></note>
                """;
        var scene = engrave(note, 80);
        var colors = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.argb() != NoteColors.BLACK).toList();
        if (!colors.stream().map(Glyph::code).toList().equals(List.of(0xe4a2, 0xe4a4, 0xe4a0, 0xe567, 0xe260, 0xe261))
                || !colors.stream().map(Glyph::argb).toList().equals(List.of(0x804080c0, 0x804080c0, 0xffff0000,
                        0xff124567, 0xff104020, 0xff123456)))
            throw new AssertionError("Authored mark colors " + colors);
        var uncolored = engrave(note.replaceAll(" color=\"#[0-9A-F]+\"", ""), 80);
        var unstyled = Scene.leaves(uncolored.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
        var styled = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
        for (int i = 0; i < styled.size(); i++)
            if (unstyled.get(i).x() != styled.get(i).x() || unstyled.get(i).y() != styled.get(i).y())
                throw new AssertionError("Color modified mark geometry");
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Articulation><subtype>articAccentAbove</subtype><direction>up</direction><color r="255" g="0" b="0"/></Articulation>
                <Ornament><subtype>ornamentTurn</subtype><color r="18" g="69" b="103"/></Ornament>
                <Note><pitch>69</pitch><Symbol><name>articTenutoAbove</name><color r="1" g="2" b="3"/></Symbol></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """);
        var nativeColor = Scene.leaves(Layout.engrave(nativeScore, 80).ink()).filter(Glyph.class::isInstance)
                .map(Glyph.class::cast).filter(g -> g.argb() != NoteColors.BLACK).toList();
        if (!nativeColor.stream().map(Glyph::argb).toList().equals(List.of(0xff010203, 0xffff0000, 0xff124567)))
            throw new AssertionError("Native mark colors " + nativeColor);
    }

    private static void markSizes() throws Exception {
        String source = """
                <score-partwise><defaults><scaling><millimeters>7</millimeters><tenths>40</tenths></scaling></defaults>
                <part><measure><note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><articulations><staccato font-size="xx-large" placement="above"/>
                <tenuto font-size="9.921259842519685" placement="above"/></articulations>
                <ornaments><turn font-size="x-large"/><accidental-mark font-size="xx-large">sharp</accidental-mark></ornaments>
                </notations></note></measure></part></score-partwise>
                """;
        var scene = Layout.engrave(MusicXml.read(input(source)), 80);
        var sizes = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> List.of(0xe4a2, 0xe4a4, 0xe567, 0xe262).contains(g.code())).toList();
        double[] expected = {2, .5, 1.5, 1.3};
        if (sizes.size() != expected.length) throw new AssertionError("Styled mark count " + sizes);
        for (int i = 0; i < sizes.size(); i++) {
            if (Math.abs(sizes.get(i).scale() - expected[i]) > 1e-9)
                throw new AssertionError("Authored mark magnification " + sizes);
            if (i > 0 && sizes.get(i).y() + sizes.get(i).reach(1)
                    >= sizes.get(i-1).y() - sizes.get(i-1).reach(-1))
                throw new AssertionError("Scaled mark overlap " + sizes);
        }
    }

    private static void markEnclosures() throws Exception {
        String note = """
                <note><pitch><step>C</step><alter>1</alter><octave>4</octave></pitch><duration>1</duration>
                <type>quarter</type><accidental font-size="x-small">sharp</accidental>
                <notations><ornaments><turn/><accidental-mark bracket="yes" color="#102030">flat</accidental-mark></ornaments>
                <accidental-mark placement="below" parentheses="yes">double-sharp</accidental-mark></notations></note>
                """;
        var scene = engrave(note, 100);
        var glyphs = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(Glyph::noteAccidental).toList();
        var expected = List.of(0xe262, 0xe26c, 0xe260, 0xe26d, 0xe26a, 0xe263, 0xe26b);
        if (!glyphs.stream().map(Glyph::code).toList().equals(expected) || glyphs.get(0).scale() != .75)
            throw new AssertionError("Enclosed auxiliary signs and note accidental size " + glyphs);
        for (int i = 1; i < 4; i++)
            if (glyphs.get(i).argb() != 0xff102030)
                throw new AssertionError("Accidental bracket color");
    }

    private static void standaloneTrill() throws Exception {
        var xml = engrave("""
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><ornaments><other-ornament smufl="ornamentTrill" color="#104080" font-size="large"/>
                </ornaments></notations></note>
                """, 90);
        var trill = marks(xml);
        if (trill.size() != 1 || trill.get(0).code() != 0xe566 || trill.get(0).argb() != 0xff104080
                || Math.abs(trill.get(0).scale() - 1.2) > 1e-9)
            throw new AssertionError("Explicit standalone trill " + trill);
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Ornament><subtype>ornamentTrill</subtype><color r="16" g="64" b="128"/></Ornament>
                <Note><pitch>69</pitch></Note></Chord></voice></Measure></Staff></Score></museScore>
                """);
        var nativeTrill = Scene.leaves(Layout.engrave(nativeScore, 90).ink()).filter(Glyph.class::isInstance)
                .map(Glyph.class::cast).filter(g -> g.code() == 0xe566).toList();
        if (nativeTrill.size() != 1 || nativeTrill.get(0).argb() != 0xff104080)
            throw new AssertionError("Native standalone trill color or duplicate " + nativeTrill);
    }

    private static void markPositions() throws Exception {
        String note = """
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><articulations><accent placement="above" %s/></articulations></notations></note>
                """;
        var base = marks(engrave(note.formatted(""), 90)).get(0);
        var shifted = marks(engrave(note.formatted("relative-x='8' relative-y='12'"), 90)).get(0);
        if (Math.abs(shifted.x() - base.x() - .8) > 1e-9 || Math.abs(shifted.y() - base.y() + 1.2) > 1e-9)
            throw new AssertionError("Authored relative articulation position " + base + " to " + shifted);
        var absoluteScene = engrave(note.formatted("default-x='20' default-y='100'"), 90);
        var absolute = marks(absoluteScene).get(0);
        var anchor = absoluteScene.anchors().get(0);
        if (Math.abs(absolute.y() - anchor.top() + 10) > 1e-9
                || Math.abs(absolute.x() - anchor.headX() + Chord.STANDARD_RADIUS - 2) > 1e-9)
            throw new AssertionError("Authored absolute articulation position " + absolute);
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Articulation><subtype>articAccentAbove</subtype><direction>up</direction>
                <offset x=".8" y="-1.2"/></Articulation><Note><pitch>69</pitch></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """);
        var nativeMark = marks(Layout.engrave(nativeScore, 90)).get(0);
        if (Math.abs(nativeMark.x() - shifted.x()) > 1e-9 || Math.abs(nativeMark.y() - shifted.y()) > 1e-9)
            throw new AssertionError("Native articulation offset " + nativeMark);
    }

    private static void auxiliaryPositionsAndSizes() throws Exception {
        String note = """
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><ornaments><%s/><accidental-mark %s>sharp</accidental-mark></ornaments></notations></note>
                """;
        for (String name : List.of("turn", "trill-mark")) {
            var base = engrave(note.formatted(name, ""), 90);
            var moved = engrave(note.formatted(name, "relative-x='8' relative-y='12'"), 90);
            var first = Scene.leaves(base.ink()).filter(op -> op instanceof Glyph g && g.code() == 0xe262)
                    .map(Glyph.class::cast).findFirst().orElseThrow();
            var second = Scene.leaves(moved.ink()).filter(op -> op instanceof Glyph g && g.code() == 0xe262)
                    .map(Glyph.class::cast).findFirst().orElseThrow();
            int ornament = name.equals("turn") ? 0xe567 : 0xe566;
            var parentFirst = Scene.leaves(base.ink()).filter(op -> op instanceof Glyph g && g.code() == ornament)
                    .map(Glyph.class::cast).findFirst().orElseThrow();
            var parentSecond = Scene.leaves(moved.ink()).filter(op -> op instanceof Glyph g && g.code() == ornament)
                    .map(Glyph.class::cast).findFirst().orElseThrow();
            if (Math.abs((second.x() - parentSecond.x()) - (first.x() - parentFirst.x()) - .8) > 1e-9
                    || Math.abs((second.y() - parentSecond.y()) - (first.y() - parentFirst.y()) + 1.2) > 1e-9)
                throw new AssertionError("Authored auxiliary offsets " + name + " " + first + " to " + second);
        }
        String xml = """
                <score-partwise><defaults><appearance><note-size type="cue">60</note-size>
                <note-size type="grace-cue">40</note-size><note-size type="large">140</note-size></appearance></defaults>
                <part><measure>%s</measure></part></score-partwise>
                """;
        String notes = note.formatted("turn", "size='full'") + note.formatted("turn", "size='cue'")
                + note.formatted("turn", "size='grace-cue'") + note.formatted("turn", "size='large'");
        var sizes = Scene.leaves(Layout.engrave(MusicXml.read(input(xml.formatted(notes))), 100).ink())
                .filter(op -> op instanceof Glyph g && g.code() == 0xe262).map(Glyph.class::cast).toList();
        double[] expected = {1, .6, .4, 1.4};
        if (sizes.size() != expected.length) throw new AssertionError("Auxiliary sign size count");
        for (int i = 0; i < expected.length; i++)
            if (Math.abs(sizes.get(i).scale() - expected[i]) > 1e-9)
                throw new AssertionError("Auxiliary authored symbol size " + sizes);
    }

    static void run() throws Exception {
        markColors();
        markSizes();
        markEnclosures();
        standaloneTrill();
        markPositions();
        auxiliaryPositionsAndSizes();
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
        namedSymbols();
        historicalSigns();
        besideNotes();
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

    private static void namedSymbols() throws Exception {
        String xml = """
                <note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations>
                  <articulations><other-articulation smufl="articAccentAbove"/></articulations>
                  <other-notation type="single" smufl="articAccentAbove"/>
                  <other-notation type="single" smufl="articTenutoBelow" print-object="no"/>
                </notations></note>
                <note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><articulations><other-articulation smufl="articStaccatoAbove" placement="below"/>
                </articulations></notations></note>
                <note><pitch><step>F</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><ornaments><other-ornament smufl="ornamentTurnInverted"/></ornaments></notations></note>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><ornaments><turn/></ornaments>
                  <other-notation type="single" smufl="ornamentTurn" placement="above"/>
                </notations></note>""";
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <Chord><durationType>quarter</durationType><Note><pitch>62</pitch>
                  <Symbol><name>articAccentAbove</name></Symbol>
                  <Symbol><name>articTenutoBelow</name><visible>0</visible></Symbol>
                </Note></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>64</pitch>
                  <Symbol><name>articStaccatoBelow</name></Symbol></Note></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>65</pitch>
                  <Symbol><name>ornamentTurnInverted</name></Symbol></Note></Chord>
                <Chord><durationType>quarter</durationType><Ornament><subtype>ornamentTurn</subtype></Ornament>
                  <Note><pitch>67</pitch><Symbol><name>ornamentTurn</name><placement>above</placement></Symbol></Note></Chord>
                </voice></Measure></Staff></Score></museScore>""";
        var nativeScore = MuseScore.read(Xml.parse(input(nativeXml)), null);
        var expected = List.of(0xe4a0, 0xe4a3, 0xe568, 0xe567);
        for (var scene : List.of(engrave(xml, 90), Layout.engrave(nativeScore, 90)))
            if (!marks(scene).stream().map(Glyph::code).toList().equals(expected))
                throw new AssertionError("Named marks and placement " + marks(scene));
    }

    private static void historicalSigns() throws Exception {
        var names = List.of("ornamentPrecompDescendingSlide", "ornamentPrecompTurnTrillBach",
                "ornamentPrecompSlideTrillSuffixMuffat", "ornamentPrecompCadenceUpperPrefixTurn",
                "ornamentPrecompDoubleCadenceUpperPrefixTurn", "ornamentPinceCouperin", "ornamentSchleifer");
        var expected = List.of(0xe5b1, 0xe5b7, 0xe5ba, 0xe5c2, 0xe5c4, 0xe588, 0xe587);
        var xml = new StringBuilder();
        var nativeXml = new StringBuilder("<museScore><Score><Staff><Measure><voice>");
        for (String name : names) {
            xml.append("<note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>"
                    + "<notations><ornaments><other-ornament smufl='" + name
                    + "' placement='below'/></ornaments></notations></note>");
            nativeXml.append("<Chord><durationType>quarter</durationType><Ornament><subtype>" + name
                    + "</subtype><direction>down</direction></Ornament><Note><pitch>69</pitch></Note></Chord>");
        }
        nativeXml.append("</voice></Measure></Staff></Score></museScore>");
        var score = MuseScore.read(Xml.parse(input(nativeXml.toString())), null);
        for (var scene : List.of(engrave(xml.toString(), 120), Layout.engrave(score, 120))) {
            var signs = marks(scene);
            if (!signs.stream().map(Glyph::code).toList().equals(expected))
                throw new AssertionError("Historical signs " + signs);
            for (var sign : signs)
                if (sign.y() - sign.reach(-1) <= scene.anchors().get(0).top() + 4)
                    throw new AssertionError("Ornament extends into staff " + sign);
        }
    }

    private static void besideNotes() throws Exception {
        String note = """
                <note><pitch><step>F</step>%s<octave>4</octave></pitch><duration>%s</duration><type>%s</type>%s
                <notations><ornaments><other-ornament smufl="%s" placement="%s"/></ornaments></notations></note>""";
        String notes = "<attributes><divisions>2</divisions></attributes>"
                + note.formatted("", "3", "quarter", "<dot/>", "ornamentHookAfterNote", "above")
                + note.formatted("<alter>1</alter>", "2", "quarter", "<accidental>sharp</accidental>",
                        "ornamentDoubleObliqueLinesBeforeNote", "above")
                + note.formatted("", "1", "eighth", "<stem>up</stem>", "ornamentObliqueLineAfterNote", "above")
                + note.formatted("", "2", "quarter", "", "ornamentObliqueLineHorizBeforeNote", "below");
        var scene = engrave(notes, 44);
        var signs = marks(scene);
        if (!signs.stream().map(Glyph::code).toList().equals(List.of(0xe576, 0xe57d, 0xe57c, 0xe57f)))
            throw new AssertionError("Side ornament order " + signs);
        var ink = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
        var dot = ink.stream().filter(g -> g.code() == 0xe1e7).findFirst().orElseThrow();
        var sharp = ink.stream().filter(Glyph::noteAccidental).findFirst().orElseThrow();
        if (signs.get(0).x() < dot.x() + .4 || signs.get(1).x() + Articulations.symbol(0xe57d).width() >= sharp.x())
            throw new AssertionError("Ornament touches a dot or accidental");
        double end = 0;
        for (int i = 0; i < signs.size(); i++) {
            var sign = signs.get(i);
            var head = scene.anchors().get(i);
            if (sign.x() <= end) throw new AssertionError("Side ornaments overlap " + signs);
            end = sign.x() + Articulations.symbol(sign.code()).width();
            if (i % 2 == 0 ? sign.x() <= head.headX() + 1.2 : end >= head.headX() - .65)
                throw new AssertionError("Side ornament overlaps chord " + sign);
            if (i == 3 ? sign.y() <= head.y() : sign.y() >= head.y())
                throw new AssertionError("Side ornament placement " + sign);
        }
    }
}
