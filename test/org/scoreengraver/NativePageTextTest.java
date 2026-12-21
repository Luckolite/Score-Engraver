package org.scoreengraver;

import java.awt.Font;
import java.util.List;
import static org.scoreengraver.TestScores.*;

final class NativePageTextTest {
    static void run() throws Exception {
        physicalEdges();
        sourceMacros();
        multilineAndOffsets();
        authoredClearance();
    }

    private static Score score(String header, String footer, String extra) throws Exception {
        String style = "<Style><spatium>1.75</spatium><pageWidth>8.5</pageWidth><pageHeight>11</pageHeight>"
                + "<pagePrintableWidth>7.5</pagePrintableWidth><pageOddLeftMargin>0.5</pageOddLeftMargin>"
                + "<pageOddTopMargin>0.5</pageOddTopMargin><pageOddBottomMargin>0.5</pageOddBottomMargin>"
                + "<showHeader>1</showHeader><headerFirstPage>1</headerFirstPage><headerOddEven>0</headerOddEven>"
                + "<oddHeaderL>" + header + "</oddHeaderL><headerFontFace>Edwin</headerFontFace>"
                + "<showFooter>1</showFooter><footerFirstPage>1</footerFirstPage><footerOddEven>0</footerOddEven>"
                + "<oddFooterL>" + footer + "</oddFooterL>" + extra + "</Style>";
        return nativeScore("<museScore version='4.70'><programVersion>4.7.5</programVersion><Score>"
                + style + "<Staff><Measure><voice><Rest><durationType>measure</durationType></Rest></voice>"
                + "</Measure></Staff></Score></museScore>");
    }

    private static List<Scene.Caption> captions(Score score, Credits.Role role) {
        return Layout.pages(score, score.paper()).get(0).scene().ink().stream()
                .filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(caption -> caption.role() == role).toList();
    }

    private static void physicalEdges() throws Exception {
        Score score = score("Header", "Footer", "<headerFontSize>9</headerFontSize><footerFontSize>15</footerFontSize>");
        var header = captions(score, Credits.Role.PAGE).get(0);
        var footer = captions(score, Credits.Role.FOOTER).get(0);
        var outline = new OutlineDrawing(new Font("Serif", Font.PLAIN, 1000));
        var top = outline.outline(header).getBounds2D();
        var bottom = outline.outline(footer).getBounds2D();
        check(Math.abs(top.getMinY() - score.paper().top()) < .4
                && Math.abs(bottom.getMaxY() - (score.paper().height() - score.paper().bottom())) < .4,
                "native running text starts or ends at the physical printable margin");
        double units = 25.4 / (72 * score.paper().spaceMm());
        check(Math.abs(header.size() - 9 * units) < 1e-8 && Math.abs(footer.size() - 15 * units) < 1e-8,
                "native header and footer use independent physical font sizes");
    }

