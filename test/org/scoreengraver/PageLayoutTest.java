package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

final class PageLayoutTest {
    static void run() throws Exception {
        defaultPaper();
        localXmlPageGeometry();
        localXmlOverflow();
        localXmlBlankAndDuplex();
        xmlPageKeeps();
        duplex();
        turnWindows();
        pageSpacing();
        continuationClearance();
        nativeOpticalContinuation();
        generatedPageOverflow();
        generatedPlacementClearance();
        continuationPageOverflow();
        sourceFirstPageOverflow();
        modernFrameOverflow();
        nativeSystemClearance();
        xmlSystemClearance();
        savedXmlContinuationPage();
        lyricOuterSpacing();
        ensembleOverflow();
        nativeWeightedEnsemble();
        xmlWeightedEnsemble();
        nativeFixedEnsembleTurns();
        nativeGeneratedEnsembleContinuation();
        xmlAutomaticEnsembleTurns();
        xmlSparsePianoEnding();
        nativeSparsePianoEnding();
        xmlSparePianoEnding();
    }

    private static final String XML_PAPER = "<defaults><page-layout><page-height>1600</page-height><page-width>1200</page-width>"
            + "<page-margins><left-margin>50</left-margin><right-margin>60</right-margin><top-margin>70</top-margin>"
            + "<bottom-margin>80</bottom-margin></page-margins></page-layout></defaults>";
    private static final String XML_NOTE = "<note><pitch><step>B</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
    private static final String XML_TIME = "<attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>";

    private static Score xmlPages(String measures) throws Exception {
        String xml = "<score-partwise>" + XML_PAPER + "<part>" + measures + "</part></score-partwise>";
        return MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static String xmlMeasure(String print, String attributes) {
        return "<measure>" + print + attributes + XML_NOTE + "</measure>";
    }

    private static double staffLeft(Pagination.Page page) {
        return Scene.leaves(page.scene().ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .filter(line -> line.y() == line.endY() && line.endX() - line.x() > 15)
                .mapToDouble(Scene.Line::x).min().orElseThrow();
    }

    private static void localXmlPageGeometry() throws Exception {
        String local = "<print><page-layout><page-height>1000</page-height><page-width>900</page-width>"
                + "<page-margins><left-margin>80</left-margin><right-margin>90</right-margin><top-margin>100</top-margin>"
                + "<bottom-margin>110</bottom-margin></page-margins></page-layout></print>";
        String page = "<print new-page='yes'/>";
        String margin = "<print new-page='yes'><page-layout><page-margins><left-margin>100</left-margin><right-margin>110</right-margin>"
                + "<top-margin>120</top-margin><bottom-margin>130</bottom-margin></page-margins></page-layout></print>";
        var score = xmlPages(xmlMeasure(local, XML_TIME) + xmlMeasure(page, "") + xmlMeasure(margin, "") + xmlMeasure(page, ""));
        check(Regression.verifyPages(score) == 4, "local page geometry general regression");
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 4 && pages.get(0).scene().width() == 90 && pages.get(0).scene().height() == 100,
                "local XML first page dimensions");
        for (int i = 1; i < pages.size(); i++) check(pages.get(i).scene().width() == 120 && pages.get(i).scene().height() == 160,
                "local dimensions return to defaults on the following sheet");
        check(staffLeft(pages.get(0)) == 8 && staffLeft(pages.get(1)) == 5 && staffLeft(pages.get(2)) == 10
                && staffLeft(pages.get(3)) == 5, "local XML margins and default recovery");
        var reflow = Reflow.PAGES.apply(score, false);
        check(reflow.paper().localPages().isEmpty() && Layout.pages(reflow, reflow.paper()).stream()
                .allMatch(p -> p.scene().width() == 120 && p.scene().height() == 160), "reflow uses default page geometry");
        var reduced = score.paper().withStaffHeightMm(3.5);
        var larger = Layout.pages(score, reduced);
        check(Math.abs(larger.get(0).scene().width() * reduced.spaceMm() - 90 * score.paper().spaceMm()) < 1e-6,
                "local paper retains physical width after staff scaling");
    }

    private static void localXmlBlankAndDuplex() throws Exception {
        String local = "<print new-page='yes' blank-page='1'><page-layout><page-height>1000</page-height><page-width>900</page-width>"
                + "<page-margins type='even'><left-margin>120</left-margin><right-margin>130</right-margin><top-margin>140</top-margin>"
                + "<bottom-margin>150</bottom-margin></page-margins></page-layout></print>";
        var score = xmlPages(xmlMeasure(local, XML_TIME) + xmlMeasure("<print new-page='yes'/>", ""));
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 3 && pages.get(0).scene().width() == 120 && pages.get(0).scene().height() == 160
                && pages.get(0).scene().anchors().isEmpty(), "blank page uses default paper");
        check(pages.get(1).scene().width() == 90 && pages.get(1).scene().height() == 100
                && staffLeft(pages.get(1)) == 12 && staffLeft(pages.get(2)) == 5, "local duplex margin follows physical parity");
        check(Regression.verifyPages(score) == 3, "local blank page and duplex general regression");
    }

    private static void localXmlOverflow() throws Exception {
        String local = "<print><page-layout><page-height>560</page-height><page-width>900</page-width></page-layout></print>";
        String system = "<print new-system='yes'/>";
        var score = xmlPages(xmlMeasure(local, XML_TIME) + xmlMeasure(system, "").repeat(11));
        var prepared = Layout.prepare(score, score.paper());
        var pages = prepared.pages();
        check(Regression.verifyPages(score) == pages.size(), "local page overflow general regression");
        check(pages.size() > 1 && pages.get(0).scene().width() == 90 && pages.get(0).scene().height() == 56,
                "small authored XML page overflows safely");
        int firstDefault = pages.get(0).end();
        check(firstDefault > 0 && firstDefault < 12 && pages.get(1).first() == firstDefault,
                "generated turn after local page");
        for (int i = 1; i < pages.size(); i++) check(pages.get(i).scene().width() == 120 && pages.get(i).scene().height() == 160,
                "generated overflow returns to default dimensions");
        check(prepared.boxes().stream().anyMatch(box -> box.first() == firstDefault && box.pageBreak()),
                "local overflow boundary is pinned before horizontal reflow");
        for (var fill : Pagination.Fill.values()) {
            var filled = Layout.pages(score, score.paper(), fill);
            check(filled.get(0).scene().width() == 90 && filled.stream().skip(1).allMatch(p -> p.scene().width() == 120),
                    "local page geometry with " + fill);
        }
    }

    private static void xmlPageKeeps() throws Exception {
        var paper = new Paper(100, 60, 4, 4, 6, 6, 1.75);
        String system = "<print new-system='yes'/>";
        String note = xmlMeasure(system, "");
        String opening = xmlMeasure("", XML_TIME);
        var control = parse(opening + note.repeat(5));
        var original = Layout.pages(control, paper);
        int boundary = original.get(0).end();
        check(original.size() > 1 && boundary > 0 && boundary < 6, "page keep control turn");
        String kept = xmlMeasure("<print new-system='yes' new-page='no'/>", "");
        var score = parse(opening + note.repeat(boundary - 1) + kept + note.repeat(5 - boundary));
        check(score.numbering().pageNumbers().keepBefore(boundary), "read explicit same-page request");
        var pages = Layout.pages(score, paper);
        check(pages.stream().noneMatch(page -> page.first() == boundary), "keep requested adjacent systems on same page");
        var impossible = parse(opening + kept.repeat(5));
        check(Layout.pages(impossible, paper).size() > 1, "page keeps yield to physical page height");
        check(Reflow.PAGES.apply(score, false).numbering().pageNumbers().keepBefore(boundary),
                "page reflow preserves authored keep-together requests");
    }

