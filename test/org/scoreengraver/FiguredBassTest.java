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
        extensions();
        nativeFigures();
        System.out.println("Figured bass checks passed");
    }

    private static void extensions() throws Exception {
        var source = """
                <score-partwise version="4.0">
                  <part-list><score-part id="P1"><part-name>Continuo</part-name></score-part></part-list>
                  <part id="P1">
                    <measure number="1">
                      <attributes><divisions>1</divisions></attributes>
                      <figured-bass><figure><figure-number>6</figure-number><extend type="start"/></figure>
                        <figure><figure-number>4</figure-number><extend/></figure><duration>2</duration></figured-bass>
                      <figured-bass><figure><extend type="continue"/></figure><figure><extend type="stop"/></figure>
                        <duration>2</duration></figured-bass>
                      <note><pitch><step>G</step><octave>3</octave></pitch><duration>4</duration><type>whole</type></note>
                    </measure>
                    <measure number="2">
                      <print new-system="yes"/>
                      <figured-bass><figure><extend type="stop"/></figure></figured-bass>
                      <note><pitch><step>A</step><octave>3</octave></pitch><duration>2</duration><type>half</type></note>
                      <figured-bass><figure><figure-number>5</figure-number></figure></figured-bass>
                      <note><pitch><step>B</step><octave>3</octave></pitch><duration>2</duration><type>half</type></note>
                    </measure>
                  </part>
                </score-partwise>
                """;
        var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var spans = scene.ink().stream().filter(Scene.ExtensionLine.class::isInstance)
                .map(Scene.ExtensionLine.class::cast).filter(l -> l.kind() == Score.Extension.Kind.FIGURE).toList();
        if (spans.size() != 3 || spans.stream().anyMatch(s -> s.x() >= s.endX()))
            throw new AssertionError("Expected held rows and one continuation");
        var lower = spans.stream().filter(s -> s.start() && s.end()).findFirst().orElseThrow();
        var upper = spans.stream().filter(s -> !s.end()).findFirst().orElseThrow();
        var closing = spans.stream().filter(s -> !s.start()).findFirst().orElseThrow();
        if (Math.abs(lower.y() - upper.y() - FiguredBass.LEADING) > .001 || closing.y() <= lower.y())
            throw new AssertionError("Extension row or system changed");
        var next = scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == FIGURED_BASS && l.value().equals("5")).findFirst().orElseThrow();
        if (closing.endX() >= next.x() - FiguredBass.halfWidth("5"))
            throw new AssertionError("Held figure ran through its replacement");
    }

    private static void nativeFigures() throws Exception {
        var source = """
                <museScore version="4.00"><Score><Staff><Measure><voice>
                  <FiguredBass><ticks>1/4</ticks>
                    <FiguredBassItem><digit>6</digit><continuationLine>2</continuationLine></FiguredBassItem>
                    <FiguredBassItem><prefix>4</prefix><digit>3</digit></FiguredBassItem>
                  </FiguredBass>
                  <Chord><durationType>half</durationType><Note><pitch>48</pitch></Note></Chord>
                  <location><fractions>-1/4</fractions></location>
                  <FiguredBass><ticks>1/4</ticks>
                    <FiguredBassItem><continuationLine>1</continuationLine></FiguredBassItem>
                    <FiguredBassItem><brackets b1="3" b2="4"/><digit>4</digit></FiguredBassItem>
                  </FiguredBass>
                  <location><fractions>1/4</fractions></location>
                  <FiguredBass><placement>above</placement>
                    <FiguredBassItem><brackets b1="1" b2="2"/><digit>7</digit></FiguredBassItem>
                    <FiguredBassItem><brackets b0="1" b1="2"/><prefix>3</prefix></FiguredBassItem>
                  </FiguredBass>
                  <FiguredBass><visible>0</visible><FiguredBassItem><digit>5</digit></FiguredBassItem></FiguredBass>
                  <Chord><durationType>half</durationType><Note><pitch>50</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var labels = score.staves().get(0).get(0).directions().stream().filter(d -> d.mark() == FIGURED_BASS).toList();
        if (!labels.stream().map(Score.Direction::value).toList().equals(List.of("6\n♯3", "\n[4]", "(7)\n(♮)"))
                || !labels.get(1).time().equals(new Time(1, 1)) || labels.get(2).below())
            throw new AssertionError("Native figure rows or cursor");
        var scene = Layout.engrave(score, 100);
        long count = scene.ink().stream().filter(i -> i instanceof Scene.ExtensionLine e
                && e.kind() == Score.Extension.Kind.FIGURE && e.start() && e.end()).count();
        if (count != 1 || Svg.render(scene, new byte[0]).contains("FigureParenthesis"))
            throw new AssertionError("Native row parentheses or continuation");
    }
}
