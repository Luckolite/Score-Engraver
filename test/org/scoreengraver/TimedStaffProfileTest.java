package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.TestScores.*;

final class TimedStaffProfileTest {
    private static final String OPEN = "<measure><attributes><divisions>1</divisions><time><beats>4</beats>"
            + "<beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>";
    private static final String NOTE = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>";
    private static String lines(int count) {
        return "<attributes><staff-details><staff-lines>" + count + "</staff-lines></staff-details></attributes>";
    }
    private static Time t(int beat) { return new Time(beat, 1); }

    static void run() throws Exception {
        for (int before : List.of(3, 5)) profile(before, 8 - before);
        rulesAndVisibility();
        independentRuleDetails();
        inlineBarline();
        invisibleRules();
        closingProfile();
        voiceRewind();
        tablature();
    }

    private static void profile(int before, int after) throws Exception {
        Score score = parse(OPEN + lines(before) + NOTE.repeat(2) + lines(after) + NOTE.repeat(2)
                + "</measure><measure>" + NOTE.repeat(4) + "</measure>");
        var staff = score.staves().get(0);
        check(staff.get(0).lines() == before && staff.get(0).linesAt(t(1)) == before
                && staff.get(0).linesAt(t(2)) == after && staff.get(1).lines() == after,
                "timed profile preserves opening, change and inheritance");
        Scene scene = Layout.engrave(score, 120);
        var anchors = scene.anchors();
        check(anchors.size() == 8 && anchors.get(0).top() == anchors.get(7).top(), "profile transition retains timing and one staff row");
        check(ruleCount(scene, anchors.get(0).x()) == before && ruleCount(scene, anchors.get(2).x()) == after
                && ruleCount(scene, anchors.get(4).x()) == after, "staff rule count changes only at the written beat");
        var ledgers = Scene.leaves(scene.ink()).filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.LEDGER).toList();
        double reducedX = anchors.get(before < after ? 0 : 2).headX();
        double fullX = anchors.get(before < after ? 2 : 0).headX();
        check(ledgers.stream().anyMatch(line -> line.x() < reducedX && line.endX() > reducedX)
                && ledgers.stream().noneMatch(line -> line.x() < fullX && line.endX() > fullX),
                "ledger geometry follows the effective line count");
        long totalRules = Scene.leaves(scene.ink()).filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.STAFF).count();
        check(totalRules == 5, "common rule lines join continuously across profiles and the following measure");
        Score reflow = Reflow.ALL.apply(score, false);
        check(reflow.staves().get(0).get(0).lineProfiles().equals(staff.get(0).lineProfiles()), "reflow preserves timed staff profiles");
    }

    private static void rulesAndVisibility() throws Exception {
        String hide = "<attributes><staff-details print-object='no' print-spacing='yes'><staff-lines>3</staff-lines>"
                + "</staff-details></attributes>";
        String show = "<attributes><staff-details print-object='yes'><staff-lines>5</staff-lines>"
                + "<line-detail line='1' print-object='no'/></staff-details></attributes>";
        Scene scene = Layout.engrave(parse(OPEN + NOTE + hide + NOTE.repeat(2) + show + NOTE
                + "</measure><measure>" + NOTE.repeat(4) + "</measure>"), 120);
        var a = scene.anchors();
        check(ruleCount(scene, a.get(0).x()) == 5 && ruleCount(scene, a.get(2).x()) == 0
                && ruleCount(scene, a.get(3).x()) == 4 && ruleCount(scene, a.get(4).x()) == 4,
                "line-detail overrides and visibility are intersected and inherit to the next measure");
        long heads = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(glyph -> Notehead.radius(glyph.code()) > 0).count();
        check(a.size() == 8 && heads == 6, "hidden attacks retain their anchors through simultaneous line changes");
    }

    private static void independentRuleDetails() throws Exception {
        String pattern = "<attributes><staff-details><line-detail line='2' print-object='no'/></staff-details></attributes>";
        Scene scene = Layout.engrave(parse(OPEN + NOTE.repeat(2) + pattern + NOTE.repeat(2)
                + "</measure><measure>" + NOTE.repeat(4) + "</measure>"), 120);
        var a = scene.anchors();
        check(ruleCount(scene, a.get(0).x()) == 5 && ruleCount(scene, a.get(2).x()) == 4
                && ruleCount(scene, a.get(4).x()) == 4, "line details without a staff-lines count retain the effective profile and inherit");
        var opening = Layout.engrave(parse(OPEN + pattern + NOTE.repeat(4) + "</measure>"), 100);
        check(ruleCount(opening, opening.anchors().get(0).x()) == 4, "independent opening line overrides are also preserved");
    }
    private static void inlineBarline() throws Exception {
        String middle = "<barline location='middle'><bar-style>regular</bar-style></barline>";
        var scene = Layout.engrave(parse(OPEN + NOTE.repeat(2) + lines(3) + middle + NOTE.repeat(2) + "</measure>"), 100);
        var a = scene.anchors();
        var rule = Scene.leaves(scene.ink()).filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.PLAIN && line.x() == line.endX()
                        && line.x() > a.get(1).x() && line.x() < a.get(2).x()).findFirst().orElseThrow();
        check(Math.abs(rule.endY() - a.get(0).top() - 4) < 1e-8, "inline rule joins the taller adjacent staff profile");
        var removed = Scene.leaves(scene.ink()).filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.STAFF && line.y() > a.get(0).top() + 2).toList();
        check(removed.size() == 2 && removed.stream().allMatch(line -> Math.abs(line.endX() - rule.x()) < 1e-8),
                "removed staff rules meet the written inline barline at the profile transition");
    }
    private static void invisibleRules() throws Exception {
        String detail = "<attributes><staff-details><line-detail line='1' print-object='yes'/></staff-details></attributes>";
        Scene scene = Layout.engrave(parse(OPEN + NOTE.repeat(2) + lines(0) + NOTE + detail + NOTE + "</measure>"), 100);
        var a = scene.anchors();
        check(ruleCount(scene, a.get(0).x()) == 5 && ruleCount(scene, a.get(2).x()) == 0,
                "zero written lines suppress only staff rules at their own beat");
        check(Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(glyph -> Notehead.radius(glyph.code()) > 0).count() == 4, "a virtual invisible grid retains written notes");
    }

    private static void closingProfile() throws Exception {
        Score score = parse(OPEN + NOTE.repeat(4) + lines(3) + "</measure><measure>" + NOTE.repeat(4) + "</measure>");
        var bars = score.staves().get(0);
        check(bars.get(0).linesAt(bars.get(0).priorTime(t(4))) == 5 && bars.get(1).lines() == 3,
                "a change at the exact closing edge belongs to the following printed profile");
        check(bars.get(0).maxHeight(t(4)) == 4, "the closing profile does not alter the outgoing row height");
        Score expansion = parse(OPEN + lines(3) + NOTE.repeat(4) + lines(5) + "</measure><measure>" + NOTE.repeat(4) + "</measure>");
        check(expansion.staves().get(0).get(0).maxHeight(t(4)) == 2, "an exact closing expansion cannot enlarge the preceding staff row");
    }

    private static void voiceRewind() throws Exception {
        String percussion = OPEN.replace("<sign>G</sign>", "<sign>percussion</sign>");
        String note = "<note><unpitched><display-step>C</display-step><display-octave>5</display-octave></unpitched>"
                + "<duration>1</duration><type>quarter</type></note>";
        var bar = parse(percussion + lines(5) + note.repeat(4) + "<backup><duration>2</duration></backup>"
                + lines(1) + "</measure>").staves().get(0).get(0);
        check(bar.events().get(0).step().equals(bar.events().get(1).step())
                && bar.events().get(2).step() == bar.events().get(0).step() + 4
                && bar.events().get(3).step().equals(bar.events().get(2).step()),
                "unpitched display positions resolve staff profiles in time order after a voice rewind");
    }
    private static void tablature() throws Exception {
        String attributes = "<measure><attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type>"
                + "</time><clef><sign>TAB</sign><line>5</line></clef><staff-details><staff-lines>6</staff-lines>"
                + "</staff-details></attributes>";
        String note = "<note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>"
                + "<notations><technical><string>2</string><fret>3</fret></technical></notations></note>";
        Scene scene = Layout.engrave(parse(attributes + note.repeat(2) + lines(4) + note.repeat(2) + "</measure>"), 100);
        var a = scene.anchors();
        check(ruleCount(scene, a.get(0).x()) == 6 && ruleCount(scene, a.get(2).x()) == 4,
                "tablature rule profile changes at the written beat");
        check(Scene.leaves(scene.ink()).filter(TabNumber.class::isInstance).count() == 4, "all written frets survive timed string count");
    }

    private static long ruleCount(Scene scene, double x) {
        return Scene.leaves(scene.ink()).filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.STAFF && line.x() < x && line.endX() > x).count();
    }
}
