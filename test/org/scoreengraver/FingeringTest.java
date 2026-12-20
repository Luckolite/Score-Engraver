package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.Mark.FINGERING;

final class FingeringTest {
    private static List<Label> fingers(Scene scene) {
        return scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == FINGERING).toList();
    }

    static void run() throws Exception {
        var study = Layout.engrave(ScoreFiles.read(Path.of("examples/fingering.musicxml")), 100);
        var labels = fingers(study);
        var expected = List.of("1⁀2", "(4)", "3", "5‿3", "0", "p", "2", "i", "m", "a");
        if (!labels.stream().map(Label::value).toList().containsAll(expected) || labels.size() != expected.size())
            throw new AssertionError("Fingering labels " + labels);
        var strings = labels.stream().filter(l -> l.style().enclosure().shape() == Enclosure.Shape.CIRCLE).toList();
        if (strings.size() != 1 || !strings.get(0).value().equals("2")
                || strings.get(0).y() <= study.anchors().get(4).top() + 4)
            throw new AssertionError("Standalone string position or duplicate fret number");
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice><Chord>
                  <durationType>quarter</durationType><Note><pitch>69</pitch>
                  <Fingering><style>string_number</style><text>4</text></Fingering>
                  </Note></Chord></voice></Measure></Staff></Score></museScore>
                """;
        var nativeRoot = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        var nativeLabels = fingers(Layout.engrave(MuseScore.read(nativeRoot, null), 70));
        if (nativeLabels.size() != 1 || !nativeLabels.get(0).style().equals(strings.get(0).style()))
            throw new AssertionError("Native string number enclosure");
        String svg = Svg.render(study, new byte[0]);
        for (int code : new int[] {0xed20, 0xed21, 0xed28, 0xed29, 0xed17, 0xed19, 0xed1a, 0xed1b})
            if (!svg.contains("&#" + code + ";")) throw new AssertionError("Missing fingering glyph " + code);
        if (svg.contains("&#" + 0xed10 + ";") || !svg.contains(">0</text>"))
            throw new AssertionError("Ordinary digits should remain text");

        String xml = """
                <score-partwise><part><measure>
                <note><pitch><step>F</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><technical><fingering>1</fingering></technical></notations>
                <notations print-object="no"><technical><string>3</string></technical></notations></note>
                <note><chord/><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><technical><fingering substitution="yes">2</fingering></technical></notations></note>
                </measure></part></score-partwise>
                """;
        var chord = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), 70);
        if (fingers(chord).size() != 2) throw new AssertionError("Unexpected chord fingering or hidden string");
    }
}
