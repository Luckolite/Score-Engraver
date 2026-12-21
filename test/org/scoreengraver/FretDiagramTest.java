package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.w3c.dom.Element;

/** Native and MusicXML board semantics, physical extents and SVG artwork. */
final class FretDiagramTest {
    private FretDiagramTest() {}

    static void run() throws Exception {
        chordCenter();
        diagramLegend();
        diagramShapes();
        nativeDotReset();
        shapeDimensions();
        barreStyles();
        diagramAlignment();
        oneSidedLegends();
        diagramSpacing();
        nativeStandardLegendGaps();
        frameDimensions();
        multipleFingerings();
        authoredFrameFingerings();
        frameFingerOffsets();
        absoluteFrameFingerings();
        harmonyAndFrameAnchors();
        extendedBoard();
        outerStrings();
        nativeDiagramStyle();
        authoredDiagramPositions();
        nativeGridDefaults();
        nativeBoardStaffScale();
        nativeMarkerSizes();
        diagramColorsAndNumbers();
        nativeHorizontalControls();
        nativeFingerings();
        musicXmlBarreEndpoints();
    }

    private static void authoredDiagramPositions() throws Exception {
        String nativeScore = """
                <museScore version="4.70"><Score><Staff><Measure><voice>
                <FretDiagram>%s<Harmony>%s<root>14</root><name>7</name></Harmony>
                <string no="2"><dot>2</dot></string></FretDiagram>
                <Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var base = Layout.engrave(MuseScore.read(parse(nativeScore.formatted("", "")), null), 100);
        var moved = Layout.engrave(MuseScore.read(parse(nativeScore.formatted("<offset x='2' y='-4'/>",
                "<offset x='8' y='-8'/>")), null), 100);
        var a = firstDiagram(base);
        var b = firstDiagram(moved);
        if (Math.abs((b.x() - moved.anchors().get(0).x()) - (a.x() - base.anchors().get(0).x()) - 2) > .001
                || Math.abs(gridBottom(b) - moved.anchors().get(0).top() + 5) > .001)
            throw new AssertionError("Native board offset moves its grid and attached legend together");
        String below = "<placement>below</placement>";
        var bottomBase = Layout.engrave(MuseScore.read(parse(nativeScore.formatted(below, "")), null), 100);
        var bottomMove = Layout.engrave(MuseScore.read(parse(nativeScore.formatted(
                below + "<offset x='2' y='4'/>", "<offset x='8' y='-8'/>")), null), 100);
        var diagram = firstDiagram(bottomMove);
        var legend = bottomMove.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.HARMONY).findFirst().orElseThrow();
        if (Math.abs((diagram.top() - bottomMove.anchors().get(0).top())
                - (firstDiagram(bottomBase).top() - bottomBase.anchors().get(0).top())) > .001
                || Math.abs(legend.x() + HarmonyLayout.width(legend.value(), legend.stacks(), legend.style(), legend.harmonyStructure()) / 2
                - diagram.x()) > .001)
            throw new AssertionError("Automatic below-board placement clears the staff while its separate chord follows x");
        var manual = Layout.engrave(MuseScore.read(parse(nativeScore.formatted(
                below + "<autoplace>0</autoplace><offset x='2' y='8'/>", "")), null), 100);
        if (Math.abs(gridBottom(firstDiagram(manual)) - manual.anchors().get(0).top() - 7) > .001)
            throw new AssertionError("Manual native board position is kept when automatic placement is disabled");

        String xml = """
                <score-partwise><part><measure><harmony><root><root-step>C</root-step></root><kind>major</kind>
                <frame default-x="%d" default-y="70" relative-x="5" relative-y="5">
                  <frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                  <frame-note><string>3</string><fret>2</fret></frame-note>
                </frame></harmony><note><pitch><step>G</step><octave>4</octave></pitch>
                <duration>4</duration><type>whole</type></note></measure>
                <measure><note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
                <note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note></measure>
                </part></score-partwise>
                """;
        var left = Layout.engrave(MusicXml.read(parse(xml.formatted(100))), 100);
        var right = Layout.engrave(MusicXml.read(parse(xml.formatted(120))), 100);
        var leftDiagram = firstDiagram(left);
        if (Math.abs(leftDiagram.top() + leftDiagram.frame().gridTop(leftDiagram.name(), leftDiagram.stacks())
                - left.anchors().get(0).top() + 7.5) > .001
                || Math.abs(firstDiagram(right).x() - leftDiagram.x() - 2) > .001)
            throw new AssertionError("MusicXML frame default and relative coordinates refer to its grid");
    }

    private static void nativeBoardStaffScale() throws Exception {
        String xml = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score>
                <Style><Spatium>1.75</Spatium><fretStringSpacing>.7</fretStringSpacing><fretFretSpacing>.7</fretFretSpacing>
                <fretDotSpatiumSize>.5</fretDotSpatiumSize><fretNutThickness>.3</fretNutThickness></Style>
                <Part><Staff id="1"><StaffType group="pitched"><mag>%s</mag></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice><FretDiagram><mag>%s</mag><fretShowFingering>1</fretShowFingering>
                <fretFingering>1,0,2,0,3,0</fretFingering><fretDiagram><string no="2"><marker>circle</marker></string>
                <string no="3"><dot fret="2">normal</dot></string></fretDiagram></FretDiagram>
                <Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (double staff : new double[]{.5, .7, 1, 1.3})
            for (double mag : new double[]{1, 1.25}) {
                var score = MuseScore.read(parse(xml.formatted(staff, mag)), null);
                var direction = score.staves().get(0).get(0).directions().get(0);
                var source = direction.diagram();
                var scene = Layout.pages(score, score.paper()).get(0).scene();
                var board = Scene.leaves(scene.ink()).filter(Scene.Diagram.class::isInstance).map(Scene.Diagram.class::cast)
                        .findFirst().orElseThrow();
                var frame = board.frame();
                double factor = scene.anchors().get(0).staffScale() * frame.scale();
                if (Math.abs(frame.geometry().stringGap() * factor - .7 * mag) > .001
                        || Math.abs(frame.geometry().fretGap() * factor - .7 * mag) > .001
                        || Math.abs(frame.geometry().dotDiameter() * factor - .5 * mag) > .001
                        || Math.abs(frame.markerRadius() * factor - .28 * mag) > .001
                        || Math.abs(frame.topRule() * factor - .3 * mag) > .001)
                    throw new AssertionError("Native grid, stops, markers and nut use score staff spaces, independently of staff magnification");
                if (!frame.legend().numberStyle().equals(source.legend().numberStyle())
                        || !frame.fingerings().style().equals(source.fingerings().style()))
                    throw new AssertionError("Native fretboard fonts stay local to their printed staff");
                if (Math.abs(frame.position().coordinates().staffY() * staff + 1) > .001)
                    throw new AssertionError("Native authored board offset uses score spaces");
                if (Math.abs(source.geometry().stringGap() - .7) > .001 || source.geometry().scoreFactor() != 1)
                    throw new AssertionError("Native board geometry remains immutable across layout destinations");
            }
    }

    private static void nativeMarkerSizes() throws Exception {
        String xml = """
                <museScore version="4.70"><Score><Style>
                <fretStringSpacing>%s</fretStringSpacing><fretDotSpatiumSize>%s</fretDotSpatiumSize>
                </Style><Staff><Measure><voice><FretDiagram><fretDiagram>
                <string no="3"><marker>circle</marker></string></fretDiagram></FretDiagram>
                <Rest><durationType>whole</durationType></Rest></voice></Measure></Staff></Score></museScore>
                """;
        for (double gap : new double[]{.3, .4, .7, 1.2})
            for (double dot : new double[]{.25, .5, .8}) {
                var score = MuseScore.read(parse(xml.formatted(gap, dot)), null);
                var board = score.staves().get(0).get(0).directions().get(0).diagram();
                if (Math.abs(board.markerRadius() * 2 - .8 * gap) > .001)
                    throw new AssertionError("Native open and mute marker diameter is eight-tenths of string spacing, independent of stop size");
            }
    }

    private static void nativeGridDefaults() throws Exception {
        String source = """
                <museScore version="%s"><Score>%s<Staff id="1"><Measure>
                <FretDiagram><Harmony><root>14</root></Harmony><string no="2"><dot>2</dot></string></FretDiagram>
                <Rest><durationType>whole</durationType></Rest></Measure></Staff></Score></museScore>
                """;
        for (String version : List.of("2.06", "3.6", "4.00", "4.70")) {
            var scene = Layout.engrave(MuseScore.read(parse(source.formatted(version, "")), null), 100);
            var frame = firstDiagram(scene).frame();
            var geometry = frame.geometry();
            double fret = version.startsWith("4.") ? .7 : .8;
            if (Math.abs(geometry.stringGap() - .7) > .001 || Math.abs(geometry.fretGap() - fret) > .001
                    || Math.abs(geometry.dotDiameter() - .5) > .001 || Math.abs(geometry.nutWidth() - .3) > .001
                    || Math.abs(frame.gridWidth() - 3.5) > .001 || Math.abs(frame.gridHeight() - (.11 + 4 * fret)) > .001)
                throw new AssertionError("Native default board geometry follows the file generation");
        }
        String style = """
                <Style><fretStringSpacing>.9</fretStringSpacing><fretFretSpacing>1.1</fretFretSpacing>
                <fretDotSpatiumSize>.4</fretDotSpatiumSize><fretNutThickness>.55</fretNutThickness></Style>
                """;
        var styled = firstDiagram(Layout.engrave(MuseScore.read(parse(source.formatted("4.70", style)), null), 100)).frame();
        if (Math.abs(styled.gridWidth() - 4.5) > .001 || Math.abs(styled.gridHeight() - 4.635) > .001
                || styled.geometry().dotDiameter() != .4)
            throw new AssertionError("An authored fretboard geometry supersedes native defaults");
    }

    private static void diagramColorsAndNumbers() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Style>%s</Style><Staff><Measure><voice>
                <FretDiagram><fretOffset>4</fretOffset><color r="180" g="30" b="60" a="255"/>
                  <Harmony><root>14</root><color r="30" g="60" b="180" a="255"/></Harmony>
                  <string no="2"><dot>2</dot></string>
                </FretDiagram><Rest><durationType>whole</durationType></Rest></voice></Measure></Staff></Score></museScore>
                """;
        String style = """
                <fretDiagramFretNumberFontSize>18</fretDiagramFretNumberFontSize>
                <fretDiagramFretNumberFontStyle>1</fretDiagramFretNumberFontStyle>
                <fretDiagramFretNumberColor r="20" g="140" b="60" a="255"/>
                """;
        var base = firstDiagram(Layout.engrave(MuseScore.read(parse(source.formatted("")), null), 100));
        var scene = Layout.engrave(MuseScore.read(parse(source.formatted(style)), null), 100);
        var diagram = firstDiagram(scene);
        var number = diagram.frame().legend().numberStyle();
        if (diagram.frame().argb() != 0xffb41e3c || diagram.frame().legend().chordStyle().argb() != 0xff1e3cb4
                || Math.abs(number.size() - 3.51) > .001 || !number.bold()
                || diagram.frame().reach(diagram.name(), diagram.stacks()).left()
                <= base.frame().reach(base.name(), base.stacks()).left())
            throw new AssertionError("Native board foreground and authored fret number style preserve separate chord color");
        String svg = Svg.render(scene, new byte[0]);
        if (!svg.contains("#b41e3c") || !svg.contains("#1e3cb4") || svg.contains("#148c3c")
                || !svg.contains(">5</text>"))
            throw new AssertionError("Board number and grid inherit native board color");
        String xml = """
                <score-partwise><part><measure><harmony color="#112233"><root><root-step>C</root-step></root><kind>major</kind>
                <frame color="#aabbcc"><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                <frame-note><string>2</string><fret>1</fret></frame-note></frame></harmony>
                <note><rest/><duration>4</duration><type>whole</type></note></measure></part></score-partwise>
                """;
        var colored = Layout.engrave(MusicXml.read(parse(xml)), 100);
        var frame = firstDiagram(colored).frame();
        String xmlSvg = Svg.render(colored, new byte[0]);
        if (frame.argb() != 0xffaabbcc || frame.legend().chordStyle().argb() != 0xff112233
                || !xmlSvg.contains("#aabbcc") || !xmlSvg.contains("#112233"))
            throw new AssertionError("MusicXML frame and chord colors remain independent");
    }

