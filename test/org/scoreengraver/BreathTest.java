package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class BreathTest {
    private static final String XML = "<score-partwise><part><measure>%s</measure></part></score-partwise>";
    private static final String NOTE = "<note><pitch><step>A</step><octave>4</octave></pitch>"
            + "<duration>1</duration><type>quarter</type><notations><articulations>%s</articulations></notations></note>";

    private static List<Glyph> pauses(Scene scene) {
        return scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() >= 0xe4ce && g.code() <= 0xe4d5).toList();
    }

    static void run(Path file) throws Exception {
        String[] shapes = {"comma", "tick", "upbow", "salzedo", "normal", "thick", "short", "curved"};
        String[] names = {"breathMarkComma", "breathMarkTick", "breathMarkUpbow", "breathMarkSalzedo",
                "caesura", "caesuraThick", "caesuraShort", "caesuraCurved"};
        int[] codes = {0xe4ce, 0xe4cf, 0xe4d0, 0xe4d5, 0xe4d1, 0xe4d2, 0xe4d3, 0xe4d4};
        String nativeScore = "<museScore><Score><Staff><Measure><voice>%s</voice></Measure></Staff></Score></museScore>";
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>69</pitch><tpc>17</tpc></Note></Chord>";
        for (int i = 0; i < shapes.length; i++) {
            String tag = i < 4 ? "breath-mark" : "caesura";
            String sign = "<%s>%s</%s>".formatted(tag, shapes[i], tag);
            for (String input : List.of(XML.formatted(NOTE.formatted(sign).repeat(4)),
                    nativeScore.formatted((chord + "<Breath><symbol>" + names[i] + "</symbol></Breath>").repeat(4)))) {
                Files.writeString(file, input);
                var score = ScoreFiles.read(file);
                var scene = Layout.engrave(score, 55);
                var marks = pauses(scene);
                if (marks.size() != 4 || score.staves().get(0).get(0).events().get(3).onset().quarters() != 3)
                    throw new AssertionError("Pause count or timing " + names[i]);
                for (int j = 0; j < 4; j++) {
                    var mark = marks.get(j);
                    if (mark.code() != codes[i] || mark.x() <= scene.anchors().get(j).x()
                            || j < 3 && mark.x() >= scene.anchors().get(j + 1).x())
                        throw new AssertionError("Pause position " + names[i]);
                }
            }
        }
        String grace = NOTE.replace("<duration>1</duration>", "").replace("<note>", "<note><grace/>")
                .replace("quarter", "eighth").formatted("<breath-mark placement='below'/>");
        Files.writeString(file, XML.formatted(grace + NOTE.formatted("<caesura print-object='no'/>")));
        var scene = Layout.engrave(ScoreFiles.read(file), 55);
        var marks = pauses(scene);
        if (marks.size() != 1 || marks.get(0).x() <= scene.anchors().get(0).x()
                || marks.get(0).x() >= scene.anchors().get(1).x() || marks.get(0).y() <= scene.anchors().get(0).top() + 4)
            throw new AssertionError("Breath after grace note");
    }
}
