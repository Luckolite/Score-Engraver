package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Independent input pairs exercise shape, side and the target of a pause. */
final class FermataTest {
    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static List<Glyph> holds(Scene scene) {
        return scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() >= 0xe4c0 && g.code() <= 0xe4cd || g.code() == 0xe4d6).toList();
    }

    static void run(Path file) throws Exception {
        String[] shapes = {"normal", "double-angled", "angled", "square", "double-square",
                "double-dot", "half-curve", "curlew"};
        String[] nativeNames = {"fermata", "fermataVeryShort", "fermataShort", "fermataLong",
                "fermataVeryLong", "fermataLongHenze", "fermataShortHenze", "curlewSign"};
        String xml = "<score-partwise><part><measure>%s</measure></part></score-partwise>";
        String nativeScore = "<museScore><Score><Staff><Measure><voice>%s</voice></Measure></Staff></Score></museScore>";
        for (int i = 0; i < shapes.length; i++) {
            var above = "<fermata type='upright'>" + shapes[i] + "</fermata>";
            var below = above.replace("upright", "inverted");
            String note = "<note><rest/><duration>1</duration><type>quarter</type><notations>%s</notations></note>";
            String rest = "<Rest><durationType>quarter</durationType></Rest>";
            String hold = "<Fermata><subtype>" + nativeNames[i] + "%s</subtype>%s</Fermata>";
            boolean curlew = i == 7;
            String pair = hold.formatted(curlew ? "" : "Above", "") + rest
                    + hold.formatted(curlew ? "" : "Below", "<placement>below</placement>") + rest;
            for (String input : List.of(xml.formatted(note.formatted(above) + note.formatted(below)),
                    nativeScore.formatted(pair))) {
                Files.writeString(file, input);
                Scene scene = Layout.engrave(ScoreFiles.read(file), 100);
                var marks = holds(scene);
                int code = curlew ? 0xe4d6 : 0xe4c0 + 2 * i;
                require(marks.size() == 2 && marks.get(0).code() == code
                        && marks.get(1).code() == (curlew ? code : code + 1), shapes[i]);
                double top = scene.anchors().get(0).top();
                require(marks.get(0).y() < top && marks.get(1).y() > top + 4, "hold side");
            }
        }

        Files.writeString(file, xml.formatted("""
                <barline location="left"><repeat direction="forward"/><fermata>angled</fermata></barline>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration>
                  <type>quarter</type><notations><fermata/></notations></note>
                <note><chord/><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration>
                  <type>quarter</type><notations><fermata/></notations></note>
                """));
        var repeat = Layout.engrave(ScoreFiles.read(file), 100);
        var signsAtStart = holds(repeat);
        require(signsAtStart.size() == 2, "one hold for the chord and one at the opening repeat");
        var opening = repeat.ink().stream().filter(Line.class::isInstance).map(Line.class::cast)
                .filter(l -> l.thickness() == .55).findFirst().orElseThrow();
        require(Math.abs(signsAtStart.get(0).x() + 1.21 - (opening.x() + .275)) < .001, "opening repeat centre");

        String music = """
                <note><rest measure="yes"/><duration>4</duration>
                  <notations><fermata/><fermata print-object="no">square</fermata></notations></note>
                <barline location="right"><bar-style>light-heavy</bar-style>
                  <fermata>angled</fermata><fermata type="inverted">square</fermata></barline>
                """;
        String nativeBar = """
                <Fermata><subtype>fermataAbove</subtype></Fermata>
                <Rest><durationType>measure</durationType></Rest>
                <Fermata><subtype>fermataShortAbove</subtype></Fermata>
                <Fermata><subtype>fermataLongBelow</subtype></Fermata>
                <BarLine><subtype>end</subtype></BarLine>
                """;
        for (String input : List.of(xml.formatted(music), nativeScore.formatted(nativeBar))) {
            Files.writeString(file, input);
            var score = ScoreFiles.read(file);
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var signs = holds(scene);
            require(signs.size() == 3, "rest and both barline holds");
            require(Math.abs(signs.get(0).x() + 1.21 - scene.anchors().get(0).headX()) < .001, "rest centre");
            var heavy = scene.ink().stream().filter(Line.class::isInstance).map(Line.class::cast)
                    .filter(l -> l.thickness() == .55).findFirst().orElseThrow();
            double center = heavy.x() + .275 - (.18 + .37 + .55) / 2;
            require(signs.get(1).code() == 0xe4c4 && signs.get(2).code() == 0xe4c7
                    && Math.abs(signs.get(1).x() + 1.21 - center) < .001
                    && Math.abs(signs.get(2).x() + 1.21 - center) < .001, "final barline centre");
        }
    }
}
