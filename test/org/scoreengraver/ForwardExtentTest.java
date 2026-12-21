package org.scoreengraver;

import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.SystemLayout.StaffDisplay;
import static org.scoreengraver.TimedStaffDisplay.Run;
import static org.scoreengraver.TestScores.*;

final class ForwardExtentTest {
    private static final String ATTRIBUTES = "<attributes><divisions>2</divisions><time><beats>4</beats>"
            + "<beat-type>4</beat-type></time></attributes>";
    private static final String NOTE = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration>"
            + "<voice>1</voice><type>quarter</type></note>";
    private static final String HIDE = "<attributes><staff-details print-object='no'/></attributes>";
    private static final String SHOW = "<attributes><staff-details print-object='yes'/></attributes>";
    private static String forward(int duration) { return "<forward><duration>" + duration + "</duration></forward>"; }
    private static Time beats(int n) { return new Time(n, 1); }

    static void run() throws Exception {
        var trailing = parse("<measure>" + ATTRIBUTES + NOTE + forward(2) + HIDE + forward(4) + "</measure>");
        extent(trailing, beats(4));
        check(trailing.systemLayout().displayRuns(0, 0, trailing.measureDuration(0)).equals(List.of(
                new Run(Time.ZERO, beats(2), StaffDisplay.SHOW), new Run(beats(2), beats(4), StaffDisplay.CUTAWAY))),
                "trailing explicit cursor time contains the actual display transition");
        check(trailing.staves().get(0).get(0).events().size() == 1
                && trailing.staves().get(0).get(0).events().get(0).duration().equals(beats(1)),
                "duration metadata adds no fabricated note or changed event duration");
        check(Reflow.ALL.apply(trailing, true).forwardExtents().equals(trailing.forwardExtents())
                && trailing.withStaffVisibility(StaffVisibility.ALL).forwardExtents().equals(trailing.forwardExtents())
                && trailing.withLastSystemFillLimit(1).forwardExtents().equals(trailing.forwardExtents()),
                "score and page-policy copies preserve source measure extents");

        var pickup = parse("<measure implicit='yes'>" + ATTRIBUTES + NOTE + forward(1) + HIDE + forward(1) + "</measure>");
        extent(pickup, beats(2));
        check(pickup.systemLayout().displayRuns(0, 0, pickup.measureDuration(0)).get(1).from().equals(new Time(3,2)),
                "partial pickup time remains exact rather than filling written meter");

        var empty = parse("<measure implicit='yes'>" + ATTRIBUTES + HIDE + forward(2) + SHOW + forward(2) + "</measure>");
        extent(empty, beats(2));
        check(empty.staves().get(0).get(0).events().isEmpty()
                && empty.systemLayout().displayRuns(0, 0, empty.measureDuration(0)).equals(List.of(
                new Run(Time.ZERO, beats(1), StaffDisplay.CUTAWAY), new Run(beats(1), beats(2), StaffDisplay.SHOW))),
                "forward-only pickup keeps its authored extent and no note events");
        Scene shown = Layout.engrave(empty, 82);
        check(shown.anchors().isEmpty() && Scene.leaves(shown.ink()).filter(i -> i instanceof Scene.Line line
                && line.role() == Scene.LineRole.STAFF).count() == 5, "half-measure reentry prints one five-line staff fragment");

        var backup = parse("<measure>" + ATTRIBUTES + NOTE + forward(2) + HIDE + forward(4)
                + "<backup><duration>8</duration></backup>" + NOTE.replace("<voice>1", "<voice>2") + "</measure>");
        extent(backup, beats(4));
        check(backup.staves().get(0).get(0).events().stream().allMatch(event -> event.onset().equals(Time.ZERO)),
                "max forward cursor survives backup across voices");

        var multipart = parse("<measure>" + ATTRIBUTES + NOTE + forward(6) + "</measure></part>"
                + "<part><measure>" + ATTRIBUTES + NOTE.repeat(2) + "</measure>");
        extent(multipart, beats(4));

        var writtenForward = parse("<measure>" + ATTRIBUTES + NOTE + forward(2) + "</measure>");
        String hiddenNote = NOTE.replace("<note>", "<note print-object='no' print-spacing='no'>")
                .replace("<duration>2", "<duration>1").replace("<type>quarter", "<type>eighth");
        var hiddenNotes = parse("<measure>" + ATTRIBUTES + NOTE + hiddenNote.repeat(2) + "</measure>");
        check(grid(writtenForward).duration().equals(grid(hiddenNotes).duration())
                && grid(writtenForward).width().equals(grid(hiddenNotes).width()),
                "explicit trailing forward and no-spacing hidden attacks share identical elapsed rhythmic spacing");
        var forwardScene = Layout.engrave(writtenForward, 82);
        var hiddenScene = Layout.engrave(hiddenNotes, 82);
        check(forwardScene.anchors().size() == 1 && hiddenScene.anchors().size() == 3
                && Math.abs(forwardScene.anchors().get(0).x() - hiddenScene.anchors().get(0).x()) < 1e-8,
                "trailing hidden notes keep their anchors without shifting the visible attack");
        var ordinary = parse("<measure implicit='yes'>" + ATTRIBUTES + NOTE + "</measure>");
        check(ordinary.forwardExtents().isEmpty() && ordinary.measureDuration(0).equals(beats(1))
                && grid(ordinary).duration().equals(beats(1)), "pickup without explicit forward remains short");
        var leading = parse("<measure>" + ATTRIBUTES + forward(2) + NOTE + "</measure>");
        check(leading.forwardExtents().isEmpty() && leading.measureDuration(0).equals(beats(2))
                && grid(leading).duration().equals(beats(2)), "forward already covered by a later note needs no duplicate metadata");
    }

    private static void extent(Score score, Time expected) {
        check(score.forwardExtents().equals(Map.of(0, expected)) && score.measureDuration(0).equals(expected)
                && grid(score).duration().equals(expected), "explicit forward end survives parser, model and rhythmic grid");
    }

    private static HorizontalLayout.Grid grid(Score score) {
        return new HorizontalLayout(score, PageAreas.resolve(score, score.paper()), new RestGroups(score), new Arpeggios(),
                new StaffGroups.Columns(score.groups(), score.staves().size())).measure().get(0);
    }
}
