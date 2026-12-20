package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class InstrumentDirectionTest {
    private static List<Glyph> glyphs(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
    }

    private static void harp(Scene scene) {
        var pedals = glyphs(scene).stream().filter(g -> g.code() >= 0xe680 && g.code() <= 0xe683)
                .sorted(Comparator.comparingDouble(Glyph::x)).toList();
        var expected = List.of(0xe680, 0xe681, 0xe682, 0xe683, 0xe680, 0xe681, 0xe682, 0xe680);
        if (!pedals.stream().map(Glyph::code).toList().equals(expected))
            throw new AssertionError("Harp order or divider " + pedals);
        for (int i = 0; i < pedals.size(); i++) {
            if (Math.abs(pedals.get(i).x() - pedals.get(0).x() - i) > .001 || pedals.get(i).y() != pedals.get(0).y())
                throw new AssertionError("Harp pedals should form one continuous diagram");
        }
    }

    static void run() throws Exception {
        denseSymbols();
        var scene = Layout.engrave(ScoreFiles.read(Path.of("examples/instrument-directions.musicxml")), 145);
        harp(scene);
        tunings(scene);
        var marks = glyphs(scene);
        var codes = marks.stream().map(Glyph::code).toList();
        if (!codes.containsAll(List.of(0xe638, 0xe639, 0xec62, 0xe616, 0xe617, 0xe860, 0xe861, 0xe8c6))
                || codes.stream().filter(i -> i == 0xe863).count() != 2 || codes.stream().filter(i -> i == 0xe8ca).count() != 4)
            throw new AssertionError("Instrument directions " + codes);
        double top = scene.anchors().get(0).top();
        for (Glyph g : marks) {
            if ((g.code() == 0xe639 || g.code() == 0xe617 || g.code() == 0xe8c6) && g.y() <= top + 4)
                throw new AssertionError("Above/below instrument placement " + g);
        }
        if (scene.ink().stream().noneMatch(i -> i instanceof Label l && l.value().equals("mute")))
            throw new AssertionError("Other direction text");
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <StaffText><text><sym>miscEyeglasses</sym></text></StaffText>
                <StaffText><text><sym>stringsMuteOn</sym></text></StaffText>
                <Symbol><name>stringsMuteOff</name><visible>0</visible></Symbol>
                <Symbol><name>accdnRH3RanksClarinet</name></Symbol>
                <StaffText><text><sym>accdnLH3RanksTuttiSquare</sym></text></StaffText>
                <StaffText><text><sym>stringsHarmonic</sym></text></StaffText>
                <StaffText><text>con <sym>stringsMuteOn</sym></text></StaffText>
                <StaffText><text><b><sym>pictSnareDrum</sym></b> + <sym>pictTriangle</sym></text></StaffText>
                <StaffText><text>pictTriangle</text></StaffText>
                <StaffText><text>plain <sym>unknownSymbol</sym>cue</text></StaffText>
                <StaffText><visible>0</visible><text>hide <sym>stringsMuteOff</sym></text></StaffText>
                <HarpPedalDiagram><pedalState>
                <string name="2">2</string><string name="1">1</string><string name="0">0</string>
                <string name="3">0</string><string name="4">1</string><string name="5">2</string>
                <string name="6">0</string></pedalState></HarpPedalDiagram>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>""";
        var nativeRoot = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        Scene imported = Layout.engrave(MuseScore.read(nativeRoot, null), 85);
        harp(imported);
        var nativeCodes = glyphs(imported).stream().map(Glyph::code).toList();
        if (!nativeCodes.containsAll(List.of(0xec62, 0xe616, 0xe8a1, 0xe8c5, 0xe614)) || nativeCodes.contains(0xe617))
            throw new AssertionError("Native staff symbols and visibility " + nativeCodes);
        var cues = Scene.leaves(imported.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.WORDS).map(Label::value).toList();
        if (cues.size() != 4 || !cues.containsAll(List.of("con \ue616", "\ue6d1 + \ue700", "pictTriangle", "plain cue")))
            throw new AssertionError("Mixed and literal staff text " + cues);
        if (!Metronome.MUSIC.matcher("\ue6d1\ue700").matches()
                || !Metronome.unicode("\ue6d1").equals("snare drum")
                || !Metronome.unicode("\ue700").equals("triangle")
                || Metronome.ascent("\ue700") < 2.3 || InstrumentDirection.extraWidth("\ue700", 2) < 1)
            throw new AssertionError("Inline glyph font, text equivalent or bounds");
        writtenPedals();
        for (int code = 0xe8a0; code <= 0xe8c5; code++) {
            String sign = Character.toString(code);
            if (!Metronome.contains(sign) || !Metronome.MUSIC.matcher(sign).matches()
                    || !Metronome.unicode(sign).startsWith("accordion "))
                throw new AssertionError("Accordion rank " + Integer.toHexString(code));
        }
    }

    private static void tunings(Scene scene) throws Exception {
        var arrows = glyphs(scene).stream().filter(g -> g.code() >= 0xe00b && g.code() <= 0xe00d).toList();
        TestScores.check(arrows.size() == 3 && arrows.stream().map(Glyph::code).distinct().count() == 3,
                "all staff division arrows");
        TestScores.check(scene.ink().stream().anyMatch(i -> i instanceof Label l &&
                l.value().equals("\ue834 = E5   \ue835 = B\u266d4   \ue836 = F\u266f4")), "spelled string tunings");
        var partial = TestScores.parse("""
                <measure><direction placement="below"><direction-type><scordatura>
                  <accord><tuning-step>G</tuning-step><tuning-alter>-0.333</tuning-alter>
                    <tuning-octave>3</tuning-octave></accord>
                  <accord string="12"><tuning-step>D</tuning-step><tuning-octave>2</tuning-octave></accord>
                </scordatura></direction-type></direction></measure>
                """);
        var cue = partial.staves().get(0).get(0).directions().get(0);
        TestScores.check(cue.below() && cue.value().equals("G3 (-33.3\u00a2)   \ue84c = D2"),
                "preserve fractional and unnumbered tunings");
    }

    private static void writtenPedals() throws Exception {
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <HarpPedalDiagram><isDiagram>0</isDiagram>
                <text>E<sym>csymAccidentalFlat</sym> F<sym>csymAccidentalNatural</sym> <br/>D<sym>csymAccidentalSharp</sym></text>
                </HarpPedalDiagram>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                <HarpPedalDiagram><isDiagram>0</isDiagram><placement>above</placement>
                <pedalState><string name="0">1</string><string name="1">1</string></pedalState>
                <text>D<sym>csymAccidentalNatural</sym></text></HarpPedalDiagram>
                <Chord><durationType>quarter</durationType><Note><pitch>69</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>""";
        var root = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        Score score = MuseScore.read(root, null);
        var cues = score.staves().get(0).get(0).directions();
        if (cues.size() != 2 || !cues.get(0).below() || cues.get(1).below()
                || !cues.get(0).value().equals("E\u266d F\u266e\nD\u266f") || !cues.get(1).value().equals("D\u266e"))
            throw new AssertionError("Written harp changes " + cues);
        var scene = Layout.engrave(score, 85);
        if (glyphs(scene).stream().anyMatch(g -> g.code() >= 0xe680 && g.code() <= 0xe683))
            throw new AssertionError("Unexpected pedal diagram for written changes");
    }

    private static void denseSymbols() {
        for (boolean below : new boolean[]{false, true}) {
            var expressions = new Expressions();
            var ink = new java.util.ArrayList<Ink>();
            for (int i = 0; i < 20; i++)
                expressions.add(new Score.Direction(Score.Time.ZERO, Score.Mark.INSTRUMENT_SYMBOL,
                        "pictXyl", below), 8 + i * 2.8);
            expressions.add(new Score.Direction(Score.Time.ZERO, Score.Mark.WORDS, "cue", below), 9);
            expressions.finish(ink, 0, 0, 78, 20, 4, 85);
            var signs = ink.stream().filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
            if (signs.size() != 20 || signs.stream().map(Glyph::y).distinct().count() != 2)
                throw new AssertionError("Dense instrument cues should alternate rows " + signs);
            double inner = signs.get(0).y(), outer = signs.get(1).y();
            if (below ? inner < 26 || outer < inner + 2.9 : inner > 19.6 || outer > inner - 2.9)
                throw new AssertionError("Instrument cue clearance");
            var cue = ink.stream().filter(Label.class::isInstance).map(Label.class::cast).findFirst().orElseThrow();
            if (below ? cue.y() <= outer + 1 : cue.y() >= outer - 2.5)
                throw new AssertionError("Text must still clear instrument signs");
        }
    }
}
