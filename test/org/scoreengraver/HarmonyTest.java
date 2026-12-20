package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.Mark.HARMONY;

/** Exercise MusicXML chord spelling through the public reader, layout and SVG output. */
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

    public static void main(String[] args) throws Exception {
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
        String name = "C♯m7/G♯";
        var frame = new FretDiagram(1, 4, List.of(FretDiagram.Marker.NONE, FretDiagram.Marker.NONE), List.of(), List.of());
        var diagram = new Scene.Diagram(20, 10, name, frame);
        var scene = new Scene(40, 30, List.of(diagram), List.of());
        var svg = Svg.render(scene, new byte[0]);
        var document = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var label = Xml.children(document, "text").get(0);
        if (!label.getTextContent().equals("C")
                || Math.abs(Double.parseDouble(label.getAttribute("x")) + frame.halfWidth(name) - diagram.x()) > 1e-6)
            throw new AssertionError("Fret diagram chord centering");
        roman();
        denseChart();
        diagramLegend();
        diagramShapes();
        nativeDotReset();
        shapeDimensions();
        barreStyles();
        diagramAlignment();
        diagramSpacing();
        frameDimensions();
        multipleFingerings();
        extendedBoard();
        nativeDiagramStyle();
        nativeNumbers();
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

    private static void nativeDiagramStyle() throws Exception {
        String source = """
                <museScore version="4.00"><Score><Style>
                  <fretStringSpacing>1.1</fretStringSpacing><fretFretSpacing>1.3</fretFretSpacing>
                  <fretNutThickness>0.55</fretNutThickness><fretDotSpatiumSize>0.35</fretDotSpatiumSize>
                  <fretMag>1.5</fretMag><fretNut>0</fretNut><fretPlacement>1</fretPlacement>
                  <fretOrientation>1</fretOrientation><fretNumPos>1</fretNumPos>
                  <fretUseCustomSuffix>1</fretUseCustomSuffix><fretCustomSuffix>fr.</fretCustomSuffix>
                </Style><Staff><Measure><voice>
                  <FretDiagram><fretOffset>4</fretOffset><Harmony><root>14</root></Harmony>
                    <fretDiagram><string no="1"><dot fret="2">normal</dot></string></fretDiagram>
                  </FretDiagram><Rest><durationType>half</durationType></Rest>
                  <FretDiagram><mag>1</mag><showNut>1</showNut><placement>above</placement>
                    <fretDiagram><string no="2"><marker>circle</marker></string></fretDiagram>
                  </FretDiagram><Rest><durationType>half</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.engrave(score, 95);
        var diagrams = scene.ink().stream().filter(Scene.Diagram.class::isInstance).map(Scene.Diagram.class::cast).toList();
        var box = diagrams.get(0);
        var local = diagrams.get(1);
        double staff = scene.anchors().get(0).top();
        if (!box.frame().horizontal() || box.frame().nut() || !local.frame().nut() || local.frame().scale() != 1
                || box.frame().gridHeight() != local.frame().gridHeight() * 1.5
                || Math.abs(box.frame().gridWidth() - 7.8) > 1e-6 || Math.abs(local.frame().gridWidth() - 5.435) > 1e-6
                || Math.abs(local.frame().gridHeight() - 5.5) > 1e-6 || box.frame().geometry().dotDiameter() != .35
                || box.top() < staff + 4 || local.top() > staff || !box.name().isEmpty()
                || scene.ink().stream().noneMatch(i -> i instanceof Scene.Label l && l.value().equals("C") && l.y() < staff))
            throw new AssertionError("Board style, chord side or local override");
        var svg = Svg.render(scene, new byte[0]);
        if (!svg.contains("scale(1.5)") || !svg.contains(">5fr.</text>") || !box.frame().legend().right())
            throw new AssertionError("Right-hand fret legend and magnification");
    }

    private static void extendedBoard() throws Exception {
        String input = """
                <Score><Style><fretStyleExtended>1</fretStyleExtended><fretFretSpacing>1.3</fretFretSpacing>
                  <fretOrientation>%d</fretOrientation><fretMag>1.5</fretMag>
                </Style><FretDiagram><fretOffset>4</fretOffset></FretDiagram></Score>
                """;
        for (int direction = 0; direction <= 1; direction++) {
            var root = Xml.parse(new ByteArrayInputStream(input.formatted(direction).getBytes(StandardCharsets.UTF_8)));
            var frame = DiagramReader.nativeItem(Xml.children(root, "FretDiagram").get(0), DiagramReader.Defaults.read(root));
            double length = direction == 0 ? frame.gridHeight() : frame.gridWidth();
            if (Math.abs(length - 4.5 * 1.3 * 1.5) > 1e-6 || Math.abs(frame.fretCenter(4) - 3.5 * 1.3) > 1e-6)
                throw new AssertionError("Extended strings must not move fret centers");
        }
    }

    private static void multipleFingerings() throws Exception {
        String source = """
                <frame><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                  <frame-note><string>2</string><fret>1</fret><fingering>1</fingering></frame-note>
                  <frame-note><string>2</string><fret>3</fret><fingering>3</fingering></frame-note>
                </frame>
                """;
        var grid = DiagramReader.musicXml(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))));
        for (boolean horizontal : List.of(false, true)) {
            var frame = new FretDiagram(1, 4, grid.markers(), grid.dots(), grid.barres(), horizontal);
            var scene = new Scene(24, 24, List.of(new Scene.Diagram(12, 1, "", frame)), List.of());
            var svg = Xml.parse(new ByteArrayInputStream(Svg.render(scene, new byte[0]).getBytes(StandardCharsets.UTF_8)));
            var labels = Xml.children(svg, "text");
            String axis = horizontal ? "x" : "y";
            double first = Double.parseDouble(labels.get(0).getAttribute(axis));
            double second = Double.parseDouble(labels.get(1).getAttribute(axis));
            double edge = horizontal ? 12 + frame.halfWidth("") : 1 + frame.height("");
            if (second - first < 1 || second >= edge)
                throw new AssertionError("Stacked fingering placement");
        }
    }

    private static void frameDimensions() throws Exception {
        String xml = """
                <frame %s><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                  <frame-note><string>1</string><fret>1</fret><fingering>1</fingering></frame-note>
                </frame>
                """;
        for (String attributes : List.of("width='52.5'", "height='43'", "width='22' height='20'", "")) {
            var root = Xml.parse(new ByteArrayInputStream(xml.formatted(attributes).getBytes(StandardCharsets.UTF_8)));
            var frame = DiagramReader.musicXml(root);
            double width = attributes.contains("52.5") ? 5.25 : attributes.contains("22") ? 2.2 : 3.9;
            double height = attributes.contains("43") ? 4.3 : attributes.contains("20") ? 2 : 3.735;
            if (Math.abs(frame.gridWidth() - width) > 1e-6 || Math.abs(frame.gridHeight() - height) > 1e-6
                    || frame.geometry().dotDiameter() >= Math.min(frame.geometry().stringGap(), frame.geometry().fretGap()))
                throw new AssertionError("Independent frame dimensions: " + attributes);
        }
    }

    private static void diagramSpacing() throws Exception {
        String source = """
                <museScore version="4.00"><Score><Style>
                  <harmonyFretDist>3</harmonyFretDist><fretY>5</fretY><fretMinDistance>2</fretMinDistance>
                </Style><Staff><Measure><voice>
                  <FretDiagram><mag>1.5</mag><Harmony><root>14</root></Harmony></FretDiagram>
                  <Rest><durationType>half</durationType></Rest>
                  <FretDiagram><placement>below</placement><Harmony><placement>below</placement><root>15</root></Harmony>
                  </FretDiagram><Rest><durationType>half</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.engrave(score, 95);
        var boxes = scene.ink().stream().filter(Scene.Diagram.class::isInstance).map(Scene.Diagram.class::cast).toList();
        double staff = scene.anchors().get(0).top();
        var above = boxes.get(0);
        var below = boxes.get(1);
        if (above.top() + above.frame().height(above.name()) > staff - 5 + 1e-6 || below.top() < staff + 9 - 1e-6)
            throw new AssertionError("Staff spacing on both sides");
        for (var box : boxes) {
            var frame = box.frame();
            double gap = frame.gridTop(box.name()) - HarmonyLayout.ASCENT - frame.scale() * frame.topRule() / 2;
            if (Math.abs(gap - 3) > 1e-6 || frame.spacing().clearance() != 2)
                throw new AssertionError("Fretboard distances in staff spaces");
        }
    }

    private static void diagramAlignment() throws Exception {
        String name = "Cmaj7/G";
        double width = HarmonyLayout.width(name, List.of());
        for (var align : Scene.Align.values()) {
            String input = """
                    <Score><Style><chordAlignmentToFretboard>%s</chordAlignmentToFretboard><fretMag>1.25</fretMag></Style>
                      <FretDiagram><strings>4</strings></FretDiagram>
                    </Score>
                    """.formatted(align.name().toLowerCase(java.util.Locale.ROOT));
            var root = Xml.parse(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
            var frame = DiagramReader.nativeItem(Xml.children(root, "FretDiagram").get(0), DiagramReader.Defaults.read(root));
            var scene = new Scene(30, 20, List.of(new Scene.Diagram(15, 1, name, frame)), List.of());
            var svg = Xml.parse(new ByteArrayInputStream(Svg.render(scene, new byte[0]).getBytes(StandardCharsets.UTF_8)));
            double left = Double.parseDouble(Xml.children(svg, "text").get(0).getAttribute("x"));
            double expected = 15 - switch (align) {
                case LEFT -> frame.gridWidth() / 2;
                case CENTER -> width / 2;
                case RIGHT -> width - frame.gridWidth() / 2;
            };
            double reach = Math.max(15 - left, left + width - 15);
            if (Math.abs(left - expected) > 1e-6 || frame.halfWidth(name) < reach - 1e-6)
                throw new AssertionError("Diagram name extent: " + align);
        }
    }

    private static void barreStyles() throws Exception {
        String input = """
                <Score><Style><barreLineWidth>0.45</barreLineWidth><barreAppearanceSlur>%d</barreAppearanceSlur></Style>
                  <FretDiagram><fretDiagram>
                    <string no="2"><dot fret="3">square</dot></string>
                    <barre start="1" end="4">1</barre>
                  </fretDiagram></FretDiagram>
                </Score>
                """;
        for (int slur = 0; slur <= 1; slur++) {
            var root = Xml.parse(new ByteArrayInputStream(input.formatted(slur).getBytes(StandardCharsets.UTF_8)));
            var frame = DiagramReader.nativeItem(Xml.children(root, "FretDiagram").get(0), DiagramReader.Defaults.read(root));
            var scene = new Scene(20, 20, List.of(new Scene.Diagram(10, 1, "", frame)), List.of());
            var svg = Svg.render(scene, new byte[0]);
            // Four covered strings, one with its own square stop at a higher fret.
            if (frame.geometry().barreLineWidth() != .45 || svg.contains("BarreSlur") != (slur == 1)
                    || svg.split("FretDiagram").length - 1 != (slur == 1 ? 3 : 1)
                    || !svg.contains("FretSquare"))
                throw new AssertionError("Barre appearance and implied stops");
        }
    }

    private static void shapeDimensions() throws Exception {
        String input = """
                <Score><Style><fretStringSpacing>1.1</fretStringSpacing><fretDotSpatiumSize>0.35</fretDotSpatiumSize></Style>
                  <FretDiagram><fretDiagram>
                    <string no="0"><marker>circle</marker></string>
                    <string no="1"><dot fret="2">cross</dot></string>
                    <string no="2"><dot fret="1">square</dot></string>
                    <string no="3"><dot fret="3">triangle</dot></string>
                  </fretDiagram></FretDiagram>
                </Score>
                """;
        var root = Xml.parse(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
        var frame = DiagramReader.nativeItem(Xml.children(root, "FretDiagram").get(0), DiagramReader.Defaults.read(root));
        var scene = new Scene(20, 20, List.of(new Scene.Diagram(10, 1, "", frame)), List.of());
        var svg = Xml.parse(new ByteArrayInputStream(Svg.render(scene, new byte[0]).getBytes(StandardCharsets.UTF_8)));
        int stops = 0;
        for (var path : Xml.children(svg, "path")) {
            String tag = path.getAttribute("class");
            if (!List.of("FretSquare", "FretTriangle", "FretCross").contains(tag)) continue;
            stops++;
            var points = path.getAttribute("d").split("[MLZ ]+");
            var xs = new java.util.DoubleSummaryStatistics();
            for (int i = 1; i < points.length; i += 2) xs.accept(Double.parseDouble(points[i]));
            double pen = Double.parseDouble(path.getAttribute("stroke-width"));
            if (Math.abs(xs.getMax() - xs.getMin() - .35) > 1e-6
                    || Math.abs(pen - (tag.equals("FretCross") ? .144 : .096)) > 1e-6)
                throw new AssertionError("Shape dimensions: " + tag);
        }
        if (stops != 3 || Math.abs(frame.markerRadius() - .44) > 1e-6)
            throw new AssertionError("Fret shape and marker scaling");
    }

    private static void nativeDotReset() throws Exception {
        String source = """
                <FretDiagram>
                  <string no="0"><marker>111</marker><dot>0</dot></string>
                  <string no="1"><dot>1</dot><dot>0</dot></string>
                  <string no="2"><dot>0</dot><dot>2</dot></string>
                  <string no="3"><marker>88</marker></string>
                </FretDiagram>
                """;
        var defaults = new DiagramReader.Defaults(4, 4, false);
        var legacy = DiagramReader.nativeItem(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), defaults);
        String modern = """
                <FretDiagram><fretDiagram>
                  <string no="0"><marker>circle</marker><dot fret="0">normal</dot></string>
                  <string no="1"><dot fret="1">normal</dot><dot fret="0">normal</dot></string>
                  <string no="2"><dot fret="2">normal</dot><dot fret="-1">normal</dot></string>
                  <string no="3"><marker>cross</marker></string>
                </fretDiagram></FretDiagram>
                """;
        var parsed = DiagramReader.nativeItem(Xml.parse(new ByteArrayInputStream(modern.getBytes(StandardCharsets.UTF_8))), defaults);
        if (!legacy.equals(parsed) || !parsed.dots().equals(List.of(new FretDiagram.Dot(2, 2, "")))
                || parsed.markers().get(0) != FretDiagram.Marker.OPEN || parsed.markers().get(3) != FretDiagram.Marker.MUTED)
            throw new AssertionError("Native dot reset must preserve markers and neighboring strings");
    }

    private static void diagramShapes() throws Exception {
        String input = """
                <FretDiagram><fretDiagram>
                  <string no="0"><dot fret="2">cross</dot></string>
                  <string no="1"><marker>cross</marker></string>
                  <string no="2"><dot fret="2">square</dot></string>
                  <string no="3"><dot fret="3">triangle</dot></string>
                  <string no="4"><dot>2</dot></string>
                  <barre start="0" end="-1">1</barre>
                </fretDiagram></FretDiagram>
                """;
        var frame = DiagramReader.nativeItem(Xml.parse(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8))),
                new DiagramReader.Defaults(6, 4, true));
        var shapes = frame.dots().stream().map(FretDiagram.Dot::shape).toList();
        if (!shapes.equals(List.of(FretDiagram.DotShape.CROSS, FretDiagram.DotShape.SQUARE,
                FretDiagram.DotShape.TRIANGLE, FretDiagram.DotShape.ROUND))
                || frame.markers().get(1) != FretDiagram.Marker.MUTED)
            throw new AssertionError("Preserve explicit mute and native dot shapes");
        var scene = new Scene(20, 20, List.of(new Scene.Diagram(10, 1, "", frame)), List.of());
        var svg = Svg.render(scene, new byte[0]);
        if (!svg.contains("FretCross") || !svg.contains("FretSquare") || !svg.contains("FretTriangle"))
            throw new AssertionError("Missing fret shapes");

        String old = """
                <FretDiagram><strings>4</strings><barre>1</barre>
                  <string no="0"><marker>88</marker></string>
                  <string no="3"><dot>3</dot></string>
                  <string no="1"><dot>2</dot></string>
                  <string no="2"><dot>2</dot></string>
                </FretDiagram>
                """;
        var defaults = new DiagramReader.Defaults(6, 4, false);
        var barred = DiagramReader.nativeItem(Xml.parse(new ByteArrayInputStream(old.getBytes(StandardCharsets.UTF_8))), defaults);
        if (!barred.barres().equals(List.of(new FretDiagram.Barre(1, 3, 2)))
                || !barred.dots().equals(List.of(new FretDiagram.Dot(3, 3, ""))))
            throw new AssertionError("Legacy barre position follows the first stopped string");
        var plain = old.replace("<barre>1", "<barre>0");
        if (!DiagramReader.nativeItem(Xml.parse(new ByteArrayInputStream(plain.getBytes(StandardCharsets.UTF_8))),
                defaults).barres().isEmpty()) throw new AssertionError("Disabled barre");
    }

    private static void diagramLegend() throws Exception {
        String input = """
                <frame unplayed="–"><frame-strings>4</frame-strings><frame-frets>4</frame-frets>
                  <first-fret text="V fr." location="right">5</first-fret>
                  <frame-note><string>2</string><fret>6</fret></frame-note>
                </frame>
                """;
        var frame = DiagramReader.musicXml(Xml.parse(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8))));
        var hidden = input.replace("V fr.", "").replace("–", "");
        var quiet = DiagramReader.musicXml(Xml.parse(new ByteArrayInputStream(hidden.getBytes(StandardCharsets.UTF_8))));
        if (frame.firstFret() != 5 || frame.dots().get(0).fret() != 2 || frame.halfWidth("") <= quiet.halfWidth("")
                || !quiet.legend().position().isEmpty() || quiet.markers().contains(FretDiagram.Marker.MUTED))
            throw new AssertionError("Display spelling must not change absolute fret positions");
        var scene = new Scene(60, 20, List.of(new Scene.Diagram(10, 1, "", frame),
                new Scene.Diagram(30, 1, "", quiet)), List.of());
        var xml = Svg.render(scene, new byte[0]);
        var labels = Xml.children(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), "text");
        if (labels.size() != 4 || labels.stream().filter(l -> l.getTextContent().equals("–")).count() != 3)
            throw new AssertionError("Unplayed strings or hidden fret number");
        var position = labels.stream().filter(l -> l.getTextContent().equals("V fr.")).findFirst().orElseThrow();
        if (Double.parseDouble(position.getAttribute("x")) <= 10 + frame.gridWidth() / 2)
            throw new AssertionError("Expected a right-side fret label");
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
        check("V43", dominant + "<inversion>2</inversion>");
        check("V42", dominant + "<inversion>3</inversion>");
        check("ii64", minor + "<inversion>2</inversion>");
        var figures = check("V65/ii", dominant + "<inversion>1</inversion>" + minor);
        if (!figures.get(1).getAttribute("x").equals(figures.get(2).getAttribute("x"))
                || Double.parseDouble(figures.get(1).getAttribute("y")) >= Double.parseDouble(figures.get(2).getAttribute("y")))
            throw new AssertionError("Inversion figures share one column");
    }
}
