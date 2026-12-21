package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.scoreengraver.Score.*;

/** Original fixtures. Run through Regression. */
final class Formats {
    private static final String NATIVE = """
            <museScore version="4.00"><Score><Staff><Measure><voice>
              <KeySig><accidental>1</accidental></KeySig>
              <Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes></Tuplet>
              <Chord><durationType>eighth</durationType><Note><pitch>65</pitch><tpc>13</tpc></Note></Chord>
              <Chord><durationType>eighth</durationType><Note><pitch>65</pitch><tpc>13</tpc></Note></Chord>
              <Chord><durationType>eighth</durationType><Note><pitch>66</pitch><tpc>20</tpc></Note></Chord>
              <endTuplet/>
              <Rest><visible>0</visible><durationType>quarter</durationType><dots>1</dots></Rest>
            </voice><voice>
              <location><fractions>1/4</fractions></location>
              <Chord><durationType>half</durationType><Note><pitch>60</pitch><tpc>26</tpc></Note></Chord>
            </voice></Measure></Staff></Score></museScore>
            """;
    private static final String XML = """
            <score-partwise><part><measure><note><rest/><duration>1</duration>
            <type>quarter</type></note></measure></part></score-partwise>
            """;

    private static void positionedCredits() throws Exception {
        String xml = XML.replace("<part>", """
                <defaults><page-layout><page-height>1600</page-height><page-width>1000</page-width>
                </page-layout></defaults>
                <credit><credit-type>title</credit-type><credit-words default-x="400" relative-x="10"
                  default-y="1500" relative-y="10" halign="center" valign="top">Etude</credit-words></credit>
                <credit><credit-type>subtitle</credit-type><credit-words default-x="400"
                  default-y="1500" valign="top">Study</credit-words></credit>
                <credit><credit-type>composer</credit-type><credit-words default-x="1100"
                  default-y="1400" justify="right">A. Writer</credit-words></credit>
                <part>
                """);
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var page = Layout.pages(score, score.paper()).get(0).scene();
        var labels = page.ink().stream().filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .collect(java.util.stream.Collectors.toMap(Scene.Caption::role, c -> c));
        var title = labels.get(Credits.Role.TITLE);
        var subtitle = labels.get(Credits.Role.SUBTITLE);
        var composer = labels.get(Credits.Role.COMPOSER);
        var titleBounds = TextMetrics.inkBounds(title.content(), title.size());
        var subtitleBounds = TextMetrics.inkBounds(subtitle.content(), subtitle.size());
        require(title.x() == 41 && Math.abs(title.y() - titleBounds.rise() - 9) < 1e-6);
        require(subtitle.y() - subtitleBounds.rise() >= title.y() + titleBounds.drop());
        require(composer.align() == Scene.Align.RIGHT && composer.x() == 96);
        require(Math.abs(composer.y() - 20) < 1e-6 && page.anchors().get(0).top() > composer.y());
    }

    private static void credits(Path file) throws Exception {
        String xml = XML.replace("<part>", """
                <work><work-title>Metadata only</work-title></work>
                <credit page="1"><credit-type>title</credit-type>
                  <credit-words font-size="21">A &amp; </credit-words><credit-words>B</credit-words></credit>
                <identification><creator type="composer">Composer</creator><rights>Copyright</rights></identification>
                <part-list><score-part id="p"><part-name print-object="no">Hidden</part-name>
                  <part-abbreviation>Vln.</part-abbreviation></score-part></part-list><part id="p">
                """).replace("<measure>", "<measure number='71'>");
        Files.writeString(file, xml);
        var score = ScoreFiles.read(file);
        require(score.credits().size() == 3);
        require(score.credits().get(0).equals(new Credits.Entry(Credits.Role.TITLE, "A & B", 21)));
        require(score.numbering().system(0).equals("71"));
        require(score.names().indent(0, 100) == 0 && score.names().indent(1, 100) > 0);
        var page = Layout.pages(score, Paper.A4).get(0).scene();
        var captions = page.ink().stream().filter(Scene.Caption.class::isInstance)
                .map(Scene.Caption.class::cast).toList();
        require(captions.stream().noneMatch(c -> c.text().equals("Hidden")));
        double top = page.anchors().get(0).top();
        for (var caption : captions)
            require(caption.role() == Credits.Role.RIGHTS ? caption.y() > top + 4 : caption.y() < top);
        require(Svg.render(page, new byte[0]).contains("A &amp; B"));
        Files.writeString(file, NATIVE.replace("<Staff>", """
                <Part><Staff/><Instrument><longName>Violin</longName></Instrument></Part>
                <Staff><VBox><Text><style>Title</style><text><font size="21"/>A &amp; B</text></Text></VBox>
                """).replace("<Measure>", "<Measure><noOffset>70</noOffset>"));
        var nativeScore = ScoreFiles.read(file);
        require(nativeScore.credits().get(0).equals(score.credits().get(0)));
        require(nativeScore.numbering().system(0).equals("71"));
        require(nativeScore.names().indent(0, 100) > 0);

        String words = "<credit><credit-type>title</credit-type>"
                + "<credit-words font-size='20' font-weight='bold'>Over</credit-words>"
                + "<credit-words font-size='20' font-weight='normal'>ture </credit-words>"
                + "<credit-words font-size='12' font-style='italic'>for winds</credit-words></credit>";
        Files.writeString(file, XML.replace("<part>", words + "<part>"));
        var mixed = ScoreFiles.read(file).credits().get(0);
        Files.writeString(file, NATIVE.replace("<Staff>", """
                <Style><titleFontSize>20</titleFontSize><subTitleFontStyle>3</subTitleFontStyle></Style>
                <Staff><VBox><Text><style>Title</style><text><b>Over</b>ture <font size="12"/><i>for winds</i></text></Text>
                  <Text><style>Subtitle</style><text>Part I<br/>Andante</text></Text></VBox>
                """));
        var titles = ScoreFiles.read(file).credits();
        require(titles.get(0).equals(mixed));
        require(titles.get(1).text().equals("Part I\nAndante"));
        var subtitle = titles.get(1).content().runs().get(0).style();
        require(subtitle.bold() && subtitle.italic());
        var ink = new java.util.ArrayList<Scene.Ink>();
        var paper = new Paper(32, 100, 5, 5, 5, 5, 25.4 / 18);
        new Heading(titles, paper, paper.width()).above(ink, 50);
        var first = (Scene.Caption) ink.get(0);
        var second = (Scene.Caption) ink.get(1);
        require(ink.size() == 4 && first.text().equals("Overture") && second.text().equals("for winds"));
        require(first.content().runs().size() == 2 && first.content().runs().get(0).style().bold());
        require(first.content().width(first.size()) <= 22.00001 && first.size() < 5);
        require(second.size() == 3 && second.content().runs().get(0).style().italic());
        var svg = Svg.render(new Scene(32, 100, ink, java.util.List.of()), new byte[0]);
        require(svg.contains("font:italic 3.0px serif'>for winds</tspan>"));
    }

