package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.TestScores.*;

final class MeasureDistanceTest {
    static void run() throws Exception {
        var normal = score(0, false);
        var gap = score(100, false);
        var large = score(200, false);
        check(gap.systemLayout().horizontalFrames().get(2).get(0).interiorOnly(), "MusicXML coda gap is interior-only");
        var plain = Layout.pages(normal, normal.paper()).get(0).scene();
        var spaced = Layout.pages(gap, gap.paper()).get(0).scene();
        var wider = Layout.pages(large, large.paper()).get(0).scene();
        check(topRuns(plain).size() == 1 && topRuns(spaced).size() == 2 && topRuns(wider).size() == 2,
                "interrupt coda staff rules");
        check(distance(spaced) == 10 && distance(wider) == 20, "exact global MusicXML measure distance");
        check(clefs(plain) == 1 && clefs(spaced) == 2, "repeat signature header after the coda gap");
        String measure = "<measure><print><measure-layout><measure-distance>%d</measure-distance>"
                + "</measure-layout></print><note><rest/><duration>4</duration><type>whole</type></note></measure>";
        String part = "<part><measure><note><rest/><duration>4</duration><type>whole</type></note></measure>"
                + measure + "</part>";
        var duplicate = MusicXml.read(new ByteArrayInputStream(("<score-partwise>" + part.formatted(100)
                + part.formatted(80) + "</score-partwise>").getBytes(StandardCharsets.UTF_8)));
        check(duplicate.systemLayout().horizontalFrames().get(1).size() == 1
                        && duplicate.systemLayout().horizontalFrames().get(1).get(0).width() == 10,
                "merge duplicated shared measure distances across parts");
        var forced = score(100, true);
        check(forced.systemLayout().horizontalFrames().isEmpty(), "measure distance is ignored at an explicit system start");
        var overflow = score(1000, false);
        var prepared = Layout.prepare(overflow, overflow.paper());
        check(prepared.boxes().size() == 2 && prepared.boxes().get(1).first() == 2,
                "an interior gap may cause a line break without leaving an opening gap");
        var page = prepared.pages().get(0).scene();
        var staff = staffLines(page);
        double secondTop = staff.stream().mapToDouble(Scene.Line::y).distinct().sorted().skip(5).findFirst().orElseThrow();
        check(staff.stream().filter(line -> line.y() == secondTop).count() == 1, "opening staff has no interior gap");
    }

    private static List<Scene.Line> staffLines(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .filter(line -> line.role() == Scene.LineRole.STAFF).toList();
    }

    private static List<Scene.Line> topRuns(Scene scene) {
        var lines = staffLines(scene);
        double y = lines.stream().mapToDouble(Scene.Line::y).min().orElseThrow();
        return lines.stream().filter(line -> line.y() == y)
                .sorted(java.util.Comparator.comparingDouble(Scene.Line::x)).toList();
    }

    private static double distance(Scene scene) {
        var lines = topRuns(scene);
        return lines.get(1).x() - lines.get(0).endX();
    }

    private static long clefs(Scene scene) {
        return Scene.leaves(scene.ink()).filter(ink -> ink instanceof Scene.Glyph glyph && glyph.clefWidth() > 0).count();
    }

    private static Score score(int gap, boolean newSystem) throws Exception {
        String attributes = "<attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time>"
                + "<key><fifths>1</fifths></key><clef><sign>G</sign><line>2</line></clef></attributes>";
        String note = "<note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration><type>quarter</type></note>";
        String bar = "<measure>" + note.repeat(4) + "</measure>";
        String print = gap == 0 ? "" : "<print" + (newSystem ? " new-system='yes'" : "")
                + "><measure-layout><measure-distance>" + gap + "</measure-distance></measure-layout></print>";
        String xml = "<score-partwise><part><measure>" + attributes + note.repeat(4) + "</measure>" + bar
                + "<measure>" + print + note.repeat(4) + "</measure>" + bar + "</part></score-partwise>";
        return MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }
}
