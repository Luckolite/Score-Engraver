package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Tremolos change ink, never the cursor or the duration of an imported event. */
final class TremoloTest {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static List<Beam> strokes(Scene scene, Stroke kind) {
        return scene.ink().stream().filter(Beam.class::isInstance).map(Beam.class::cast)
                .filter(b -> b.stroke() == kind).toList();
    }

    private static String note(String type, String tremolo) {
        return "<note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration><type>" + type
                + "</type><notations><ornaments>" + tremolo + "</ornaments></notations></note>";
    }

    static void run(Path file) throws Exception {
        String xml = "<score-partwise><part><measure>%s</measure></part></score-partwise>";
        String start = note("half", "<tremolo type='start'>3</tremolo>");
        String end = note("half", "<tremolo type='stop'>3</tremolo>");
        String music = note("quarter", "<tremolo>2</tremolo>") + start + end
                + note("quarter", "<tremolo type='unmeasured'>0</tremolo>");
        String chord = "<Chord><durationType>%s</durationType>%s<Note><pitch>62</pitch><tpc>16</tpc></Note></Chord>";
        String duration = "<duration>1/4</duration>";
        String nativeScore = "<museScore><Score><Staff><Measure><voice>"
                + chord.formatted("quarter", "<Tremolo><subtype>r16</subtype></Tremolo>")
                + chord.formatted("half", duration + "<TremoloTwoChord><subtype>c32</subtype></TremoloTwoChord>")
                + chord.formatted("half", duration)
                + chord.formatted("quarter", "<TremoloSingleChord><subtype>buzzroll</subtype></TremoloSingleChord>")
                + "</voice></Measure></Staff></Score></museScore>";
        for (String input : List.of(xml.formatted(music), nativeScore)) {
            Files.writeString(file, input);
            var score = ScoreFiles.read(file);
            var events = score.staves().get(0).get(0).events();
            require(events.size() == 4 && events.get(1).value() == 2, "written half notes");
            for (int i = 0; i < 4; i++)
                require(events.get(i).onset().quarters() == i && events.get(i).duration().quarters() == 1,
                        "preserve sounding duration");
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var pair = strokes(scene, Stroke.ALTERNATING);
            require(pair.size() == 3 && strokes(scene, Stroke.TREMOLO).size() == 2, "tremolo stroke counts");
            require(strokes(scene, Stroke.BEAM).isEmpty(), "no extra connecting beam");
            require(scene.ink().stream().anyMatch(i -> i instanceof Glyph g && g.code() == 0xe22a), "buzz roll");
            for (var stroke : pair)
                require(stroke.x() > scene.anchors().get(1).headX() + .53
                        && stroke.endX() < scene.anchors().get(2).headX() + .53, "inset tremolo ends");
        }

        Files.writeString(file, xml.formatted(start + note("half", "")));
        require(strokes(Layout.engrave(ScoreFiles.read(file), 100), Stroke.ALTERNATING).isEmpty(),
                "unclosed XML pair cannot consume a plain note");
        String inner = note("whole", "<tremolo>3</tremolo>").replace("<note>", "<note><chord/>")
                .replace("<step>D", "<step>F");
        Files.writeString(file, xml.formatted(note("whole", "") + inner));
        var whole = Layout.engrave(ScoreFiles.read(file), 100);
        require(strokes(whole, Stroke.TREMOLO).size() == 3 && whole.ink().stream()
                .noneMatch(i -> i instanceof Line l && l.thickness() == .12), "stemless chord tremolo");
    }
}
