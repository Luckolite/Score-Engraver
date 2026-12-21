package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.check;

/** A native annotation on a short final staff keeps its authored line when paper space is free. */
final class NativeStaffTextOverhangTest {
    static void run() throws Exception {
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>"
                + "<staffTextFontFace>Edwin</staffTextFontFace><staffTextFontSize>12</staffTextFontSize><staffTextFontStyle>1</staffTextFontStyle>"
                + "</Style><Staff id='1'><Measure><voice><StaffText><text>3:15   Brightly</text></StaffText>"
                + "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord></voice></Measure></Staff></Score></museScore>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var label = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.WORDS).findFirst().orElseThrow();
        double staffRight = Scene.leaves(scene.ink()).filter(Line.class::isInstance).map(Line.class::cast)
                .filter(l -> l.role() == LineRole.STAFF).mapToDouble(Line::endX).max().orElseThrow();
        check(label.rows().isEmpty(), "native staff text retains the original single line");
        check(label.x() + label.content().width(label.style().size()) > staffRight + 4, "native text can use printable room beside a short staff");
        check(label.x() + label.content().width(label.style().size()) < scene.width() - score.paper().right(), "native text stays within printable paper");
    }
    public static void main(String[] args) throws Exception { run(); }
}
