package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.scoreengraver.Scene.*;

final class CueTest {
    private static void close(double actual, double expected, String label) {
        if (Math.abs(actual - expected) > 1e-6) throw new AssertionError(label + " " + actual + " vs " + expected);
    }

    static void run() throws Exception {
        String source = Files.readString(Path.of("examples/cue-notes.musicxml"));
        for (double scale : new double[]{.7, .6}) {
            String xml = source.replace(">70<", ">" + scale * 100 + "<");
            Score score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            var scene = Layout.engrave(score, 140);
            close(scene.anchors().size(), 10, "cue anchors");
            var bar = score.staves().get(0).get(0);
            close(bar.events().get(4).onset().quarters(), 3, "cue duration");
            var heads = scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                    .filter(g -> g.code() == 0xe0a4).toList();
            close(heads.size(), 8, "filled heads");
            close(heads.stream().filter(g -> Math.abs(g.scale() / 1.08 - scale) < 1e-6).count(), 5, "small heads");
            var rest = scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                    .filter(g -> g.code() == 0xe4e5).findFirst().orElseThrow();
            close(rest.scale(), scale, "cue rest");
            var beam = scene.ink().stream().filter(Beam.class::isInstance).map(Beam.class::cast).findFirst().orElseThrow();
            close(Math.abs(beam.thickness()), .5 * scale, "cue beam");
            var stems = scene.ink().stream().filter(Line.class::isInstance).map(Line.class::cast).filter(Line::stem).toList();
            close(stems.get(0).thickness(), Chord.STEM_WIDTH * scale, "cue stem");
            close(stems.get(4).thickness(), Chord.STEM_WIDTH, "mixed chord stem");
            for (var chord : Chord.plan(score.staves().get(0).get(1))) {
                if (chord.heads().size() != 2) continue;
                for (var head : chord.heads()) {
                    var note = score.staves().get(0).get(1).events().get(head.index());
                    close(chord.direction() * head.offset() + note.headScale() * Notehead.NORMAL.printedRadius(4),
                            Notehead.NORMAL.printedRadius(4), "head edge on stem");
                }
            }
        }
        String nativeXml = """
                <museScore><Score><Style><smallNoteMag>0.6</smallNoteMag></Style><Staff id="1"><Measure><voice>
                <Chord><small>1</small><durationType>quarter</durationType>
                <Note><small>1</small><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                <Rest><small>1</small><durationType>quarter</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var root = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        var scene = Layout.engrave(MuseScore.read(root, null), 100);
        var glyphs = scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
        close(glyphs.stream().filter(g -> g.code() == 0xe0a4).findFirst().orElseThrow().scale(),
                .36 * 1.08, "nested small note");
        close(glyphs.stream().filter(g -> g.code() == 0xe4e5).findFirst().orElseThrow().scale(), .6, "native rest");
    }
}