    private static java.util.List<String> margins(Scene scene) {
        return scene.ink().stream().filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.PAGE || c.role() == Credits.Role.FOOTER)
                .map(Scene.Caption::text).toList();
    }

    private static void runningText(Path file) throws Exception {
        String start = """
                <museScore version="4.00"><Score><Style>
                  <showHeader>1</showHeader><headerFirstPage>1</headerFirstPage><headerOddEven>1</headerOddEven>
                  <oddHeaderC>$:workTitle: $p/$P/$N/$n $$</oddHeaderC><evenHeaderL>$p</evenHeaderL>
                  <showFooter>1</showFooter><footerFirstPage>1</footerFirstPage><footerOddEven>0</footerOddEven>
                  <oddFooterC>$C</oddFooterC><oddFooterR>$:composer:</oddFooterR>
                </Style><metaTag name="workTitle">A &amp; B</metaTag><metaTag name="copyright">Sample</metaTag>
                <metaTag name="composer">Author $1</metaTag><Staff>
                """;
        String bar = "<Measure><voice><Rest><durationType>measure</durationType></Rest></voice></Measure>";
        String turn = bar.replace("</Measure>", "<LayoutBreak><subtype>page</subtype></LayoutBreak></Measure>");
        String end = "</Staff></Score></museScore>";
        Files.writeString(file, start.replace("<museScore version=\"4.00\"><Score>",
                "<museScore version=\"4.00\"><programVersion>4.6.3</programVersion><programRevision>abcdef</programRevision><Score>")
                .replace("$:workTitle: $p/$P/$N/$n $$", "$f|$F|$d|$D|$m|$M|$v|$r|$I|$i|$z")
                .replace("<evenHeaderL>$p</evenHeaderL>", "<evenHeaderL>$I|$i</evenHeaderL>")
                .replace("<metaTag name=\"workTitle\">", "<metaTag name=\"creationDate\">2020-01-02</metaTag>"
                        + "<metaTag name=\"partName\">Example Part</metaTag><metaTag name=\"workTitle\">")
                + turn + bar + end);
        var modified = java.time.LocalDateTime.of(2021, 2, 3, 4, 5, 6);
        Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.from(
                modified.atZone(java.time.ZoneId.systemDefault()).toInstant()));
        var macroPages = Layout.pages(ScoreFiles.read(file), Paper.A4);
        String filename = file.getFileName().toString();
        int dot = filename.lastIndexOf('.');
        String stem = dot <= 0 ? filename : filename.substring(0, dot);
        require(margins(macroPages.get(0).scene()).get(0).equals(stem + "|" + file + "|" + java.time.LocalDate.now()
                + "|2020-01-02|04:05:06|2021-02-03|4.6.3|abcdef|Example Part||$z"));
        require(margins(macroPages.get(1).scene()).get(0).equals("Example Part|Example Part"));

        Files.writeString(file, start + turn.repeat(2) + bar + end);
        Score score = ScoreFiles.read(file);
        var pages = Layout.pages(score, score.paper());
        require(margins(pages.get(0).scene()).equals(java.util.List.of("A & B /1/1/3 $", "Sample", "Author $1")));
        require(margins(pages.get(1).scene()).equals(java.util.List.of("2", "Author $1")));
        require(margins(pages.get(2).scene()).equals(java.util.List.of("A & B 3/3/3/3 $", "Author $1")));
        require(pages.stream().flatMap(p -> p.scene().ink().stream())
                .noneMatch(i -> i instanceof Scene.Caption c && c.role() == Credits.Role.RIGHTS));
        require(Layout.engrave(score, 100).ink().stream()
                .anyMatch(i -> i instanceof Scene.Caption c && c.role() == Credits.Role.RIGHTS));
        for (String literal : java.util.List.of(start.replace(">$C<", ">$$C<"),
                start.replace("<footerFirstPage>1", "<footerFirstPage>0"))) {
            Files.writeString(file, literal + bar + end);
            require(!ScoreFiles.read(file).numbering().running().suppliesRights());
        }
        Files.writeString(file, start + bar + end);
        require(margins(Layout.pages(ScoreFiles.read(file), Paper.A4).get(0).scene()).get(0).equals("A & B /1//1 $"));
        Files.writeString(file, start.replace("<oddHeaderC>", """
                <headerFontFace>Georgia</headerFontFace><headerFontStyle>5</headerFontStyle>
                <oddHeaderC>""").replace("$:workTitle: $p/$P/$N/$n $$", "$:com<i>poser: $p$P</i>") + bar + end);
        var styled = Layout.pages(ScoreFiles.read(file), Paper.A4).get(0).scene().ink().stream()
                .filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.PAGE).findFirst().orElseThrow();
        require(styled.text().equals("Author $1 1"));
        var nativeRuns = styled.content().runs();
        require(nativeRuns.size() == 2 && nativeRuns.get(0).text().equals("Author $1") && nativeRuns.get(1).style().italic());
        require(nativeRuns.stream().allMatch(r -> r.style().bold() && r.style().families().contains("Georgia")
                && !r.style().decoration().equals(TextDecoration.NONE)));

        Files.writeString(file, """
                <score-partwise>
                <credit page="2"><credit-type>header</credit-type><credit-words font-weight="bold" font-size="12">Study </credit-words>
                  <credit-words font-style="italic" font-size="9">$P</credit-words></credit>
                <credit page="2"><credit-type>page number</credit-type>
                  <credit-words valign="bottom" justify="right">iv</credit-words></credit>
                <part><measure><note><rest/><duration>1</duration></note></measure>
                <measure><print new-page="yes"/><note><rest/><duration>1</duration></note></measure></part>
                </score-partwise>
                """);
        pages = Layout.pages(ScoreFiles.read(file), Paper.A4);
        require(margins(pages.get(0).scene()).isEmpty());
        require(margins(pages.get(1).scene()).equals(java.util.List.of("Study $P", "iv")));
        var header = pages.get(1).scene().ink().stream().filter(Scene.Caption.class::isInstance)
                .map(Scene.Caption.class::cast).filter(c -> c.text().equals("Study $P")).findFirst().orElseThrow();
        var runs = header.content().runs();
        require(runs.size() == 2 && runs.get(0).style().bold() && runs.get(1).style().italic());
        require(Math.abs(runs.get(1).style().size() / runs.get(0).style().size() - .75) < 1e-8);
        require(header.size() < Paper.A4.top());

        // Page words may use absolute page coordinates, including relative offsets.
        String xml = Files.readString(file).replace("font-weight=\"bold\" font-size=\"12\"",
                "default-x=\"220\" default-y=\"900\" relative-x=\"10\" relative-y=\"-5\""
                        + " valign=\"top\" halign=\"left\" font-weight=\"bold\" font-size=\"12\"");
        Files.writeString(file, xml);
        var positioned = Layout.pages(ScoreFiles.read(file), Paper.A4).get(1).scene().ink().stream()
                .filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.text().equals("Study $P")).findFirst().orElseThrow();
        require(positioned.align() == Scene.Align.LEFT && Math.abs(positioned.x() - 23) < 1e-8);
        require(Math.abs(positioned.y() - (Paper.A4.height() - 89.5 + positioned.size() * .91)) < 1e-8);
        Files.writeString(file, xml.replace("<part><measure>", """
                <credit page="2"><credit-type>composer</credit-type>
                  <credit-words default-x="500" default-y="700" halign="center">Second movement</credit-words></credit>
                <credit page="2"><credit-words default-x="600" default-y="500" halign="right">Unclassified</credit-words></credit>
                <part><measure>"""));
        var captions = Layout.pages(ScoreFiles.read(file), Paper.A4).get(1).scene().ink().stream()
                .filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast).toList();
        require(captions.stream().anyMatch(c -> c.text().equals("Second movement") && Math.abs(c.x() - 50) < 1e-8));
        require(captions.stream().anyMatch(c -> c.text().equals("Unclassified") && Math.abs(c.x() - 60) < 1e-8));
    }

    private static void nestedRhythm(Path file) throws Exception {
        String open = "<museScore version='4.00'><Score><Staff><Measure><voice>";
        String close = "</voice></Measure></Staff></Score></museScore>";
        String quarter = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch></Note></Chord>";
        String sixteenth = quarter.replace("quarter", "16th");
        String outer = "<Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes>"
                + "<bracketType>1</bracketType><direction>up</direction></Tuplet>";
        String inner = outer.replace(">2<", ">4<").replace(">3<", ">5<")
                .replace("</Tuplet>", "<Number><text>5:4</text></Number></Tuplet>");
        String notes = outer + quarter + inner + sixteenth.repeat(5) + "<endTuplet/>" + quarter + "<endTuplet/>";
        Files.writeString(file, open + notes + close);
        Score score = ScoreFiles.read(file);
        var bar = score.staves().get(0).get(0);
        require(bar.events().get(1).duration().equals(new Time(2, 15)));
        require(bar.events().get(6).onset().equals(new Time(4, 3)));
        require(bar.tuplets().size() == 2 && bar.tuplets().get(1).end().equals(new Time(2, 1)));
        var scene = Layout.engrave(score, 105);
        require(scene.ink().stream().filter(Scene.Beam.class::isInstance).count() == 2);
        require(scene.ink().stream().anyMatch(i -> i instanceof Scene.TupletMark t && t.label().equals("5:4")));
        Files.writeString(file, open + outer + quarter + "</voice></Measure><Measure><voice>"
                + quarter.repeat(2) + "<endTuplet/>" + quarter + close);
        var bars = ScoreFiles.read(file).staves().get(0);
        require(bars.get(1).events().get(0).duration().equals(new Time(2, 3)));
        require(bars.get(1).events().get(2).duration().equals(new Time(1, 1)));
    }

    private static void diagrams(Path file) throws Exception {
        String harmony = """
                <harmony><root><root-step>A</root-step></root><kind>minor</kind><frame>
                <frame-strings>4</frame-strings><frame-frets>5</frame-frets><first-fret>5</first-fret>
                <frame-note><string>1</string><fret>5</fret><barre type="stop"/></frame-note>
                <frame-note><string>2</string><fret>7</fret><fingering>3</fingering></frame-note>
                <frame-note><string>3</string><fret>5</fret><barre type="start"/></frame-note>
                <frame-note><string>4</string><fret>0</fret></frame-note></frame></harmony>
                """;
        String note = "<note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type></note>";
        String part = "<score-partwise><part><measure>";
        String end = "</measure></part></score-partwise>";
        Files.writeString(file, part + (harmony + note).repeat(4) + end);
        Score score = ScoreFiles.read(file);
        Regression.verifyPages(score);
        Scene scene = Layout.pages(score, 48, 60).get(0).scene();
        var boxes = scene.ink().stream().filter(Scene.Diagram.class::isInstance).map(Scene.Diagram.class::cast).toList();
        require(boxes.size() == 4 && boxes.get(0).name().equals("Am"));
        FretDiagram frame = boxes.get(0).frame();
        require(frame.markers().get(0) == FretDiagram.Marker.OPEN && frame.firstFret() == 5 && frame.rows() == 5);
        require(frame.dots().equals(java.util.List.of(new FretDiagram.Dot(2, 3, "3"))));
        require(frame.barres().equals(java.util.List.of(new FretDiagram.Barre(1, 3, 1))));
        for (int i = 0; i < boxes.size(); i++) {
            var box = boxes.get(i);
            require(box.top() == boxes.get(0).top() && Math.abs(box.x() - scene.anchors().get(i).x()) < 1e-6);
            if (i > 0) require(box.x() - boxes.get(i - 1).x() > 2 * frame.halfWidth(box.name()));
        }
        require(Svg.render(scene, new byte[0]).contains("class='FretDiagram'"));
        Files.writeString(file, part + harmony.replace("<harmony>", "<harmony print-frame='no'>") + note + end);
        var hidden = ScoreFiles.read(file).staves().get(0).get(0).directions().get(0);
        require(hidden.diagram() == null && hidden.value().equals("Am"));

        Files.writeString(file, """
                <museScore version="4.00"><Score><Style><fretStrings>4</fretStrings><fretFrets>5</fretFrets></Style>
                <Staff><Measure><voice><FretDiagram><fretOffset>4</fretOffset>
                <Harmony><harmonyInfo><root>17</root><name>m</name></harmonyInfo></Harmony>
                <fretDiagram><string no="0"><marker>circle</marker></string>
                <string no="2"><dot fret="3">normal</dot><fingering>3</fingering></string>
                <barre start="1" end="-1">1</barre></fretDiagram></FretDiagram>
                <Rest><durationType>quarter</durationType></Rest></voice></Measure></Staff></Score></museScore>
                """);
        var chord = ScoreFiles.read(file).staves().get(0).get(0).directions().get(0);
        var nativeFrame = chord.diagram();
        require(chord.value().equals("Am") && nativeFrame.firstFret() == frame.firstFret()
                && nativeFrame.rows() == frame.rows() && nativeFrame.markers().equals(frame.markers())
                && nativeFrame.dots().equals(frame.dots()) && nativeFrame.barres().equals(frame.barres())
                && nativeFrame.geometry().equals(frame.geometry()));
        var nativeLegend = nativeFrame.legend();
        var xmlLegend = frame.legend();
        require(nativeLegend.position().equals(xmlLegend.position()) && nativeLegend.right() == xmlLegend.right()
                && nativeLegend.unplayed().equals(xmlLegend.unplayed()) && nativeLegend.chordAlign() == xmlLegend.chordAlign()
                && nativeLegend.below() == xmlLegend.below() && nativeLegend.numberStyle().equals(xmlLegend.numberStyle())
                && nativeLegend.chordStyle().withFamilies(xmlLegend.chordStyle().families()).equals(xmlLegend.chordStyle())
                && nativeLegend.chordStyle().families().equals(java.util.List.of("Edwin", "serif"))
                && nativeLegend.structure().typography() == HarmonyStructure.Typography.NATIVE_STANDARD);

        String nativeGrid = Files.readString(file);
        String horizontal = nativeGrid.replace("</Style>", "<fretOrientation>1</fretOrientation></Style>");
        Files.writeString(file, horizontal);
        var rotated = ScoreFiles.read(file);
        var page = Layout.pages(rotated, Paper.A4).get(0).scene();
        var box = page.ink().stream().filter(Scene.Diagram.class::isInstance)
                .map(Scene.Diagram.class::cast).findFirst().orElseThrow();
        var across = box.frame();
        require(across.horizontal() && across.gridWidth() == frame.gridHeight()
                && across.gridHeight() == frame.gridWidth() && across.barres().equals(frame.barres()));
        require(across.halfWidth(box.name()) >= across.gridWidth() / 2 + 1
                && box.top() >= 0 && box.top() + across.height(box.name()) < page.anchors().get(0).top());
        String svg = Svg.render(page, new byte[0]);
        int rotation = svg.indexOf("rotate(-90.0)");
        int endGrid = svg.indexOf("</g>", rotation);
        require(rotation >= 0 && endGrid > rotation && svg.substring(rotation, endGrid).contains("class='FretDiagram'")
                && !svg.substring(rotation, endGrid).contains("<text") && svg.indexOf(">3</text>", endGrid) >= 0
                && svg.indexOf(">5</text>", endGrid) >= 0);
        Files.writeString(file, horizontal.replace("<FretDiagram>", "<FretDiagram><orientation>vertical</orientation>"));
        require(ScoreFiles.read(file).staves().get(0).get(0).directions().get(0).diagram().equals(nativeFrame));
        Files.writeString(file, nativeGrid.replace("<FretDiagram>", "<FretDiagram><orientation>horizontal</orientation>"));
        require(ScoreFiles.read(file).staves().get(0).get(0).directions().get(0).diagram().equals(across));
    }

    private static void instrumentChanges(Path file) throws Exception {
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String clarinet = """
                <InstrumentChange><Instrument><transposeChromatic>-2</transposeChromatic>
                  <transposeDiatonic>-1</transposeDiatonic></Instrument><visible>0</visible><text>Clarinet</text>
                </InstrumentChange>
                """;
        String first = "<Measure><voice>" + note.repeat(4) + "</voice></Measure>";
        String change = first.replace("</Measure>", "<voice><location><fractions>1/2</fractions></location>"
                + clarinet + "</voice></Measure>");
        String second = "<Measure><voice><KeySig><concertKey>0</concertKey><actualKey>2</actualKey></KeySig>"
                + note.replace("</Note>", "<tpc2>16</tpc2></Note>") + "</voice></Measure>";
        String reset = "<Measure><voice><KeySig><concertKey>0</concertKey></KeySig><InstrumentChange>"
                + "<Instrument/><text>To flute</text></InstrumentChange>" + note + "</voice></Measure>";
        String xml = "<museScore version='4.0'><Score><Part><Staff/><Staff/><Instrument/></Part>"
                + "<Staff>" + first + second + reset + "</Staff><Staff>" + change + second + first
                + "</Staff></Score></museScore>";
        Files.writeString(file, xml);
        var written = ScoreFiles.read(file);
        for (var staff : written.staves()) {
            require(staff.get(0).events().stream().map(Score.Event::step).toList().equals(java.util.List.of(28, 28, 29, 29)));
            require(staff.get(0).directions().isEmpty());
            require(staff.get(1).opening().fifths() == 2 && staff.get(1).events().get(0).step() == 29);
            require(staff.get(2).events().get(0).step() == 28);
        }
        var labels = Layout.engrave(written, 110).ink().stream().filter(Scene.Label.class::isInstance)
                .map(Scene.Label.class::cast).filter(l -> l.mark() == Score.Mark.INSTRUMENT_CHANGE).toList();
        require(labels.size() == 1 && labels.get(0).value().equals("To flute"));
        Files.writeString(file, xml.replace("<Score>", "<Score><Style><concertPitch>1</concertPitch></Style>"));
        for (var staff : ScoreFiles.read(file).staves()) {
            require(staff.get(0).events().stream().allMatch(e -> e.step() == 28));
            require(staff.get(1).opening().fifths() == 0 && staff.get(1).events().get(0).step() == 28);
        }
        Files.writeString(file, xml.replace("<actualKey>2</actualKey>", ""));
        require(ScoreFiles.read(file).staves().get(0).get(1).opening().fifths() == 0);

        String named = xml.replace("<Instrument/></Part>",
                        "<Instrument><longName>Flute</longName><shortName>Fl.</shortName></Instrument></Part>")
                .replace("<transposeChromatic>", "<shortName>Clarinet</shortName><transposeChromatic>")
                .replace("<Instrument/><text>To flute", "<Instrument><shortName>Fl.</shortName></Instrument><text>To flute")
                .replace("</Measure>", "<LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>");
        for (boolean concert : new boolean[]{false, true}) {
            Files.writeString(file, concert ? named.replace("<Score>", "<Score><Style><concertPitch>1</concertPitch></Style>")
                    : named);
            var score = ScoreFiles.read(file);
            var captions = Layout.engrave(score, 110).ink().stream().filter(Scene.Caption.class::isInstance)
                    .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.INSTRUMENT).toList();
            require(captions.stream().map(Scene.Caption::text).toList().equals(java.util.List.of("Flute", "Clarinet", "Fl.")));
            require(captions.get(1).x() > captions.get(0).x() && captions.get(0).x() > captions.get(2).x());
        }
        Files.writeString(file, named.replace("<shortName>Clarinet</shortName>", ""));
        require(ScoreFiles.read(file).names().indent(1, 100) == 0);

        String respelled = "<museScore><Score><Staff><Measure><voice>"
                + note.replace("</Note>", "<tpc2>16</tpc2></Note>")
                + note.replace("</Note>", "<tpc2>26</tpc2></Note>")
                + "</voice></Measure></Staff></Score></museScore>";
        Files.writeString(file, respelled);
        var notes = ScoreFiles.read(file).staves().get(0).get(0).events();
        require(notes.get(0).step() == 29 && notes.get(1).step() == 27 && notes.get(1).alter() == 1);
        Files.writeString(file, respelled.replace("<Score>", "<Score><Style><concertPitch>1</concertPitch></Style>"));
        require(ScoreFiles.read(file).staves().get(0).get(0).events().stream().allMatch(e -> e.step() == 28));
    }

    private static void kitChanges(Path file) throws Exception {
        String hit = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String kit = """
                <Instrument><useDrumset>1</useDrumset><Drum pitch="60">
                <head>cross</head><line>0</line><stem>up</stem></Drum></Instrument>
                """;
        String switches = "<voice><location><fractions>1/4</fractions></location><InstrumentChange>"
                + kit.replace("<line>0", "<line>3").replace(">up<", ">down<")
                + "</InstrumentChange><location><fractions>1/4</fractions></location>"
                + "<InstrumentChange><Instrument><transposeChromatic>-2</transposeChromatic>"
                + "<transposeDiatonic>-1</transposeDiatonic></Instrument></InstrumentChange>"
                + "<location><fractions>1/4</fractions></location><InstrumentChange>" + kit
                + "</InstrumentChange></voice>";
        String notes = "<Staff><Measure><voice>" + hit.repeat(2)
                + "<Clef><concertClefType>G</concertClefType></Clef>" + hit
                + "<Clef><concertClefType>PERC</concertClefType></Clef>" + hit + "</voice>";
        for (int concert : new int[]{0, 1}) {
            Files.writeString(file, "<museScore version='4.0'><Score><Style><concertPitch>" + concert
                    + "</concertPitch></Style><Part><Staff/><Staff><StaffType group='percussion'>"
                    + "<lines>3</lines></StaffType></Staff>" + kit + "</Part>" + notes + "</Measure></Staff>"
                    + notes + switches + "</Measure></Staff></Score></museScore>");
            var score = ScoreFiles.read(file);
            for (int i = 0; i < 2; i++) {
                var events = score.staves().get(i).get(0).events();
                int top = DrumMap.CENTER + (i == 0 ? 4 : 2);
                require(events.stream().map(Score.Event::step).toList().equals(
                        java.util.List.of(top, top - 3, concert == 1 ? 28 : 29, top)));
                require(events.get(1).stem() == 0 && events.get(1).style().head() == Notehead.CROSS);
                require(!events.get(2).style().unpitched() && events.get(3).style().unpitched());
            }
            var scene = Layout.engrave(score, 110);
            require(scene.ink().stream().filter(i -> i instanceof Scene.Glyph g && g.code() == 0xe0a9).count() == 6);
        }
    }

    private static void percussion(Path file) throws Exception {
        String nativeKit = """
                <museScore version="4.00"><Score><Part><Staff><StaffType group="percussion">
                <lines>5</lines></StaffType></Staff><Instrument><useDrumset>1</useDrumset>
                <Drum pitch="42"><head>cross</head><line>-1</line><stem>1</stem></Drum>
                <Drum pitch="36"><line>7</line><stem>2</stem></Drum>
                </Instrument></Part><Staff><Measure><voice><TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>
                <Chord><durationType>quarter</durationType><StemDirection>up</StemDirection><Note><pitch>42</pitch></Note></Chord>
                <Chord><durationType>quarter</durationType><StemDirection>down</StemDirection><Note><pitch>36</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String xmlKit = """
                <score-partwise><defaults><appearance><line-width type="stem">1.0</line-width></appearance></defaults>
                <part><measure><attributes><key><fifths>2</fifths></key>
                <clef><sign>percussion</sign><line>2</line></clef><staff-details><staff-lines>5</staff-lines></staff-details>
                </attributes><note><unpitched><display-step>G</display-step><display-octave>5</display-octave></unpitched>
                <duration>1</duration><type>quarter</type><stem>up</stem><notehead>x</notehead></note>
                <note><unpitched><display-step>F</display-step><display-octave>4</display-octave></unpitched>
                <duration>1</duration><type>quarter</type><stem>down</stem></note></measure></part></score-partwise>
                """;
        Scene previous = null;
        for (String source : java.util.List.of(nativeKit, xmlKit)) {
            Files.writeString(file, source);
            var kit = ScoreFiles.read(file);
            var events = kit.staves().get(0).get(0).events();
            require(events.stream().allMatch(e -> e.style().unpitched() && e.accidental().isEmpty()));
            require(events.get(0).style().head() == Notehead.CROSS && events.get(0).stem() == 1);
            require(events.get(1).style().head() == Notehead.NORMAL && events.get(1).stem() == -1);
            var scene = Layout.engrave(kit, 100);
            require(scene.ink().stream().anyMatch(i -> i instanceof Scene.Glyph g && g.code() == 0xe069));
            require(scene.ink().stream().anyMatch(i -> i instanceof Scene.Glyph g && g.code() == 0xe0a9));
            require(scene.anchors().get(0).y() - scene.anchors().get(0).top() == -.5);
            require(scene.anchors().get(1).y() - scene.anchors().get(1).top() == 3.5);
            if (previous != null) require(previous.ink().equals(scene.ink()));
            previous = scene;
        }
        String single = xmlKit.replace("staff-lines>5", "staff-lines>1").replace("step>F", "step>E");
        Files.writeString(file, single);
        var scene = Layout.engrave(ScoreFiles.read(file), 100);
        var hit = scene.anchors().get(1);
        require(hit.y() == hit.top() + 2);
        require(scene.ink().stream().filter(i -> i instanceof Scene.Line l && l.thickness() == .11).count() == 1);
        require(Notehead.musicXml("cross") == Notehead.PLUS && Notehead.parse("cross") == Notehead.CROSS);
    }

    private static void staffChanges(Path file) throws Exception {
        Files.writeString(file, """
                <museScore version="2.06"><Score>
                <Style><Spatium>1.75</Spatium><page-layout><page-width>1200</page-width>
                  <page-height>1600</page-height><page-margins type="odd"><left-margin>70</left-margin>
                  </page-margins></page-layout></Style>
                <Part><Staff/><Staff><defaultClef>F</defaultClef></Staff></Part>
                <Staff><Measure><Rest><move>1</move><durationType>measure</durationType></Rest></Measure></Staff>
                <Staff><Measure>
                  <Chord><durationType>quarter</durationType><Note><pitch>48</pitch></Note></Chord>
                  <Ottava id="3"><subtype>8va</subtype></Ottava>
                  <Chord><move>-1</move><durationType>quarter</durationType>
                    <Note><pitch>72</pitch><Fingering><text>3</text></Fingering><Tie id="6"/></Note></Chord>
                  <Chord><move>-1</move><durationType>quarter</durationType>
                    <Note><pitch>72</pitch><endSpanner id="6"/></Note></Chord>
                  <endSpanner id="3"/>
                </Measure></Staff></Score></museScore>
                """);
        Score score = ScoreFiles.read(file);
        var top = score.staves().get(0).get(0);
        var bottom = score.staves().get(1).get(0);
        require(score.paper().width() == 120 && score.paper().height() == 160 && score.paper().left() == 7);
        require(bottom.opening().clef().glyph() == 0xe062);
        require(bottom.events().stream().anyMatch(e -> e.step() == null && e.onset().equals(Time.ZERO)));
        require(top.events().size() == 2 && top.events().get(0).onset().equals(new Time(1, 1)));
        require(top.directions().get(0).eventIndex() == 0);
        require(top.directions().stream().anyMatch(d -> d.mark() == Mark.OCTAVE));
        require(top.directions().stream().anyMatch(d -> d.mark() == Mark.OCTAVE_END));
        require(bottom.directions().isEmpty());
        var scene = Layout.engrave(score, 100);
        require(scene.ink().stream().anyMatch(op -> op instanceof Scene.Curve c && c.kind() == CurveKind.TIE));
        require(scene.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o && o.end()
                && o.y() < scene.anchors().get(0).top()));
        Files.writeString(file, """
                <museScore version="2.06"><Score>
                <Part><Staff/><Staff><defaultClef>F</defaultClef></Staff></Part>
                <Staff><Measure/></Staff><Staff><Measure>
                  <Chord><durationType>eighth</durationType><dots>1</dots><Note><pitch>57</pitch></Note></Chord>
                  <Chord><move>-1</move><durationType>16th</durationType><Note><pitch>64</pitch></Note></Chord>
                </Measure></Staff></Score></museScore>
                """);
        var bridge = Layout.engrave(ScoreFiles.read(file), 100);
        require(bridge.ink().stream().filter(Scene.Beam.class::isInstance).count() == 2);
        require(bridge.ink().stream().noneMatch(i -> i instanceof Scene.Glyph g && g.flag()));
        Files.writeString(file, """
                <score-partwise><part><measure><print><staff-layout number="2"><staff-distance>64</staff-distance>
                </staff-layout></print><attributes><staves>2</staves></attributes>
                <note default-y="-114"><rest measure="yes"/><duration>4</duration><voice>1</voice><staff>1</staff></note>
                <backup><duration>4</duration></backup>
                <note><pitch><step>C</step><octave>3</octave></pitch><duration>1</duration><voice>5</voice><staff>2</staff></note>
                <direction><direction-type><octave-shift type="down" size="8"/></direction-type><staff>2</staff></direction>
                <note><pitch><step>C</step><octave>6</octave></pitch><duration>1</duration><voice>5</voice><staff>1</staff></note>
                </measure></part></score-partwise>
                """);
        Score xml = ScoreFiles.read(file);
        require(xml.staves().get(0).get(0).events().get(0).step().equals(top.events().get(0).step()));
        require(xml.staves().get(1).get(0).events().get(0).step() == null);
        String start = Files.readString(file).replace("</measure></part>", """
                </measure><measure>
                <direction><direction-type><octave-shift type="stop" size="8"/></direction-type><staff>2</staff></direction>
                <note><rest/><duration>4</duration><voice>5</voice><staff>2</staff></note>
                </measure></part>""");
        Files.writeString(file, start);
        var shifted = ScoreFiles.read(file).staves();
        require(shifted.get(0).get(0).directions().get(0).mark() == Mark.OCTAVE);
        require(shifted.get(0).get(1).directions().get(0).mark() == Mark.OCTAVE_END);
        require(shifted.get(1).get(0).directions().isEmpty() && shifted.get(1).get(1).directions().isEmpty());
        Files.writeString(file, start.replace("</measure><measure>", """
                </measure><measure><print new-system="yes"/>
                <direction><direction-type><octave-shift type="continue" size="8" color="#113388"/></direction-type><staff>2</staff></direction>
                <note><pitch><step>C</step><octave>6</octave></pitch><duration>1</duration><voice>5</voice><staff>1</staff></note>
                </measure><measure>"""));
        var continuing = ScoreFiles.read(file).staves();
        require(continuing.get(0).get(1).directions().stream().anyMatch(d -> d.mark() == Mark.OCTAVE_CONTINUE)
                && continuing.get(1).get(1).directions().isEmpty());
        Files.writeString(file, start.replace("</measure><measure>", """
                <note><pitch><step>D</step><octave>5</octave></pitch><duration>1</duration><voice>5</voice><staff>2</staff></note>
                </measure><measure>"""));
        var mixed = ScoreFiles.read(file).staves();
        require(mixed.get(1).get(0).directions().get(0).mark() == Mark.OCTAVE);
        require(mixed.get(1).get(1).directions().get(0).mark() == Mark.OCTAVE_END);
    }

    private static void systemLayout(Path file) throws Exception {
        String music = """
                <note><pitch><step>B</step><octave>4</octave></pitch>
                <duration>4</duration><type>whole</type></note>
                """;
        String defaults = """
                <defaults><system-layout><system-margins><left-margin>75</left-margin>
                <right-margin>30</right-margin></system-margins><top-system-distance>100</top-system-distance>
                </system-layout><staff-layout><staff-distance>90</staff-distance></staff-layout></defaults>
                """;
        String change = """
                <print new-system="yes"><system-layout><system-margins><left-margin>110</left-margin>
                <right-margin>60</right-margin></system-margins><system-distance>350</system-distance>
                </system-layout><staff-layout number="2"><staff-distance>120</staff-distance></staff-layout></print>
                """;
        String two = music + "<backup><duration>4</duration></backup>"
                + music.replace("</note>", "<staff>2</staff></note>");
        Files.writeString(file, "<score-partwise>" + defaults + "<part><measure><attributes><staves>2</staves>"
                + "</attributes>" + two + "</measure><measure>" + change + two
                + "</measure><measure><print new-system='yes'/>" + two + "</measure></part></score-partwise>");
        var score = ScoreFiles.read(file);
        for (int height : new int[]{155, 110, 96}) {
            var pages = Layout.pages(score, 100, height);
            require(pages.size() == 1);
            var rules = pages.get(0).scene().ink().stream()
                    .filter(i -> i instanceof Scene.Line l && l.thickness() == .11)
                    .map(Scene.Line.class::cast).toList();
            require(rules.size() == 30);
            for (int i = 0; i < 3; i++) {
                var top = rules.get(10 * i);
                require(Math.abs(top.x() - (i == 1 ? 15 : 11.5)) < .001);
                if (i < 2) require(Math.abs(top.endX() - (i == 1 ? 90 : 93)) < .001);
                else require(top.endX() < 93); // ragged final system
                require(Math.abs(rules.get(10 * i + 5).y() - top.y() - (i == 1 ? 16 : 13)) < .001);
            }
            double first = rules.get(0).y();
            require(height == 96 ? first > 6 && first < 16 : Math.abs(first - 16) < .001);
            double gap = rules.get(10).y() - rules.get(9).y();
            require(height == 155 ? gap >= 35 : gap >= 7 && gap < 35);
            if (height == 110) require(gap > 7 && rules.get(20).y() - rules.get(19).y() < gap);
            require(rules.get(29).y() < height - 6);
        }
    }

    private static void dotOffsets(Path file) throws Exception {
        String xml = """
                <museScore><Score><Staff><Measure><Chord><dots>2</dots><durationType>quarter</durationType>
                <Note><NoteDot><pos x="1.25" y="-.15"/></NoteDot>
                <NoteDot><offset x="1.5" y=".1"/></NoteDot><pitch>69</pitch></Note>
                </Chord></Measure></Staff></Score></museScore>
                """;
        Files.writeString(file, xml);
        var scene = Layout.engrave(ScoreFiles.read(file), 90);
        var head = scene.anchors().get(0);
        var dots = scene.ink().stream().filter(i -> i instanceof Scene.Glyph g && g.code() == 0xe1e7)
                .map(Scene.Glyph.class::cast).toList();
        double edge = head.headX() + Notehead.NORMAL.printedRadius(4);
        require(dots.size() == 2 && Math.abs(dots.get(0).x() - edge - .36 - 1.25) < .001
                && Math.abs(dots.get(1).x() - edge - .36 - .55 - 1.5) < .001);
        require(Math.abs(dots.get(1).y() - dots.get(0).y() - .25) < .001);
    }

    private static void timewise(Path file) throws Exception {
        Path duet = Path.of("examples/timewise.musicxml");
        String source = Files.readString(duet);
        Score score = ScoreFiles.read(duet);
        var upper = score.staves().get(0);
        var lower = score.staves().get(1);
        require(upper.size() == 2 && lower.size() == 2);
        // The first measure lists the cello first. Staff order follows the part list.
        require(upper.get(0).events().get(0).step() == 37 && lower.get(0).events().get(0).step() == 21);
        require(upper.get(1).events().get(0).duration().equals(new Time(3, 1)));
        require(lower.get(1).events().get(1).onset().equals(new Time(1, 1)));
        var scene = Layout.engrave(score, 100);
        require(scene.anchors().size() == 6 && Scene.leaves(scene.ink()).anyMatch(Scene.Curve.class::isInstance));
        archive(file, "music/duet.xml", source);
        require(Layout.engrave(ScoreFiles.read(file), 100).equals(scene));
        for (String bad : java.util.List.of(source.replaceFirst("<part id=\"L\"", "<part id=\"H\""),
                source.replaceFirst("<part id=\"L\"", "<part id=\"other\""),
                source.replaceFirst("(?s)<part id=\"L\">.*?</part>", ""))) {
            try {
                MusicXml.read(new ByteArrayInputStream(bad.getBytes(StandardCharsets.UTF_8)));
                throw new AssertionError("Timewise part mismatch accepted");
            } catch (org.xml.sax.SAXException expected) {
                require(expected.getMessage().contains("measure 1"));
            }
        }
    }

    private static void measureNumbers(Path file) throws Exception {
        String rest = "<Measure><voice><Rest><durationType>whole</durationType></Rest></voice></Measure>";
        String nativeXml = """
                <museScore version="4.70"><Score><Style>
                  <measureNumberSystem>0</measureNumberSystem><measureNumberInterval>3</measureNumberInterval>
                  <showMeasureNumberOne>1</showMeasureNumberOne><measureNumberPlacementMode>below-system</measureNumberPlacementMode>
                  <measureNumberHPlacement>center</measureNumberHPlacement><measureNumberFontSize>8</measureNumberFontSize>
                  <measureNumberFontStyle>2</measureNumberFontStyle>
                </Style><Staff>
                """ + rest.repeat(7) + "</Staff></Score></museScore>";
        Files.writeString(file, nativeXml);
        var score = ScoreFiles.read(file);
        var page = Layout.pages(score, score.paper()).get(0).scene();
        var numbers = Scene.leaves(page.ink()).filter(Scene.Caption.class::isInstance)
                .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.MEASURE).toList();
        require(numbers.stream().map(Scene.Caption::text).toList().equals(java.util.List.of("1", "4", "7")));
        require(numbers.stream().allMatch(c -> c.align() == Scene.Align.CENTER && c.content().runs().get(0).style().italic()));
        require(numbers.get(0).y() > page.anchors().get(0).top() + 4);

        String xml = """
                <score-partwise><part>
                  <measure number="1"><print><measure-numbering>none</measure-numbering></print><note><rest/><duration>1</duration></note></measure>
                  <measure number="2"><print><measure-numbering>measure</measure-numbering></print><note><rest/><duration>1</duration></note></measure>
                  <measure number="3"><note><rest/><duration>1</duration></note></measure>
                  <measure number="4"><print><measure-numbering>none</measure-numbering></print><note><rest/><duration>1</duration></note></measure>
                </part></score-partwise>
                """;
        Files.writeString(file, xml);
        score = ScoreFiles.read(file);
        numbers = Scene.leaves(Layout.engrave(score, 120).ink()).filter(Scene.Caption.class::isInstance)
                .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.MEASURE).toList();
        require(numbers.stream().map(Scene.Caption::text).toList().equals(java.util.List.of("2", "3")));
    }

    static void run() throws Exception {
        PositionedCreditTest.run();
        CreditWordsTest.run();
        MeasureNumberFrameTest.run();
        Path file = Files.createTempFile("engraver-", ".score");
        try {
            timewise(file);
            RasterTest.run(file);
            dotOffsets(file);
            ExtensionsTest.run(file);
            TremoloTest.run(file);
            FermataTest.run(file);
            BreathTest.run(file);
            NavigationTest.run(file);
            StemTest.run(file);
            GuitarTest.run(file);
            MetronomeTest.run(file);
            AccidentalTest.run(file);
            EnclosureTest.run(file);
            DirectionWrapTest.run();
            UnderlayTest.run(file);
            systemLayout(file);
            credits(file);
            measureNumbers(file);
            MeasureNumberTest.run();
            MeasureDistanceTest.run();
            SystemDividerTest.run();
            PageNumberTest.run();
            positionedCredits();
            FrameTest.run(file);
            staffChanges(file);
            runningText(file);
            instrumentChanges(file);
            kitChanges(file);
            percussion(file);
            diagrams(file);
            nestedRhythm(file);
            String empty = "<Measure><voice><Rest><durationType>measure</durationType></Rest></voice></Measure>";
            Files.writeString(file, "<museScore version='4.00'><Score><Staff>" + empty
                    + empty.replace("<Measure>", "<Measure><multiMeasureRest>2</multiMeasureRest>")
                    + empty + empty + "</Staff></Score></museScore>");
            var grouped = ScoreFiles.read(file);
            require(grouped.staves().get(0).size() == 3 && grouped.numbering().labels().size() == 3);
            require(Layout.engrave(grouped, 100).ink().stream().anyMatch(op ->
                    op instanceof Scene.MultiRest r && r.count() == 2));
            String chord = "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc>"
                    + "</Note></Chord>";
            String staff = "<Staff><Measure><voice>" + chord + "</voice></Measure></Staff>";
            Files.writeString(file, "<museScore version='4.00'><Score>"
                    + staff.replace("</Chord>", "<Arpeggio><subtype>2</subtype><span>5</span></Arpeggio></Chord>")
                    + staff + "</Score></museScore>");
            var rolled = Layout.engrave(ScoreFiles.read(file), 100);
            require(rolled.ink().stream().anyMatch(op -> op instanceof Scene.Arpeggio a
                    && a.style() == RollStyle.DOWN && a.top() < rolled.anchors().get(0).y() && a.bottom() > rolled.anchors().get(1).y()));
            Files.writeString(file, """
                    <museScore version="4.00"><Score><Staff><Measure><voice>
                      <Chord><durationType>quarter</durationType><Note><pitch>60</pitch>
                        <Spanner type="Glissando"><Glissando><subtype>1</subtype><text>slide</text></Glissando>
                          <next/></Spanner></Note></Chord>
                      <Chord><durationType>quarter</durationType><Note><pitch>72</pitch>
                        <Spanner type="Glissando"><prev/></Spanner></Note></Chord>
                    </voice></Measure></Staff></Score></museScore>
                    """);
            var gliss = Layout.engrave(ScoreFiles.read(file), 100);
            require(gliss.ink().stream().anyMatch(op -> op instanceof Scene.Slide s
                    && s.style().wavy() && s.style().label().equals("slide") && s.endY() < s.y()));
            String guitar = NATIVE.replace("<Staff>", """
                    <Part><Staff/><Instrument><transposeChromatic>-12</transposeChromatic>
                    <transposeDiatonic>-7</transposeDiatonic></Instrument></Part><Staff>
                    """);
            Files.writeString(file, guitar);
            int written = ScoreFiles.read(file).staves().get(0).get(0).events().get(0).step();
            Files.writeString(file, guitar.replace("<Score>", "<Score><Style><concertPitch>1</concertPitch></Style>"));
            require(written == ScoreFiles.read(file).staves().get(0).get(0).events().get(0).step() + 7);
            legacy(file);
            legacySlurs(file);
            NativeSpannersTest.run(file);
            CurveStrokeTest.run(file);
            tablature(file);
            Files.writeString(file, NATIVE.replace("</Measure>", "<LayoutBreak><subtype>page</subtype>"
                    + "</LayoutBreak></Measure><Measure><voice><Rest><durationType>whole</durationType>"
                    + "</Rest></voice></Measure>"));
            require(Layout.pages(ScoreFiles.read(file), 114, 160).get(1).first() == 1);
            Files.writeString(file, NATIVE.replace("<Score>", "<Score><Style><pageWidth>8.5</pageWidth>"
                    + "<pageHeight>11</pageHeight><spatium>1.5</spatium>"
                    + "<pageTwosided>1</pageTwosided><pagePrintableWidth>7</pagePrintableWidth>"
                    + "<pageOddLeftMargin>1</pageOddLeftMargin><pageEvenLeftMargin>0.5</pageEvenLeftMargin>"
                    + "<pageEvenTopMargin>0.75</pageEvenTopMargin></Style>"));
            Paper letter = ScoreFiles.read(file).paper();
            require(Math.abs(letter.side(1).left() - letter.right()) < .001);
            require(Math.abs(letter.side(1).top() * letter.spaceMm() - 19.05) < .001);
            require(Math.abs(letter.width() * letter.spaceMm() - 215.9) < .001);
            Files.writeString(file, XML.replace("<part>", "<defaults><scaling><millimeters>8</millimeters>"
                    + "<tenths>40</tenths></scaling><page-layout><page-width>1050</page-width>"
                    + "<page-height>1485</page-height></page-layout></defaults><part>"));
            Paper a4 = ScoreFiles.read(file).paper();
            require(a4.width() == 105 && a4.height() == 148.5 && a4.spaceMm() == 2);
            Files.writeString(file, NATIVE);
            Score plain = ScoreFiles.read(file);
            var notes = plain.staves().get(0).get(0).events();
            require(notes.get(0).accidental().equals("natural"));
            require(notes.get(1).accidental().isEmpty());
            require(notes.get(2).accidental().equals("sharp"));
            require(notes.get(2).onset().equals(new Time(2, 3)));
            require(notes.get(3).duration().equals(new Time(3, 2)));
            require(!notes.get(3).visible());
            require(notes.get(4).step() == 27 && notes.get(4).alter() == 1);
            require(notes.get(4).onset().equals(new Time(1, 1)));
            require(Layout.engrave(plain, 150).ink().stream()
                    .noneMatch(op -> op instanceof Scene.Glyph g && g.code() == 0xe4e5));
            archive(file, "folder/score.mscx", NATIVE);
            require(ScoreFiles.read(file).equals(plain));
            archive(file, "nested/part.musicxml", XML);
            require(ScoreFiles.read(file).equals(MusicXml.read(
                    new ByteArrayInputStream(XML.getBytes(StandardCharsets.UTF_8)))));
            archive(file, "missing.xml", null);
            try {
                ScoreFiles.read(file);
                throw new AssertionError("Missing archive member accepted");
            } catch (IOException expected) {
                require(expected.getMessage().contains("Missing score member"));
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void legacySlurs(Path file) throws Exception {
        String xml = """
                <museScore version="2.06"><Score><Staff>
                  <Measure>
                    <Slur id="7"><up>up</up></Slur>
                    <Chord><durationType>half</durationType><Slur type="start" id="7"/>
                      <Note><pitch>60</pitch><tpc>14</tpc></Note><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                    <Slur id="8"><up>down</up></Slur>
                    <Chord><durationType>half</durationType><Slur type="start" id="8"/>
                      <Note><pitch>62</pitch><tpc>16</tpc></Note></Chord>
                  </Measure>
                  <Measure>
                    <Chord><durationType>half</durationType><Slur type="stop" id="7"/>
                      <Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                    <Chord><durationType>half</durationType><Slur type="stop" id="8"/><Slur type="start" id="9"/>
                      <Note><pitch>65</pitch><tpc>13</tpc></Note></Chord>
                  </Measure>
                </Staff></Score></museScore>
                """;
        Files.writeString(file, xml);
        var score = ScoreFiles.read(file);
        var bars = score.staves().get(0);
        require(bars.get(0).events().get(1).style().endpoints().isEmpty());
        require(bars.get(1).events().get(1).style().endpoints().size() == 1);
        var curves = Layout.engrave(score, 110).ink().stream().filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).sorted(java.util.Comparator.comparingDouble(Scene.Curve::x)).toList();
        require(curves.size() == 2 && curves.get(0).endX() < curves.get(1).endX());
        require(curves.get(0).leftLift() < 0 && curves.get(1).leftLift() > 0);
        Files.writeString(file, xml.replaceFirst("</Measure>", "<LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>"));
        var split = Layout.engrave(ScoreFiles.read(file), 110);
        require(split.ink().stream().filter(Scene.Curve.class::isInstance).count() == 4);
        Files.writeString(file, xml.replace("<Slur id=\"7\"><up>up</up></Slur>",
                "<Slur id='7'><up>up</up><SlurSegment no='0'><pos x='0.1' y='-0.4'/></SlurSegment></Slur>"));
        var edited = Layout.engrave(ScoreFiles.read(file), 110);
        var upper = edited.ink().stream().filter(op -> op instanceof Scene.Curve c && c.leftLift() < 0)
                .map(Scene.Curve.class::cast).findFirst().orElseThrow();
        Files.writeString(file, xml);
        var plain = Layout.engrave(ScoreFiles.read(file), 110).ink().stream()
                .filter(op -> op instanceof Scene.Curve c && c.leftLift() < 0).map(Scene.Curve.class::cast)
                .findFirst().orElseThrow();
        require(Math.abs(upper.x() - plain.x() - .1) < .001 && Math.abs(upper.y() - plain.y() + .4) < .001);
    }

    private static void legacy(Path file) throws Exception {
        Files.writeString(file, """
                <museScore version="2.06"><Score><Division>480</Division><Staff>
                  <Measure><Rest><durationType>measure</durationType><duration z="4" n="4"/></Rest></Measure>
                  <Measure><Clef><concertClefType>G8va</concertClefType></Clef>
                    <tick>2160</tick><Chord><track>5</track><durationType>eighth</durationType>
                    <Note><pitch>79</pitch><tpc>15</tpc></Note></Chord>
                  </Measure></Staff></Score></museScore>
                """);
        var bars = ScoreFiles.read(file).staves().get(0);
        require(bars.get(0).events().get(0).duration().equals(new Time(4, 1)));
        require(bars.get(1).opening().clef().bottomStep() == 37);
        Event e = bars.get(1).events().get(0);
        require(e.voice().equals("2") && e.onset().equals(new Time(1, 2)));
    }

    private static void tablature(Path file) throws Exception {
        Files.writeString(file, """
                <museScore version="4.70"><Score><Part><Staff>
                <StaffType group="tablature"><lines>4</lines></StaffType></Staff></Part>
                <Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Note><pitch>55</pitch><string>2</string><fret>12</fret></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """);
        Score nativeTab = ScoreFiles.read(file);
        Files.writeString(file, """
                <score-partwise><part><measure><attributes><clef><sign>TAB</sign><line>5</line></clef>
                <staff-details><staff-lines>4</staff-lines></staff-details></attributes>
                <note><pitch><step>G</step><octave>3</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><technical><string>3</string><fret>12</fret></technical></notations></note>
                </measure></part></score-partwise>
                """);
        for (Score score : java.util.List.of(nativeTab, ScoreFiles.read(file))) {
            var bar = score.staves().get(0).get(0);
            require(bar.height() == 4.5 && bar.tabLines() == 4);
            var scene = Layout.engrave(score, 90);
            var a = scene.anchors().get(0);
            require(a.y() == a.top() + 3 && scene.ink().contains(new Scene.TabNumber(a.x(), a.y(), 12, false, bar.tabStyle())));
        }
    }

    private static void archive(Path path, String member, String content) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.putNextEntry(new ZipEntry("META-INF/container.xml"));
            zip.write(("<container><rootfiles><rootfile full-path='style.mss'/><rootfile full-path='"
                    + member + "'/></rootfiles></container>").getBytes(StandardCharsets.UTF_8));
            if (content != null) {
                zip.putNextEntry(new ZipEntry(member));
                zip.write(content.getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("Format regression");
    }
}
