package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
        String pitch = "<pitch><step>C</step><octave>4</octave></pitch>";
        String note = "<note>" + pitch + "<duration>1</duration><type>16th</type></note>";
        String attributes = "<attributes><divisions>4</divisions></attributes>";
        String bar = "<measure>" + attributes + note.repeat(8) + "</measure>";
        var score = parse(bar);
        var scene = Layout.engrave(score, 160);
        check(scene.ink().stream().filter(Scene.Beam.class::isInstance).count() == 12, "beat groups");
        check(scene.equals(Layout.engrave(score, 160)), "stable drawing");
        var compact = Layout.engrave(parse(bar.repeat(3)), 100);
        check(compact.anchors().stream().map(Scene.Anchor::y).distinct().count() == 1, "avoid orphan bar");
        var poly = parse("<measure>" + attributes + "<note><grace/>" + pitch + "<type>eighth</type></note>"
                + note + note.replace("<note>", "<note><chord/>")
                + "<backup><duration>1</duration></backup>"
                + note.replace("<note>", "<note><voice>2</voice>") + note + "</measure>");
        var events = poly.staves().get(0).get(0).events();
        check(events.get(4).onset().equals(new Time(1, 4)), "voice cursor");
        var anchors = Layout.engrave(poly, 160).anchors();
        check(anchors.get(0).x() < anchors.get(1).x(), "grace spacing");
        check(anchors.get(1).x() == anchors.get(2).x() && anchors.get(2).x() == anchors.get(3).x(),
                "chord and voice alignment");
        check(new Time(1, 3).plus(new Time(1, 6)).equals(new Time(1, 2)), "exact tuplets");
        for (String file : files) {
            try (var input = Files.newInputStream(Path.of(file))) {
                verify(MusicXml.read(input));
            }
        }
        System.out.println("Passed");
    }

    private static void verify(Score score) {
        var scene = Layout.engrave(score, 160);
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
        System.out.printf("%d anchors, %d shared time columns%n", count, columns.size());
    }
}
