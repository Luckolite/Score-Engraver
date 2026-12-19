package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Signed staff-space checks for automatic and manually adjusted free stems. */
final class StemTest {
    private static final String SCORE = "<museScore><Score><Staff><Measure><voice>%s</voice></Measure></Staff></Score></museScore>";
    private static final String CHORD = """
            <Chord><durationType>quarter</durationType><StemDirection>%s</StemDirection>
              <Stem><userLen>%s</userLen></Stem>
              <Note><pitch>67</pitch><tpc>15</tpc><mirror>%s</mirror></Note></Chord>
            """;

    private static Scene render(Path file, String input) throws Exception {
        Files.writeString(file, input);
        return Layout.engrave(ScoreFiles.read(file), 95);
    }

    private static List<Line> stems(Scene scene) {
        return scene.ink().stream().filter(Line.class::isInstance).map(Line.class::cast)
                .filter(l -> l.thickness() == .12).toList();
    }

    private static void near(double actual, double expected) {
        if (Math.abs(actual - expected) > .001) throw new AssertionError(actual + " vs " + expected);
    }

    static void run(Path file) throws Exception {
        var adjusted = render(file, SCORE.formatted(CHORD.formatted("up", 1.5, "right")
                + CHORD.formatted("up", -1, "left") + CHORD.formatted("down", 1.5, "left")
                + CHORD.formatted("down", -1, "right")));
        var lines = stems(adjusted);
        var heads = adjusted.ink().stream().filter(op -> op instanceof Glyph g && g.code() == 0xe0a4)
                .map(Glyph.class::cast).toList();
        double[] lengths = {5, 2.5, -4, -1.5};
        for (int i = 0; i < lengths.length; i++) {
            var a = adjusted.anchors().get(i);
            var line = lines.get(i);
            near(line.y() - line.endY(), lengths[i]);
            Glyph head = heads.get(i);
            double radius = Notehead.radius(head.code()) * head.scale();
            near(2 * radius, 1.2744);
            near(head.x() + radius, a.headX());
            double inset = radius - line.thickness() / 2;
            near(a.headX() - line.x(), i == 0 || i == 3 ? inset : -inset);
            near(a.y(), line.y());
        }

        String note = "<Chord><durationType>quarter</durationType><Note><pitch>%d</pitch><tpc>%d</tpc></Note></Chord>";
        var range = render(file, SCORE.formatted(note.formatted(48, 14) + note.formatted(71, 19)
                + note.formatted(89, 13)));
        lines = stems(range);
        near(lines.get(0).endY(), range.anchors().get(0).top() + 2);
        near(lines.get(1).y() - lines.get(1).endY(), -3);
        near(lines.get(2).endY(), range.anchors().get(2).top() + 2);

        for (var type : List.of("eighth", "16th", "32nd", "64th")) {
            String flagged = CHORD.replace("quarter", type).formatted("up", .5, "left");
            var single = render(file, SCORE.formatted(flagged));
            var stem = stems(single).get(0);
            var flag = single.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                    .filter(g -> g.code() >= 0xe240 && g.code() < 0xe250).findFirst().orElseThrow();
            near(flag.y(), stem.endY());
            double extra = switch (type) { case "32nd" -> .75; case "64th" -> 1.5; default -> 0; };
            near(stem.y() - stem.endY(), 4 + extra);
        }

        String dotted = """
                <Chord><dots>1</dots><durationType>eighth</durationType><StemDirection>up</StemDirection>
                  <Stem><userLen>%s</userLen></Stem><Note><pitch>67</pitch><tpc>15</tpc>
                  <dotPosition>%s</dotPosition></Note></Chord>
                """;
        var beamed = render(file, SCORE.formatted(dotted.formatted(2, "up") + dotted.formatted(-1, "down")));
        lines = stems(beamed);
        near(lines.get(0).endY(), lines.get(1).endY());
        var xml = render(file, """
                <score-partwise><part><measure>
                  <attributes><divisions>2</divisions><time><beats>3</beats><beat-type>4</beat-type></time></attributes>
                  <note><pitch><step>G</step><octave>4</octave></pitch><duration>3</duration>
                    <type>quarter</type><dot placement="above"/></note>
                  <note><pitch><step>G</step><octave>4</octave></pitch><duration>3</duration>
                    <type>quarter</type><dot placement="below"/></note>
                </measure></part></score-partwise>
                """);
        for (var scene : List.of(beamed, xml)) {
            var dots = scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                    .filter(g -> g.code() == 0xe1e7).toList();
            near(dots.get(0).y() - scene.anchors().get(0).y(), -.5);
            near(dots.get(1).y() - scene.anchors().get(1).y(), .5);
        }
    }
}
