package org.scoreengraver;

import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

/** Native page text has its own physical geometry, independent of music staff size. */
final class NativeFrameTest {
    static void run() throws Exception {
        nativeLocalFontScope();
        for (double space : new double[]{1.35, 1.75, 2.1}) {
            Score score = source(space, "", "", "");
            check(Math.abs(firstStaff(page(score, score.paper())) - score.paper().top()
                    - (14.9269 + 7) * 1.75 / space) < .04, "native title frame height in physical units");
        }
        var plain = source(1.35, "", "", "");
        var styled = source(1.35, "<titlePosition>left</titlePosition><subTitleOffset x='3' y='6'/>"
                + "<subTitleFontSpatiumDependent>1</subTitleFontSpatiumDependent>",
                "<position>center</position>", "");
        Scene actual = page(styled, styled.paper());
        var title = caption(actual, Credits.Role.TITLE);
        var subtitle = caption(actual, Credits.Role.SUBTITLE);
        var composer = caption(actual, Credits.Role.COMPOSER);
        check(title.align() == Align.LEFT && Math.abs(title.x() - styled.paper().left()) < .01,
                "native authored title alignment");
        check(composer.align() == Align.CENTER, "native per-text position overrides role default");
        check(Math.abs(subtitle.x() - actual.width() / 2 - 3 / 1.35) < .01
                && Math.abs(subtitle.y() - subtitle.size() * .91 - styled.paper().top() - 6 / 1.35) < .01,
                "native frame offset stays in physical millimetres");
        check(Math.abs(subtitle.size() - 11 * 25.4 / (72 * 1.75)) < .01, "staff-dependent title font");
        check(Math.abs(title.size() - 24 * 25.4 / (72 * 1.35)) < .01, "fixed physical title font");

        Scene plainPage = page(plain, plain.paper());
        Paper resized = plain.paper().withStaffHeightMm(4 * 2.1);
        Scene resizedPage = page(plain, resized);
        check(Math.abs((firstStaff(plainPage) - plain.paper().top()) * plain.paper().spaceMm()
                - (firstStaff(resizedPage) - resized.top()) * resized.spaceMm()) < .05,
                "changing staff size preserves physical title frame");
        check(Math.abs(caption(plainPage, Credits.Role.TITLE).size() * plain.paper().spaceMm()
                - caption(resizedPage, Credits.Role.TITLE).size() * resized.spaceMm()) < .01,
                "changing staff size preserves fixed point size");

        var auto = source(1.35, "", "<align>right,top</align><offset x='0' y='12'/>", "");
        check(Math.abs(firstStaff(page(auto, auto.paper())) - auto.paper().top() - 17 * 1.75 / 1.35) < .04,
                "top-aligned composer relinquishes cached frame height");
        var fixed = source(1.35, "", "", "<boxAutoSize>0</boxAutoSize>").systemLayout().framesAt(0).get(0);
        check(!fixed.autoSize() && Math.abs(fixed.height() - 14.9269 * 1.75 / 1.35) < .01,
                "fixed native title frame retains its author height");
    }

    private static void nativeLocalFontScope() throws Exception {
        String source = """
                <museScore version="%s"><Score><Style><Spatium>1.2</Spatium>
                <titleFontSpatiumDependent>%d</titleFontSpatiumDependent><titleFontSize>24</titleFontSize></Style>
                <Part><Staff id="1"><StaffType group="pitched"/></Staff></Part>
                <Staff id="1"><VBox><height>15</height><Text><style>title</style>%s<text>Title sample</text></Text></VBox>
                <Measure><voice><Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (String version : java.util.List.of("3.6", "4.50", "4.70"))
            for (int global : java.util.List.of(0, 1))
                for (int local : java.util.List.of(0, 1)) {
                    for (String field : java.util.List.of("sizeIsSpatiumDependent", "fontSpatiumDependent")) {
                        String flag = "<" + field + ">" + local + "</" + field + ">";
                        var score = nativeScore(source.formatted(version, global, flag));
                        var title = caption(page(score, score.paper()), Credits.Role.TITLE);
                        boolean dependent = (field.equals("sizeIsSpatiumDependent") ? local : global) == 1;
                        double expected = 24 * 25.4 / (72 * (dependent ? 1.75 : score.paper().spaceMm()));
                        check(Math.abs(title.size() - expected) < .01,
                                "native frame local font dependence honors source field and vintage: " + version + " " + field);
                    }
                }
    }

    private static Scene page(Score score, Paper paper) { return Layout.pages(score, paper).get(0).scene(); }

    private static Caption caption(Scene scene, Credits.Role role) {
        return Scene.leaves(scene.ink()).filter(op -> op instanceof Caption label && label.role() == role)
                .map(Caption.class::cast).findFirst().orElseThrow();
    }

    private static double firstStaff(Scene scene) {
        return Scene.leaves(scene.ink()).filter(op -> op instanceof Line line && line.role() == LineRole.STAFF)
                .mapToDouble(op -> ((Line) op).y()).min().orElseThrow();
    }

    private static Score source(double space, String style, String composer, String frame) throws Exception {
        return nativeScore("""
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score>
                <Style><spatium>%s</spatium><pageWidth>8.5</pageWidth><pageHeight>11</pageHeight>
                <pagePrintableWidth>7.5</pagePrintableWidth><pageOddLeftMargin>0.5</pageOddLeftMargin>
                <pageOddTopMargin>0.5</pageOddTopMargin><pageOddBottomMargin>0.5</pageOddBottomMargin>
                <pageTwosided>0</pageTwosided>%s</Style>
                <Staff id="1"><VBox><height>14.9269</height>%s
                <Text><style>title</style><text><font size="24"/>Title sample</text></Text>
                <Text><style>subtitle</style><text><font size="11"/>Subtitle sample</text></Text>
                <Text><style>composer</style>%s<text><font size="12"/>Composer sample</text></Text></VBox>
                <Measure><voice><Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """.formatted(space, style, frame, composer));
    }
}
