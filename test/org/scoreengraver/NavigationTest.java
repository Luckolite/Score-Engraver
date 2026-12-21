package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.Mark.*;

final class NavigationTest {
    private static List<Glyph> signs(Scene scene) {
        return scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() >= 0xe047 && g.code() <= 0xe04b).toList();
    }

    private static List<Label> jumps(Scene scene) {
        return scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == JUMP).toList();
    }

    private static Scene render(Path file, String input) throws Exception {
        Files.writeString(file, input);
        return Layout.engrave(ScoreFiles.read(file), 100);
    }

    static void run(Path file) throws Exception {
        var xml = render(file, """
                <score-partwise><part><measure>
                  <barline location="left"><segno/></barline>
                  <direction><direction-type><segno/></direction-type></direction>
                  <direction placement="below"><direction-type><coda smufl="codaSquare"/></direction-type></direction>
                  <direction><direction-type><coda print-object="no"/></direction-type></direction>
                  <note><rest/><duration>4</duration><type>whole</type></note>
                  <direction><direction-type><words>D.S. al Coda</words></direction-type><sound dalsegno="1"/></direction>
                  <barline location="right"><coda/></barline>
                </measure></part></score-partwise>
                """);
        var marks = signs(xml);
        var words = jumps(xml);
        double top = xml.anchors().get(0).top();
        double right = xml.ink().stream().filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.thickness() == .11).mapToDouble(Line::endX).max().orElseThrow();
        if (marks.size() != 3 || words.size() != 1 || marks.get(0).code() != 0xe047
                || marks.get(1).code() != 0xe049 || marks.get(2).code() != 0xe048
                || marks.get(0).y() >= top || marks.get(1).y() <= top + 4
                || words.get(0).x() + words.get(0).content().width(words.get(0).style().size()) > right + .01
                || words.get(0).x() < marks.get(0).x())
            throw new AssertionError("Barline signs, placement, duplicate or hidden marker");

        var nativeScore = render(file, """
                <museScore><Score><Staff><Measure>
                  <Marker><label>segno</label></Marker>
                  <Jump><jumpTo>segno</jumpTo><playUntil>coda</playUntil></Jump>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>tocoda</label><text>To <sym>coda</sym></text></Marker>
                  <voice><StaffText><text><sym>coda</sym></text></StaffText>
                    <Rest><durationType>whole</durationType></Rest>
                    <Marker><visible>0</visible><label>fine</label></Marker></voice>
                </Measure><Measure>
                  <voice><Rest><durationType>whole</durationType></Rest>
                    <Jump><jumpTo>start</jumpTo><playUntil>fine</playUntil></Jump></voice>
                </Measure><Measure>
                  <voice><Rest><durationType>whole</durationType></Rest><StaffText><text>Fine</text></StaffText></voice>
                </Measure></Staff></Score></museScore>
                """);
        marks = signs(nativeScore);
        words = jumps(nativeScore);
        if (!words.stream().map(Label::value).toList().equals(List.of("D.S. al Coda", "To ", "D.C. al Fine", "Fine"))
                || marks.size() != 3 || marks.get(0).code() != 0xe047 || marks.get(1).code() != 0xe048
                || marks.get(2).x() <= words.get(1).x() || nativeScore.anchors().size() != 4)
            throw new AssertionError("Native markers, mixed sign and text, or written measure order");
        if (Math.abs(marks.get(1).y() - words.get(0).y()) < 2)
            throw new AssertionError("Coda collides with return instruction");
        modern(file);
        literal(file);
    }

    private static void modern(Path file) throws Exception {
        Scene scene = render(file, """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                  <repeatLeftFontSize>10</repeatLeftFontSize><repeatLeftColor r="255" g="0" b="0" a="255"/>
                  <repeatRightFontSize>16</repeatRightFontSize><repeatRightColor r="0" g="0" b="255" a="255"/>
                  <repeatLeftMusicalSymbolSize>36</repeatLeftMusicalSymbolSize>
                </Style><Staff><Measure>
                  <Marker><label>segno</label><text><sym>segno</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>tocoda</label><text>To <sym>coda</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><style>repeat_right</style><label>fine</label><text>Fine</text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Jump><jumpTo>segno</jumpTo><playUntil>coda</playUntil><text>D.S. al Coda</text></Jump>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure></Staff></Score></museScore>
                """);
        var labels = scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> Navigation.nativeMark(l.mark())).toList();
        if (labels.size() != 4 || labels.get(0).mark() != REPEAT_MARKER || labels.get(3).mark() != REPEAT_JUMP
                || labels.get(0).style().argb() != 0xffff0000 || labels.get(2).style().argb() != 0xff0000ff
                || labels.get(2).style().size() != labels.get(3).style().size())
            throw new AssertionError("Native repeat styles or marker/JUMP role: " + labels);
        var segno = labels.get(0).content().inline(0xe047);
        var coda = labels.get(1).content().inline(0xe048);
        if (segno == null || coda == null || Math.abs(segno.verticalScale() - .725) > .001
                || Math.abs(coda.verticalScale() - .725) > .001 || Navigation.pathCount(labels.get(1).content()) != 2)
            throw new AssertionError("Native navigation glyph optical size, mixed text, or path count");
        double top = scene.anchors().get(0).top();
        if (labels.stream().anyMatch(l -> l.y() >= top)) throw new AssertionError("Native navigation above staff");
    }

    private static void literal(Path file) throws Exception {
        Scene scene = render(file, """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                  <repeatLeftFontSize>16</repeatLeftFontSize>
                </Style><Staff><Measure>
                  <Marker><label>custom</label><text><sym>gClef</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure><Measure>
                  <Marker><label>custom</label><text>Play <sym>accidentalSharp</sym> and <sym>dynamicForte</sym></text></Marker>
                  <voice><Rest><durationType>whole</durationType></Rest></voice>
                </Measure></Staff></Score></museScore>
                """);
        var labels = scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> Navigation.nativeMark(l.mark())).toList();
        if (labels.size() != 2 || Navigation.pathCount(labels.get(1).content()) != 4)
            throw new AssertionError("Repeat instructions must preserve custom literal music glyphs and text");
        var clef = labels.get(0).content().inline(0xe050);
        var sharp = labels.get(1).content().inline(0xe262);
        var forte = labels.get(1).content().inline(0xe522);
        if (clef == null || sharp == null || forte == null || Math.abs(clef.scale() - .725) > .002
                || Math.abs(sharp.verticalScale() - .694) > .002 || Math.abs(forte.scale() - 1.617) > .003
                || Math.abs(sharp.baselineShift() + 1.404) > .025)
            throw new AssertionError("Custom navigation symbol appearance or repeat-text baseline");
    }
}
