package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import static org.scoreengraver.Score.*;

public final class Regression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static Score parse(String measures) throws Exception {
        String xml = "<score-partwise><part>" + measures + "</part></score-partwise>";
        return MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    public static void main(String[] files) throws Exception {
        Formats.run();
        expressions();
        String pitch = "<pitch><step>C</step><octave>4</octave></pitch>";
        String note = "<note>" + pitch + "<duration>1</duration><type>16th</type></note>";
        String attributes = "<attributes><divisions>4</divisions></attributes>";
        String bar = "<measure>" + attributes + note.repeat(8) + "</measure>";
        var score = parse(bar);
        var scene = Layout.engrave(score, Layout.DEFAULT_WIDTH);
        check(scene.ink().stream().filter(Scene.Beam.class::isInstance).count() == 4, "beat groups");
        check(scene.equals(Layout.engrave(score, Layout.DEFAULT_WIDTH)), "stable drawing");
        String second = note.replace("<note>", "<note><chord/>").replace("<step>C", "<step>D");
        for (String stem : java.util.List.of("up", "down")) {
            var chord = parse("<measure>" + attributes + note.replace("</note>", "<stem>" + stem
                    + "</stem></note>") + second + "</measure>");
            var heads = Layout.engrave(chord, 100).anchors();
            check(heads.get(0).x() == heads.get(1).x(), "retain shared time");
            check(Math.abs(heads.get(0).headX() - heads.get(1).headX()) > 1, "separate seconds");
        }
        String shortEnd = note.replace("16th", "32nd");
        String pulse = attributes.replace(">4<", ">8<") + note.replace(">1<", ">2<").repeat(2);
        var mixed = Layout.engrave(parse("<measure>" + pulse + shortEnd + "</measure>"), 100);
        check(mixed.ink().stream().filter(Scene.Beam.class::isInstance).count() == 4, "secondary break");
        String start = note.replace("</note>", "<notations><slur type='start' placement='above'/>"
                + "<tied type='start'/></notations></note>");
        String stop = start.replace("'start'", "'stop'");
        var split = Layout.engrave(parse("<measure>" + attributes + start + "</measure>"
                + "<measure><print new-system='yes'/>" + stop + "</measure>"), 100);
        check(split.ink().stream().filter(Scene.Curve.class::isInstance).count() == 4, "split spans");
        String grace = "<note><grace slash='yes'/>" + pitch + "<type>eighth</type></note>";
        var interrupted = Layout.engrave(parse("<measure>" + attributes + note + grace + note + "</measure>"), 90);
        check(interrupted.ink().stream().filter(Scene.Beam.class::isInstance).count() == 2, "beam through grace");
        check(interrupted.ink().stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .anyMatch(l -> l.x() != l.endX() && l.y() != l.endY()), "grace slash");
        String declared = "<score-partwise><identification><encoding><supports element='beam' type='yes'/>"
                + "</encoding></identification><part>" + bar + "</part></score-partwise>";
        var flagged = Layout.engrave(MusicXml.read(new ByteArrayInputStream(
                declared.getBytes(StandardCharsets.UTF_8))), 90);
        check(flagged.ink().stream().noneMatch(Scene.Beam.class::isInstance), "declared beam support");
        var compact = Layout.engrave(parse(bar.repeat(3)), 100);
        check(compact.anchors().stream().map(Scene.Anchor::y).distinct().count() == 1, "avoid orphan bar");
        var poly = parse("<measure>" + attributes + "<note><grace/>" + pitch + "<type>eighth</type></note>"
                + note + note.replace("<note>", "<note><chord/>")
                + "<backup><duration>1</duration></backup>"
                + note.replace("<note>", "<note><voice>2</voice>") + note + "</measure>");
        var events = poly.staves().get(0).get(0).events();
        check(events.get(4).onset().equals(new Time(1, 4)), "voice cursor");
        var anchors = Layout.engrave(poly, Layout.DEFAULT_WIDTH).anchors();
        check(anchors.get(0).x() < anchors.get(1).x(), "grace spacing");
        check(anchors.get(1).x() == anchors.get(2).x() && anchors.get(2).x() == anchors.get(3).x(),
                "chord and voice alignment");
        check(new Time(1, 3).plus(new Time(1, 6)).equals(new Time(1, 2)), "exact tuplets");
        for (String file : files) {
            verify(ScoreFiles.read(Path.of(file)));
        }
        System.out.println("Passed");
    }

