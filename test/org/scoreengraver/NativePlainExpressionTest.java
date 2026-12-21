package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.check;

/** Native plain expression position, style, and note-anchor fidelity. */
final class NativePlainExpressionTest {
    static void run() throws Exception {
        var defaultScore = score("", "");
        var defaultPage = page(defaultScore);
        var label = expression(defaultPage);
        var anchor = defaultPage.anchors().get(0);
        check(defaultScore.staves().get(0).get(0).directions().get(0).below(), "native expression defaults below");
        near(label.y() - anchor.top(), 6.5, "default native expression baseline below staff bottom");
        var bar = defaultScore.staves().get(0).get(0);
        near(label.x(), NativeSymbol.noteLeft(bar, bar.events().get(0), anchor), "native expression uses printed note-left anchor");

        var lower = page(score("<direction>down</direction><offset x='2' y='5'/>", ""));
        near(expression(lower).x() - label.x(), 2, "positive native expression offset may use ragged line room");
        near(expression(lower).y() - lower.anchors().get(0).top(), 9, "automatic source expression offset");
        var manual = page(score("<direction>down</direction><offset x='2' y='1'/><autoplace>0</autoplace>", ""));
        near(expression(manual).x() - label.x(), 2, "manual source expression offset");
        near(expression(manual).y() - manual.anchors().get(0).top(), 5, "manual baseline retains staff-bottom origin");
        var upper = page(score("<direction>up</direction>", ""));
        near(expression(upper).y() - upper.anchors().get(0).top(), -1.5, "above expression uses native upper baseline");
        var upperManual = page(score("<direction>up</direction><offset x='2' y='-1'/><autoplace>0</autoplace>", ""));
        near(expression(upperManual).y() - upperManual.anchors().get(0).top(), -1, "manual above offset remains relative to upper rule");
        var authoredStyle = page(score("", "<expressionPosBelow x='3' y='6'/>"));
        near(expression(authoredStyle).x() - label.x(), 3, "global native expression x position");
        near(expression(authoredStyle).y() - authoredStyle.anchors().get(0).top(), 10, "global native expression y position");
        var clear = score("", "<expressionMinDistance>4</expressionMinDistance>");
        var clearPage = page(clear);
        check(expression(clearPage).y() - clearPage.anchors().get(0).top() > 9.5,
                "native expression honors global minimum distance");
        check(Regression.verifyPages(defaultScore) == 1 && Regression.verifyPages(clear) == 1, "native expression page invariants");
        var paired = page(score("", "", true));
        var pairedOffset = page(score("<direction>down</direction><offset x='4' y='5'/>", "", true));
        var pairedManual = page(score("<direction>down</direction><offset x='2' y='1'/><autoplace>0</autoplace>", "", true));
        check(expression(paired).x() - label.x() > 2, "same-beat native expression snaps next to the dynamic");
        near(expression(pairedOffset).x(), expression(paired).x(), "automatic local x preserves native dynamic snapping");
        near(expression(pairedManual).x() - label.x(), 2, "manual x bypasses dynamic snapping");
        var auto = page(score("<direction>auto</direction>", ""));
        near(expression(auto).y() - auto.anchors().get(0).top(), 6.5, "automatic direction defaults below");
    }

    private static Score score(String props, String style) throws Exception { return score(props, style, false); }

    private static Score score(String props, String style, boolean dynamic) throws Exception {
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>"
                + "<spatium>1.75</spatium><pageWidth>8.5</pageWidth><pageHeight>11</pageHeight><pagePrintableWidth>7</pagePrintableWidth>"
                + "<expressionFontFace>Edwin</expressionFontFace><expressionFontSize>10</expressionFontSize><expressionFontStyle>2</expressionFontStyle>"
                + "<enableVerticalSpread>0</enableVerticalSpread>" + style + "</Style><Part><Staff id='1'><StaffType group='pitched'/></Staff></Part>"
                + "<Staff id='1'><Measure><voice>" + (dynamic ? "<Dynamic><subtype>mp</subtype><direction>down</direction></Dynamic>" : "")
                + "<Expression>" + props + "<text>espressivo</text></Expression>"
                + "<Chord><durationType>whole</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord></voice></Measure></Staff></Score></museScore>";
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
    }
    private static Scene page(Score score) { return Layout.pages(score, score.paper()).get(0).scene(); }
    private static Label expression(Scene page) { return page.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
            .filter(l -> l.mark() == Score.Mark.EXPRESSION).findFirst().orElseThrow(); }
    private static void near(double a, double b, String message) { check(Math.abs(a - b) < 1e-6, message + " " + a + " vs " + b); }
    public static void main(String[] args) throws Exception { run(); }
}
