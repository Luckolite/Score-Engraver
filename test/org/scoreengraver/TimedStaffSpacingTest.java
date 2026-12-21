package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.TestScores.*;

final class TimedStaffSpacingTest {
    private static final String ATTRIBUTES = "<measure><attributes><divisions>1</divisions><time><beats>4</beats>"
            + "<beat-type>4</beat-type></time><staves>2</staves><clef number='1'><sign>G</sign>"
            + "<line>2</line></clef><clef number='2'><sign>F</sign><line>4</line></clef></attributes>";
    private static final String NOTE = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>"
            + "<voice>1</voice><type>quarter</type><staff>1</staff></note>";
    private static final String LOWER = NOTE.replace("<octave>4", "<octave>3").replace("<voice>1", "<voice>2")
            .replace("<staff>1", "<staff>2");
    private static String fancy(String note) {
        return note.replace("<step>C</step>", "<step>D</step><alter>2</alter>")
                .replace("<type>quarter</type>", "<type>quarter</type><accidental>double-sharp</accidental>")
                .replace("</note>", "<notations><arpeggiate number='1'/></notations>"
                        + "<lyric><text>Strikingly-long-hidden-notation-and-word</text></lyric></note>");
    }

    private static Score score(String space, boolean hiddenFancy, boolean upperFancy) throws Exception {
        String hide = "<attributes><staff-details number='2' print-object='no' print-spacing='" + space + "'/></attributes>";
        String show = "<attributes><staff-details number='2' print-object='yes'/></attributes>";
        String upper = upperFancy ? fancy(NOTE) : NOTE;
        String lower = hiddenFancy ? fancy(LOWER) : LOWER;
        return parse(ATTRIBUTES + NOTE + hide + upper.repeat(2) + show + NOTE
                + "<backup><duration>4</duration></backup>" + LOWER + lower.repeat(2) + LOWER + "</measure>");
    }

    static void run() throws Exception {
        double simpleEnd = 0;
        for (boolean upperFancy : List.of(false,true)) {
            Score plain = score("no", false, upperFancy);
            Score hidden = score("no", true, upperFancy);
            var plainScene = Layout.engrave(plain, 100);
            var hiddenScene = Layout.engrave(hidden, 100);
            if (upperFancy) check(upperPositions(hiddenScene).get(3) > simpleEnd,
                    "simultaneous printed upper ink still reserves its full width");
            else simpleEnd = upperPositions(hiddenScene).get(3);
            check(plainScene.anchors().size() == 8 && hiddenScene.anchors().size() == 8,
                    "HIDE retains every source anchor and its playback identity");
            check(upperPositions(plainScene).equals(upperPositions(hiddenScene)),
                    "hidden lower ink widths cannot skew simultaneous visible staff positions");
            Score cutaway = score("yes", true, upperFancy);
            var cutScene = Layout.engrave(cutaway, 100);
            if (!upperFancy) check(upperPositions(cutScene).get(3) > upperPositions(hiddenScene).get(3),
                    "explicit CUTAWAY print-spacing preserves requested notation room");
            var shown = Layout.engrave(hidden.withStaffVisibility(StaffVisibility.ALL), 100);
            var allCut = Layout.engrave(cutaway.withStaffVisibility(StaffVisibility.ALL), 100);
            check(upperPositions(shown).equals(upperPositions(allCut)),
                    "ALL policy engraves and reserves every source mark regardless of display state");
        }

        denseHidden();
        hiddenGraceAndLeading();
        Score plain = score("no", false, false);
        var horizontal = new HorizontalLayout(plain, PageAreas.resolve(plain, plain.paper()), new RestGroups(plain),
                new Arpeggios(), new StaffGroups.Columns(plain.groups(), plain.staves().size()));
        var grid = horizontal.measure().get(0);
        double scale = .8, span = grid.width().at(scale);
        double before = grid.position(new Time(0,1), scale, span), attack = grid.position(new Time(1,1), scale, span);
        check(Math.abs(grid.staffBoundary(new Time(1,1), scale, span) - (before + attack) / 2) < 1e-8,
                "cutaway boundary at an attack starts before the arriving head");
        double head1 = grid.position(new Time(1,1), scale, span);
        double edge2 = grid.staffBoundary(new Time(2,1), scale, span);
        check(Math.abs(grid.staffBoundary(new Time(3,2), scale, span) - (head1 + edge2) / 2) < 1e-8,
                "a transition between attacks interpolates from the preceding head toward the next staff edge");
        double previousBoundary = 0;
        for (int tick = 1; tick <= 64; tick++) {
            double boundary = grid.staffBoundary(new Time(tick,16), scale, span);
            check(boundary >= previousBoundary, "near-attack visibility changes retain monotonic physical boundaries");
            previousBoundary = boundary;
        }
        Score leading = parse("<measure><attributes><divisions>1</divisions><time><beats>4</beats>"
                + "<beat-type>4</beat-type></time><staff-details print-object='no' print-spacing='no'/></attributes>"
                + "<forward><duration>2</duration></forward><attributes><staff-details print-object='yes'/></attributes>"
                + NOTE.repeat(2) + "</measure>");
        var leadingGrid = new HorizontalLayout(leading, PageAreas.resolve(leading, leading.paper()),
                new RestGroups(leading), new Arpeggios(), new StaffGroups.Columns(leading.groups(), 1)).measure().get(0);
        double arriving = leadingGrid.position(new Time(2,1), scale, leadingGrid.width().at(scale));
        double opening = leadingGrid.position(Time.ZERO, scale, leadingGrid.width().at(scale));
        check(Math.abs(leadingGrid.staffBoundary(new Time(2,1), scale, leadingGrid.width().at(scale))
                - (opening + arriving) / 2) < 1e-8,
                "initially hidden staff starts between the elapsed opening and visible head");
        String grace = "<note><grace/><pitch><step>D</step><octave>4</octave></pitch>"
                + "<voice>1</voice><type>eighth</type><staff>1</staff></note>";
        Score graceScore = parse(ATTRIBUTES + NOTE + grace.repeat(2) + NOTE.repeat(3) + "</measure>");
        var graceGrid = new HorizontalLayout(graceScore, PageAreas.resolve(graceScore, graceScore.paper()),
                new RestGroups(graceScore), new Arpeggios(), new StaffGroups.Columns(graceScore.groups(), 2)).measure().get(0);
        double previous = graceGrid.offsets().get(new HorizontalLayout.Column(Time.ZERO,0)).at(scale);
        double graceX = graceGrid.offsets().get(new HorizontalLayout.Column(new Time(1,1),1)).at(scale);
        check(Math.abs(graceGrid.staffBoundary(new Time(1,1), scale, graceGrid.width().at(scale))
                - (previous + graceX) / 2) < 1e-8, "resumed staff edge starts before every grace attack on the beat");
    }

