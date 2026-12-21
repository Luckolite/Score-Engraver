package org.scoreengraver;

import java.util.Comparator;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class TimedCurveSizeTest {
    private static final String OPEN = "<measure><attributes><divisions>2</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>";
    private static final String REDUCE = "<attributes><staff-details><staff-size>60</staff-size></staff-details></attributes>";
    private static final String NOTE = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>eighth</type>";
    private static String notation(String value) { return NOTE + "<notations>" + value + "</notations></note>"; }

    static void run() throws Exception {
        String pair = notation("<slur type='start' number='1'/><tied type='start'/>")
                + notation("<slur type='stop' number='1'/><tied type='stop'/>");
        Score score = parse(OPEN + pair + REDUCE + pair + "</measure>");
        var scene = Layout.engrave(score, 100);
        for (var kind : List.of(Score.CurveKind.SLUR, Score.CurveKind.TIE)) {
            var curves = Scene.leaves(scene.ink()).filter(Curve.class::isInstance).map(Curve.class::cast)
                    .filter(c -> c.kind() == kind).sorted(Comparator.comparingDouble(Curve::x)).toList();
            check(curves.size() == 2, "both curve fragments remain printed");
            check(Math.abs(curves.get(1).strokeWidth() - curves.get(0).strokeWidth() * .6) < 1e-9,
                    "local curve ink follows source staff magnification");
        }
        String slide = notation("<glissando type='start' number='1'/>")
                + notation("<glissando type='stop' number='1'/>").replace("<step>G</step>", "<step>C</step>");
        Scene slideScene = Layout.engrave(parse(OPEN + slide + REDUCE + slide + "</measure>"), 100);
        List<Slide> slides = Scene.leaves(slideScene.ink()).filter(Slide.class::isInstance).map(Slide.class::cast).toList();
        check(slides.size() == 2, "both glissandi remain printed");
        check(slideScene.ink().stream().anyMatch(item -> item instanceof Scaled scaled && Math.abs(scaled.factor() - .6) < 1e-9
                && scaled.parts().stream().anyMatch(Slide.class::isInstance)), "glissando stroke and wave scale with the local staff");
        String ensemble = "<measure><attributes><divisions>1</divisions><staves>2</staves><time><beats>4</beats><beat-type>4</beat-type></time>"
                + "<clef number='1'><sign>G</sign><line>2</line></clef><clef number='2'><sign>F</sign><line>4</line></clef></attributes>";
        String upper = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><voice>1</voice><type>quarter</type><staff>1</staff>";
        String lower = upper.replace("<octave>4</octave>", "<octave>3</octave>").replace("<staff>1</staff>", "<staff>2</staff>");
        Score crosses = parse(ensemble + upper + "</note>" + REDUCE.replace("<staff-details>", "<staff-details number='1'>")
                + upper + "<notations><slur type='start' number='1'/></notations></note>" + lower + "</note>"
                + lower + "<notations><slur type='stop' number='1'/></notations></note></measure>");
        Scene crossScene = Layout.engrave(crosses, 100);
        var cross = Scene.leaves(crossScene.ink()).filter(Curve.class::isInstance).map(Curve.class::cast)
                .filter(c -> c.kind() == Score.CurveKind.SLUR).toList();
        check(cross.size() == 1 && Math.abs(cross.get(0).strokeWidth() - SlurStyle.DEFAULT.tip() * .6) < 1e-9,
                "cross-staff slur retains the source attack magnification");
    }

    public static void main(String[] args) throws Exception { run(); }
}
