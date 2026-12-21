package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

final class TextLayoutTest {
    static void run() throws Exception {
        rehearsalLabels();
        rehearsalAppearance();
        expressions();
        textDecorations();
        textColors();
        textFamilies();
        pdfGlyphFallback();
        styledDirections();
        styledLyrics();
        musicXmlElisionGlyphs();
        nativeLyricSymbolSizing();
        lyricPlacement();
        authoredLyricPlacement();
        authoredLyricDashes();
        nativeStaffTextMetrics();
        nativeFontSizing();
        nativeLyricHorizontal();
        musicXmlLyricRelativeX();
        musicXmlLyricDefaultY();
        raggedLyricFootprint();
        musicXmlCrossBarLyrics();
        musicXmlUnforcedMelismas();
        musicXmlChordLyrics();
        nativeMelismaAppearance();
        nativeLegacyLyricFonts();
        nativeLyricVerseGaps();
        nativeMixedLyricVerseFonts();
        nativeSharedLyricVoices();
        nativeSharedTimedVerses();
        nativeCrossMeasureSharedTimedVerses();
        nativeSharedLyricHyphens();
        nativeLyricConnectionColors();
        nativeRestLyricsAndTimedAlignment();
        nativeUnforcedMelismaSpacing();
        nativeCrossBarMelismaSpacing();
        nativeMultilineLyrics();
        nativeImplicitHyphenAlignment();
        nativeLegacyMelisma();
        nativeMelismaFloor();
        nativeVerseOptics();
        nativeLyricFrames();
        nativeOpeningClefLyrics();
        nativeTextFrameGeometry();
        nativeTempoRehearsalSizing();
        nativeDynamicMusicFont();
        nativeCuePlacement();
        nativeDynamicClearance();
        xmlDynamicClearance();
        localLyricClearance();
    }

