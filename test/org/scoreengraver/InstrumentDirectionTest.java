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
        var scene = Layout.engrave(ScoreFiles.read(Path.of("examples/instrument-directions.musicxml")), 145);
        harp(scene);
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
        if (!nativeCodes.containsAll(List.of(0xec62, 0xe616)) || nativeCodes.contains(0xe617))
            throw new AssertionError("Native staff symbols and visibility " + nativeCodes);
    }
}