    private static void denseHidden() throws Exception {
        String attributes = ATTRIBUTES.replace("<divisions>1", "<divisions>16");
        String upper = NOTE.replace("<duration>1", "<duration>16");
        String lower = LOWER.replace("<duration>1", "<duration>16");
        String fast = lower.replace("<duration>16</duration>", "<duration>1</duration>")
                .replace("<type>quarter</type>", "<type>64th</type>");
        String hide = "<attributes><staff-details number='2' print-object='no' print-spacing='no'/></attributes>";
        String show = "<attributes><staff-details number='2' print-object='yes'/></attributes>";
        String first = upper.replace("</note>", "<lyric><text>Long visible lyric</text></lyric></note>");
        String last = upper.replace("</note>", "<lyric><text>Second visible lyric</text></lyric></note>");
        String start = attributes + first + hide + upper.repeat(2) + show + last
                + "<backup><duration>64</duration></backup>" + lower;
        var plain = Layout.engrave(parse(start + lower.repeat(2) + lower + "</measure>"), 100);
        var dense = Layout.engrave(parse(start + fast.repeat(32) + lower + "</measure>"), 100);
        check(plain.anchors().size() == 8 && dense.anchors().size() == 38,
                "every hidden dense subdivision retains its indexed anchor");
        check(upperPositions(plain).equals(upperPositions(dense)),
                "dense hidden-only attacks cannot impose independent rhythmic gaps or disturb visible underlay");
        var cut = Layout.engrave(parse(start.replace("print-spacing='no'", "print-spacing='yes'")
                + fast.repeat(32) + lower + "</measure>"), 100);
        check(upperPositions(cut).get(3) > upperPositions(dense).get(3),
                "CUTAWAY retains authored timing-space reservation for dense subdivisions");
        double previous = Double.NEGATIVE_INFINITY;
        for (Scene.Anchor anchor : dense.anchors()) {
            if (anchor.staff() != 1) continue;
            check(anchor.x() > previous, "hidden subdivision anchors interpolate in musical order");
            previous = anchor.x();
        }
    }

    private static void hiddenGraceAndLeading() throws Exception {
        String hide = "<attributes><staff-details print-object='no' print-spacing='no'/></attributes>";
        String show = "<attributes><staff-details print-object='yes'/></attributes>";
        String one = "<measure><attributes><divisions>1</divisions><time><beats>4</beats>"
                + "<beat-type>4</beat-type></time></attributes>";
        String note = NOTE.replace("<staff>1</staff>", "");
        String grace = "<note><grace/><pitch><step>D</step><octave>4</octave></pitch>"
                + "<type>eighth</type></note>";
        for (boolean resumes : List.of(false,true)) {
            var score = parse(one + hide + note + grace.repeat(2) + note + (resumes ? show : hide)
                    + note.repeat(2) + "</measure>");
            var scene = Layout.engrave(score, 100);
            check(scene.anchors().size() == 6 && scene.anchors().stream().allMatch(a -> Double.isFinite(a.x())),
                    "leading and all-hidden rows retain every grace and ordinary event coordinate");
            var grid = new HorizontalLayout(score, PageAreas.resolve(score, score.paper()), new RestGroups(score),
                    new Arpeggios(), new StaffGroups.Columns(score.groups(),1)).measure().get(0);
            check(grid.chords().get(0).stream().allMatch(c -> grid.offsets().containsKey(new HorizontalLayout.Column(c.event()))),
                    "anchor offset map contains every hidden grace and ordinary event column");
        }
    }

    private static List<Double> upperPositions(Scene scene) {
        return scene.anchors().stream().filter(anchor -> anchor.staff() == 0).map(Scene.Anchor::x).toList();
    }
}
