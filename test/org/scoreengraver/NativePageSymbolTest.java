package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

/** Native page captions retain their dedicated musical font and canonical glyphs. */
final class NativePageSymbolTest {
    private static Score score(double musicPoints, double staffSpace, boolean dependent) throws Exception {
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>"
                + "<spatium>" + staffSpace + "</spatium><pageWidth>8.5</pageWidth><pageHeight>11</pageHeight>"
                + "<pagePrintableWidth>7.5</pagePrintableWidth><pageOddLeftMargin>.5</pageOddLeftMargin>"
                + "<pageOddTopMargin>.5</pageOddTopMargin><pageOddBottomMargin>.5</pageOddBottomMargin>"
                + "<showHeader>1</showHeader><headerFirstPage>1</headerFirstPage><headerOddEven>0</headerOddEven>"
                + "<headerFontSize>9</headerFontSize><headerMusicalSymbolSize>" + musicPoints + "</headerMusicalSymbolSize>"
                + "<headerFontSpatiumDependent>" + (dependent ? 1 : 0) + "</headerFontSpatiumDependent>"
                + "<oddHeaderL>Header &lt;sym&gt;gClef&lt;/sym&gt; $P</oddHeaderL>"
                + "<showFooter>1</showFooter><footerFirstPage>1</footerFirstPage><footerOddEven>0</footerOddEven>"
                + "<oddFooterL>&lt;sym&gt;accidentalSharp&lt;/sym&gt;</oddFooterL><footerMusicalSymbolSize>12</footerMusicalSymbolSize>"
                + "<titleFontSize>22</titleFontSize><titleMusicalSymbolSize>36</titleMusicalSymbolSize>"
                + "<enableVerticalSpread>0</enableVerticalSpread></Style><Part><Staff id='1'><StaffType group='pitched'/></Staff></Part>"
                + "<Staff id='1'><VBox><height>10</height><Text><style>title</style><musicSymbolSize>40</musicSymbolSize><text>Title <sym>gClef</sym> Text</text></Text></VBox>"
                + "<Measure><voice><Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note>"
                + "</Chord></voice></Measure></Staff></Score></museScore>";
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
    }

    static void run() throws Exception {
        var a = page(score(9, 1.75, false));
        var b = page(score(18, 1.75, false));
        var header = caption(a, Credits.Role.PAGE);
        int clef = SmuflGlyphs.find("gClef").code();
        int at = header.text().indexOf(clef);
        check(at >= 0 && header.text().endsWith("1") && header.content().hasCreditMusic(), "header retains native symbol through page macro expansion");
        var normal = header.content().inlineAt(at);
        var enlarged = caption(b, Credits.Role.PAGE).content().inlineAt(at);
        near(normal.fontSize(), 1.45142857, "independent native running musical font size");
        near(enlarged.fontSize(), 2 * normal.fontSize(), "enlarging only native musical size scales glyph");
        near(normal.rise(), 1.984, "native treble symbol baseline matches page-text geometry");
        var footer = caption(a, Credits.Role.FOOTER);
        check(footer.content().inlineAt(0) != null && !footer.content().runs().isEmpty(), "symbol-only footer retains native physical glyph size");
        var title = caption(a, Credits.Role.TITLE);
        check(title.content().hasCreditMusic(), "title role uses native music context");
        near(title.content().inlineAt(title.text().indexOf(clef)).fontSize(), 40 * 25.4 / (72 * 1.75) * .8,
                "native title local musical symbol size overrides the role style");
        for (var c : List.of(header, footer, title)) {
            var bounds = TextMetrics.inkBounds(c.content(), c.size());
            check(c.y() - bounds.rise() >= 0 && c.y() + bounds.drop() <= a.height(), "native page symbol ink stays on page");
        }
        String svg = Svg.render(a, new byte[0]);
        check(svg.contains("font:" + normal.fontSize() + "px music") && svg.contains("baseline-shift"), "native page glyph reaches shared musical SVG painter");
        var small = caption(page(score(9, 1.25, false)), Credits.Role.PAGE).content().inlineAt(at);
        var large = caption(page(score(9, 2.5, false)), Credits.Role.PAGE).content().inlineAt(at);
        near(small.fontSize(), 2 * large.fontSize(), "fixed native page musical font stays physical");
        var depSmall = caption(page(score(9, 1.25, true)), Credits.Role.PAGE).content().inlineAt(at);
        var depLarge = caption(page(score(9, 2.5, true)), Credits.Role.PAGE).content().inlineAt(at);
        near(depSmall.fontSize(), depLarge.fontSize(), "staff-dependent native page musical font stays relative");
    }

    private static Scene page(Score score) { return Layout.pages(score, score.paper()).get(0).scene(); }
    private static Caption caption(Scene scene, Credits.Role role) {
        return scene.ink().stream().filter(ink -> ink instanceof Caption c && c.role() == role).map(Caption.class::cast).findFirst().orElseThrow();
    }
    private static void near(double a, double b, String message) { check(Math.abs(a - b) < .02, message + " " + a + " vs " + b); }
    public static void main(String[] args) throws Exception { run(); }
}
