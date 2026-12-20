package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Score.Mark.FIGURED_BASS;
import static org.scoreengraver.Score.Time;

/** Staff binding, changes within sustained bass notes, vertical reading order and accidentals. */
public final class FiguredBassTest {
    private FiguredBassTest() {}

    public static void main(String[] args) throws Exception {
        var score = ScoreFiles.read(Path.of(args.length == 0 ? "examples/continuo.musicxml" : args[0]));
        var bars = score.staves().get(0);
        var figures = bars.stream().flatMap(b -> b.directions().stream())
                .filter(d -> d.mark() == FIGURED_BASS).toList();
        if (!figures.stream().map(Score.Direction::value).toList().equals(
                List.of("6\n4", "5\n♯3", "(7\n5\n♮)", "6/", "♭6\n4+", "9\n7", "10\n8"))
                || !figures.get(1).time().equals(new Time(1, 1)) || figures.get(5).below()
                || !bars.get(0).events().get(2).onset().equals(new Time(2, 1)))
            throw new AssertionError("Figured bass changed cursor or printed a hidden figure");
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var labels = scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == FIGURED_BASS).toList();
        if (labels.size() != 7 || labels.get(5).y() >= labels.get(4).y()
                || labels.get(1).x() <= labels.get(0).x() || labels.get(1).x() >= labels.get(2).x())
            throw new AssertionError("Figure timing or placement");
        var svg = Svg.render(scene, new byte[0]);
        var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var runs = Xml.children(root, "text").stream().filter(e -> {
            int c = e.getTextContent().codePointAt(0);
            return c >= 0xea50 && c < 0xea70;
        }).toList();
        if (runs.size() != 18 || !runs.get(0).getAttribute("x").equals(runs.get(1).getAttribute("x"))
                || Double.parseDouble(runs.get(0).getAttribute("y")) >= Double.parseDouble(runs.get(1).getAttribute("y"))
                || !svg.contains("FigureParenthesis"))
            throw new AssertionError("Figure glyphs " + runs.size());
        var source = """
                <score-partwise version="4.0">
                  <part-list><score-part id="P1"><part-name>Organ</part-name></score-part></part-list>
                  <part id="P1"><measure number="1"><attributes><divisions>2</divisions><staves>2</staves></attributes>
                    <figured-bass print-object="no"><figure><figure-number>5</figure-number></figure>
                      <duration>1</duration></figured-bass>
                    <figured-bass><figure><prefix>double-sharp</prefix></figure></figured-bass>
                    <note><grace/><pitch><step>B</step><octave>4</octave></pitch><type>eighth</type><staff>1</staff></note>
                    <note><pitch><step>G</step><octave>2</octave></pitch><duration>8</duration>
                      <type>whole</type><staff>2</staff></note>
                  </measure></part>
                </score-partwise>
                """;
        var staves = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))).staves();
        var bass = staves.get(1).get(0).directions().get(0);
        if (!staves.get(0).get(0).directions().isEmpty() || !bass.value().equals("𝄪") || !bass.time().equals(new Time(1, 2)))
            throw new AssertionError("Attach to the following regular note, retaining hidden durations");
        System.out.println("Figured bass checks passed");
    }
}
