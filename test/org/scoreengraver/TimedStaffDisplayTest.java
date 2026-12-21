package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.SystemLayout.StaffDisplay;
import static org.scoreengraver.TimedStaffDisplay.Position;
import static org.scoreengraver.TimedStaffDisplay.Run;

final class TimedStaffDisplayTest {
    private static void check(boolean result, String message) { if (!result) throw new AssertionError(message); }
    private static Time t(int n) { return new Time(n, 1); }
    static void run() throws Exception {
        model();
        parsedSections();
        TimedStaffRoutingTest.run();
        TimedCrossStaffTest.run();
        TimedStaffSpacingTest.run();
        TimedStaffFlagTest.run();
        TimedCrossFlagTest.run();
        ForwardExtentTest.run();
        TimedStaffInkTest.run();
    }
    private static void model() {
        var opening = new TreeMap<Integer, StaffDisplay>();
        opening.put(1, StaffDisplay.SHOW);
        opening.put(4, StaffDisplay.HIDE);
        opening.put(5, StaffDisplay.SHOW);
        var changes = new TreeMap<Position, StaffDisplay>();
        changes.put(new Position(1, t(1)), StaffDisplay.CUTAWAY);
        changes.put(new Position(1, t(3)), StaffDisplay.HIDE);
        changes.put(new Position(2, t(2)), StaffDisplay.SHOW);
        changes.put(new Position(2, t(4)), StaffDisplay.HIDE);
        var track = new TimedStaffDisplay(Map.of(1, changes));
        check(track.runs(1, 1, t(4), opening).equals(List.of(
                new Run(t(0), t(1), StaffDisplay.SHOW), new Run(t(1), t(3), StaffDisplay.CUTAWAY),
                new Run(t(3), t(4), StaffDisplay.HIDE))), "interleaved authored submeasure states");
        check(track.runs(1, 2, t(4), opening).equals(List.of(new Run(t(0), t(2), StaffDisplay.HIDE),
                new Run(t(2), t(4), StaffDisplay.SHOW))), "measure-end transition creates no empty interval");
        check(track.beforeEnd(1, 2, t(4), opening) == StaffDisplay.SHOW
                && track.at(1, 3, Time.ZERO, opening) == StaffDisplay.HIDE,
                "measure-end change applies only to later time");
        check(track.at(1, 5, Time.ZERO, opening) == StaffDisplay.SHOW, "opening update supersedes earlier timed state");
        check(track.coverage(1, 1, 3, opening, i -> t(4)) == StaffDisplay.SHOW
                && track.coverage(1, 3, 5, opening, i -> t(4)) == StaffDisplay.HIDE,
                "whole-system allocation derives from physically present intervals");
        check(track.hasChange(2) && !track.hasChange(3) && track.hasStaff(1) && !track.hasStaff(0),
                "timed transitions are discoverable for rest compression and fit");
        changes.clear();
        check(track.hasChange(1), "authored state is immutable");

    }


    private static void parsedSections() throws Exception {
        for (String space : List.of("", " print-spacing='yes'", " print-spacing='no'")) {
            StaffDisplay hidden = space.contains("no") ? StaffDisplay.HIDE : StaffDisplay.CUTAWAY;
            String hide = "<attributes><staff-details number='2' print-object='no'" + space + "/></attributes>";
            String show = "<attributes><staff-details number='2' print-object='yes'/></attributes>";
            Score score = xml("", hide, "");
            var layout = score.systemLayout();
            check(layout.displayRuns(1, 0, t(4)).equals(List.of(
                    new Run(t(0), t(2), StaffDisplay.SHOW), new Run(t(2), t(4), hidden))),
                    "authored mid-measure display changes retain exact musical time");
            check(score.staves().stream().flatMap(List::stream).flatMap(bar -> bar.events().stream()).count() == 16
                    && score.staves().stream().flatMap(List::stream).flatMap(bar -> bar.events().stream())
                    .allMatch(Score.Event::visible), "visibility track preserves source events and flags");
            check(layout.display(1, 1, 2, bar -> t(4)) == hidden, "full-row print spacing after a timed transition");
            BitSet visible = score.visibility().select(score, 0, 2, List.of(), List.of(), List.of());
            BitSet required = new BitSet();
            required.set(1);
            var sections = new StaffSections(score, 0, 2, visible, required);
            check(sections.prints(1, 0, t(1)) && !sections.prints(1, 0, t(2))
                    && !sections.prints(1, 1) && !sections.boundary(1, 1),
                    "timed interval state controls print and boundary, even when staff position is required");
            check(sections.opening().get(1) && sections.coverage(1) == StaffDisplay.SHOW,
                    "one printed interval reserves its system row");
            check(!score.visibility().select(score, 1, 2, List.of(), List.of(), List.of()).get(1),
                    "fully hidden system has no printed staff");
            Score reentry = xml(hide, show, "");
            var reentryVisible = reentry.visibility().select(reentry, 0, 2, List.of(), List.of(), List.of());
            sections = new StaffSections(reentry, 0, 2, reentryVisible, new BitSet());
            check(!sections.opening().get(1) && !sections.prints(1, 0, t(1)) && sections.prints(1, 0, t(2))
                    && sections.boundary(1, 1), "precise reentry restores staff from the authored beat");
            Score whole = xml(hide, "", show);
            check(whole.systemLayout().timedStaffDisplay().isEmpty()
                    && whole.systemLayout().display(1, 0, 1) == hidden
                    && whole.systemLayout().display(1, 1, 2) == StaffDisplay.SHOW,
                    "whole-measure visibility remains compatible");
        }
        Score spacingOnly = xml("", "<attributes><staff-details number='2' print-spacing='no'/></attributes>", "");
        check(spacingOnly.systemLayout().timedStaffDisplay().isEmpty(), "spacing alone preserves the display state");
    }

    private static Score xml(String opening, String middle, String nextOpening) throws Exception {
        String upper = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>"
                + "<voice>1</voice><type>quarter</type><staff>1</staff></note>";
        String lower = "<note><pitch><step>C</step><octave>3</octave></pitch><duration>1</duration>"
                + "<voice>2</voice><type>quarter</type><staff>2</staff></note>";
        String backup = "<backup><duration>4</duration></backup>";
        String score = "<score-partwise version='4.0'><part-list><score-part id='P1'><part-name>Piano</part-name>"
                + "</score-part></part-list><part id='P1'><measure number='1'><attributes><divisions>1</divisions>"
                + "<key><fifths>0</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time><staves>2</staves>"
                + "<clef number='1'><sign>G</sign><line>2</line></clef>"
                + "<clef number='2'><sign>F</sign><line>4</line></clef></attributes>"
                + opening + upper.repeat(2) + middle + upper.repeat(2) + backup + lower.repeat(4)
                + "</measure><measure number='2'>" + nextOpening + upper.repeat(4) + backup + lower.repeat(4)
                + "</measure></part></score-partwise>";
        return MusicXml.read(new ByteArrayInputStream(score.getBytes(StandardCharsets.UTF_8)));
    }
}
