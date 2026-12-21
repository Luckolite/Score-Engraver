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
                .filter(e -> e.getAttribute("style").contains("sans-serif") || chordGlyph(e.getTextContent())).toList();
        var text = new StringBuilder();
        for (var run : runs) {
            String value = run.getTextContent();
            text.append(chordGlyph(value) ? NotationComponents.caption(value.codePointAt(0)) : value);
        }
        if (!labels.equals(List.of(expected)) || !text.toString().equals(expected))
            throw new AssertionError(expected + " vs " + labels + " and SVG " + text);
        return runs;
    }

    private static boolean chordGlyph(String value) {
        return value.length() == 1 && value.charAt(0) >= 0xe870 && value.charAt(0) <= 0xe874;
    }

    private static void nativeLegacyLiteralText() throws Exception {
        String template = """
                <museScore version="%s"><Score><Staff><Measure><voice>
                <Harmony>%s</Harmony><Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        record Control(String version, String body, String expected) {}
        for (var control : List.of(new Control("3.6", "<text>N.C.</text>", "N.C."),
                new Control("4.50", "<text>N.C.</text>", "N.C."),
                new Control("4.50", "<root>14</root><text>7</text>", "C"),
                new Control("4.50", "<name>Am</name><text>N.C.</text>", "Am"),
                new Control("4.70", "<harmonyInfo><name>N.C.</name></harmonyInfo>", "N.C."),
                new Control("4.70", "<harmonyInfo><root>14</root><text>7</text></harmonyInfo>", "C"))) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted(control.version(), control.body())
                    .getBytes(StandardCharsets.UTF_8))), null);
            String value = score.staves().get(0).get(0).directions().get(0).value();
            if (!control.expected().equals(value)) throw new AssertionError("Native chord literal fallback: " + value);
        }
    }

    private static void nativeHarmonyClearance() throws Exception {
        String xml = """
                <museScore version="4.70"><Score><Style><chordDescriptionFile>chords_std.xml</chordDescriptionFile>
                  <minHarmonyDistance>%s</minHarmonyDistance></Style><Staff><Measure><voice>
                  <Harmony>%s<offset x="0" y="-1"/><harmonyInfo><root>14</root><name>m</name></harmonyInfo></Harmony>
                  <Chord><durationType>whole</durationType><Note><pitch>86</pitch><tpc>16</tpc></Note></Chord>
                  </voice></Measure></Staff></Score></museScore>
                """;
        double[] gaps = {0, .5, 2, 5};
        double[] baselines = new double[gaps.length];
        for (int i = 0; i < gaps.length; i++) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(gaps[i], "")
                    .getBytes(StandardCharsets.UTF_8))), null);
            var direction = score.staves().get(0).get(0).directions().get(0);
            if (Math.abs(direction.placement().minimumDistance(.5) - gaps[i]) > .001)
                throw new AssertionError("Native minimum chord distance follows authored style");
            var scene = Layout.engrave(score, 100);
            baselines[i] = chordLabel(scene).y() - scene.anchors().get(0).top();
        }
        for (int i = 1; i < gaps.length; i++)
            if (Math.abs(baselines[i] - baselines[0] + gaps[i]) > .001)
                throw new AssertionError("Native minimum chord distance adjusts local vertical clearance exactly");
        var local = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(.5, "<minDistance>2</minDistance>")
                .getBytes(StandardCharsets.UTF_8))), null);
        var localScene = Layout.engrave(local, 100);
        if (Math.abs(chordLabel(localScene).y() - localScene.anchors().get(0).top() - baselines[2]) > .001)
            throw new AssertionError("Native chord element can override the score style's minimum distance");
        var manual = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(5, "<autoplace>0</autoplace>")
                .getBytes(StandardCharsets.UTF_8))), null);
        var manualScene = Layout.engrave(manual, 100);
        if (Math.abs(chordLabel(manualScene).y() - manualScene.anchors().get(0).top() + 1) > .001)
            throw new AssertionError("Manual chord position remains independent of automatic clearance");
    }

    private static void nativeScoreOffsets() throws Exception {
        String xml = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style>%s</Style>
                <Part><Staff id="1"><StaffType group="pitched"><mag>%s</mag></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice>%s
                <Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String chord = "<Harmony>%s<harmonyInfo><root>14</root><name>7</name></harmonyInfo></Harmony>";
        for (double staff : new double[]{.5, .7, 1, 1.3}) {
            for (double[] offset : new double[][]{{2, -4}, {2, 0}, {0, -4}}) {
                String point = offset[0] == 0 ? "<offset y='-4'/>"
                        : offset[1] == 0 ? "<offset x='2'/>" : "<offset x='2' y='-4'/>";
                var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted("", staff, chord.formatted(
                        "<autoplace>0</autoplace>" + point)).getBytes(StandardCharsets.UTF_8))), null);
                var source = score.staves().get(0).get(0).directions().get(0);
                var local = HarmonySizing.atStaff(source, staff, score.paper().spaceMm()).placement();
                if (!source.placement().scoreRelative() || local.scoreRelative()
                        || Math.abs(local.x() * staff - offset[0]) > .001
                        || Math.abs(local.staffY() * staff - offset[1]) > .001
                        || Math.abs(local.minimumDistance() - source.placement().minimumDistance()) > .001)
                    throw new AssertionError("Native authored chord offsets use score units without scaling local clearance");
            }
            var styled = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(
                    "<chordSymbolAPosAbove x='2' y='-4'/>", staff, chord.formatted("")).getBytes(StandardCharsets.UTF_8))), null);
            var direction = styled.staves().get(0).get(0).directions().get(0);
            if (direction.placement().scoreRelative() || HarmonySizing.atStaff(direction, staff, styled.paper().spaceMm()).placement().x() != 2)
                throw new AssertionError("Native chord score-style defaults follow local staff spaces");
            String board = "<FretDiagram><placement>below</placement><offset x='2' y='4'/>" + chord.formatted("")
                    + "<fretDiagram><string no='3'><dot fret='2'>normal</dot></string></fretDiagram></FretDiagram>";
            var split = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted("", staff, board)
                    .getBytes(StandardCharsets.UTF_8))), null);
            var scene = Layout.pages(split, split.paper()).get(0).scene();
            var label = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(l -> l.mark() == HARMONY).findFirst().orElseThrow();
            var diagram = Scene.leaves(scene.ink()).filter(Scene.Diagram.class::isInstance).map(Scene.Diagram.class::cast)
                    .findFirst().orElseThrow();
            double width = HarmonyLayout.width(label.value(), label.stacks(), label.style(), label.harmonyStructure());
            if (Math.abs(label.x() + width / 2 - diagram.x()) > .001)
                throw new AssertionError("Separate chord legend follows native fretboard's score-space horizontal offset");
        }
    }

    private static void nativeManualHarmony() throws Exception {
        String measure = """
                <Measure><voice><Harmony>%s%s<offset x="0" y="%d"/>
                  <harmonyInfo><root>14</root><name>m</name></harmonyInfo></Harmony>
                  <Chord><durationType>whole</durationType><Note><pitch>%d</pitch><tpc>%d</tpc></Note></Chord>
                </voice></Measure>
                """;
        for (String descriptor : List.of("", "<Style><chordDescriptionFile>chords_std.xml</chordDescriptionFile></Style>")) {
            for (boolean below : List.of(false, true)) {
                var body = new StringBuilder();
                String placement = below ? "<placement>below</placement>" : "";
                int near = below ? 1 : -1, far = below ? 6 : -6;
                int pitch = below ? 52 : 86;
                for (boolean manual : List.of(false, true))
                    for (int y : List.of(near, far))
                        body.append(measure.formatted(placement, manual ? "<autoplace>0</autoplace>" : "", y, pitch, below ? 18 : 16));
                String xml = "<museScore version='4.70'><Score>" + descriptor + "<Staff>" + body
                        + "</Staff></Score></museScore>";
                var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
                var staves = score.staves().get(0);
                if (!staves.get(0).directions().get(0).placement().automatic()
                        || staves.get(2).directions().get(0).placement().automatic())
                    throw new AssertionError("Native Harmony retains per-element autoplace state");
                var scene = Layout.engrave(score, 160);
                var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                        .filter(l -> l.mark() == HARMONY).sorted(java.util.Comparator.comparingDouble(Scene.Label::x)).toList();
                if (labels.size() != 4 || Math.abs(labels.get(0).y() - labels.get(1).y()) > .001)
                    throw new AssertionError("Automatic native harmony follows the farthest authored baseline on the staff");
                double edge = scene.anchors().get(0).top() + (below ? 4 : 0);
                if (Math.abs(labels.get(2).y() - edge - near) > .001
                        || Math.abs(labels.get(3).y() - edge - far) > .001)
                    throw new AssertionError("Manual native Harmony retains the original staff-relative baseline");
                double auto = labels.get(0).y() - edge;
                if (below ? auto < far - .001 : auto > far + .001)
                    throw new AssertionError("Automatic native Harmony may clear obstacles but may not move inside its farthest offset");
                String unalignedStyle = "<Style><chordDescriptionFile>chords_std.xml</chordDescriptionFile>"
                        + "<verticallyAlignChordSymbols>0</verticallyAlignChordSymbols></Style>";
                String unaligned = "<museScore version='4.70'><Score>" + unalignedStyle + "<Staff>" + body
                        + "</Staff></Score></museScore>";
                var individually = MuseScore.read(Xml.parse(new ByteArrayInputStream(
                        unaligned.getBytes(StandardCharsets.UTF_8))), null);
                if (individually.staves().get(0).get(0).directions().get(0).harmonyStructure().baselines()
                        != HarmonyStructure.Baselines.INDEPENDENT)
                    throw new AssertionError("Retain the native style's independent chord positioning policy");
                var individualScene = Layout.engrave(individually, 160);
                var individualLabels = Scene.leaves(individualScene.ink()).filter(Scene.Label.class::isInstance)
                        .map(Scene.Label.class::cast).filter(l -> l.mark() == HARMONY)
                        .sorted(java.util.Comparator.comparingDouble(Scene.Label::x)).toList();
                if (!below && Math.abs(individualLabels.get(0).y() - individualLabels.get(1).y()) < .5)
                    throw new AssertionError("Unaligned native harmony clears local notation independently");
            }
        }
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
            double width = HarmonyLayout.metrics(label.value(), label.stacks(), label.style(), label.harmonyStructure()).width();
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
                || Math.abs(label.x() + HarmonyLayout.width(label.value(), label.stacks(), label.style(), label.harmonyStructure()) / 2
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
                    || Math.abs(named.x() + HarmonyLayout.width(named.value(), named.stacks(), named.style(), named.harmonyStructure()) / 2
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

    private static void nativeHarmonyVerticalAlignment() throws Exception {
        String template = """
                <museScore version="4.70"><Score><Style>%s</Style><Staff><Measure><voice>
                  %s</voice></Measure></Staff></Score></museScore>
                """;
        String chord = "<Harmony>%s<harmonyInfo><root>14</root><name>%s</name></harmonyInfo></Harmony>";
        String note = "<Chord><durationType>half</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>";
        record Control(String style, String local, String quality, double baseline) {}
        var controls = List.of(
                new Control("", "", "7", -2.5),
                new Control("<chordSymbolAAlign>center,top</chordSymbolAAlign>", "", "7", -1),
                new Control("<chordSymbolAAlign>center,center</chordSymbolAAlign>", "", "7", -1.74),
                new Control("<chordSymbolAAlign>center,middle</chordSymbolAAlign>", "", "7", -1),
                new Control("<chordSymbolAAlign>center,bottom</chordSymbolAAlign>", "", "7", -2.5),
                new Control("<chordSymbolAAlign>center,bottom</chordSymbolAAlign>", "", "aug", -2.93),
                new Control("", "<align>center,top</align><autoplace>0</autoplace>", "7", -.98),
                new Control("", "<align>center,top</align>", "aug", -1.44),
                new Control("<chordSymbolAAlign>center,top</chordSymbolAAlign>", "<placement>below</placement>", "7", 9.02),
                new Control("<chordSymbolAAlign>center,center</chordSymbolAAlign>", "<placement>below</placement>", "7", 8.26),
                new Control("<chordSymbolAAlign>center,bottom</chordSymbolAAlign>", "<placement>below</placement>", "7", 7.5),
                new Control("<chordSymbolAAlign>left,baseline</chordSymbolAAlign>", "<align>right,baseline</align>", "7", -2.5));
        for (var control : controls) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted(control.style,
                    chord.formatted(control.local, control.quality) + note + note).getBytes(StandardCharsets.UTF_8))), null);
            var scene = Layout.engrave(score, 100);
            var label = chordLabel(scene);
            var anchor = scene.anchors().get(0);
            double width = HarmonyLayout.width(label.value(), label.stacks(), label.style(), label.harmonyStructure());
            if (Math.abs(label.y() - anchor.top() - control.baseline) > .08
                    || Math.abs(label.x() + width / 2 - anchor.x()) > .001)
                throw new AssertionError("Native harmony vertical anchor or independent chord centering: " + control + " got " + (label.y() - anchor.top()));
        }
        String mixed = chord.formatted("", "7") + note + chord.formatted("<align>center,top</align>", "7") + note;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted("", mixed).getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.engrave(score, 100);
        double top = scene.anchors().get(0).top();
        var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).toList();
        if (labels.size() != 2 || Math.abs(labels.get(0).y() - top + 2.52) > .08
                || Math.abs(labels.get(1).y() - top + 1) > .08)
            throw new AssertionError("Native global harmony alignment follows the authored anchor rather than merging unequal text baselines");
        score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted("<verticallyAlignChordSymbols>0</verticallyAlignChordSymbols>", mixed)
                .getBytes(StandardCharsets.UTF_8))), null);
        scene = Layout.engrave(score, 100);
        top = scene.anchors().get(0).top();
        labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).toList();
        if (labels.size() != 2 || Math.abs(labels.get(0).y() - top + 2.5) > .08
                || Math.abs(labels.get(1).y() - top + 1) > .08)
            throw new AssertionError("Independent native harmony retains each authored vertical anchor");
    }

    private static void simultaneousNativeHarmonyRows() throws Exception {
        String first = "<Harmony><harmonyInfo><root>14</root><name>7</name></harmonyInfo></Harmony>";
        String second = "<Harmony><style>Chord Symbol (Alternate)</style><harmonyInfo><root>15</root><name>7</name></harmonyInfo></Harmony>";
        String note = "<Chord><durationType>half</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>";
        String template = """
                <museScore version="4.70"><Score><Style><chordDescriptionFile>chords_std.xml</chordDescriptionFile></Style>
                <Staff><Measure><voice>%s</voice></Measure></Staff></Score></museScore>
                """;
        String wide = second.replace("</Harmony>", "<offset x='6' y='-5'/></Harmony>");
        String[] contents = {first + note + second + note, first + second + note + note,
                second + first + note + note, first + wide + note + note};
        double[] expectedFirst = {-5, -2.5, -7.04, -2.5};
        for (int i = 0; i < contents.length; i++) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted(contents[i]).getBytes(StandardCharsets.UTF_8))), null);
            var scene = Layout.engrave(score, 100);
            double top = scene.anchors().get(0).top();
            var baselines = new java.util.HashMap<String, Double>();
            Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(l -> l.mark() == HARMONY).forEach(l -> baselines.put(l.value(), l.y() - top));
            if (baselines.size() != 2 || Math.abs(baselines.get("C7") - expectedFirst[i]) > .08
                    || Math.abs(baselines.get("G7") + 5) > .08)
                throw new AssertionError("Native alternative chord rows distinguish separate beats from overlapping authored rows: " + baselines);
        }
    }

    private static void nativeLegacyChordDefaults() throws Exception {
        String template = """
                <museScore version="%s"><Score>%s<Staff><Measure><voice>
                  <Harmony><root>14</root><name>7</name></Harmony>
                  <Rest><durationType>half</durationType></Rest>
                  <Harmony><style>Chord Symbol (Alternate)</style><root>15</root><name>7</name></Harmony>
                  <Rest><durationType>half</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (String version : List.of("3.6", "4.70")) {
            for (String style : List.of("", "<Style><chordDescriptionFile>chords_std.xml</chordDescriptionFile></Style>")) {
                var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted(version, style)
                        .getBytes(StandardCharsets.UTF_8))), null);
                var directions = score.staves().get(0).get(0).directions();
                double size = version.startsWith("3.") ? 1.1 : 1;
                if (directions.get(0).style().italic() || !directions.get(1).style().italic()
                        || Math.abs(HarmonyFonts.scale(directions.get(0).style()) - size) > .001
                        || Math.abs(HarmonyFonts.scale(directions.get(1).style()) - size) > .001)
                    throw new AssertionError("Native version-aware chord size and alternate italic default");
            }
        }
        String style = "<Style><chordSymbolAFontSize>10</chordSymbolAFontSize><chordSymbolBFontSize>12</chordSymbolBFontSize>"
                + "<chordSymbolBFontStyle>0</chordSymbolBFontStyle></Style>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted("3.6", style).getBytes(StandardCharsets.UTF_8))), null);
        var directions = score.staves().get(0).get(0).directions();
        if (Math.abs(HarmonyFonts.scale(directions.get(0).style()) - 1) > .001
                || Math.abs(HarmonyFonts.scale(directions.get(1).style()) - 1.2) > .001 || directions.get(1).style().italic())
            throw new AssertionError("Explicit native chord size and font flags override version defaults");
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

    private static void nativeFixedHarmonyFonts() throws Exception {
        String xml = """
                <museScore version="4.70"><Score><Style><Spatium>%s</Spatium>
                <chordSymbolAFontSpatiumDependent>%d</chordSymbolAFontSpatiumDependent>
                <chordSymbolAFontSize>10</chordSymbolAFontSize></Style>
                <Part><Staff id="1"><StaffType group="pitched"><mag>%s</mag></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice><Harmony>%s<harmonyInfo><root>14</root><name>7</name></harmonyInfo></Harmony>
                <Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var normal = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(1.75, 1, 1, "")
                .getBytes(StandardCharsets.UTF_8))), null);
        double width = physicalHarmonyWidth(normal, normal.paper());
        for (double[] control : new double[][]{{1.2, 1}, {1.75, .7}, {1.75, 1}, {2.2, .7}, {2.2, 1}}) {
            for (int dependent : List.of(0, 1)) {
                var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(control[0], dependent, control[1], "")
                        .getBytes(StandardCharsets.UTF_8))), null);
                var source = score.staves().get(0).get(0).directions().get(0);
                if (source.harmonyStructure().fixedFont() != (dependent == 0))
                    throw new AssertionError("Native harmony physical font preference is preserved");
                double scale = score.systemLayout().staffSize(0, 0);
                if (Math.abs(scale - control[1]) > .001) throw new AssertionError("Staff magnification control: " + scale);
                double expected = dependent == 0 ? width : width * scale * score.paper().spaceMm() / normal.paper().spaceMm();
                double actual = physicalHarmonyWidth(score, score.paper());
                if (Math.abs(actual - expected) > .001)
                    throw new AssertionError("Native chord physical width: " + actual + " vs " + expected);
                if (dependent == 0 && Math.abs(physicalHarmonyWidth(score, score.paper().withStaffHeightMm(8)) - width) > .001)
                    throw new AssertionError("Native chord physical font stays fixed on reflowed paper");
                if (!source.style().equals(score.staves().get(0).get(0).directions().get(0).style()))
                    throw new AssertionError("Layout cannot change the source harmony size");
            }
        }
        var local = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(2.2, 1, .7,
                "<fontSpatiumDependent>0</fontSpatiumDependent>").getBytes(StandardCharsets.UTF_8))), null);
        double localExpected = width * local.systemLayout().staffSize(0, 0) * local.paper().spaceMm() / normal.paper().spaceMm();
        if (Math.abs(physicalHarmonyWidth(local, local.paper()) - localExpected) > .001)
            throw new AssertionError("Native chord font dependence ignores unsupported local spelling");
        for (int dependent : List.of(0, 1)) {
            for (int localFlag : List.of(0, 1)) {
                var scoped = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(2.2, dependent, .7,
                        "<sizeIsSpatiumDependent>" + localFlag + "</sizeIsSpatiumDependent>").getBytes(StandardCharsets.UTF_8))), null);
                if (Math.abs(physicalHarmonyWidth(scoped, scoped.paper()) - (localFlag == 0 ? width : localExpected)) > .001)
                    throw new AssertionError("Native local chord font dependence overrides score style");
            }
        }
        record FixedChart(String prefix, String type, String value) {}
        for (var chart : List.of(new FixedChart("chordSymbolB", "<style>Chord Symbol (Alternate)</style>", "<root>14</root><name>7</name>"),
                new FixedChart("romanNumeral", "<harmonyType>1</harmonyType>", "<name>V65</name>"),
                new FixedChart("nashvilleNumber", "<harmonyType>2</harmonyType>", "<name>1m7</name>"),
                new FixedChart("nashvilleNumber", "<harmonyType>2</harmonyType>", "<root>14</root><name>m7</name><bass>15</bass>"))) {
            String chartSource = xml.replace("chordSymbolAFontSpatiumDependent", chart.prefix() + "FontSpatiumDependent")
                    .replace("<root>14</root><name>7</name>", chart.value());
            var baseline = MuseScore.read(Xml.parse(new ByteArrayInputStream(chartSource.formatted(1.75, 0, 1, chart.type())
                    .getBytes(StandardCharsets.UTF_8))), null);
            double chartWidth = physicalHarmonyWidth(baseline, baseline.paper());
            for (int dependent : List.of(0, 1)) {
                var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(chartSource.formatted(2.2, dependent, .7, chart.type())
                        .getBytes(StandardCharsets.UTF_8))), null);
                double ratio = dependent == 0 ? 1 : score.systemLayout().staffSize(0, 0) * score.paper().spaceMm() / baseline.paper().spaceMm();
                double actual = physicalHarmonyWidth(score, score.paper());
                if (Math.abs(actual - chartWidth * ratio) > .001)
                    throw new AssertionError(chart.prefix() + " physical width: " + actual + " vs " + chartWidth * ratio);
            }
        }
        record ComplexChord(String style, String info) {}
        for (var variant : List.of(
                new ComplexChord("", "<root>14</root><name>m7</name><bass>15</bass>"),
                new ComplexChord("<chordBassNoteScale>.6</chordBassNoteScale><chordBassNoteStagger>1</chordBassNoteStagger>",
                        "<root>14</root><name>m7</name><bass>15</bass>"),
                new ComplexChord("<verticallyStackModifiers>1</verticallyStackModifiers>", "<root>14</root><name>maj7#11b13</name>"),
                new ComplexChord("<chordDescriptionFile>chords_jazz.xml</chordDescriptionFile><chordExtensionMag>.7</chordExtensionMag>"
                        + "<chordExtensionAdjust>.3</chordExtensionAdjust><chordModifierMag>.8</chordModifierMag><chordModifierAdjust>.2</chordModifierAdjust>",
                        "<root>14</root><name>maj7#11b13</name>"),
                new ComplexChord("", "<root>14</root><name>7</name></harmonyInfo><harmonyInfo><root>15</root><name>m</name>"))) {
            String source = xml.replace("</Style>", variant.style() + "</Style>").replace("<root>14</root><name>7</name>", variant.info());
            var regular = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(1.75, 0, 1, "")
                    .getBytes(StandardCharsets.UTF_8))), null);
            var compact = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(2.2, 0, .7, "")
                    .getBytes(StandardCharsets.UTF_8))), null);
            double regularWidth = physicalHarmonyWidth(regular, regular.paper());
            double compactWidth = physicalHarmonyWidth(compact, compact.paper());
            if (Math.abs(compactWidth - regularWidth) > .001)
                throw new AssertionError("Fixed native composite chord size follows its text runs: " + variant + " " + regularWidth + " vs " + compactWidth);
        }
        var diagramSource = xml.replace("<Harmony>", "<FretDiagram><Harmony>").replace("</Harmony>",
                "</Harmony><fretDiagram><string no='5'><marker>circle</marker></string></fretDiagram></FretDiagram>");
        double diagramWidth = 0;
        for (double[] control : new double[][]{{1.75, 1}, {2.2, .7}}) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(diagramSource.formatted(control[0], 0, control[1], "")
                    .getBytes(StandardCharsets.UTF_8))), null);
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var diagram = Scene.leaves(scene.ink()).filter(Scene.Diagram.class::isInstance).map(Scene.Diagram.class::cast)
                    .findFirst().orElseThrow();
            var legend = diagram.frame().legend();
            double physicalWidth = HarmonyLayout.width(diagram.name(), diagram.stacks(), legend.chordStyle(), legend.structure())
                    * scene.anchors().get(0).staffScale() * score.paper().spaceMm();
            if (diagramWidth == 0) diagramWidth = physicalWidth;
            if (!legend.structure().fixedFont() || Math.abs(physicalWidth - diagramWidth) > .001)
                throw new AssertionError("Nested fretboard chord legend follows fixed physical font size");
        }
    }

    private static void nativeFixedHarmonySpacing() throws Exception {
        String body = """
                <Harmony><harmonyInfo><root>14</root><name>maj7#11b13</name></harmonyInfo></Harmony>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                """;
        String xml = """
                <museScore version="4.70"><Score><Style><Spatium>1.75</Spatium><lastSystemFillLimit>1</lastSystemFillLimit>
                <chordSymbolAFontSpatiumDependent>%d</chordSymbolAFontSpatiumDependent></Style>
                <Part><Staff id="1"><StaffType group="pitched"><mag>%s</mag></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice>%s</voice></Measure></Staff></Score></museScore>
                """;
        for (double mag : List.of(.5, 1.0, 1.3)) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(0, mag, body.repeat(4))
                    .getBytes(StandardCharsets.UTF_8))), null);
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(l -> l.mark() == HARMONY).sorted(java.util.Comparator.comparingDouble(Scene.Label::x)).toList();
            if (labels.size() != 4 || scene.anchors().size() != 4) throw new AssertionError("Fixed native Harmony spacing control");
            double width = HarmonyLayout.width(labels.get(0).value(), labels.get(0).stacks(), labels.get(0).style(),
                    labels.get(0).harmonyStructure());
            for (int i = 1; i < labels.size(); i++)
                if (labels.get(i).x() - labels.get(i - 1).x() < width - .01)
                    throw new AssertionError("Fixed native harmony text is reserved on both small and large staves");
        }
    }

    private static double physicalHarmonyWidth(Score score, Paper paper) {
        var scene = Layout.pages(score, paper).get(0).scene();
        var label = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).findFirst().orElseThrow();
        return HarmonyLayout.width(label.value(), label.stacks(), label.style(), label.harmonyStructure())
                * scene.anchors().get(0).staffScale() * paper.spaceMm();
    }

    private static void automaticLetterChordBaseline() throws Exception {
        record Control(String[] pitches, String placement, double expected) {}
        var controls = List.of(
                new Control(new String[]{"G4","G4","G4","G4"}, "", -2.50),
                new Control(new String[]{"C4","C4","C4","C4"}, "", -2.50),
                new Control(new String[]{"G4","A5","G4","G4"}, "", -2.50),
                new Control(new String[]{"G4","C6","G4","G4"}, "", -3.04),
                new Control(new String[]{"G4","G4","G4","G4"}, "placement='below'", 7.50),
                new Control(new String[]{"C4","C4","C4","C4"}, "placement='below'", 7.65),
                new Control(new String[]{"G4","G4","G4","G4"}, "default-y='30'", -3.00));
        for (var control : controls) {
            var music = new StringBuilder();
            for (String pitch : control.pitches()) music.append("""
                    <harmony %s><root><root-step>C</root-step></root><kind>major</kind></harmony>
                    <note><pitch><step>%s</step><octave>%s</octave></pitch><duration>4</duration><type>quarter</type></note>
                    """.formatted(control.placement(), pitch.substring(0, 1), pitch.substring(1)));
            String source = """
                    <score-partwise version="4.0"><part-list><score-part id="P1"><part-name>Piano</part-name></score-part></part-list>
                    <part id="P1"><measure number="1"><attributes><divisions>4</divisions><time><beats>4</beats><beat-type>4</beat-type></time>
                    <clef><sign>G</sign><line>2</line></clef></attributes>%s</measure></part></score-partwise>
                    """.formatted(music);
            var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            double top = scene.anchors().get(0).top();
            var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(label -> label.mark() == HARMONY).toList();
            if (labels.size() != 4 || labels.stream().anyMatch(label -> Math.abs(label.y() - top - control.expected()) > .02))
                throw new AssertionError("Automatic chord row baseline: " + control + " / " + labels);
        }
    }

    public static void main(String[] args) throws Exception {
        automaticLetterChordBaseline();
        authoredHarmonyPositions();
        nativeHarmonyVerticalAlignment();
        nativeScoreOffsets();
        nativeFixedHarmonyFonts();
        nativeFixedHarmonySpacing();
        nativeManualHarmony();
        nativeHarmonyClearance();
        alternateHarmonyStyles();
        simultaneousNativeHarmonyRows();
        nativeLegacyChordDefaults();
        nativeLegacyLiteralText();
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
        check("C Tristan/F♯", c + "<kind>Tristan</kind><inversion>1</inversion>");
        check("C Tristan/A♯", c + "<kind>Tristan</kind><inversion>2</inversion>");
        check("C Tristan/D♯", c + "<kind>Tristan</kind><inversion>3</inversion>");
        check("C Tristan/F♯", c + "<kind>Tristan</kind><inversion>2</inversion>"
                + "<bass><bass-step>F</bass-step><bass-alter>1</bass-alter></bass>");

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
        roman();
        denseChart();
        chordAlignment();
        FretDiagramTest.run();
        nativeNumbers();
        nativeNumberPolychords();
        nativeNumberTypography();
        nativeRomanFonts();
        nativeRomanAliases();
        nativeRomanCompactGeometry();
        nativeChartNamedWidths();
        nativeLetterNamedWidths();
        ChordSpellingTest.run();
        alteredDegrees();
        microtonalHarmony();
        compositeHarmony();
        musicXmlComponentStyles();
        musicXmlComponentPositions();
        harmonyGroupAlignment();
        nativeJazzTypography();
        nativeJazzProfiles();
        nativeMusicalParentheses();
        nativeCapoChords();
        nativeChordSpacing();
        nativeTerminalChord();
        nativeDefaultChordWidths();
        nativeStackedModifiers();
        nativeBassProfiles();
        nativePolychords();
        nativeJazzSuffixes();
        explicitChordGlyphs();
        absoluteHarmonyComponents();
        nativeChordSkyline();
        localBeamChordSkyline();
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

    private static void microtonalHarmony() throws Exception {
        String xml = """
                <score-partwise><part><measure>
                <harmony font-family="Courier New" color="#123456"><root><root-step>C</root-step><root-alter>0.5</root-alter></root>
                  <kind stack-degrees="yes">dominant</kind><bass><bass-step>G</bass-step><bass-alter>-1.5</bass-alter></bass>
                  <degree><degree-value>9</degree-value><degree-alter>-0.5</degree-alter><degree-type>alter</degree-type></degree>
                  <degree><degree-value>11</degree-value><degree-alter>1.5</degree-alter><degree-type>alter</degree-type></degree>
                </harmony><note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>
                </measure></part></score-partwise>
                """;
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var mark = score.staves().get(0).get(0).directions().stream().filter(d -> d.mark() == Score.Mark.HARMONY).findFirst().orElseThrow();
        if (!mark.value().contains("(+0.5)") || !mark.value().contains("(-0.5)") || !mark.value().contains("(-1.5)") || mark.stacks().size() != 1)
            throw new AssertionError("Microtonal chord spellings retain exact source alterations");
        var scene = Layout.engrave(score, 80);
        String svg = Svg.render(scene, new byte[0]);
        var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var runs = root.getElementsByTagName("text");
        var glyphs = new java.util.ArrayList<Integer>();
        for (int i = 0; i < runs.getLength(); i++) {
            String value = runs.item(i).getTextContent();
            if (!value.isEmpty() && Microtone.glyph(value.codePointAt(0)) != null) glyphs.add(value.codePointAt(0));
        }
        if (!glyphs.equals(List.of(0xe282, 0xe280, 0xe283, 0xe281)) || !svg.contains("Courier New") || !svg.contains("#123456"))
            throw new AssertionError("Microtonal chord and stacked degree signs use music glyphs independent of the authored text family: " + glyphs);
        var roman = new Scene(32, 20, List.of(new Scene.Label(Score.Mark.HARMONY, "(+0.5)IV7", 10, 8)), List.of());
        if (!RomanHarmony.root("(+0.5)IV") || !Svg.render(roman, new byte[0]).contains("&#" + 0xe282 + ";"))
            throw new AssertionError("Microtonal Roman functions retain the numeral and accidental");
        var number = new Scene(32, 20, List.of(new Scene.Label(Score.Mark.HARMONY, "(+0.5)37/(-0.5)5", 10, 8)), List.of());
        String numeric = Svg.render(number, new byte[0]);
        if (!numeric.contains("&#" + 0xe282 + ";") || !numeric.contains("&#" + 0xe280 + ";"))
            throw new AssertionError("Microtonal Nashville roots and bass retain their signs");
        var unknown = new Scene(32, 20, List.of(new Scene.Label(Score.Mark.HARMONY, "C(+0.37)7", 10, 8)), List.of());
        if (!Svg.render(unknown, new byte[0]).contains("(+0.37)"))
            throw new AssertionError("Unsupported tuning remains exact as a textual alteration");
    }

    private static void compositeHarmony() throws Exception {
        String header = "<score-partwise><part><measure><harmony %s>";
        String first = "<root><root-step>C</root-step></root><kind>major-seventh</kind>";
        String second = "<root><root-step>D</root-step></root><kind>minor-seventh</kind>";
        String footer = "</harmony><note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>"
                + "<type>whole</type></note></measure></part></score-partwise>";
        var dimensions = new java.util.EnumMap<HarmonyStructure.Arrangement, HarmonyLayout.Metrics>(HarmonyStructure.Arrangement.class);
        for (String arrangement : List.of("horizontal", "vertical", "diagonal")) {
            String xml = header.formatted("arrangement='" + arrangement + "'") + first + second + footer;
            var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            var direction = score.staves().get(0).get(0).directions().get(0);
            var structure = direction.harmonyStructure();
            var mode = HarmonyStructure.Arrangement.read(arrangement);
            if (!direction.value().equals("Cmaj7 | Dm7") || structure.arrangement() != mode || structure.groups().size() != 2
                    || !Reflow.ALL.apply(score, true).staves().get(0).get(0).directions().get(0).harmonyStructure().equals(structure))
                throw new AssertionError("Authored polychord layout survives import and reflow without changing its spelling");
            var scene = Layout.engrave(score, 80);
            var label = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(l -> l.mark() == HARMONY).findFirst().orElseThrow();
            var metrics = HarmonyLayout.metrics(label.value(), label.stacks(), label.style(), structure);
            dimensions.put(mode, metrics);
            String svg = Svg.render(scene, new byte[0]);
            var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
            var texts = root.getElementsByTagName("text");
            Element c = null, d = null;
            for (int j = 0; j < texts.getLength(); j++) {
                Element text = (Element) texts.item(j);
                if (text.getTextContent().equals("C")) c = text;
                if (text.getTextContent().equals("D")) d = text;
            }
            if (c == null || d == null || !label.harmonyStructure().equals(structure))
                throw new AssertionError("Each polychord group is painted and metadata reaches the scene");
            double y1 = Double.parseDouble(c.getAttribute("y")), y2 = Double.parseDouble(d.getAttribute("y"));
            if (mode == HarmonyStructure.Arrangement.HORIZONTAL) {
                if (Math.abs(y1 - y2) > .001 || svg.contains("HarmonySeparator") || !svg.contains(">/</text>"))
                    throw new AssertionError("Horizontal arrangement follows a shared baseline and slash");
            } else if (!(y1 < y2) || !svg.contains("HarmonySeparator"))
                throw new AssertionError("Vertical separation is visible in a stacked arrangement");
            if (mode == HarmonyStructure.Arrangement.DIAGONAL
                    && !(Double.parseDouble(c.getAttribute("x")) < Double.parseDouble(d.getAttribute("x"))))
                throw new AssertionError("Diagonal arrangement also shifts the second chord right");
        }
        if (!(dimensions.get(HarmonyStructure.Arrangement.VERTICAL).width() < dimensions.get(HarmonyStructure.Arrangement.HORIZONTAL).width())
                || !(dimensions.get(HarmonyStructure.Arrangement.VERTICAL).rise() > dimensions.get(HarmonyStructure.Arrangement.DIAGONAL).rise()))
            throw new AssertionError("Polychord spacing and vertical clearance follow the actual arrangement");
        String nested = header.formatted("arrangement='horizontal' placement='below'") + first
                + "<bass arrangement='vertical'><bass-step>G</bass-step></bass>" + second + footer;
        var scene = Layout.engrave(MusicXml.read(new ByteArrayInputStream(nested.getBytes(StandardCharsets.UTF_8))), 80);
        var label = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).findFirst().orElseThrow();
        var structure = label.harmonyStructure();
        var metrics = HarmonyLayout.metrics(label.value(), label.stacks(), label.style(), structure);
        if (!structure.groups().get(0).arrangedBass() || structure.groups().get(1).arrangedBass()
                || label.y() - metrics.rise() < scene.anchors().get(0).top() + 4
                || !Svg.render(scene, new byte[0]).contains("HarmonySeparator"))
            throw new AssertionError("A vertical bass remains nested within a horizontal polychord below the staff");
        String custom = header.formatted("") + first + "<bass arrangement='vertical'><bass-separator> on </bass-separator>"
                + "<bass-step>G</bass-step></bass>" + footer;
        var customScene = Layout.engrave(MusicXml.read(new ByteArrayInputStream(custom.getBytes(StandardCharsets.UTF_8))), 80);
        String customSvg = Svg.render(customScene, new byte[0]);
        if (customSvg.contains("HarmonySeparator") || !customSvg.contains("> on </text>"))
            throw new AssertionError("Authored separator text replaces the vertical rule");
        String board = header.formatted("arrangement='vertical'") + first.replace("<kind>", "<kind stack-degrees='yes'>")
                + "<degree><degree-value>9</degree-value><degree-alter>0</degree-alter><degree-type>add</degree-type></degree>"
                + "<degree><degree-value>11</degree-value><degree-alter>1</degree-alter><degree-type>alter</degree-type></degree>"
                + second + "<frame><frame-strings>6</frame-strings><frame-frets>4</frame-frets>"
                + "<frame-note><string>2</string><fret>1</fret></frame-note></frame>" + footer;
        var boardScene = Layout.engrave(MusicXml.read(new ByteArrayInputStream(board.getBytes(StandardCharsets.UTF_8))), 80);
        var diagram = Scene.leaves(boardScene.ink()).filter(Scene.Diagram.class::isInstance).map(Scene.Diagram.class::cast)
                .findFirst().orElseThrow();
        var frame = diagram.frame();
        var arranged = frame.legend().structure();
        double base = frame.withHarmonyStructure(HarmonyStructure.NONE).gridTop(diagram.name(), diagram.stacks());
        if (!arranged.arranged() || diagram.stacks().size() != 1 || frame.gridTop(diagram.name(), diagram.stacks()) <= base
                || !Svg.render(boardScene, new byte[0]).contains("HarmonySeparator"))
            throw new AssertionError("Fretboard envelopes include arranged chord rows and their localized degree stacks");
        var boxedStyle = label.style().withEnclosure(Enclosure.BOX);
        var box = HarmonyLayout.frame(label.value(), label.stacks(), boxedStyle, structure);
        var enclosed = new Scene(32, 24, List.of(new Scene.Label(HARMONY, label.content(), 5, 14, boxedStyle,
                List.of(), 0, label.stacks(), FigureStyle.STANDARD, structure)), List.of());
        String enclosedSvg = Svg.render(enclosed, new byte[0]);
        if (box.height() < metrics.height() || !enclosedSvg.contains("enclosure") || !enclosedSvg.contains("HarmonySeparator"))
            throw new AssertionError("A framed composite preserves its complete height and internal separators");
    }

    private static void musicXmlComponentStyles() throws Exception {
        String xml = """
                <score-partwise><part><measure>
                  <harmony font-size="10" color="#902020">
                    <root><root-step font-family="Courier New" font-size="14" color="#008040">C</root-step>
                      <root-alter color="#ff8800">1</root-alter></root>
                    <kind font-size="18" color="#2040cc" font-weight="bold">minor-seventh</kind>
                    <bass arrangement="vertical"><bass-separator color="#5522aa"> on </bass-separator>
                      <bass-step font-size="16" color="#000000">G</bass-step>
                      <bass-alter color="#0088aa">-0.5</bass-alter></bass>
                    <degree><degree-value color="#cc0044">9</degree-value>
                      <degree-alter color="#8844cc">-1</degree-alter><degree-type>alter</degree-type></degree>
                  </harmony><note><rest/><duration>4</duration><type>whole</type></note>
                </measure></part></score-partwise>
                """;
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var mark = score.staves().get(0).get(0).directions().get(0);
        if (!mark.value().equals("C♯m7♭9 on G(-0.5)") || mark.style().argb() != 0xff902020)
            throw new AssertionError("Component styles do not replace harmony semantics or default style");
        var ranges = mark.harmonyStructure().styles();
        var texts = ranges.stream().map(r -> mark.value().substring(r.start(), r.end())).toList();
        var colors = ranges.stream().map(r -> r.style().argb()).toList();
        if (!texts.equals(List.of("C", "♯", "m7", "♭", "9", " on ", "G", "(-0.5)"))
                || !colors.equals(List.of(0xff008040, 0xffff8800, 0xff2040cc, 0xff8844cc,
                    0xffcc0044, 0xff5522aa, 0xff000000, 0xff0088aa))
                || !ranges.get(0).style().families().equals(List.of("Courier New"))
                || !ranges.get(2).style().bold()
                || Math.abs(ranges.get(2).style().size() / mark.style().size() - 1.8) > .001)
            throw new AssertionError("Preserve individual component and inherited typography: " + texts);
        var scene = Layout.engrave(score, 80);
        var label = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).findFirst().orElseThrow();
        if (!label.harmonyStructure().equals(mark.harmonyStructure()))
            throw new AssertionError("Component ranges survive layout");
        String svg = Svg.render(scene, new byte[0]);
        for (int color : colors)
            if (!svg.contains(String.format("#%06x", color & 0xffffff)))
                throw new AssertionError("Missing authored component color");
        if (!svg.contains("Courier New") || !svg.contains("&#" + 0xe280 + ";"))
            throw new AssertionError("Use the authored text family and independent microtonal glyph");
        var plain = new HarmonyStructure(mark.harmonyStructure().arrangement(), mark.harmonyStructure().groups());
        if (HarmonyLayout.metrics(mark.value(), mark.stacks(), mark.style(), mark.harmonyStructure()).rise()
                <= HarmonyLayout.metrics(mark.value(), mark.stacks(), mark.style(), plain).rise())
            throw new AssertionError("Reserve larger authored component typography in vertical arrangements");
    }

    private static void musicXmlComponentPositions() throws Exception {
        String root = "<root><root-step%s>C</root-step></root>";
        String kind = "<kind>dominant</kind>";
        String bass = "<bass><bass-step%s>G</bass-step></bass>";
        var normal = check("C7/G", root.formatted("") + kind + bass.formatted(""));
        var moved = check("C7/G", root.formatted(" relative-x='-20' relative-y='30'")
                + kind + bass.formatted(" relative-x='25' relative-y='-10'"));
        double[] first = textPosition(normal.get(0)), extension = textPosition(normal.get(1)), last = textPosition(normal.get(normal.size()-1));
        double[] shiftedFirst = textPosition(moved.get(0)), shiftedExtension = textPosition(moved.get(1)), shiftedLast = textPosition(moved.get(moved.size()-1));
        if (Math.abs((shiftedExtension[0] - shiftedFirst[0]) - (extension[0] - first[0]) - 2) > .001
                || Math.abs((shiftedExtension[1] - shiftedFirst[1]) - (extension[1] - first[1]) - 3) > .001
                || Math.abs((shiftedLast[0] - shiftedExtension[0]) - (last[0] - extension[0]) - 2.5) > .001
                || Math.abs((shiftedLast[1] - shiftedExtension[1]) - (last[1] - extension[1]) - 1) > .001)
            throw new AssertionError("Component-relative coordinates move only their own runs");
        String source = """
                <score-partwise><part><measure><harmony>
                  <root><root-step relative-x="-20" relative-y="30">C</root-step>
                    <root-alter relative-x="5" relative-y="15">0.5</root-alter></root>
                  <kind stack-degrees="yes" bracket-degrees="yes">dominant</kind>
                  <degree><degree-value relative-x="25" relative-y="-40">9</degree-value>
                    <degree-alter>-0.5</degree-alter><degree-type>add</degree-type></degree>
                  <degree><degree-value>11</degree-value><degree-alter>1</degree-alter><degree-type>add</degree-type></degree>
                </harmony><note><rest/><duration>4</duration><type>whole</type></note></measure></part></score-partwise>
                """;
        var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var mark = score.staves().get(0).get(0).directions().get(0);
        var ranges = mark.harmonyStructure().styles();
        if (ranges.size() != 3 || ranges.get(0).x() != -2 || ranges.get(0).lift() != 3
                || ranges.get(1).x() != .5 || ranges.get(1).lift() != 1.5
                || ranges.get(2).x() != 2.5 || ranges.get(2).lift() != -4)
            throw new AssertionError("Preserve component tenths and microtonal sign offsets");
        var plain = HarmonyLayout.metrics(mark.value(), mark.stacks(), mark.style(), HarmonyStructure.NONE);
        var placed = HarmonyLayout.metrics(mark.value(), mark.stacks(), mark.style(), mark.harmonyStructure());
        if (placed.width() < plain.width() + 4.4 || placed.rise() < plain.rise() + 1
                || placed.drop() < plain.drop() + 1)
            throw new AssertionError("Reserve displaced root, degree frame and glyph extent: " + placed + " vs " + plain);
        String svg = Svg.render(Layout.engrave(score, 80), new byte[0]);
        if (!svg.contains("DegreeFrame") || !svg.contains("&#" + 0xe282 + ";"))
            throw new AssertionError("Retain displaced degree frame and quarter-sharp glyph");
    }

    private static double[] textPosition(Element text) {
        return new double[]{ Double.parseDouble(text.getAttribute("x")), Double.parseDouble(text.getAttribute("y")) };
    }

    private static void harmonyGroupAlignment() throws Exception {
        String source = """
                <score-partwise><part><measure><harmony arrangement="%s">
                  <root><root-step>C</root-step></root><kind %s>major</kind>
                  <root><root-step>G</root-step></root><kind %s>dominant-13th</kind>
                  <root><root-step>A</root-step></root><kind %s>minor</kind>
                </harmony><note><rest/><duration>4</duration><type>whole</type></note></measure></part></score-partwise>
                """;
        var vertical = MusicXml.read(new ByteArrayInputStream(source.formatted("vertical",
                "halign='left'", "halign='center'", "halign='right'").getBytes(StandardCharsets.UTF_8)));
        var directions = vertical.staves().get(0).get(0).directions();
        if (!directions.get(0).harmonyStructure().groups().stream().map(HarmonyStructure.Group::align).toList()
                .equals(List.of(Scene.Align.LEFT, Scene.Align.CENTER, Scene.Align.RIGHT)))
            throw new AssertionError("Retain each chord alignment independently");
        var positions = chordTextPositions(Layout.engrave(vertical, 80));
        if (Math.abs(positions.get("C")[0] - positions.get("G")[0]) > .001
                || positions.get("A")[0] <= positions.get("C")[0] + .2
                || !(positions.get("C")[1] < positions.get("G")[1] && positions.get("G")[1] < positions.get("A")[1]))
            throw new AssertionError("Stack vertically with a shared width and authored per-group alignment: " + positions.entrySet().stream().map(e -> e.getKey() + java.util.Arrays.toString(e.getValue())).toList());
        var horizontal = MusicXml.read(new ByteArrayInputStream(source.formatted("horizontal",
                "valign='top'", "font-size='36' relative-y='-10'", "valign='bottom'").getBytes(StandardCharsets.UTF_8)));
        positions = chordTextPositions(Layout.engrave(horizontal, 80));
        if (!(positions.get("C")[0] < positions.get("G")[0] && positions.get("G")[0] < positions.get("A")[0])
                || positions.get("C")[1] >= positions.get("G")[1] - .5
                || positions.get("A")[1] <= positions.get("G")[1] + .1)
            throw new AssertionError("Align the top and bottom of differently sized horizontal chords: " + positions.entrySet().stream().map(e -> e.getKey() + java.util.Arrays.toString(e.getValue())).toList());
        String single = source.formatted("horizontal", "valign='middle'", "", "")
                .replaceAll("(?s)<root><root-step>G.*?</harmony>", "</harmony>");
        var score = MusicXml.read(new ByteArrayInputStream(single.getBytes(StandardCharsets.UTF_8)));
        if (score.staves().get(0).get(0).directions().get(0).placement().vertical() != LabelPlacement.Vertical.MIDDLE)
            throw new AssertionError("A single harmony inherits kind vertical alignment");
    }

    private static java.util.Map<String, double[]> chordTextPositions(Scene scene) throws Exception {
        String svg = Svg.render(scene, new byte[0]);
        var document = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var texts = document.getElementsByTagName("text");
        var positions = new java.util.HashMap<String, double[]>();
        for (int i = 0; i < texts.getLength(); i++) {
            Element text = (Element) texts.item(i);
            String value = text.getTextContent();
            if (List.of("C", "G", "A").contains(value)) positions.put(value, textPosition(text));
        }
        return positions;
    }

    private static void nativeDefaultChordWidths() {
        var typography = HarmonyStructure.Typography.NATIVE_STANDARD;
        var style = HarmonyFonts.BASE.withFamilies(List.of("Edwin", "serif"));
        var chords = java.util.Map.of("C", 1.258, "Cm7", 4.241, "Cmaj7", 5.898, "C7♭9♯11", 7.741,
                "Cmaj7♯11♭13", 12.317, "C(add9)", 6.969, "Cm7/G", 6.456, "Cmaj7/B♭", 8.775);
        for (var chord : chords.entrySet()) {
            String name = chord.getKey();
            double width = HarmonyLayout.width(name, List.of(), style, HarmonyStructure.nativeTypography(name, typography));
            if (width < chord.getValue() || width > chord.getValue() + .3)
                throw new AssertionError("Native default chord reservation follows measured optical widths: " + name);
        }
        String longChord = "Cmaj7♯11♭13";
        var authoredFace = style.withFamilies(List.of("Georgia"));
        double custom = HarmonyLayout.width(longChord, List.of(), authoredFace, HarmonyStructure.nativeTypography(longChord, typography));
        if (custom < 11.211 || custom > 14.211)
            throw new AssertionError("Authored non-default serif faces use measured named advances");
    }

    private static void nativePolychords() throws Exception {
        String style = "<chordStyle>std</chordStyle><chordDescriptionFile>chords_std.xml</chordDescriptionFile>";
        String source = "<museScore version='4.70'><Score><Style>" + style + "%s</Style><Staff><Measure><voice>"
                + "<Harmony>%s</Harmony><Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note>"
                + "</Chord></voice></Measure></Staff></Score></museScore>";
        String group = "<harmonyInfo><root>%d</root><name>%s</name>%s</harmonyInfo>";
        String pair = group.formatted(14, "7", "") + group.formatted(16, "m7", "");
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted("", pair).getBytes(StandardCharsets.UTF_8))), null);
        var d = score.staves().get(0).get(0).directions().get(0);
        var metrics = HarmonyLayout.metrics(d.value(), d.stacks(), d.style(), d.harmonyStructure());
        if (!d.value().equals("C7 | Dm7") || d.harmonyStructure().groups().size() != 2
                || d.harmonyStructure().arrangement() != HarmonyStructure.Arrangement.VERTICAL
                || Math.abs(metrics.width() - 4.38) > .3 || Math.abs(metrics.height() - 3.89) > .45)
            throw new AssertionError("Repeated native harmonyInfo elements form one measured vertical polychord: " + metrics);
        String wide = "<polychordDividerThickness>0.5</polychordDividerThickness><polychordDividerSpacing>1.2</polychordDividerSpacing>";
        var custom = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(wide, pair).getBytes(StandardCharsets.UTF_8))), null);
        var c = custom.staves().get(0).get(0).directions().get(0);
        double enlarged = HarmonyLayout.metrics(c.value(), c.stacks(), c.style(), c.harmonyStructure()).height();
        if (Math.abs(enlarged - metrics.height() - 1.99) > .02)
            throw new AssertionError("Native divider spacing and stroke thickness reserve the authored ink gap");
        String font = "<chordSymbolAFontSize>20</chordSymbolAFontSize>";
        var large = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(font, pair).getBytes(StandardCharsets.UTF_8))), null);
        var largeCustom = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(font + wide, pair).getBytes(StandardCharsets.UTF_8))), null);
        var l = large.staves().get(0).get(0).directions().get(0);
        var lc = largeCustom.staves().get(0).get(0).directions().get(0);
        double change = HarmonyLayout.metrics(lc.value(), lc.stacks(), lc.style(), lc.harmonyStructure()).height()
                - HarmonyLayout.metrics(l.value(), l.stacks(), l.style(), l.harmonyStructure()).height();
        if (Math.abs(change - 1.99) > .02) throw new AssertionError("Divider staff-space settings are independent of chord font size");
        String triple = pair + group.formatted(18, "maj7", "");
        var three = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted("", triple).getBytes(StandardCharsets.UTF_8))), null);
        var t = three.staves().get(0).get(0).directions().get(0);
        var m = HarmonyLayout.metrics(t.value(), t.stacks(), t.style(), t.harmonyStructure());
        String svg = Svg.render(Layout.engrave(three, 100), new byte[0]);
        if (t.harmonyStructure().groups().size() != 3 || Math.abs(m.width() - 5.93) > .3 || Math.abs(m.height() - 6.64) > .5
                || svg.split("HarmonySeparator", -1).length - 1 != 2)
            throw new AssertionError("Three native chords share two divider rules and a common column width");
        String noDivider = "<polychordDividerThickness>0</polychordDividerThickness>";
        var zero = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(noDivider, pair).getBytes(StandardCharsets.UTF_8))), null);
        if (Svg.render(Layout.engrave(zero, 100), new byte[0]).contains("HarmonySeparator"))
            throw new AssertionError("An authored zero-width native divider remains invisible");
        String stacked = group.formatted(14, "7#9b13", "<bass>18</bass>") + group.formatted(16, "m7#9b13", "<bass>15</bass>");
        String capo = "<displayCapoChords>1</displayCapoChords><capoPosition>2</capoPosition><verticallyStackModifiers>1</verticallyStackModifiers>";
        var stackedScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(capo, stacked).getBytes(StandardCharsets.UTF_8))), null);
        var n = stackedScore.staves().get(0).get(0).directions().get(0);
        var groups = n.harmonyStructure().groups();
        if (n.stacks().size() != 2 || groups.get(0).capoShape().isBlank() || groups.get(1).capoShape().isBlank()
                || n.stacks().get(1).start() < groups.get(1).start())
            throw new AssertionError("Each native poly chord retains its own stacked range and capo transposition");
        String capoSvg = Svg.render(Layout.engrave(stackedScore, 100), new byte[0]);
        int rules = capoSvg.split("HarmonySeparator", -1).length - 1;
        int parentheses = capoSvg.split("DegreeFrame", -1).length - 1;
        if (rules != 1 || parentheses != 4)
            throw new AssertionError("Two wrapped capo shapes share one polychord divider: " + rules + " rules, " + parentheses + " sides");
    }

    private static void nativeBassProfiles() throws Exception {
        String style = "<chordStyle>std</chordStyle><chordDescriptionFile>chords_std.xml</chordDescriptionFile>";
        String source = "<museScore version='4.70'><Score><Style>" + style + "%s</Style><Staff><Measure><voice>"
                + "<Harmony><harmonyInfo><root>14</root><name>%s</name><bass>18</bass></harmonyInfo>%s</Harmony>"
                + "<Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>"
                + "</voice></Measure></Staff></Score></museScore>";
        String[] profiles = {"", "<chordBassNoteScale>0.5</chordBassNoteScale>",
                "<chordBassNoteScale>0.6</chordBassNoteScale>", "<chordBassNoteStagger>1</chordBassNoteStagger>",
                "<chordBassNoteStagger>1</chordBassNoteStagger><chordBassNoteScale>0.5</chordBassNoteScale>"};
        double[] scales = {1, .5, .8, 1, .5};
        double[] widths = {8.27, 7.32, 7.89, 8.07, 7.22};
        for (int i = 0; i < profiles.length; i++) {
            String item = i == 2 ? "<harmonyBassScale>0.8</harmonyBassScale>" : "";
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(profiles[i], "m7b5", item)
                    .getBytes(StandardCharsets.UTF_8))), null);
            var d = score.staves().get(0).get(0).directions().get(0);
            var bass = d.harmonyStructure().nativeBass();
            var metrics = HarmonyLayout.metrics(d.value(), d.stacks(), d.style(), d.harmonyStructure());
            if (!d.value().equals("Cm7♭5/E") || bass.scale() != scales[i] || bass.stagger() != (i >= 3)
                    || Math.abs(metrics.width() - widths[i]) > .3)
                throw new AssertionError("Native bass profile retains spelling and authored size: " + bass + ": " + metrics);
            if (i >= 3 && Math.abs(metrics.drop() - 2.01 * scales[i]) > .2)
                throw new AssertionError("Staggered bass must reserve its measured lower baseline");
        }
        String stacked = "<verticallyStackModifiers>1</verticallyStackModifiers><chordBassNoteStagger>1</chordBassNoteStagger>"
                + "<chordBassNoteScale>0.6</chordBassNoteScale>";
        var stackedScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(stacked, "7#9b13", "")
                .getBytes(StandardCharsets.UTF_8))), null);
        var d = stackedScore.staves().get(0).get(0).directions().get(0);
        var metrics = HarmonyLayout.metrics(d.value(), d.stacks(), d.style(), d.harmonyStructure());
        if (d.stacks().size() != 1 || Math.abs(metrics.width() - 6.23) > .3 || metrics.rise() < 2.2 || metrics.drop() < 1.15)
            throw new AssertionError("A staggered bass must share the complete stacked chord envelope");
        String capo = stacked + "<displayCapoChords>1</displayCapoChords><capoPosition>2</capoPosition>";
        var capoScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(capo, "7#9b13", "")
                .getBytes(StandardCharsets.UTF_8))), null);
        var svg = Svg.render(Layout.engrave(capoScore, 100), new byte[0]);
        if (svg.split("HarmonySeparator", -1).length - 1 != 2)
            throw new AssertionError("Both sounding and capo chord shapes use the same staggered bass separator");
    }

    private static void nativeStackedModifiers() throws Exception {
        String style = "<chordStyle>std</chordStyle><chordDescriptionFile>chords_std.xml</chordDescriptionFile>";
        String stacked = "<verticallyStackModifiers>1</verticallyStackModifiers><chordStackedModifierMag>0.5</chordStackedModifierMag>";
        String measure = "<Measure><voice><Harmony><harmonyInfo><root>14</root><name>%s</name></harmonyInfo>%s</Harmony>"
                + "<Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord></voice></Measure>";
        String xml = "<museScore version='4.70'><Score><Style>%s</Style><Staff>%s</Staff></Score></museScore>";
        var source = xml.formatted(style + stacked, measure.formatted("7#9b13", ""));
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var d = score.staves().get(0).get(0).directions().get(0);
        if (!d.value().equals("C7♯9♭13") || d.stacks().size() != 1
                || !d.stacks().get(0).degrees().equals(List.of("♯9", "♭13")) || d.stacks().get(0).nativeScale() != .75)
            throw new AssertionError("Native standard preset stacks complete authored modifiers at 75% without changing the label");
        var metrics = HarmonyLayout.metrics(d.value(), d.stacks(), d.style(), d.harmonyStructure());
        double inline = HarmonyLayout.width(d.value(), List.of(), d.style(), d.harmonyStructure());
        if (Math.abs(metrics.width() - 5.05) > .35 || metrics.width() >= inline - 2 || metrics.rise() < 2.2 || metrics.drop() < .4)
            throw new AssertionError("Measured stacked modifier width and optical vertical clearance");
        for (String suffix : List.of("m7b5", "7add9", "6/9")) {
            String single = xml.formatted(style + stacked, measure.formatted(suffix, ""));
            var plain = MuseScore.read(Xml.parse(new ByteArrayInputStream(single.getBytes(StandardCharsets.UTF_8))), null);
            if (!plain.staves().get(0).get(0).directions().get(0).stacks().isEmpty())
                throw new AssertionError("Do not stack a single modifier or main extension");
        }
        String disabled = xml.formatted(style + stacked, measure.formatted("7#9b13", "<harmonyDoNotStackModifiers>1</harmonyDoNotStackModifiers>"));
        var plain = MuseScore.read(Xml.parse(new ByteArrayInputStream(disabled.getBytes(StandardCharsets.UTF_8))), null);
        if (!plain.staves().get(0).get(0).directions().get(0).stacks().isEmpty())
            throw new AssertionError("An individual native chord can suppress the score's stacking style");
        String framed = xml.formatted(style + stacked, measure.formatted("7(b9,#11)", ""));
        var frameScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(framed.getBytes(StandardCharsets.UTF_8))), null);
        var frame = frameScore.staves().get(0).get(0).directions().get(0);
        if (frame.stacks().get(0).frame() != DegreeStack.Frame.ROUND || !frame.stacks().get(0).degrees().equals(List.of("♭9", ",♯11")))
            throw new AssertionError("Keep authored parentheses and separators with stacked native modifiers");
        String adds = xml.formatted(style + stacked, measure.formatted("add9no5", ""));
        var addScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(adds.getBytes(StandardCharsets.UTF_8))), null);
        var add = addScore.staves().get(0).get(0).directions().get(0);
        if (!add.stacks().get(0).degrees().equals(List.of("add9", "no5")))
            throw new AssertionError("Keep each spelled modifier together in its own row");
        if (!NativeChordModifiers.stacks("C", "omit3add9", .75).get(0).degrees().equals(List.of("omit3", "add9")))
            throw new AssertionError("An omitted degree is a modifier rather than the diminished-quality shorthand");
        String capo = xml.formatted(style + stacked + "<displayCapoChords>1</displayCapoChords><capoPosition>2</capoPosition>",
                measure.formatted("7#9b13", ""));
        var capoScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(capo.getBytes(StandardCharsets.UTF_8))), null);
        var shape = capoScore.staves().get(0).get(0).directions().get(0);
        if (!shape.harmonyStructure().capo().equals("B♭7♯9♭13")
                || HarmonyLayout.width(shape.value(), shape.stacks(), shape.style(), shape.harmonyStructure())
                >= HarmonyLayout.width(shape.value(), List.of(), shape.style(), shape.harmonyStructure()) - 3)
            throw new AssertionError("Relocate the same stacked modifier range when transposing the capo shape");
        String jazz = xml.formatted(style.replace("std", "jazz") + stacked, measure.formatted("7#9b13", ""));
        var jazzScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(jazz.getBytes(StandardCharsets.UTF_8))), null);
        if (jazzScore.staves().get(0).get(0).directions().get(0).stacks().get(0).nativeScale() != .5)
            throw new AssertionError("A nonstandard preset retains the authored stacked modifier magnification");
    }

    private static void nativeTerminalChord() throws Exception {
        String measure = """
                <Measure><voice><Harmony><harmonyInfo><root>14</root></harmonyInfo></Harmony>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                  <Harmony><harmonyInfo><root>15</root></harmonyInfo></Harmony>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                  <Harmony><harmonyInfo><root>16</root></harmonyInfo></Harmony>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                  <Harmony><harmonyInfo><root>17</root><name>maj7#11b13add9omit3</name></harmonyInfo></Harmony>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure>
                """;
        String xml = "<museScore version='4.70'><Score><Style><chordDescriptionFile>chords_std.xml</chordDescriptionFile>"
                + "<lastSystemFillLimit>1</lastSystemFillLimit></Style><Staff>" + measure + "</Staff></Score></museScore>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).toList();
        var finalLabel = labels.get(labels.size() - 1);
        double width = HarmonyLayout.width(finalLabel.value(), finalLabel.stacks(), finalLabel.style(), finalLabel.harmonyStructure());
        double staffRight = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .filter(l -> l.role() == Scene.LineRole.STAFF).mapToDouble(Scene.Line::endX).max().orElseThrow();
        double anchor = scene.anchors().get(scene.anchors().size() - 1).x();
        if (Math.abs(finalLabel.x() + width / 2 - anchor) > .001 || finalLabel.x() + width <= staffRight + .2
                || finalLabel.x() + width > scene.width() - score.paper().right() + .001 || anchor >= staffRight - 1)
            throw new AssertionError("A long final native chord may extend beyond a ragged closing barline while its attack remains centered and inside the staff");
    }

    private static void nativeChordSpacing() throws Exception {
        String body = """
                <Harmony><harmonyInfo><root>%d</root><name>maj7#11b13</name></harmonyInfo></Harmony>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                """;
        StringBuilder chords = new StringBuilder();
        for (int root : List.of(14, 15, 16, 17)) chords.append(body.formatted(root));
        String xml = """
                <museScore version="4.70"><Score><Style><chordDescriptionFile>chords_std.xml</chordDescriptionFile>
                  <lastSystemFillLimit>1</lastSystemFillLimit><harmonyHarmonyDistance>%s</harmonyHarmonyDistance>
                  </Style><Staff><Measure><voice>%s</voice></Measure></Staff></Score></museScore>
                """;
        double[] gaps = {0, .5, 2, 5};
        double[] baseline = null;
        double[] wideBaseline = null;
        for (double gap : gaps) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(gap, chords)
                    .getBytes(StandardCharsets.UTF_8))), null);
            if (score.staves().get(0).get(0).directions().stream()
                    .anyMatch(d -> Math.abs(d.harmonyStructure().minimumSpacing() - gap) > .001))
                throw new AssertionError("Native minimum horizontal chord spacing is retained");
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            double[] x = scene.anchors().stream().mapToDouble(Scene.Anchor::x).toArray();
            if (x.length != 4) throw new AssertionError("Chord spacing preserves rhythmic anchors");
            if (baseline == null) baseline = x;
            if (Math.abs(x[0] - baseline[0]) > .001)
                throw new AssertionError("Authored chord spacing does not move the opening anchor");
            var labels = Scene.leaves(scene.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(l -> l.mark() == HARMONY).toList();
            double priorWidth = 0;
            for (int i = 0; i < x.length; i++) {
                var label = labels.get(i);
                double width = HarmonyLayout.width(label.value(), label.stacks(), label.style(), label.harmonyStructure());
                if (i > 0 && x[i] - x[i - 1] < (priorWidth + width) / 2 + gap - .001)
                    throw new AssertionError("Each neighboring chord reserves the authored minimum spacing");
                priorWidth = width;
            }
            double staffLeft = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(l -> l.role() == Scene.LineRole.STAFF).mapToDouble(Scene.Line::x).min().orElseThrow();
            var first = labels.get(0);
            double firstWidth = HarmonyLayout.width(first.value(), first.stacks(), first.style(), first.harmonyStructure());
            if (first.x() < staffLeft - .001 || first.x() > staffLeft + 4
                    || Math.abs(first.x() + firstWidth / 2 - x[0]) > .001)
                throw new AssertionError("A long native opening chord may occupy the clef header while keeping its note-centered origin");
            if (gap == 2) wideBaseline = x;
            if (gap == 5) for (int i = 0; i < x.length; i++)
                if (Math.abs(x[i] - wideBaseline[i] - 3 * i) > .001)
                    throw new AssertionError("When chord clearance controls the rhythm, widening it adds an exact interval per attack");
        }
    }

    private static void nativeCapoChords() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Style><chordDescriptionFile>%s</chordDescriptionFile>
                  <displayCapoChords>%d</displayCapoChords><capoPosition>%d</capoPosition></Style>
                  <Staff><Measure><voice><Harmony><harmonyInfo><root>14</root><name>m7</name><bass>15</bass></harmonyInfo></Harmony>
                  <Chord><durationType>half</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                  <Harmony><harmonyInfo><root>9</root><name>7</name></harmonyInfo></Harmony>
                  <Chord><durationType>half</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                  </voice></Measure></Staff></Score></museScore>
                """;
        for (String descriptor : List.of("chords_std.xml", "chords_jazz.xml")) {
            for (int enabled : List.of(0, 1)) {
                var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(descriptor, enabled, 2)
                        .getBytes(StandardCharsets.UTF_8))), null);
                var chords = score.staves().get(0).get(0).directions();
                if (!chords.get(0).value().equals("Cm7/G") || !chords.get(1).value().equals("D♭7"))
                    throw new AssertionError("Capo display must preserve semantic chord spellings and sounding pitches");
                if (!chords.get(0).harmonyStructure().capo().equals(enabled == 1 ? "B♭m7/F" : "")
                        || !chords.get(1).harmonyStructure().capo().equals(enabled == 1 ? "B7" : ""))
                    throw new AssertionError("Capo display lowers all chord tones and chooses readable enharmonic spellings");
                var scene = Layout.engrave(score, 90);
                var svg = Xml.parse(new ByteArrayInputStream(Svg.render(scene, new byte[0]).getBytes(StandardCharsets.UTF_8)));
                var texts = svg.getElementsByTagName("text");
                int parentheses = 0;
                for (int i = 0; i < texts.getLength(); i++) {
                    String text = texts.item(i).getTextContent();
                    if (text.equals("(") || text.equals(")")) parentheses++;
                }
                if (parentheses != enabled * 4)
                    throw new AssertionError("Engraving emits the added fingering shapes in parentheses");
                if (enabled == 1) {
                    var c = chords.get(0);
                    var without = HarmonyStructure.nativeTypography(c.value(), c.harmonyStructure().typography());
                    if (HarmonyLayout.width(c.value(), c.stacks(), c.style(), c.harmonyStructure())
                            <= HarmonyLayout.width(c.value(), c.stacks(), c.style(), without) * 1.5)
                        throw new AssertionError("Horizontal reservation includes the full additional chord");
                }
            }
        }
        var slash = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted("chords_std.xml", 1, 1)
                .replace("<bass>15</bass>", "<bass>20</bass>").getBytes(StandardCharsets.UTF_8))), null);
        if (!slash.staves().get(0).get(0).directions().get(0).harmonyStructure().capo().equals("Bm7/E♯"))
            throw new AssertionError("Capo slash bass retains the original interval spelling");
        var missing = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted("chords_std.xml", 1, 2)
                .replace("<displayCapoChords>1</displayCapoChords>", "").getBytes(StandardCharsets.UTF_8))), null);
        if (!missing.staves().get(0).get(0).directions().get(0).harmonyStructure().capo().isEmpty())
            throw new AssertionError("Modern capo position alone does not enable additional chord display");
        var octave = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted("chords_std.xml", 1, 12)
                .getBytes(StandardCharsets.UTF_8))), null);
        if (!octave.staves().get(0).get(0).directions().get(0).harmonyStructure().capo().equals("Cm7/G"))
            throw new AssertionError("An octave capo preserves the chord name");
        var legacySource = source.formatted("chords_std.xml", 1, 2)
                .replace("version=\"4.70\"", "version=\"3.6\"")
                .replace("<displayCapoChords>1</displayCapoChords>", "")
                .replace("<harmonyInfo>", "").replace("</harmonyInfo>", "");
        var legacy = MuseScore.read(Xml.parse(new ByteArrayInputStream(legacySource.getBytes(StandardCharsets.UTF_8))), null);
        if (!legacy.staves().get(0).get(0).directions().get(0).harmonyStructure().capo().equals("B♭m7/F"))
            throw new AssertionError("Legacy written capo position enables alternate chord spelling");
        String board = """
                <museScore version="4.70"><Score><Style><displayCapoChords>1</displayCapoChords><capoPosition>2</capoPosition></Style>
                  <Staff><Measure><voice><FretDiagram><Harmony><harmonyInfo><root>14</root><name>m7</name></harmonyInfo></Harmony>
                    <string no="2"><dot>2</dot></string></FretDiagram>
                  <Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                  </voice></Measure></Staff></Score></museScore>
                """;
        var diagram = MuseScore.read(Xml.parse(new ByteArrayInputStream(board.getBytes(StandardCharsets.UTF_8))), null)
                .staves().get(0).get(0).directions().stream().filter(d -> d.diagram() != null).findFirst().orElseThrow();
        if (!diagram.diagram().legend().structure().capo().equals("B♭m7"))
            throw new AssertionError("Fretboard legends retain the same transposed chord shape");
    }

    private static void nativeMusicalParentheses() throws Exception {
        String xml = """
                <museScore version="4.70"><Score><Style><chordDescriptionFile>chords_std.xml</chordDescriptionFile>
                  <harmonyParenUseSmuflSym>%d</harmonyParenUseSmuflSym></Style><Staff><Measure><voice>
                  <Harmony><harmonyInfo><root>14</root><name>7(b9)</name></harmonyInfo></Harmony>
                  <Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                  </voice></Measure></Staff></Score></museScore>
                """;
        for (int enabled : List.of(0, 1)) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(enabled)
                    .getBytes(StandardCharsets.UTF_8))), null);
            var direction = score.staves().get(0).get(0).directions().get(0);
            if (!direction.value().equals("C7(♭9)") || direction.harmonyStructure().musicalParentheses() != (enabled == 1))
                throw new AssertionError("Native parenthesis style preserves semantic chord spelling");
            var scene = Layout.engrave(score, 90);
            var label = chordLabel(scene);
            var svg = Xml.parse(new ByteArrayInputStream(Svg.render(scene, new byte[0]).getBytes(StandardCharsets.UTF_8)));
            var texts = svg.getElementsByTagName("text");
            int signs = 0;
            for (int i = 0; i < texts.getLength(); i++) {
                var text = (Element) texts.item(i);
                String value = text.getTextContent();
                if (value.equals(Character.toString(0xe875)) || value.equals(Character.toString(0xe876))) {
                    signs++;
                    double size = Double.parseDouble(text.getAttribute("font-size"));
                    double height = size * 3.988 / 4;
                    if (height < 1.6 || height > 1.7 || Math.abs(textPosition(text)[1] - label.y() - .1) > .02)
                        throw new AssertionError("Tall music parentheses match native optical height and baseline");
                }
            }
            if (signs != enabled * 2)
                throw new AssertionError("Render each authored native chord parenthesis with its tall SMuFL counterpart");
        }
    }

    private static void nativeJazzProfiles() throws Exception {
        String jazz = "<chordStyle>jazz</chordStyle><chordDescriptionFile>chords_jazz.xml</chordDescriptionFile>";
        String source = "<museScore version='4.70'><Score><Style>%s</Style><Staff><Measure><voice>"
                + "<Harmony>%s</Harmony><Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>"
                + "</voice></Measure></Staff></Score></museScore>";
        String chord = "<harmonyInfo><root>14</root><name>7#9b13</name></harmonyInfo>";
        String combined = "<chordExtensionMag>0.6</chordExtensionMag><chordExtensionAdjust>-0.7</chordExtensionAdjust>"
                + "<chordModifierMag>0.6</chordModifierMag><chordModifierAdjust>0.5</chordModifierAdjust>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(jazz + combined, chord)
                .getBytes(StandardCharsets.UTF_8))), null);
        var d = score.staves().get(0).get(0).directions().get(0);
        var ranges = d.harmonyStructure().styles();
        if (ranges.size() != 2 || ranges.get(0).start() != 1 || ranges.get(0).end() != 2
                || ranges.get(1).start() != 2 || ranges.get(1).end() != d.value().length()
                || Math.abs(ranges.get(0).style().size() / d.style().size() - .6) > 1e-6
                || Math.abs(ranges.get(1).style().size() / d.style().size() - .6) > 1e-6)
            throw new AssertionError("Native jazz size controls apply to the distinct written extension and modifier ranges");
        var svg = Xml.parse(new ByteArrayInputStream(Svg.render(Layout.engrave(score, 100), new byte[0]).getBytes(StandardCharsets.UTF_8)));
        double root = textY(svg, "C"), extension = textY(svg, "7"), modifiers = textY(svg, "♯9♭13");
        if (Math.abs(extension - root + 1.015) > .01 || Math.abs(modifiers - root - .065) > .01)
            throw new AssertionError("Native jazz extension and modifier shifts are independent and follow the measured staff-space baselines");
        var suspension = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(jazz + "<chordModifierMag>0.6</chordModifierMag>",
                chord.replace("7#9b13", "sus4")).getBytes(StandardCharsets.UTF_8))), null);
        var susRange = suspension.staves().get(0).get(0).directions().get(0).harmonyStructure().styles().get(0);
        if (susRange.start() != 1 || susRange.end() != 5)
            throw new AssertionError("A native jazz suspended chord scales the sus word and interval together");
        String stack = "<verticallyStackModifiers>1</verticallyStackModifiers>";
        var scaled = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(jazz + stack + "<chordModifierMag>0.6</chordModifierMag>", chord)
                .getBytes(StandardCharsets.UTF_8))), null);
        var scaledSvg = Xml.parse(new ByteArrayInputStream(Svg.render(Layout.engrave(scaled, 100), new byte[0]).getBytes(StandardCharsets.UTF_8)));
        if (Math.abs(textY(scaledSvg, "♭13") - textY(scaledSvg, "♯9") - .9225) > .02)
            throw new AssertionError("A reduced native jazz modifier column also reduces its row spacing");
        var plain = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(jazz.replace("jazz", "std") + combined, chord)
                .getBytes(StandardCharsets.UTF_8))), null);
        if (plain.staves().get(0).get(0).directions().get(0).harmonyStructure().jazzStyle().styled())
            throw new AssertionError("The native standard preset keeps its unchanged extension/modifier sizing");
        var large = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(jazz + combined + "<chordSymbolAFontSize>20</chordSymbolAFontSize>", chord)
                .getBytes(StandardCharsets.UTF_8))), null);
        if (Math.abs(large.staves().get(0).get(0).directions().get(0).harmonyStructure().styles().get(0).lift() - 2.03) > .03)
            throw new AssertionError("Jazz offset controls follow the authored chord font magnification");
        String poly = chord + "<harmonyInfo><root>16</root><name>m7#9b13</name></harmonyInfo>";
        var polyScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(jazz + combined, poly)
                .getBytes(StandardCharsets.UTF_8))), null);
        var p = polyScore.staves().get(0).get(0).directions().get(0);
        if (p.harmonyStructure().styles().size() != 4 || p.harmonyStructure().styles().get(2).start() < p.harmonyStructure().groups().get(1).start())
            throw new AssertionError("Every native jazz poly chord retains its own modifier style ranges");
        var capoScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(jazz + combined
                + "<displayCapoChords>1</displayCapoChords><capoPosition>2</capoPosition>", chord).getBytes(StandardCharsets.UTF_8))), null);
        var capoSvg = Xml.parse(new ByteArrayInputStream(Svg.render(Layout.engrave(capoScore, 100), new byte[0]).getBytes(StandardCharsets.UTF_8)));
        var texts = capoSvg.getElementsByTagName("text");
        int extensions = 0;
        for (int i = 0; i < texts.getLength(); i++) if (texts.item(i).getTextContent().equals("7")) extensions++;
        if (extensions != 2) throw new AssertionError("Capo shapes retain independent jazz extension styling after transposition");
    }

    private static double textY(Element svg, String value) {
        var texts = svg.getElementsByTagName("text");
        for (int i = 0; i < texts.getLength(); i++) {
            Element t = (Element) texts.item(i);
            if (t.getTextContent().equals(value)) return Double.parseDouble(t.getAttribute("y"));
        }
        throw new AssertionError("Missing expected harmony text run " + value);
    }

    private static void nativeJazzTypography() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Style><chordStyle>jazz</chordStyle>%s</Style><Staff><Measure><voice>
                  <Harmony><harmonyInfo><root>14</root><name>m7b5</name></harmonyInfo></Harmony>
                  <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                  <Harmony><harmonyInfo><root>14</root><name>sus2</name></harmonyInfo></Harmony>
                  <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var normal = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted("").getBytes(StandardCharsets.UTF_8))), null);
        var jazz = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(
                "<chordDescriptionFile>chords_jazz.xml</chordDescriptionFile>").getBytes(StandardCharsets.UTF_8))), null);
        var controls = normal.staves().get(0).get(0).directions();
        var directions = jazz.staves().get(0).get(0).directions();
        if (controls.stream().anyMatch(d -> d.harmonyStructure().typography() != HarmonyStructure.Typography.NATIVE_STANDARD || !d.harmonyStructure().arranged())
                || directions.stream().anyMatch(d -> d.harmonyStructure().typography() != HarmonyStructure.Typography.JAZZ)
                || !controls.stream().map(Score.Direction::value).toList().equals(directions.stream().map(Score.Direction::value).toList())
                || !directions.get(0).style().families().equals(List.of("MuseJazz Text", "cursive", "Comic Sans MS", "sans-serif")))
            throw new AssertionError("Only an explicit jazz descriptor chooses jazz typography without modifying chord spelling");
        String svg = Svg.render(Layout.engrave(jazz, 80), new byte[0]);
        var document = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var texts = document.getElementsByTagName("text");
        var positions = new java.util.HashMap<String, double[]>();
        for (int i = 0; i < texts.getLength(); i++) {
            Element text = (Element) texts.item(i);
            String value = text.getTextContent();
            if (List.of("C", "Cm7", "♭5", "sus", "2").contains(value)) positions.put(value, textPosition(text));
        }
        if (positions.size() != 5 || Math.abs(positions.get("C")[1] - positions.get("Cm7")[1]) > .001
                || positions.get("♭5")[1] >= positions.get("Cm7")[1] - .5
                || positions.get("2")[1] >= positions.get("sus")[1] - .5
                || !svg.contains("MuseJazz Text"))
            throw new AssertionError("Jazz primary extension baseline, raised alteration and suspension");

        var plain = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(
                "<chordDescriptionFile>chords_std.xml</chordDescriptionFile>").getBytes(StandardCharsets.UTF_8))), null);
        var plainDirections = plain.staves().get(0).get(0).directions();
        if (plainDirections.stream().anyMatch(d -> d.harmonyStructure().typography() != HarmonyStructure.Typography.NATIVE_STANDARD)
                || !plainDirections.get(0).style().families().equals(List.of("Edwin", "serif"))
                || !plainDirections.stream().map(Score.Direction::value).toList().equals(directions.stream().map(Score.Direction::value).toList()))
            throw new AssertionError("Explicit standard native descriptor retains text and serif preference");
        String standardSvg = Svg.render(Layout.engrave(plain, 80), new byte[0]);
        var standardDocument = Xml.parse(new ByteArrayInputStream(standardSvg.getBytes(StandardCharsets.UTF_8)));
        var standardTexts = standardDocument.getElementsByTagName("text");
        var standardPositions = new java.util.HashMap<String, double[]>();
        for (int i = 0; i < standardTexts.getLength(); i++) {
            Element text = (Element) standardTexts.item(i);
            String value = text.getTextContent();
            if (List.of("Cm7♭5", "Csus2").contains(value)) standardPositions.put(value, textPosition(text));
        }
        if (standardPositions.size() != 2 || !standardSvg.contains("Edwin")
                || Math.abs(standardPositions.get("Cm7♭5")[1] - standardPositions.get("Csus2")[1]) > .001)
            throw new AssertionError("Standard native chord suffixes print intact along the root baseline");
    }

    private static void nativeJazzSuffixes() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Style><chordDescriptionFile>chords_jazz.xml</chordDescriptionFile></Style>
                  <Staff><Measure><voice><Harmony><harmonyInfo><root>14</root><name>%s</name></harmonyInfo></Harmony>
                    <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                  </voice></Measure></Staff></Score></museScore>
                """;
        record Suffix(String value, List<String> runs, int baselineRuns) {}
        var controls = List.of(
                new Suffix("6/9", List.of("C6/9"), 1),
                new Suffix("add9", List.of("C", "add9"), 1),
                new Suffix("madd9", List.of("Cm", "add9"), 1),
                new Suffix("7sus4", List.of("C7", "sus", "4"), 2),
                new Suffix("13sus4", List.of("C13", "sus", "4"), 2),
                new Suffix("7(#9b13)", List.of("C7", "(♯9♭13)"), 1),
                new Suffix("7b9#11", List.of("C7", "♭9♯11"), 1),
                new Suffix("7alt", List.of("C7", "alt"), 1),
                new Suffix("7no3", List.of("C7", "no3"), 1),
                new Suffix("m(maj7)", List.of("Cm", "(maj7)"), 1),
                new Suffix("mM7", List.of("Cm", "M7"), 1),
                new Suffix("mΔ7", List.of("Cm", "Δ7"), 1));
        for (var control : controls) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(control.value()).getBytes(StandardCharsets.UTF_8))), null);
            var scene = Layout.engrave(score, 80);
            var document = Xml.parse(new ByteArrayInputStream(Svg.render(scene, new byte[0]).getBytes(StandardCharsets.UTF_8)));
            var texts = document.getElementsByTagName("text");
            var runs = new java.util.ArrayList<Element>();
            for (int i = 0; i < texts.getLength(); i++) {
                Element text = (Element) texts.item(i);
                if (control.runs().contains(text.getTextContent())) runs.add(text);
            }
            if (!runs.stream().map(Element::getTextContent).toList().equals(control.runs()))
                throw new AssertionError("Jazz suffix spelling: " + control);
            double baseline = textPosition(runs.get(0))[1];
            for (int i = 0; i < runs.size(); i++) {
                double y = textPosition(runs.get(i))[1];
                if (i < control.baselineRuns() ? Math.abs(y - baseline) > .001 : y >= baseline - .5)
                    throw new AssertionError("Jazz suffix baseline: " + control.value());
            }
        }
    }

    private static void explicitChordGlyphs() throws Exception {
        String source = """
                <score-partwise><part><measure><harmony font-family="Courier New" color="#902020">
                  <root><root-step>C</root-step></root>
                  <kind use-symbols="yes" stack-degrees="yes" bracket-degrees="yes" color="#008040">major-minor</kind>
                  <degree><degree-value symbol="major" color="#2040cc">7</degree-value>
                    <degree-alter>0</degree-alter><degree-type>alter</degree-type></degree>
                  <degree><degree-value symbol="augmented">11</degree-value>
                    <degree-alter>0</degree-alter><degree-type>add</degree-type></degree>
                </harmony><note><rest/><duration>4</duration><type>whole</type></note></measure></part></score-partwise>
                """;
        var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var direction = score.staves().get(0).get(0).directions().get(0);
        if (!direction.value().equals("C-[△7,add+11]") || direction.stacks().size() != 1)
            throw new AssertionError("SMuFL symbols do not alter harmonic spelling");
        var symbols = direction.harmonyStructure().styles().stream().filter(r -> r.symbol() != null).map(HarmonyStructure.StyleRange::symbol).toList();
        if (!symbols.equals(List.of(HarmonyStructure.QualitySymbol.MINOR, HarmonyStructure.QualitySymbol.MAJOR,
                HarmonyStructure.QualitySymbol.AUGMENTED)))
            throw new AssertionError("Retain authored quality symbols, including degree columns");
        String svg = Svg.render(Layout.engrave(score, 80), new byte[0]);
        for (int code : new int[]{0xe873, 0xe874, 0xe872})
            if (!svg.contains("&#" + code + ";")) throw new AssertionError("Missing SMuFL chord symbol " + code);
        if (!svg.contains("Courier New") || !svg.contains("#008040") || !svg.contains("#2040cc") || !svg.contains("DegreeFrame"))
            throw new AssertionError("Symbol sizes/colors and surrounding text family survive in a degree stack");
        var roman = check("IV△7", "<function>IV</function><kind use-symbols='yes'>major-seventh</kind>");
        if (!roman.stream().anyMatch(e -> e.getTextContent().equals(Character.toString(0xe873))))
            throw new AssertionError("Explicit Roman symbols use the same score glyphs");
        for (String[] quality : List.of(new String[]{"diminished-seventh", "C°7", "0"},
                new String[]{"half-diminished", "Cø", "1"}, new String[]{"augmented-seventh", "C+7", "2"})) {
            var runs = check(quality[1], "<root><root-step>C</root-step></root><kind use-symbols='yes'>" + quality[0] + "</kind>");
            int code = 0xe870 + Integer.parseInt(quality[2]);
            if (runs.stream().noneMatch(e -> e.getTextContent().equals(Character.toString(code))))
                throw new AssertionError("Missing explicit chord quality glyph " + quality[0]);
        }
    }

    private static void absoluteHarmonyComponents() throws Exception {
        String source = """
                <score-partwise><part><measure><attributes><divisions>4</divisions></attributes>
                  <harmony><root><root-step default-x="15" default-y="40" relative-x="5" relative-y="10">C</root-step>
                    <root-alter default-x="40" default-y="35">1</root-alter></root>
                    <kind use-symbols="yes" default-x="65" default-y="30" relative-x="5">major-seventh</kind>
                    <degree><degree-value default-x="90" default-y="25">9</degree-value>
                      <degree-alter>0</degree-alter><degree-type>add</degree-type></degree>
                  </harmony><note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>quarter</type></note>
                </measure></part></score-partwise>
                """;
        var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var direction = score.staves().get(0).get(0).directions().stream().filter(d -> d.mark() == HARMONY).findFirst().orElseThrow();
        if (!direction.harmonyStructure().absoluteComponents() || !direction.value().equals("C♯△7add9"))
            throw new AssertionError("Keep source chord components and their absolute origins");
        var scene = Layout.engrave(score, 100);
        var label = chordLabel(scene);
        var anchor = scene.anchors().get(0);
        if (label.harmonyStructure().absoluteComponents()
                || !label.harmonyStructure().styles().stream().filter(r -> r.origin() != null).allMatch(r -> r.origin().resolved()))
            throw new AssertionError("Resolve authored chord positions once the actual staff and beat are known");
        String svg = Svg.render(scene, new byte[0]);
        var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var texts = root.getElementsByTagName("text");
        var points = new java.util.HashMap<String, double[]>();
        for (int i = 0; i < texts.getLength(); i++) {
            Element text = (Element) texts.item(i);
            if (List.of("C", "♯", Character.toString(0xe873), "7", "9").contains(text.getTextContent()))
                points.put(text.getTextContent(), textPosition(text));
        }
        for (var entry : java.util.Map.of("C", new double[]{2, 5}, "♯", new double[]{4, 3.5}, "9", new double[]{9, 2.5}).entrySet()) {
            double[] point = points.get(entry.getKey()), expected = entry.getValue();
            if (point == null || Math.abs(point[0] - anchor.x() - expected[0]) > .001
                    || Math.abs(point[1] - anchor.top() + expected[1]) > .001)
                throw new AssertionError("Absolute harmony origin: " + entry.getKey());
        }
        double[] triangle = points.get(Character.toString(0xe873)), seventh = points.get("7");
        if (triangle == null || seventh == null || Math.abs(triangle[0] - anchor.x() - 7) > .03 || seventh[0] <= triangle[0] + .3)
            throw new AssertionError("A multi-run quality component shares a single absolute origin without overlapping");
        String composite = """
                <score-partwise><part><measure><harmony arrangement="vertical">
                  <root><root-step>C</root-step></root><kind>major</kind>
                  <root><root-step default-x="35" default-y="50">G</root-step></root><kind>minor-seventh</kind>
                </harmony><note><rest/><duration>4</duration><type>whole</type></note></measure></part></score-partwise>
                """;
        var arranged = MusicXml.read(new ByteArrayInputStream(composite.getBytes(StandardCharsets.UTF_8)));
        var arrangedScene = Layout.engrave(arranged, 80);
        var positions = chordTextPositions(arrangedScene);
        var beat = arrangedScene.anchors().get(0);
        if (Math.abs(positions.get("G")[0] - beat.x() - 3.5) > .001
                || Math.abs(positions.get("G")[1] - beat.top() + 5) > .001)
            throw new AssertionError("Absolute component positions survive vertical chord arrangement");
    }

    private static void localBeamChordSkyline() {
        for (boolean below : List.of(false, true)) {
            for (boolean reversed : List.of(false, true)) {
                var ink = new java.util.ArrayList<Scene.Ink>();
                double leftY = below ? 26 : 8, rightY = below ? 36 : 18;
                if (reversed) {
                    double swap = leftY;
                    leftY = rightY;
                    rightY = swap;
                }
                ink.add(new Scene.Beam(10, leftY, 30, rightY, .5));
                double at = (below == reversed) ? 28 : 12;
                var expressions = new Expressions();
                expressions.add(new Score.Direction(Score.Time.ZERO, HARMONY, "C", below), at);
                expressions.finish(ink, 0, 5, 40, 20, 4, 50);
                var label = ink.stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                        .findFirst().orElseThrow();
                if (below ? label.y() >= 31 : label.y() <= 14)
                    throw new AssertionError("Harmony follows the overlapping part of a sloped beam, not its remote end");
            }
        }
    }

    private static void nativeChordSkyline() throws Exception {
        var typography = HarmonyStructure.Typography.NATIVE_STANDARD;
        var simple = HarmonyLayout.metrics("C", List.of(), HarmonyFonts.BASE, HarmonyStructure.nativeTypography("C", typography));
        var major = HarmonyLayout.metrics("Cmaj7", List.of(), HarmonyFonts.BASE, HarmonyStructure.nativeTypography("Cmaj7", typography));
        if (simple.rise() >= HarmonyLayout.ASCENT - .2 || simple.drop() >= .15
                || major.drop() <= .3 || major.drop() >= .65)
            throw new AssertionError("Baseline standard chord ink uses proportional-serif optical bounds");
        String source = """
                <museScore version="4.70"><Score><Style><chordDescriptionFile>chords_std.xml</chordDescriptionFile></Style>
                  <Staff><Measure><voice>
                    <Harmony><harmonyInfo><root>14</root></harmonyInfo></Harmony>
                    <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                    <Rest><durationType>quarter</durationType></Rest>
                    %s<Chord><durationType>half</durationType><Note><pitch>%d</pitch><tpc>14</tpc></Note></Chord>
                  </voice></Measure></Staff></Score></museScore>
                """;
        var low = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted("", 60)
                .getBytes(StandardCharsets.UTF_8))), null), 96);
        var high = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted("", 96)
                .getBytes(StandardCharsets.UTF_8))), null), 96);
        double lowY = chordLabel(low).y() - low.anchors().get(0).top();
        double highY = chordLabel(high).y() - high.anchors().get(0).top();
        if (Math.abs(lowY - highY) > .001)
            throw new AssertionError("A remote note outside every chord does not enlarge the harmony skyline");
        String second = "<Harmony><harmonyInfo><root>15</root></harmonyInfo></Harmony>";
        var aligned = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(second, 96)
                .getBytes(StandardCharsets.UTF_8))), null), 96);
        var labels = Scene.leaves(aligned.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).toList();
        if (labels.size() != 2 || Math.abs(labels.get(0).y() - labels.get(1).y()) > .001
                || labels.get(0).y() - aligned.anchors().get(0).top() >= lowY)
            throw new AssertionError("Chord-specific skyline still aligns auto-positioned labels at actual note obstacles");
        var descenders = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(source.formatted(
                "<Harmony><harmonyInfo><root>15</root><name>maj7</name></harmonyInfo></Harmony>", 60)
                .getBytes(StandardCharsets.UTF_8))), null), 96);
        labels = Scene.leaves(descenders.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).toList();
        if (labels.size() != 2 || Math.abs(labels.get(0).y() - labels.get(1).y()) > .001)
            throw new AssertionError("Standard chord baseline alignment remains exact across differing descenders");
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
        var circle = HarmonyLayout.frame(board.name(), board.stacks(), legend, board.frame().legend().structure());
        if (frame.shape() != Enclosure.Shape.RECTANGLE || frame.roundness() != 1 || frame.padding() != .3
                || legend.enclosure().shape() != Enclosure.Shape.CIRCLE || circle.width() != circle.height()
                || board.frame().gridTop(board.name()) <= circle.height()
                || board.frame().halfWidth(board.name()) < circle.width() / 2)
            throw new AssertionError("Reserve the chord frame around each name and above the board");
        String svg = Svg.render(scene, new byte[0]);
        var framedTexts = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8))).getElementsByTagName("text");
        List<String> printed = new java.util.ArrayList<>();
        for (int i = 0; i < framedTexts.getLength(); i++) printed.add(framedTexts.item(i).getTextContent());
        if (svg.split("class='enclosure'").length != 3 || !printed.containsAll(List.of("Cmaj7", "5m7")))
            throw new AssertionError("Framed chord and number-chart glyphs retain independent typography");

        String colored = source.replace("<chordSymbolAFramePadding>0.3</chordSymbolAFramePadding>", """
                <chordSymbolAFramePadding>0.3</chordSymbolAFramePadding>
                <chordSymbolAFrameFgColor r="40" g="90" b="180" a="255"/>
                <chordSymbolAFrameBgColor r="250" g="200" b="45" a="128"/>
                <nashvilleNumberFrameFgColor r="180" g="30" b="50" a="255"/>
                <nashvilleNumberFrameBgColor r="40" g="180" b="80" a="200"/>
                """);
        for (String name : List.of("C", "C7", "Cmaj7", "Csus4", "Cdim7")) {
            var chart = HarmonyStructure.nativeTypography(name, HarmonyStructure.Typography.NATIVE_STANDARD);
            var rectangular = label.style().withEnclosure(new Enclosure(Enclosure.Shape.RECTANGLE, .5, .2, 0).withNativeGeometry());
            var round = label.style().withEnclosure(new Enclosure(Enclosure.Shape.CIRCLE, .5, .2, 0).withNativeGeometry());
            var rect = HarmonyLayout.frame(name, List.of(), rectangular, chart);
            var circular = HarmonyLayout.frame(name, List.of(), round, chart);
            if (rect.width() + .001 < rect.height() || Math.abs(circular.width() - rect.width()) > .001
                    || Math.abs(circular.width() - circular.height()) > .001)
                throw new AssertionError("Native harmony circle uses the diameter of its rectangular frame");
        }
        var coloredScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(colored.getBytes(StandardCharsets.UTF_8))), null);
        String coloredSvg = Svg.render(Layout.engrave(coloredScore, 80), new byte[0]).toLowerCase(java.util.Locale.ROOT);
        if (!coloredSvg.contains("#285ab4") || !coloredSvg.contains("#fac82d") || !coloredSvg.contains("#b41e32")
                || coloredSvg.contains("#28b450"))
            throw new AssertionError("Native harmony frame foreground and rectangular background preserve authored colors");

        String local = source.replace("<Harmony><root>", """
                <Harmony><size>15</size><family>Georgia</family><fontStyle>5</fontStyle>
                <frameType>0</frameType><root>""").replace("<harmonyType>2", "<size>9</size><harmonyType>2");
        score = MuseScore.read(Xml.parse(new ByteArrayInputStream(local.getBytes(StandardCharsets.UTF_8))), null);
        var directions = score.staves().get(0).get(0).directions();
        var first = directions.get(0).style();
        var second = directions.get(1).diagram().legend().chordStyle();
        if (!first.bold() || first.decoration().underline() != 1 || !first.families().equals(List.of("Georgia"))
                || first.enclosure().visible() || Math.abs(HarmonyFonts.scale(first) - 1.5) > .001
                || !second.enclosure().equals(legend.enclosure()) || Math.abs(HarmonyFonts.scale(second) - .9) > .001)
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
                || !svg.contains("italic bold") || Math.abs(HarmonyFonts.scale(directions.get(2).style()) - .9) > .001
                || Math.abs(HarmonyFonts.scale(directions.get(3).style()) - 1.5) > .001)
            throw new AssertionError("Independent chord, diagram, numeral and number-chart scales");
        var chordStructure = grid.legend().structure();
        double width = HarmonyLayout.width("Cm7", List.of(), style, chordStructure);
        var unscaled = style.withFlags(false, false).withSize(HarmonyFonts.BASE.size());
        if (Math.abs(grid.halfWidth("Cm7") - width / 2) > 1e-6
                || width <= HarmonyLayout.width("Cm7", List.of(), unscaled, chordStructure) * 1.5)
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
                || !directions.get(2).style().families().equals(List.of("Times New Roman"))
                || Math.abs(HarmonyFonts.scale(directions.get(2).style()) - 1.2) > .001
                || !directions.get(3).style().families().equals(List.of("Arial")))
            throw new AssertionError("Independent native font families with and without size overrides");

        var ruled = source.replace("<chordSymbolAFontStyle>3", "<chordSymbolAFontStyle>12");
        score = MuseScore.read(Xml.parse(new ByteArrayInputStream(ruled.getBytes(StandardCharsets.UTF_8))), null);
        svg = Svg.render(Layout.engrave(score, 110), new byte[0]);
        if (!svg.contains("Edwin") || svg.split("text-decoration-line:underline").length != 3
                || svg.split("text-decoration-line:line-through").length != 3)
            throw new AssertionError("Apply native rules to the full standard chord and diagram runs");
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

    private static void nativeRomanFonts() throws Exception {
        String template = """
                <museScore version="4.70"><Score><Style>%s</Style><Staff><Measure><voice>
                  <Harmony><harmonyType>1</harmonyType><harmonyInfo><name>V65</name></harmonyInfo>%s</Harmony>
                  <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        String[][] controls = {
                {"", "", "default"},
                {"<romanNumeralFontFace>Campania</romanNumeralFontFace>", "", "Campania"},
                {"<romanNumeralFontFace>Arial</romanNumeralFontFace>", "", "Arial"},
                {"<romanNumeralFontFace>Courier New</romanNumeralFontFace>", "", "Courier New"},
                {"<romanNumeralFontFace>Campania</romanNumeralFontFace>", "<family>Times New Roman</family>", "Times New Roman"}
        };
        for (String[] control : controls) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted(control[0], control[1])
                    .getBytes(StandardCharsets.UTF_8))), null);
            var direction = score.staves().get(0).get(0).directions().get(0);
            boolean text = !control[2].equals("default") && !control[2].equals("Campania");
            if (!"V65".equals(direction.value()) || (direction.harmonyStructure().typography() == HarmonyStructure.Typography.NATIVE_CHART_TEXT) != text)
                throw new AssertionError("Native Roman typography follows the authored font");
            String svg = Svg.render(Layout.engrave(score, 80), new byte[0]);
            if (control[2].equals("Arial") && !svg.contains("Arial&quot;,sans-serif")
                    || control[2].equals("Courier New") && !svg.contains("Courier New&quot;,monospace"))
                throw new AssertionError("Keep native chart font fallback metric-compatible");
            var document = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
            var texts = document.getElementsByTagName("text");
            List<String> printed = new java.util.ArrayList<>();
            for (int j = 0; j < texts.getLength(); j++) printed.add(texts.item(j).getTextContent());
            if (text ? !printed.contains("V65") : !printed.containsAll(List.of("V", "6", "5")))
                throw new AssertionError("Roman inversion uses the selected font's text or compact figure layout: " + control[2]);
        }
    }

    private static void nativeRomanAliases() throws Exception {
        String[] sourceNames = {"bII6", "#iv65", "viio7", "viio", "V7/bII", "Cad64", "V6/5", "VIIb6"};
        List<String> expected = List.of("♭II6", "♯iv65", "vii°7", "vii°", "V7/♭II", "Cad64", "V6/5", "VIIb6");
        StringBuilder measures = new StringBuilder();
        for (String name : sourceNames) measures.append("""
                <Measure><voice><Harmony><harmonyType>1</harmonyType><harmonyInfo><name>%s</name></harmonyInfo></Harmony>
                  <Rest><durationType>whole</durationType></Rest></voice></Measure>
                """.formatted(name));
        String template = "<museScore version='4.70'><Score><Style>%s</Style><Staff>%s</Staff></Score></museScore>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted("", measures).getBytes(StandardCharsets.UTF_8))), null);
        var labels = score.staves().get(0).stream().flatMap(b -> b.directions().stream()).map(Score.Direction::value).toList();
        if (!labels.equals(expected) || !RomanHarmony.root("Cad"))
            throw new AssertionError("Native compact Roman aliases and cadential figures: " + labels);
        var svg = Svg.render(Layout.engrave(score, 100), new byte[0]);
        var texts = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8))).getElementsByTagName("text");
        List<String> printed = new java.util.ArrayList<>();
        for (int j = 0; j < texts.getLength(); j++) printed.add(texts.item(j).getTextContent());
        if (!printed.containsAll(List.of("Cad", "6", "4", "vii", Character.toString(0xe870), "7", "/5")))
            throw new AssertionError("Compact cadential figures and diminished aliases use structured Roman runs: " + printed);
        score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted("<romanNumeralFontFace>Arial</romanNumeralFontFace>", measures)
                .getBytes(StandardCharsets.UTF_8))), null);
        labels = score.staves().get(0).stream().flatMap(b -> b.directions().stream()).map(Score.Direction::value).toList();
        if (!labels.equals(List.of(sourceNames))) throw new AssertionError("Literal Roman fonts retain their authored ASCII spelling");
    }

    private static void nativeRomanCompactGeometry() throws Exception {
        String template = """
                <museScore version="4.70"><Score><Staff><Measure><voice>
                  <Harmony><harmonyType>1</harmonyType><harmonyInfo><name>%s</name></harmonyInfo></Harmony>
                  <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        record Special(String value, int glyph) {}
        for (var control : List.of(new Special("viih7", 0xe261), new Special("vii07", 0xe871),
                new Special("VIIb6", 0xe260), new Special("VII#6", 0xe262),
                new Special("bII6", 0xe260), new Special("#iv65", 0xe262),
                new Special("V+6", 0xe872))) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted(control.value)
                    .getBytes(StandardCharsets.UTF_8))), null);
            String svg = Svg.render(Layout.engrave(score, 80), new byte[0]);
            if (!svg.contains("&#" + control.glyph + ";"))
                throw new AssertionError("Native Roman aliases print their musical signs: " + control.value);
        }
        for (String value : List.of("V6/5", "V65", "Vaug6")) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted(value).getBytes(StandardCharsets.UTF_8))), null);
            var document = Xml.parse(new ByteArrayInputStream(Svg.render(Layout.engrave(score, 80), new byte[0])
                    .getBytes(StandardCharsets.UTF_8)));
            var texts = document.getElementsByTagName("text");
            var positions = new java.util.HashMap<String, double[]>();
            for (int j = 0; j < texts.getLength(); j++) {
                Element text = (Element) texts.item(j);
                positions.put(text.getTextContent(), textPosition(text));
            }
            String lower = value.equals("V6/5") ? "/5" : value.equals("V65") ? "5" : "aug";
            if (!positions.keySet().containsAll(List.of("V", "6", lower))
                    || Math.abs(positions.get("V")[1] - positions.get(lower)[1]) > .001
                    || positions.get("6")[1] >= positions.get("V")[1] - .5)
                throw new AssertionError("Native Roman figures distinguish the upper number from the baseline text: " + value);
        }
    }

    private static void nativeChartNamedWidths() {
        record Control(String family, String value, double measuredInk, double allowance) {}
        var controls = List.of(
                new Control("Arial", "V65", 4.19, .85),
                new Control("Courier New", "V65", 4.09, .85),
                new Control("Edwin", "V65", 4.32, .40),
                new Control("Georgia", "V65", 4.20, 1.00),
                new Control("Times New Roman", "V65", 3.98, .90),
                new Control("Arial", "V7/IV", 5.89, 1.15),
                new Control("Edwin", "V7/IV", 6.69, .40),
                new Control("Times New Roman", "ii7", 2.39, .75));
        for (var control : controls) {
            var style = HarmonyFonts.BASE.withSize(HarmonyFonts.BASE.size() * 1.2).withFamilies(List.of(control.family));
            var structure = HarmonyStructure.nativeTypography(control.value, HarmonyStructure.Typography.NATIVE_CHART_TEXT);
            double width = HarmonyLayout.metrics(control.value, List.of(), style, structure).width();
            if (width < control.measuredInk || width > control.measuredInk + control.allowance)
                throw new AssertionError("Native chart font needs measured proportional clearance: " + control.family + " " + control.value);
        }
    }

    private static void nativeLetterNamedWidths() throws Exception {
        record Control(String family, String value, double measuredInk, double allowance) {}
        for (var control : List.of(new Control("Arial", "C7", 2.447, .50),
                new Control("Arial", "Dmaj7/F♯", 8.411, 1.80),
                new Control("Courier New", "C7", 2.094, .75),
                new Control("Courier New", "Dmaj7/F♯", 9.204, 1.70),
                new Control("Georgia", "C7", 2.282, .65),
                new Control("Georgia", "E6/9", 4.418, .70),
                new Control("Times New Roman", "C7", 2.238, .60),
                new Control("Times New Roman", "Dmaj7/F♯", 8.070, 1.90),
                new Control("Edwin", "C7", 2.451, .20))) {
            var style = HarmonyFonts.BASE.withFamilies(List.of(control.family()));
            var structure = HarmonyStructure.nativeTypography(control.value(), HarmonyStructure.Typography.NATIVE_STANDARD);
            double width = HarmonyLayout.metrics(control.value(), List.of(), style, structure).width();
            if (width < control.measuredInk() || width > control.measuredInk() + control.allowance())
                throw new AssertionError("Native letter chord font needs measured proportional spacing: " + control.family() + " " + control.value());
        }
        String xml = """
                <museScore version="4.70"><Score><Style><chordSymbolAFontFace>%s</chordSymbolAFontFace></Style>
                <Staff><Measure><voice><Harmony><harmonyInfo><root>14</root><name>7</name></harmonyInfo></Harmony>
                <Rest><durationType>whole</durationType></Rest></voice></Measure></Staff></Score></museScore>
                """;
        for (String family : List.of("Arial", "Courier New")) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.formatted(family).getBytes(StandardCharsets.UTF_8))), null);
            var svg = Svg.render(Layout.engrave(score, 100), new byte[0]);
            if (!svg.contains(family) || !svg.contains(family.equals("Arial") ? "sans-serif" : "monospace"))
                throw new AssertionError("Native named letter chord keeps metric-compatible portable fallback");
        }
    }

    private static void nativeNumberTypography() throws Exception {
        String template = """
                <museScore version="4.70"><Score><Staff><Measure><voice>
                  <Harmony><harmonyType>2</harmonyType><harmonyInfo>%s</harmonyInfo></Harmony>
                  <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        String[][] controls = {
                {"<root>14</root><name>7</name>", "17"},
                {"<root>14</root><name>m7</name>", "1m7"},
                {"<root>14</root><name>7</name><bass>16</bass>", "17/2"}
        };
        for (String[] control : controls) {
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(template.formatted(control[0])
                    .getBytes(StandardCharsets.UTF_8))), null);
            var direction = score.staves().get(0).get(0).directions().get(0);
            if (!control[1].equals(direction.value()) || direction.harmonyStructure().typography() != HarmonyStructure.Typography.NATIVE_CHART_TEXT
                    || !direction.style().families().equals(List.of("Edwin", "serif"))
                    || Math.abs(HarmonyFonts.scale(direction.style()) - 1.2) > .001)
                throw new AssertionError("Native number charts preserve their full-size text font and spelling");
            var document = Xml.parse(new ByteArrayInputStream(Svg.render(Layout.engrave(score, 80), new byte[0])
                    .getBytes(StandardCharsets.UTF_8)));
            var texts = document.getElementsByTagName("text");
            boolean complete = false;
            for (int j = 0; j < texts.getLength(); j++)
                complete |= texts.item(j).getTextContent().equals(control[1]);
            if (!complete) throw new AssertionError("Native number chart suffixes and slash bass share the root baseline");
        }
        String nested = template.formatted("<root>21</root><name>7</name>")
                .replace("<Harmony>", "<FretDiagram><Harmony>").replace("</Harmony>", "</Harmony></FretDiagram>")
                .replace("</voice>", "</voice><voice><KeySig><concertKey>7</concertKey><mode>major</mode></KeySig>"
                        + "<Rest><durationType>whole</durationType></Rest></voice>");
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(nested.getBytes(StandardCharsets.UTF_8))), null);
        var direction = score.staves().get(0).get(0).directions().get(0);
        if (!direction.value().equals("17") || direction.diagram() == null
                || !direction.harmonyStructure().equals(direction.diagram().legend().structure()))
            throw new AssertionError("A nested number chart resolves the final key before replacing its diagram ranges");
    }

    private static void nativeNumberPolychords() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Staff><Measure><voice>
                  <Harmony><harmonyType>2</harmonyType>
                    <harmonyInfo><root>14</root><name>7</name></harmonyInfo>
                    <harmonyInfo><root>16</root><name>m7</name></harmonyInfo>
                  </Harmony><Rest><durationType>whole</durationType></Rest>
                </voice><voice><KeySig><concertKey>1</concertKey><mode>major</mode></KeySig>
                  <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var d = score.staves().get(0).get(0).directions().get(0);
        if (!d.value().equals("47 | 5m7") || d.harmonyStructure().groups().size() != 2
                || d.harmonyStructure().arrangement() != HarmonyStructure.Arrangement.VERTICAL)
            throw new AssertionError("Every Nashville polychord row is resolved in the authored key: " + d.value());
        String svg = Svg.render(Layout.engrave(score, 100), new byte[0]);
        if (svg.split("HarmonySeparator", -1).length - 1 != 1)
            throw new AssertionError("Native Nashville number polychords share one divider");
        String roman = source.replace("<harmonyType>2</harmonyType>", "<harmonyType>1</harmonyType>")
                .replace("<root>14</root><name>7</name>", "<name>V7</name>").replace("<root>16</root><name>m7</name>", "<name>ii</name>");
        var romanScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(roman.getBytes(StandardCharsets.UTF_8))), null);
        if (!romanScore.staves().get(0).get(0).directions().get(0).value().equals("V7"))
            throw new AssertionError("Native Roman analysis keeps its single authored function");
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
        var texts = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8))).getElementsByTagName("text");
        List<String> printed = new java.util.ArrayList<>();
        for (int i = 0; i < texts.getLength(); i++) printed.add(texts.item(i).getTextContent());
        if (!labels.equals(List.of("♭77/3♭", "♯57/1♯", "5m", "6sus4")) || !printed.containsAll(labels))
            throw new AssertionError("Key-relative chord numbers: " + labels + " printed " + printed);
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
        var texts = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8))).getElementsByTagName("text");
        List<String> printed = new java.util.ArrayList<>();
        for (int i = 0; i < texts.getLength(); i++) printed.add(texts.item(i).getTextContent());
        if (!labels.equals(expected) || !printed.containsAll(expected))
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
            double width = HarmonyLayout.width(label.value(), label.stacks(), label.style(), label.harmonyStructure());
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
            double center = label.x() + HarmonyLayout.metrics(label.value(), label.stacks(), label.style(), label.harmonyStructure()).width() / 2;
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
        var minorMajor = check("iiM65", "<function>ii</function><kind>major-minor</kind><inversion>1</inversion>");
        check("IImM42", "<function>II</function><kind>major-minor</kind><inversion>3</inversion>");
        check("iiM6/5", "<function>ii</function><kind>major-minor</kind><inversion text='6/5'>1</inversion>");
        var majorGlyph = check("IV△65", "<function>IV</function><kind use-symbols='yes'>major-seventh</kind><inversion>1</inversion>");
        check("viiø4/3", "<function>vii</function><kind use-symbols='yes'>half-diminished</kind><inversion text='4/3'>2</inversion>");
        check("V43", "<function>V</function><kind use-symbols='yes'>dominant</kind><inversion>2</inversion>");
        if (minorMajor.stream().noneMatch(e -> e.getTextContent().equals("M"))
                || majorGlyph.stream().noneMatch(e -> e.getTextContent().equals(Character.toString(0xe873))))
            throw new AssertionError("Explicit and inferred Roman seventh qualities share the inversion figures");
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
