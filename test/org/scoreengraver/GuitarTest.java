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

    private static void nativeTabStyle(Path file) throws Exception {
        String tab = Files.readString(Path.of("examples/lettered-tab.mscx"));
        Scene scene = render(file, tab);
        var letters = find(scene, TabNumber.class);
        if (!letters.stream().map(TabNumber::text).toList().equals(List.of("a", "b", "k"))
                || letters.get(2).fret() != 10 || !letters.get(0).style().linesThrough())
            throw new AssertionError("Lettered frets must preserve fret numbers");
        checkStrings(scene, -1, 1, 9);
        String onLines = tab.replace("<onLines>0</onLines>", "");
        checkStems(render(file, onLines), 1.05, 3.05, 11.05, 4.2);
        var implicit = render(file, tab.replace("<showRests>0</showRests>", ""));
        if (!find(implicit, Glyph.class).equals(find(scene, Glyph.class)))
            throw new AssertionError("Native TAB hides rests unless requested");
        String separate = onLines.replace("</StaffType>", "<stemsThrough>0</stemsThrough></StaffType>");
        checkStems(render(file, separate), 11, 11, 11, 3);
        checkStems(render(file, separate.replace("</StaffType>", "<stemsDown>0</stemsDown></StaffType>")),
                -1, -1, -1, -3);
        var hidden = render(file, onLines.replace("</StaffType>", "<stemless>1</stemless></StaffType>"));
        if (find(hidden, Line.class).stream().anyMatch(Line::stem) || find(hidden, TabNumber.class).size() != 3)
            throw new AssertionError("Stemless tablature must retain frets");
        Scene reverse = render(file, tab.replace("<onLines>0</onLines>", "<upsideDown>1</upsideDown>")
                .replace("<useNumbers>0</useNumbers>", "").replace("<showRests>0", "<showRests>1"));
        checkStrings(reverse, 10, 8, 0);
        if (!find(reverse, TabNumber.class).get(2).text().equals("10")
                || find(reverse, Glyph.class).size() != find(scene, Glyph.class).size() + 1)
            throw new AssertionError("Numeric frets and explicit rest visibility");
    }

    private static void checkStems(Scene scene, double first, double second, double last, double length) {
        var stems = find(scene, Line.class).stream().filter(Line::stem).toList();
        double top = scene.anchors().get(0).top();
        double[] starts = {first, second, last};
        if (stems.size() != starts.length) throw new AssertionError("Missing tablature stems");
        for (int i = 0; i < starts.length; i++)
            if (Math.abs(stems.get(i).y() - top - starts[i]) > 1e-6)
                throw new AssertionError("Wrong tablature stem base " + stems.get(i));
        if (Math.abs(stems.get(0).endY() - stems.get(0).y() - length) > 1e-6)
            throw new AssertionError("Wrong tablature stem length");
    }

    private static void checkStrings(Scene scene, double... expected) {
        var frets = find(scene, TabNumber.class);
        for (int i = 0; i < expected.length; i++)
            if (Math.abs(frets.get(i).y() - scene.anchors().get(i).top() - expected[i]) > 1e-6)
                throw new AssertionError("Wrong string position at fret " + i);
    }

    static void run(Path file) throws Exception {
        nativeTabStyle(file);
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
        nativeBends(file);
    }

    private static void nativeBends(Path file) throws Exception {
        String score = """
                <museScore version="4.70"><Score><Part><Staff id="1"><StaffType group="tablature">
                <lines>6</lines></StaffType></Staff></Part><Staff id="1"><Measure><voice>
                %s%s%s%s</voice></Measure></Staff></Score></museScore>
                """;
        String note = """
                <Chord><durationType>quarter</durationType><Note><pitch>%d</pitch>
                <string>0</string><fret>3</fret>%s</Note></Chord>
                """;
        String start = "<Spanner type='GuitarBend'><GuitarBend><guitarBendType>0</guitarBendType>"
                + "</GuitarBend><next><location/></next></Spanner>";
        String stop = "<Spanner type='GuitarBend'><prev><location/></prev></Spanner>";
        String first = note.formatted(67, start);
        String peak = note.formatted(69, stop + start);
        String partial = note.formatted(68, stop + start);
        String last = note.formatted(67, stop);
        Scene tab = render(file, score.formatted(first, peak, partial, last));
        var bends = find(tab, BendStroke.class);
        if (tab.anchors().size() != 4 || !find(tab, TabNumber.class).stream().map(TabNumber::text)
                .toList().equals(List.of("3", "(3)"))
                || !bends.stream().map(BendStroke::label).toList().equals(List.of("1", "1/2", ""))
                || bends.get(0).endY() != bends.get(1).y() || bends.get(1).endY() != bends.get(2).y()
                || bends.get(1).endY() - bends.get(1).y() < 2)
            throw new AssertionError("Partial and full releases must preserve rhythm and share bend levels");
        Scene standard = render(file, score.replace("tablature", "pitched").replace("6", "5")
                .formatted(first, peak, partial, last));
        var angles = find(standard, BendStroke.class);
        if (angles.size() != 3 || !angles.stream().allMatch(BendStroke::angled))
            throw new AssertionError("Standard staff bend segments");
        String split = "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>";
        Scene wrapped = render(file, score.formatted(first, peak + split, partial, last));
        if (find(wrapped, BendStroke.class).size() != 4)
            throw new AssertionError("Bend crossing a system break");
        String hidden = "<visible>0</visible>" + start.replace(">0<", ">1<");
        Scene pre = render(file, score.formatted(note.formatted(67, hidden), peak, "", last));
        var arrow = find(pre, BendStroke.class).get(0);
        if (arrow.x() != arrow.endX() || arrow.x() != pre.anchors().get(1).x()
                || find(pre, TabNumber.class).size() != 2)
            throw new AssertionError("Pre-bend on the visible target");
    }
}
