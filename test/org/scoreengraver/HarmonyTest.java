package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.Mark.HARMONY;

/** Exercise native and MusicXML chord spelling through the public reader, layout and SVG output. */
public final class HarmonyTest {
    private HarmonyTest() {}

    private static List<Element> check(String expected, String harmony) throws Exception {
        String source = """
                <score-partwise version="4.0">
                  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
                  <part id="P1"><measure number="1"><attributes><divisions>4</divisions><key><fifths>0</fifths></key></attributes>
                    <harmony>%s</harmony><note><rest/><duration>16</duration><type>whole</type></note>
                  </measure></part>
                </score-partwise>
                """.formatted(harmony);
        var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var scene = Layout.engrave(score, 100);
        var labels = scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).map(Scene.Label::value).toList();
        var svg = Svg.render(scene, new byte[0]);
        var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var runs = Xml.children(root, "text").stream()
                .filter(e -> e.getAttribute("style").contains("sans-serif")).toList();
        var text = new StringBuilder();
        for (var run : runs) text.append(run.getTextContent());
        if (!labels.equals(List.of(expected)) || !text.toString().equals(expected))
            throw new AssertionError(expected + " vs " + labels + " and SVG " + text);
        return runs;
    }

    private static void authoredHarmonyPositions() throws Exception {
        String nativeScore = """
                <museScore version="4.70"><Score>%s<Staff id="1"><Measure><voice>
                <Harmony>%s<harmonyInfo><root>14</root><name>7</name></harmonyInfo></Harmony>
                <Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String[] tags = {"", "<offset x='2' y='-3'/>",
                "<placement>below</placement><offset x='2' y='4'/>",
                "<harmonyType>2</harmonyType><offset x='2' y='-3'/>"};
        double[] heights = {-2.5, -3, 8, -3};
        for (int i = 0; i < tags.length; i++) {
            Score score = MuseScore.read(Xml.parse(new ByteArrayInputStream(
                    nativeScore.formatted("", tags[i]).getBytes(StandardCharsets.UTF_8))), null);
            var scene = Layout.engrave(score, 100);
            var label = chordLabel(scene);
            var anchor = scene.anchors().get(0);
            double width = HarmonyLayout.width(label.value(), label.stacks(), label.style());
            if (Math.abs(label.y() - anchor.top() - heights[i]) > .001
                    || Math.abs(label.x() + width / 2 - anchor.x() - (i == 0 ? 0 : 2)) > .001)
                throw new AssertionError("Native chord baseline and authored offset survive the harmony transform");
        }
        String style = "<Style><chordSymbolAPosAbove x='1' y='-4'/></Style>";
        var styled = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(
                nativeScore.formatted(style, "").getBytes(StandardCharsets.UTF_8))), null), 100);
        var label = chordLabel(styled);
        var anchor = styled.anchors().get(0);
        if (Math.abs(label.y() - anchor.top() + 4) > .001
                || Math.abs(label.x() + HarmonyLayout.width(label.value(), label.stacks(), label.style()) / 2
                - anchor.x() - 1) > .001)
            throw new AssertionError("Native chord style supplies the default written position");

        String old = "<chordSymbolPosAbove x='2' y='-5'/>";
        String modern = "<chordSymbolAPosAbove x='1' y='-4'/>";
        for (String entries : List.of(old, old + modern, modern + old)) {
            var migrated = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(
                    nativeScore.formatted("<Style>" + entries + "</Style>", "").getBytes(StandardCharsets.UTF_8))), null), 100);
            boolean lastModern = entries.endsWith(modern);
            var named = chordLabel(migrated);
            var note = migrated.anchors().get(0);
            if (Math.abs(named.y() - note.top() + (lastModern ? 4 : 5)) > .001
                    || Math.abs(named.x() + HarmonyLayout.width(named.value(), named.stacks(), named.style()) / 2
                    - note.x() - (lastModern ? 1 : 2)) > .001)
                throw new AssertionError("Legacy and modern native chord position fields take effect in document order");
        }
        var oldBelow = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeScore.formatted(
                "<Style><chordSymbolPosBelow x='2' y='5'/></Style>", "<placement>below</placement>")
                .getBytes(StandardCharsets.UTF_8))), null), 100);
        if (Math.abs(chordLabel(oldBelow).y() - oldBelow.anchors().get(0).top() - 9) > .001)
            throw new AssertionError("Legacy native below position is measured from the staff bottom");

        String xml = """
                <score-partwise><part><measure><harmony default-x="%d" default-y="50" relative-x="5" relative-y="5">
                <root><root-step>C</root-step></root><kind halign="center">dominant</kind></harmony>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>
                </measure></part></score-partwise>
                """;
        var a = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.formatted(30).getBytes(StandardCharsets.UTF_8))), 100);
        var b = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.formatted(50).getBytes(StandardCharsets.UTF_8))), 100);
        if (Math.abs(chordLabel(a).y() - a.anchors().get(0).top() + 5.5) > .001
                || Math.abs(chordLabel(b).x() - chordLabel(a).x() - 2) > .001)
            throw new AssertionError("MusicXML chord placement combines default and relative coordinates");
    }

    private static void alternateHarmonyStyles() throws Exception {
        String score = """
                <museScore version="4.70"><Score><Style>
                <chordSymbolBFontSize>18</chordSymbolBFontSize><chordSymbolBFontStyle>1</chordSymbolBFontStyle>
                <chordSymbolBPosAbove x="2" y="-6"/><chordSymbolBColor r="24" g="105" b="150" a="255"/>
                </Style><Staff id="1"><Measure><voice>
                <Harmony><style>Chord Symbol (Alternate)</style>%s
                <harmonyInfo><root>14</root><name>7</name></harmonyInfo></Harmony>
                <Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var scene = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(score.formatted("")
                .getBytes(StandardCharsets.UTF_8))), null), 100);
        var label = chordLabel(scene);
        if (Math.abs(HarmonyFonts.scale(label.style()) - 1.8) > .001 || !label.style().bold()
                || label.style().argb() != 0xff186996 || Math.abs(label.y() - scene.anchors().get(0).top() + 6) > .001
                || !Svg.render(scene, new byte[0]).contains("#186996"))
            throw new AssertionError("Alternate native chord symbol style supplies font, color and position");
        var overridden = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(score.formatted(
                "<color r='170' g='25' b='85' a='255'/><size>16</size>").getBytes(StandardCharsets.UTF_8))), null), 100);
        if (chordLabel(overridden).style().argb() != 0xffaa1955
                || Math.abs(HarmonyFonts.scale(chordLabel(overridden).style()) - 1.6) > .001
                || !Svg.render(overridden, new byte[0]).contains("#aa1955"))
            throw new AssertionError("Individual harmony color and size override the alternate style");
        String xml = """
                <score-partwise><part><measure><harmony color="#123456">
                <root><root-step>C</root-step></root><kind>dominant</kind></harmony>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>
                </measure></part></score-partwise>
                """;
        var colored = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), 100);
        if (chordLabel(colored).style().argb() != 0xff123456 || !Svg.render(colored, new byte[0]).contains("#123456"))
            throw new AssertionError("MusicXML harmony color applies to the root and raised extension");
    }

    private static Scene.Label chordLabel(Scene scene) {
        return scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).findFirst().orElseThrow();
    }

    public static void main(String[] args) throws Exception {
        authoredHarmonyPositions();
        alternateHarmonyStyles();
        String c = "<root><root-step>C</root-step></root>";
        String sharp = "<root><root-step>C</root-step><root-alter>1</root-alter></root>";
        var split = check("C♯m7/G♭", sharp + """
                <kind>minor-seventh</kind><bass><bass-step>G</bass-step><bass-alter>-1</bass-alter></bass>
                """);
        if (!split.stream().map(Element::getTextContent).toList().equals(List.of("C", "♯", "m", "7", "/", "G", "♭")))
            throw new AssertionError("Chord spelling and inversion");
        double rootY = Double.parseDouble(split.get(0).getAttribute("y"));
        double previous = Double.NEGATIVE_INFINITY;
        for (var run : split) {
            double x = Double.parseDouble(run.getAttribute("x"));
            double y = Double.parseDouble(run.getAttribute("y"));
            boolean raised = List.of("♯", "♭", "7").contains(run.getTextContent());
            if (x <= previous || (raised ? y >= rootY : y != rootY))
                throw new AssertionError("Accidental, extension and inversion baselines");
            previous = x;
        }
        if (check("C6/9", c + "<kind text='6/9'>other</kind>").size() != 2)
            throw new AssertionError("Combined sixth and ninth");
        if (check("Chorus", c + "<kind text='horus'>other</kind>").size() != 1)
            throw new AssertionError("Authored words remain intact");
        for (String word : List.of("Coda", "Cmajor", "Cminuet", "Cmajestic", "Cmi")) {
            if (check(word, c + "<kind text='" + word.substring(1) + "'>other</kind>").size() != 1)
                throw new AssertionError("Free text split as an interval: " + word);
        }
        for (String quality : List.of("Maj", "mi", "Min", "Δ", "Dim", "o", "AUG")) {
            var runs = check("C" + quality + "7/F", c + "<kind text='" + quality + "7'>other</kind>"
                    + "<bass><bass-step>F</bass-step></bass>");
            if (runs.size() != 5 || !runs.get(1).getTextContent().equals(quality)
                    || Double.parseDouble(runs.get(2).getAttribute("y")) >= rootY)
                throw new AssertionError("Quality spelling or extension placement: " + quality);
        }
        check("C♯/E♯", sharp + "<kind>major</kind><inversion>1</inversion>");
        check("Cdim7/B♭♭", c + "<kind>diminished-seventh</kind><inversion>3</inversion>");
        check("C7♭5/G♭", c + """
                <kind>dominant</kind><inversion>2</inversion>
                <degree><degree-value>5</degree-value><degree-alter>-1</degree-alter><degree-type>alter</degree-type></degree>
                """);
        check("C△7(+11,omit3)/G", c + """
                <kind use-symbols="yes" parentheses-degrees="yes">major-seventh</kind><inversion>1</inversion>
                <degree><degree-value>11</degree-value><degree-alter plus-minus="yes">1</degree-alter>
                  <degree-type text="">add</degree-type></degree>
                <degree><degree-value>3</degree-value><degree-alter>0</degree-alter>
                  <degree-type text="omit">subtract</degree-type></degree>
                """);
        check("C-[△7]", c + """
                <kind use-symbols="yes" bracket-degrees="yes">major-minor</kind>
                <degree><degree-value symbol="major">7</degree-value><degree-alter>0</degree-alter>
                  <degree-type>alter</degree-type></degree>
                """);
        var namedBass = check("B♭m7 on ♯F", """
                <root><root-step text="B♭">B</root-step><root-alter print-object="no">-1</root-alter></root>
                <kind text="m7">minor-seventh</kind><inversion>2</inversion>
                <bass><bass-separator> on </bass-separator><bass-step>F</bass-step><bass-alter location="left">1</bass-alter></bass>
                """);
        if (!namedBass.stream().map(Element::getTextContent).toList().equals(List.of("B", "♭", "m", "7", " on ", "♯", "F")))
            throw new AssertionError("Authored bass separator or accidental order");
        var prefixed = check("♭Cm7/♯F", """
                <root><root-step>C</root-step><root-alter location="left">-1</root-alter></root>
                <kind>minor-seventh</kind>
                <bass><bass-step>F</bass-step><bass-alter location="left">1</bass-alter></bass>
                """);
        if (prefixed.size() != 7) throw new AssertionError("Leading accidentals must stay separate");
        double baseline = Double.parseDouble(prefixed.get(1).getAttribute("y"));
        for (var run : prefixed) {
            boolean raised = List.of("♭", "♯", "7").contains(run.getTextContent());
            if ((Double.parseDouble(run.getAttribute("y")) < baseline) != raised)
                throw new AssertionError("Accidental or extension baseline");
        }
        check("♭VII6", """
                <numeral><numeral-root text="VII">7</numeral-root><numeral-alter>-1</numeral-alter></numeral>
                <kind>major</kind><inversion text="6">1</inversion>
                """);
        check("C7 | Dm/F", c + "<kind>dominant</kind><root><root-step>D</root-step></root>"
                + "<kind>minor</kind><inversion>1</inversion>");
        check("N.C.", c + "<kind>none</kind>");
        check("C(+0.5)m", "<root><root-step>C</root-step><root-alter>0.5</root-alter></root><kind>minor</kind>");
        roman();
        denseChart();
        chordAlignment();
        FretDiagramTest.run();
        nativeNumbers();
        ChordSpellingTest.run();
        alteredDegrees();
        nativeFonts();
        nativeFrames();
        chartFonts();
        chartFamilies();
        nativeQualities();
        nativeSides("", List.of("V7"));
        nativeSides("<harmonyPlacement>1</harmonyPlacement><romanNumeralPlacement>0</romanNumeralPlacement>"
                + "<nashvilleNumberPlacement>1</nashvilleNumberPlacement>", List.of("C/F", "57"));
        nativeSpelling("", List.of("F♭♭m7/G", "Cmaj7/F♭♭", "N.C."));
        nativeSpelling("<automaticCapitalization>0</automaticCapitalization>", List.of("f♭♭m7/G", "Cmaj7/f♭♭", "N.C."));
        nativeSpelling("<lowerCaseMinorChords>1</lowerCaseMinorChords><lowerCaseBassNotes>1</lowerCaseBassNotes>",
                List.of("f♭♭m7/g", "Cmaj7/f♭♭", "N.C."));
        DegreeStackTest.main(args);
        System.out.println("Harmony checks passed");
    }

    private static void nativeQualities() throws Exception {
        String source = """
                <museScore version="4.00"><Score><Style><lowerCaseMinorChords>1</lowerCaseMinorChords></Style>
                  <Staff><Measure><voice>
                    <Harmony><root>14</root><name>DIM7</name></Harmony><Rest><durationType>quarter</durationType></Rest>
                    <Harmony><root>14</root><name>omit3</name></Harmony><Rest><durationType>quarter</durationType></Rest>
                    <Harmony><root>14</root><name>Min7</name></Harmony><Rest><durationType>quarter</durationType></Rest>
                    <Harmony><root>14</root><name>MAJ7</name></Harmony><Rest><durationType>quarter</durationType></Rest>
                  </voice></Measure></Staff>
                </Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var labels = score.staves().get(0).get(0).directions().stream().map(Score.Direction::value).toList();
        if (!labels.equals(List.of("cDIM7", "Comit3", "cMin7", "CMAJ7")))
            throw new AssertionError("Chord quality capitalization: " + labels);
    }

    private static void chartFamilies() throws Exception {
        var serif = HarmonyFonts.BASE.withFamilies(List.of("serif"));
        var sans = HarmonyFonts.BASE.withFamilies(List.of("sans-serif"));
        if (HarmonyLayout.width("♭III7", List.of(), serif) < HarmonyLayout.width("♭III7", List.of(), sans) + .7
                || HarmonyLayout.width("V7/V", List.of(), serif) < HarmonyLayout.width("V7/V", List.of(), sans) + .6
                || HarmonyLayout.width("Am7", List.of(), serif) < HarmonyLayout.width("Am7", List.of(), sans) + .2)
            throw new AssertionError("Keep serif chord runs clear of extensions and slash bass");

        String source = """
                <score-partwise><part><measure>
                  <harmony font-family="Courier New, invalid;fill:red, monospace">
                    <root><root-step>C</root-step></root><kind>minor-seventh</kind>
                    <bass><bass-step>F</bass-step></bass>
                  </harmony>
                  <note><rest/><duration>4</duration><type>whole</type></note>
                </measure></part></score-partwise>
                """;
        var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        String svg = Svg.render(Layout.engrave(score, 100), new byte[0]);
        var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var labels = Xml.children(root, "text").stream().filter(e -> !Xml.children(e, "tspan").isEmpty()).toList();
        if (!labels.stream().map(Element::getTextContent).toList().equals(List.of("C", "m", "7", "/", "F"))
                || svg.contains("fill:red") || !svg.contains("font-family:&quot;Courier New&quot;,monospace,serif")
                || Double.parseDouble(labels.get(2).getAttribute("y")) >= Double.parseDouble(labels.get(0).getAttribute("y")))
            throw new AssertionError("Preserve chord typography with a named font");
    }

    private static void chartFonts() throws Exception {
        String source = """
                <score-partwise><part><measure>
                  <harmony font-size="x-large" font-weight="bold" placement="below">
                    <root><root-step>F</root-step></root><kind stack-degrees="yes" bracket-degrees="yes">dominant</kind>
                    <degree><degree-value>9</degree-value><degree-alter>-1</degree-alter><degree-type>alter</degree-type></degree>
                    <degree><degree-value>11</degree-value><degree-alter>1</degree-alter><degree-type>alter</degree-type></degree>
                    <frame><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                      <frame-note><string>3</string><fret>2</fret></frame-note>
                    </frame>
                  </harmony>
                  <note><rest/><duration>2</duration><type>half</type></note>
                  <harmony font-size="8.5" font-style="italic"><root><root-step>C</root-step></root><kind>minor</kind></harmony>
                  <note><rest/><duration>2</duration><type>half</type></note>
                </measure></part></score-partwise>
                """;
        var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var marks = score.staves().get(0).get(0).directions();
        var grid = marks.get(0).diagram();
        var stacks = marks.get(0).stacks();
        var small = marks.get(1).style();
        var svg = Svg.render(Layout.engrave(score, 100), new byte[0]);
        if (!svg.contains("font:bold") || !svg.contains("font:italic") || !svg.contains("scale(1.5)")
                || Math.abs(HarmonyFonts.scale(small) * HarmonyLayout.ROOT_SIZE - 1.7) > 1e-6
                || Math.abs(grid.degreePadding(stacks) - DegreeStack.padding(stacks) * 1.5) > 1e-6)
            throw new AssertionError("Chord-level font settings and scaled alteration column");
    }

    private static void nativeFrames() throws Exception {
        String source = """
                <museScore version="4.0"><Score><Style>
                  <chordSymbolAFrameType>1</chordSymbolAFrameType><chordSymbolAFrameRound>50</chordSymbolAFrameRound>
                  <chordSymbolAFramePadding>0.3</chordSymbolAFramePadding>
                  <nashvilleNumberFrameType>2</nashvilleNumberFrameType>
                </Style><Staff><Measure><voice>
                  <Harmony><root>14</root><name>maj7</name></Harmony>
                  <Rest><durationType>half</durationType></Rest>
                  <FretDiagram><Harmony><harmonyType>2</harmonyType><root>15</root><name>m7</name></Harmony></FretDiagram>
                  <Rest><durationType>half</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.engrave(score, 80);
        var label = scene.ink().stream().filter(i -> i instanceof Scene.Label l && l.mark() == HARMONY)
                .map(Scene.Label.class::cast).findFirst().orElseThrow();
        var board = scene.ink().stream().filter(Scene.Diagram.class::isInstance)
                .map(Scene.Diagram.class::cast).findFirst().orElseThrow();
        var frame = label.style().enclosure();
        var legend = board.frame().legend().chordStyle();
        var circle = HarmonyLayout.frame(board.name(), board.stacks(), legend);
        if (frame.shape() != Enclosure.Shape.RECTANGLE || frame.roundness() != 50 || frame.padding() != .3
                || legend.enclosure().shape() != Enclosure.Shape.CIRCLE || circle.width() != circle.height()
                || board.frame().gridTop(board.name()) <= circle.height()
                || board.frame().halfWidth(board.name()) < circle.width() / 2)
            throw new AssertionError("Reserve the chord frame around each name and above the board");
        String svg = Svg.render(scene, new byte[0]);
        if (svg.split("class='enclosure'").length != 3 || svg.split(">7</text>").length != 3)
            throw new AssertionError("Framed chords keep independent raised extensions");

        String local = source.replace("<Harmony><root>", """
                <Harmony><size>15</size><family>Georgia</family><fontStyle>5</fontStyle>
                <frameType>0</frameType><root>""").replace("<harmonyType>2", "<size>9</size><harmonyType>2");
        score = MuseScore.read(Xml.parse(new ByteArrayInputStream(local.getBytes(StandardCharsets.UTF_8))), null);
        var directions = score.staves().get(0).get(0).directions();
        var first = directions.get(0).style();
        var second = directions.get(1).diagram().legend().chordStyle();
        if (!first.bold() || first.decoration().underline() != 1 || !first.families().equals(List.of("Georgia"))
                || first.enclosure().visible() || Math.abs(HarmonyFonts.scale(first) - 1.5) > .001
                || !second.enclosure().equals(legend.enclosure()) || Math.abs(HarmonyFonts.scale(second) - .75) > .001)
            throw new AssertionError("Local chord and diagram settings override only the requested fields");
    }

    private static void nativeFonts() throws Exception {
        String source = """
                <museScore version="4.00"><Score><Style>
                  <chordSymbolAFontSize>15</chordSymbolAFontSize><chordSymbolAFontStyle>3</chordSymbolAFontStyle>
                  <romanNumeralFontSize>9</romanNumeralFontSize><nashvilleNumberFontSize>15</nashvilleNumberFontSize>
                </Style><Staff><Measure><voice>
                  <Harmony><root>14</root><name>m7</name></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                  <FretDiagram><Harmony><root>14</root><name>m7</name></Harmony></FretDiagram>
                  <Rest><durationType>quarter</durationType></Rest>
                  <Harmony><harmonyType>1</harmonyType><name>V65</name></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                  <Harmony><harmonyType>2</harmonyType><root>15</root><name>7</name></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var directions = score.staves().get(0).get(0).directions();
        var style = directions.get(0).style();
        var grid = directions.get(1).diagram();
        var svg = Svg.render(Layout.engrave(score, 110), new byte[0]);
        if (!style.bold() || !style.italic() || !style.equals(grid.legend().chordStyle()) || grid.scale() != 1
                || !svg.contains("italic bold") || svg.split("scale\\(1.5\\)").length != 3
                || !svg.contains("scale(0.75)") || !svg.contains("scale(1.25)"))
            throw new AssertionError("Independent chord, diagram, numeral and number-chart scales");
        double width = HarmonyLayout.width("Cm7", List.of(), style);
        if (Math.abs(grid.halfWidth("Cm7") - width / 2) > 1e-6
                || width <= HarmonyLayout.width("Cm7", List.of()) * 1.5)
            throw new AssertionError("Scaled diagram label must reserve the full bold width");

        var named = source.replace("<Style>", """
                <Style><chordSymbolAFontFace>Georgia</chordSymbolAFontFace>
                <romanNumeralFontFace>Times New Roman</romanNumeralFontFace>
                <nashvilleNumberFontFace>Arial</nashvilleNumberFontFace>
                """).replace("<romanNumeralFontSize>9</romanNumeralFontSize>", "");
        score = MuseScore.read(Xml.parse(new ByteArrayInputStream(named.getBytes(StandardCharsets.UTF_8))), null);
        directions = score.staves().get(0).get(0).directions();
        var family = style.withFamilies(List.of("Georgia"));
        var fixed = HarmonyFonts.BASE.withFamilies(List.of("Courier New"));
        if (HarmonyLayout.width("♭III7", List.of(), fixed) < HarmonyLayout.width("♭III7", List.of(),
                HarmonyFonts.BASE.withFamilies(List.of("monospace"))))
            throw new AssertionError("Named fixed-pitch chords need full-width Roman numerals");
        if (!family.equals(directions.get(0).style()) || !family.equals(directions.get(1).diagram().legend().chordStyle())
                || !directions.get(2).style().equals(HarmonyFonts.BASE.withFamilies(List.of("Times New Roman")))
                || !directions.get(3).style().families().equals(List.of("Arial")))
            throw new AssertionError("Independent native font families with and without size overrides");

        var ruled = source.replace("<chordSymbolAFontStyle>3", "<chordSymbolAFontStyle>12");
        score = MuseScore.read(Xml.parse(new ByteArrayInputStream(ruled.getBytes(StandardCharsets.UTF_8))), null);
        svg = Svg.render(Layout.engrave(score, 110), new byte[0]);
        if (!svg.contains("font-family:sans-serif,serif") || svg.split("text-decoration-line:underline").length != 7
                || svg.split("text-decoration-line:line-through").length != 7)
            throw new AssertionError("Apply native rules to the chord and diagram, including raised runs");
    }

    private static void alteredDegrees() throws Exception {
        String xml = """
                <museScore version="4.0"><Score><Staff><Measure><voice>
                  <Harmony><harmonyInfo><root>14</root><name>7(b9#11)</name></harmonyInfo></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                  <Harmony><harmonyType>2</harmonyType><root>15</root><name>m7b5</name></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                  <Harmony><root>14</root><name>Club5</name></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                  <Harmony><name>7b9</name></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var labels = score.staves().get(0).get(0).directions().stream().map(Score.Direction::value).toList();
        if (!labels.equals(List.of("C7(♭9♯11)", "5m7♭5", "CClub5", "7b9")))
            throw new AssertionError("Native degree accidentals: " + labels);
        check("C7b9", "<root><root-step>C</root-step></root><kind text='7b9'>dominant</kind>");
    }

    private static void nativeNumbers() throws Exception {
        String source = """
                <museScore version="4.00"><Score><Staff><Measure><voice>
                  <Harmony><harmonyType>2</harmonyType><harmonyInfo>
                    <root>14</root><name>7</name><bass>13</bass>
                  </harmonyInfo></Harmony><Rest><durationType>half</durationType></Rest>
                  <Harmony><harmonyType>2</harmonyType><root>19</root><name>7</name><bass>18</bass></Harmony>
                  <Rest><durationType>half</durationType></Rest>
                </voice><voice>
                  <KeySig><concertKey>2</concertKey><mode>major</mode></KeySig>
                  <Rest><durationType>half</durationType></Rest>
                  <KeySig><concertKey>-3</concertKey><mode>minor</mode></KeySig>
                  <Rest><durationType>half</durationType></Rest>
                </voice></Measure><Measure><voice>
                  <Harmony><harmonyType>2</harmonyType><root>12</root><name>m</name></Harmony>
                  <Rest><durationType>half</durationType></Rest>
                  <Harmony><harmonyType>2</harmonyType><name>6sus4</name></Harmony>
                  <Rest><durationType>half</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.engrave(score, 100);
        var labels = scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).map(Scene.Label::value).toList();
        var svg = Svg.render(scene, new byte[0]);
        if (!labels.equals(List.of("♭77/3♭", "♯57/1♯", "5m", "6sus4"))
                || !svg.contains(">/</text>") || !svg.contains(">7</text>"))
            throw new AssertionError("Key-relative chord numbers: " + labels);
    }

    private static void nativeSides(String style, List<String> below) throws Exception {
        String source = """
                <museScore version="4.00"><Score><Style>%s</Style><Staff><Measure><voice>
                  <Harmony><root>14</root><base>15</base><bass>13</bass></Harmony><Rest><durationType>quarter</durationType></Rest>
                  <Harmony><harmonyType>1</harmonyType><name>V7</name></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                  <Harmony><harmonyType>2</harmonyType><name>57</name></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                  <Harmony><placement>above</placement><harmonyType>1</harmonyType><name>I</name></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """.formatted(style);
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.engrave(score, 95);
        double staff = scene.anchors().get(0).top();
        var labels = scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).toList();
        if (labels.size() != 4 || labels.stream().anyMatch(l -> below.contains(l.value()) ? l.y() < staff + 4 : l.y() > staff))
            throw new AssertionError("Native harmony side: " + labels);
    }

    private static void nativeSpelling(String style, List<String> expected) throws Exception {
        String source = """
                <museScore version="4.00"><Score><Style>%s</Style><Staff><Measure><voice>
                  <Harmony><rootCase>1</rootCase><bassCase>2</bassCase><harmonyInfo>
                    <root>-1</root><name>m7</name><bass>15</bass>
                  </harmonyInfo></Harmony><Rest><durationType>quarter</durationType></Rest>
                  <Harmony><root>14</root><name>maj7</name><base>-1</base><bassCase>1</bassCase></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                  <Harmony><name>N.C.</name></Harmony><Rest><durationType>half</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """.formatted(style);
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.engrave(score, 95);
        var labels = scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).map(Scene.Label::value).toList();
        String svg = Svg.render(scene, new byte[0]);
        if (!labels.equals(expected) || !svg.contains(">7</text>") || !svg.contains(">♭♭</text>"))
            throw new AssertionError("Native chord case and double-flats: " + labels);
    }

    private static void chordAlignment() throws Exception {
        var source = new StringBuilder("<score-partwise><part><measure>");
        for (String align : List.of("left", "center", "right")) source.append("""
                <harmony><root><root-step>B</root-step><root-alter>-1</root-alter></root>
                  <kind halign="%s">major-seventh</kind></harmony>
                <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
                """.formatted(align));
        source.append("</measure></part></score-partwise>");
        var score = MusicXml.read(new ByteArrayInputStream(source.toString().getBytes(StandardCharsets.UTF_8)));
        var scene = Layout.engrave(score, 80);
        int count = 0;
        double end = 0;
        for (var item : scene.ink()) {
            if (!(item instanceof Scene.Label label) || label.mark() != HARMONY) continue;
            double width = HarmonyLayout.width(label.value(), label.stacks(), label.style());
            double anchor = label.x() + (count == 0 ? .5 : count == 1 ? width / 2 : width - .5);
            if (Math.abs(anchor - scene.anchors().get(count).x()) > .001 || label.x() < end + .45)
                throw new AssertionError("Chord alignment must reserve both sides of the notehead");
            end = label.x() + width;
            count++;
        }
        if (count != 3) throw new AssertionError("Missing aligned chords");

        String nativeXml = """
                <museScore version="4.0"><Score><Staff><Measure><voice>
                  <Harmony><root>14</root><name>maj7</name><bass>19</bass></Harmony>
                  <Rest><durationType>half</durationType></Rest>
                  <Harmony><harmonyType>2</harmonyType><root>15</root><name>m7</name></Harmony>
                  <Rest><durationType>half</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        score = MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8))), null);
        scene = Layout.engrave(score, 80);
        count = 0;
        for (var item : scene.ink()) {
            if (!(item instanceof Scene.Label label) || label.mark() != HARMONY) continue;
            double center = label.x() + HarmonyLayout.width(label.value(), label.stacks(), label.style()) / 2;
            if (Math.abs(center - scene.anchors().get(count++).x()) > .001)
                throw new AssertionError("Center native chord names and resolved numbers over the beat");
        }
        if (count != 2) throw new AssertionError("Missing native chords");
        for (String side : List.of("left", "right")) {
            String aligned = nativeXml.replace("<Staff>", "<Style><chordSymPosition>" + side
                    + "</chordSymPosition></Style><Staff>");
            score = MuseScore.read(Xml.parse(new ByteArrayInputStream(aligned.getBytes(StandardCharsets.UTF_8))), null);
            for (var direction : score.staves().get(0).get(0).directions())
                if (!direction.harmonyAlign().name().equalsIgnoreCase(side))
                    throw new AssertionError("Honor native chord position after resolving number charts");
        }

        // A centered chord can borrow clear space to the left of a barline
        // without pushing the notes out of their original rhythmic positions.
        String beat = "<note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type></note>";
        String chord = "<harmony><root><root-step>F</root-step></root><kind halign='center'>dominant</kind></harmony>";
        String xml = "<score-partwise><part>" + ("<measure>" + chord + beat.repeat(4) + "</measure>").repeat(3)
                + "</part></score-partwise>";
        var bare = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.replace(chord, "")
                .getBytes(StandardCharsets.UTF_8))), 105);
        var chart = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), 105);
        for (int i = 0; i < 12; i++)
            if (Math.abs(bare.anchors().get(i).x() - chart.anchors().get(i).x()) > .01)
                throw new AssertionError("A short centered chord should not shift the beat");
    }

    private static void denseChart() throws Exception {
        var bars = new StringBuilder();
        for (int i = 1; i <= 6; i++) {
            bars.append("<measure number='").append(i).append("'>");
            if (i == 1) bars.append("<attributes><divisions>1</divisions></attributes>");
            for (String step : List.of("D", "G", "C", "A")) {
                bars.append("""
                        <harmony><root><root-step>%s</root-step></root><kind>major-seventh</kind>
                          <bass><bass-step>E</bass-step></bass></harmony>
                        <note><pitch><step>%s</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
                        """.formatted(step, step));
            }
            bars.append("</measure>");
        }
        String xml = "<score-partwise><part-list><score-part id='P'><part-name>Piano</part-name></score-part></part-list>"
                + "<part id='P'>" + bars + "</part></score-partwise>";
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        int count = 0;
        for (var page : Layout.pages(score, score.paper())) {
            Scene.Label previous = null;
            for (var ink : page.scene().ink()) {
                if (!(ink instanceof Scene.Label label) || label.mark() != HARMONY) continue;
                if (previous != null && label.x() > previous.x() && (Math.abs(label.y() - previous.y()) > .01
                        || label.x() < previous.x() + HarmonyLayout.width(previous.value(), previous.stacks()) + .45))
                    throw new AssertionError("Adjacent chord names need horizontal space on the same baseline");
                previous = label;
                count++;
            }
        }
        if (count != 24) throw new AssertionError("Missing chord names");
        String fast = xml.replace("quarter", "eighth").replace("<divisions>1</divisions>",
                "<divisions>2</divisions><time><beats>4</beats><beat-type>8</beat-type></time>");
        var pocket = MusicXml.read(new ByteArrayInputStream(fast.getBytes(StandardCharsets.UTF_8)));
        for (int width : List.of(30, 31)) {
            var scene = Layout.engrave(pocket, width);
            if (scene.ink().stream().noneMatch(op -> op instanceof Scene.Caption caption
                    && caption.role() == Credits.Role.INSTRUMENT && caption.size() >= 1.2))
                throw new AssertionError("Keep the instrument name readable on narrow pages");
        }
        long narrow = Layout.engrave(score, 35).ink().stream()
                .filter(i -> i instanceof Scene.Label l && l.mark() == HARMONY).count();
        if (narrow != count) throw new AssertionError("Keep all chord names on a narrow staff");
    }

    private static void roman() throws Exception {
        String dominant = "<numeral><numeral-root text='V'>5</numeral-root></numeral><kind>dominant</kind>";
        String minor = "<numeral><numeral-root text='ii'>2</numeral-root></numeral><kind>minor</kind>";
        check("V7/ii", dominant + minor);
        String local = "<numeral-key><numeral-fifths>-2</numeral-fifths><numeral-mode>major</numeral-mode></numeral-key>";
        String applied = dominant.replace("</numeral>", local + "</numeral>") + "<inversion>1</inversion>" + minor;
        var keyed = check("B♭: V65/ii", applied);
        if (!keyed.get(2).getAttribute("x").equals(keyed.get(3).getAttribute("x")))
            throw new AssertionError("Local key preserves figured inversion");
        var numeric = check("B♭: 57", dominant.replace("text='V'", "text='5'").replace("</numeral>", local + "</numeral>"));
        if (numeric.size() != 3 || !numeric.get(1).getTextContent().equals("5")
                || Double.parseDouble(numeric.get(2).getAttribute("y")) >= Double.parseDouble(numeric.get(1).getAttribute("y")))
            throw new AssertionError("Number chart extensions rise above the root");
        String chart = dominant.replace("text='V'", "text='5'").replace("</numeral>", local + "</numeral>");
        var bass = check("B♭: 57/♭3", chart + """
                <bass><bass-step text="3">E</bass-step><bass-alter location="left">-1</bass-alter></bass>
                """);
        if (!bass.stream().map(Element::getTextContent).toList().equals(List.of("B♭: ", "5", "7", "/", "♭", "3")))
            throw new AssertionError("Keyed number chart with left-hand alteration");
        var on = check("B♭: 57 on 3♯", chart + """
                <bass><bass-separator> on </bass-separator><bass-step text="3">E</bass-step><bass-alter>1</bass-alter></bass>
                """);
        if (!on.stream().map(Element::getTextContent).toList().equals(List.of("B♭: ", "5", "7", " on ", "3", "♯")))
            throw new AssertionError("Numbered bass with explicit separator");
        check("♭6maj7", "<numeral><numeral-root>6</numeral-root><numeral-alter>-1</numeral-alter></numeral>"
                + "<kind>major-seventh</kind>");
        check("V65/ii", applied.replace("<numeral-key>", "<numeral-key print-object='no'>"));
        check("f♯: V65/ii", applied.replace("-2", "3").replace("major", "harmonic minor"));
        check("V7/b♭: ii", dominant + minor.replace("</numeral>", local.replace("-2", "-5")
                .replace("major", "melodic minor") + "</numeral>"));
        check("V7/ii", "<function>V</function><kind>dominant</kind><function>ii</function><kind>minor</kind>");
        if (check("57/G", dominant.replace("text='V'", "") + "<bass><bass-step>G</bass-step></bass>").size() != 4)
            throw new AssertionError("Number chart with slash bass");
        if (check("123", "<function>123</function><kind>major</kind>").size() != 1)
            throw new AssertionError("Preserve unrelated numeric text");
        check("2m", minor.replace("text='ii'", "text='2'"));
        check("2m", minor.replace("text='ii'", ""));
        check("iiMin", minor.replace("<kind>", "<kind text='Min'>"));
        check("viiø7", "<function>vii</function><kind>half-diminished</kind>");
        check("V6/5", dominant + "<inversion text='6/5'>1</inversion>");
        var written = check("V6/5/ii", dominant + "<inversion text='6/5'>1</inversion>" + minor);
        if (!written.stream().map(Element::getTextContent).toList().equals(List.of("V", "6/5", "/", "ii")))
            throw new AssertionError("An explicit inversion slash belongs to its figure");
        for (String interval : List.of("9", "11", "13")) {
            String kind = interval.equals("9") ? "ninth" : interval + "th";
            var raised = check("Vmaj" + interval + "/ii", dominant.replace("dominant", "major-" + kind) + minor);
            double root = Double.parseDouble(raised.get(0).getAttribute("y"));
            if (raised.size() != 5 || !raised.get(2).getTextContent().equals(interval)
                    || Double.parseDouble(raised.get(2).getAttribute("y")) >= root)
                throw new AssertionError("A compound interval is one raised number");
        }
        check("V43", dominant + "<inversion>2</inversion>");
        check("V42", dominant + "<inversion>3</inversion>");
        check("ii64", minor + "<inversion>2</inversion>");
        var figures = check("V65/ii", dominant + "<inversion>1</inversion>" + minor);
        if (!figures.get(1).getAttribute("x").equals(figures.get(2).getAttribute("x"))
                || Double.parseDouble(figures.get(1).getAttribute("y")) >= Double.parseDouble(figures.get(2).getAttribute("y")))
            throw new AssertionError("Inversion figures share one column");
    }
}
