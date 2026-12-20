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
}