    private static void authoredClearance() throws Exception {
        Score simple = score("Header", "Footer", "<headerFontSize>9</headerFontSize><footerFontSize>9</footerFontSize>"
                + "<staffHeaderFooterPadding>3</staffHeaderFooterPadding>");
        double units = 25.4 / (72 * simple.paper().spaceMm());
        var clearance = simple.numbering().nativePageClearance(simple.paper(), 1, 2, "1");
        check(Math.abs(clearance.header() - (9 * units * .75 + 3)) < 1e-8
                && Math.abs(clearance.footer() - (9 * units * .75 + 3)) < 1e-8,
                "native page padding includes actual inward header/footer ink");
        Score multiline = score("Header\nSecond", "", "<headerFontSize>9</headerFontSize><headerLineSpacing>2</headerLineSpacing>"
                + "<staffHeaderFooterPadding>1</staffHeaderFooterPadding><headerOffset x='0' y='2'/>");
        var multi = multiline.numbering().nativePageClearance(multiline.paper(), 2, 2, "2");
        check(Math.abs(multi.header() - (9 * units * (.75 + 2.4) + 1 + 2 / multiline.paper().spaceMm())) < 1e-8,
                "multiline native header reserves all authored line spacing and physical offset");
        Score macro = score("$p", "", "<pageNumberFontSize>11</pageNumberFontSize>");
        check(macro.numbering().nativePageClearance(macro.paper(), 1, 2, "1").header() == 0
                && macro.numbering().nativePageClearance(macro.paper(), 2, 2, "2").header() > 0,
                "empty physical header on first page consumes no optional continuation padding");

        String style = "<Style><spatium>1.75</spatium><pageWidth>8.5</pageWidth><pageHeight>11</pageHeight>"
                + "<pagePrintableWidth>7.5</pagePrintableWidth><pageOddTopMargin>0.5</pageOddTopMargin>"
                + "<pageOddBottomMargin>0.5</pageOddBottomMargin><showHeader>1</showHeader><headerFirstPage>1</headerFirstPage>"
                + "<headerOddEven>0</headerOddEven><oddHeaderL>Header</oddHeaderL><headerFontSize>9</headerFontSize>"
                + "<staffHeaderFooterPadding>%s</staffHeaderFooterPadding><enableVerticalSpread>0</enableVerticalSpread></Style>";
        String chord = "<voice><Chord><durationType>whole</durationType><Note><pitch>84</pitch><tpc>14</tpc></Note></Chord></voice>";
        String fixture = "<museScore version='4.70'><Score>" + style + "<Staff><Measure>" + chord
                + "<LayoutBreak><subtype>page</subtype></LayoutBreak></Measure><Measure>" + chord + "</Measure></Staff></Score></museScore>";
        Score zero = nativeScore(fixture.formatted("0")), padded = nativeScore(fixture.formatted("3"));
        var zeroPage = Layout.pages(zero, zero.paper()).get(1).scene();
        var paddedPage = Layout.pages(padded, padded.paper()).get(1).scene();
        double from = Scene.leaves(zeroPage.ink()).filter(i -> i instanceof Scene.Line line && line.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).mapToDouble(Scene.Line::y).min().orElseThrow();
        double to = Scene.leaves(paddedPage.ink()).filter(i -> i instanceof Scene.Line line && line.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).mapToDouble(Scene.Line::y).min().orElseThrow();
        check(to > from + .2, "source header padding increases actual continuation staff clearance");
    }
    private static void sourceMacros() throws Exception {
        Score score = score("Page $P / $n", "", "<headerFontSize>6</headerFontSize><pageNumberFontSize>11</pageNumberFontSize>"
                + "<pageNumberFontStyle>1</pageNumberFontStyle><showPageNumber>0</showPageNumber>");
        var header = captions(score, Credits.Role.PAGE).get(0);
        check(header.text().equals("Page 1 / 1"), "native explicit header macros are independent of automatic number visibility");
        double units = 25.4 / (72 * score.paper().spaceMm());
        var numbers = header.content().runs().stream().filter(run -> run.text().equals("1")).toList();
        check(numbers.size() == 2 && numbers.stream().allMatch(run -> Math.abs(run.style().size() - 11 * units) < 1e-8
                && run.style().bold()), "page macros use the independent page-number style in mixed header text");
        check(header.content().runs().stream().anyMatch(run -> run.text().contains("Page")
                && Math.abs(run.style().size() - 6 * units) < 1e-8), "ordinary header words retain their authored size");
    }

    private static void multilineAndOffsets() throws Exception {
        String extra = "<headerFontSize>9</headerFontSize><footerFontSize>9</footerFontSize>"
                + "<headerLineSpacing>2</headerLineSpacing><footerLineSpacing>2</footerLineSpacing>"
                + "<headerOffset x='2' y='2'/><footerOffset x='2' y='2'/>";
        Score score = score("Header\nSecond", "Footer\nSecond", extra);
        var header = captions(score, Credits.Role.PAGE);
        var footer = captions(score, Credits.Role.FOOTER);
        double units = 25.4 / (72 * score.paper().spaceMm()), offset = 2 / score.paper().spaceMm();
        check(header.size() == 2 && footer.size() == 2
                && Math.abs(header.get(1).y() - header.get(0).y() - 2.4 * 9 * units) < 1e-8
                && Math.abs(footer.get(1).y() - footer.get(0).y() - 2.4 * 9 * units) < 1e-8,
                "native running bands honor physical multiline line spacing");
        check(Math.abs(header.get(0).x() - (score.paper().left() + offset)) < 1e-8
                && Math.abs(footer.get(0).x() - (score.paper().left() + offset)) < 1e-8,
                "header and footer authored offsets are millimeters, independent of staff size");
        var drawing = new OutlineDrawing(new Font("Serif", Font.PLAIN, 1000));
        check(Math.abs(drawing.outline(header.get(0)).getBounds2D().getMinY() - (score.paper().top() + offset)) < .4
                && Math.abs(drawing.outline(footer.get(1)).getBounds2D().getMaxY()
                        - (score.paper().height() - score.paper().bottom() + offset)) < .4,
                "offset running bands remain aligned to physical margins");
    }
}
