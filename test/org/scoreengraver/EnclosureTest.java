package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Enclosure.Shape.*;
import static org.scoreengraver.Scene.Label;
import static org.scoreengraver.Score.Mark.REHEARSAL;

final class EnclosureTest {
    private static List<Label> labels(Score score) {
        return Layout.pages(score, 105, 140).stream().flatMap(page -> page.scene().ink().stream())
                .filter(Label.class::isInstance).map(Label.class::cast).toList();
    }

    static void run(Path file) throws Exception {
        var all = labels(ScoreFiles.read(Path.of("examples/rehearsals.musicxml")));
        var marks = all.stream().filter(l -> l.mark() == REHEARSAL).toList();
        var shapes = List.of(RECTANGLE, SQUARE, OVAL, CIRCLE, NONE, BRACKET, INVERTED_BRACKET,
                TRIANGLE, DIAMOND, PENTAGON, HEXAGON, HEPTAGON, OCTAGON, NONAGON, DECAGON);
        require(marks.stream().map(l -> l.style().enclosure().shape()).toList().equals(shapes));
        require(all.stream().anyMatch(l -> l.value().equals("dolce") && l.style().enclosure().shape() == OVAL));
        for (Label label : marks) {
            var frame = TextFrame.measure(label.content(), label.style());
            var shape = label.style().enclosure().shape();
            var svg = Svg.render(new Scene(105, 140, List.of(label), List.of()), new byte[0]);
            require(svg.contains("class='enclosure'") == (shape != NONE));
            if (shape == CIRCLE || shape == SQUARE) require(frame.width() == frame.height());
            if (shape == NONE) require(label.style().italic() && !label.style().bold());
            if (shape != NONE) {
                int start = svg.indexOf(" d='", svg.indexOf("class='enclosure'")) + 4;
                var path = svg.substring(start, svg.indexOf("'", start));
                require(path.endsWith("Z") == (shape != BRACKET && shape != INVERTED_BRACKET));
                if (shape.sides() > 0) require(path.chars().filter(c -> c == 'L').count() == shape.sides() - 1);
                if (shape == CIRCLE || shape == OVAL) require(path.chars().filter(c -> c == 'C').count() == 4);
            }
        }

        Files.writeString(file, """
                <museScore version="4.0"><Score>
                  <Style><rehearsalMarkFrameType>2</rehearsalMarkFrameType>
                    <rehearsalMarkFramePadding>0.8</rehearsalMarkFramePadding>
                    <rehearsalMarkFontSize>15</rehearsalMarkFontSize></Style>
                  <Staff id="1"><Measure><voice>
                    <RehearsalMark><text>A</text></RehearsalMark>
                    <Rest><durationType>quarter</durationType></Rest>
                    <RehearsalMark><frameType>0</frameType><text>B</text></RehearsalMark>
                    <Rest><durationType>quarter</durationType></Rest>
                    <RehearsalMark><frameType>1</frameType><frameRound>20</frameRound>
                      <frameWidth>0.2</frameWidth><text><i>C</i><br/>D</text></RehearsalMark>
                    <Rest><durationType>half</durationType></Rest>
                  </voice></Measure></Staff>
                </Score></museScore>
                """);
        var nativeMarks = labels(ScoreFiles.read(file)).stream().filter(l -> l.mark() == REHEARSAL).toList();
        require(nativeMarks.size() == 3);
        require(nativeMarks.get(0).style().size() == 3);
        require(nativeMarks.get(0).style().enclosure().equals(new Enclosure(CIRCLE, .8, .16, 0).withNativeGeometry()));
        require(!nativeMarks.get(1).style().enclosure().visible());
        Label last = nativeMarks.get(2);
        require(last.style().enclosure().equals(new Enclosure(RECTANGLE, .8, .2, .4).withNativeGeometry()));
        require(TextFrame.measure(last.content(), last.style()).lines().size() == 2);

        var radius = new Enclosure(RECTANGLE, .5, .2, .5).withNativeGeometry();
        var roundedStyle = Score.TextStyle.standard(REHEARSAL).withEnclosure(radius);
        var rounded = new Label(REHEARSAL, "A", 10, 20, roundedStyle);
        String svg = Svg.render(new Scene(105, 140, List.of(rounded), List.of()), new byte[0]);
        require(svg.contains("d='M10.5 "));
        var enlarged = radius.scaleRadius(2);
        require(enlarged.roundness() == 1 && enlarged.padding() == .5 && enlarged.stroke() == .2);

        String hidden = """
                <museScore version="4.70"><Score><Style>
                  <staffTextFrameType>0</staffTextFrameType><staffTextFramePadding>.6</staffTextFramePadding>
                  <staffTextFrameWidth>.25</staffTextFrameWidth><staffTextFrameFgColor r="40" g="90" b="180" a="255"/>
                  <staffTextFrameBgColor r="250" g="200" b="45" a="128"/>
                  <chordSymbolAFrameType>0</chordSymbolAFrameType><chordSymbolAFramePadding>.6</chordSymbolAFramePadding>
                  <chordSymbolAFrameWidth>.25</chordSymbolAFrameWidth>
                </Style><Staff><Measure><voice>
                  <StaffText><frameType>1</frameType><text>Allegro</text></StaffText>
                  <Harmony><frameType>1</frameType><root>14</root><name>7</name></Harmony>
                  <Chord><durationType>whole</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var directions = TestScores.nativeScore(hidden).staves().get(0).get(0).directions();
        for (var direction : directions) {
            var frame = direction.style().enclosure();
            require(frame.visible() && frame.padding() == .6 && frame.stroke() == .25);
            if (direction.mark() == Score.Mark.WORDS) require(frame.foreground() == 0xff285ab4 && frame.background() == 0x80fac82d);
        }
        var defaults = TestScores.nativeScore(hidden.replaceAll("(?s)<Style>.*?</Style>", "<Style/>"))
                .staves().get(0).get(0).directions();
        for (var direction : defaults) {
            var frame = direction.style().enclosure();
            require(frame.visible() && frame.padding() == .2 && frame.stroke() == .1);
        }
    }

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Text enclosure");
    }
}
