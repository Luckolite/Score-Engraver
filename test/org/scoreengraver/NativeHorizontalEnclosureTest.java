package org.scoreengraver;

import java.awt.Font;
import java.awt.geom.Area;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.check;

/** Native horizontal text frames use shared optical enclosure geometry and authored font scope. */
final class NativeHorizontalEnclosureTest {
    private static final String NOTE = "<Measure><voice><Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord></voice></Measure>";

    static void run() throws Exception {
        var rect = score(1.75, false, 20, 1, null, false);
        var circle = score(1.75, false, 20, 2, null, false);
        var plain = page(score(1.75, false, 20, 1, 0, false));
        check(plain.ink().stream().noneMatch(PageFrame.class::isInstance), "local frame disable overrides native default");
        for (var score : java.util.List.of(rect, circle, score(1.75, false, 1, 2, null, false),
                score(1.75, false, 20, 2, null, true))) {
            var scene = page(score);
            var frame = frame(scene);
            var label = caption(scene);
            var optical = NativeFrameMetrics.measure(label.content(), label.size());
            check(frame.width() + 1e-8 >= optical.width(), "native HBox enclosure fits label width");
            check(frame.height() + 1e-8 >= optical.rise() + optical.drop(), "native HBox enclosure fits label height");
            if (frame.enclosure().shape() == Enclosure.Shape.CIRCLE) near(frame.width(), frame.height(), "native circle diameter");
            var painter = new OutlineDrawing(new Font("Serif", Font.PLAIN, 1000));
            var border = new Area(painter.outline(frame));
            var text = new Area(painter.outline(label));
            text.intersect(border);
            check(text.isEmpty(), "native HBox frame clears actual painted text");
            for (var ink : Scene.leaves(scene.ink()).toList()) {
                if (ink instanceof Caption || ink instanceof PageFrame) continue;
                var overlap = new Area(painter.outline(ink));
                overlap.intersect(border);
                check(overlap.isEmpty(), "native HBox border clears actual notation");
            }
            Regression.verifyPages(score);
        }
        near(frame(page(rect)).width(), NativeFrameMetrics.measure(caption(page(rect)).content(), caption(page(rect)).size()).width() + 1,
                "native HBox padding and stroke match page and title frames");
        near(frame(page(score(1.25, false, 20, 1, null, false))).enclosure().stroke(),
                2 * frame(page(score(2.5, false, 20, 1, null, false))).enclosure().stroke(), "fixed native HBox stroke stays physical");
        near(frame(page(score(1.25, true, 20, 1, null, false))).enclosure().stroke(),
                frame(page(score(2.5, true, 20, 1, null, false))).enclosure().stroke(), "dependent native HBox stroke stays relative");
        check(frame(page(score(1.75, false, 20, 1, 2, false))).enclosure().shape() == Enclosure.Shape.CIRCLE, "local HBox enclosure overrides style");
    }

    private static Score score(double space, boolean dependent, double width, int shape, Integer local, boolean nested) throws Exception {
        String box = "<HBox><width>" + width + "</width><createSystemHeader>0</createSystemHeader><Text><style>frame</style>"
                + (local == null ? "" : "<frameType>" + local + "</frameType>") + "<text>Frame text</text></Text></HBox>";
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style><spatium>" + space + "</spatium>"
                + "<frameFontSize>10</frameFontSize><frameFontSpatiumDependent>" + (dependent ? 1 : 0) + "</frameFontSpatiumDependent>"
                + "<frameFrameType>" + shape + "</frameFrameType><frameFramePadding>.4</frameFramePadding><frameFrameWidth>.2</frameFrameWidth>"
                + "<enableVerticalSpread>0</enableVerticalSpread></Style><Part><Staff id='1'><StaffType group='pitched'/></Staff></Part><Staff id='1'>"
                + (nested ? "<VBox><height>1</height>" + box + "</VBox>" + NOTE : NOTE + box + NOTE) + "</Staff></Score></museScore>";
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
    }
    private static Scene page(Score score) { return Layout.pages(score, score.paper()).get(0).scene(); }
    private static PageFrame frame(Scene page) {
        return page.ink().stream().filter(PageFrame.class::isInstance).map(PageFrame.class::cast).findFirst().orElseThrow();
    }
    private static Caption caption(Scene page) {
        return page.ink().stream().filter(Caption.class::isInstance).map(Caption.class::cast)
                .filter(c -> c.text().equals("Frame text")).findFirst().orElseThrow();
    }
    private static void near(double a, double b, String message) { check(Math.abs(a - b) < 1e-7, message + " " + a + " vs " + b); }
    public static void main(String[] args) throws Exception { run(); }
}
