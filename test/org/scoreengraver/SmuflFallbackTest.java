package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class SmuflFallbackTest {
    static void run() throws Exception {
        nativeLiteralSymbols();
        musicXmlLiteralSymbols();
    }

    private static void nativeLiteralSymbols() throws Exception {
        String score = """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score>
                <Part><Staff id="1"/><Instrument><longName>Solo</longName></Instrument></Part>
                <Staff id="1"><Measure><voice>
                <Symbol><name>chantPunctum</name></Symbol>
                <StaffText><text>Chant <sym>mensuralBlackBrevis</sym> cue</text></StaffText>
                <StaffText><text><sym>metNoteQuarterUp</sym><sym>space</sym><sym>metAugmentationDot</sym> = 90</text></StaffText>
                <Chord><durationType>half</durationType><Note><pitch>60</pitch><tpc>14</tpc>
                  <Symbol><name>noteheadCircledBlack</name><offset x="1" y="-1"/></Symbol></Note></Chord>
                <Symbol><name>notARealSmuflName</name></Symbol>
                <Chord><durationType>half</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var model = nativeScore(score);
        var scene = Layout.engrave(model, 105);
        var marks = symbols(scene);
        check(marks.stream().map(m -> m.glyph().code()).toList().equals(List.of(0xe990, 0xe0e4)),
                "unknown standalone and note-attached SMuFL names use the standard mapping");
        check(Math.abs(marks.get(1).glyph().y() - scene.anchors().get(0).y() + 1) < 1e-8,
                "literal fallback retains note-local position");
        var label = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.value().startsWith("Chant")).findFirst().orElseThrow();
        check(label.value().equals("Chant \ue952 cue") && Metronome.MUSIC.matcher("\ue952").matches()
                && Metronome.unicode("\ue952").equals("mensural black brevis"), "literal inline music run and copy text");
        String dotted = Metronome.symbol("metNoteQuarterUp") + Metronome.symbol("metAugmentationDot") + " = 90";
        check(Scene.leaves(scene.ink()).anyMatch(op -> op instanceof Label l && l.value().equals(dotted)),
                "legacy explicit spacer retains one metronome dot spacing");
        String svg = Svg.render(scene, new byte[0]);
        check(svg.contains("class='Symbol'"), "standalone semantic symbol group");
        check(svg.contains("font:1.616px music' baseline-shift='0.808'>&#59730;"),
                "native musical text glyph uses its text optical scale and fallback baseline");
    }

    private static void musicXmlLiteralSymbols() throws Exception {
        var model = parse("""
                <measure>
                <direction><direction-type><other-direction smufl='chantPunctum'/></direction-type></direction>
                <direction><direction-type><percussion><other-percussion smufl='pictCrushStem'/></percussion></direction-type></direction>
                <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                  <notations><other-notation type='single' smufl='mensuralBlackBrevis'/>
                    <technical><other-technical smufl='figbass4Raised' placement='below'/></technical>
                    <articulations><other-articulation smufl='kievanCClef'/></articulations>
                    <ornaments><other-ornament smufl='wiggleCircular'/></ornaments>
                  </notations></note>
                </measure>
                """);
        var scene = Layout.engrave(model, 105);
        var marks = symbols(scene);
        check(marks.size() == 6 && marks.stream().map(m -> m.glyph().code()).toList()
                .containsAll(List.of(0xe990, 0xe952, 0xea56, 0xec30, 0xeac9)), "MusicXML explicit literal directions and notations");
        var inventory = new java.util.TreeMap<String, Integer>();
        Reference.count(scene, inventory);
        check(inventory.getOrDefault("Note", 0) == 1 && inventory.getOrDefault("Symbol", 0) == 2
                        && inventory.getOrDefault("Articulation", 0) == 3 && inventory.getOrDefault("Ornament", 0) == 1,
                "literal technique signs do not create rhythmic notes");
        check(InstrumentDirection.find("pictXyl") != null && InstrumentDirection.find("chantPunctum") == null,
                "specialized instrument registry is preserved");
    }

    private static List<SymbolMark> symbols(Scene scene) {
        return Scene.leaves(scene.ink()).filter(SymbolMark.class::isInstance).map(SymbolMark.class::cast).toList();
    }
}
