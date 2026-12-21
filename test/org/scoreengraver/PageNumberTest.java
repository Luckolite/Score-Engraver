package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.TestScores.*;

final class PageNumberTest {
    static void run() throws Exception {
        nativeOffset();
        NativePageTextTest.run();
        xmlLabels();
        xmlBlankPages();
    }

    private static List<String> captions(Pagination.Page page, Credits.Role role) {
        return Scene.leaves(page.scene().ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(caption -> caption.role() == role).map(Scene.Caption::text).toList();
    }

    private static double staffLeft(Pagination.Page page) {
        return Scene.leaves(page.scene().ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .filter(line -> line.role() == Scene.LineRole.STAFF).mapToDouble(Scene.Line::x).min().orElseThrow();
    }

    private static void nativeOffset() throws Exception {
        String chord = "<voice><Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord></voice>";
        String source = """
                <museScore version="4.70"><Score><Style><showPageNumber>1</showPageNumber>
                  <pageNumberOddEven>1</pageNumberOddEven><pageTwosided>1</pageTwosided>
                  <pageOddLeftMargin>0.6</pageOddLeftMargin><pageEvenLeftMargin>0.8</pageEvenLeftMargin>
                  <pagePrintableWidth>7</pagePrintableWidth>
                  <showFooter>1</showFooter><footerFirstPage>1</footerFirstPage><footerOddEven>0</footerOddEven>
                  <oddFooterC>$p | $P | $N | $n</oddFooterC></Style><page-offset>5</page-offset><Staff>
                """ + "<Measure>" + chord + "<LayoutBreak><subtype>page</subtype></LayoutBreak></Measure>"
                + "<Measure>" + chord + "</Measure></Staff></Score></museScore>";
        var score = nativeScore(source);
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 2 && captions(pages.get(0), Credits.Role.PAGE).isEmpty()
                && captions(pages.get(1), Credits.Role.PAGE).contains("7"), "native printed page offset");
        check(captions(pages.get(0), Credits.Role.FOOTER).equals(List.of("| 6 | 6 | 7"))
                && captions(pages.get(1), Credits.Role.FOOTER).equals(List.of("7 | 7 | 7 | 7")),
                "native page macros use offset but first-page conditions remain physical");
        check(Math.abs(staffLeft(pages.get(0)) - score.paper().side(1).left()) < 1e-6
                && Math.abs(staffLeft(pages.get(1)) - score.paper().side(0).left()) < 1e-6,
                "native page offset selects even and odd margins");
    }

    private static Score xml(String first, String second, String extra) throws Exception {
        String note = "<note><rest/><duration>4</duration><type>whole</type></note>";
        String source = "<score-partwise>" + extra + "<part><measure number='1'>" + first
                + "<attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>"
                + note + "</measure><measure number='2'>" + second + note + "</measure></part></score-partwise>";
        return MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
    }

    private static void xmlLabels() throws Exception {
        var score = xml("<print new-page='yes' page-number='5'/>", "<print new-page='yes'/>", "");
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 2 && captions(pages.get(0), Credits.Role.PAGE).equals(List.of("5"))
                        && captions(pages.get(1), Credits.Role.PAGE).equals(List.of("6")),
                "explicit MusicXML page number and continuation");
        score = xml("<print new-page='yes' page-number='A-1'/>",
                "<print new-page='yes' page-number='A-2'/>", "");
        pages = Layout.pages(score, score.paper());
        check(captions(pages.get(0), Credits.Role.PAGE).equals(List.of("A-1"))
                        && captions(pages.get(1), Credits.Role.PAGE).equals(List.of("A-2")),
                "MusicXML page labels need not be numeric");
        score = xml("<print blank-page='2' page-number='99'/>", "", "");
        check(Layout.pages(score, score.paper()).size() == 1, "page directives require new-page");
    }

    private static void xmlBlankPages() throws Exception {
        String title = """
                <work><work-title>Title page</work-title></work>
                <credit page="1"><credit-type>title</credit-type>
                  <credit-words default-x="100" default-y="1000">Title page</credit-words></credit>
                <credit page="2"><credit-words default-x="100" default-y="1000">Notes page</credit-words></credit>
                """;
        var score = xml("<print new-page='yes' blank-page='2' page-number='7'/>", "<print new-page='yes'/>", title);
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 4 && pages.get(0).scene().anchors().isEmpty() && pages.get(1).scene().anchors().isEmpty(),
                "two authored blank pages precede the music");
        check(captions(pages.get(0), Credits.Role.PAGE).equals(List.of("Title page"))
                        && captions(pages.get(1), Credits.Role.PAGE).equals(List.of("Notes page"))
                        && captions(pages.get(2), Credits.Role.TITLE).isEmpty(),
                "blank-page credits use physical pages without duplicate title");
        check(captions(pages.get(2), Credits.Role.PAGE).equals(List.of("7"))
                        && captions(pages.get(3), Credits.Role.PAGE).equals(List.of("8")),
                "blank pages do not override the authored logical number");
        String margins = """
                <defaults><page-layout><page-height>1100</page-height><page-width>800</page-width>
                 <page-margins type="odd"><left-margin>40</left-margin><right-margin>80</right-margin><top-margin>40</top-margin><bottom-margin>40</bottom-margin></page-margins>
                 <page-margins type="even"><left-margin>80</left-margin><right-margin>40</right-margin><top-margin>40</top-margin><bottom-margin>40</bottom-margin></page-margins>
                </page-layout></defaults>
                """;
        score = xml("", "<print new-page='yes' blank-page='1' page-number='9'/>", margins);
        pages = Layout.pages(score, score.paper());
        check(pages.size() == 3 && pages.get(1).scene().anchors().isEmpty() && pages.get(1).first() == 1
                        && captions(pages.get(2), Credits.Role.PAGE).equals(List.of("9")),
                "blank page between source systems");
        check(Math.abs(staffLeft(pages.get(2)) - score.paper().side(0).left()) < 1e-6,
                "physical blank page advances duplex margin parity");
    }
}