    private static void nativeHorizontalControls() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Style>%s</Style><Staff><Measure><voice>
                <FretDiagram>%s<Harmony><root>14</root></Harmony></FretDiagram>
                <Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String horizontal = "<orientation>horizontal</orientation>";
        var base = Layout.engrave(MuseScore.read(parse(source.formatted("", horizontal)), null), 100);
        var board = firstDiagram(base);
        if (!board.frame().horizontal() || Math.abs(gridBottom(board) - base.anchors().get(0).top() + 1.28) > .001
                || Math.abs(board.frame().gridTop(board.name()) - board.frame().chordBaseline(board.name(), board.stacks()) - 1.26) > .001)
            throw new AssertionError("Native rotated board aligns its outer marker rim and chord gap");
        var moved = Layout.engrave(MuseScore.read(parse(source.formatted("", horizontal + "<offset x='2' y='-4'/>")), null), 100);
        if (Math.abs(gridBottom(firstDiagram(moved)) - moved.anchors().get(0).top() + 5.28) > .001
                || Math.abs(firstDiagram(moved).x() - moved.anchors().get(0).x() - 2) > .001)
            throw new AssertionError("Rotated authored offsets follow the board's native horizontal origin");
        var lower = Layout.engrave(MuseScore.read(parse(source.formatted("", horizontal + "<placement>below</placement>")), null), 100);
        var lowerBoard = firstDiagram(lower);
        if (Math.abs(lowerBoard.top() + lowerBoard.frame().gridTop(lowerBoard.name()) - lower.anchors().get(0).top() - 4.83) > .001)
            throw new AssertionError("Rotated below board clears the printed outer string marks");
        var combined = firstDiagram(Layout.engrave(MuseScore.read(parse(source.formatted("", horizontal
                + "<placement>below</placement>").replace("<Harmony>", "<Harmony><placement>below</placement>")), null), 100));
        if (!combined.frame().legend().below()
                || Math.abs(combined.frame().chordBaseline(combined.name(), combined.stacks())
                - combined.frame().gridTop(combined.name(), combined.stacks()) - combined.frame().gridHeight() - 2.32) > .025)
            throw new AssertionError("A rotated board's below legend stays under its outer string marks");
        var distant = firstDiagram(Layout.engrave(MuseScore.read(parse(source.formatted("<harmonyFretDist>2</harmonyFretDist>", horizontal)), null), 100));
        if (Math.abs(distant.frame().gridTop(distant.name()) - distant.frame().chordBaseline(distant.name(), distant.stacks()) - 2.26) > .001)
            throw new AssertionError("Rotated native chord gap follows the authored style");
        String numbered = horizontal + "<fretOffset>4</fretOffset>";
        var left = Layout.engrave(MuseScore.read(parse(source.formatted("", numbered)), null), 100);
        if (Math.abs(gridBottom(firstDiagram(left)) - left.anchors().get(0).top() + 2.4492) > .001)
            throw new AssertionError("An upright number beneath a horizontal board participates in its native anchor");
        String top = "<fretNumPos>1</fretNumPos>";
        var right = firstDiagram(Layout.engrave(MuseScore.read(parse(source.formatted(top, numbered)), null), 100));
        var manual = firstDiagram(Layout.engrave(MuseScore.read(parse(source.formatted(top, numbered + "<autoplace>0</autoplace>")), null), 100));
        if (Math.abs(right.frame().gridTop(right.name()) - right.frame().chordBaseline(right.name(), right.stacks()) - 1.9292) > .001
                || Math.abs(manual.frame().gridTop(manual.name()) - manual.frame().chordBaseline(manual.name(), manual.stacks()) - 1.04) > .001)
            throw new AssertionError("An upright top number clears the chord only with automatic native placement");
    }

    private static Scene.Diagram firstDiagram(Scene scene) {
        return scene.ink().stream().filter(Scene.Diagram.class::isInstance).map(Scene.Diagram.class::cast)
                .findFirst().orElseThrow();
    }

    private static double gridBottom(Scene.Diagram diagram) {
        return diagram.top() + diagram.frame().gridTop(diagram.name(), diagram.stacks()) + diagram.frame().gridHeight();
    }

    private static Element parse(String source) throws Exception {
        return Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
    }

    private static FretDiagram nativeGrid(Element root) {
        return DiagramReader.nativeItem(Xml.children(root, "FretDiagram").get(0), DiagramReader.Defaults.read(root));
    }

    private static void chordCenter() throws Exception {
        String name = "C♯m7/G♯";
        var frame = new FretDiagram(1, 4, List.of(FretDiagram.Marker.NONE, FretDiagram.Marker.NONE), List.of(), List.of());
        var diagram = new Scene.Diagram(20, 10, name, frame);
        var scene = new Scene(40, 30, List.of(diagram), List.of());
        var svg = Svg.render(scene, new byte[0]);
        var document = parse(svg);
        var label = Xml.children(document, "text").get(0);
        if (!label.getTextContent().equals("C")
                || Math.abs(Double.parseDouble(label.getAttribute("x")) + frame.halfWidth(name) - diagram.x()) > 1e-6)
            throw new AssertionError("Fret diagram chord centering");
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
        var score = MuseScore.read(parse(source), null);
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

    private static void outerStrings() throws Exception {
        var frame = nativeGrid(parse("""
                <Score><Style><fretStringSpacing>1.35</fretStringSpacing><fretMag>1.5</fretMag>
                  <fretOrientation>1</fretOrientation></Style>
                  <FretDiagram><fretDiagram>
                    <string no="0"><marker>circle</marker></string>
                    <string no="5"><marker>circle</marker></string>
                  </fretDiagram></FretDiagram>
                </Score>
                """));
        double outer = (frame.markerRadius() + .048) * frame.scale();
        double top = frame.gridTop("");
        if (top < outer || frame.height("") < top + frame.gridHeight() + outer)
            throw new AssertionError("Horizontal open strings outside layout bounds");
    }

    private static void extendedBoard() throws Exception {
        String input = """
                <Score><Style><fretStyleExtended>1</fretStyleExtended><fretFretSpacing>1.3</fretFretSpacing>
                  <fretOrientation>%d</fretOrientation><fretMag>1.5</fretMag>
                </Style><FretDiagram><fretOffset>4</fretOffset></FretDiagram></Score>
                """;
        for (int direction = 0; direction <= 1; direction++) {
            var root = parse(input.formatted(direction));
            var frame = nativeGrid(root);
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
        var grid = DiagramReader.musicXml(parse(source));
        for (boolean horizontal : List.of(false, true)) {
            var frame = new FretDiagram(1, 4, grid.markers(), grid.dots(), grid.barres(), horizontal);
            var scene = new Scene(24, 24, List.of(new Scene.Diagram(12, 1, "", frame)), List.of());
            var svg = parse(Svg.render(scene, new byte[0]));
            var labels = Xml.children(svg, "text");
            String axis = horizontal ? "x" : "y";
            double first = Double.parseDouble(labels.get(0).getAttribute(axis));
            double second = Double.parseDouble(labels.get(1).getAttribute(axis));
            double edge = horizontal ? 12 + frame.halfWidth("") : 1 + frame.height("");
            if (second - first < 1 || second >= edge)
                throw new AssertionError("Stacked fingering placement");
        }
    }

    private static void authoredFrameFingerings() throws Exception {
        String source = """
                <frame color="#804020"><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                    <frame-note><string>6</string><fret>0</fret><fingering %s>0</fingering></frame-note>
                    <frame-note><string>1</string><fret>2</fret><fingering %s>3</fingering></frame-note>
                    <frame-note><string>1</string><fret>3</fret><fingering %s>4</fingering></frame-note>
                </frame>
                """;
        var normal = DiagramReader.musicXml(parse(source.formatted("", "", "")));
        var styled = DiagramReader.musicXml(parse(source.formatted(
                "font-family='Courier New' font-size='15' font-style='italic' color='#123456'",
                "font-size='20' font-weight='bold' color='#000000'",
                "alternate='yes' font-size='14'")));
        var open = styled.fingerings();
        if (!open.style(0).families().equals(List.of("Courier New")) || !open.style(0).italic()
                || open.style(0).size() != 3 || open.style(0).argb() != 0xff123456
                || !styled.dots().get(0).fingerStyle().bold() || styled.dots().get(0).fingerStyle().size() != 4
                || styled.dots().get(0).fingerStyle().argb() != 0xff000000
                || !styled.dots().get(1).finger().equals("(4)") || styled.dots().get(1).fingerStyle().argb() != 0xff804020)
            throw new AssertionError("Fret-board labels preserve authored styling and alternate fingering");
        var a = normal.reach("", List.of());
        var b = styled.reach("", List.of());
        if (b.left() <= a.left() || b.right() <= a.right()
                || styled.height("") <= normal.height("") + 4
                || styled.dotFingerings().get(1).y() - styled.dotFingerings().get(0).y() < 3)
            throw new AssertionError("Enclose both large finger-label bearings and preserve legible stacked positions");
        var scene = new Scene(24, 24, List.of(new Scene.Diagram(12, 1, "", styled)), List.of());
        String svg = Svg.render(scene, new byte[0]);
        if (!svg.contains("#123456") || !svg.contains("#000000") || !svg.contains("#804020")
                || !svg.contains("Courier New") || !svg.contains("(4)"))
            throw new AssertionError("Independent fingering labels and board colors reach engraving output");
        var rotated = new FretDiagram(styled.firstFret(), styled.rows(), styled.markers(), styled.dots(), styled.barres(),
                true, styled.legend(), styled.scale(), styled.nut(), styled.geometry(), styled.spacing(), styled.position(),
                styled.argb(), styled.fingerings());
        if (rotated.reach("", List.of()).right() < rotated.gridWidth() / 2 + styled.dotFingerings().get(0).width()
                || rotated.dotFingerings().get(1).x() <= rotated.dotFingerings().get(0).x())
            throw new AssertionError("Rotate board without rotating or clipping authored fingering captions");
    }

    private static void frameFingerOffsets() throws Exception {
        String source = """
                <frame><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                  <frame-note><string>6</string><fret>0</fret><fingering %s>0</fingering></frame-note>
                  <frame-note><string>1</string><fret>3</fret><fingering %s>4</fingering></frame-note>
                </frame>
                """;
        var normal = DiagramReader.musicXml(parse(source.formatted("", "")));
        var moved = DiagramReader.musicXml(parse(source.formatted(
                "relative-x='-20' relative-y='-30'", "relative-x='25' relative-y='80'")));
        if (!moved.fingerings().offset(0).equals(new FretDiagram.FingerOffset(-2, 3))
                || !moved.dots().get(0).fingerOffset().equals(new FretDiagram.FingerOffset(2.5, -8)))
            throw new AssertionError("Retain MusicXML fingering tenths and coordinate direction");
        var a = normal.openFingerings().get(0);
        var b = moved.openFingerings().get(0);
        var c = normal.dotFingerings().get(0);
        var d = moved.dotFingerings().get(0);
        if (Math.abs(b.x() - a.x() + 2) > .001 || Math.abs(b.y() - a.y() - 3) > .001
                || Math.abs(d.x() - c.x() - 2.5) > .001 || Math.abs(d.y() - c.y() + 8) > .001)
            throw new AssertionError("Fingering offsets alter only the individual caption origin");
        var ordinary = normal.reach("", List.of());
        var displaced = moved.reach("", List.of());
        if (displaced.left() <= ordinary.left() + 1.5 || displaced.right() <= ordinary.right() + 1.8
                || moved.gridTop("") <= normal.gridTop("") + 3 || moved.height("") <= normal.height("") + 5)
            throw new AssertionError("Reserve displaced fingerings on all sides of the board");
        var scene = new Scene(28, 28, List.of(new Scene.Diagram(14, 1, "", moved)), List.of());
        var texts = Xml.children(parse(Svg.render(scene, new byte[0])), "text");
        double left = 14 - moved.gridWidth() / 2, bottom = 1 + moved.gridTop("") + moved.gridHeight();
        for (var text : texts) {
            var finger = text.getTextContent().equals("0") ? b : d;
            if (Math.abs(Double.parseDouble(text.getAttribute("x")) - left - finger.x()) > .001
                    || Math.abs(Double.parseDouble(text.getAttribute("y")) - bottom - finger.y()) > .001)
                throw new AssertionError("Fingering renderer uses the measured caption origin");
        }
        var rotated = new FretDiagram(moved.firstFret(), moved.rows(), moved.markers(), moved.dots(), moved.barres(),
                true, moved.legend(), moved.scale(), moved.nut(), moved.geometry(), moved.spacing(), moved.position(),
                moved.argb(), moved.fingerings());
        var normalRotated = new FretDiagram(normal.firstFret(), normal.rows(), normal.markers(), normal.dots(), normal.barres(), true);
        if (Math.abs(rotated.dotFingerings().get(0).x() - normalRotated.dotFingerings().get(0).x() - 2.5) > .001
                || Math.abs(rotated.dotFingerings().get(0).y() - normalRotated.dotFingerings().get(0).y() + 8) > .001
                || rotated.gridTop("") <= normalRotated.gridTop("") + 4)
            throw new AssertionError("Board rotation does not rotate authored caption offsets");
    }

    private static void absoluteFrameFingerings() throws Exception {
        String xml = """
                <score-partwise><part><measure><harmony>
                  <root><root-step>D</root-step></root><kind>major</kind>
                  <frame default-y="100"><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                    <frame-note><string>6</string><fret>0</fret><fingering default-x="24" default-y="75" relative-x="-4" relative-y="5">0</fingering></frame-note>
                    <frame-note><string>4</string><fret>2</fret><fingering default-x="-15" relative-x="5" relative-y="5">2</fingering></frame-note>
                    <frame-note><string>1</string><fret>3</fret><fingering default-y="45" relative-y="5" relative-x="5">4</fingering></frame-note>
                  </frame>
                </harmony><note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>
                </measure></part></score-partwise>
                """;
        var score = MusicXml.read(parse(xml));
        var source = score.staves().get(0).get(0).directions().stream().filter(d -> d.diagram() != null).findFirst().orElseThrow().diagram();
        var open = source.fingerings().offset(0);
        if (!open.absolute().equals(new FretDiagram.FingerOrigin(2.4, -7.5)) || open.resolved() != null)
            throw new AssertionError("Preserve the authored independent frame fingering axes");
        var scene = Layout.engrave(score, 100);
        var box = firstDiagram(scene);
        var frame = box.frame();
        var anchor = scene.anchors().get(0);
        double left = box.x() - frame.gridWidth() / 2, bottom = gridBottom(box);
        var zero = frame.openFingerings().get(0);
        var two = frame.dotFingerings().get(0);
        var four = frame.dotFingerings().get(1);
        if (Math.abs(left + zero.drawX() - anchor.x() - 2) > .001
                || Math.abs(bottom + zero.drawY() - anchor.top() + 8) > .001
                || Math.abs(left + two.drawX() - anchor.x() + 1) > .001
                || Math.abs(two.y() - two.drawY()) > .001
                || Math.abs(four.x() - four.drawX()) > .001
                || Math.abs(bottom + four.drawY() - anchor.top() + 5) > .001)
            throw new AssertionError("Separate absolute and automatic frame caption axes, " + (left + zero.drawX() - anchor.x()));
        if (Math.abs(frame.gridTop(box.name()) - source.gridTop(box.name())) > .001
                || Math.abs(frame.height(box.name()) - source.height(box.name())) > .001)
            throw new AssertionError("Independent fingering anchors must not resize or translate the fretboard");
        var rendered = Xml.children(parse(Svg.render(scene, new byte[0])), "text");
        for (var finger : List.of(zero, two, four)) {
            var label = rendered.stream().filter(text -> text.getTextContent().equals(finger.text())).findFirst().orElseThrow();
            if (Math.abs(Double.parseDouble(label.getAttribute("x")) - left - finger.drawX()) > .001
                    || Math.abs(Double.parseDouble(label.getAttribute("y")) - bottom - finger.drawY()) > .001)
                throw new AssertionError("Fretboard renderer uses resolved authored fingering coordinates");
        }
        if (source.absoluteFingerReach(new FretDiagram.Reach(0, 0)).right() <= 2
                || frame.absoluteFingerBounds(box.x(), bottom).size() != 3)
            throw new AssertionError("Include independent fingering anchors in horizontal and vertical collision reservation");
    }

    private static void harmonyAndFrameAnchors() throws Exception {
        String source = """
                <score-partwise><part><measure><harmony %s>
                  <root><root-step>C</root-step></root><kind %s>major-seventh</kind>
                  <frame %s><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                    <frame-note><string>6</string><fret>0</fret></frame-note>
                    <frame-note><string>2</string><fret>3</fret></frame-note>
                  </frame>
                </harmony><note><rest/><duration>4</duration><type>whole</type></note></measure></part></score-partwise>
                """;
        var independent = MusicXml.read(parse(source.formatted("default-x='65' default-y='70'", "halign='left'",
                "default-x='125' default-y='35' halign='center'")));
        var directions = independent.staves().get(0).get(0).directions();
        if (directions.size() != 2 || directions.get(0).diagram() == null || !directions.get(0).value().isBlank()
                || directions.get(1).diagram() != null || !directions.get(1).value().equals("Cmaj7")
                || directions.get(0).diagram().position().coordinates().measureX() != 12.5
                || directions.get(1).placement().measureX() != 6.5
                || directions.get(0).diagram().position().coordinates().staffY() != -3.5
                || directions.get(1).placement().staffY() != -7)
            throw new AssertionError("Separate authored chord and frame anchors and preserve their individual coordinates");
        var diagramScene = Layout.engrave(independent, 80);
        var board = firstDiagram(diagramScene);
        var chord = Scene.leaves(diagramScene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.HARMONY).findFirst().orElseThrow();
        if (!board.name().isBlank() || Math.abs(board.x() - chord.x() - 6) > .001)
            throw new AssertionError("Separate frame and chord render at their respective horizontal anchors");
        var base = Layout.engrave(MusicXml.read(parse(source.formatted("", "", ""))), 80);
        var shifted = Layout.engrave(MusicXml.read(parse(source.formatted("relative-x='20' relative-y='10'", "", ""))), 80);
        var normalBoard = firstDiagram(base);
        var shiftedBoard = firstDiagram(shifted);
        double normalY = normalBoard.top() + normalBoard.frame().gridTop(normalBoard.name()) - base.anchors().get(0).top();
        double shiftedY = shiftedBoard.top() + shiftedBoard.frame().gridTop(shiftedBoard.name()) - shifted.anchors().get(0).top();
        if (!shiftedBoard.name().equals(normalBoard.name()) || Math.abs(shiftedBoard.x() - normalBoard.x() - 2) > .001
                || Math.abs(shiftedY - normalY + 1) > .001)
            throw new AssertionError("An otherwise unpositioned frame inherits the harmony-relative displacement");
        var aligned = firstDiagram(Layout.engrave(MusicXml.read(parse(source.formatted("", "halign='right'", ""))), 80));
        if (aligned.frame().legend().chordAlign() != Scene.Align.RIGHT)
            throw new AssertionError("Preserve an explicitly aligned chord legend on its board");
    }

    private static void nativeFingerings() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Style>%s</Style><Staff><Measure><voice>
                <FretDiagram>%s<fretFingering>1,0,2,0,3,0</fretFingering><Harmony><root>14</root></Harmony>
                  <fretDiagram><string no="0"><dot fret="1">normal</dot></string></fretDiagram>
                </FretDiagram><Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        String visible = "<fretShowFingering>1</fretShowFingering>";
        for (boolean horizontal : List.of(false, true)) {
            String orientation = horizontal ? "<orientation>horizontal</orientation>" : "";
            var base = Layout.engrave(MuseScore.read(parse(source.formatted("", orientation)), null), 100);
            var plain = firstDiagram(base);
            var scene = Layout.engrave(MuseScore.read(parse(source.formatted("", orientation + visible)), null), 100);
            var board = firstDiagram(scene);
            var frame = board.frame();
            if (plain.frame().fingerings().visible() || !frame.fingerings().labels().equals(List.of("", "3", "", "2", "", "1"))
                    || frame.dots().size() != 1 || !frame.dots().get(0).finger().isBlank())
                throw new AssertionError("Native fingering visibility, string ordering and independence from dots");
            if (horizontal && frame.reach(board.name(), board.stacks()).right() <= plain.frame().reach(plain.name(), plain.stacks()).right())
                throw new AssertionError("Horizontal fingerings extend the diagram's right edge");
            if (!horizontal && Math.abs((gridBottom(plain) - base.anchors().get(0).top())
                    - (gridBottom(board) - scene.anchors().get(0).top()) - frame.fingerings().height()) > .001)
                throw new AssertionError("Vertical fingerings participate in the native board anchor");
            var labels = Xml.children(parse(Svg.render(scene, new byte[0])), "text").stream()
                    .filter(e -> List.of("1", "2", "3").contains(e.getTextContent())).toList();
            if (labels.size() != 3 || !labels.get(0).getTextContent().equals("3") || !labels.get(2).getTextContent().equals("1"))
                throw new AssertionError("Native per-string finger labels are rendered");
            String axis = horizontal ? "y" : "x";
            double first = Double.parseDouble(labels.get(0).getAttribute(axis));
            double last = Double.parseDouble(labels.get(2).getAttribute(axis));
            if (Math.abs(last - first - (horizontal ? -2.8 : 2.8)) > .001)
                throw new AssertionError("Printed finger labels track the string centers");
        }
        String style = "<fretDiagramFingeringFontSize>12</fretDiagramFingeringFontSize>";
        var enlarged = firstDiagram(Layout.engrave(MuseScore.read(parse(source.formatted(style, visible)), null), 100));
        if (Math.abs(enlarged.frame().fingerings().style().size() - 2.34) > .001
                || enlarged.frame().fingerings().height() < 2)
            throw new AssertionError("Native fingering text size participates in diagram extents");
    }

    private static void musicXmlBarreEndpoints() throws Exception {
        String source = """
                <frame color="#204060"><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                  <frame-note><string>1</string><fret>2</fret><barre type="stop" color="#654321"/></frame-note>
                  <frame-note><string>5</string><fret>2</fret><barre type="stop"/></frame-note>
                  <frame-note><string>3</string><fret>2</fret><barre type="start"/></frame-note>
                  <frame-note><string>6</string><fret>2</fret><barre type="start" color="#123456"/></frame-note>
                  <frame-note><string>4</string><fret>0</fret><fingering>0</fingering></frame-note>
                </frame>
                """;
        FretDiagram frame = DiagramReader.musicXml(parse(source));
        if (!frame.barres().equals(List.of(new FretDiagram.Barre(0, 1, 2, 0xff123456), new FretDiagram.Barre(3, 5, 2, 0xff654321)))
                || !frame.dots().isEmpty() || frame.markers().get(4) == FretDiagram.Marker.MUTED)
            throw new AssertionError("Shuffled MusicXML barre endpoints pair by string and retain authored colors");
        if (frame.markers().get(2) != FretDiagram.Marker.OPEN || !frame.fingerings().labels().equals(List.of("", "", "0", "", "", "")))
            throw new AssertionError("Explicit fingering on an open string remains visible");
        String svg = Svg.render(new Scene(24, 24, List.of(new Scene.Diagram(12, 1, "", frame)), List.of()), new byte[0]);
        if (!svg.contains("#204060") || !svg.contains("#123456") || !svg.contains("#654321") || !svg.contains(">0</text>"))
            throw new AssertionError("Independent board and barre colors and open fingering reach the renderer");
        String reversed = """
                <frame><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                  <frame-note><string>1</string><fret>1</fret><barre type="start"/></frame-note>
                  <frame-note><string>6</string><fret>1</fret><barre type="stop"/></frame-note>
                </frame>
                """;
        var old = DiagramReader.musicXml(parse(reversed));
        if (!old.barres().equals(List.of(new FretDiagram.Barre(0, 5, 1))))
            throw new AssertionError("A single reversed legacy pair remains recoverable");
        var untyped = DiagramReader.musicXml(parse(reversed.replace(" type=\"start\"", "").replace(" type=\"stop\"", "")));
        if (!untyped.barres().equals(old.barres())) throw new AssertionError("Legacy untyped pairing remains available");
        String alternative = source.replace("</frame>", "<frame-note><string>4</string><fret>1</fret><fingering>3</fingering></frame-note></frame>");
        var stacked = DiagramReader.musicXml(parse(alternative));
        if (stacked.height("") <= frame.height("") + 1 || stacked.dots().size() != 1)
            throw new AssertionError("An open and stopped alternative on the same string reserve separate finger rows");
    }

    private static void frameDimensions() throws Exception {
        String xml = """
                <frame %s><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                  <frame-note><string>1</string><fret>1</fret><fingering>1</fingering></frame-note>
                </frame>
                """;
        for (String attributes : List.of("width='52.5'", "height='43'", "width='22' height='20'", "")) {
            var root = parse(xml.formatted(attributes));
            var frame = DiagramReader.musicXml(root);
            double width = attributes.contains("52.5") ? 5.25 : attributes.contains("22") ? 2.2 : 3.5;
            double height = attributes.contains("43") ? 4.3 : attributes.contains("20") ? 2 : 2.91;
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
        var score = MuseScore.read(parse(source), null);
        var scene = Layout.engrave(score, 95);
        var boxes = scene.ink().stream().filter(Scene.Diagram.class::isInstance).map(Scene.Diagram.class::cast).toList();
        double staff = scene.anchors().get(0).top();
        var above = boxes.get(0);
        var below = boxes.get(1);
        double belowGrid = below.top() + below.frame().gridTop(below.name(), below.stacks());
        if (Math.abs(gridBottom(above) - staff + 5) > .001 || Math.abs(belowGrid - staff - 6.99) > .001)
            throw new AssertionError("Native fretY controls the above grid; below clears the staff by fretMinDistance");
        var upper = above.frame();
        double gap = upper.gridTop(above.name()) - upper.chordBaseline(above.name(), above.stacks())
                - upper.scale() * upper.topRule() / 2;
        if (Math.abs(gap - 3) > .001 || upper.spacing().clearance() != 2)
            throw new AssertionError("Above legend honors the native harmony gap in staff spaces");
        var lower = below.frame();
        double lowerLegend = lower.chordBaseline(below.name(), below.stacks()) - lower.gridTop(below.name()) - lower.gridHeight();
        if (!lower.legend().below() || Math.abs(lowerLegend - 2.02) > .025 || lower.spacing().clearance() != 2)
            throw new AssertionError("Below legend follows the grid with the native optical gap");

    }

    private static void nativeStandardLegendGaps() throws Exception {
        String template = """
                <museScore version="4.70"><Score><Style><harmonyFretDist>%s</harmonyFretDist></Style>
                <Staff><Measure><voice><FretDiagram>%s<Harmony><harmonyInfo><root>14</root><name>%s</name></harmonyInfo></Harmony>
                  <fretDiagram><string no="5"><marker>circle</marker></string></fretDiagram></FretDiagram>
                  <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (boolean horizontal : new boolean[]{false, true}) {
            String orientation = horizontal ? "<orientation>horizontal</orientation>" : "";
            double[] gaps = new double[4];
            int index = 0;
            for (int requested : new int[]{0, 2}) for (String quality : List.of("7", "aug")) {
                var score = MuseScore.read(parse(template.formatted(requested, orientation, quality)), null);
                var board = firstDiagram(Layout.engrave(score, 100));
                var f = board.frame();
                var optical = HarmonyLayout.opticalMetrics(board.name(), board.stacks(), f.legend().chordStyle(), f.legend().structure());
                gaps[index++] = f.gridTop(board.name()) - f.chordBaseline(board.name(), board.stacks()) - optical.drop()
                        - (horizontal ? .04 : f.topRule() / 2) * f.scale();
            }
            double minimum = horizontal ? .75 : 1.29, authored = horizontal ? 2.23 : 2.01;
            if (Math.abs(gaps[0] - minimum) > .10 || Math.abs(gaps[1] - minimum) > .12
                    || Math.abs(gaps[2] - authored) > .08 || Math.abs(gaps[3] - (authored - .38)) > .12)
                throw new AssertionError("Native standard chord descenders preserve optical marker clearance and authored baseline gap");
        }
    }

    private static void oneSidedLegends() throws Exception {
        String beat = """
                <harmony><root><root-step>A</root-step></root><kind>minor</kind>
                  <frame><frame-strings>4</frame-strings><frame-frets>4</frame-frets>
                    <first-fret location="%s" text="XII fr.">12</first-fret>
                    <frame-note><string>2</string><fret>13</fret></frame-note>
                  </frame>
                </harmony>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
                """;
        for (String side : List.of("left", "right")) {
            String xml = "<score-partwise><part><measure>" + beat.formatted(side).repeat(4)
                    + "</measure></part></score-partwise>";
            var scene = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), 64);
            var boxes = scene.ink().stream().filter(Scene.Diagram.class::isInstance).map(Scene.Diagram.class::cast).toList();
            if (boxes.size() != 4) throw new AssertionError("Missing position labels");
            double edge = 0;
            for (int i = 0; i < boxes.size(); i++) {
                var box = boxes.get(i);
                var reach = box.frame().reach(box.name(), box.stacks());
                if ((reach.left() > reach.right()) != side.equals("left") || box.x() - reach.left() < edge - 1e-6
                        || Math.abs(box.x() - scene.anchors().get(i).x()) > 1e-6)
                    throw new AssertionError("Crowded " + side + " legend");
                edge = box.x() + reach.right();
            }
            if (edge > scene.width() + 1e-6) throw new AssertionError("Right edge of diagram");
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
            var root = parse(input);
            var frame = nativeGrid(root);
            var scene = new Scene(30, 20, List.of(new Scene.Diagram(15, 1, name, frame)), List.of());
            var svg = parse(Svg.render(scene, new byte[0]));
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
            var root = parse(input.formatted(slur));
            var frame = nativeGrid(root);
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
        var root = parse(input);
        var frame = nativeGrid(root);
        var scene = new Scene(20, 20, List.of(new Scene.Diagram(10, 1, "", frame)), List.of());
        var svg = parse(Svg.render(scene, new byte[0]));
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
        var legacy = DiagramReader.nativeItem(parse(source), defaults);
        String modern = """
                <FretDiagram><fretDiagram>
                  <string no="0"><marker>circle</marker><dot fret="0">normal</dot></string>
                  <string no="1"><dot fret="1">normal</dot><dot fret="0">normal</dot></string>
                  <string no="2"><dot fret="2">normal</dot><dot fret="-1">normal</dot></string>
                  <string no="3"><marker>cross</marker></string>
                </fretDiagram></FretDiagram>
                """;
        var parsed = DiagramReader.nativeItem(parse(modern), defaults);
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
        var frame = DiagramReader.nativeItem(parse(input), new DiagramReader.Defaults(6, 4, true));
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
        var barred = DiagramReader.nativeItem(parse(old), defaults);
        if (!barred.barres().equals(List.of(new FretDiagram.Barre(1, 3, 2)))
                || !barred.dots().equals(List.of(new FretDiagram.Dot(3, 3, ""))))
            throw new AssertionError("Legacy barre position follows the first stopped string");
        var plain = old.replace("<barre>1", "<barre>0");
        if (!DiagramReader.nativeItem(parse(plain),
                defaults).barres().isEmpty()) throw new AssertionError("Disabled barre");
    }

    private static void diagramLegend() throws Exception {
        String input = """
                <frame unplayed="–"><frame-strings>4</frame-strings><frame-frets>4</frame-frets>
                  <first-fret text="V fr." location="right">5</first-fret>
                  <frame-note><string>2</string><fret>6</fret></frame-note>
                </frame>
                """;
        var frame = DiagramReader.musicXml(parse(input));
        var hidden = input.replace("V fr.", "").replace("–", "");
        var quiet = DiagramReader.musicXml(parse(hidden));
        if (frame.firstFret() != 5 || frame.dots().get(0).fret() != 2 || frame.halfWidth("") <= quiet.halfWidth("")
                || !quiet.legend().position().isEmpty() || quiet.markers().contains(FretDiagram.Marker.MUTED))
            throw new AssertionError("Display spelling must not change absolute fret positions");
        var scene = new Scene(60, 20, List.of(new Scene.Diagram(10, 1, "", frame),
                new Scene.Diagram(30, 1, "", quiet)), List.of());
        var xml = Svg.render(scene, new byte[0]);
        var labels = Xml.children(parse(xml), "text");
        if (labels.size() != 4 || labels.stream().filter(l -> l.getTextContent().equals("–")).count() != 3)
            throw new AssertionError("Unplayed strings or hidden fret number");
        var position = labels.stream().filter(l -> l.getTextContent().equals("V fr.")).findFirst().orElseThrow();
        if (Double.parseDouble(position.getAttribute("x")) <= 10 + frame.gridWidth() / 2)
            throw new AssertionError("Expected a right-side fret label");
    }

}
