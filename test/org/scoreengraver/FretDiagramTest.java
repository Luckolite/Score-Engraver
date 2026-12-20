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
        frameDimensions();
        multipleFingerings();
        extendedBoard();
        outerStrings();
        nativeDiagramStyle();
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

    private static void frameDimensions() throws Exception {
        String xml = """
                <frame %s><frame-strings>6</frame-strings><frame-frets>4</frame-frets>
                  <frame-note><string>1</string><fret>1</fret><fingering>1</fingering></frame-note>
                </frame>
                """;
        for (String attributes : List.of("width='52.5'", "height='43'", "width='22' height='20'", "")) {
            var root = parse(xml.formatted(attributes));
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
        var score = MuseScore.read(parse(source), null);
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
