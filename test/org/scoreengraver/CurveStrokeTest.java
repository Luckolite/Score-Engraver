package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import static org.scoreengraver.Score.CurveKind.*;
import static org.scoreengraver.StrokePattern.*;

final class CurveStrokeTest {
    static void run(Path file) throws Exception {
        String note = "<note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration>"
                + "<type>whole</type><notations>%s</notations></note>";
        String start = note.formatted("<slur type='start' line-type='dashed' dash-length='12' space-length='5'/>"
                + "<tied type='start' line-type='dotted'/>");
        String stop = note.formatted("<slur type='stop'/><tied type='stop'/>");
        Files.writeString(file, "<score-partwise><part><measure>" + start
                + "</measure><measure><print new-system='yes'/>" + stop + "</measure></part></score-partwise>");
        var score = ScoreFiles.read(file);
        var page = Layout.pages(score, score.paper()).get(0).scene();
        var strokes = page.ink().stream().filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast).toList();
        require(strokes.size() == 4);
        require(strokes.stream().filter(c -> c.kind() == TIE && c.stroke().equals(DOTTED)).count() == 2);
        var custom = new StrokePattern(1.2, .5, Cap.SQUARE);
        require(strokes.stream().filter(c -> c.kind() == SLUR && c.stroke().equals(custom)).count() == 2);
        String svg = Svg.render(page, new byte[0]);
        require(svg.contains("stroke-linecap='round' stroke-dasharray='0.0 0.2'"));
        require(svg.contains("stroke-linecap='square' stroke-dasharray='1.2 0.5'"));

        String chord = "<Chord><durationType>half</durationType>%s<Note><pitch>60</pitch><tpc>14</tpc>%s</Note></Chord>";
        String slur = "<Spanner type='Slur'><Slur><lineType>3</lineType></Slur><next/></Spanner>";
        String tie = "<Spanner type='Tie'><Tie><lineType>2</lineType></Tie><next/></Spanner>";
        Files.writeString(file, "<museScore version='4.0'><Score><Staff><Measure><voice>" + chord.formatted(slur, tie)
                + chord.formatted("<Spanner type='Slur'><prev/></Spanner>", "<Spanner type='Tie'><prev/></Spanner>")
                + "</voice></Measure></Staff></Score></museScore>");
        var nativeCurves = Layout.engrave(ScoreFiles.read(file), 90).ink().stream()
                .filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast).toList();
        require(nativeCurves.stream().anyMatch(c -> c.kind() == SLUR && c.stroke().equals(LONG_DASHED)));
        require(nativeCurves.stream().anyMatch(c -> c.kind() == TIE && c.stroke().equals(DASHED)));
        var nativeStyled = Files.readString(file).replace("<Score>", "<Score><Style>"
                + "<tieDottedWidth>0.15</tieDottedWidth><tieEndWidth>0.08</tieEndWidth>"
                + "<tieMidWidth>0.24</tieMidWidth></Style>");
        for (boolean solid : new boolean[]{false, true}) {
            String input = solid ? nativeStyled.replace("<lineType>2</lineType>", "") : nativeStyled;
            var styled = TestScores.nativeScore(input).withLastSystemFillLimit(0);
            var arcs = Layout.pages(styled, 90, 100).get(0).scene().ink().stream()
                    .filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast).toList();
            var held = arcs.stream().filter(c -> c.kind() == TIE).findFirst().orElseThrow();
            require(arcs.stream().anyMatch(c -> c.kind() == SLUR && c.stroke().equals(LONG_DASHED)));
            if (solid) require(held.strokeWidth() == .08 && Math.abs(held.thickness() - .32) < 1e-6);
            else require(held.strokeWidth() == .15 && Math.abs(held.stroke().gap() - .45) < 1e-6);
        }
    }

    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("Slur or tie stroke");
    }
}