    private static void expressions() throws Exception {
        Score score = parse("""
                <measure><attributes><divisions>4</divisions></attributes>
                  <direction placement="above"><direction-type><words>A &amp; B &lt; C</words></direction-type></direction>
                  <direction><direction-type><dynamics><mf/></dynamics></direction-type></direction>
                  <direction print-object="no"><direction-type><words>hidden</words></direction-type></direction>
                  <direction><direction-type><wedge number="2" type="crescendo"/></direction-type>
                    <offset>2</offset></direction>
                  <note><rest/><duration>4</duration><type>quarter</type></note>
                  <note><rest/><duration>4</duration><type>quarter</type></note>
                </measure>
                <measure><print new-system="yes"/>
                  <note><rest/><duration>4</duration><type>quarter</type></note>
                  <direction><direction-type><wedge number="2" type="stop"/></direction-type></direction>
                </measure>
                """);
        Scene scene = Layout.engrave(score, 80);
        var wedges = scene.ink().stream().filter(Scene.Hairpin.class::isInstance)
                .map(Scene.Hairpin.class::cast).toList();
        check(wedges.size() == 2, "hairpin split");
        var a = scene.anchors();
        check(Math.abs(wedges.get(0).x() - (a.get(0).x() + a.get(1).x()) / 2) < 1e-6, "direction offset");
        check(wedges.get(0).leftGap() == 0 && wedges.get(1).rightGap() > wedges.get(1).leftGap(),
                "hairpin opening");
        String stacked = "<direction placement='above'><direction-type><words>espr.</words>"
                + "</direction-type></direction>";
        var dense = parse("<measure>" + stacked.repeat(6)
                + "<note><rest/><duration>1</duration><type>quarter</type></note></measure>");
        verify(dense);
        Scene expanded = Layout.engrave(dense, 80);
        check(expanded.anchors().get(0).top() > 10, "expand margin for stacked instructions");
        String svg = Svg.render(scene, new byte[0]);
        check(svg.contains("A &amp; B &lt; C") && !svg.contains("hidden"), "visible escaped words");
        check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Label l
                && l.mark() == Mark.DYNAMIC && l.y() > a.get(0).top() + 4), "dynamic below");
    }

    static int verify(Score score) {
        var scene = Layout.engrave(score, Layout.DEFAULT_WIDTH);
        for (var op : scene.ink()) {
            if (op instanceof Scene.Label l)
                check(l.x() >= 0 && l.x() < scene.width() && l.y() >= 2 && l.y() + .6 <= scene.height(),
                        "label outside");
            if (op instanceof Scene.Hairpin h)
                check(h.x() < h.endX() && h.y() > .6 && h.y() + .6 < scene.height(), "hairpin outside");
        }
        var ids = new HashSet<String>();
        var columns = new java.util.HashMap<String, Double>();
        int count = 0;
        for (var staff : score.staves()) for (var bar : staff) count += bar.events().size();
        for (var a : scene.anchors()) {
            check(ids.add(a.staff() + "/" + a.bar() + "/" + a.index()), "duplicate anchor");
            check(a.x() > 0 && a.x() < scene.width() && a.y() > 0 && a.y() < scene.height(), "outside");
            var e = score.staves().get(a.staff()).get(a.bar()).events().get(a.index());
            String key = a.bar() + "/" + e.onset() + "/" + e.graceIndex();
            Double previous = columns.put(key, a.x());
            check(previous == null || previous == a.x(), "misaligned onset");
        }
        check(ids.size() == count, "missing anchor");
        return count;
    }
}