    private static void nativeTempoRehearsalSizing() throws Exception {
        String source = """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score>
                <Style><spatium>%s</spatium><smallStaffMag>0.7</smallStaffMag>
                  <tempoFontSpatiumDependent>%d</tempoFontSpatiumDependent>
                  <metronomeFontSpatiumDependent>%d</metronomeFontSpatiumDependent>
                  <rehearsalMarkFontSpatiumDependent>%d</rehearsalMarkFontSpatiumDependent>
                  <dynamicsFontSpatiumDependent>%d</dynamicsFontSpatiumDependent></Style>
                <Part><Staff id="1"><StaffType group="pitched"><small>%d</small></StaffType></Staff>
                <Instrument><longName>Solo</longName></Instrument></Part>
                <Staff id="1"><Measure><voice>
                  <Tempo><tempo>1.5</tempo><size>20</size><text><sym>metNoteQuarterUp</sym> = 90</text></Tempo>
                  <RehearsalMark><text>A</text></RehearsalMark>
                  <Dynamic><subtype>f</subtype></Dynamic>
                  <Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (double space : new double[]{1.25, 2.5}) for (int dependent : new int[]{0, 1})
            for (int small : new int[]{0, 1}) {
                var score = nativeScore(source.formatted(space, dependent, 1 - dependent, dependent, dependent, small));
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                double staff = scene.anchors().get(0).staffScale();
                double factor = dependent == 0 ? TextMetrics.nativePhysicalScale(score.paper().spaceMm(), staff) : 1 / staff;
                var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).toList();
                var tempo = labels.stream().filter(l -> l.mark() == Mark.TEMPO).findFirst().orElseThrow();
                var rehearsal = labels.stream().filter(l -> l.mark() == Mark.REHEARSAL).findFirst().orElseThrow();
                var dynamic = labels.stream().filter(l -> l.mark() == Mark.DYNAMIC).findFirst().orElseThrow();
                var beat = tempo.content().inline(SmuflGlyphs.find("metNoteQuarterUp").code());
                check(Math.abs(tempo.style().size() - 4 * factor) < 1e-8
                                && Math.abs(beat.verticalScale() - .758 * factor) < 1e-8,
                        "tempo text uses authored size and score/physical scope while beat glyph keeps its optical size: "
                                + space + "," + dependent + "," + small + " style=" + tempo.style().size()
                                + " beat=" + beat.verticalScale() + " factor=" + factor);
                check(Math.abs(rehearsal.style().size() - 2.8 * factor) < 1e-8
                                && Math.abs(rehearsal.style().enclosure().padding() - .5 / staff) < 1e-8
                                && Math.abs(rehearsal.style().enclosure().stroke() - .16 / staff) < 1e-8,
                        "rehearsal text honors physical scope while frame remains score-relative");
                check(dynamic.style().size() == TextStyle.standard(Mark.DYNAMIC).size(),
                        "authored dynamic glyph keeps its local staff size independently of text font dependency");
            }
    }

    private static void textColors() throws Exception {
        var score = parse("""
                <measure>
                  <direction><direction-type><words color="#FF0000">Red </words>
                    <words color="#800000FF">blue</words></direction-type></direction>
                  <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>
                    <type>quarter</type><lyric color="#008800"><text>Sing</text></lyric></note>
                </measure>
                """);
        String svg = Svg.render(Layout.engrave(score, 110), new byte[0]);
        check(svg.contains("fill:#ff0000") && svg.contains("fill:#0000ff")
                && svg.contains("opacity:0.501") && svg.contains("fill:#008800"), "authored text colors");
        var nativeScore = nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                <StaffText><color r="0" g="0" b="255"/><text>Blue</text></StaffText>
                <Chord><durationType>quarter</durationType><Note><pitch>60</pitch></Note>
                <Lyrics><color r="255" g="0" b="0"/><text>Sing</text></Lyrics></Chord>
                </voice></Measure></Staff></Score></museScore>
                """);
        String nativeSvg = Svg.render(Layout.engrave(nativeScore, 110), new byte[0]);
        check(nativeSvg.contains("fill:#0000ff") && nativeSvg.contains("fill:#ff0000"), "native text colors");
    }

    private static void rehearsalLabels() throws Exception {
        String direction = "<direction placement='%s'><direction-type>%s</direction-type></direction>";
        String rehearsal = direction.formatted("above", "<rehearsal>B</rehearsal>");
        String words = direction.formatted("above", "<words font-weight='bold'>B</words>");
        String rest = "<note><rest/><duration>1</duration><type>quarter</type></note>";
        for (String pair : new String[]{words + rehearsal, rehearsal + words}) {
            Score score = parse("<measure>" + pair + words.replace("above", "below")
                    + words.replace(">B<", ">B7<") + rest + words + rest + "</measure>");
            check(score.staves().get(0).get(0).directions().size() == 5, "retain original directions");
            var labels = Layout.engrave(score, 110).ink().stream().filter(Scene.Label.class::isInstance)
                    .map(Scene.Label.class::cast).toList();
            check(labels.size() == 4 && labels.stream().filter(l -> l.mark() == Mark.REHEARSAL).count() == 1
                    && labels.stream().filter(l -> l.mark() == Mark.WORDS && l.value().equals("B")).count() == 2
                    && labels.stream().anyMatch(l -> l.value().equals("B7")), "merge only coincident rehearsal text");
        }
    }

    private static void rehearsalAppearance() throws Exception {
        var source = """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score>
                <Style>%s</Style><Division>480</Division>
                <Part><Staff id="1"/><Instrument><longName>Solo</longName></Instrument></Part>
                <Staff id="1"><Measure><voice>
                <RehearsalMark><text>A</text>%s</RehearsalMark>
                <Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (String[] control : new String[][]{
                {"", "", "0", "-2.56"},
                {"", "<offset x='.4' y='-6'/><autoplace>0</autoplace>", ".4", "-6"},
                {"<rehearsalMarkPosAbove x='2' y='-6'/>", "<align>right,baseline</align>", "2", "-6"},
                {"", "<placement>below</placement>", "0", "8.90"}}) {
            var score = nativeScore(source.formatted(control[0], control[1]));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var rule = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(line -> line.role() == Scene.LineRole.STAFF).findFirst().orElseThrow();
            var label = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(item -> item.mark() == Mark.REHEARSAL).findFirst().orElseThrow();
            var frame = TextFrame.rehearsal(label.content(), label.style());
            check(label.style().size() == 2.8 && label.style().bold() && Math.abs(frame.width() - 3.42) < .10
                    && Math.abs(frame.height() - 3.24) < .08, "native rehearsal font and enclosure");
            check(Math.abs(label.x() + frame.width() / 2 - rule.x() - Double.parseDouble(control[2])) < .07
                    && Math.abs(label.y() - rule.y() - Double.parseDouble(control[3])) < .10,
                    "native rehearsal measure anchor and authored placement");
        }
        for (String weight : new String[]{"", " font-weight='bold'"}) {
            var score = parse("<measure><direction><direction-type><rehearsal" + weight
                    + ">A</rehearsal></direction-type></direction><note><rest/><duration>1</duration></note></measure>");
            var direction = score.staves().get(0).get(0).directions().get(0);
            var frame = TextFrame.rehearsal(direction.content(), direction.style());
            check(direction.style().size() == 2.8 && direction.style().bold() == !weight.isEmpty()
                    && Math.abs(frame.width() - (weight.isEmpty() ? 3.25 : 3.42)) < .10,
                    "XML rehearsal defaults and authored bold");
        }
    }

    private static void expressions() throws Exception {
        String pitch = "<pitch><step>%s</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>";
        String tenuto = "<notations><articulations><tenuto/></articulations></notations>";
        String chord = "<measure><note>" + pitch.formatted("C") + tenuto + "</note><note><chord/>"
                + pitch.formatted("E") + tenuto + "</note></measure>";
        for (String input : new String[]{chord, chord.replaceFirst(tenuto, "")}) {
            var marked = Layout.engrave(parse(input), 80);
            check(marked.ink().stream().filter(op -> op instanceof Scene.Glyph g
                    && (g.code() == 0xe4a4 || g.code() == 0xe4a5)).count() == 1,
                    "one tenuto for a chord regardless of which head carries it");
        }
        Score score = parse("""
                <measure><attributes><divisions>4</divisions></attributes>
                  <direction placement="above"><direction-type><words>A &amp; B &lt; C</words></direction-type></direction>
                  <direction><direction-type><dynamics><mf/></dynamics></direction-type></direction>
                  <direction print-object="no"><direction-type><words>hidden</words></direction-type></direction>
                  <direction><direction-type><wedge number="2" type="crescendo"/></direction-type>
                    <offset>2</offset></direction>
                  <note><rest/><duration>4</duration><type>quarter</type></note>
                  <note><rest/><duration>4</duration><type>quarter</type></note>
                </measure>
                <measure><print new-system="yes"/>
                  <note><rest/><duration>4</duration><type>quarter</type></note>
                  <direction><direction-type><wedge number="2" type="stop"/></direction-type></direction>
                </measure>
                """);
        Scene scene = Layout.engrave(score, 80);
        var wedges = scene.ink().stream().filter(Scene.Hairpin.class::isInstance)
                .map(Scene.Hairpin.class::cast).toList();
        check(wedges.size() == 2, "hairpin split");
        var a = scene.anchors();
        check(Math.abs(wedges.get(0).x() - (a.get(0).x() + a.get(1).x()) / 2 + .5) < 1e-6, "direction offset");
        check(wedges.get(0).leftGap() == 0 && wedges.get(0).rightGap() == wedges.get(1).rightGap()
                && wedges.get(1).leftGap() > 0 && wedges.get(1).rightGap() > wedges.get(1).leftGap(),
                "hairpin opening");
        String crescendo = """
                <measure>
                  <direction><direction-type><dynamics><mp/></dynamics><wedge type="crescendo"/></direction-type></direction>
                  <note><rest/><duration>1</duration><type>quarter</type></note>
                  %s
                  <direction><direction-type><wedge type="stop"/><dynamics><sfz/></dynamics></direction-type></direction>
                  <direction placement="above"><direction-type><dynamics><fp/></dynamics></direction-type></direction>
                  <note><rest/><duration>1</duration><type>quarter</type></note>
                </measure>
                """;
        var shortWedge = Layout.engrave(parse(crescendo.formatted("")), 100);
        var shortPin = shortWedge.ink().stream().filter(Scene.Hairpin.class::isInstance)
                .map(Scene.Hairpin.class::cast).findFirst().orElseThrow();
        check(shortWedge.ink().stream().noneMatch(op -> op instanceof Scene.Label l
                && l.mark() == Mark.DYNAMIC && shortPin.y() - l.y() < 1.6), "short wedge on separate row");
        var linked = Layout.engrave(parse(crescendo.formatted(
                "<note><rest/><duration>1</duration><type>quarter</type></note>")), 100);
        var wedge = linked.ink().stream().filter(Scene.Hairpin.class::isInstance)
                .map(Scene.Hairpin.class::cast).findFirst().orElseThrow();
        var signs = linked.ink().stream().filter(Scene.Label.class::isInstance)
                .map(Scene.Label.class::cast).filter(l -> l.mark() == Mark.DYNAMIC).toList();
        check(signs.size() == 3 && signs.get(1).value().equals("sfz"), "simultaneous dynamics on both sides");
        check(wedge.x() - signs.get(0).x() - DynamicGlyph.MP.right > .89
                && signs.get(1).x() + DynamicGlyph.SFZ.left - wedge.endX() > .89, "hairpin clears both signs");
        check(Math.abs(wedge.y() - signs.get(1).y() + .55) < 1e-6, "hairpin meets dynamic axis");
        String linkedSvg = Svg.render(linked, new byte[0]);
        check(linkedSvg.contains("&#" + 0xe539 + ";") && linkedSvg.contains("&#" + 0xe534 + ";"), "engraved sfz and fp");
        String stacked = "<direction placement='above'><direction-type><words>espr.</words>"
                + "</direction-type></direction>";
        String nativeText = "<museScore version='4.0'><Score><Staff id='1'><Measure><voice>"
                + "<StaffText><text><i>First<br/>Second</i></text></StaffText>"
                + "<Rest><durationType>quarter</durationType></Rest></voice></Measure></Staff></Score></museScore>";
        var nativeRoot = Xml.parse(new ByteArrayInputStream(nativeText.getBytes(StandardCharsets.UTF_8)));
        var words = parse("<measure>" + stacked.replace("espr.", "First\nSecond").replace("above", "below")
                + "<note><rest/><duration>1</duration><type>quarter</type></note></measure>");
        for (var example : new Score[]{words, MuseScore.read(nativeRoot, null)}) {
            var block = Layout.engrave(example, 80);
            var lines = block.ink().stream().filter(Scene.Label.class::isInstance)
                    .map(Scene.Label.class::cast).toList();
            check(lines.stream().map(Scene.Label::value).toList().equals(java.util.List.of("First", "Second"))
                    && lines.get(0).x() == lines.get(1).x() && lines.get(1).y() - lines.get(0).y() > 2,
                    "stack printed instructions in source order");
        }
        var dense = parse("<measure>" + stacked.repeat(6)
                + "<note><rest/><duration>1</duration><type>quarter</type></note></measure>");
        Regression.verify(dense);
        Scene expanded = Layout.engrave(dense, 80);
        check(expanded.anchors().get(0).top() > 10, "expand margin for stacked instructions");
        String svg = Svg.render(scene, new byte[0]);
        check(svg.contains("A &amp; B &lt; C") && !svg.contains("hidden"), "visible escaped words");
        check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Label l
                && l.mark() == Mark.DYNAMIC && l.y() > a.get(0).top() + 4), "dynamic below");
    }

    private static void textDecorations() throws Exception {
        var xml = parse("""
                <measure><direction><direction-type>
                  <words underline="2" overline="1" line-through="1">steady</words>
                </direction-type></direction><direction><direction-type>
                  <rehearsal underline="1">A</rehearsal>
                </direction-type></direction>
                <note><rest/><duration>4</duration><type>whole</type></note></measure>
                """);
        var page = Layout.pages(xml, Paper.A4).get(0).scene();
        var label = page.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.value().equals("steady")).findFirst().orElseThrow();
        var rules = new TextDecoration(2, 1, 1);
        check(label.style().decoration().equals(rules), "text decoration counts retained");
        check(label.content().scaled(2).runs().get(0).style().decoration().equals(rules), "scaled text decoration");
        String svg = Svg.render(page, new byte[0]);
        check(svg.contains("text-decoration-line:underline;text-decoration-style:double")
                && svg.contains("text-decoration-line:overline") && svg.contains("text-decoration-line:line-through"),
                "SVG text decoration lines");
        String nativeXml = """
                <museScore version="4.0"><Score><Staff id="1"><Measure><voice>
                  <StaffText><text><u>steady <s>now</s></u> plain</text></StaffText>
                  <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var nativeScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8))), null);
        var text = Layout.pages(nativeScore, Paper.A4).get(0).scene().ink().stream()
                .filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).findFirst().orElseThrow();
        var runs = text.content().runs();
        check(runs.size() == 3 && runs.get(0).style().decoration().underline() == 1
                && runs.get(1).style().decoration().equals(new TextDecoration(1, 0, 1))
                && runs.get(2).style().decoration().equals(TextDecoration.NONE), "nested native decorations");
        var creditsRoot = Xml.parse(new ByteArrayInputStream("""
                <score-partwise><credit><credit-type>title</credit-type>
                  <credit-words font-family="serif" underline="1">Decorated title</credit-words>
                </credit></score-partwise>
                """.getBytes(StandardCharsets.UTF_8)));
        var credit = Credits.musicXml(creditsRoot).get(0).content().runs().get(0).style();
        check(credit.decoration().underline() == 1 && credit.families().equals(java.util.List.of("serif")),
                "uniform credit retains explicit appearance");
    }

    private static void pdfGlyphFallback() {
        String text = "A♯△7/F♭𝄞";
        int flags = java.awt.Font.BOLD | java.awt.Font.ITALIC;
        var fallback = new java.awt.Font(java.awt.Font.MONOSPACED, flags, 1500);
        var last = new java.awt.Font(java.awt.Font.SERIF, flags, 1500);
        for (String family : List.of("Georgia", "Liberation Sans", "DejaVu Serif", "Arial", "monospace")) {
            var primary = new java.awt.Font(family, flags, 1500);
            if (!primary.getFamily().equalsIgnoreCase(family)) primary = fallback;
            var style = new TextStyle(true, true, 1.5).withFamilies(List.of(family, "monospace", "serif"));
            var value = new java.text.AttributedString("!" + text);
            PdfDrawing.assignFamilies(value, 1, new StyledText.Run(text, style));
            var it = value.getIterator();
            for (int i = 0; i < text.length();) {
                int cp = text.codePointAt(i);
                var expected = primary.canDisplay(cp) ? primary : fallback.canDisplay(cp) ? fallback
                        : last.canDisplay(cp) ? last : primary;
                for (int end = i + Character.charCount(cp); i < end; i++) {
                    it.setIndex(i + 1);
                    var actual = it.getAttribute(java.awt.font.TextAttribute.FONT);
                    check(expected.equals(actual), "PDF glyph fallback for " + family + " U+" + Integer.toHexString(cp));
                }
            }
        }
    }

    private static void textFamilies() throws Exception {
        var xml = parse("""
                <measure><direction><direction-type>
                  <words font-family="Courier New, monospace">steady</words>
                </direction-type></direction><direction><direction-type>
                  <rehearsal font-family="sans-serif">A</rehearsal>
                </direction-type></direction>
                <note><rest/><duration>4</duration><type>whole</type></note></measure>
                """);
        String nativeXml = """
                <museScore version="4.0"><Score><Staff id="1"><Measure><voice>
                  <StaffText><text><font face="Courier New, monospace"/>steady</text></StaffText>
                  <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var nativeScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8))), null);
        for (var score : new Score[]{xml, nativeScore}) {
            var page = Layout.pages(score, Paper.A4).get(0).scene();
            var text = page.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(label -> label.value().equals("steady")).findFirst().orElseThrow();
            var families = java.util.List.of("Courier New", "monospace");
            check(text.content().runs().get(0).style().families().equals(families), "font family fallback order");
            check(text.content().scaled(2).runs().get(0).style().families().equals(families),
                    "font family preserved through scaling");
            String svg = Svg.render(page, new byte[0]);
            check(svg.contains("font-family:&quot;Courier New&quot;,monospace,serif"), "SVG font fallback");
            if (score == xml) check(svg.contains("font-family:sans-serif,serif"), "framed text font retained");
        }
        check(TextFonts.parse("serif, malicious;fill:red, Sans-Serif").equals(java.util.List.of("serif", "sans-serif")),
                "unsafe font names rejected");
        var mono = new TextStyle(false, false, 2).withFamilies(java.util.List.of("monospace"));
        check(new StyledText.Run("WWW", mono).width() == new StyledText.Run("iii", mono).width(),
                "monospaced text reserves equal advances");
    }

    private static void styledDirections() throws Exception {
        String nativeXml = """
                <museScore version="4.0"><Score><Staff id="1"><Measure><voice>
                  <SystemText><text><b>Play </b><i><font size="15"/>softly<br/>  with</i> care</text></SystemText>
                  <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var root = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        var nativeScore = MuseScore.read(root, null);
        var xml = parse("""
                <measure><direction placement="below"><direction-type>
                  <words font-weight="bold">Play </words>
                  <words font-style="italic" font-size="15">softly&#10;  with</words><words> care</words>
                  <words default-x="120" font-weight="bold">Separate</words>
                </direction-type></direction>
                <note><rest/><duration>4</duration><type>whole</type></note></measure>
                """);
        for (var score : new Score[]{nativeScore, xml}) {
            var page = Layout.pages(score, Paper.A4).get(0).scene();
            var labels = page.ink().stream().filter(Scene.Label.class::isInstance)
                    .map(Scene.Label.class::cast).toList();
            check(labels.size() == (score == xml ? 3 : 2), "distinct positioned staff text");
            var first = labels.get(0);
            var second = labels.get(1);
            check(first.mark() == (score == xml ? Mark.WORDS : Mark.SYSTEM_TEXT)
                    && first.value().equals("Play softly") && second.value().equals("  with care"),
                    "mixed staff text keeps spacing across breaks");
            check(first.x() == second.x() && second.y() - first.y() >= 3.75
                    && (score == xml ? first.y() > page.anchors().get(0).top() + 4
                                     : second.y() < page.anchors().get(0).top()), "staff text block clearance");
            var runs = first.content().runs();
            check(runs.size() == 2 && runs.get(0).style().bold() && runs.get(1).style().italic()
                    && runs.get(1).style().size() == 3 && !second.content().runs().get(1).style().italic(),
                    "mixed sizes and nested emphasis survive pagination");
            String svg = Svg.render(page, new byte[0]);
            check(svg.contains("font:bold 1.8px serif'>Play </tspan>")
                    && svg.contains("font:italic 3.0px serif'>  with</tspan>"), "style continues across lines");
        }
    }

    private static void styledLyrics() throws Exception {
        var xml = parse("""
                <measure><note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration>
                  <type>whole</type>
                  <lyric><text font-weight="bold">  Day</text><elision/><text font-style="italic"
                    font-size="15">break &amp; dawn  </text></lyric>
                  <lyric number="2"><text font-size="8">Sky</text></lyric>
                </note></measure>
                """);
        String nativeXml = """
                <museScore><Score><Staff id="1"><Measure><voice><Chord><durationType>whole</durationType>
                  <Note><pitch>60</pitch><tpc>14</tpc></Note>
                  <Lyrics><text><b>Day</b>‿<i><font size="15"/>break &amp; dawn</i></text></Lyrics>
                  <Lyrics><no>1</no><text><font size="8"/>Sky</text></Lyrics>
                </Chord></voice></Measure></Staff></Score></museScore>
                """;
        var root = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        var nativeScore = MuseScore.read(root, null);
        var words = xml.staves().get(0).get(0).events().get(0).style().lyrics();
        check(words.equals(nativeScore.staves().get(0).get(0).events().get(0).style().lyrics()),
                "matching styled verses across formats");
        for (Score score : new Score[]{xml, nativeScore}) {
            var page = Layout.pages(score, Paper.A4).get(0).scene();
            var captions = page.ink().stream().filter(Scene.Caption.class::isInstance)
                    .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.LYRIC).toList();
            var first = captions.get(0);
            check(first.text().equals("Day‿break & dawn") && first.size() == 3
                    && first.content().runs().size() == 3 && first.x() == page.anchors().get(0).x(),
                    "single centered caption retains styled runs after pagination");
            check(captions.get(1).size() == 1.6 && captions.get(1).y() - first.y() > 2.5,
                    "verse clearance accounts for enlarged syllables");
            String svg = Svg.render(page, new byte[0]);
            check(svg.contains("font:bold 2.0px serif'>Day</tspan>")
                    && svg.contains("font:italic 3.0px serif'>break &amp; dawn</tspan>"), "styled SVG runs");
        }
    }

    private static void musicXmlElisionGlyphs() throws Exception {
        String[] elisions = {"<elision/>", "<elision> </elision>", "<elision>&#160;</elision>",
                "<elision>_</elision>", "<elision>&#8255;</elision>",
                "<elision smufl=\"lyricsElisionNarrow\"/>",
                "<elision smufl=\"lyricsElision\"/>",
                "<elision smufl=\"lyricsElisionWide\"/>",
                "<elision smufl=\"lyricsElisionWide\">_</elision>",
                "<elision smufl=\"lyricsUnknown\"/>",
                "<elision smufl=\"lyricsElisionWide\" color=\"#C02016\" font-size=\"14\"/>"};
        String[] expected = {"\u203f", " ", "\u00a0", "_", "\u203f", "\ue550", "\ue551", "\ue552",
                "_", "\u203f", "\ue552"};
        double previous = 0;
        for (int i = 0; i < elisions.length; i++) {
            var score = parse("""
                    <measure><note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type>
                    <lyric><text>one</text>%s<text>two</text></lyric></note></measure>
                    """.formatted(elisions[i]));
            var lyric = score.staves().get(0).get(0).events().get(0).style().lyrics().get(0);
            check(lyric.text().equals("one" + expected[i] + "two"), "authored MusicXML elision " + i);
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var label = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(caption -> caption.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
            if (i >= 5 && i <= 7 || i == 10) {
                var glyph = label.content().inlineAt(3);
                check(glyph != null && glyph.metrics().code() == expected[i].charAt(0),
                        "elision retains its SMuFL glyph through layout");
                if (i <= 7) {
                    check(glyph.width() > previous, "narrow, ordinary and wide elision widths increase");
                    previous = glyph.width();
                } else {
                    check(Math.abs(glyph.fontSize() - 2.8) < .001 && label.content().runs().get(1).style().argb() == 0xffc02016,
                            "authored elision color and text font size");
                    String svg = Svg.render(scene, new byte[0]);
                    check(svg.contains("font:2.8px music") && svg.contains("fill:#c02016") && svg.contains("&#58706;"),
                            "inline MusicXML elision glyph renders in the music font");
                }
            } else check(label.content().inlineAt(3) == null, "explicit ordinary elision has no music glyph context");
        }
    }

    private static void nativeLyricSymbolSizing() throws Exception {
        String[] glyphs = {"lyricsElisionNarrow", "lyricsElision", "lyricsElisionWide", "gClef",
                "dynamicForte", "csymAccidentalSharp"};
        double[] observedWidths = {.719, 1.010, 1.333, 1.084, 1.820, .737};
        for (int i = 0; i < glyphs.length; i++) {
            String source = """
                    <museScore version="4.70"><Score><Style><Spatium>1.75</Spatium>
                    <lyricsOddFontSize>20</lyricsOddFontSize><lyricsOddMusicalSymbolSize>10</lyricsOddMusicalSymbolSize>
                    <lyricsEvenFontSize>10</lyricsEvenFontSize><lyricsEvenMusicalSymbolSize>20</lyricsEvenMusicalSymbolSize>
                    </Style><Staff id="1"><Measure><voice><Chord><durationType>whole</durationType>
                    <Note><pitch>60</pitch><tpc>14</tpc></Note>
                    <Lyrics><text>one<sym>%s</sym>two</text></Lyrics>
                    <Lyrics><no>1</no><text>one<sym>%s</sym>two</text></Lyrics>
                    <Lyrics><no>2</no><musicSymbolSize>15</musicSymbolSize><text>one<sym>%s</sym>two</text></Lyrics>
                    </Chord></voice></Measure></Staff></Score></museScore>
                    """.formatted(glyphs[i], glyphs[i], glyphs[i]);
            var root = Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
            var score = MuseScore.read(root, null);
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(caption -> caption.role() == Credits.Role.LYRIC)
                    .sorted(java.util.Comparator.comparingDouble(Scene.Caption::y)).toList();
            check(labels.size() == 3, "three authored native music lyric verses");
            double[] factors = {1, 2, 1.5};
            for (int verse = 0; verse < labels.size(); verse++) {
                var glyph = labels.get(verse).content().inlineAt(3);
                check(glyph != null && SmuflGlyphs.name(glyph.metrics().code()).equals(glyphs[i]),
                        "native lyric retains its literal symbol");
                check(Math.abs(glyph.width() - observedWidths[i] * factors[verse]) < .005,
                        "native global and local lyric symbol sizes are independent of lyric text font");
            }
            String svg = Svg.render(scene, new byte[0]);
            check(svg.contains("px music") && svg.contains("one") && svg.contains("two"),
                    "literal lyric music and ordinary text share a rendered caption");
        }
    }

    private static void authoredLyricPlacement() throws Exception {
        String nativeChord = """
                <museScore version="4.70"><Score><Style>%s</Style><Staff id="1">
                <Measure><voice><Chord><durationType>quarter</durationType>%s
                <Note><pitch>64</pitch><tpc>18</tpc></Note></Chord></voice></Measure></Staff></Score></museScore>
                """;
        String below = "<Lyrics><placement>below</placement><text>Hello</text>%s</Lyrics>";
        var defaultScore = nativeScore(nativeChord.formatted("", below.formatted("")));
        var offsetScore = nativeScore(nativeChord.formatted("<lyricsPosBelow y='5'/>", below.formatted("")));
        var fixedScore = nativeScore(nativeChord.formatted("<lyricsMinTopDistance>3</lyricsMinTopDistance>",
                below.formatted("<offset x='0' y='1'/><autoplace>0</autoplace>")));
        check(Math.abs(lyricBaselines(defaultScore).get("Hello") - 7.062) < .25
                && Math.abs(lyricBaselines(offsetScore).get("Hello") - 9) < .05
                && Math.abs(lyricBaselines(fixedScore).get("Hello") - 8) < .05,
                "native lyric baseline, authored setting and fixed local clearance");
        String lyrics = "<Lyrics><placement>above</placement><text>First</text></Lyrics>"
                + "<Lyrics><no>1</no><placement>above</placement><text>Second</text></Lyrics>";
        var verses = nativeScore(nativeChord.formatted("<lyricsLineHeight>.7</lyricsLineHeight>", lyrics));
        var baselines = lyricBaselines(verses);
        check(Math.abs(baselines.get("Second") - baselines.get("First") - 1.694) < .05,
                "above-staff verses read from top to bottom with authored line height");
        var xml = parse("""
                <measure><note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration>
                <type>quarter</type><lyric default-y="-90" relative-y="-10"><text>Hello</text></lyric></note></measure>
                """);
        check(Math.abs(lyricBaselines(xml).get("Hello") - 10) < .05,
                "MusicXML absolute and relative lyric offsets");
    }

    private static void authoredLyricDashes() throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note>%s</Chord>";
        String first = chord.formatted("<Lyrics><syllabic>begin</syllabic><text>Hel</text></Lyrics>");
        String last = chord.formatted("<Lyrics><syllabic>end</syllabic><text>lo</text></Lyrics>");
        String notes = first + chord.formatted("").repeat(2) + last;
        String source = """
                <museScore version="4.70"><Score><Style>%s</Style><Staff id="1">
                <Measure><voice>%s</voice></Measure></Staff></Score></museScore>
                """;
        String style = "<lyricsDashMaxDistance>2</lyricsDashMaxDistance><lyricsDashMaxLength>1</lyricsDashMaxLength>"
                + "<lyricsDashLineThickness>.2</lyricsDashLineThickness><lyricsDashYposRatio>.8</lyricsDashYposRatio>"
                + "<lyricsDashPad>.3</lyricsDashPad>";
        var scene = Layout.pages(nativeScore(source.formatted(style + "<lyricsLimitDashCount>1</lyricsLimitDashCount>", notes)),
                Paper.LETTER).get(0).scene();
        var captions = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Caption c && c.role() == Credits.Role.LYRIC)
                .map(Scene.Caption.class::cast).toList();
        double baseline = captions.get(0).y();
        var dash = lyricDashLines(scene, baseline);
        check(dash.size() == 1 && Math.abs(dash.get(0).endX() - dash.get(0).x() - 1) < .01
                && Math.abs(dash.get(0).thickness() - .2) < .01
                && Math.abs(dash.get(0).y() - baseline + .752) < .01,
                "native dash length, count, stroke and vertical ratio are authored independently");
        var many = nativeScore(source.formatted(style + "<lyricsDashFirstAndLastGapAreHalf>0</lyricsDashFirstAndLastGapAreHalf>", notes));
        var manyScene = Layout.pages(many, many.paper()).get(0).scene();
        var words = Scene.leaves(manyScene.ink()).filter(op -> op instanceof Scene.Caption c && c.role() == Credits.Role.LYRIC)
                .map(Scene.Caption.class::cast).toList();
        var lines = lyricDashLines(manyScene, words.get(0).y());
        double span = words.get(1).x() - words.get(1).halfWidth() - words.get(0).x() - words.get(0).halfWidth() - .6;
        check(lines.size() == Math.max(1, (int) Math.ceil(span / 2) - 1),
                "full endpoint gaps reserve one interval more than the number of dashes");
    }

    private static List<Scene.Line> lyricDashLines(Scene scene, double baseline) {
        return Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line line && line.y() == line.endY()
                && Math.abs(line.y() - baseline + .752) < .01).map(Scene.Line.class::cast).toList();
    }

    private static void nativeStaffTextMetrics() throws Exception {
        var nativeScore = nativeScore("""
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>
                <staffTextFontSize>12</staffTextFontSize><staffTextFontStyle>3</staffTextFontStyle>
                <staffTextFontFace>serif</staffTextFontFace></Style><Staff id="1"><Measure><voice>
                <StaffText><text>Quietly</text></StaffText>
                <StaffText><text><font size="9"/>Gently</text></StaffText>
                <Chord><durationType>whole</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """);
        var words = nativeScore.staves().get(0).get(0).directions().stream().filter(d -> d.mark() == Mark.WORDS).toList();
        check(words.size() == 2 && words.get(0).style().size() == 2.4 && words.get(0).style().bold()
                && words.get(0).style().italic() && words.get(0).style().families().equals(List.of("serif"))
                && words.get(1).content().height(words.get(1).style().size()) == 1.8,
                "native staff text inherits its authored score font and inline size overrides");
        var marks = new Expressions();
        var ink = new java.util.ArrayList<Scene.Ink>();
        var style = new TextStyle(false, false, 2);
        marks.add(new Direction(Time.ZERO, Mark.WORDS, "Quietly and with care.", false, style), 12);
        marks.add(new Direction(Time.ZERO, Mark.WORDS, "Keep moving.", false, style), 34);
        marks.finish(ink, 0, 8, 60, 20, 4, 70);
        var labels = Scene.leaves(ink).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).toList();
        check(labels.size() == 2 && Math.abs(labels.get(0).y() - labels.get(1).y()) < .01,
                "proportional staff text does not reserve a false overlapping row");
    }

    private static void nativeFontSizing() throws Exception {
        String source = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style><Spatium>%s</Spatium>
                <staffTextFontSize>10</staffTextFontSize><systemTextFontSize>10</systemTextFontSize><lyricsOddFontSize>10</lyricsOddFontSize>
                <staffTextFontSpatiumDependent>%d</staffTextFontSpatiumDependent>
                <systemTextFontSpatiumDependent>%d</systemTextFontSpatiumDependent>
                <lyricsOddFontSpatiumDependent>%d</lyricsOddFontSpatiumDependent></Style>
                <Part><Staff id="1"><StaffType group="pitched"><mag>%s</mag></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice>
                <StaffText><fontSpatiumDependent>1</fontSpatiumDependent><text><b>Allegro</b> poco</text></StaffText>
                <SystemText><fontSpatiumDependent>1</fontSpatiumDependent><offset x="2" y="-6"/><text>Allegro</text></SystemText>
                <Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note>
                <Lyrics><fontSpatiumDependent>1</fontSpatiumDependent><text>Allegro</text></Lyrics>
                </Chord></voice></Measure></Staff></Score></museScore>
                """;
        double baseline = 0;
        for (int global : List.of(0, 1)) for (int local : List.of(0, 1)) {
            var score = nativeScore(source.formatted(2.2, global, global, global, .7)
                    .replace("<fontSpatiumDependent>1</fontSpatiumDependent>",
                            "<sizeIsSpatiumDependent>" + local + "</sizeIsSpatiumDependent>"));
            var bar = score.staves().get(0).get(0);
            var staff = bar.directions().stream().filter(d -> d.mark() == Mark.WORDS).findFirst().orElseThrow();
            var system = bar.directions().stream().filter(d -> d.mark() == Mark.SYSTEM_TEXT).findFirst().orElseThrow();
            var lyric = bar.events().get(0).style().lyrics().get(0);
            var scope = local == 0 ? StyledText.NativeScale.Scope.PHYSICAL : StyledText.NativeScale.Scope.STAFF;
            check(staff.content().nativeScale().scope() == scope && lyric.content().nativeScale().scope() == scope
                    && system.content().nativeScale().scope() == (local == 0 ? scope : StyledText.NativeScale.Scope.SCORE),
                    "native local sizeIsSpatiumDependent overrides the score style");
        }
        for (double[] control : new double[][]{{1.75, 1}, {1.2, 1}, {2.2, .7}}) {
            for (int dependent : List.of(0, 1)) {
                var score = nativeScore(source.formatted(control[0], dependent, dependent, dependent, control[1]));
                var bar = score.staves().get(0).get(0);
                var staff = bar.directions().stream().filter(d -> d.mark() == Mark.WORDS).findFirst().orElseThrow();
                var system = bar.directions().stream().filter(d -> d.mark() == Mark.SYSTEM_TEXT).findFirst().orElseThrow();
                var scope = dependent == 0 ? StyledText.NativeScale.Scope.PHYSICAL : StyledText.NativeScale.Scope.STAFF;
                check(staff.content().nativeScale().scope() == scope, "native staff text retains global font size scope");
                check(system.content().nativeScale().scope() == (dependent == 0 ? scope : StyledText.NativeScale.Scope.SCORE),
                        "native system text font size uses score spaces");
                double scale = score.systemLayout().staffSize(0, 0);
                var local = NativeTextSizing.atStaff(system, scale, score.paper().spaceMm());
                check(Math.abs(local.placement().staffY() - system.placement().staffY() / scale) < .001
                                && Math.abs(local.placement().x() - system.placement().x() / scale) < .001,
                        "native system text offsets use score spaces independently of font size");
                var lyric = bar.events().get(0).style().lyrics().get(0);
                check(lyric.content().nativeScale().scope() == scope, "native lyric retains global font size scope");
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                double paper = score.paper().spaceMm();
                var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).toList();
                var staffLabel = labels.stream().filter(l -> l.mark() == Mark.WORDS).findFirst().orElseThrow();
                var systemLabel = labels.stream().filter(l -> l.mark() == Mark.SYSTEM_TEXT).findFirst().orElseThrow();
                var lyricLabel = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                        .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
                double staffSize = staffLabel.content().height(staffLabel.style().size()) * scale * paper;
                double systemSize = systemLabel.content().height(systemLabel.style().size()) * scale * paper;
                double lyricSize = lyricLabel.size() * scale * paper;
                if (baseline == 0) baseline = staffSize;
                double staffExpected = dependent == 0 ? baseline : baseline * scale * paper / 1.75;
                double systemExpected = dependent == 0 ? baseline : baseline * paper / 1.75;
                check(Math.abs(staffSize - staffExpected) < .001 && Math.abs(lyricSize - staffExpected) < .001,
                        "staff text and lyrics preserve fixed physical size or follow actual staff magnification");
                check(Math.abs(systemSize - systemExpected) < .001, "system text preserves physical size or score staff spacing");
                if (dependent == 0) {
                    var reflow = Layout.pages(score, score.paper().withStaffHeightMm(8)).get(0).scene();
                    var reflowLabel = Scene.leaves(reflow.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                            .filter(l -> l.mark() == Mark.WORDS).findFirst().orElseThrow();
                    check(Math.abs(reflowLabel.content().height(reflowLabel.style().size()) * scale * 2 - baseline) < .001,
                            "fixed native text retains physical size on new paper");
                }
                check(staff.content().nativeScale().scope() == scope && lyric.content().nativeScale().scope() == scope,
                        "layout preserves immutable native source scope on repeated engraving");
            }
        }
    }

    private static void musicXmlLyricRelativeX() throws Exception {
        String source = """
                <measure number="1"><attributes><divisions>4</divisions></attributes>
                  <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>
                    <lyric relative-x="%d"><text>music</text></lyric></note>
                  <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>
                    <lyric><text>voice</text></lyric></note>
                </measure>
                """;
        for (int tenths : new int[] {-20, 0, 20, 50}) {
            var score = parse(source.formatted(tenths));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).toList();
            var first = labels.get(0);
            var second = labels.get(1);
            check(Math.abs(first.x() - scene.anchors().get(0).x() - tenths / 10.0) < .001,
                    "MusicXML lyric relative-x retains authored staff-space displacement");
            check(second.x() - first.x() >= first.halfWidth() + second.halfWidth() + .8,
                    "authored lyric offsets are included in horizontal underlay clearance");
        }
    }

    private static void musicXmlLyricDefaultY() throws Exception {
        String source = """
                <measure number="1"><attributes><divisions>4</divisions></attributes>
                  <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>
                    <lyric %s default-y="%d"><text>music</text></lyric></note>
                </measure>
                """;
        for (String placement : List.of("", "above", "below")) {
            for (int vertical : new int[] {-80, -20, 10, 50}) {
                var score = parse(source.formatted(placement.isEmpty() ? "" : "placement='" + placement + "'", vertical));
                var lyric = score.staves().get(0).get(0).events().get(0).style().lyrics().get(0);
                boolean above = placement.equals("above") || placement.isEmpty() && vertical > 0;
                check(lyric.above() == above, "MusicXML lyric infers omitted side from a positive default-y");
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                var caption = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                        .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
                double top = scene.anchors().get(0).top();
                check(above ? caption.y() < top : caption.y() > top + 4,
                        "authored lyric side and automatic ink clearance agree");
                if (placement.isEmpty() && Math.abs(vertical) >= 50)
                    check(Math.abs(caption.y() - top + vertical / 10.0) < .01,
                            "explicit lyric default-y retains its source tenths on the resolved side");
            }
        }
        String withRelative = """
                <measure number="1"><attributes><divisions>4</divisions></attributes>
                  <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>
                    <lyric %s><text>music</text></lyric></note>
                </measure>
                """;
        String[] positions = {"relative-y='20'", "relative-y='-20'", "default-y='-50' relative-y='100'",
                "default-y='-50' relative-y='20'", "default-y='50' relative-y='-100'",
                "default-y='50' relative-y='-20'", "default-y='50' relative-y='-50'",
                "default-y='0' relative-y='20'", "placement='below' relative-y='100'"};
        boolean[] sides = {true, false, true, false, false, true, false, true, false};
        for (int i = 0; i < positions.length; i++) {
            var score = parse(withRelative.formatted(positions[i]));
            var lyric = score.staves().get(0).get(0).events().get(0).style().lyrics().get(0);
            check(lyric.above() == sides[i], "omitted lyric placement follows the combined authored y coordinates");
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var caption = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
            double top = scene.anchors().get(0).top();
            check(sides[i] ? caption.y() < top : caption.y() > top + 4,
                    "combined source y and staff-side clearance agree");
        }
    }

    private static void raggedLyricFootprint() throws Exception {
        String xml = """
                <score-partwise version="4.0">
                  <part-list><score-part id="P1"><part-name>Voice</part-name></score-part></part-list>
                  <part id="P1"><measure number="1"><attributes><divisions>4</divisions>
                    <key><fifths>0</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time>
                    <clef><sign>G</sign><line>2</line></clef></attributes>%s%s%s%s
                  </measure></part>
                </score-partwise>
                """;
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>"
                + "<type>quarter</type>%s</note>";
        String longWord = note.formatted("<lyric><text>a long syllable</text></lyric>");
        String shortWord = note.formatted("<lyric><text>word</text></lyric>");
        String bare = note.formatted("");
        for (boolean dense : new boolean[] {false, true}) {
            String music = xml.formatted(longWord, dense ? longWord : bare, dense ? longWord : bare,
                    dense ? longWord : shortWord);
            var score = MusicXml.read(new ByteArrayInputStream(music.getBytes(StandardCharsets.UTF_8)));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var anchors = scene.anchors();
            for (int i = 1; i < anchors.size(); i++) {
                double gap = anchors.get(i).x() - anchors.get(i - 1).x();
                check(dense ? gap > 15 : gap > 3 && gap < 5,
                        "the final ragged score uses lyric clearance at the natural rhythmic scale");
            }
            var captions = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance)
                    .map(Scene.Caption.class::cast).filter(caption -> caption.role() == Credits.Role.LYRIC).toList();
            check(captions.size() == (dense ? 4 : 2), "ragged decision preserves every lyric");
            for (int i = 1; i < captions.size(); i++) {
                var a = captions.get(i - 1);
                var b = captions.get(i);
                check(b.x() - a.x() >= a.halfWidth() + b.halfWidth(),
                        "ragged score preserves optical word clearance");
            }
        }
    }

    private static void musicXmlCrossBarLyrics() throws Exception {
        String source = """
                <score-partwise version="4.0"><defaults><scaling><millimeters>7</millimeters><tenths>40</tenths></scaling>
                  <lyric-font font-family="FreeSerif" font-size="10"/>
                  <page-layout><page-height>1600</page-height><page-width>2000</page-width>
                    <page-margins type="both"><left-margin>100</left-margin><right-margin>100</right-margin>
                      <top-margin>100</top-margin><bottom-margin>100</bottom-margin></page-margins>
                  </page-layout>
                </defaults>
                <part-list><score-part id="P1"><part-name>Voice</part-name></score-part></part-list>
                <part id="P1"><measure number="1"><attributes><divisions>4</divisions><key><fifths>0</fifths></key>
                  <time><beats>4</beats><beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>
                  %s</measure><measure number="2">%s</measure></part></score-partwise>
                """;
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>quarter</type>%s</note>";
        String bare = note.formatted("");
        String first = bare.repeat(3) + note.formatted("<lyric><text>a long syllable</text></lyric>");
        for (int beat : new int[] {0, 2, 3}) {
            String second = bare.repeat(beat) + note.formatted("<lyric><text>voice</text></lyric>") + bare.repeat(3 - beat);
            var score = MusicXml.read(new ByteArrayInputStream(source.formatted(first, second).getBytes(StandardCharsets.UTF_8)));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            double gap = scene.anchors().get(4).x() - scene.anchors().get(3).x();
            check(beat == 0 ? gap > 8 : gap > 4 && gap < 6.5,
                    "ordinary XML syllables can overhang a barline when the following word has room");
            var captions = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance)
                    .map(Scene.Caption.class::cast).filter(caption -> caption.role() == Credits.Role.LYRIC).toList();
            check(captions.size() == 2 && captions.get(1).x() - captions.get(0).x()
                            >= captions.get(0).halfWidth() + captions.get(1).halfWidth() + .8,
                    "cross-bar spacing retains the full XML word clearance");
        }
    }

    private static void musicXmlUnforcedMelismas() throws Exception {
        String document = """
                <score-partwise version="4.0"><defaults><scaling><millimeters>7</millimeters><tenths>40</tenths></scaling>
                  <lyric-font font-family="FreeSerif" font-size="10"/>
                  <page-layout><page-height>1600</page-height><page-width>2000</page-width>
                    <page-margins type="both"><left-margin>100</left-margin><right-margin>100</right-margin>
                      <top-margin>100</top-margin><bottom-margin>100</bottom-margin></page-margins>
                  </page-layout>
                </defaults><part-list><score-part id="P1"><part-name>Voice</part-name></score-part></part-list>
                <part id="P1"><measure number="1"><attributes><divisions>4</divisions><key><fifths>0</fifths></key>
                  <time><beats>4</beats><beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>
                  %s</measure><measure number="2">%s</measure></part></score-partwise>
                """;
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>quarter</type>%s</note>";
        String bare = note.formatted("");
        String later = note.formatted("<lyric><text>voice</text></lyric>");
        for (String word : List.of("storms", "a long syllable")) {
            for (boolean crossBar : new boolean[] {false, true}) {
                double typedEnd = Double.NaN;
                for (boolean typed : new boolean[] {true, false}) {
                    String first = note.formatted("<lyric><text>" + word + "</text><extend"
                            + (typed ? " type='start'" : "") + "/></lyric>");
                    String middle = typed ? note.formatted("<lyric><extend type='continue'/></lyric>")
                            + note.formatted("<lyric><extend type='stop'/></lyric>") : bare.repeat(2);
                    String measureOne = crossBar ? bare.repeat(3) + first : first + middle + later;
                    String measureTwo = crossBar ? middle + later + bare : bare.repeat(4);
                    var score = MusicXml.read(new ByteArrayInputStream(document.formatted(measureOne, measureTwo)
                            .getBytes(StandardCharsets.UTF_8)));
                    var scene = Layout.pages(score, score.paper()).get(0).scene();
                    var anchors = scene.anchors();
                    double gap = crossBar ? anchors.get(4).x() - anchors.get(3).x()
                            : anchors.get(1).x() - anchors.get(0).x();
                    check(crossBar ? gap < 6.5 : gap > 3 && gap < 5,
                            "an unforced XML melisma preserves the rhythmic gaps beneath its syllable");
                    var line = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                            .filter(l -> l.role() == Scene.LineRole.PLAIN && l.x() < l.endX()).findFirst().orElseThrow();
                    if (typed) typedEnd = line.endX();
                    else check(Math.abs(line.endX() - typedEnd) < .02,
                            "legacy untyped XML extend reaches the same preceding sounding note as explicit endpoints");
                }
            }
        }
        for (boolean typed : new boolean[] {true, false}) {
            String first = note.formatted("<lyric><text>storms</text><extend"
                    + (typed ? " type='start'" : "") + "/></lyric>");
            for (int laterBeat : new int[] {0, 2}) {
                String measureTwo = "<print new-system='yes'/>" + bare.repeat(laterBeat) + later + bare.repeat(3 - laterBeat);
                var score = MusicXml.read(new ByteArrayInputStream(document.formatted(bare.repeat(3) + first, measureTwo)
                        .getBytes(StandardCharsets.UTF_8)));
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                var lines = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                        .filter(l -> l.role() == Scene.LineRole.PLAIN && l.x() < l.endX()).toList();
                if (laterBeat == 0) check(lines.isEmpty(), "an implicit XML extension does not run over a system turn with no intervening note");
                else {
                    double endpoint = scene.anchors().stream().filter(a -> a.bar() == 1 && a.index() == laterBeat - 1)
                            .findFirst().orElseThrow().x() + .55;
                    check(lines.size() == 2 && Math.abs(lines.get(1).endX() - endpoint) < .02,
                            "a carried implicit XML extension finishes on the last sounding note before the next syllable");
                }
            }
            var score = MusicXml.read(new ByteArrayInputStream(document.formatted(first + bare.repeat(3), bare.repeat(4))
                    .getBytes(StandardCharsets.UTF_8)));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            double endpoint = scene.anchors().get(scene.anchors().size() - 1).x() + .55;
            check(Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                            .anyMatch(l -> l.role() == Scene.LineRole.PLAIN && Math.abs(l.endX() - endpoint) < .02),
                    "an extension without a later lyric closes on the final sounding note");
        }
    }

    private static void musicXmlChordLyrics() throws Exception {
        String source = """
                <measure number="1"><attributes><divisions>4</divisions></attributes>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice>
                  <lyric number="1"><text>same</text></lyric></note>
                <note><chord/><pitch><step>E</step><octave>4</octave></pitch><duration>4</duration><voice>1</voice>
                  <lyric number="%d"><text>%s</text></lyric></note>
                <note><rest/><duration>12</duration><voice>1</voice></note>
                </measure>
                """;
        for (String word : List.of("same", "other")) {
            for (int verse : new int[] {1, 2}) {
                var score = parse(source.formatted(verse, word));
                check(score.staves().get(0).get(0).events().stream().mapToInt(e -> e.style().lyrics().size()).sum() == 2,
                        "the source model retains lyrics on both chord members");
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                var captions = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance)
                        .map(Scene.Caption.class::cast).filter(caption -> caption.role() == Credits.Role.LYRIC)
                        .sorted(java.util.Comparator.comparingDouble(Scene.Caption::y)).toList();
                boolean duplicate = word.equals("same") && verse == 1;
                check(captions.size() == (duplicate ? 1 : 2), "only identical chord-member lyrics are merged for printing");
                if (!duplicate)
                    check(captions.get(0).text().equals("same") && captions.get(1).y() - captions.get(0).y() > 2,
                            "different source words and numbered verses remain in readable authored row order");
            }
        }
        var above = parse(source.formatted(1, "other").replace("<lyric ", "<lyric placement='above' "));
        var page = Layout.pages(above, above.paper()).get(0).scene();
        var captions = Scene.leaves(page.ink()).filter(Scene.Caption.class::isInstance)
                .map(Scene.Caption.class::cast).filter(caption -> caption.role() == Credits.Role.LYRIC)
                .sorted(java.util.Comparator.comparingDouble(Scene.Caption::y).reversed()).toList();
        check(captions.get(0).text().equals("same") && captions.get(0).y() - captions.get(1).y() > 2,
                "the primary above-staff chord word stays closest to its source note");
    }

    private static void nativeLyricHorizontal() throws Exception {
        String measure = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>
                <lastSystemFillLimit>1</lastSystemFillLimit><Spatium>1.75</Spatium><lyricsMinDistance>%s</lyricsMinDistance>
                %s</Style><Part><Staff id="1"><StaffType group="pitched"><mag>%s</mag></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice>%s</voice></Measure></Staff></Score></museScore>
                """;
        String note = """
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note>
                <Lyrics>%s<text>%s</text></Lyrics></Chord>
                """;
        String dense = note.formatted("", "Longsingsyllable") + note.formatted("", "Continuationofsong")
                + note.formatted("", "Anotherlongword") + note.formatted("", "Ending");
        for (double gap : new double[]{.25, 1.25, 3}) {
            var score = nativeScore(measure.formatted(gap, "", 1, dense));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var captions = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).sorted(java.util.Comparator.comparingDouble(Scene.Caption::x)).toList();
            for (int i = 1; i < captions.size(); i++) {
                var a = captions.get(i - 1);
                var b = captions.get(i);
                double actual = b.x() - b.halfWidth() - a.x() - a.halfWidth();
                check(Math.abs(actual - gap) < .001,
                        "ragged native lyric line preserves local authored minimum without stretching earlier rhythmic gaps");
            }
        }
        for (double staff : new double[]{.7, 1, 1.3}) {
            var source = nativeScore(measure.formatted(.25, "<lyricsPlacement>0</lyricsPlacement>", staff,
                    note.formatted("<offset x='2' y='-4'/>", "Above")));
            var lyric = source.staves().get(0).get(0).events().get(0).style().lyrics().get(0);
            var resolved = lyric.atNativeStaff(staff, source.paper().spaceMm());
            check(lyric.above() && lyric.position().coordinates().scoreRelative(), "native lyric follows default placement and authored score offset");
            check(Math.abs(resolved.position().coordinates().x() * staff - 2) < .001
                            && Math.abs(resolved.position().coordinates().staffY() * staff + 4) < .001,
                    "native explicit lyric offset uses score-space coordinates");
            var styled = nativeScore(measure.formatted(.25,
                    "<lyricsPlacement>0</lyricsPlacement><lyricsPosBelow x='2' y='3'/>", staff,
                    note.formatted("<placement>below</placement>", "Below")));
            var local = styled.staves().get(0).get(0).events().get(0).style().lyrics().get(0);
            check(!local.above() && local.position().coordinates().x() == 4 && !local.position().coordinates().scoreRelative(),
                    "native local lyric placement overrides default and score style x offset follows local staff");
        }
        var shift = nativeScore(measure.formatted(.25, "", 1, note.formatted("<offset x='2' y='3'/>", "Shifted")));
        var scene = Layout.pages(shift, shift.paper()).get(0).scene();
        var lyricCaption = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
        check(Math.abs(lyricCaption.x() - scene.anchors().get(0).x() - 2) < .001,
                "native lyric horizontal offset reaches the engraved caption");
    }

    private static void nativeLegacyMelisma() throws Exception {
        String xml = """
                <museScore version="%s"><Score><Division>%d</Division><Staff><Measure><voice>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>
                  <Lyrics>%s<text>Ah</text></Lyrics></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note><Lyrics><text>end</text></Lyrics></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (String version : List.of("2.06", "3.01", "4.00", "4.50", "4.59", "4.60", "4.70")) {
            for (int division : new int[]{240, 480, 960}) {
                for (int beats : new int[]{1, 2}) {
                    String integer = "<ticks>" + 480 * beats + "</ticks>";
                    String fraction = "<ticks_f>" + beats + "/4</ticks_f>";
                    var old = nativeScore(xml.formatted(version, division, integer));
                    var modern = nativeScore(xml.formatted(version, division, fraction));
                    var a = old.staves().get(0).get(0).events().get(0).style().lyrics().get(0);
                    var b = modern.staves().get(0).get(0).events().get(0).style().lyrics().get(0);
                    check(b.span().equals(new Time(beats, 1)), "native fractional lyric duration");
                    if (Double.parseDouble(version) >= 4.60) check(a.span().equals(Time.ZERO), "modern lyrics ignore obsolete integer ticks");
                    else check(a.span().equals(b.span()), "legacy lyric ticks retain duration on the fixed native 480-quarter grid");
                }
            }
        }
    }

    private static void nativeMelismaFloor() throws Exception {
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>%s</Chord>";
        String xml = "<museScore version='4.70'><Score><Staff><Measure><voice>%s</voice></Measure></Staff></Score></museScore>";
        for (var fraction : List.of("1/8", "1/4", "3/8", "1/2", "5/8", "7/8", "1/1")) {
            String phrase = note.formatted("<Lyrics><ticks_f>" + fraction + "</ticks_f><text>Ah</text></Lyrics>")
                    + note.formatted("") + note.formatted("") + note.formatted("<Lyrics><text>end</text></Lyrics>");
            var score = nativeScore(xml.formatted(phrase));
            var scene = Layout.engrave(score, 100);
            var caption = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC && c.text().equals("Ah")).findFirst().orElseThrow();
            var lines = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(l -> l.role() == Scene.LineRole.PLAIN && l.x() < l.endX() && Math.abs(l.y() - caption.y() + .05) < .001).toList();
            int sung = Math.min(2, (int) Math.floor((double) MuseScore.fraction(fraction).numerator() / MuseScore.fraction(fraction).denominator()));
            if (sung == 0) check(lines.isEmpty(), "a fractional span before the next attack does not create a sung extension");
            else {
                check(lines.size() == 1, "one sustained native lyric line");
                var anchor = scene.anchors().get(sung);
                var event = score.staves().get(0).get(0).events().get(sung);
                check(Math.abs(lines.get(0).endX() - anchor.headX() - event.inkHeadRadius() * event.headScale()) < .001,
                        "native melisma ends at the last attack at or before its exact fractional target");
            }
        }
        String cross = "<museScore version='4.70'><Score><Staff><Measure><voice>%s</voice>"
                + "<LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>%s</voice></Measure></Staff></Score></museScore>";
        for (var pair : List.of(List.of("3/8", "1/4"), List.of("5/8", "1/2"), List.of("7/8", "3/4"))) {
            var pages = new java.util.ArrayList<String>();
            for (String fraction : pair) {
                String start = note.formatted("") + note.formatted("")
                        + note.formatted("<Lyrics><ticks_f>" + fraction + "</ticks_f><text>Ah</text></Lyrics>")
                        + note.formatted("");
                String finish = note.formatted("").repeat(3) + note.formatted("<Lyrics><text>end</text></Lyrics>");
                var score = nativeScore(cross.formatted(start, finish));
                pages.add(Layout.pages(score, score.paper()).stream().map(page -> Svg.render(page.scene(), new byte[0]))
                        .collect(java.util.stream.Collectors.joining()));
            }
            check(pages.get(0).equals(pages.get(1)),
                    "fractional native melisma endpoint uses preceding sung attack across a system break");
        }
    }

    private static void nativeImplicitHyphenAlignment() throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>%s</Chord>";
        String source = """
                <museScore version="4.70"><Score><Style><lyricsMelismaAlign>%s,baseline</lyricsMelismaAlign></Style>
                  <Staff id="1"><Measure><voice>%s%s%s%s</voice>%s</Measure></Staff></Score></museScore>
                """;
        String start = chord.formatted("<Lyrics><syllabic>begin</syllabic><text>music</text></Lyrics>");
        String end = chord.formatted("<Lyrics><syllabic>end</syllabic><text>word</text></Lyrics>");
        String bare = chord.formatted("");
        for (String align : List.of("left", "center", "right")) {
            for (boolean intervening : new boolean[] {false, true}) {
                var score = nativeScore(source.formatted(align, start, intervening ? bare : end,
                        intervening ? end : bare, bare, ""));
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                var caption = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                        .filter(c -> c.role() == Credits.Role.LYRIC && c.text().equals("music")).findFirst().orElseThrow();
                double x = caption.x() - scene.anchors().get(0).headX();
                double expected = intervening ? switch (align) {case "left" -> 2.065; case "right" -> -2.065; default -> 0;} : 0;
                check(Math.abs(x - expected) < .05,
                        "native hyphens sustained across unlabeled attacks honor the melisma alignment");
            }
        }
        String otherVoice = "<voice>" + bare + end + bare + bare + "</voice>";
        var poly = nativeScore(source.formatted("left", start, bare, end, bare, otherVoice));
        var rows = LyricLayout.forScore(poly).get(0);
        var first = poly.staves().get(0).get(0).events().get(0);
        check(!rows.implicitMelisma(0, first, first.style().lyrics().get(0)),
                "the matching next verse in another voice prevents a false implicit melisma alignment");
    }

    private static void nativeMultilineLyrics() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Style><lyricsLineHeight>1.5</lyricsLineHeight></Style>
                  <Staff id="1"><Measure><voice><Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>
                    <Lyrics><placement>%s</placement>%s<text>first%ssecond line</text></Lyrics>
                    %s</Chord></voice></Measure></Staff></Score></museScore>
                """;
        for (String separator : List.of("\n", "<br/>")) for (boolean above : new boolean[] {false, true}) {
            String placement = above ? "above" : "below";
            String frame = "<frameType>1</frameType><framePadding>.3</framePadding><frameWidth>.1</frameWidth>";
            var score = nativeScore(source.formatted(placement, frame, separator, ""));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var caption = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
            var geometry = caption.lyricFrame();
            check(geometry.lines().size() == 2 && Math.abs(geometry.width() - 10.872) < .12
                            && Math.abs(geometry.height() - 4.643) < .12,
                    "native lyric frames measure the widest line and the complete text block");
            String svg = Svg.render(scene, new byte[0]);
            var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
            var text = root.getElementsByTagName("text");
            double first = Double.NaN, second = Double.NaN, x = Double.NaN;
            for (int i = 0; i < text.getLength(); i++) {
                var node = (org.w3c.dom.Element) text.item(i);
                if (node.getTextContent().equals("first")) { first = Double.parseDouble(node.getAttribute("y")); x = Double.parseDouble(node.getAttribute("x")); }
                if (node.getTextContent().equals("second line")) {
                    second = Double.parseDouble(node.getAttribute("y"));
                    check(Math.abs(Double.parseDouble(node.getAttribute("x")) - x) < .001,
                            "multiline lyric runs share one center");
                }
            }
            check(Math.abs(second - first - 2.42) < .001,
                    "native multiline lyric baselines use their font spacing independently of verse spacing");
            String other = "<Lyrics><no>1</no><placement>" + placement + "</placement><text>third</text></Lyrics>";
            var pair = nativeScore(source.formatted(placement, "", separator, other));
            var paired = Layout.pages(pair, pair.paper()).get(0).scene();
            var labels = Scene.leaves(paired.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).toList();
            var block = labels.stream().filter(c -> Lyric.lines(c.content()).size() == 2).findFirst().orElseThrow();
            var single = labels.stream().filter(c -> c.text().equals("third")).findFirst().orElseThrow();
            var inkLast = NativeFrameMetrics.measure(Lyric.lines(block.content()).get(1), block.size());
            var inkSingle = NativeFrameMetrics.measure(single.content(), single.size());
            check(single.y() - inkSingle.rise() > block.y() + Lyric.lineStep(block.size()) + inkLast.drop() + .25,
                    "adjacent verses remain separated even beside a multiline lyric block");
        }
    }

    private static void nativeCrossBarMelismaSpacing() throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>%s</Chord>";
        String bare = chord.formatted("");
        String sung = chord.formatted("<Lyrics><ticks_f>1/4</ticks_f><text>a long syllable</text></Lyrics>");
        String next = chord.formatted("<Lyrics><text>will</text></Lyrics>");
        String source = """
                <museScore version="4.70"><Score><Style><lyricsMelismaForce>%d</lyricsMelismaForce><lastSystemFillLimit>1</lastSystemFillLimit></Style>
                  <Staff id="1"><Measure><voice>%s</voice>%s</Measure>
                  <Measure><voice>%s</voice></Measure></Staff></Score></museScore>
                """;
        for (int force : new int[] {0, 1}) {
            var score = nativeScore(source.formatted(force, bare.repeat(3) + sung, "", bare.repeat(3) + next));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var notes = scene.anchors();
            check(notes.get(4).x() - notes.get(3).x() < 6,
                    "a native sustained lyric may extend beneath notes in the next bar without forcing a large barline gap");
            var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).toList();
            check(labels.get(1).x() - labels.get(0).x() >= labels.get(1).halfWidth() + labels.get(0).halfWidth() + .24,
                    "cross-bar melismas retain their following lyric clearance");
            var broken = nativeScore(source.formatted(force, bare.repeat(3) + sung,
                    "<LayoutBreak><subtype>line</subtype></LayoutBreak>", bare.repeat(3) + next));
            var page = Layout.pages(broken, broken.paper()).get(0).scene();
            var first = Scene.leaves(page.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
            check(first.x() + first.halfWidth() <= page.width() - broken.paper().right() + .01,
                    "a native cross-bar lyric stays within its own system at an authored line break");
        }
        String word = chord.formatted("<Lyrics><syllabic>single</syllabic><text>a long syllable</text></Lyrics>");
        double[] barGaps = new double[2];
        for (int i = 0; i < barGaps.length; i++) {
            var score = nativeScore(source.formatted(0, bare.repeat(3) + word, "",
                    i == 0 ? next + bare.repeat(3) : bare.repeat(3) + next));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var notes = scene.anchors();
            barGaps[i] = notes.get(4).x() - notes.get(3).x();
            var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).toList();
            check(labels.get(1).x() - labels.get(0).x() >= labels.get(1).halfWidth() + labels.get(0).halfWidth() + .24,
                    "ordinary native words crossing a barline protect the next syllable without artificial barline clearance");
        }
        check(barGaps[0] > barGaps[1] + 2 && barGaps[1] < 6,
                "native barline spacing depends on the next lyric rather than the previous word's entire width");
    }

    private static void nativeUnforcedMelismaSpacing() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Style><lyricsMelismaForce>%d</lyricsMelismaForce></Style>
                <Staff id="1"><Measure><voice>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>
                    <Lyrics><ticks_f>1/4</ticks_f><text>storms</text></Lyrics></Chord>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>
                    <Lyrics><text>will</text></Lyrics></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (int force : new int[] {0, 1}) {
            var score = nativeScore(source.formatted(force));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var notes = scene.anchors();
            double firstGap = notes.get(1).x() - notes.get(0).x();
            double secondGap = notes.get(2).x() - notes.get(1).x();
            double expected = force == 0 ? 3.5 : 3.802;
            check(Math.abs(firstGap - expected) < .05 && Math.abs(secondGap - expected) < .05,
                    "native forced melisma reservation spans the written endpoint, never the first attack alone");
            var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).toList();
            check(labels.get(1).x() - labels.get(0).x() >= labels.get(0).halfWidth() + labels.get(1).halfWidth() + .24,
                    "native melismas protect the next lyric from overlap");
            var lines = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(line -> line.role() == Scene.LineRole.PLAIN && Math.abs(line.y() - line.endY()) < .001
                            && Math.abs(line.y() - labels.get(0).y() + .05) < .02).toList();
            check(force == 0 ? lines.isEmpty() : lines.size() == 1 && Math.abs(lines.get(0).endX() - lines.get(0).x() - 1) < .001,
                    "a forced native melisma prints its minimum stroke when the sung note is beneath the lyric");
        }
        var longerSpan = nativeScore(source.formatted(1).replace("<ticks_f>1/4</ticks_f>", "<ticks_f>1/2</ticks_f>"));
        var enough = Layout.pages(longerSpan, longerSpan.paper()).get(0).scene().anchors();
        for (int i = 1; i < enough.size(); i++)
            check(Math.abs(enough.get(i).x() - enough.get(i - 1).x() - 3.5) < .001,
                    "a forced native melisma with sufficient endpoint clearance retains the rhythmic spring");
        var longWord = nativeScore(source.formatted(0).replace("<text>storms</text>", "<text>a long syllable</text>"));
        var notes = Layout.pages(longWord, longWord.paper()).get(0).scene().anchors();
        for (int i = 1; i < notes.size(); i++)
            check(Math.abs(notes.get(i).x() - notes.get(i - 1).x() - 4.844) < .12,
                    "native lyric reserves distribute across the intervening rhythmic springs");
    }

    private static void nativeRestLyricsAndTimedAlignment() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Staff id="1"><Measure><voice>
                  <%s><durationType>quarter</durationType>%s
                    <Lyrics><ticks_f>%s</ticks_f><placement>below</placement><text>spoken</text></Lyrics></%s>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (String tag : List.of("Chord", "Rest")) for (String span : List.of("1/8", "1/4")) {
            var score = nativeScore(source.formatted(tag, tag.equals("Chord") ? "<Note><pitch>67</pitch></Note>" : "", span, tag));
            var event = score.staves().get(0).get(0).events().get(0);
            check(event.style().lyrics().size() == 1 && event.style().lyrics().get(0).extension() == Lyric.Extension.TIMED,
                    "native rest or pitched event retains its source lyric and raw timed span");
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var caption = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
            double advance = caption.x() - scene.anchors().get(0).headX();
            check(span.equals("1/8") ? Math.abs(advance) < .001 : advance > 1,
                    "native lyrics center sub-event spans and align meaningful melismas to the written event");
        }
        var poly = nativeScore("""
                <museScore version="4.70"><Score><Staff id="1"><Measure>
                  <voice><Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>
                    <Lyrics><ticks_f>1/2</ticks_f><text>spoken</text></Lyrics></Chord></voice>
                  <voice><Chord><durationType>quarter</durationType><Note><pitch>55</pitch></Note></Chord>
                    <Chord><durationType>quarter</durationType><Note><pitch>55</pitch></Note></Chord></voice>
                </Measure></Staff></Score></museScore>
                """);
        var voices = Layout.pages(poly, poly.paper()).get(0).scene();
        var word = Scene.leaves(voices.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
        var sung = voices.anchors().stream().filter(a -> !poly.staves().get(a.staff()).get(a.bar()).events().get(a.index())
                .style().lyrics().isEmpty()).findFirst().orElseThrow();
        check(Math.abs(word.x() - sung.x()) < .001, "another voice's later attacks cannot prolong a native lyric's melisma");
        String restDocument = """
                <museScore version="4.70"><Score><Style><createMultiMeasureRests>1</createMultiMeasureRests></Style>
                  <Staff id="1">%s</Staff></Score></museScore>
                """;
        String restMeasure = """
                <Measure><voice><Rest><durationType>measure</durationType><duration>1/1</duration>
                  <Lyrics>%s<text>spelled across silence</text></Lyrics>
                </Rest></voice></Measure>
                """;
        var score = nativeScore(restDocument.formatted(restMeasure.formatted("<ticks_f>1/1</ticks_f>")));
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var caption = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
        var anchor = scene.anchors().get(0);
        check(Math.abs(caption.x() - anchor.headX()) < .001 && Math.abs(anchor.headX() - anchor.x()) > 1,
                "a terminal measure-rest lyric centers on the rest without moving its playback onset");
        var many = nativeScore(restDocument.formatted(restMeasure.formatted("").repeat(5)));
        int labels = 0;
        for (var page : Layout.pages(many, many.paper())) {
            var row = Scene.leaves(page.scene().ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).toList();
            labels += row.size();
            for (int i = 0; i < row.size(); i++) for (int j = i + 1; j < row.size(); j++) {
                var a = row.get(i);
                var b = row.get(j);
                if (Math.abs(a.y() - b.y()) < .001)
                    check(Math.abs(a.x() - b.x()) >= a.halfWidth() + b.halfWidth() + .1,
                            "adjacent centered measure-rest lyrics retain word clearance");
            }
        }
        check(labels == 5, "native lyric-bearing measures never disappear into a multimeasure rest");
        var xml = parse("""
                <measure number="1"><attributes><divisions>4</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
                  <note><rest measure="yes"/><duration>16</duration><type>whole</type>
                    <lyric><text>spoken</text></lyric></note></measure>
                """);
        var xmlScene = Layout.pages(xml, xml.paper()).get(0).scene();
        var xmlLyric = Scene.leaves(xmlScene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
        check(Math.abs(xmlLyric.x() - xmlScene.anchors().get(0).headX()) < .001,
                "MusicXML measure-rest lyrics share the printed rest center");
    }

    private static void nativeLyricConnectionColors() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Style>%s</Style><Staff id="1"><Measure><voice>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>
                    <Lyrics>%s%s<text>one</text></Lyrics></Chord>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>
                    <Lyrics><color r="20" g="60" b="200" a="255"/><text>two</text></Lyrics></Chord>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String red = " r=\"205\" g=\"25\" b=\"30\" a=\"255\"/>";
        int expected = 0xffcd191e;
        for (String link : List.of("<syllabic>begin</syllabic>", "<ticks_f>1/4</ticks_f>")) {
            for (boolean local : new boolean[] {false, true}) {
                var score = nativeScore(source.formatted(local ? "" : "<lyricsOddColor" + red,
                        local ? "<color" + red : "", link));
                var lyric = score.staves().get(0).get(0).events().get(0).style().lyrics().get(0);
                check(lyric.atRowStaff(1, .7, 1.75).lineColor() == expected,
                        "native lyric line color survives local staff scaling");
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                long coloredLines = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                        .filter(line -> line.argb() == expected).count();
                check(coloredLines > 0, "native lyric dash and melisma inherit the originating lyric color");
            }
        }
        String xml = """
                <measure number="1"><attributes><divisions>4</divisions></attributes>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>
                    <lyric color="#CD191E"><syllabic>begin</syllabic><text>music</text></lyric></note>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration></note>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>
                    <lyric><syllabic>end</syllabic><text color="#143CC8">voice</text></lyric></note>
                </measure>
                """;
        var score = parse(xml);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        check(Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                        .anyMatch(line -> line.argb() == expected),
                "MusicXML lyric connections inherit the originating lyric object color");
        String melisma = """
                <measure number="1"><attributes><divisions>4</divisions></attributes>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>
                    <lyric color="#CD191E"><text>one</text><extend %s color="#143CC8"/></lyric></note>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration></note>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>
                    <lyric><extend type="stop"/></lyric></note>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>
                    <lyric><text>two</text></lyric></note>
                </measure>
                """;
        for (String type : List.of("type=\"start\"", "")) {
            var authored = parse(melisma.formatted(type));
            var page = Layout.pages(authored, authored.paper()).get(0).scene();
            check(Scene.leaves(page.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                            .anyMatch(line -> line.argb() == 0xff143cc8),
                    "MusicXML extend color overrides the lyric color for the melisma stroke");
            check(Scene.leaves(page.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                            .anyMatch(caption -> caption.text().equals("one") && caption.content().runs().get(0).style().argb() == expected),
                    "MusicXML extend color leaves the originating lyric text color intact");
        }
    }

    private static void nativeSharedLyricHyphens() throws Exception {
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>%d</pitch></Note>%s</Chord>";
        String source = """
                <museScore version="4.70"><Score><Staff id="1"><Measure>
                  <voice>%s%s%s%s</voice><voice>%s%s%s%s</voice>
                </Measure></Staff></Score></museScore>
                """;
        String first = note.formatted(67, "<Lyrics><syllabic>begin</syllabic><text>I</text></Lyrics>");
        String bare = note.formatted(67, ""), low = note.formatted(55, "");
        String own = note.formatted(67, "<Lyrics><syllabic>end</syllabic><text>own</text></Lyrics>");
        String other = note.formatted(55, "<Lyrics><syllabic>end</syllabic><text>word</text></Lyrics>");
        for (boolean sameVoiceFirst : new boolean[] {false, true}) {
            var score = nativeScore(source.formatted(first, bare, sameVoiceFirst ? own : bare, bare, low, low, low, other));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).toList();
            double y = labels.get(0).y();
            check(labels.stream().allMatch(c -> Math.abs(c.y() - y) < .001),
                    "untimed native hyphenated lyrics in alternating voices share a readable verse row");
            var rows = LyricLayout.forScore(score).get(0);
            var sung = score.staves().get(0).get(0).events().stream().filter(e -> !e.style().lyrics().isEmpty()).findFirst().orElseThrow();
            var raw = sung.style().lyrics().get(0);
            check(raw.hyphen() && rows.rendered(0, sung, raw).hyphen() == sameVoiceFirst,
                    "native lyric cross-voice transitions suppress only their own printed connector");
            long dashes = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(line -> line.role() == Scene.LineRole.PLAIN && Math.abs(line.y() - line.endY()) < .001
                                    && Math.abs(line.y() - y + .47) < .02 && Math.abs(line.thickness() - .1) < .02).count();
            check(sameVoiceFirst ? dashes > 0 : dashes == 0,
                    "same-voice native hyphens survive and false cross-voice dashes disappear");
        }
    }

    private static void nativeSharedLyricVoices() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Staff id="1"><Measure>
                  <voice><Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>
                    <Lyrics><text>music</text></Lyrics></Chord>
                    <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord>
                    <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>
                    <Lyrics><text>music</text></Lyrics></Chord>
                    <Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note></Chord></voice>
                  <voice><Chord><durationType>quarter</durationType><Note><pitch>55</pitch></Note>%s</Chord>
                    <Chord><durationType>quarter</durationType><Note><pitch>55</pitch></Note>%s</Chord>
                    <Chord><durationType>quarter</durationType><Note><pitch>55</pitch></Note></Chord>
                    <Chord><durationType>quarter</durationType><Note><pitch>55</pitch></Note>
                    <Lyrics><text>voice</text></Lyrics></Chord></voice>
                </Measure></Staff></Score></museScore>
                """;
        String syllable = "<Lyrics><text>voice</text></Lyrics>";
        for (boolean coincident : new boolean[] {false, true}) {
            var score = nativeScore(source.formatted(coincident ? syllable : "", coincident ? "" : syllable));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var captions = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).sorted(java.util.Comparator.comparingDouble(Scene.Caption::x)).toList();
            check(captions.size() == 4, "native polyphonic lyric labels survive engraving");
            if (coincident) {
                check(Math.abs(captions.get(0).y() - captions.get(1).y()) > 2,
                        "simultaneous source syllables remain on separate, readable rows");
            } else {
                for (int i = 1; i < captions.size(); i++) {
                    var previous = captions.get(i - 1);
                    var current = captions.get(i);
                    check(Math.abs(current.y() - previous.y()) < .01 && current.x() - previous.x()
                                    >= current.halfWidth() + previous.halfWidth() + .24,
                            "alternating native voices share the verse baseline and preserve the word gap");
                }
            }
        }
    }

    private static void nativeSharedTimedVerses() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Staff><Measure><voice>%s</voice><voice>%s</voice>
                </Measure></Staff></Score></museScore>
                """;
        String upper = "<Chord><durationType>quarter</durationType><Note><pitch>67</pitch></Note>%s</Chord>";
        String lower = "<Chord><durationType>quarter</durationType><Note><pitch>55</pitch></Note>%s</Chord>";
        for (int span : new int[] {1, 2}) {
            for (int otherBeat : new int[] {1, 2, 3}) {
                String first = upper.formatted("<Lyrics><text>Sing</text><ticks_f>" + span + "/4</ticks_f></Lyrics>")
                        + upper.formatted("").repeat(3);
                StringBuilder second = new StringBuilder();
                for (int beat = 0; beat < 4; beat++)
                    second.append(lower.formatted(beat == otherBeat ? "<Lyrics><text>word</text></Lyrics>" : ""));
                var score = nativeScore(source.formatted(first, second));
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                var captions = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance)
                        .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.LYRIC)
                        .sorted(java.util.Comparator.comparingDouble(Scene.Caption::x)).toList();
                check(captions.size() == 2, "timed alternating voices preserve both syllables");
                boolean shared = otherBeat > span;
                double difference = Math.abs(captions.get(0).y() - captions.get(1).y());
                check(shared ? difference < .01 : difference > 2,
                        "completed same-bar melismas share the verse row without colliding with another voice");
                if (shared && span == 2) {
                    var bar = score.staves().get(0).get(0);
                    String voice = bar.events().stream().filter(e -> e.style().lyrics().stream()
                            .anyMatch(l -> l.text().equals("Sing"))).findFirst().orElseThrow().voice();
                    double end = scene.anchors().stream().filter(a -> {
                        var event = bar.events().get(a.index());
                        return event.voice().equals(voice) && Math.abs(event.onset().quarters() - span) < .001;
                    }).mapToDouble(a -> a.headX() + bar.events().get(a.index()).inkHeadRadius()).max().orElseThrow();
                    check(Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                                    .anyMatch(l -> l.role() == Scene.LineRole.PLAIN && Math.abs(l.endX() - end) < .05
                                            && Math.abs(l.y() - captions.get(0).y()) < .2),
                            "shared lyric row terminates the melisma on its actual source voice");
                }
            }
        }
    }

    private static void nativeCrossMeasureSharedTimedVerses() throws Exception {
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>%d</pitch></Note>%s</Chord>";
        String high = note.formatted(67, ""), low = note.formatted(55, "");
        String first = "<Measure><voice>" + high.repeat(3)
                + note.formatted(67, "<Lyrics><text>Sing</text><ticks_f>1/2</ticks_f></Lyrics>")
                + "</voice><voice>" + low.repeat(4) + "</voice>%s</Measure>";
        String second = "<Measure><voice>" + high.repeat(4) + "</voice><voice>%s</voice></Measure>";
        String source = "<museScore version='4.70'><Score><Staff>%s%s</Staff></Score></museScore>";
        for (boolean writtenBreak : new boolean[] {false, true}) {
            for (boolean overlap : new boolean[] {false, true}) {
                int beat = overlap ? 1 : 2;
                String lower = low.repeat(beat) + note.formatted(55, "<Lyrics><text>word</text></Lyrics>")
                        + low.repeat(3 - beat);
                var score = nativeScore(source.formatted(first.formatted(writtenBreak
                        ? "<LayoutBreak><subtype>line</subtype></LayoutBreak>" : ""), second.formatted(lower)));
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                var captions = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance)
                        .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.LYRIC).toList();
                var sung = captions.stream().filter(c -> c.text().equals("Sing")).findFirst().orElseThrow();
                var later = captions.stream().filter(c -> c.text().equals("word")).findFirst().orElseThrow();
                if (!writtenBreak)
                    check(overlap ? Math.abs(sung.y() - later.y()) > 2 : Math.abs(sung.y() - later.y()) < .01,
                            "a timed lyric may share a verse across bars only after its source span resolves");
                String voice = score.staves().get(0).get(0).events().stream()
                        .filter(event -> !event.style().lyrics().isEmpty()).findFirst().orElseThrow().voice();
                var bar = score.staves().get(0).get(1);
                double endpoint = scene.anchors().stream().filter(a -> {
                            if (a.bar() != 1) return false;
                            var event = bar.events().get(a.index());
                            return event.voice().equals(voice) && Math.abs(event.onset().quarters() - 1) < .001;
                        }).mapToDouble(a -> a.headX() + bar.events().get(a.index()).inkHeadRadius()).max().orElseThrow();
                var line = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                        .filter(l -> l.role() == Scene.LineRole.PLAIN && Math.abs(l.endX() - endpoint) < .05)
                        .findFirst().orElseThrow();
                if (!overlap)
                    check(Math.abs(line.y() - later.y()) < .2,
                            "the carried melisma and later source voice share their printed baseline");
                else
                    check(Math.abs(line.y() - later.y()) > 2,
                            "overlapping timed source voices remain independent through a system turn");
            }
        }
    }

    private static void nativeMixedLyricVerseFonts() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Style><lyricsOddFontSize>%d</lyricsOddFontSize>
                  <lyricsEvenFontSize>%d</lyricsEvenFontSize></Style><Staff id="1"><Measure><voice>
                  <Chord><durationType>whole</durationType><Note><pitch>%d</pitch></Note>%s</Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String words = "<Lyrics><no>%d</no><text>music</text></Lyrics>";
        for (boolean largeOdd : new boolean[] {false, true}) {
            var score = nativeScore(source.formatted(largeOdd ? 16 : 10, largeOdd ? 10 : 16, 67,
                    words.formatted(0) + words.formatted(1)));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).sorted(java.util.Comparator.comparingDouble(Scene.Caption::y)).toList();
            var first = labels.get(0);
            var second = labels.get(1);
            var firstInk = NativeFrameMetrics.measure(first.content(), first.size());
            var secondInk = NativeFrameMetrics.measure(second.content(), second.size());
            double gap = second.y() - secondInk.rise() - first.y() - firstInk.drop();
            double top = second.y() - secondInk.rise() - scene.anchors().get(0).top();
            check(Math.abs(top - (largeOdd ? 9.199 : 8.561)) < .25 && gap > .75,
                    "native odd/even font heights set ordinal spacing and preserve visible clearance");
        }
        var overlapping = nativeScore(source.formatted(16, 10, 67, words.formatted(2) + words.formatted(3)));
        var scene = Layout.pages(overlapping, overlapping.paper()).get(0).scene();
        var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.LYRIC).sorted(java.util.Comparator.comparingDouble(Scene.Caption::y)).toList();
        check(labels.get(1).y() - NativeFrameMetrics.measure(labels.get(1).content(), labels.get(1).size()).rise()
                        > labels.get(0).y() + NativeFrameMetrics.measure(labels.get(0).content(), labels.get(0).size()).drop() + .25,
                "mixed native verse ordinals never squeeze overlapping lyrics together");
        double[] ledger = new double[2];
        for (int i = 0; i < ledger.length; i++) {
            var score = nativeScore(source.formatted(10, 10, 40, words.formatted(2 * i)));
            var low = Layout.pages(score, score.paper()).get(0).scene();
            var label = Scene.leaves(low.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
            ledger[i] = label.y() - low.anchors().get(0).top();
        }
        check(Math.abs(ledger[1] - ledger[0]) < .01, "leading empty native verses do not add excess to a ledger collision floor");
    }

    private static void nativeLyricVerseGaps() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Staff id="1"><Measure><voice>
                  <Chord><durationType>whole</durationType><Note><pitch>67</pitch></Note>%s</Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (boolean above : new boolean[] {false, true}) {
            String placement = above ? "above" : "below";
            String first = "<Lyrics><placement>" + placement + "</placement><text>one</text></Lyrics>";
            String third = "<Lyrics><placement>" + placement + "</placement><no>2</no><text>three</text></Lyrics>";
            var pairScore = nativeScore(source.formatted(first + third));
            var scene = Layout.pages(pairScore, pairScore.paper()).get(0).scene();
            var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).toList();
            check(labels.size() == 2 && Math.abs(Math.abs(labels.get(0).y() - labels.get(1).y()) - 4.84) < .01,
                    "native missing verse retains an empty row both above and below");
            var thirdScore = nativeScore(source.formatted(third));
            var single = Layout.pages(thirdScore, thirdScore.paper()).get(0).scene();
            var label = Scene.leaves(single.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
            var firstScore = nativeScore(source.formatted(first));
            var firstOnly = Layout.pages(firstScore, firstScore.paper()).get(0).scene();
            var other = Scene.leaves(firstOnly.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
            double delta = (label.y() - single.anchors().get(0).top()) - (other.y() - firstOnly.anchors().get(0).top());
            check(Math.abs(delta - (above ? 0 : 4.84)) < .03,
                    "a solitary native verse keeps its source ordinal below and anchors above");
        }
    }

    private static void nativeLegacyLyricFonts() throws Exception {
        String source = """
                <museScore version="2.06"><Score><Style>%s</Style><Staff id="1"><Measure>
                  <Chord><durationType>whole</durationType><Note><pitch>67</pitch></Note>
                    <Lyrics><text>voice</text></Lyrics><Lyrics><no>1</no><text>voice</text></Lyrics>
                  </Chord></Measure></Staff></Score></museScore>
                """;
        var defaults = nativeScore(source.formatted("")).staves().get(0).get(0).events().get(0).style().lyrics();
        check(defaults.stream().allMatch(lyric -> Math.abs(lyric.size() - 2.2) < .001),
                "legacy native lyrics retain the eleven-point default");
        String style = """
                <TextStyle><name>Lyrics Odd Lines</name><family>FreeSans</family><size>16</size>
                    <bold>1</bold><italic>1</italic><sizeIsSpatiumDependent>0</sizeIsSpatiumDependent></TextStyle>
                <TextStyle><name>Lyrics Even Lines</name><family>FreeSerif</family><size>12</size>
                    <sizeIsSpatiumDependent>1</sizeIsSpatiumDependent></TextStyle>
                """;
        var lyrics = nativeScore(source.formatted(style)).staves().get(0).get(0).events().get(0).style().lyrics();
        var odd = lyrics.get(0);
        var even = lyrics.get(1);
        var face = odd.content().runs().get(0).style();
        check(face.families().get(0).equals("FreeSans") && face.bold() && face.italic()
                        && Math.abs(odd.size() - 3.2) < .001 && Math.abs(even.size() - 2.4) < .001,
                "legacy named odd and even lyric styles retain independent typography");
        check(Math.abs(odd.atNativeStaff(.7, 1.75).size() * .7 - 3.2) < .001
                        && Math.abs(even.atNativeStaff(.7, 1.75).size() - 2.4) < .001,
                "legacy named lyric styles retain their authored physical/staff dependence");
    }

    private static void nativeMelismaAppearance() throws Exception {
        String xml = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>
                <Spatium>1.75</Spatium><lastSystemFillLimit>1</lastSystemFillLimit>%s</Style>
                <Part><Staff id="1"><StaffType group="pitched"><mag>%s</mag></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice>%s</voice></Measure></Staff></Score></museScore>
                """;
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note>%s</Chord>";
        String phrase = note.formatted("<Lyrics><ticks_f>1/2</ticks_f><text>Ah</text></Lyrics>")
                + note.formatted("") + note.formatted("") + note.formatted("<Lyrics><text>end</text></Lyrics>");
        for (String align : List.of("left", "center", "right")) {
            String style = "<lyricsMelismaAlign>" + align + ",baseline</lyricsMelismaAlign>"
                    + "<lyricsMelismaPad>.4</lyricsMelismaPad><lyricsLineThickness>.25</lyricsLineThickness>";
            var score = nativeScore(xml.formatted(style, 1, phrase));
            var source = score.staves().get(0).get(0).events().get(0);
            var lyric = source.style().lyrics().get(0);
            double radius = source.inkHeadRadius() * source.headScale();
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var caption = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC && c.text().equals("Ah")).findFirst().orElseThrow();
            var line = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(l -> Math.abs(l.thickness() - .25) < .001 && l.x() < l.endX()).findFirst().orElseThrow();
            double expected = switch (align) {
                case "left" -> lyric.halfWidth() - radius;
                case "right" -> radius - lyric.halfWidth();
                default -> 0;
            };
            check(Math.abs(caption.x() - scene.anchors().get(0).x() - expected) < .001,
                    "native sustained syllable aligns to the notehead by authored melisma alignment");
            check(Math.abs(line.x() - caption.x() - caption.halfWidth() - .4) < .001
                            && Math.abs(line.y() - caption.y() + .125) < .001,
                    "native sustained lyric line uses authored gap, thickness and half-stroke baseline");
            var compact = nativeScore(xml.formatted(style, .7, phrase));
            var scaled = compact.staves().get(0).get(0).events().get(0).style().lyrics().get(0).atNativeStaff(.7, 1.75);
            check(Math.abs(scaled.melisma().padding() * .7 - .4) < .001 && scaled.melisma().thickness() == .25,
                    "native melisma padding follows score spaces while line thickness follows the staff");
        }
        String dense = note.formatted("<Lyrics><ticks_f>1/4</ticks_f><text>Allegro</text></Lyrics>")
                + note.formatted("<Lyrics><text>continuation</text></Lyrics>") + note.formatted("") + note.formatted("");
        var forced = nativeScore(xml.formatted("<lyricsMelismaForce>1</lyricsMelismaForce><lyricsMelismaMinLength>4</lyricsMelismaMinLength>",
                1, dense));
        var scene = Layout.pages(forced, forced.paper()).get(0).scene();
        var captions = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.LYRIC).sorted(java.util.Comparator.comparingDouble(Scene.Caption::x)).toList();
        check(captions.get(1).x() - captions.get(1).halfWidth() - captions.get(0).x() - captions.get(0).halfWidth() >= 4.4 - .001,
                "forced native melisma reserves its minimum length and both paddings");
    }

    private static void nativeVerseOptics() throws Exception {
        String xml = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>
                <lyricsAlignVerseNumber>%d</lyricsAlignVerseNumber>%s</Style>
                <Staff><Measure><voice><Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note>
                <Lyrics>%s<text>%s</text></Lyrics></Chord></voice></Measure></Staff></Score></museScore>
                """;
        record Control(String text, int prefix, int suffix, boolean numbered) {}
        for (var control : List.of(new Control("1. Allegro", 3, 0, true), new Control("12. Allegro", 4, 0, true),
                new Control("1Allegro", 1, 0, true), new Control("(1) Allegro", 4, 0, false),
                new Control("Allegro 1.", 0, 3, false), new Control("Allegro...", 0, 3, false),
                new Control("(Allegro)", 1, 1, false), new Control("I. Allegro", 0, 0, false),
                new Control("1.", 0, 0, false))) {
            for (int enabled : List.of(0, 1)) {
                var score = nativeScore(xml.formatted(enabled, "", "", control.text()));
                var event = score.staves().get(0).get(0).events().get(0);
                var lyric = event.style().lyrics().get(0);
                double radius = event.inkHeadRadius() * event.headScale();
                double prefix = Lyric.boundaryWidth(lyric.content().slice(0, control.prefix()));
                double suffix = Lyric.boundaryWidth(lyric.content().slice(lyric.text().length() - control.suffix(), lyric.text().length()));
                double expected = enabled == 0 ? 0 : (suffix - prefix) / 2
                        + (control.numbered() ? lyric.textHalfWidth(lyric.content().slice(control.prefix(), lyric.text().length() - control.suffix())) - radius : 0);
                check(Math.abs(lyric.centerOffset(0, radius) - expected) < .001,
                        "native lyric alignment centers the printed syllable while a verse-number prefix aligns left");
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                var caption = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                        .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
                check(Math.abs(caption.x() - scene.anchors().get(0).x() - expected) < .001,
                        "native optical syllable alignment reaches the printed caption");
            }
        }
        for (String align : List.of("left", "center", "right")) {
            var score = nativeScore(xml.formatted(1, "<lyricsMelismaAlign>" + align + ",baseline</lyricsMelismaAlign>",
                    "<ticks_f>1/4</ticks_f>", "1. Ah"));
            var event = score.staves().get(0).get(0).events().get(0);
            var lyric = event.style().lyrics().get(0);
            double radius = event.inkHeadRadius() * event.headScale();
            double prefix = Lyric.boundaryWidth(lyric.content().slice(0, 3));
            double expected = switch (align) {
                case "left" -> lyric.textHalfWidth(lyric.content().slice(3, lyric.text().length())) - radius - prefix / 2;
                case "right" -> radius - lyric.halfWidth();
                default -> -prefix / 2;
            };
            check(Math.abs(lyric.centerOffset(0, radius) - expected) < .001,
                    "native verse prefix optical alignment preserves authored sustained-syllable alignment");
        }
    }

    private static void nativeOpeningClefLyrics() throws Exception {
        String xml = """
                <museScore version="4.70"><Score><Style><Spatium>1.75</Spatium><lastSystemFillLimit>1</lastSystemFillLimit>
                <lyricsMinTopDistance>%s</lyricsMinTopDistance></Style>
                <Part><Staff id="1"><StaffType group="pitched"><name>stdNormal</name></StaffType></Staff>
                <trackName>Violin</trackName><Instrument><longName>Violin</longName></Instrument></Part>
                <Staff id="1"><Measure><voice><Chord><durationType>whole</durationType>
                <Lyrics><placement>%s</placement><text>through</text></Lyrics><Note><pitch>67</pitch></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """;
        for (double gap : new double[]{.75, 1, 1.5, 2}) {
            for (String side : List.of("above", "below")) {
                var score = nativeScore(xml.formatted(gap, side));
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                var caption = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                        .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
                double baseline = caption.y() - scene.anchors().get(0).top();
                double expected = side.equals("above") ? -(gap + 1.472) : gap + 7.016;
                check(Math.abs(baseline - expected) < .10,
                        "native lyric overlapping opening clef follows optical clearance instead of the bare staff");
            }
        }
    }

    private static void nativeLyricFrames() throws Exception {
        String xml = """
                <museScore version="4.70"><Score><Style><Spatium>1.75</Spatium>
                  <lyricsOddFrameType>1</lyricsOddFrameType><lyricsOddFramePadding>.5</lyricsOddFramePadding>
                  <lyricsOddFrameWidth>.2</lyricsOddFrameWidth><lyricsOddFrameRound>.5</lyricsOddFrameRound>
                  <lyricsOddFontSpatiumDependent>0</lyricsOddFontSpatiumDependent>
                  <lyricsOddFrameFgColor r="40" g="90" b="180" a="255"/>
                  <lyricsOddFrameBgColor r="250" g="200" b="45" a="128"/>
                </Style><Part><Staff id="1"><StaffType group="pitched"><mag>.7</mag></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice>
                  <Chord><durationType>half</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note>
                    <Lyrics><text>Allegro</text></Lyrics></Chord>
                  <Chord><durationType>half</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note>
                    <Lyrics><frameType>2</frameType><frameFgColor r="180" g="30" b="50" a="255"/>
                    <frameBgColor r="40" g="180" b="80" a="200"/><text>Allegro</text></Lyrics></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var source = nativeScore(xml);
        var first = source.staves().get(0).get(0).events().get(0).style().lyrics().get(0).atNativeStaff(.7, 1.75);
        check(first.position().enclosure().equals(new Enclosure(Enclosure.Shape.RECTANGLE, .5, .2, .5, 0xff285ab4, 0x80fac82d).withNativeGeometry())
                        && Math.abs(Lyric.frameStroke(first.content(), first.position().enclosure()) * .7 - .2) < .001
                        && Math.abs(first.renderEnclosure().roundness() * .7 - .5) < .001,
                "native lyric frame preserves authored colors and physical stroke");
        var reference = new Enclosure(Enclosure.Shape.RECTANGLE, .5, .2, 0);
        for (var control : List.of("Allegro", "I", "music", "finding", "WIDE", "through", "“sing”")) {
            var rect = Lyric.frame(new StyledText(control), Lyric.SIZE, reference);
            var circle = Lyric.frame(new StyledText(control), Lyric.SIZE, new Enclosure(Enclosure.Shape.CIRCLE, .5, .2, 0));
            check(rect.width() + .001 >= rect.height() && Math.abs(circle.width() - rect.width()) < .001
                            && Math.abs(circle.height() - circle.width()) < .001,
                    "native circular lyric frame uses the rectangular ink diameter");
            if (control.equals("Allegro")) check(Math.abs(rect.width() - 7.935) < .12 && Math.abs(rect.height() - 3.110) < .06,
                    "native default lyric optical metrics follow measured word ink");
            if (control.equals("I")) check(Math.abs(rect.width() - 2.663) < .1 && Math.abs(rect.width() - rect.height()) < .01,
                    "narrow native rectangular lyrics reserve at least their frame height");
        }
        var timed = source.staves().get(0).get(0).events().get(0).style().lyrics().get(0).atRowStaff(1, .7, 1.75);
        check(Math.abs(timed.position().renderEnclosure().padding() - .35) < .001
                        && Math.abs(Lyric.frameStroke(timed.content(), timed.position().enclosure()) - .2) < .001
                        && Math.abs(timed.renderEnclosure().roundness() - .5) < .001
                        && timed.position().opticalVerseAlign(),
                "timed-sized lyric keeps local frame geometry, physical stroke, and optical verse behavior");
        var scene = Layout.pages(source, source.paper()).get(0).scene();
        var captions = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.LYRIC).sorted(java.util.Comparator.comparingDouble(Scene.Caption::x)).toList();
        check(captions.size() == 2 && captions.get(0).enclosure().shape() == Enclosure.Shape.RECTANGLE
                        && captions.get(1).enclosure().shape() == Enclosure.Shape.CIRCLE
                        && captions.get(1).enclosure().foreground() == 0xffb41e32
                        && captions.get(1).enclosure().background() == 0xc828b450,
                "native lyric caption retains global and local enclosure appearance");
        for (var caption : captions) {
            var local = (Scene.Caption) new StaffCoordinates(0, 0, .6).ink(caption);
            check(Math.abs(local.halfWidth() - caption.halfWidth() * .6) < .001
                            && Math.abs(local.frameStroke() - caption.frameStroke() * .6) < .001
                            && Math.abs(local.lyricFrame().width() - caption.lyricFrame().width() * .6) < .001,
                    "timed caption transforms retain frame and measured geometry");
            check(caption.halfWidth() > Lyric.halfWidth(caption.content())
                            && caption.lyricFrame().width() >= 2 * Lyric.halfWidth(caption.content()) + 1.2 - .001,
                    "native lyric frame increases measured ink and spacing");
        }
        String svg = Svg.render(scene, new byte[0]).toLowerCase(java.util.Locale.ROOT);
        check(svg.contains("#285ab4") && svg.contains("#fac82d") && svg.contains("#b41e32") && svg.contains("#28b450"),
                "native lyric frame fill and stroke reach the renderer");
    }

    private static void nativeTextFrameGeometry() throws Exception {
        String xml = """
                <museScore version="4.70"><Score><Style><Spatium>1.75</Spatium>
                  <staffTextFontSize>10</staffTextFontSize><staffTextFontSpatiumDependent>0</staffTextFontSpatiumDependent>
                  <staffTextFrameType>1</staffTextFrameType><staffTextFramePadding>.5</staffTextFramePadding>
                  <staffTextFrameWidth>.2</staffTextFrameWidth><staffTextFrameRound>.5</staffTextFrameRound>
                  <staffTextFrameFgColor r="40" g="90" b="180" a="255"/>
                </Style><Part><Staff id="1"><StaffType group="pitched"><mag>.7</mag></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice><StaffText><text>Allegro</text></StaffText>
                  <Chord><durationType>whole</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var source = nativeScore(xml);
        var direction = source.staves().get(0).get(0).directions().get(0);
        check(direction.style().enclosure().nativeGeometry() && direction.style().enclosure().roundness() == .5
                        && direction.style().enclosure().foreground() == 0xff285ab4,
                "native ordinary staff text inherits global frame shape, radius and color");
        var resolved = NativeTextSizing.atStaff(direction, .7, 1.75);
        check(Math.abs(resolved.style().enclosure().roundness() * .7 - .5) < .001,
                "native fixed-size text uses a physical corner radius");
        var scene = Layout.pages(source, source.paper()).get(0).scene();
        var label = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == Mark.WORDS).findFirst().orElseThrow();
        check(label.style().enclosure().visible() && Math.abs(label.style().enclosure().roundness() * .7 - .5) < .001,
                "native styled frame reaches the scene at its resolved radius");
        var frame = TextFrame.measure(label.content(), label.style());
        check(frame.width() > frame.height(), "native staff word frames retain their horizontal ink");
    }

    private static void nativeDynamicMusicFont() throws Exception {
        String source = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>%s</Style>
                <Staff id="1"><Measure><voice><Dynamic><subtype>mf</subtype></Dynamic>
                <Chord><durationType>whole</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String override = "<musicalSymbolFont>Leland</musicalSymbolFont><dynamicsOverrideFont>1</dynamicsOverrideFont>"
                + "<dynamicsFont>Bravura</dynamicsFont>";
        var leland = nativeScore(source.formatted(""));
        var bravura = nativeScore(source.formatted(override));
        var defaultMark = leland.staves().get(0).get(0).directions().get(0);
        var overrideMark = bravura.staves().get(0).get(0).directions().get(0);
        check(defaultMark.style().musicFont().equals("Leland") && overrideMark.style().musicFont().equals("Bravura"),
                "native dynamic inherits music font and explicit dynamics override");
        var lelandMetrics = DynamicGlyph.measure(defaultMark.value(), defaultMark.style());
        var bravuraMetrics = DynamicGlyph.measure(overrideMark.value(), overrideMark.style());
        check(Math.abs(lelandMetrics.width() - 2.863) < .001 && Math.abs(bravuraMetrics.width() - 3.36) < .001
                && lelandMetrics.ascent() == bravuraMetrics.ascent() && lelandMetrics.descent() == bravuraMetrics.descent(),
                "music font dynamic advance retains staff-relative height");
    }

    private static void nativeCuePlacement() throws Exception {
        var score = nativeScore("""
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>
                <staffTextPosAbove x="0" y="-2"/><staffTextMinDistance>.7</staffTextMinDistance></Style>
                <Staff id="1"><Measure><voice>
                <StaffText><text>First</text></StaffText>
                <Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                <StaffText><offset x="1" y="-5"/><autoplace>0</autoplace><text>Manual</text></StaffText>
                <Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """);
        var directions = score.staves().get(0).get(0).directions();
        check(directions.get(0).placement().staffY() == -2 && directions.get(0).placement().minimumDistance() == .7
                && !directions.get(1).placement().automatic() && directions.get(1).placement().staffY() == -5,
                "native cues retain score baseline, minimum clearance and manual offset");
        var scene = Layout.engrave(score, 110);
        double top = scene.anchors().get(0).top();
        var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).toList();
        var manual = labels.stream().filter(l -> l.value().equals("Manual")).findFirst().orElseThrow();
        check(Math.abs(manual.y() - top + 5) < .001, "manual native cue baseline overrides automatic placement");
    }

    private static void nativeDynamicClearance() throws Exception {
        String fixture = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>
                <dynamicsPosAbove y="-1"/><dynamicsPosBelow y="2"/><dynamicsMinDistance>.5</dynamicsMinDistance>
                </Style><Staff id="1"><Measure><voice><Dynamic><subtype>p</subtype><direction>%s</direction></Dynamic>
                <Chord><durationType>whole</durationType><Note><pitch>%d</pitch><tpc>%d</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (String direction : List.of("up", "down")) {
            boolean below = direction.equals("down");
            for (boolean ledger : new boolean[]{false, true}) {
                var score = nativeScore(fixture.formatted(direction, ledger ? (below ? 53 : 83) : 64,
                        ledger ? (below ? 13 : 19) : 18));
                var scene = Layout.engrave(score, 110);
                var label = Scene.leaves(scene.ink()).filter(v -> v instanceof Scene.Label l && l.mark() == Mark.DYNAMIC)
                        .map(Scene.Label.class::cast).findFirst().orElseThrow();
                double top = scene.anchors().get(0).top();
                var metric = DynamicGlyph.measure(label.value(), label.style());
                double edge = below ? label.y() - metric.ascent() - top - 4 : label.y() + metric.descent() - top;
                double expected = below ? (ledger ? 4.04 : 1.04) : (ledger ? -2.54 : -.555);
                check(Math.abs(edge - expected) < .08, "native dynamic preserves optical clearance at the actual note contour");
            }
        }
    }

    private static void xmlDynamicClearance() throws Exception {
        String fixture = """
                <measure><attributes><clef><sign>G</sign><line>2</line></clef></attributes>
                <direction placement="%s"><direction-type><dynamics %s><%s/></dynamics></direction-type></direction>
                <note><pitch><step>%s</step><octave>%d</octave></pitch><duration>4</duration><type>whole</type></note>
                </measure>
                """;
        for (String placement : List.of("above", "below")) {
            var score = parse(fixture.formatted(placement, "", "f", "B", 4));
            var label = score.staves().get(0).get(0).directions().get(0);
            check(label.placement().minimumDistance() == .5 && label.placement().staffBottom() == placement.equals("below"),
                    "unpositioned XML dynamics receive staff-relative optical clearance");
            var scene = Layout.engrave(score, 110);
            double top = scene.anchors().get(0).top();
            var sign = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(mark -> mark.mark() == Mark.DYNAMIC).findFirst().orElseThrow();
            var glyph = DynamicGlyph.measure(sign.value(), sign.style());
            double gap = placement.equals("below") ? sign.y() - glyph.ascent() - top - 4 : top - sign.y() - glyph.descent();
            check(Math.abs(gap - .555) < .04, "unpositioned XML forte uses the visible staff edge");
        }
        var authored = parse(fixture.formatted("below", "default-y='-75'", "f", "B", 4));
        var position = authored.staves().get(0).get(0).directions().get(0).placement();
        check(position.staffY() == 7.5 && position.minimumDistance() == null,
                "authored MusicXML dynamic offsets remain independent of defaults");
        var ledger = parse(fixture.formatted("below", "", "p", "A", 3));
        var scene = Layout.engrave(ledger, 110);
        var sign = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(mark -> mark.mark() == Mark.DYNAMIC).findFirst().orElseThrow();
        double gap = sign.y() - DynamicGlyph.measure(sign.value(), sign.style()).ascent() - scene.anchors().get(0).top() - 4;
        check(Math.abs(gap - 3.04) < .08, "XML piano sign clears the local ledger contour");
    }

    private static java.util.Map<String, Double> lyricBaselines(Score score) {
        var scene = Layout.engrave(score, 110);
        var result = new java.util.HashMap<String, Double>();
        double top = scene.anchors().get(0).top();
        for (var ink : scene.ink()) if (ink instanceof Scene.Caption c && c.role() == Credits.Role.LYRIC)
            result.put(c.text(), c.y() - top);
        return result;
    }

    private static void localLyricClearance() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>whole</type>%s</note>";
        String lyric = note.formatted("<lyric><text>Sing</text></lyric>");
        String words = "<direction placement='below'><direction-type>"
                + "<words default-y='-200'>Solo</words></direction-type></direction>";
        var plain = parse("<measure>" + lyric + "</measure><measure>" + note.formatted("") + "</measure>");
        var distant = parse("<measure>" + lyric + "</measure><measure>" + words + note.formatted("") + "</measure>");
        var near = parse("<measure>" + words + lyric + "</measure><measure>" + note.formatted("") + "</measure>");
        java.util.function.ToDoubleFunction<Score> lyricBaseline = score -> {
            var scene = Layout.engrave(score, 110);
            var caption = scene.ink().stream().filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.LYRIC).findFirst().orElseThrow();
            return caption.y() - scene.anchors().get(0).top();
        };
        check(Math.abs(lyricBaseline.applyAsDouble(plain) - lyricBaseline.applyAsDouble(distant)) < .001,
                "distant words do not displace lyric lane");
        check(lyricBaseline.applyAsDouble(near) > 20, "lyric lane clears nearby words");
    }

    private static void lyricPlacement() throws Exception {
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type>";
        String plain = "<measure>" + (note + "</note>").repeat(4) + "</measure>";
        String sung = plain.replaceFirst("</note>", "<lyric><text>Bright</text></lyric></note>");
        String verse = """
                <lyric number="1"><text>first</text></lyric>
                <lyric number="2" print-object="yes"><text>second</text></lyric>
                <lyric number="3" print-object="no"><text>third</text></lyric>
                """;
        for (String flags : List.of("print-lyric='no'", "print-object='no'",
                "print-object='no' print-lyric='yes'", "print-lyric='yes'")) {
            String example = plain.replaceFirst("<note>", "<note " + flags + ">")
                    .replaceFirst("</note>", verse + "</note>");
            var scene = Layout.engrave(parse(example), 104);
            var printed = scene.ink().stream().filter(Scene.Caption.class::isInstance)
                    .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.LYRIC)
                    .map(Scene.Caption::text).toList();
            check(printed.equals(flags.contains("print-lyric='yes'") ? List.of("first", "second")
                    : List.of("second")), "lyric visibility overrides " + flags + printed);
            check(scene.anchors().size() == 4, "hidden note keeps the lyric anchor");
        }
        var instrumental = Layout.engrave(parse(plain.repeat(2)), 104).anchors();
        var vocal = Layout.engrave(parse(sung.repeat(2)), 104).anchors();
        for (int i = 0; i < vocal.size(); i++)
            check(Math.abs(vocal.get(i).x() - instrumental.get(i).x()) < 1e-6,
                    "words may use empty space beneath the header and across a barline");

        // Narrow lowercase letters fit beneath the unmodified pulse. Wide syllables
        // must instead add room for their ink and a visible word separator.
        String pair = "<measure>" + (note + "<lyric><text>%s</text></lyric></note>").repeat(2)
                + (note + "</note>").repeat(2) + "</measure>";
        var narrow = Layout.engrave(parse(pair.formatted("trill", "still")), 34);
        var wide = Layout.engrave(parse(pair.formatted("warmth", "moon")), 34);
        double tight = narrow.anchors().get(1).x() - narrow.anchors().get(0).x();
        double loose = wide.anchors().get(1).x() - wide.anchors().get(0).x();
        check(tight < loose, "syllable advances follow the printed letters");
        for (var passage : List.of(narrow, wide)) {
            var captions = passage.ink().stream().filter(Scene.Caption.class::isInstance)
                    .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.LYRIC).toList();
            var a = captions.get(0);
            var b = captions.get(1);
            check(b.x() - a.x() >= a.halfWidth() + b.halfWidth() + .84, "word separator");
        }

        String first = note + "<lyric number='1'><syllabic>begin</syllabic><text>Sil</text></lyric>"
                + "<lyric number='2'><text>Sky</text><extend type='start'/></lyric>"
                + "<lyric placement='above'><text>A &amp; B</text></lyric></note>";
        String last = note + "<lyric number='1'><syllabic>end</syllabic><text>ver</text></lyric>"
                + "<lyric number='2'><extend type='stop'/></lyric></note>";
        var score = parse("<measure>" + first + "</measure><measure><print new-page='yes'/>" + last + "</measure>");
        var pages = Layout.pages(score, Paper.A4);
        check(pages.size() == 2, "lyric page turn");
        for (var page : pages) {
            var scene = page.scene();
            var text = scene.ink().stream().filter(Scene.Caption.class::isInstance)
                    .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.LYRIC).toList();
            check(text.size() == (page.first() == 0 ? 3 : 1), "verse count");
            var firstNote = scene.anchors().get(0);
            for (var c : text) {
                check(c.x() == firstNote.x(), "syllable alignment");
                check(c.text().equals("A & B") ? c.y() < firstNote.top() : c.y() > firstNote.top() + 4,
                        "verse placement");
            }
            check(text.stream().map(Scene.Caption::y).distinct().count() == text.size(), "distinct verse rows");
            check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Line l && l.thickness() == .1
                    && l.endX() > l.x()), "melisma continuation");
            check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Line l && l.thickness() == .12
                    && l.endX() > l.x()), "word continuation");
        }
        String pickup = "<measure>" + first + "</measure><measure><print new-page='yes'/>";
        var continued = Layout.pages(parse(pickup + last.replace("ver", "very") + "</measure>"), Paper.A4)
                .get(1).scene();
        var plainStart = Layout.pages(parse(pickup + note + "</note></measure>"), Paper.A4).get(1).scene();
        check(Math.abs(continued.anchors().get(0).x() - plainStart.anchors().get(0).x()) < 1e-6,
                "carried hyphen shares the header without moving the beat");
        var syllable = continued.ink().stream().filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.text().equals("very")).findFirst().orElseThrow();
        check(continued.ink().stream().anyMatch(op -> op instanceof Scene.Line l && l.thickness() == .12
                        && l.endX() - l.x() >= .59 && l.endX() <= syllable.x() - syllable.halfWidth() - .24),
                "carried hyphen remains visible to the left of the first syllable");
        String eighth = note.replace("quarter", "eighth").replace(">1<", ">2<") + "</note>";
        String dotted = eighth.replace(">2<", ">3<").replace("</note>", "<dot/></note>");
        var syncopation = parse("<measure><attributes><divisions>4</divisions></attributes>" + dotted
                + eighth + eighth.replace("eighth", "16th").replace(">2<", ">1<") + eighth + "</measure>");
        var chords = Chord.plan(syncopation.staves().get(0).get(0));
        check(chords.stream().map(Chord::group).distinct().count() == 1, "syncopated primary beam");
    }
}
