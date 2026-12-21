package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.TestScores.*;

final class TimedStaffFlagTest {
    static void run() throws Exception {
        String start = "<measure><attributes><divisions>16</divisions><time><beats>4</beats>"
                + "<beat-type>4</beat-type></time></attributes>";
        String show = "<attributes><staff-details print-object='yes'/></attributes>";
        for (String space : List.of("yes", "no")) for (String type : List.of("eighth", "16th", "32nd")) {
            for (String step : List.of("C", "D", "E", "F", "G")) {
                int duration = type.equals("eighth") ? 12 : type.equals("16th") ? 6 : 3;
                int hiddenDuration = type.equals("eighth") ? 4 : type.equals("16th") ? 2 : 1;
                String hide = "<attributes><staff-details print-object='no' print-spacing='" + space + "'/></attributes>";
                String prefix = "<note><pitch><step>" + step + "</step><octave>4</octave></pitch><stem>up</stem>";
                String dotted = prefix + "<duration>" + duration + "</duration><type>" + type + "</type><dot/>";
                String hidden = prefix + "<duration>" + hiddenDuration + "</duration><type>"
                        + (type.equals("eighth") ? "16th" : type.equals("16th") ? "32nd" : "64th") + "</type>";
                String forward = "<forward><duration>" + hiddenDuration + "</duration></forward>";
                String last = prefix + "<duration>16</duration><type>quarter</type></note>";
                verify(start + dotted + "<beam>begin</beam></note>" + hide + hidden + "<beam>end</beam></note>" + show + last,
                        start + dotted + "</note>" + hide + forward + show + last);
                verify(start + hide + hidden + "<beam>begin</beam></note>" + show + dotted + "<beam>end</beam></note>" + last,
                        start + hide + forward + show + dotted + "</note>" + last);
            }
        }
    }

    private static void verify(String split, String control) throws Exception {
        Score cut = parse(split + "</measure>"), isolated = parse(control + "</measure>");
        Scene cutScene = Layout.engrave(cut, 82), isolatedScene = Layout.engrave(isolated, 82);
        check(cutScene.anchors().size() == 3 && isolatedScene.anchors().size() == 2,
                "a hidden beam member retains its source anchor");
        double splitOffset = dotClearance(cut, cutScene), isolatedOffset = dotClearance(isolated, isolatedScene);
        check(Math.abs(splitOffset - isolatedOffset) < 1e-7,
                "a newly isolated timed flag receives the same augmentation-dot clearance as an authored singleton");
    }

    private static double dotClearance(Score score, Scene scene) {
        var head = scene.anchors().stream().filter(anchor -> score.staves().get(anchor.staff())
                .get(anchor.bar()).events().get(anchor.index()).printedDots() > 0).findFirst().orElseThrow();
        var dot = Scene.leaves(scene.ink()).filter(item -> item instanceof Scene.Glyph glyph && glyph.code() == 0xe1e7)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        var flag = Scene.leaves(scene.ink()).filter(item -> item instanceof Scene.Glyph glyph && glyph.flag())
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(dot.x() > VoiceClearance.flagRight(flag) + .2, "flag clears the visible augmentation dot");
        return dot.x() - head.headX();
    }
}
