package org.scoreengraver;

import java.awt.Font;
import java.awt.geom.Area;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.check;

/** Native title text enclosures reuse optical page-frame geometry and avoid page clipping. */
final class NativeTitleEnclosureTest {
    static void run() throws Exception {
        var noFrame = score(1.75, 0, false, null);
        check(page(noFrame).ink().stream().noneMatch(PageFrame.class::isInstance), "plain title does not acquire a border");
        var rectangle = score(1.75, 1, false, null);
        var rectPage = page(rectangle);
        var box = frame(rectPage);
        check(box.enclosure().shape() == Enclosure.Shape.RECTANGLE, "native title rectangle style");
        var title = caption(rectPage);
        var metrics = NativeFrameMetrics.measure(title.content(), title.size());
        near(box.width(), metrics.width() + 1, "native title border includes optical label width and padding");
        near(box.height(), metrics.rise() + metrics.drop() + 1, "native title border includes optical label height and padding");
        near(box.y(), rectangle.paper().top() - .5, "rectangular title preserves native top anchor");
        near(rectPage.anchors().get(0).top(), page(noFrame).anchors().get(0).top(), "small title border fits authored frame height");
        var circle = score(1.75, 2, false, null);
        var circlePage = page(circle);
        var round = frame(circlePage);
        check(round.enclosure().shape() == Enclosure.Shape.CIRCLE && round.width() == round.height(), "native title circle fits largest optical dimension");
        check(round.top() >= -1e-8 && round.bottom() < circlePage.anchors().get(0).top(), "large circle remains inside physical page and clears staff");
        check(circlePage.anchors().get(0).top() > rectPage.anchors().get(0).top() + 10, "large circular enclosure contributes to auto frame height");
        var painter = new OutlineDrawing(new Font("Serif", Font.PLAIN, 1000));
        for (Scene scene : java.util.List.of(rectPage, circlePage)) {
            var border = new Area(painter.outline(frame(scene)));
            border.intersect(new Area(painter.outline(caption(scene))));
            check(border.isEmpty(), "native title border clears painted text");
        }
        near(frame(page(score(1.25, 1, false, null))).enclosure().stroke(),
                2 * frame(page(score(2.5, 1, false, null))).enclosure().stroke(), "fixed title frame stroke stays physical");
        near(frame(page(score(1.25, 1, true, null))).enclosure().stroke(),
                frame(page(score(2.5, 1, true, null))).enclosure().stroke(), "dependent title frame stroke stays relative");
        check(frame(page(score(1.75, 2, false, 1))).enclosure().shape() == Enclosure.Shape.RECTANGLE, "local title enclosure overrides role default");
        check(Regression.verifyPages(circle) == 1 && Regression.verifyPages(rectangle) == 1, "native title frames satisfy page bounds");
    }

    private static Score score(double space, int shape, boolean dependent, Integer local) throws Exception {
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style><spatium>" + space + "</spatium>"
                + "<pageWidth>8.5</pageWidth><pageHeight>11</pageHeight><pagePrintableWidth>7.5</pagePrintableWidth>"
                + "<pageOddLeftMargin>.5</pageOddLeftMargin><pageOddTopMargin>.5</pageOddTopMargin><pageOddBottomMargin>.5</pageOddBottomMargin>"
                + "<titleFontSize>22</titleFontSize><titleFontSpatiumDependent>" + (dependent ? 1 : 0) + "</titleFontSpatiumDependent>"
                + "<titleFrameType>" + shape + "</titleFrameType><titleFramePadding>.4</titleFramePadding><titleFrameWidth>.2</titleFrameWidth>"
                + "<enableVerticalSpread>0</enableVerticalSpread></Style><Part><Staff id='1'><StaffType group='pitched'/></Staff></Part>"
                + "<Staff id='1'><VBox><height>10</height><Text><style>title</style>"
                + (local != null ? "<frameType>" + local + "</frameType>" : "") + "<text>Title sample</text></Text></VBox>"
                + "<Measure><voice><Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>"
                + "</voice></Measure></Staff></Score></museScore>";
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
    }
    private static Scene page(Score score) { return Layout.pages(score, score.paper()).get(0).scene(); }
    private static PageFrame frame(Scene page) {
        return page.ink().stream().filter(PageFrame.class::isInstance).map(PageFrame.class::cast)
                .filter(f -> f.role() == Credits.Role.TITLE).findFirst().orElseThrow();
    }
    private static Caption caption(Scene page) {
        return page.ink().stream().filter(Caption.class::isInstance).map(Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.TITLE).findFirst().orElseThrow();
    }
    private static void near(double a, double b, String message) { check(Math.abs(a - b) < 1e-7, message + " " + a + " vs " + b); }
    public static void main(String[] args) throws Exception { run(); }
}
