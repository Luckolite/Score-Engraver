package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Isolation of centered labels across rows, within a bar and across boundaries. */
final class UnderlayTest {
    private static final String LYRIC = "<lyric><text>summer</text></lyric>";
    private static final String VERSE = "<lyric number='2'><text>summer</text></lyric>";
    private static final String FRAME = """
            <harmony><root><root-step>A</root-step></root><kind>minor</kind>
              <frame><frame-strings>6</frame-strings><frame-frets>4</frame-frets></frame>
            </harmony>
            """;

    private static String note(String lyric) {
        return "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>"
                + "<voice>1</voice><type>quarter</type><staff>1</staff>" + lyric + "</note>";
    }

    private static List<Double> positions(Path file, String content) throws Exception {
        return positions(file, content, 39);
    }

    private static List<Double> positions(Path file, String content, double width) throws Exception {
        return render(file, content, width).anchors().stream().map(Scene.Anchor::x).sorted().toList();
    }

    private static Scene render(Path file, String content, double width) throws Exception {
        Files.writeString(file, "<score-partwise><part><measure><attributes><divisions>1</divisions>"
                + "<staves>2</staves></attributes>" + content + "</measure></part></score-partwise>");
        var scene = Layout.engrave(ScoreFiles.read(file), width);
        long systems = scene.anchors().stream().filter(a -> a.staff() == 0).map(Scene.Anchor::top).distinct().count();
        if (systems != 1) throw new AssertionError("Unexpected system break");
        return scene;
    }

    private static void same(List<Double> expected, List<Double> actual) {
        if (expected.size() != actual.size()) throw new AssertionError("Lost note column");
        for (int i = 0; i < expected.size(); i++)
            if (Math.abs(expected.get(i) - actual.get(i)) > 1e-6)
                throw new AssertionError("Unrelated rows shifted a note " + expected + " vs " + actual);
    }

    private static void fontDefaults(Path file) throws Exception {
        Files.writeString(file, """
                <score-partwise><defaults>
                  <lyric-font number="2" font-weight="bold" font-size="15"/>
                  <lyric-font font-family="monospace" font-size="10"/>
                  <lyric-font name="chorus" font-style="italic"/>
                </defaults><part><measure>%s</measure></part></score-partwise>
                """.formatted(note("""
                  <lyric><text underline="1">First</text></lyric>
                  <lyric number="2" name="chorus"><text line-through="1">Sing</text>
                    <text font-weight="normal" font-family="serif">out</text></lyric>
                """)));
        var scene = Layout.engrave(ScoreFiles.read(file), 90);
        var labels = scene.ink().stream().filter(Scene.Caption.class::isInstance)
                .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.LYRIC).toList();
        var runs = labels.get(1).content().runs();
        if (labels.get(1).size() != 3 || !runs.get(0).style().bold() || !runs.get(0).style().italic()
                || runs.get(1).style().bold() || !runs.get(1).style().families().equals(List.of("serif")))
            throw new AssertionError("Verse defaults and run overrides");
        String svg = Svg.render(scene, new byte[0]);
        if (!svg.contains("font-family:monospace,") || !svg.contains("text-decoration-line:underline")
                || !svg.contains("text-decoration-line:line-through")) throw new AssertionError("Styled lyric output");

        Files.writeString(file, """
                <museScore><Score><Style><lyricsOddFontFace>monospace</lyricsOddFontFace>
                  <lyricsOddFontStyle>4</lyricsOddFontStyle><lyricsEvenFontSize>15</lyricsEvenFontSize>
                  <lyricsEvenFontStyle>1</lyricsEvenFontStyle></Style>
                <Staff><Measure><voice><Chord><durationType>quarter</durationType><Note><pitch>60</pitch></Note>
                  <Lyrics><text>First</text></Lyrics><Lyrics><no>1</no><text>Second</text></Lyrics>
                  <Lyrics><no>2</no><family>serif</family><fontStyle>8</fontStyle><text>Third</text></Lyrics>
                </Chord></voice></Measure></Staff></Score></museScore>
                """);
        var lyrics = ScoreFiles.read(file).staves().get(0).get(0).events().get(0).style().lyrics();
        if (!lyrics.get(0).content().equals(labels.get(0).content()) || lyrics.get(1).size() != 3
                || !lyrics.get(1).content().runs().get(0).style().bold())
            throw new AssertionError("Odd and even native verse styles");
        var local = lyrics.get(2).content().runs().get(0).style();
        if (!local.families().equals(List.of("serif")) || local.decoration().strike() != 1
                || local.decoration().underline() != 0) throw new AssertionError("Local lyric style");
    }

    static void run(Path file) throws Exception {
        fontDefaults(file);
        String blank = note(""), sung = note(LYRIC), tail = blank.repeat(2);
        var pulse = positions(file, blank.repeat(4));
        for (String next : List.of(note(VERSE), sung.replace("<lyric>", "<lyric placement='above'>"),
                sung.replace("<voice>1", "<voice>2"), sung.replace("<staff>1", "<staff>2")))
            same(pulse, positions(file, sung + next + tail));

        double clearance = TextMetrics.lyricEms("summer") * Lyric.SIZE + .84;
        var together = positions(file, sung + sung + tail);
        if (together.get(1) - together.get(0) < clearance) throw new AssertionError("Crowded syllables");
        same(positions(file, FRAME + blank.repeat(4)), positions(file, FRAME + blank + sung + tail));

        String boundary = "</measure><measure>";
        var across = positions(file, blank + sung + boundary + note(VERSE) + blank);
        same(positions(file, tail + boundary + tail), across);
        var joined = positions(file, blank + sung + boundary + sung + blank, 44);
        if (joined.get(2) - joined.get(1) < clearance) throw new AssertionError("Crowded barline");

        // A melisma can end on an attack just before a wide, centered syllable.
        String start = note("<lyric><text>la</text><extend type='start'/></lyric>");
        String stop = note("<lyric><extend type='stop'/></lyric>");
        var scene = render(file, start + stop + sung.replace("summer", "midsummer") + blank, 39);
        var word = scene.ink().stream().filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.text().equals("midsummer")).findFirst().orElseThrow();
        var line = scene.ink().stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .filter(l -> Math.abs(l.y() - word.y() - .07) < 1e-6).findFirst().orElseThrow();
        if (line.endX() > word.x() - word.halfWidth() - .249)
            throw new AssertionError("Extender reached next syllable");

        // A wider second row at the same attack must move both rows together.
        String both = note(LYRIC + VERSE.replace("summer", "midsummer"));
        same(positions(file, both + note(VERSE) + tail),
                positions(file, note(VERSE.replace("summer", "midsummer")) + note(VERSE) + tail));
    }
}
