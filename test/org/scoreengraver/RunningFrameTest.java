package org.scoreengraver;

import java.awt.Font;
import java.awt.geom.Area;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

/** Running native page fields retain their authored borders, text positions and clearance. */
final class RunningFrameTest {
    private static final String STYLE = "<spatium>1.75</spatium><pageWidth>8.5</pageWidth><pageHeight>11</pageHeight>"
            + "<pagePrintableWidth>7.5</pagePrintableWidth><pageOddLeftMargin>.5</pageOddLeftMargin>"
            + "<pageOddTopMargin>.5</pageOddTopMargin><pageOddBottomMargin>.5</pageOddBottomMargin>"
            + "<pageTwosided>0</pageTwosided><staffUpperBorder>7</staffUpperBorder><staffLowerBorder>7</staffLowerBorder>"
            + "<staffHeaderFooterPadding>1</staffHeaderFooterPadding><showHeader>1</showHeader><headerFirstPage>1</headerFirstPage>"
            + "<headerOddEven>0</headerOddEven><headerFontFace>Edwin</headerFontFace><headerFontSize>9</headerFontSize>"
            + "<showFooter>1</showFooter><footerFirstPage>1</footerFirstPage><footerOddEven>0</footerOddEven>"
            + "<footerFontFace>Edwin</footerFontFace><footerFontSize>9</footerFontSize><oddFooterL>Footer</oddFooterL>"
            + "<showPageNumber>1</showPageNumber><showPageNumberOne>0</showPageNumberOne><enableVerticalSpread>0</enableVerticalSpread>";

    static void run() throws Exception {
        var unframed = score("Header", "", 60);
        var framed = score("Header", "<headerFrameType>1</headerFrameType><headerFramePadding>.4</headerFramePadding>"
                + "<headerFrameWidth>.2</headerFrameWidth><footerFrameType>2</footerFrameType><footerFramePadding>.4</footerFramePadding>"
                + "<footerFrameWidth>.2</footerFrameWidth>", 60);
        var before = page(unframed);
        var after = page(framed);
        var header = frame(after, Credits.Role.PAGE);
        var footer = frame(after, Credits.Role.FOOTER);
        check(header.enclosure().shape() == Enclosure.Shape.RECTANGLE && footer.enclosure().shape() == Enclosure.Shape.CIRCLE,
                "running header and footer have independent source shapes");
        check(Math.abs(header.width() - 7.108) < .2 && Math.abs(header.height() - 2.379) < .05,
                "native rectangular header fits measured text ink and padding");
        check(Math.abs(footer.width() - 6.285) < .25 && footer.width() == footer.height(),
                "native circular footer uses optical text width");
        for (var role : List.of(Credits.Role.PAGE, Credits.Role.FOOTER)) {
            var a = captions(before, role).get(0);
            var b = captions(after, role).get(0);
            near(a.x(), b.x(), "framing a native field preserves text anchor");
            near(a.y(), b.y(), "framing a native field preserves text baseline");
        }
        var macro = score("$p", "<pageNumberFrameType>1</pageNumberFrameType><pageNumberFrameWidth>.2</pageNumberFrameWidth>", 60);
        check(page(macro).ink().stream().noneMatch(PageFrame.class::isInstance), "page number macros use the band frame, not page number frame style");
        check(captions(page(macro), Credits.Role.PAGE).get(0).text().equals("2"), "page macro still expands correctly");
        var multi = score("Header\nSecond", "<headerFrameType>2</headerFrameType><headerFramePadding>.4</headerFramePadding>"
                + "<headerFrameWidth>.2</headerFrameWidth>", 84);
        var multiPage = page(multi);
        var circle = frame(multiPage, Credits.Role.PAGE);
        check(captions(multiPage, Credits.Role.PAGE).size() == 2 && multiPage.ink().stream().filter(PageFrame.class::isInstance).count() == 1,
                "one frame surrounds the complete multiline native field");
        check(circle.height() == circle.width() && Math.abs(circle.width() - 7.108) < .2, "multiline circle preserves optical dimensions");
        check(multiPage.anchors().get(0).top() > circle.bottom() + 1, "running frame contributes to staff clearance");
        check(Regression.verifyPages(multi) == 2 && Regression.verifyPages(framed) == 2, "framed native page regression verifies all page primitives");
        var outline = new OutlineDrawing(new Font("Serif", Font.PLAIN, 1000));
        check(!new Area(outline.outline(header)).isEmpty(), "native frame paints an actual outline");
        check(Svg.render(after, new byte[0]).contains("class='enclosure'"), "running frame reaches shared SVG painter");
        var moved = (PageFrame) StaffShift.shift(header, 1, 2);
        near(moved.x(), header.x() + 1, "frame translates with its scene");
        near(moved.y(), header.y() + 2, "frame translation preserves borders");
        var scaled = (PageFrame) new StaffCoordinates(0, 0, .6).ink(header);
        near(scaled.width(), header.width() * .6, "frame scales with its scene");
        near(scaled.enclosure().stroke(), header.enclosure().stroke() * .6, "frame border scales with its scene");
        fontScope();
        offsetScope();
        escapedMarkup();
    }

