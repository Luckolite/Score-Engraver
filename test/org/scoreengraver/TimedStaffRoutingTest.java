package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.TestScores.check;

final class TimedStaffRoutingTest {
    static void run() throws Exception {
        String mark = "<direction system='only-top' placement='above'><direction-type><words>System cue</words>"
                + "</direction-type><staff>2</staff></direction>";
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>"
                + "<voice>1</voice><type>quarter</type><staff>1</staff></note>";
        String lower = note.replace("<octave>4", "<octave>3").replace("<voice>1", "<voice>2")
                .replace("<staff>1", "<staff>2");
        String middle = "<barline location='middle'><bar-style>regular</bar-style></barline>";
        String hide = "<attributes><staff-details number='1' print-object='no' print-spacing='yes'/></attributes>";
        String measures = "<measure><attributes><divisions>1</divisions><time><beats>4</beats>"
                + "<beat-type>4</beat-type></time><staves>2</staves></attributes>"
                + mark + note + middle + note + hide + mark + middle + note + middle + note
                + "<backup><duration>4</duration></backup>" + lower.repeat(4) + "</measure>"
                + "<measure>" + note.repeat(4) + "<backup><duration>4</duration></backup>"
                + lower.repeat(4) + "</measure>";
        var score = TestScores.parse(measures);
        var visible = score.visibility().select(score, 0, 2, List.of(), List.of(), List.of());
        var sections = new StaffSections(score, 0, 2, visible, new BitSet());
        var routing = new SystemDirections(score);
        var upper = routing.at(0, 0, sections);
        var bottom = routing.at(1, 0, sections);
        check(upper.size() == 1 && upper.get(0).time().equals(Time.ZERO)
                && bottom.size() == 1 && bottom.get(0).time().equals(new Time(2, 1)),
                "system-scoped point directions follow the staff printing at their own onset");
        var edgeScore = TestScores.parse("<measure><attributes><divisions>1</divisions><time><beats>4</beats>"
                + "<beat-type>4</beat-type></time><staves>2</staves></attributes>"
                + note.repeat(4) + hide + mark + "<backup><duration>4</duration></backup>"
                + lower.repeat(4) + "</measure><measure>" + note.repeat(4)
                + "<backup><duration>4</duration></backup>" + lower.repeat(4) + "</measure>");
        var edgeVisible = edgeScore.visibility().select(edgeScore, 0, 2, List.of(), List.of(), List.of());
        var edgeSections = new StaffSections(edgeScore, 0, 2, edgeVisible, new BitSet());
        check(!edgeSections.prints(0, 0, new Time(4, 1)) && edgeSections.printsAtEvent(0, 0, new Time(4, 1))
                && !edgeSections.prints(0, 1, Time.ZERO), "outgoing measure-edge events precede the next display state");
        var edgeRouting = new SystemDirections(edgeScore);
        check(edgeRouting.at(0, 0, edgeSections).size() == 1 && edgeRouting.at(1, 0, edgeSections).isEmpty(),
                "system direction at the exact outgoing edge uses the preceding staff");
        String start = "<direction system='only-top' placement='below'><direction-type><wedge type='crescendo'/>"
                + "</direction-type><staff>1</staff></direction>";
        String stop = start.replace("crescendo", "stop");
        String show = hide.replace("print-object='no'", "print-object='yes'");
        String endingStart = "<barline location='left'><ending number='1' type='start' system='only-top'/></barline>";
        String endingEnd = "<barline location='right'><ending number='1' type='stop'/></barline>";
        var spanScore = TestScores.parse("<measure><attributes><divisions>1</divisions><time><beats>4</beats>"
                + "<beat-type>4</beat-type></time><staves>2</staves></attributes>" + hide + endingStart + start + note.repeat(2)
                + show + note.repeat(2) + stop + endingEnd + "<backup><duration>4</duration></backup>" + lower.repeat(4) + "</measure>");
        var spanVisible = spanScore.visibility().select(spanScore, 0, 1, List.of(), List.of(), List.of());
        var spanSections = new StaffSections(spanScore, 0, 1, spanVisible, new BitSet());
        var spanRouting = new SystemDirections(spanScore);
        spanRouting.beginSystem(List.of(), spanSections, 0, 1);
        check(spanRouting.at(0, 0, spanSections).isEmpty() && spanRouting.at(1, 0, spanSections).size() == 2,
                "system span uses the opening visible staff throughout a cutaway system");
        var endingBars = new Barlines(spanScore.form(), 0, 1, 0, false);
        endingBars.set(1, 30, Signatures.Boundary.EMPTY);
        var endingInk = new ArrayList<Scene.Ink>();
        endingBars.endings(endingInk, new Skyline(40, 0, 4), 0, 0, 0, 0, spanSections);
        check(endingInk.isEmpty(), "only-top ending does not float over a staff hidden at its opening");
        endingBars.endings(endingInk, new Skyline(40, 10, 14), 10, 1, 0, 0, spanSections);
        check(endingInk.stream().anyMatch(Scene.Label.class::isInstance), "the opening visible lower staff carries the ending label");
        var bars = new Barlines(score.form(), 0, 2, 0, false);
        bars.inlineAt(0, new Time(1, 1), 10);
        bars.inlineAt(0, new Time(2, 1), 20);
        bars.inlineAt(0, new Time(3, 1), 30);
        bars.set(1, 40, Signatures.Boundary.EMPTY);
        bars.set(2, 60, Signatures.Boundary.EMPTY);
        var ink = new ArrayList<Scene.Ink>();
        bars.draw(ink, new double[]{0, 10}, score, visible, sections);
        check(ink.stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .anyMatch(line -> Math.abs(line.x() - 10) < .5 && line.y() < 1),
                "inline barline on upper staff before the timed hide");
        for (int x : List.of(20, 30, 40, 60)) {
            var lines = ink.stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(line -> Math.abs(line.x() - x) < .5).toList();
            check(!lines.isEmpty() && lines.stream().allMatch(line -> line.y() >= 10),
                    "barline at " + x + " prints only the lower staff after timed hide");
        }
    }
}
