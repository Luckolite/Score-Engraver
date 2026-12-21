package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.check;

/** A native italic text contour clears ink in the neighboring staff without broad nominal padding. */
final class NativeItalicContourTest {
    static void run() throws Exception {
        var direction = cue("ccccssss");
        var words = direction.content();
        double optical = NativeFrameMetrics.italicWidth(words);
        check(Math.abs(optical - 6.878) < .12, "native italic repeated-character optical width");
        check(NativeFrameMetrics.italicWidth(cue("«other»").content()) == null, "unmeasured characters retain conservative fallback");
        var marks = new Expressions();
        var ink = new ArrayList<Ink>();
        marks.add(direction, 10);
        var extent = marks.finish(ink, 0, 5, 90, 20, 4, 100, 90, 1, false, 5, 90, true);
        var label = ink.stream().filter(Label.class::isInstance).map(Label.class::cast).findFirst().orElseThrow();
        double nearEdge = label.x() + 8.1;
        check(extent.skyline().upper(label.x() + 2, label.x() + 3) < 19,
                "precise contour retains the staff text itself");
        check(extent.skyline().upper(nearEdge, nearEdge + .03) > 19.8,
                "precise contour does not reserve an unused neighboring interval");
        var plain = new StyledText("ccccssss", List.of(new StyledText.Run("ccccssss", new Score.TextStyle(false, false, 2))));
        check(NativeFrameMetrics.italicWidth(plain) == null, "ordinary upright font keeps its existing outline");
    }

    private static Score.Direction cue(String text) throws Exception {
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>"
                + "<staffTextFontFace>Edwin</staffTextFontFace><staffTextFontSize>10</staffTextFontSize><staffTextFontStyle>2</staffTextFontStyle>"
                + "</Style><Staff id='1'><Measure><voice><StaffText><text>" + text + "</text></StaffText>"
                + "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>"
                + "</voice></Measure></Staff></Score></museScore>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        return score.staves().get(0).get(0).directions().get(0);
    }
    public static void main(String[] args) throws Exception { run(); }
}