    private static void escapedMarkup() throws Exception {
        var caption = captions(page(score("&lt;b&gt;Header&lt;/b&gt; &lt;i&gt;Italic&lt;/i&gt; &lt;font size=\"14\"/&gt;$P", "", 60)), Credits.Role.PAGE).get(0);
        var runs = caption.content().runs();
        check(caption.text().equals("Header Italic 2"), "escaped running markup is interpreted and page macros expand");
        check(runs.get(0).style().bold() && runs.stream().anyMatch(r -> r.text().equals("Italic") && r.style().italic()),
                "native running markup retains independent font flags");
        var last = runs.get(runs.size() - 1);
        near(last.style().size(), 14 * 25.4 / (72 * 1.75), "escaped native running font tag uses points");
        var comparison = captions(page(score("2 &lt; 3", "", 60)), Credits.Role.PAGE).get(0);
        check(comparison.text().equals("2 < 3"), "literal less-than in running text remains printable");
    }

    private static void offsetScope() throws Exception {
        for (boolean dependent : List.of(false, true)) {
            for (double space : List.of(1.25, 2.5)) {
                String style = "<spatium>" + space + "</spatium><headerFontSpatiumDependent>" + (dependent ? 1 : 0)
                        + "</headerFontSpatiumDependent><footerFontSpatiumDependent>" + (dependent ? 1 : 0) + "</footerFontSpatiumDependent>";
                var base = page(score("Header", style, 60));
                var moved = page(score("Header", style + "<headerOffset x='3' y='2'/><footerOffset x='3' y='-2'/>", 60));
                double factor = dependent ? 1 : 1 / space;
                for (var role : List.of(Credits.Role.PAGE, Credits.Role.FOOTER)) {
                    var before = captions(base, role).get(0);
                    var after = captions(moved, role).get(0);
                    near(after.x() - before.x(), 3 * factor, "native page text x offset follows its font coordinate scope");
                    near(after.y() - before.y(), (role == Credits.Role.PAGE ? 2 : -2) * factor,
                            "native page text y offset follows its font coordinate scope");
                }
            }
        }
    }

    private static void fontScope() throws Exception {
        for (boolean dependent : List.of(false, true)) {
            String style = "<headerFontSpatiumDependent>" + (dependent ? 1 : 0) + "</headerFontSpatiumDependent>"
                    + "<footerFontSpatiumDependent>" + (dependent ? 1 : 0) + "</footerFontSpatiumDependent>"
                    + "<pageNumberFontSpatiumDependent>" + (dependent ? 0 : 1) + "</pageNumberFontSpatiumDependent>"
                    + "<headerFrameType>1</headerFrameType><headerFrameWidth>.2</headerFrameWidth>";
            var small = page(score("Hdr $p", style + "<spatium>1.25</spatium>", 60));
            var large = page(score("Hdr $p", style + "<spatium>2.5</spatium>", 60));
            var a = captions(small, Credits.Role.PAGE).get(0).content().runs();
            var b = captions(large, Credits.Role.PAGE).get(0).content().runs();
            check(a.size() == 2 && b.size() == 2, "page number macro retains independent font styling");
            near(a.get(0).style().size(), b.get(0).style().size() * (dependent ? 1 : 2), "header font follows authored score scope");
            near(a.get(1).style().size(), b.get(1).style().size() * (dependent ? 1 : 2), "page number macro follows running field scope");
            near(frame(small, Credits.Role.PAGE).enclosure().stroke(), frame(large, Credits.Role.PAGE).enclosure().stroke()
                    * (dependent ? 1 : 2), "running frame follows header font scope");
            near(captions(small, Credits.Role.FOOTER).get(0).size(), captions(large, Credits.Role.FOOTER).get(0).size()
                    * (dependent ? 1 : 2), "footer font follows authored scope");
        }
    }

    private static Score score(String header, String extra, int pitch) throws Exception {
        String note = "<voice><Chord><durationType>whole</durationType><Note><pitch>" + pitch + "</pitch><tpc>14</tpc></Note></Chord></voice>";
        String base = extra.contains("<spatium>") ? STYLE.replace("<spatium>1.75</spatium>", "") : STYLE;
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>" + base
                + "<oddHeaderL>" + header + "</oddHeaderL>" + extra + "</Style><Part><Staff id='1'><StaffType group='pitched'><name>stdNormal</name></StaffType></Staff></Part>"
                + "<Staff id='1'><Measure>" + note + "<LayoutBreak><subtype>page</subtype></LayoutBreak></Measure><Measure>"
                + note + "</Measure></Staff></Score></museScore>";
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
    }
    private static Scene page(Score score) { return Layout.pages(score, score.paper()).get(1).scene(); }
    private static List<Caption> captions(Scene page, Credits.Role role) {
        return page.ink().stream().filter(ink -> ink instanceof Caption c && c.role() == role).map(Caption.class::cast).toList();
    }
    private static PageFrame frame(Scene page, Credits.Role role) {
        return page.ink().stream().filter(ink -> ink instanceof PageFrame f && f.role() == role).map(PageFrame.class::cast).findFirst().orElseThrow();
    }
    private static void near(double a, double b, String message) { check(Math.abs(a - b) < 1e-9, message); }
    public static void main(String[] args) throws Exception { run(); }
}
