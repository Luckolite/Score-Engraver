package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

final class GuitarTest {
    private static Scene render(Path file, String input) throws Exception {
        Files.writeString(file, input);
        return Layout.engrave(ScoreFiles.read(file), 100);
    }

    private static <T> List<T> find(Scene scene, Class<T> type) {
        return scene.ink().stream().filter(type::isInstance).map(type::cast).toList();
    }

    static void run(Path file) throws Exception {
        String xml = "<score-partwise><part><measure><attributes><clef><sign>TAB</sign></clef>"
                + "<staff-details><staff-lines>6</staff-lines></staff-details></attributes>%s</measure></part></score-partwise>";
        String note = """
                <note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                  <notations>%s<technical><string>1</string><fret>%d</fret>%s</technical></notations></note>
                """;
        String first = note.formatted("<slur type='start' placement='below'/>", 0, "<hammer-on type='start' number='2'/>");
        String middle = note.formatted("<slur type='stop'/>", 2,
                "<hammer-on type='stop' number='2'/><pull-off type='start'>PO</pull-off>");
        String last = note.formatted("", 0, "<pull-off type='stop'/><open-string/>");
        for (boolean split : List.of(false, true)) {
            String boundary = split ? "</measure><measure><print new-system='yes'/>" : "";
            Scene scene = render(file, xml.formatted(first + boundary + middle + last));
            var labels = find(scene, Label.class).stream().filter(l -> l.mark() == Mark.LEGATO).toList();
            var curves = find(scene, Curve.class);
            if (split && curves.get(0).endY() <= scene.anchors().get(0).top() + 7.5)
                throw new AssertionError("Continuation must clear all six strings");
            if (curves.size() != (split ? 3 : 2)
                    || !labels.stream().map(Label::value).toList().equals(List.of("H", "PO"))
                    || labels.get(0).y() <= scene.anchors().get(0).top() + 7.5
                    || labels.get(1).y() >= scene.anchors().get(1).top()
                    || find(scene, Glyph.class).stream().noneMatch(g -> g.code() == 0xe614))
                throw new AssertionError("Technical slur, continuation or open string");
        }

        String rise = "<bend><bend-alter>2</bend-alter></bend>";
        String drop = "<bend><bend-alter>2</bend-alter><release/></bend>";
        String nativeScore = """
                <museScore><Score><Part><Staff id="1"><StaffType group="tablature">
                  <lines>6</lines></StaffType></Staff></Part><Staff><Measure><voice>
                  <Chord><durationType>quarter</durationType><Note><pitch>76</pitch><string>0</string><fret>12</fret>
                    <Bend><point time="0" pitch="0"/><point time="20" pitch="100"/>
                      <point time="40" pitch="100"/><point time="60" pitch="0"/></Bend>
                  </Note></Chord></voice></Measure></Staff></Score></museScore>
                """;
        for (String input : List.of(nativeScore, xml.formatted(note.formatted("", 12, rise + drop)))) {
            Scene scene = render(file, input);
            var strokes = find(scene, BendStroke.class);
            if (strokes.size() != 2 || !strokes.get(0).label().equals("full")
                    || strokes.get(0).endY() >= strokes.get(0).y()
                    || strokes.get(0).x() <= scene.anchors().get(0).x() + .9
                    || strokes.get(0).endY() != strokes.get(1).y()
                    || strokes.get(1).endY() != strokes.get(0).y())
                throw new AssertionError("Bend and release");
        }
        String pre = "<bend><bend-alter>1</bend-alter><pre-bend/></bend>";
        var strokes = find(render(file, xml.formatted(note.formatted("", 2, pre))), BendStroke.class);
        if (strokes.size() != 2 || !strokes.get(0).label().equals("1/2")
                || strokes.get(0).x() != strokes.get(0).endX() || strokes.get(1).y() != strokes.get(1).endY())
            throw new AssertionError("Pre-bend and hold");
    }
}
