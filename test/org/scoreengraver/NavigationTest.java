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
    }
}
