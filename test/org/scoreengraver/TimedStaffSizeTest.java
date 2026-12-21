package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.TestScores.*;

final class TimedStaffSizeTest {
    private static final String OPEN = "<measure><attributes><divisions>1</divisions><time><beats>4</beats>"
            + "<beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>";
    private static final String NOTE = "<note><pitch><step>G</step><octave>4</octave></pitch>"
            + "<duration>1</duration><type>quarter</type></note>";
    private static final String CLOSE = "</measure>";
    private static String detail(String content) {
        return "<attributes><staff-details>" + content + "</staff-details></attributes>";
    }
    private static String size(int percent) { return detail("<staff-size>" + percent + "</staff-size>"); }
    private static Time t(int beat) { return new Time(beat, 1); }

    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        transitions();
        exactBoundary();
        rewindAndSeparateStaff();
        ordinaryOpeningCompatibility();
        lineIntersections();
        horizontalScale();
        boundaryGeometry();
        oneLineBarline();
        staffGap();
        trailingGrace();
    }

    private static void transitions() throws Exception {
        Score score = parse(OPEN + size(85) + NOTE + size(60) + NOTE + detail("<staff-type>cue</staff-type>")
                + NOTE + detail("<staff-type>cue</staff-type><staff-size>120</staff-size><staff-lines>3</staff-lines>")
                + NOTE + CLOSE + "<measure>" + NOTE.repeat(4) + CLOSE);
        var layout = score.systemLayout();
        check(layout.staffSize(0, 0) == .85 && layout.staffSize(0, 0, t(1)) == .6
                && layout.staffSize(0, 0, t(2)) == .7 && layout.staffSize(0, 0, t(3)) == 1.2
                && layout.staffSize(0, 1) == 1.2, "local sizes, explicit priority and inherited opening");
        check(layout.staffSizeRuns(0, 0, t(4)).equals(List.of(new TimedStaffSize.Run(t(0), t(1), .85),
                new TimedStaffSize.Run(t(1), t(2), .6), new TimedStaffSize.Run(t(2), t(3), .7),
                new TimedStaffSize.Run(t(3), t(4), 1.2))), "size runs split at written times");
        check(layout.maxStaffSize(0, 0, t(4)) == 1.2 && !layout.sizeChange(1),
                "inherited scale does not introduce a new explicit opening break");
        check(score.staves().get(0).get(0).linesAt(t(2)) == 5 && score.staves().get(0).get(0).linesAt(t(3)) == 3,
                "independent timed line count preserved alongside scale");
        check(Reflow.ALL.apply(score, true).systemLayout().timedStaffSize().equals(layout.timedStaffSize()),
                "reflow retains written local sizes");
    }

    private static void exactBoundary() throws Exception {
        var layout = parse(OPEN + NOTE.repeat(2) + size(70) + NOTE.repeat(2) + size(180) + CLOSE
                + "<measure>" + NOTE.repeat(4) + CLOSE + "<measure>" + size(100) + NOTE.repeat(4) + CLOSE).systemLayout();
        check(layout.staffSizeBeforeEnd(0, 0, t(4)) == .7 && layout.staffSize(0, 0, t(4)) == 1.8,
                "closing transition changes only the next side of the boundary");
        check(layout.maxStaffSize(0, 0, t(4)) == 1 && layout.staffSize(0, 1) == 1.8 && !layout.sizeChange(1),
                "closing transition inherits without expanding outgoing row");
        check(layout.staffSize(0, 2) == 1 && layout.sizeChange(2), "explicit reset changes opening scale");
        check(layout.hasStaffSizes() && layout.staffSizeChanges(0, 0).size() == 2,
                "timed-only scale is detected and exposes exact changes");
    }

    private static void rewindAndSeparateStaff() throws Exception {
        String start = OPEN.replace("<divisions>1</divisions>", "<divisions>1</divisions><staves>2</staves>");
        String staffTwo = NOTE.replace("</note>", "<staff>2</staff></note>");
        String change = "<attributes><staff-details number='2'><staff-size>50</staff-size></staff-details></attributes>";
        String override = change.replace(">50<", ">90<");
        String restoreCursor = "<backup><duration>2</duration></backup>";
        Score score = parse(start + NOTE.repeat(2) + change + NOTE.repeat(2) + restoreCursor
                + override + restoreCursor + staffTwo.repeat(4) + CLOSE);
        var layout = score.systemLayout();
        check(layout.staffSize(0, 0, t(2)) == 1 && layout.staffSize(1, 0, t(1)) == 1
                && layout.staffSize(1, 0, t(2)) == .9, "same-time last declaration wins after a voice rewind and targets its staff");
        check(layout.staffSizeRuns(1, 0, t(4)).size() == 2, "same-time duplicate creates only one transition");
        var repeat = parse(OPEN + NOTE + size(100) + NOTE + size(100) + NOTE.repeat(2) + CLOSE).systemLayout();
        check(repeat.staffSizeRuns(0, 0, t(4)).equals(List.of(new TimedStaffSize.Run(t(0), t(4), 1))),
                "identical adjacent scale declarations do not fragment geometry");
    }

    private static void lineIntersections() throws Exception {
        var score = parse(OPEN + NOTE + detail("<staff-lines>3</staff-lines><staff-size>120</staff-size>") + NOTE
                + "<attributes><staff-details print-object='no' print-spacing='yes'>"
                + "<staff-size>200</staff-size></staff-details></attributes>" + NOTE
                + "<attributes><staff-details print-object='yes'><staff-lines>5</staff-lines>"
                + "<staff-size>60</staff-size></staff-details></attributes>" + NOTE + CLOSE);
        var layout = score.systemLayout();
        var bar = score.staves().get(0).get(0);
        var sizes = layout.staffSizeRuns(0, 0, t(4));
        var visible = layout.displayRuns(0, 0, t(4));
        check(StaffLineRuns.printed(bar, visible, sizes).equals(List.of(
                new StaffLineRuns.ScaledRun(t(0), t(1), 1), new StaffLineRuns.ScaledRun(t(1), t(2), 1.2),
                new StaffLineRuns.ScaledRun(t(3), t(4), .6))), "printed profiles intersect timed visibility and size");
        check(StaffLineRuns.maxHeight(bar, sizes) == 4,
                "physical height combines contemporaneous count and size instead of overestimating independent maxima");
        var expanded = parse(OPEN + NOTE + size(150) + NOTE + detail("<staff-lines>2</staff-lines>")
                + NOTE.repeat(2) + CLOSE);
        var expandedBar = expanded.staves().get(0).get(0);
        var expandedSizes = expanded.systemLayout().staffSizeRuns(0, 0, t(4));
        check(StaffLineRuns.maxHeight(expandedBar, expandedSizes) == 6
                && StaffLineRuns.printed(expandedBar, expanded.systemLayout().displayRuns(0, 0, t(4)), expandedSizes).size() == 3,
                "independent time boundaries split geometry and preserve the true maximum height");
    }

    private static HorizontalLayout.Grid grid(Score score) {
        return new HorizontalLayout(score, PageAreas.resolve(score, score.paper()), new RestGroups(score), new Arpeggios(),
                new StaffGroups.Columns(score.groups(), score.staves().size())).measure().get(0);
    }

    private static void horizontalScale() throws Exception {
        String dotted = NOTE.replace("<duration>1</duration>", "<duration>1</duration><dot/>")
                .replace("<type>quarter</type>", "<type>eighth</type>");
        var normal = grid(parse(OPEN + dotted.repeat(4) + CLOSE));
        var large = grid(parse(OPEN + dotted.repeat(2) + size(180) + dotted.repeat(2) + CLOSE));
        check(normal.spacingOffsets().firstEntry().getValue().equals(large.spacingOffsets().firstEntry().getValue())
                && large.width().fixed() > normal.width().fixed(), "later enlargement reserves additional ink without shifting the first attack");
        var small = grid(parse(OPEN + dotted.repeat(2) + size(60) + dotted.repeat(2) + CLOSE));
        check(small.width().fixed() < normal.width().fixed(), "later reduction uses its smaller local bearing");
        String eighth = NOTE.replace("<type>quarter</type>", "<type>eighth</type>")
                .replace("<duration>1</duration>", "<duration>1</duration><stem>up</stem>");
        String begin = eighth.replace("</note>", "<beam number='1'>begin</beam></note>");
        String end = eighth.replace("</note>", "<beam number='1'>end</beam></note>");
        var score = parse(OPEN + begin + size(180) + end + CLOSE);
        var layout = score.systemLayout();
        var runs = layout.displayRuns(0, 0, t(2));
        var mixed = grid(score);
        int[] members = Chord.groupMembers(mixed.chords().get(0), runs);
        check(members.length == 2 && members[0] == 2 && members[1] == 2,
                "local magnification retains the authored cross-size beam group");
        var ordinaryBeam = grid(parse(OPEN + begin + end + CLOSE));
        check(mixed.width().fixed() > ordinaryBeam.width().fixed(), "mixed beam reserves larger head and shaft geometry");
    }

    private static List<Scene.Ink> barlineInk(Score score, int measures, double[] tops,
                                              boolean inline) {
        var barlines = new Barlines(score.form(), 0, measures, 2, false);
        for (int i = 1; i <= measures; i++) barlines.set(i, 30 * i, Signatures.Boundary.EMPTY);
        if (inline) barlines.inlineAt(0, t(2), 20);
        var visible = new java.util.BitSet();
        visible.set(0, score.staves().size());
        var sections = new StaffSections(score, 0, measures, visible, visible);
        var ink = new java.util.ArrayList<Scene.Ink>();
        barlines.draw(ink, tops, score, visible, sections);
        return ink;
    }

    private static void boundaryGeometry() throws Exception {
        String regular = "<barline location='right'><bar-style>regular</bar-style></barline>";
        var score = parse(OPEN + NOTE.repeat(4) + size(60) + regular + CLOSE
                + "<measure>" + NOTE.repeat(4) + regular + CLOSE);
        var vertical = barlineInk(score, 2, new double[]{10}, false).stream()
                .filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast).toList();
        check(vertical.stream().anyMatch(line -> line.x() == 30 && line.y() == 10 && line.endY() == 14)
                && vertical.stream().anyMatch(line -> line.x() == 60 && line.y() == 10 && line.endY() == 12.4),
                "shared boundary spans both profile heights; final boundary uses closing size");
        String change = detail("<staff-lines>3</staff-lines><staff-size>180</staff-size>");
        String middle = "<barline location='middle'><bar-style>regular</bar-style></barline>";
        var inline = parse(OPEN + NOTE.repeat(2) + change + middle + NOTE.repeat(2) + regular + CLOSE);
        var inlineInk = barlineInk(inline, 1, new double[]{10}, true);
        check(inlineInk.stream().anyMatch(item -> item instanceof Scene.Line line && line.x() < 20
                && line.x() > 19 && line.y() == 10 && line.endY() == 14),
                "inline barline spans true larger side rather than multiplying independent maxima");
        String bothRepeat = "<barline location='middle'><repeat direction='backward'/><repeat direction='forward'/></barline>";
        var repeat = parse(OPEN + NOTE.repeat(2) + change + bothRepeat + NOTE.repeat(2) + regular + CLOSE);
        var dots = barlineInk(repeat, 1, new double[]{10}, true).stream().filter(Scene.Glyph.class::isInstance)
                .map(Scene.Glyph.class::cast).filter(glyph -> glyph.code() == 0xe044).map(Scene.Glyph::y).sorted().toList();
        check(dots.size() == 4 && Math.abs(dots.get(0) - 10.9) < 1e-8 && Math.abs(dots.get(1) - 11.5) < 1e-8
                && Math.abs(dots.get(2) - 12.5) < 1e-8 && Math.abs(dots.get(3) - 12.7) < 1e-8,
                "opposite repeat dots center in each local rule profile");
        var percussion = parse(OPEN.replace("<sign>G</sign>", "<sign>percussion</sign>") + NOTE.repeat(2)
                + detail("<staff-lines>1</staff-lines><staff-size>180</staff-size>") + NOTE.repeat(2) + CLOSE);
        var edge = StaffBoundaryProfile.at(percussion, 0, 0, t(2));
        check(edge.top() == 3.6 && edge.bottom() == 3.6 && edge.repeatCenter(10) == 13.6,
                "reduced percussion barline follows actual centered physical rule");
    }

    private static void oneLineBarline() throws Exception {
        String regular = "<barline location='right'><bar-style>regular</bar-style></barline>";
        for (String clef : List.of("G", "percussion")) {
            var score = parse(OPEN.replace("<sign>G</sign>", "<sign>" + clef + "</sign>")
                    + detail("<staff-lines>1</staff-lines>") + NOTE.repeat(2) + size(60) + NOTE.repeat(2) + regular + CLOSE);
            var scene = Layout.engrave(score, 110);
            var anchor = scene.anchors().get(3);
            var edge = StaffBoundaryProfile.at(score, 0, 0, t(3));
            double rule = anchor.top() + edge.top();
            double half = (2 + score.systemLayout().lines().staff() / 2) * .6;
            var ink = ScaledObstacles.collect(scene.ink());
            check(ink.stream().anyMatch(item -> item instanceof Scene.Line line && !line.stem() && line.x() == line.endX()
                    && Math.abs(line.y() - rule + half) < 1e-9 && Math.abs(line.endY() - rule - half) < 1e-9),
                    "one-line " + clef + " barline extends two scaled staff spaces and half rule width on each side");
            check(ink.stream().anyMatch(item -> item instanceof Scene.Line line && line.role() == Scene.LineRole.STAFF
                    && Math.abs(line.y() - rule) < 1e-9), "barline is centered on the actual single visible rule");
            check(edge.top() == edge.bottom(), "one-line actual rule extent remains distinct from extended barline");
        }
    }

    private static double gap(Score score) {
        var both = new java.util.BitSet();
        both.set(0, 2);
        return StaffGapGeometry.offset(score, new StaffSections(score, 0, 1, both, both), 0, 1, 0, 1);
    }

    private static void staffGap() throws Exception {
        String start = OPEN.replace("<divisions>1</divisions>", "<divisions>1</divisions><staves>2</staves>")
                .replace("</clef></attributes>", "</clef><clef number='2'><sign>percussion</sign></clef></attributes>");
        String second = NOTE.replace("</note>", "<staff>2</staff></note>");
        String upper = "<staff-details number='1'>", lower = "<staff-details number='2'>";
        String endDetails = "</staff-details>";
        String initial = "<attributes>" + lower + "<staff-lines>1</staff-lines><staff-size>200</staff-size>"
                + endDetails + "</attributes>";
        String change = "<attributes>" + upper + "<staff-lines>3</staff-lines><staff-size>180</staff-size>" + endDetails
                + lower + "<staff-size>100</staff-size>" + endDetails + "</attributes>";
        String voices = "<backup><duration>4</duration></backup>" + second.repeat(4) + CLOSE;
        var score = parse(start + initial + NOTE.repeat(2) + change + NOTE.repeat(2) + voices);
        check(Math.abs(gap(score) - 1.6) < 1e-8,
                "rule gap considers contemporaneous upper and lower staff profiles, not independent maxima");
        String hide = "<attributes><staff-details number='1' print-object='no' print-spacing='no'>"
                + "<staff-size>200</staff-size></staff-details></attributes>";
        String show = "<attributes><staff-details number='1' print-object='yes'>"
                + "<staff-size>100</staff-size></staff-details></attributes>";
        var hidden = parse(start + NOTE + hide + NOTE.repeat(2) + show + NOTE + voices);
        check(gap(hidden) == 4, "non-reserved hidden profiles do not expand facing staff gap");
        var cutaway = parse(start + NOTE + hide.replace("print-spacing='no'", "print-spacing='yes'")
                + NOTE.repeat(2) + show + NOTE + voices);
        check(gap(cutaway) == 8, "cutaway retains local size in the reserved row gap");
        String hideOuter = "<attributes>" + upper + "<line-detail line='1' print-object='no'/>" + endDetails + "</attributes>";
        var absentRule = parse(start + hideOuter + NOTE.repeat(4) + voices);
        check(gap(absentRule) == 3, "outer hidden rule is excluded from actual facing rule gap");
    }

    private static void trailingGrace() throws Exception {
        String grace = "<note><grace slash='yes'/><pitch><step>A</step><octave>4</octave></pitch><type>eighth</type></note>";
        for (String tail : List.of(size(60) + grace, grace + size(60))) {
            var score = parse(OPEN + NOTE.repeat(4) + tail + CLOSE + "<measure>" + NOTE.repeat(4) + CLOSE);
            var scene = Layout.engrave(score, 110);
            var outgoing = scene.anchors().stream().filter(anchor -> anchor.bar() == 0
                    && score.staves().get(0).get(0).events().get(anchor.index()).grace()).findFirst().orElseThrow();
            var incoming = scene.anchors().stream().filter(anchor -> anchor.bar() == 1).findFirst().orElseThrow();
            check(outgoing.staffScale() == 1 && incoming.staffScale() == .6 && outgoing.top() == incoming.top(),
                    "trailing grace belongs to outgoing scale and the next bar inherits the written size");
            check(scene.anchors().size() == 9, "boundary sizing preserves all event anchors");
        }
    }

    private static void ordinaryOpeningCompatibility() throws Exception {
        var layout = parse(OPEN + size(80) + NOTE.repeat(4) + CLOSE + "<measure>" + NOTE.repeat(4) + CLOSE
                + "<measure>" + size(100) + NOTE.repeat(4) + CLOSE).systemLayout();
        check(layout.timedStaffSize().isEmpty() && layout.staffSize(0, 1) == .8 && !layout.sizeChange(1)
                && layout.sizeChange(2) && layout.staffSize(0, 2) == 1, "ordinary opening scale and system break behavior remains intact");
    }
}
