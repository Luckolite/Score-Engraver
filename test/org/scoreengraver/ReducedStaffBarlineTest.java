package org.scoreengraver;

import java.util.List;
import java.util.Comparator;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class ReducedStaffBarlineTest {
    private static final String CLOSE = "</measure>";
    private static final String REGULAR = "<barline location='right'><bar-style>regular</bar-style></barline>";
    private static final String INLINE = "<barline location='middle'><bar-style>regular</bar-style></barline>";

    static void run() throws Exception {
        for (String clef : List.of("G", "percussion")) for (int lines = 1; lines <= 4; lines++) {
            for (int size : new int[]{70, 100, 130}) regular(clef, lines, size);
        }
        inline();
        joined();
        ordinaryProfileGap();
        nativeProfileGap();
    }

    public static void main(String[] args) throws Exception { run(); }

    private static String measure(String clef, int lines, int size) {
        return "<measure><attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time>"
                + "<clef><sign>" + clef + "</sign></clef><staff-details><staff-lines>" + lines
                + "</staff-lines><staff-size>" + size + "</staff-size></staff-details></attributes>";
    }

    private static String note(String clef) {
        String head = clef.equals("percussion") ? "<unpitched><display-step>C</display-step><display-octave>5</display-octave></unpitched>"
                : "<pitch><step>C</step><octave>5</octave></pitch>";
        return "<note>" + head + "<duration>1</duration><type>quarter</type></note>";
    }

    private static List<Line> rules(Scene scene) {
        return ScaledObstacles.collect(scene.ink()).stream().filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.STAFF).toList();
    }

    private static List<Line> verticals(Scene scene) {
        return ScaledObstacles.collect(scene.ink()).stream().filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> !line.stem() && line.x() == line.endX() && line.role() != LineRole.STAFF).toList();
    }

    private static void regular(String clef, int lines, int percent) throws Exception {
        double scale = percent / 100.;
        String notes = note(clef).repeat(4) + REGULAR + CLOSE;
        var score = parse(measure(clef, lines, percent) + notes + "<measure>" + notes);
        var scene = Layout.engrave(score, 140);
        double topRule = rules(scene).stream().mapToDouble(Line::y).min().orElseThrow();
        double half = score.systemLayout().lines().staff() * scale / 2;
        double high = topRule - (lines == 1 ? 2 * scale + half : half);
        double low = topRule + (lines == 1 ? 2 * scale + half : (lines - 1) * scale + half);
        var barlines = verticals(scene);
        check(barlines.size() == 2 && barlines.stream().allMatch(line -> Math.abs(line.y() - high) < 1e-8
                && Math.abs(line.endY() - low) < 1e-8),
                "reduced " + clef + " " + lines + "-line normal barlines meet actual rule bounds at staff size " + percent);
    }

    private static void inline() throws Exception {
        String change = "<attributes><staff-details><staff-lines>3</staff-lines></staff-details></attributes>";
        var score = parse(measure("percussion", 1, 100) + note("percussion").repeat(2) + change
                + INLINE + note("percussion").repeat(2) + REGULAR + CLOSE);
        var scene = Layout.engrave(score, 130);
        var anchor = scene.anchors().get(0);
        var verticals = verticals(scene).stream().sorted(Comparator.comparingDouble(Line::x)).toList();
        check(verticals.size() == 2 && Math.abs(verticals.get(0).y() - (anchor.top() - .055)) < 1e-8
                && Math.abs(verticals.get(0).endY() - (anchor.top() + 4.055)) < 1e-8,
                "midmeasure transition spans the one-line rule's full barline extent and preserves both profiles");
        check(Math.abs(verticals.get(1).y() - (anchor.top() + .945)) < 1e-8
                && Math.abs(verticals.get(1).endY() - (anchor.top() + 3.055)) < 1e-8,
                "final barline follows the actual three-line percussion profile");
    }

    private static void ordinaryProfileGap() throws Exception {
        String open = "<measure><print><staff-layout number='2'><staff-distance>100</staff-distance></staff-layout></print>"
                + "<attributes><divisions>1</divisions><staves>2</staves><time><beats>4</beats><beat-type>4</beat-type></time>"
                + "<clef number='1'><sign>percussion</sign></clef><clef number='2'><sign>percussion</sign></clef>"
                + "<staff-details number='2'><staff-lines>1</staff-lines></staff-details></attributes>";
        String change = "<attributes><staff-details number='1'><staff-lines>3</staff-lines></staff-details>"
                + "<staff-details number='2'><staff-lines>5</staff-lines></staff-details></attributes>";
        String stemless = note("percussion").replace("</note>", "<stem>none</stem><staff>%s</staff></note>");
        var score = parse(open + stemless.formatted("1").repeat(2) + change + stemless.formatted("1").repeat(2)
                + "<backup><duration>4</duration></backup>" + stemless.formatted("2").repeat(4) + CLOSE);
        var scene = Layout.engrave(score, 110);
        double top = scene.anchors().stream().filter(anchor -> anchor.staff() == 0).findFirst().orElseThrow().top();
        double bottom = scene.anchors().stream().filter(anchor -> anchor.staff() == 1).findFirst().orElseThrow().top();
        check(bottom - top == 13, "ordinary midmeasure profile change preserves authored ten-space minimum facing rule gap");
    }

    private static void nativeProfileGap() throws Exception {
        String part = "<Part><Staff id='1'><StaffType group='percussion'><lines>5</lines></StaffType><defaultClef>PERC</defaultClef></Staff>"
                + "<Staff id='2'><StaffType group='percussion'><lines>1</lines></StaffType><defaultClef>PERC</defaultClef></Staff></Part>";
        String note = "<voice><Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord></voice>";
        String profile = "<StaffTypeChange><StaffType group='percussion'><lines>%d</lines></StaffType></StaffTypeChange>";
        String staff = "<Staff id='%d'><Measure>" + note + "</Measure><Measure>%s" + note + "</Measure></Staff>";
        var score = nativeScore("<museScore version='4.70'><Score><Style><staffDistance>10</staffDistance>"
                + "<akkoladeDistance>10</akkoladeDistance></Style>" + part + staff.formatted(1, profile.formatted(3))
                + staff.formatted(2, profile.formatted(5)) + "</Score></museScore>");
        var scene = Layout.prepare(score, score.paper()).scene();
        double top = scene.anchors().stream().filter(anchor -> anchor.staff() == 0).findFirst().orElseThrow().top();
        double bottom = scene.anchors().stream().filter(anchor -> anchor.staff() == 1).findFirst().orElseThrow().top();
        check(bottom - top == 13, "native measure-level staff type changes preserve authored facing rule distance");
    }

    private static void joined() throws Exception {
        String start = "<measure><attributes><divisions>1</divisions><staves>2</staves>"
                + "<time><beats>4</beats><beat-type>4</beat-type></time>"
                + "<clef number='1'><sign>percussion</sign></clef><clef number='2'><sign>F</sign><line>4</line></clef>"
                + "<staff-details number='1'><staff-lines>1</staff-lines></staff-details></attributes>";
        String upper = note("percussion").replace("</note>", "<staff>1</staff></note>");
        String lower = note("G").replace("</note>", "<staff>2</staff></note>");
        String body = upper.repeat(4) + "<backup><duration>4</duration></backup>" + lower.repeat(4) + REGULAR + CLOSE;
        var scene = Layout.engrave(parse(start + body), 140);
        var top = scene.anchors().stream().filter(anchor -> anchor.staff() == 0).findFirst().orElseThrow().top();
        var lowerTop = scene.anchors().stream().filter(anchor -> anchor.staff() == 1).findFirst().orElseThrow().top();
        var bars = verticals(scene);
        double lastX = bars.stream().mapToDouble(Line::x).max().orElseThrow();
        var closing = bars.stream().filter(line -> line.x() == lastX).sorted(Comparator.comparingDouble(Line::y)).toList();
        check(closing.size() == 2 && Math.abs(closing.get(0).y() - (top - .055)) < 1e-8
                && Math.abs(closing.get(0).endY() - closing.get(1).y()) < 1e-8
                && Math.abs(closing.get(1).endY() - (lowerTop + 4)) < 1e-8,
                "joined closing barline continues seamlessly from one-line percussion into its partner");
    }
}