    private static void modernFrameOverflow() throws Exception {
        var spacing = new Paper.VerticalSpacing(7, 7, 8.5, 32, 6, 2.5, new Paper.StaffSpacing(6.5, 6.5, 3.5, .5));
        var paper = new Paper(100, 165.1, 5, 5, 6, 6, 1.75, null, spacing);
        var frame = new SystemLayout.Frame(10, 7, 7, true, new Paper.Margins(0, 0, 0, 0), List.of())
                .withInterFrameGap(7, SystemLayout.FrameGapMode.VERSION_FOUR);
        var hints = new SystemLayout(java.util.Map.of(), java.util.Map.of(), java.util.Map.of(0, List.of(frame)));
        var rows = new java.util.ArrayList<Pagination.SystemBox>();
        var ink = new java.util.ArrayList<Scene.Ink>();
        for (int i = 0; i < 12; i++) {
            double above = i == 0 ? 15.88 : i == 4 ? 6.02 : 3;
            double below = i == 0 ? 2.86 : 2;
            double gap = i == 4 ? 1.5 : 2;
            ink.add(new Scene.Line(5, above, 95, above, .1, Scene.LineRole.STAFF, StrokePattern.SOLID));
            rows.add(new Pagination.SystemBox(i, i + 1, i == 11, 0, above + below + 4, gap,
                    i, i + 1, 0, 0, 1, above, below, 0, false, 1));
        }
        var scene = new Scene(100, 165.1, ink, List.of());
        var pages = Pagination.fit(scene, rows, paper, Numbering.defaults(List.of()), hints, Pagination.Fill.SOURCE);
        check(pages.stream().map(Pagination.Page::end).toList().equals(List.of(10, 11, 12)),
                "opening frame and skyline reserve an authored overflow turn");
        double staffTop = ((Scene.Line) pages.get(0).scene().ink().get(0)).y();
        check(Math.abs(staffTop - paper.top() - 17) < 1e-6, "modern opening frame keeps its authored rule distance");

        String source = "<museScore version='4.70'><Score><Staff id='1'><VBox><height>10</height>"
                + "<Text><style>title</style><text><font size='23'/>Study</text></Text></VBox><Measure><voice>"
                + "<Rest><durationType>whole</durationType></Rest></voice></Measure></Staff></Score></museScore>";
        var nativeScore = nativeScore(source);
        var page = Layout.pages(nativeScore, nativeScore.paper()).get(0).scene();
        var title = Scene.leaves(page.ink()).filter(op -> op instanceof Scene.Caption c && c.role() == Credits.Role.TITLE)
                .map(Scene.Caption.class::cast).findFirst().orElseThrow();
        check(Math.abs(title.y() - nativeScore.paper().top() - title.size() * .91) < .01,
                "native title stays at page margin while the music keeps its frame gap");

        String note = "<Chord><durationType>whole</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String system = "<Measure><voice>" + note + "</voice>%s</Measure>";
        String twoRows = source.replace("<Measure><voice><Rest><durationType>whole</durationType></Rest></voice></Measure>",
                system.formatted("<LayoutBreak><subtype>line</subtype></LayoutBreak>") + system.formatted(""));
        double firstTop = -1;
        for (int fill : new int[]{0, 6}) {
            String styled = twoRows.replace("<Score>", "<Score><Style><maxPageFillSpread>" + fill + "</maxPageFillSpread></Style>");
            var score = nativeScore(styled);
            var rowsScene = Layout.pages(score, score.paper()).get(0).scene();
            var rules = Scene.leaves(rowsScene.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                    .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
            if (firstTop < 0) firstTop = rules.get(0);
            check(Math.abs(rules.get(0) - firstTop) < 1e-6, "vertical fill cannot displace an opening title frame");
            check(Math.abs(rules.get(5) - rules.get(4) - (fill == 0 ? 8.5 : 23.5)) < 1e-6,
                    "fill spreads only the actual system boundary");
        }
    }

    private static void nativeSystemClearance() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Style>
                  <enableVerticalSpread>0</enableVerticalSpread><minSystemDistance>0</minSystemDistance>
                  <maxSystemDistance>0</maxSystemDistance><minVerticalDistance>%s</minVerticalDistance>
                </Style><Staff id="1">
                  <Measure><voice><TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig><Chord><durationType>whole</durationType><Note><pitch>48</pitch><tpc>14</tpc></Note></Chord></voice>
                    <LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>
                  <Measure><voice><Chord><durationType>whole</durationType><Note><pitch>79</pitch><tpc>15</tpc></Note></Chord></voice></Measure>
                </Staff></Score></museScore>
                """;
        double low = 0;
        for (double clearance : new double[]{.25, 5}) {
            Score score = nativeScore(source.formatted(clearance));
            var page = Layout.pages(score, score.paper()).get(0).scene();
            var rules = Scene.leaves(page.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                    .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
            double gap = rules.get(5) - rules.get(4);
            if (clearance < 1) {
                low = gap;
                check(gap < 7, "native minimum system distance is distinct from conservative turn reservation");
            } else check(Math.abs(gap - low - 4.75) < 1e-6, "facing system ink follows the authored vertical clearance");
        }
    }

    private static void xmlSystemClearance() throws Exception {
        String first = """
                <measure><attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
                  <note><pitch><step>C</step><octave>3</octave></pitch><duration>4</duration><type>whole</type></note>
                </measure>
                """;
        String second = """
                <measure><print new-system="yes"><system-layout><system-distance>0</system-distance></system-layout></print>
                  <note><pitch><step>G</step><octave>5</octave></pitch><duration>4</duration><type>whole</type></note>
                </measure>
                """;
        Score score = parse(first + second);
        var spacing = new Paper.VerticalSpacing(7, 7, 0, 0, 0, 2.5);
        var paper = new Paper(100, 160, 4, 4, 6, 6, 1.75, null, spacing);
        var prep = Layout.prepare(score, paper);
        var lower = prep.boxes().get(1);
        check(lower.placementGap(prep.boxes().get(0)) < lower.minimumGap(prep.boxes().get(0)),
                "MusicXML system ink clearance is measured independently of the turn reservation");
        var scene = prep.pages().get(0).scene();
        var rules = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        check(rules.get(5) - rules.get(4) < 7, "authored small MusicXML system distance is respected");
    }

    private static void savedXmlContinuationPage() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        var score = parse("<measure>" + note + "</measure><measure>"
                + "<print new-page='yes'><system-layout><top-system-distance>70</top-system-distance></system-layout></print>" + note
                + "</measure><measure><print new-system='yes'><system-layout><system-distance>210</system-distance>"
                + "</system-layout></print>" + note + "</measure>");
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 2, "saved continuation page stays on its authored turn");
        var rules = Scene.leaves(pages.get(1).scene().ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        check(rules.size() == 10 && Math.abs(rules.get(5) - rules.get(4) - 21) < .01,
                "fully measured continuation page keeps its written system gap without extra vertical spread");
        var justified = Layout.pages(score, score.paper(), Pagination.Fill.JUSTIFY);
        var spread = Scene.leaves(justified.get(1).scene().ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        check(spread.get(5) - spread.get(4) > 21, "explicit justify can redistribute a saved page");
    }

    private static void generatedPageOverflow() {
        var staff = new Paper.StaffSpacing(6.5, 6.5, 3.5, .5);
        var spacing = new Paper.VerticalSpacing(7, 7, 8.5, 32, 6, 2.5, staff);
        var paper = new Paper(100, 68, 4, 4, 4, 4, 1.75, null, spacing);
        var scene = new Scene(100, 68, List.of(), List.of());
        for (boolean generated : new boolean[]{false, true}) {
            var rows = new java.util.ArrayList<Pagination.SystemBox>();
            for (int i = 0; i < 5; i++)
                rows.add(new Pagination.SystemBox(i, i + 1, i == 4, 0, 10, 2,
                        0, 0, 0, 0, 1, 2, 2, 0, generated && i == 2));
            var pages = Pagination.fit(scene, rows, paper, Numbering.defaults(List.of()));
            var turns = pages.stream().map(Pagination.Page::end).toList();
            check(turns.equals(generated ? List.of(3, 4, 5) : List.of(4, 5)),
                    "generated systems overflow while complete written pages keep their turn");
        }
    }

    private static void generatedPlacementClearance() {
        var staff = new Paper.StaffSpacing(6.5, 6.5, 3.5, .5);
        var spacing = new Paper.VerticalSpacing(7, 7, 8.5, 32, 6, 2.5, staff);
        var paper = new Paper(100, 90.5, 4, 4, 4, 4, 1.75, null, spacing);
        var rows = new java.util.ArrayList<Pagination.SystemBox>();
        for (int i = 0; i < 3; i++)
            rows.add(new Pagination.SystemBox(i, i + 1, false, 0, 25, 3,
                    0, 0, 0, 0, 2, 5, 5, 1, i == 1, 2, null,
                    StaffSpacers.Edge.NONE, null, null, 1));
        var scene = new Scene(100, 90.5, List.of(), List.of());
        var pages = Pagination.fit(scene, rows, paper, Numbering.defaults(List.of()));
        check(pages.size() == 1 && pages.get(0).end() == 3,
                "generated page packing uses its measured placement clearance before an overflow turn");
    }

    private static void continuationPageOverflow() {
        var paper = new Paper(100, 68, 4, 4, 4, 4, 1.75, null, Paper.VerticalSpacing.DEFAULT);
        var scene = new Scene(100, 68, List.of(), List.of());
        for (boolean ordinary : new boolean[]{false, true}) {
            var rows = new java.util.ArrayList<Pagination.SystemBox>();
            for (int i = 0; i < 6; i++)
                rows.add(new Pagination.SystemBox(i, i + 1, i == 1 || i == 5, 0, 10, 2,
                        0, 0, 0, 0, 1, 2, 2, 0, false, ordinary ? 1 : 0));
            var pages = Pagination.fit(scene, rows, paper, Numbering.defaults(List.of()));
            check(pages.stream().map(Pagination.Page::end).toList().equals(
                            ordinary ? List.of(1, 4, 5, 6) : List.of(1, 5, 6)),
                    "ordinary written continuation retains natural rule spacing");
        }
    }

    private static void sourceFirstPageOverflow() {
        var paper = new Paper(100, 68, 4, 4, 4, 4, 1.75, null, Paper.VerticalSpacing.DEFAULT);
        var scene = new Scene(100, 68, List.of(), List.of());
        var rows = new java.util.ArrayList<Pagination.SystemBox>();
        for (int i = 0; i < 5; i++)
            rows.add(new Pagination.SystemBox(i, i + 1, i == 4, 0, 10, 2,
                    0, 0, 0, 0, 1, 2, 2, 0, false, 1));
        var pages = Pagination.fit(scene, rows, paper, Numbering.defaults(List.of()));
        check(pages.stream().map(Pagination.Page::end).toList().equals(List.of(3, 4, 5)),
                "source first page respects ordinary staff rule spacing");
        var directives = new PageNumbers(0, java.util.Map.of(3, new PageNumbers.Directive(0, "", true)));
        var numbering = new Numbering(List.of(), true, false, true, false, true, PageText.EMPTY,
                MeasureNumbers.DEFAULT, directives);
        var kept = Pagination.fit(scene, rows, paper, numbering);
        check(kept.stream().map(Pagination.Page::end).toList().equals(List.of(2, 4, 5)),
                "source overflow can turn earlier to keep adjacent systems together");
    }

    private static void lyricOuterSpacing() throws Exception {
        String sung = "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note>"
                + "<Lyrics><text>la</text></Lyrics></Chord>";
        String high = "<StaffText><text>Solo</text></StaffText>"
                + "<Chord><durationType>whole</durationType><Note><pitch>96</pitch><tpc>14</tpc></Note></Chord>";
        String bar = "<Measure><voice>%s</voice><LayoutBreak><subtype>%s</subtype></LayoutBreak></Measure>";
        String tail = "<Measure><voice>" + sung + "</voice></Measure>";
        String xml = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>
                <pageHeight>11</pageHeight><pageWidth>8.5</pageWidth><pagePrintableWidth>7.5</pagePrintableWidth>
                <enableVerticalSpread>1</enableVerticalSpread><maxPageFillSpread>0</maxPageFillSpread>
                <lyricsPosBelow y="6"/><lyricsMinBottomDistance>%s</lyricsMinBottomDistance></Style>
                <Staff id="1">%s</Staff></Score></museScore>
                """;
        String measures = bar.formatted(sung, "line") + bar.formatted(high, "line")
                + bar.formatted(sung, "page") + tail;
        var compact = nativeScore(xml.formatted(0, measures));
        var spaced = nativeScore(xml.formatted(3, measures));
        check(spaced.staves().get(0).get(0).events().get(0).style().lyrics().get(0).position().outerGap() == 3,
                "native lyric outer spacing retains its authored minimum distance");
        var before = Layout.prepare(compact, compact.paper());
        var after = Layout.prepare(spaced, spaced.paper());
        check(before.pages().stream().map(Pagination.Page::end).toList().equals(List.of(3, 4))
                && after.pages().stream().map(Pagination.Page::end).toList().equals(List.of(3, 4)),
                "local lyric clearance preserves written page intervals");
        check(before.boxes().get(1).lyricSpread() == 0 && after.boxes().get(1).lyricSpread() > .2,
                "only the extra clearance from the lyric changes its source spread");
        var a = Scene.leaves(before.pages().get(0).scene().ink()).filter(i -> i instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        var b = Scene.leaves(after.pages().get(0).scene().ink()).filter(i -> i instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        check(b.get(5) - b.get(4) > a.get(5) - a.get(4) + .2,
                "the following system clears the lyric's authored outer minimum");
    }

    private static void ensembleOverflow() {
        var paper = new Paper(100, 173.5, 4, 4, 7, 7, 1.75, null, Paper.VerticalSpacing.DEFAULT);
        var scene = new Scene(100, 173.5, List.of(), List.of());
        var rows = new java.util.ArrayList<Pagination.SystemBox>();
        for (int i = 0; i < 9; i++)
            rows.add(new Pagination.SystemBox(i, i + 1, i == 8, 0, 15.5, 1,
                    0, 0, 0, 0, 2, 2, 2, 1, false, 2));
        var pages = Pagination.fit(scene, rows, paper, Numbering.defaults(List.of()));
        check(pages.stream().map(Pagination.Page::end).toList().equals(List.of(7, 8, 9)),
                "ordinary ensemble honors minimum staff and system distances");
        var adjustment = Pagination.staffAdjustments(rows, paper, SystemLayout.EMPTY, 6);
        check(adjustment != null && adjustment[7] != null && adjustment[7].spacingOverride() != null
                        && adjustment[7].ordinaryFloor() == 9.5,
                "sparse ensemble overflow receives its own staff spread");
    }

    private static void nativeWeightedEnsemble() throws Exception {
        String note = "<Chord><durationType>whole</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String rest = "<Rest><durationType>measure</durationType><duration>4/4</duration></Rest>";
        String breakTag = "<LayoutBreak><subtype>%s</subtype></LayoutBreak>";
        String bar = "<Measure><voice>%s</voice>%s</Measure>";
        String staff = "<Staff id='%d'>%s</Staff>";
        String upper = bar.formatted(note, breakTag.formatted("line"))
                + bar.formatted(note, breakTag.formatted("page")) + bar.formatted(note, "");
        String middle = bar.formatted(note, "") + bar.formatted(note, "") + bar.formatted(note, "");
        String hidden = bar.formatted(note, "") + bar.formatted(rest, "") + bar.formatted(rest, "");
        String fixture = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>
                <pageHeight>18</pageHeight><pageWidth>8.5</pageWidth><pagePrintableWidth>7</pagePrintableWidth>
                <hideEmptyStaves>1</hideEmptyStaves><dontHideStavesInFirstSystem>0</dontHideStavesInFirstSystem>
                <maxPageFillSpread>%d</maxPageFillSpread><spreadSquareBracket>1.2</spreadSquareBracket>
                <spreadCurlyBracket>1.1</spreadCurlyBracket><spreadSystem>2.5</spreadSystem>
                </Style>
                <Part><Staff id="1"><StaffType group="pitched"/><bracket type="0" span="2" col="0"/></Staff></Part>
                <Part><Staff id="2"><StaffType group="pitched"/></Staff></Part>
                <Part><Staff id="3"><StaffType group="pitched"/><bracket type="1" span="2" col="1"/></Staff>
                <Staff id="4"><StaffType group="pitched"/></Staff></Part>
                <Part><Staff id="5"><StaffType group="pitched"/></Staff></Part>
                %s</Score></museScore>
                """;
        String staves = staff.formatted(1, upper) + staff.formatted(2, hidden) + staff.formatted(3, middle)
                + staff.formatted(4, middle) + staff.formatted(5, middle);
        var dense = nativeScore(fixture.formatted(0, staves));
        var spread = nativeScore(fixture.formatted(6, staves));
        var layout = Layout.prepare(spread, spread.paper());
        var rows = layout.boxes();
        check(rows.stream().map(Pagination.SystemBox::visibleStaves).toList().equals(List.of(5, 4, 4)),
                "weighted source spread retains variable visible staff counts");
        double level = rows.get(0).ensemble().level();
        var gaps = rows.get(0).ensemble().gaps();
        check(Math.abs(gaps.get(0).measured() - level) < .01
                && Math.abs(gaps.get(1).measured() - 1.2 * level) < .01
                && Math.abs(gaps.get(2).measured() - Math.min(level, 6.5)) < .01
                && Math.abs(gaps.get(3).measured() - 1.1 * level) < .01,
                "native staff gaps follow bracket and brace weights and the braced maximum");
        var paged = layout.pages();
        var compact = Layout.pages(dense, dense.paper());
        check(paged.size() == 2 && compact.size() == 2 && paged.get(0).end() == 2,
                "the written page turn survives weighted spreading");
        var rules = Scene.leaves(paged.get(0).scene().ink()).filter(op -> op instanceof Scene.Line l
                && l.role() == Scene.LineRole.STAFF).map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        check(Math.abs(rules.get(25) - rules.get(24) - 2.5 * level) < .04,
                "native system rule distance follows the common weighted level");
        var compactRules = Scene.leaves(compact.get(0).scene().ink()).filter(op -> op instanceof Scene.Line l
                && l.role() == Scene.LineRole.STAFF).map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        check(Math.abs(rules.get(rules.size() - 1) - compactRules.get(compactRules.size() - 1) - 54) < .06,
                "native page fill allowance contributes one share per visible staff");
        String ledgerStaves = staves.replaceFirst("<pitch>64</pitch><tpc>18</tpc>",
                "<pitch>36</pitch><tpc>14</tpc>");
        var ledgerCompact = nativeScore(fixture.formatted(0, ledgerStaves));
        var ledgerSpread = nativeScore(fixture.formatted(6, ledgerStaves));
        double compactLevel = Layout.prepare(ledgerCompact, ledgerCompact.paper()).boxes().get(0).ensemble().level();
        double spreadLevel = Layout.prepare(ledgerSpread, ledgerSpread.paper()).boxes().get(0).ensemble().level();
        check(Math.abs(spreadLevel - compactLevel - 6) < .06,
                "capped staff groups cannot increase the native maximum fill level");
        var weighted = new EnsembleSpacing.Gap(1.1, false, 0);
        check(Math.abs(weighted.desired(spread.paper().spacing(), 20) - 22) < .01,
                "native group weights multiply the ordinary staff maximum");
        var bracedCollision = new EnsembleSpacing.Gap(1, true, 9.25);
        check(Math.abs(bracedCollision.normalized() - 9.25) < .01
                        && Math.abs(bracedCollision.desired(spread.paper().spacing(), 15) - 6.5) < .01,
                "collision clearance raises the global spread level independently of the preferred brace cap");
    }

    private static void xmlWeightedEnsemble() throws Exception {
        String note = "<note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        String body = "<measure>" + note + "</measure>";
        String line = "<measure><print new-system='yes'/>" + note + "</measure>";
        String page = "<measure><print new-page='yes'/>" + note + "</measure>";
        String part = body + line.repeat(3) + page + line;
        StringBuilder xml = new StringBuilder("""
                <score-partwise><defaults><page-layout><page-height>1100</page-height><page-width>1200</page-width>
                <page-margins type="both"><left-margin>40</left-margin><right-margin>40</right-margin>
                <top-margin>60</top-margin><bottom-margin>60</bottom-margin></page-margins>
                </page-layout></defaults><part-list>
                <part-group type="start" number="1"><group-symbol>bracket</group-symbol></part-group>
                <score-part id="P1"><part-name>First</part-name></score-part>
                <score-part id="P2"><part-name>Second</part-name></score-part>
                <part-group type="stop" number="1"/>
                <part-group type="start" number="2"><group-symbol>brace</group-symbol></part-group>
                <score-part id="P3"><part-name>Third</part-name></score-part>
                <score-part id="P4"><part-name>Fourth</part-name></score-part>
                <part-group type="stop" number="2"/>
                <score-part id="P5"><part-name>Fifth</part-name></score-part></part-list>
                """);
        for (int i = 1; i <= 5; i++) xml.append("<part id='P").append(i).append("'>").append(part).append("</part>");
        xml.append("</score-partwise>");
        var score = MusicXml.read(new ByteArrayInputStream(xml.toString().getBytes(StandardCharsets.UTF_8)));
        var layout = Layout.prepare(score, score.paper());
        var pages = layout.pages();
        check(pages.stream().map(Pagination.Page::end).toList().equals(List.of(2, 4, 6)),
                "default grouped XML ensemble retains physical turns when written sections overflow");
        var row = layout.boxes().get(0);
        check(row.ensemble() != null && row.ensemble().level() != null
                && Math.abs(row.ensemble().gaps().get(1).measured() - 1.2 * row.ensemble().level()) < .08,
                "default grouped XML spacing uses visible bracket boundary weights");
    }

    private static void nativeFixedEnsembleTurns() throws Exception {
        String note = "<Chord><durationType>whole</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String bar = "<Measure><voice>" + note + "</voice></Measure>";
        String system = "<Measure><voice>" + note + "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>";
        String xml = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>
                <pageHeight>6</pageHeight><pageWidth>8.5</pageWidth><pagePrintableWidth>7</pagePrintableWidth>
                <enableVerticalSpread>1</enableVerticalSpread><maxPageFillSpread>6</maxPageFillSpread>
                </Style><Part><Staff id="1"><StaffType group="pitched"/></Staff></Part>
                <Part><Staff id="2"><StaffType group="pitched"/><bracket type="1" span="2" col="0"/></Staff>
                <Staff id="3"><StaffType group="pitched"/></Staff></Part>
                <Staff id="1">%s</Staff><Staff id="2">%s</Staff><Staff id="3">%s</Staff></Score></museScore>
                """.formatted(system.repeat(4) + bar, bar.repeat(5), bar.repeat(5));
        var score = nativeScore(xml);
        var layout = Layout.prepare(score, score.paper());
        var pages = layout.pages();
        var turns = Pagination.sourceTurns(layout.boxes(), score.paper(), score.numbering(), score.systemLayout());
        check(pages.stream().map(Pagination.Page::end).toList().equals(List.of(2, 4, 5))
                && turns.stream().map(t -> layout.boxes().get(t.end() - 1).end()).toList().equals(List.of(2, 4, 5)),
                "source planning retains the sparse final page after native fixed ensemble spreading");
        var last = layout.boxes().get(4).ensemble();
        check(last != null && last.level() != null && last.level() > 6.5
                && Math.abs(last.gaps().get(0).measured() - 1.1 * last.level()) < .08
                && Math.abs(last.gaps().get(1).measured() - 6.5) < .08,
                "the automatic final native ensemble page uses weighted staff gaps and preserves the brace cap");
    }

    private static void nativeGeneratedEnsembleContinuation() throws Exception {
        String note = "<Chord><durationType>eighth</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String measure = "<Measure><voice>" + note.repeat(8) + "</voice>%s</Measure>";
        String bar = measure.formatted("");
        String page = measure.formatted("<LayoutBreak><subtype>page</subtype></LayoutBreak>");
        String xml = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>
                <pageHeight>6</pageHeight><pageWidth>5</pageWidth><pagePrintableWidth>4</pagePrintableWidth>
                <enableVerticalSpread>1</enableVerticalSpread><maxPageFillSpread>6</maxPageFillSpread>
                </Style><Part><Staff id="1"><StaffType group="pitched"/></Staff></Part>
                <Part><Staff id="2"><StaffType group="pitched"/><bracket type="1" span="2" col="0"/></Staff>
                <Staff id="3"><StaffType group="pitched"/></Staff></Part>
                <Staff id="1">%s</Staff><Staff id="2">%s</Staff><Staff id="3">%s</Staff></Score></museScore>
                """.formatted(bar.repeat(6) + page + bar.repeat(2), bar.repeat(9), bar.repeat(9));
        var score = nativeScore(xml);
        var layout = Layout.prepare(score, score.paper());
        check(layout.pages().stream().map(Pagination.Page::end).toList().equals(List.of(4, 7, 9)),
                "automatically wrapped native ensemble retains the source continuation page");
        var row = layout.boxes().get(2);
        var profile = row.ensemble();
        check(row.automaticBreak() && row.end() == 7 && profile.level() != null
                && profile.level() > 9.4 && profile.level() < 9.7
                && Math.abs(profile.gaps().get(0).measured() - 1.1 * profile.level()) < .1
                && Math.abs(profile.gaps().get(1).measured() - 6.5) < .1,
                "a generated singleton continuation applies one fill allowance and retains its brace cap");
    }

    private static void xmlAutomaticEnsembleTurns() throws Exception {
        String note = "<note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration>"
                + "<type>whole</type>%s</note>";
        String voice = note.formatted("");
        String piano = note.formatted("<staff>1</staff>") + "<backup><duration>4</duration></backup>"
                + note.formatted("<staff>2</staff>");
        String measure = "<measure>%s%s</measure>";
        String line = "<print new-system='yes'/>";
        String xml = """
                <score-partwise><defaults><page-layout><page-height>850</page-height><page-width>1200</page-width>
                <page-margins type="both"><left-margin>40</left-margin><right-margin>40</right-margin>
                <top-margin>60</top-margin><bottom-margin>60</bottom-margin></page-margins></page-layout></defaults>
                <part-list><score-part id="V"><part-name>Voice</part-name></score-part>
                <score-part id="P"><part-name>Piano</part-name></score-part></part-list>
                <part id="V">%s</part><part id="P">%s</part></score-partwise>
                """.formatted(measure.formatted("", voice) + measure.formatted(line, voice).repeat(4),
                measure.formatted("<attributes><divisions>1</divisions><staves>2</staves></attributes>", piano)
                        + measure.formatted("", piano).repeat(4));
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var layout = Layout.prepare(score, score.paper());
        var pages = layout.pages();
        check(pages.stream().map(Pagination.Page::end).toList().equals(List.of(2, 4, 5)),
                "grouped XML with written systems paginates from measured minimum staff geometry");
        var last = layout.boxes().get(4).ensemble();
        check(last != null && last.level() != null && last.level() > 6.5
                && Math.abs(last.gaps().get(0).measured() - 1.1 * last.level()) < .1
                && Math.abs(last.gaps().get(1).measured() - 6.5) < .1,
                "default XML sparse final page applies group-weighted staff spacing");
    }

    private static void xmlSparsePianoEnding() throws Exception {
        String note = "<note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration>"
                + "<type>whole</type><staff>%d</staff></note>";
        String voice = note.formatted(1) + "<backup><duration>4</duration></backup>" + note.formatted(2);
        String measure = "<measure>%s" + voice + "</measure>";
        String line = "<print new-system='yes'/>";
        String xml = """
                <score-partwise><defaults><page-layout><page-height>1700</page-height><page-width>1200</page-width>
                <page-margins type="both"><left-margin>40</left-margin><right-margin>40</right-margin>
                <top-margin>60</top-margin><bottom-margin>60</bottom-margin></page-margins></page-layout></defaults>
                <part-list><score-part id="P"><part-name>Piano</part-name></score-part></part-list>
                <part id="P">%s</part></score-partwise>
                """.formatted(measure.formatted("<attributes><divisions>1</divisions><staves>2</staves></attributes>")
                + measure.formatted(line).repeat(4) + measure.formatted("<print new-page='yes'/>")
                + measure.formatted(line).repeat(2));
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        sparsePianoEnding(score);
    }

    private static void nativeSparsePianoEnding() throws Exception {
        String note = "<Chord><durationType>whole</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String measure = "<Measure><voice>" + note + "</voice>%s</Measure>";
        String bar = measure.formatted("");
        String line = measure.formatted("<LayoutBreak><subtype>line</subtype></LayoutBreak>");
        String page = measure.formatted("<LayoutBreak><subtype>page</subtype></LayoutBreak>");
        String xml = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>
                <pageHeight>11</pageHeight><pageWidth>8.5</pageWidth><pagePrintableWidth>7.5</pagePrintableWidth>
                <enableVerticalSpread>1</enableVerticalSpread><maxPageFillSpread>6</maxPageFillSpread>
                </Style><Part><Staff id="1"><StaffType group="pitched"/><bracket type="1" span="2" col="0"/></Staff>
                <Staff id="2"><StaffType group="pitched"/></Staff></Part>
                <Staff id="1">%s</Staff><Staff id="2">%s</Staff></Score></museScore>
                """.formatted(line.repeat(4) + page + line.repeat(2) + bar, bar.repeat(8));
        sparsePianoEnding(nativeScore(xml));
    }

    private static void xmlSparePianoEnding() throws Exception {
        String note = "<note><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration>"
                + "<type>whole</type><staff>%d</staff></note>";
        String voice = note.formatted(1) + "<backup><duration>4</duration></backup>" + note.formatted(2);
        String measure = "<measure>%s" + voice + "</measure>";
        String line = "<print new-system='yes'/>";
        String xml = """
                <score-partwise><defaults><page-layout><page-height>%d</page-height><page-width>1200</page-width>
                <page-margins type="both"><left-margin>40</left-margin><right-margin>40</right-margin>
                <top-margin>60</top-margin><bottom-margin>60</bottom-margin></page-margins></page-layout></defaults>
                <part-list><score-part id="P"><part-name>Piano</part-name></score-part></part-list>
                <part id="P">%s</part></score-partwise>
                """;
        String measures = measure.formatted("<attributes><divisions>1</divisions><staves>2</staves></attributes>")
                + measure.formatted(line).repeat(3) + measure.formatted("<print new-page='yes'/>")
                + measure.formatted(line).repeat(3);
        for (int height : new int[]{1400, 1700}) {
            var score = MusicXml.read(new ByteArrayInputStream(xml.formatted(height, measures).getBytes(StandardCharsets.UTF_8)));
            var layout = Layout.prepare(score, score.paper());
            check(layout.pages().stream().map(Pagination.Page::end).toList().equals(List.of(4, 8)),
                    "equal-system-count piano pages retain written turns");
            var ending = layout.boxes().get(4).ensemble();
            check((ending.level() != null) == (height == 1700),
                    "same-density piano ending uses source spread only with spare physical height");
            if (ending.level() != null) check(Math.abs(ending.gaps().get(0).measured() - 6.5) < .08,
                    "spare piano ending preserves the measured brace cap");
        }
    }

    private static void sparsePianoEnding(Score score) {
        var layout = Layout.prepare(score, score.paper());
        check(layout.pages().stream().map(Pagination.Page::end).toList().equals(List.of(5, 8)),
                "written piano pages retain their measure intervals when the final sheet is sparse");
        var first = layout.boxes().get(0).ensemble();
        var last = layout.boxes().get(5).ensemble();
        check(first != null && first.level() == null && last != null && last.level() != null
                && Math.abs(last.gaps().get(0).measured() - 6.5) < .08,
                "the sparse ending receives measured weighted staff spacing without altering fuller pages");
    }

    private static void defaultPaper() throws Exception {
        String rest = "<measure><note><rest/><duration>4</duration><type>whole</type></note></measure>";
        check(parse(rest).paper().equals(Paper.LETTER), "MusicXML fallback uses US Letter");
        var nativeScore = nativeScore("<museScore><Score><Staff id='1'><Measure><voice>"
                + "<Rest><durationType>measure</durationType></Rest></voice></Measure></Staff></Score></museScore>");
        check(Math.abs(nativeScore.paper().width() * nativeScore.paper().spaceMm() - 215.9) < 1e-9
                && Math.abs(nativeScore.paper().height() * nativeScore.paper().spaceMm() - 279.4) < 1e-9
                && Math.abs(nativeScore.paper().left() * nativeScore.paper().spaceMm() - 15) < 1e-9,
                "Native fallback uses Letter with the native default margin");
        var modern = nativeScore("<museScore version='4.70'><programVersion>4.7.5</programVersion>"
                + "<Score><Staff><Measure><voice><Rest><durationType>measure</durationType></Rest></voice>"
                + "</Measure></Staff></Score></museScore>");
        check(modern.paper().spaceMm() == 1.75 && modern.paper().spacing().staves().ordinary() == 6.5
                && modern.paper().spacing().staves().clearance() == .5
                && modern.horizontalStyle().minimumMeasureWidth() == 8, "Saved native scores retain modern style defaults");
        check(Math.abs(Paper.LETTER.width() * Paper.LETTER.spaceMm() - 215.9) < 1e-9
                && Math.abs(Paper.LETTER.height() * Paper.LETTER.spaceMm() - 279.4) < 1e-9,
                "Letter physical dimensions");
        check(Math.abs(Paper.A4.height() * Paper.A4.spaceMm() - 297) < 1e-9,
                "A4 remains available");
    }

    private static void continuationClearance() {
        var high = new Pagination.SystemBox(1, 2, true, 0, 12, 2, 0, 0, 0, 0, 1, 8, 0);
        var opening = new Pagination.SystemBox(0, 1, false, 0, 12, 2, 0, 0, 0, 0, 1, 8, 0);
        var spacing = Paper.VerticalSpacing.DEFAULT;
        var explicit = new SystemLayout(java.util.Map.of(1, new SystemLayout.Insets(0, 0, 9., null)),
                java.util.Map.of());
        check(high.preferredInset(spacing, SystemLayout.EMPTY) == 1.5
                && high.upperInset(spacing, SystemLayout.EMPTY) == 0, "optional clearance for high notes");
        check(high.preferredInset(spacing, explicit) == 1 && opening.preferredInset(spacing, SystemLayout.EMPTY) == 0,
                "preserve explicit top and opening page");
        check(high.preferredInset(new Paper.VerticalSpacing(0, 7, 8, 32, 6, 2.5), SystemLayout.EMPTY) == 0,
                "respect disabled upper border");
    }

    private static void nativeOpticalContinuation() throws Exception {
        String fixture = "<museScore version='%s'><programVersion>4.7.5</programVersion><Score>"
                + "<Staff id='1'><Measure><voice><Rest><durationType>measure</durationType></Rest></voice>"
                + "</Measure></Staff></Score></museScore>";
        var modern = nativeScore(fixture.formatted("4.70")).paper().spacing();
        var legacy = nativeScore(fixture.formatted("2.06")).paper().spacing();
        var high = new Pagination.SystemBox(1, 2, false, 0, 12, 2, 0, 0, 0, 0, 1, 8, 0);
        check(modern.continuationClearance() == 2.9 && legacy.continuationClearance() == null,
                "modern native page edge preserves its optical clearance");
        check(high.preferredInset(modern, SystemLayout.EMPTY) == 2.9
                && high.generatedUpperInset(modern, SystemLayout.EMPTY) == 2.9
                && high.preferredInset(legacy, SystemLayout.EMPTY) == 1.5,
                "generated native turns account for page-top ink clearance");
    }

    private static void duplex() throws Exception {
        String row = "<measure><print new-page='yes'/><note><pitch><step>D</step><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type></note></measure>";
        String xml = """
                <score-partwise><defaults><page-layout>
                  <page-margins type="even"><left-margin>40</left-margin><right-margin>120</right-margin>
                    <top-margin>90</top-margin><bottom-margin>60</bottom-margin></page-margins>
                  <page-margins type="odd"><left-margin>100</left-margin><right-margin>40</right-margin>
                    <top-margin>60</top-margin><bottom-margin>60</bottom-margin></page-margins>
                </page-layout></defaults><part>""" + row.repeat(3) + "</part></score-partwise>";
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        Paper paper = score.paper();
        check(paper.systemArea().right() == 6 && paper.side(1).right() == 12, "common duplex width");
        var pages = Layout.pages(score, paper);
        var even = pages.get(1).scene();
        var odd = pages.get(2).scene();
        var a = even.anchors().get(0);
        var b = odd.anchors().get(0);
        check(Math.abs(b.x() - a.x() - 6) < 1e-6 && Math.abs(a.top() - b.top() - 3) < 1e-6,
                "alternating playback anchors");
        check(even.ink().stream().anyMatch(i -> i instanceof Scene.Line l && l.x() == 4
                && Math.abs(l.endX() - paper.width() + 12) < 1e-6), "even staff margins");

        var rows = new java.util.ArrayList<Pagination.SystemBox>();
        for (int h : new int[]{10, 10, 22, 10}) {
            int i = rows.size();
            rows.add(new Pagination.SystemBox(i, i + 1, false, 0, h, 2, 0, 0, 0, 0, 1, 0, 0));
        }
        var blank = new Scene(100, 100, java.util.List.of(), java.util.List.of());
        var small = new Paper(100, 40, 4, 4, 5, 5, 1.75, new Paper.Margins(4, 4, 12, 12));
        var reduced = small.withStaffHeightMm(5);
        check(reduced.spaceMm() == 1.25 && reduced.spacing().equals(small.spacing()), "five-line staff height");
        for (int parity = 0; parity < 2; parity++) {
            Paper original = small.side(parity), scaled = reduced.side(parity);
            check(Math.abs(original.width() * original.spaceMm() - scaled.width() * scaled.spaceMm()) < 1e-8
                    && Math.abs(original.height() * original.spaceMm() - scaled.height() * scaled.spaceMm()) < 1e-8
                    && Math.abs(original.left() * original.spaceMm() - scaled.left() * scaled.spaceMm()) < 1e-8
                    && Math.abs(original.capacity() * original.spaceMm() - scaled.capacity() * scaled.spaceMm()) < 1e-8,
                    "print scale preserves sheet and two-sided margins");
        }
        var turns = Pagination.fit(blank, rows, small, score.numbering());
        check(turns.size() == 4 && turns.get(2).first() == 2, "reserve taller recto for large system");

        var rules = new Scene(100, 100, java.util.List.of(new Scene.Line(4, 0, 96, 0, .1),
                new Scene.Line(4, 0, 96, 0, .1), new Scene.Line(4, 0, 96, 0, .1)), java.util.List.of());
        var mixed = java.util.List.of(new Pagination.SystemBox(0, 1, false, 0, 10, 0, 0, 1, 0, 0, 1, 0, 0),
                new Pagination.SystemBox(1, 2, false, 0, 10, 7, 1, 2, 0, 0, 1, 0, 0),
                new Pagination.SystemBox(2, 3, false, 0, 10, 1, 2, 3, 0, 0, 1, 0, 0));
        var compact = new Paper(100, 49, 4, 4, 5, 5, 1.75, null, new Paper.VerticalSpacing(0, 0, 8.5, 32, 6, 2.5));
        var fitted = Pagination.fit(rules, mixed, compact, score.numbering()).get(0).scene().ink();
        check(((Scene.Line) fitted.get(1)).y() == 22 && ((Scene.Line) fitted.get(2)).y() == 34,
                "compress only gaps with spare room");
        pageFill(score.numbering());
        automaticTurns(score.numbering());
    }

    private static void turnWindows() throws Exception {
        String pitch = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>";
        String rest = "<note><rest/><duration>1</duration><type>quarter</type></note>";
        String part = "<measure>" + pitch + rest + "</measure><measure>" + rest + pitch + "</measure>";
        var gap = TurnWindows.measure(parse(part));
        check(gap.quarters(1) == 2 && gap.reward(1) == .15, "join rests across the page turn");
        var held = parse(part + "</part><part>" + part.replace(rest, pitch));
        check(TurnWindows.measure(held).quarters(1) == 0, "all staves must be free");
        check(TurnWindows.measure(parse(part.replace(rest, ""))).quarters(1) == 0, "no padding for pickups");
    }

    private static void automaticTurns(Numbering numbering) throws Exception {
        var rows = new java.util.ArrayList<Pagination.SystemBox>();
        var ink = new java.util.ArrayList<Scene.Ink>();
        for (int i = 0; i < 12; i++) {
            ink.add(new Scene.Line(4, 0, 96, 0, .1));
            rows.add(new Pagination.SystemBox(i, i + 1, false, 0, 10, 2, i, i + 1, 0, 0, 1, 0, 0));
        }
        // Four rows only fit by sacrificing both borders and most of the rule spacing.
        var sheet = new Paper(100, 58, 4, 4, 5, 5, 1.75, null, new Paper.VerticalSpacing(2, 2, 6, 32, 6, 2.5));
        var scene = new Scene(100, 144, ink, java.util.List.of());
        var pages = Pagination.fit(scene, rows, sheet, numbering);
        check(pages.size() == 4, "avoid repeatedly compressing automatic pages");
        for (var page : pages) {
            check(page.end() - page.first() == 3, "balance automatic systems across pages");
            var lines = page.scene().ink();
            check(((Scene.Line) lines.get(0)).y() == 7 && ((Scene.Line) lines.get(2)).y() == 41,
                    "reserve both page borders and equalize rule spacing");
        }
        var roomy = new Paper(100, 88, 4, 4, 5, 5, 1.75, null, sheet.spacing());
        var turns = Pagination.fit(scene, rows, roomy, numbering);
        check(turns.stream().map(page -> page.end() - page.first()).toList().equals(List.of(5, 4, 3)),
                "avoid leaving a sparse final page after two full pages");
        String note = "<measure><note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration><type>half</type></note></measure>";
        String pause = "<measure><note><rest/><duration>2</duration><type>half</type></note></measure>";
        var unbroken = TurnWindows.measure(parse(note.repeat(12)));
        check(unbroken.reward(1) == 0, "a playing turn must leave page balance unchanged");
        var windows = TurnWindows.measure(parse((note.repeat(3) + pause).repeat(3)));
        var quiet = Pagination.fit(scene, rows, roomy, numbering, SystemLayout.EMPTY, Pagination.Fill.SOURCE, windows);
        check(quiet.stream().map(Pagination.Page::end).toList().equals(List.of(4, 8, 12)),
                "prefer turns on rests when the page balance permits");
        var last = turns.get(2).scene().ink();
        check(((Scene.Line) last.get(1)).y() - ((Scene.Line) last.get(0)).y() == 22,
                "limit automatic spread to one extra allowance per gap");
        // Three systems fit only by losing every bit of the requested page borders.
        var shortSheet = new Paper(100, 48, 4, 4, 5, 5, 1.75, null, new Paper.VerticalSpacing(3, 3, 4, 32, 6, 2.5));
        var spread = Pagination.fit(scene, rows.subList(0, 6), shortSheet, numbering);
        check(spread.size() == 3 && spread.stream().allMatch(page -> page.end() - page.first() == 2),
                "preserve outer staff margins on repeated crowded pages");
    }

    private static void pageFill(Numbering numbering) {
        var rows = new java.util.ArrayList<Pagination.SystemBox>();
        var ink = new java.util.ArrayList<Scene.Ink>();
        for (int i = 0; i < 4; i++) {
            ink.add(new Scene.Line(4, 0, 96, 0, .1));
            rows.add(new Pagination.SystemBox(i, i + 1, i == 2, 0, 4, 2, i, i + 1, 0, 0, 1, 0, 0));
        }
        var scene = new Scene(100, 100, ink, java.util.List.of());
        var sheet = new Paper(100, 100, 4, 4, 5, 5, 1.75);
        var hints = new SystemLayout(java.util.Map.of(3, new SystemLayout.Insets(0, 0, null, 12.0)),
                java.util.Map.of());
        var pairs = new java.util.ArrayList<Pagination.SystemBox>();
        for (int i = 0; i < 4; i++)
            pairs.add(new Pagination.SystemBox(i, i + 1, i == 2, 0, 14, 2, i, i + 1, 0, 0, 2, 0, 0));
        var paired = Pagination.fit(scene, pairs, sheet, numbering);
        var interior = paired.get(0).scene().ink();
        var last = paired.get(1).scene().ink();
        check(((Scene.Line) interior.get(1)).y() == 12 + 14 + 32, "interior pair uses maximum system spread");
        check(((Scene.Line) last.get(1)).y() == 12 + 14 + 29.5, "final pair counts inner space once");
        for (var fill : Pagination.Fill.values()) {
            var pages = Pagination.fit(scene, rows, sheet, numbering, hints, fill);
            check(pages.size() == 2 && pages.get(1).first() == 2, "fill preserves page break");
            for (int i = 0; i < 2; i++) {
                double natural = i == 0 ? 8.5 : 12;
                double gap = switch (fill) {
                    case SOURCE -> 20.5;
                    case JUSTIFY, BALANCED -> 68;
                    case RAGGED -> natural;
                    case RAGGED_LAST -> i == 0 ? 68 : natural;
                };
                var lines = pages.get(i).scene().ink();
                check(((Scene.Line) lines.get(0)).y() == 12 && ((Scene.Line) lines.get(1)).y() == 16 + gap,
                        "page gap for " + fill + " on page " + (i + 1));
            }
        }

        // Three systems on page one and two on page two. Carry the rule gap,
        // even though the last page has enough room for a much larger gap.
        ink.add(new Scene.Line(4, 0, 96, 0, .1));
        rows.clear();
        for (int i = 0; i < 5; i++)
            rows.add(new Pagination.SystemBox(i, i + 1, i == 3, 0, 4, 2, i, i + 1, 0, 0, 1, 0, 0));
        var five = new Scene(100, 100, ink, List.of());
        var balanced = Pagination.fit(five, rows, sheet, numbering, SystemLayout.EMPTY, Pagination.Fill.BALANCED);
        check(balanced.size() == 2 && balanced.get(1).first() == 3, "retain short final page");
        for (var page : balanced)
            check(((Scene.Line) page.scene().ink().get(1)).y() == 48, "carry the preceding system gap");
        var single = Pagination.fit(five, rows.subList(0, 2), sheet, numbering, SystemLayout.EMPTY, Pagination.Fill.BALANCED);
        check(((Scene.Line) single.get(0).scene().ink().get(1)).y() == 24.5, "natural gap on single page");
    }

    private static void pageSpacing() throws Exception {
        String line = "<Measure><LayoutBreak><subtype>line</subtype></LayoutBreak>"
                + "<voice><Rest><durationType>measure</durationType></Rest></voice></Measure>";
        String xml = "<museScore><Score><Style><staffUpperBorder>9</staffUpperBorder>"
                + "<staffLowerBorder>11</staffLowerBorder><minSystemSpread>8</minSystemSpread>"
                + "<maxSystemSpread>12</maxSystemSpread><maxPageFillSpread>8</maxPageFillSpread></Style>"
                + "<Staff id='1'>" + line.repeat(3) + "</Staff></Score></museScore>";
        Score score = nativeScore(xml);
        Paper paper = score.paper();
        check(paper.spacing().lower() == 11 && paper.spacing().fill() == 8, "native spread settings");
        var notes = Layout.pages(score, paper).get(0).scene().anchors();
        check(Math.abs(notes.get(0).top() - paper.top() - 9) < 1e-6, "staff border inside top margin");
        for (int i = 1; i < notes.size(); i++)
            check(Math.abs(notes.get(i).top() - notes.get(i - 1).top() - 16) < 1e-6, "cap sparse system gaps");

        var tight = new Paper(100, 64, 4, 4, 4, 4, 1.75, null, paper.spacing());
        var page = Layout.pages(score, tight).get(0).scene();
        check(page.anchors().size() == 3 && Math.abs(page.anchors().get(2).top() + 4 + 11 - 60) < 1e-6,
                "leave the lower border when music fits");

        var narrow = new Paper(100, 48, 4, 4, 4, 4, 1.75, null, paper.spacing());
        var compact = Layout.pages(score, narrow).get(0).scene().anchors();
        check(compact.size() == 3 && compact.get(2).top() - compact.get(0).top() >= 24,
                "relax borders before shrinking requested system distances");
    }
}
