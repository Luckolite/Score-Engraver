package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class TechniqueSignsTest {
    private static List<Glyph> signs(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> StringTechnique.isSign(g.code())).toList();
    }

    static void run() throws Exception {
        extendedSigns();
        attachedSymbols();
        stemSymbols();
        smoothLifts();
        arpeggiatoSymbols();
        Scene scene = Layout.engrave(ScoreFiles.read(Path.of("examples/techniques.musicxml")), 370);
        var expected = List.of(0xe5f0, 0xe5f2, 0xe5f1, 0xe5f3, 0xe661, 0xe665, 0xe661, 0xe665,
                0xe5e3, 0xe5e1, 0xe5e2, 0xe5e6, 0xe636, 0xe842, 0xe840, 0xe841,
                0xe5f4, 0xe5f9, 0xe5f8, 0xe5f6, 0xe5f8, 0xe5f7, 0xe5e8, 0xe5eb, 0xe5e9, 0xe5ea, 0xe5e9, 0xe5e9,
                0xe81f, 0xe81e, 0xe81b, 0xe81d, 0xe812, 0xe816, 0xe815, 0xe810, 0xe811, 0xe813, 0xe817, 0xe81a);
        var marks = signs(scene);
        if (!marks.stream().map(Glyph::code).toList().equals(expected)) throw new AssertionError("Technique study " + marks);
        for (int i = 0; i < marks.size(); i++) {
            double top = scene.anchors().get(i).top();
            if (i % 4 >= 2 && i < 8 ? marks.get(i).y() <= top + 4 : marks.get(i).y() >= top)
                throw new AssertionError("Technique side " + i);
        }
        String note = "<note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>"
                + "<notations><technical>%s</technical></notations></note>";
        String xml = "<score-partwise><part><measure>"
                + note.formatted("<heel placement='below'/><toe substitution='yes'/>")
                + note.formatted("<toe/><heel substitution='yes'/>")
                + note.formatted("<tap hand='left'>+</tap>")
                + note.formatted("<other-technical>flutter</other-technical>")
                + "</measure></part></score-partwise>";
        Scene controls = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), 90);
        if (!signs(controls).stream().map(Glyph::code).toList().equals(List.of(0xe674, 0xe675))
                || signs(controls).get(0).y() <= controls.anchors().get(0).top() + 4)
            throw new AssertionError("Heel and toe substitutions");
        var labels = controls.ink().stream().filter(Label.class::isInstance).map(Label.class::cast).map(Label::value).toList();
        if (!labels.containsAll(List.of("+", "flutter"))) throw new AssertionError("Technical text " + labels);
    }

    private static void arpeggiatoSymbols() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>"
                + "<notations><%s><%s smufl='%s' color='#406080'/></%s></notations></note>";
        var score = TestScores.parse("<measure>" + note.formatted("technical", "other-technical", "arpeggiato", "technical")
                + note.formatted("articulations", "other-articulation", "arpeggiatoUp", "articulations")
                + note.formatted("articulations", "other-articulation", "arpeggiatoDown", "articulations") + "</measure>");
        var scene = Layout.engrave(score, 90);
        var marks = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() == 0xe634 || g.code() == 0xe635 || g.code() == 0xe63c).toList();
        if (!marks.stream().map(Glyph::code).toList().equals(List.of(0xe63c, 0xe634, 0xe635)))
            throw new AssertionError("Explicit arpeggiato SMuFL glyphs");
        for (int i = 0; i < marks.size(); i++) {
            Glyph sign = marks.get(i);
            var anchor = scene.anchors().get(i);
            double center = sign.y() + (sign.reach(1) - sign.reach(-1)) / 2;
            if (sign.x() >= anchor.headX() || Math.abs(center - anchor.y()) > 1e-6 || sign.argb() != 0xff406080)
                throw new AssertionError("Arpeggiato must center alongside its written note");
        }
    }

    private static void smoothLifts() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>"
                + "<notations><%s><%s smufl='brassLiftSmooth%s' color='#204060'/></%s></notations></note>";
        var score = TestScores.parse("<measure>" + note.formatted("technical", "other-technical", "Short", "technical")
                + note.formatted("articulations", "other-articulation", "Medium", "articulations")
                + note.formatted("articulations", "other-articulation", "Long", "articulations") + "</measure>");
        var scene = Layout.engrave(score, 90);
        var marks = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() >= 0xe5ec && g.code() <= 0xe5ee).toList();
        if (!marks.stream().map(Glyph::code).toList().equals(List.of(0xe5ec, 0xe5ed, 0xe5ee)))
            throw new AssertionError("Smooth lift glyphs");
        for (int i = 0; i < marks.size(); i++) {
            var anchor = scene.anchors().get(i);
            if (marks.get(i).x() <= anchor.headX() || marks.get(i).y() >= anchor.y() || marks.get(i).argb() != 0xff204060)
                throw new AssertionError("Smooth lift must originate at its note's right flank");
        }
    }

    private static void stemSymbols() throws Exception {
        String[] names = {"harpStringNoiseStem", "pictRimShotOnStem", "pictSwishStem", "pictTurnRightStem",
                "pictTurnLeftStem", "pictTurnRightLeftStem", "pictCrushStem", "pictDeadNoteStem", "pluckedDampOnStem",
                "vocalSprechgesang", "vocalHalbGesungen", "windMultiphonicsBlackStem", "windMultiphonicsWhiteStem",
                "windMultiphonicsBlackWhiteStem"};
        int[] codes = {0xe694, 0xe7fd, 0xe808, 0xe809, 0xe80a, 0xe80b, 0xe80c, 0xe80d, 0xe63b, 0xe645,
                0xe64b, 0xe607, 0xe608, 0xe609};
        var measures = new StringBuilder();
        for (int i = 0; i < names.length; i++) measures.append("<measure><note><pitch><step>G</step><octave>4</octave></pitch>")
                .append("<duration>1</duration><type>quarter</type><stem>").append(i % 2 == 0 ? "up" : "down")
                .append("</stem><notations><technical><other-technical smufl='").append(names[i])
                .append("' color='#405080'/></technical></notations></note></measure>");
        var scene = Layout.engrave(TestScores.parse(measures.toString()), 130);
        var marks = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> StemAttachment.glyph(g.code()) != null).toList();
        var stems = Scene.leaves(scene.ink()).filter(op -> op instanceof Line l && l.stem()).map(Line.class::cast).toList();
        if (marks.size() != codes.length || stems.size() != codes.length)
            throw new AssertionError("Missing shaft marks");
        for (int i = 0; i < codes.length; i++) {
            Glyph mark = marks.get(i);
            Line stem = stems.get(i);
            if (mark.code() != codes[i] || mark.argb() != 0xff405080 || Math.abs(mark.x() - stem.x()) > 1e-6
                    || mark.y() - mark.reach(-1) < Math.min(stem.y(), stem.endY()) - 1e-6
                    || mark.y() + mark.reach(1) > Math.max(stem.y(), stem.endY()) + 1e-6)
                throw new AssertionError("Stem attachment outside shaft " + mark + " vs " + stem);
        }
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                <Chord><durationType>quarter</durationType><Articulation><subtype>pictCrushStem</subtype></Articulation>
                  <Note><pitch>67</pitch><Symbol><name>vocalSprechgesang</name><color r="40" g="80" b="120"/></Symbol></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """);
        var nativeInk = Layout.engrave(nativeScore, 90).ink();
        if (nativeInk.stream().noneMatch(e -> e instanceof Glyph g && g.code() == 0xe80c)
                || nativeInk.stream().noneMatch(e -> e instanceof Glyph g && g.code() == 0xe645 && g.argb() == 0xff285078))
            throw new AssertionError("Native combining stem attachments");

        var tabScore = TestScores.nativeScore("""
                <museScore><Score><Part><Staff id="1"><StaffType group="tablature"><lines>6</lines><useNumbers>1</useNumbers>
                <stemsThrough>1</stemsThrough><stemless>0</stemless><minimStyle>1</minimStyle></StaffType>
                <defaultClef>TAB</defaultClef></Staff></Part><Staff id="1"><Measure><voice>
                <Chord><durationType>quarter</durationType><Articulation><subtype>pictDeadNoteStem</subtype></Articulation>
                  <Note><pitch>64</pitch><string>0</string><fret>0</fret></Note></Chord>
                <Chord><durationType>half</durationType><Articulation><subtype>pluckedDampOnStem</subtype></Articulation>
                  <Note><pitch>64</pitch><string>0</string><fret>0</fret></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """);
        var tab = Layout.engrave(tabScore, 90);
        var tabMarks = Scene.leaves(tab.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> StemAttachment.glyph(g.code()) != null).toList();
        if (tabMarks.size() != 2 || !tabMarks.stream().map(Glyph::code).toList().containsAll(List.of(0xe63b, 0xe80d)))
            throw new AssertionError("TAB separate and beamed rhythm shaft attachments");
    }

    private static void extendedSigns() throws Exception {
        String xml = """
                <score-partwise><part><measure>
                <direction><direction-type><percussion><other-percussion smufl="pictOpenRimShot"/></percussion></direction-type></direction>
                <note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><technical>
                  <other-technical smufl="windFlatEmbouchure"/>
                  <other-technical smufl="vocalMouthOpen"/>
                  <other-technical smufl="harpSalzedoDampBelow"/>
                  <other-technical smufl="stringsTripleChopOutward"/>
                </technical></notations></note>
                </measure></part></score-partwise>""";
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var scene = Layout.engrave(score, 100);
        var marks = signs(scene);
        if (marks.size() != 5 || !marks.stream().map(Glyph::code).toList()
                .containsAll(List.of(0xe7f5, 0xe5fb, 0xe642, 0xe699, 0xee8b)))
            throw new AssertionError("Extended playing signs " + marks);
        double staff = scene.anchors().get(0).top();
        for (var g : marks)
            if (g.code() == 0xe699 ? g.y() - 1.38 <= staff + 4 : g.y() >= staff)
                throw new AssertionError("Playing sign placement " + g);
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <Symbol><name>accdnPull</name></Symbol>
                <StaffText><text>try <sym>stringsDownBowBeyondBridge</sym></text></StaffText>
                <Chord><durationType>quarter</durationType>
                  <Articulation><subtype>guitarBarreHalf</subtype></Articulation>
                  <Articulation><subtype>keyboardBebung4DotsBelow</subtype></Articulation>
                  <Note><pitch>67</pitch></Note>
                </Chord></voice></Measure></Staff></Score></museScore>""";
        var root = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        var imported = Layout.engrave(MuseScore.read(root, null), 100);
        if (!signs(imported).stream().map(Glyph::code).toList().containsAll(List.of(0xe849, 0xe66d))
                || Scene.leaves(imported.ink()).noneMatch(i -> i instanceof SymbolMark symbol && symbol.glyph().code() == 0xe8cc)
                || Scene.leaves(imported.ink()).noneMatch(i -> i instanceof Label l && l.value().equals("try \uee84")))
            throw new AssertionError("Native playing signs " + signs(imported));
    }

    private static void attachedSymbols() throws Exception {
        String xml = """
                <score-partwise><part><measure>
                <note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations>
                  <other-notation type="single" smufl="stringsHarmonic"/>
                  <other-notation type="single" smufl="pictXyl"/>
                  <other-notation type="single" smufl="pictXyl" placement="below"/>
                  <other-notation type="single" smufl="pictMar" print-object="no"/>
                  <other-notation type="start" smufl="miscEyeglasses"/>
                  <articulations><other-articulation smufl="stringsUpBow"/></articulations>
                  <ornaments><other-ornament smufl="keyboardBebung3DotsBelow"/></ornaments>
                </notations>
                <notations><technical><harmonic/><up-bow/><other-technical smufl="pictXyl"/></technical></notations>
                </note></measure></part></score-partwise>""";
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var directions = score.staves().get(0).get(0).directions();
        if (directions.size() != 5 || directions.stream().filter(Score.Direction::below).count() != 2
                || directions.stream().filter(d -> d.value().equals("pictXyl")).count() != 2
                || directions.stream().anyMatch(d -> d.eventIndex() != 0))
            throw new AssertionError("Duplicate or lost MusicXML note symbols " + directions);
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <Chord><durationType>quarter</durationType>
                <Articulation><subtype>stringsHarmonic</subtype></Articulation>
                <Note><pitch>64</pitch>
                  <Symbol><name>stringsHarmonic</name></Symbol>
                  <Symbol><name>noteheadParenthesisLeft</name></Symbol>
                  <Symbol><visible>0</visible><name>miscEyeglasses</name></Symbol>
                </Note>
                <Note><pitch>67</pitch>
                  <Symbol><name>stringsHarmonic</name></Symbol>
                  <Symbol><name>pictXyl</name><placement>below</placement></Symbol>
                </Note></Chord></voice></Measure></Staff></Score></museScore>""";
        var root = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        var nativeScore = MuseScore.read(root, null);
        var marks = nativeScore.staves().get(0).get(0).directions();
        if (!marks.stream().map(Score.Direction::eventIndex).toList().equals(List.of(0, 1, 1))
                || !marks.get(2).below() || !marks.get(2).value().equals("pictXyl"))
            throw new AssertionError("Native symbols must stay with their chord tones " + marks);
    }
}
