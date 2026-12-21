package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.TestScores.*;

final class TimedCrossStaffTest {
    private static final String ATTRIBUTES = "<attributes><divisions>3</divisions><time><beats>4</beats>"
            + "<beat-type>4</beat-type></time><staves>2</staves><clef number='1'><sign>G</sign>"
            + "<line>2</line></clef><clef number='2'><sign>F</sign><line>4</line></clef></attributes>";
    private static final String HIDE = "<attributes><staff-details number='2' print-object='no'/></attributes>";
    private static String note(int staff, String extra) {
        return "<note><pitch><step>G</step><octave>" + (staff == 1 ? 4 : 3)
                + "</octave></pitch><duration>1</duration><voice>1</voice><type>eighth</type><staff>"
                + staff + "</staff>" + extra + "</note>";
    }

    private static StaffSections sections(Score score) {
        var visible = score.visibility().select(score, 0, 1, List.of(), List.of(), List.of());
        return new StaffSections(score, 0, 1, visible, new BitSet());
    }

    static void run() throws Exception {
        beamsAndSlurs();
        crossBeamGap();
        tuplets();
        arpeggio();
    }

    private static void beamsAndSlurs() throws Exception {
        String source = note(1, "<beam>begin</beam><notations><slur type='start'/></notations>");
        String target = note(2, "<beam>end</beam><notations><slur type='stop'/></notations>");
        var score = parse("<measure>" + ATTRIBUTES + source + HIDE + target + "</measure>");
        var control = parse("<measure>" + ATTRIBUTES + source + target + "</measure>");
        var hiddenTip = score.staves().get(1).get(0).events().get(0);
        check(hiddenTip.visible() && hiddenTip.style().bridge() != null, "hidden note retains cross-beam source identity");
        var scene = Layout.engrave(score, 100);
        var visibleScene = Layout.engrave(control, 100);
        check(scene.anchors().size() == 2 && visibleScene.anchors().size() == 2, "both cross-staff attacks retain anchors");
        check(visibleScene.ink().stream().anyMatch(Scene.Beam.class::isInstance)
                && scene.ink().stream().noneMatch(Scene.Beam.class::isInstance), "hidden attack cannot participate in a cross-beam");
        var slurs = new CrossSlurs(score);
        var required = new BitSet();
        slurs.show(required, 0, 1);
        check(required.get(0) && !required.get(1), "hidden cross-slur endpoint does not force printed staff");
        var ink = new ArrayList<Scene.Ink>();
        slurs.draw(score, 0, 1, 5, 90, new double[]{0,12}, scene.anchors(), ink, sections(score));
        check(ink.isEmpty(), "actual hidden cross-slur endpoint is not mistaken for a continuation boundary");
    }

    private static void crossBeamGap() throws Exception {
        String attributes = ATTRIBUTES.replace("<divisions>3", "<divisions>2");
        for (String space : List.of("yes", "no")) for (boolean both : List.of(true, false)) {
            String scope = both ? "" : " number='1'";
            String hide = "<attributes><staff-details" + scope + " print-object='no' print-spacing='" + space
                    + "'/></attributes>";
            String show = "<attributes><staff-details" + scope + " print-object='yes'/></attributes>";
            String first = note(1, "<beam>begin</beam>") + note(2, "<beam>continue</beam>");
            String middle = (note(1, "<beam>continue</beam>") + note(2, "<beam>continue</beam>")).repeat(2);
            String last = note(1, "<beam>continue</beam>") + note(2, "<beam>end</beam>");
            var score = parse("<measure>" + attributes + first + hide + middle + show + last + "</measure>");
            var scene = Layout.engrave(score, 100);
            var beams = Scene.leaves(scene.ink()).filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast)
                    .filter(beam -> beam.stroke() == Scene.Stroke.BEAM).toList();
            check(scene.anchors().size() == 8, "hidden cross-beam attacks keep every written anchor");
            check(beams.size() == (both ? 2 : 1), "cross beam splits only when every participating staff is cut away");
            if (both) {
                double hidden = scene.anchors().stream().filter(a -> a.staff() == 0 && a.index() == 2)
                        .findFirst().orElseThrow().x();
                check(beams.stream().noneMatch(beam -> beam.x() < hidden && beam.endX() > hidden),
                        "neither cross-beam fragment traverses a fully hidden interval");
            }
        }
    }

    private static void tuplets() throws Exception {
        String modification = "<time-modification><actual-notes>3</actual-notes><normal-notes>2</normal-notes></time-modification>";
        String start = note(1, modification + "<notations><tuplet type='start' bracket='yes'/></notations>");
        String next = note(2, modification);
        String end = note(2, modification + "<notations><tuplet type='stop'/></notations>");
        Score score = parse("<measure>" + ATTRIBUTES + start + HIDE + next + end + "</measure>");
        var tuplets = new CrossTuplets(score);
        BitSet required = new BitSet();
        tuplets.show(required, 0, 1);
        check(required.cardinality() == 1 && required.get(0), "timed-hidden cross-tuplet members do not force staff");
        var scene = Layout.engrave(score, 100);
        var anchors = scene.anchors();
        check(anchors.size() == 3, "hidden tuplet attacks retained");
        var ink = new ArrayList<Scene.Ink>();
        tuplets.draw(0, 1, 5, 90, new double[]{0,12}, anchors, ink, new CrossSlurs(score), sections(score));
        var mark = ink.stream().filter(Scene.TupletMark.class::isInstance).map(Scene.TupletMark.class::cast).findFirst().orElseThrow();
        double firstHidden = anchors.stream().filter(a -> a.staff() == 1).mapToDouble(Scene.Anchor::x).min().orElseThrow();
        check(mark.right() < firstHidden, "cross-tuplet mark fits printed member rather than hidden endpoints");
    }

    private static void arpeggio() throws Exception {
        String roll = "<notations><arpeggiate number='1'/></notations>";
        String upper = note(1, "") + HIDE + note(1, roll);
        String lower = "<backup><duration>2</duration></backup>" + note(2, "") + note(2, roll);
        var score = parse("<measure>" + ATTRIBUTES + upper + lower + "</measure>");
        var rolls = new Arpeggios();
        rolls.reserve(0, new Time(1,3), 0, .5);
        var anchors = List.of(new Scene.Anchor(0,0,1,20,2,0,20,1),
                new Scene.Anchor(1,0,1,20,15,12,20,-1));
        var ink = new ArrayList<Scene.Ink>();
        rolls.draw(score, anchors, 0, 1, ink, sections(score));
        var mark = ink.stream().filter(Scene.Arpeggio.class::isInstance).map(Scene.Arpeggio.class::cast).findFirst().orElseThrow();
        check(mark.bottom() < 5, "cross-staff arpeggio stops at visible upper chord instead of hidden lower attack");
    }
}
