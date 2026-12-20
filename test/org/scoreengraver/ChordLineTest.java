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

    static void run() throws Exception {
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
    }
}
