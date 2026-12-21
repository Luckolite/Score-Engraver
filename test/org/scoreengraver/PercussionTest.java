package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class PercussionTest {
    private static List<Glyph> symbols(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() >= 0xe6a0 && g.code() <= 0xe7ff).toList();
    }

    static void run() throws Exception {
        Scene scene = Layout.engrave(ScoreFiles.read(Path.of("examples/percussion.musicxml")), 155);
        var expected = List.of(0xe6c1, 0xe700, 0xe6f2, 0xe6a1, 0xe6d1, 0xe750, 0xe6d0, 0xe72a,
                0xe7de, 0xe7d8, 0xe7d6, 0xe7d1, 0xe773, 0xe78c, 0xe79f, 0xe7cb);
        var marks = symbols(scene);
        if (!marks.stream().map(Glyph::code).toList().equals(expected))
            throw new AssertionError("Percussion directions " + marks);
        for (int i = 0; i < marks.size(); i++) {
            var g = marks.get(i);
            double top = scene.anchors().get(i).top();
            if (i == 4 || i == 7 || i == 11 ? g.y() <= top + 4 : g.y() >= top)
                throw new AssertionError("Percussion sign side " + i);
        }

        String xml = """
                <score-partwise><part><measure>
                <direction><direction-type><percussion><stick><stick-type>yarn</stick-type>
                  <stick-material>shaded</stick-material></stick></percussion></direction-type></direction>
                <direction print-object="no"><direction-type><percussion><glass>glass harp</glass>
                  </percussion></direction-type></direction>
                <direction><direction-type><percussion><other-percussion smufl="pictClaves"/>
                  </percussion></direction-type></direction>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
                </measure></part></score-partwise>""";
        var other = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), 90);
        if (symbols(other).size() != 1 || symbols(other).get(0).code() != 0xe6f2
                || other.ink().stream().noneMatch(op -> op instanceof Label l && l.value().equals("shaded yarn stick")))
            throw new AssertionError("Custom sign, hidden directions or text fallback");
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <StaffText><text><sym>pictGlsp</sym></text></StaffText>
                <Symbol><name>pictBeaterHardYarnDown</name></Symbol>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>""";
        var nativeRoot = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        var nativeScene = Layout.engrave(MuseScore.read(nativeRoot, null), 80);
        if (!symbols(nativeScene).stream().map(Glyph::code).toList().equals(List.of(0xe6a0))
                || Scene.leaves(nativeScene.ink()).noneMatch(op -> op instanceof SymbolMark mark && mark.glyph().code() == 0xe7ab))
            throw new AssertionError("Native percussion staff symbols");
    }
}
