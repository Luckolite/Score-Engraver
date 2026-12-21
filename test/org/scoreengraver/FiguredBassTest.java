package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Score.Mark.FIGURED_BASS;
import static org.scoreengraver.Score.Time;

/** Staff binding, changes within sustained bass notes, vertical reading order and accidentals. */
public final class FiguredBassTest {
    private FiguredBassTest() {}

    public static void main(String[] args) throws Exception {
        var score = ScoreFiles.read(Path.of(args.length == 0 ? "examples/continuo.musicxml" : args[0]));
        var bars = score.staves().get(0);
        var figures = bars.stream().flatMap(b -> b.directions().stream())
                .filter(d -> d.mark() == FIGURED_BASS).toList();
        if (!figures.stream().map(Score.Direction::value).toList().equals(
                List.of("6\n4", "5\n♯3", "(7\n5\n♮)", "6/", "♭6\n4+", "9\n7", "10\n8"))
                || !figures.get(1).time().equals(new Time(1, 1)) || figures.get(5).below()
                || !bars.get(0).events().get(2).onset().equals(new Time(2, 1)))
            throw new AssertionError("Figured bass changed cursor or printed a hidden figure");
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var labels = scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == FIGURED_BASS).toList();
        if (labels.size() != 7 || labels.get(5).y() >= labels.get(4).y()
                || labels.get(1).x() <= labels.get(0).x() || labels.get(1).x() >= labels.get(2).x())
            throw new AssertionError("Figure timing or placement");
        var svg = Svg.render(scene, new byte[0]);
        var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var runs = Xml.children(root, "text").stream().filter(e -> {
            int c = e.getTextContent().codePointAt(0);
            return c >= 0xea50 && c < 0xea70;
        }).toList();
        if (runs.size() != 18 || !runs.get(0).getAttribute("x").equals(runs.get(1).getAttribute("x"))
                || Double.parseDouble(runs.get(0).getAttribute("y")) >= Double.parseDouble(runs.get(1).getAttribute("y"))
                || !svg.contains("FigureParenthesis"))
            throw new AssertionError("Figure glyphs " + runs.size());
        var source = """
                <score-partwise version="4.0">
                  <part-list><score-part id="P1"><part-name>Organ</part-name></score-part></part-list>
                  <part id="P1"><measure number="1"><attributes><divisions>2</divisions><staves>2</staves></attributes>
                    <figured-bass print-object="no"><figure><figure-number>5</figure-number></figure>
                      <duration>1</duration></figured-bass>
                    <figured-bass><figure><prefix>double-sharp</prefix></figure></figured-bass>
                    <note><grace/><pitch><step>B</step><octave>4</octave></pitch><type>eighth</type><staff>1</staff></note>
                    <note><pitch><step>G</step><octave>2</octave></pitch><duration>8</duration>
                      <type>whole</type><staff>2</staff></note>
                  </measure></part>
                </score-partwise>
                """;
        var staves = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))).staves();
        var bass = staves.get(1).get(0).directions().get(0);
        if (!staves.get(0).get(0).directions().isEmpty() || !bass.value().equals("𝄪") || !bass.time().equals(new Time(1, 2)))
            throw new AssertionError("Attach to the following regular note, retaining hidden durations");
        extensions();
        nativeFigures();
        componentAppearance();
        absoluteFigureComponents();
        authoredAppearance();
        nativeLocalClearance();
        alteredGlyphs();
        System.out.println("Figured bass checks passed");
    }

    private static void extensions() throws Exception {
        var source = """
                <score-partwise version="4.0">
                  <part-list><score-part id="P1"><part-name>Continuo</part-name></score-part></part-list>
                  <part id="P1">
                    <measure number="1">
                      <attributes><divisions>1</divisions></attributes>
                      <figured-bass><figure><figure-number>6</figure-number><extend type="start"/></figure>
                        <figure><figure-number>4</figure-number><extend/></figure><duration>2</duration></figured-bass>
                      <figured-bass><figure><extend type="continue"/></figure><figure><extend type="stop"/></figure>
                        <duration>2</duration></figured-bass>
                      <note><pitch><step>G</step><octave>3</octave></pitch><duration>4</duration><type>whole</type></note>
                    </measure>
                    <measure number="2">
                      <print new-system="yes"/>
                      <figured-bass><figure><extend type="stop"/></figure></figured-bass>
                      <note><pitch><step>A</step><octave>3</octave></pitch><duration>2</duration><type>half</type></note>
                      <figured-bass><figure><figure-number>5</figure-number></figure></figured-bass>
                      <note><pitch><step>B</step><octave>3</octave></pitch><duration>2</duration><type>half</type></note>
                    </measure>
                  </part>
                </score-partwise>
                """;
        var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var spans = scene.ink().stream().filter(Scene.ExtensionLine.class::isInstance)
                .map(Scene.ExtensionLine.class::cast).filter(l -> l.kind() == Score.Extension.Kind.FIGURE).toList();
        if (spans.size() != 3 || spans.stream().anyMatch(s -> s.x() >= s.endX()))
            throw new AssertionError("Expected held rows and one continuation");
        var lower = spans.stream().filter(s -> s.start() && s.end()).findFirst().orElseThrow();
        var upper = spans.stream().filter(s -> !s.end()).findFirst().orElseThrow();
        var closing = spans.stream().filter(s -> !s.start()).findFirst().orElseThrow();
        if (Math.abs(lower.y() - upper.y() - FiguredBass.LEADING) > .001 || closing.y() <= lower.y())
            throw new AssertionError("Extension row or system changed");
        var next = scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == FIGURED_BASS && l.value().equals("5")).findFirst().orElseThrow();
        if (closing.endX() >= next.x() - FiguredBass.halfWidth("5"))
            throw new AssertionError("Held figure ran through its replacement");
    }

    private static void componentAppearance() throws Exception {
        String source = """
                <score-partwise><part><measure>
                  <attributes><divisions>4</divisions></attributes>
                  <figured-bass parentheses="yes" color="#902020">
                    <figure><prefix color="#008040" relative-x="-10">sharp</prefix>
                      <figure-number font-family="Courier New" font-size="15" font-weight="bold" color="#2040cc" relative-y="20">6</figure-number>
                      <suffix color="#000000" relative-x="5">slash</suffix>
                      <extend type="start"/>
                    </figure>
                    <figure><figure-number font-size="20" color="#8844cc">7</figure-number></figure>
                    <duration>4</duration>
                  </figured-bass>
                  <note><pitch><step>C</step><octave>3</octave></pitch><duration>4</duration><type>quarter</type></note>
                  <figured-bass><figure><extend type="stop"/></figure><duration>4</duration></figured-bass>
                  <note><pitch><step>D</step><octave>3</octave></pitch><duration>4</duration><type>quarter</type></note>
                </measure></part></score-partwise>
                """;
        var score = MusicXml.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))));
        var direction = score.staves().get(0).get(0).directions().stream().filter(d -> d.mark() == FIGURED_BASS).findFirst().orElseThrow();
        var style = direction.figureStyle();
        var ranges = style.components();
        if (!direction.value().equals("(♯6/\n7)") || ranges.size() != 4
                || ranges.get(0).x() != -1 || ranges.get(0).style().argb() != 0xff008040
                || ranges.get(1).lift() != 2 || !ranges.get(1).textFont()
                || !ranges.get(1).style().families().equals(List.of("Courier New")) || !ranges.get(1).style().bold()
                || ranges.get(2).x() != .5 || ranges.get(2).style().argb() != 0xff000000
                || ranges.get(3).row() != 1 || ranges.get(3).style().argb() != 0xff8844cc)
            throw new AssertionError("Preserve independent prefix, number, suffix and next figure appearance");
        if (style.ascent() <= FigureStyle.STANDARD.ascent() + 2
                || style.leading() <= FigureStyle.STANDARD.leading()
                || FiguredBass.halfWidth(direction.value(), style) <= FiguredBass.halfWidth(direction.value()))
            throw new AssertionError("Measured limits reserve larger and displaced figure components");
        var scene = Layout.engrave(score, 80);
        var label = figure(scene);
        var line = Scene.leaves(scene.ink()).filter(Scene.ExtensionLine.class::isInstance)
                .map(Scene.ExtensionLine.class::cast).findFirst().orElseThrow();
        if (Math.abs(line.y() - label.y() + style.lineInset(1)) > .001)
            throw new AssertionError("Continuation follows the actual number rather than the unshifted baseline");
        String svg = Svg.render(scene, new byte[0]);
        for (String color : List.of("#008040", "#2040cc", "#000000", "#8844cc", "#902020"))
            if (!svg.contains(color)) throw new AssertionError("Missing figure component color " + color);
        if (!svg.contains("Courier New") || !svg.contains("&#" + 0xea66 + ";")
                || !svg.contains("&#" + 0xea5d + ";") || !svg.contains("FigureParenthesis"))
            throw new AssertionError("Native music symbols, authored text face and enclosure reach the renderer");
    }

    private static void absoluteFigureComponents() throws Exception {
        String source = """
                <score-partwise><part><measure>
                  <attributes><divisions>4</divisions></attributes>
                  <figured-bass><figure>
                    <prefix default-x="-10" default-y="-55" relative-x="-5">sharp</prefix>
                    <figure-number default-x="20" default-y="-70" relative-y="5">6</figure-number>
                    <suffix default-x="35" default-y="-70">flat</suffix><extend type="start"/>
                  </figure><figure><figure-number>7</figure-number></figure><duration>4</duration></figured-bass>
                  <note><pitch><step>C</step><octave>3</octave></pitch><duration>4</duration><type>quarter</type></note>
                  <figured-bass><figure><extend type="stop"/></figure><duration>4</duration></figured-bass>
                  <note><pitch><step>D</step><octave>3</octave></pitch><duration>4</duration><type>quarter</type></note>
                </measure></part></score-partwise>
                """;
        var score = MusicXml.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))));
        var direction = score.staves().get(0).get(0).directions().stream().filter(d -> d.mark() == FIGURED_BASS).findFirst().orElseThrow();
        if (!direction.figureStyle().absoluteComponents() || direction.figureStyle().components().size() != 3)
            throw new AssertionError("Preserve each default position in the imported figure");
        var scene = Layout.engrave(score, 80);
        var anchor = scene.anchors().get(0);
        var label = figure(scene);
        if (label.figureStyle().absoluteComponents() || !label.figureStyle().components().stream().allMatch(FigureStyle.Component::resolved))
            throw new AssertionError("Resolve default component coordinates only at final score layout");
        var root = Xml.parse(new ByteArrayInputStream(Svg.render(scene, new byte[0]).getBytes(StandardCharsets.UTF_8)));
        var glyphs = root.getElementsByTagName("text");
        var positions = new java.util.HashMap<Integer, double[]>();
        for (int i = 0; i < glyphs.getLength(); i++) {
            var text = (org.w3c.dom.Element) glyphs.item(i);
            String value = text.getTextContent();
            if (value.isEmpty()) continue;
            int code = value.codePointAt(0);
            if (List.of(0xea66, 0xea5b, 0xea64, 0xea5d).contains(code))
                positions.put(code, new double[]{Double.parseDouble(text.getAttribute("x")), Double.parseDouble(text.getAttribute("y"))});
        }
        double[][] expected = {{anchor.x() - 1.5, anchor.top() + 5.5}, {anchor.x() + 2, anchor.top() + 6.5},
                {anchor.x() + 3.5, anchor.top() + 7}};
        int[] codes = {0xea66, 0xea5b, 0xea64};
        for (int i = 0; i < codes.length; i++) {
            double[] actual = positions.get(codes[i]);
            if (actual == null || Math.abs(actual[0] - expected[i][0]) > .001 || Math.abs(actual[1] - expected[i][1]) > .001)
                throw new AssertionError("Default figure coordinates reference beat and staff, including relative offsets");
        }
        var line = Scene.leaves(scene.ink()).filter(Scene.ExtensionLine.class::isInstance)
                .map(Scene.ExtensionLine.class::cast).findFirst().orElseThrow();
        if (Math.abs(line.y() - positions.get(0xea5b)[1] + .52) > .001)
            throw new AssertionError("Continuation follows actual default-positioned figure number");
    }

    private static void nativeFigures() throws Exception {
        var source = """
                <museScore version="4.00"><Score><Staff><Measure><voice>
                  <FiguredBass><ticks>1/4</ticks>
                    <FiguredBassItem><digit>6</digit><continuationLine>2</continuationLine></FiguredBassItem>
                    <FiguredBassItem><prefix>4</prefix><digit>3</digit></FiguredBassItem>
                  </FiguredBass>
                  <Chord><durationType>half</durationType><Note><pitch>48</pitch></Note></Chord>
                  <location><fractions>-1/4</fractions></location>
                  <FiguredBass><ticks>1/4</ticks>
                    <FiguredBassItem><continuationLine>1</continuationLine></FiguredBassItem>
                    <FiguredBassItem><brackets b1="3" b2="4"/><digit>4</digit></FiguredBassItem>
                  </FiguredBass>
                  <location><fractions>1/4</fractions></location>
                  <FiguredBass><placement>above</placement>
                    <FiguredBassItem><brackets b1="1" b2="2"/><digit>7</digit></FiguredBassItem>
                    <FiguredBassItem><brackets b0="1" b1="2"/><prefix>3</prefix></FiguredBassItem>
                  </FiguredBass>
                  <FiguredBass><visible>0</visible><FiguredBassItem><digit>5</digit></FiguredBassItem></FiguredBass>
                  <Chord><durationType>half</durationType><Note><pitch>50</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var labels = score.staves().get(0).get(0).directions().stream().filter(d -> d.mark() == FIGURED_BASS).toList();
        if (!labels.stream().map(Score.Direction::value).toList().equals(List.of("6\n♯3", "\n[4]", "(7)\n(♮)"))
                || !labels.get(1).time().equals(new Time(1, 1)) || labels.get(2).below())
            throw new AssertionError("Native figure rows or cursor");
        var scene = Layout.engrave(score, 100);
        long count = scene.ink().stream().filter(i -> i instanceof Scene.ExtensionLine e
                && e.kind() == Score.Extension.Kind.FIGURE && e.start() && e.end()).count();
        if (count != 1 || Svg.render(scene, new byte[0]).contains("FigureParenthesis"))
            throw new AssertionError("Native row parentheses or continuation");
    }
    private static void nativeLocalClearance() throws Exception {
        String nativeSource = """
                <museScore version="4.70"><Score><Style><figuredBassYOffset>0</figuredBassYOffset>%s</Style><Staff>
                <Measure><voice><FiguredBass><ticks>3840</ticks>%s
                  <FiguredBassItem><digit>6</digit>%s</FiguredBassItem>
                  <FiguredBassItem><digit>4</digit></FiguredBassItem></FiguredBass>
                <Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord></voice></Measure>
                <Measure><voice>%s<Chord><durationType>whole</durationType><Note><pitch>%d</pitch><tpc>%d</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var local = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeSource.formatted("", "", "", "", 67, 15)
                .getBytes(StandardCharsets.UTF_8))), null), 100);
        var remote = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeSource.formatted("", "", "", "", 36, 14)
                .getBytes(StandardCharsets.UTF_8))), null), 100);
        double localY = figure(local).y() - local.anchors().get(0).top();
        double remoteY = figure(remote).y() - remote.anchors().get(0).top();
        if (Math.abs(localY - remoteY) > .001)
            throw new AssertionError("A remote low note outside a native figure must not displace the figure");
        String continuation = "<continuationLine>1</continuationLine>";
        var held = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeSource.formatted("", "", continuation, "", 36, 14)
                .getBytes(StandardCharsets.UTF_8))), null), 100);
        var heldFigure = figure(held);
        var line = Scene.leaves(held.ink()).filter(Scene.ExtensionLine.class::isInstance).map(Scene.ExtensionLine.class::cast)
                .filter(l -> l.kind() == Score.Extension.Kind.FIGURE).findFirst().orElseThrow();
        if (heldFigure.y() - held.anchors().get(0).top() <= localY + 5
                || Math.abs(heldFigure.y() - line.y() - .1) > .001)
            throw new AssertionError("A native figure with a continuation must clear the full interval while keeping the line level");
        String second = "<FiguredBass><FiguredBassItem><digit>6</digit></FiguredBassItem></FiguredBass>";
        var two = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeSource.formatted("", "", "", second, 36, 14)
                .getBytes(StandardCharsets.UTF_8))), null), 100);
        var labels = Scene.leaves(two.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == FIGURED_BASS).toList();
        if (labels.size() != 2 || Math.abs(labels.get(0).y() - two.anchors().get(0).top() - localY) > .001
                || labels.get(1).y() - labels.get(0).y() <= 5)
            throw new AssertionError("Native figures on the same system may have separate local clearances");
        for (double gap : new double[]{0, .5, 2, 5}) {
            String style = "<figuredBassMinDistance>" + gap + "</figuredBassMinDistance>";
            var desired = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeSource.formatted(style, "", "", "", 67, 15)
                    .getBytes(StandardCharsets.UTF_8))), null), 100);
            if (Math.abs(figure(desired).y() - desired.anchors().get(0).top() - localY - gap + .5) > .001)
                throw new AssertionError("Authored native figure minimum clearance uses staff spaces");
        }
        var override = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeSource.formatted("", "<minDistance>2</minDistance>", "", "", 67, 15)
                .getBytes(StandardCharsets.UTF_8))), null), 100);
        if (Math.abs(figure(override).y() - override.anchors().get(0).top() - localY - 1.5) > .001)
            throw new AssertionError("Per-element minimum clearance overrides the native score style");

        String across = """
                <museScore version="4.70"><Score><Style><figuredBassYOffset>0</figuredBassYOffset></Style><Staff>
                <Measure><voice><Chord><durationType>whole</durationType><Note><pitch>36</pitch><tpc>14</tpc></Note></Chord></voice></Measure>
                <Measure><voice><FiguredBass><ticks>3840</ticks><FiguredBassItem><digit>6</digit><continuationLine>1</continuationLine></FiguredBassItem></FiguredBass>
                <Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord></voice>
                <LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>
                <Measure><voice><Chord><durationType>whole</durationType><Note><pitch>%d</pitch><tpc>%d</tpc></Note></Chord></voice></Measure>
                </Staff></Score></museScore>
                """;
        for (boolean low : List.of(false, true)) {
            var crossing = MuseScore.read(Xml.parse(new ByteArrayInputStream(across.formatted(low ? 36 : 67, low ? 14 : 15)
                    .getBytes(StandardCharsets.UTF_8))), null);
            var end = crossing.staves().get(0).get(2).directions().stream().filter(d -> d.extension() != null).findFirst().orElseThrow();
            if (!end.time().equals(new Time(4, 1)) || !end.extension().action().closes())
                throw new AssertionError("Native figured-bass end points follow their duration across bar boundaries");
            var crossingScene = Layout.engrave(crossing, 100);
            var crossingLines = Scene.leaves(crossingScene.ink()).filter(Scene.ExtensionLine.class::isInstance)
                    .map(Scene.ExtensionLine.class::cast).filter(l -> l.kind() == Score.Extension.Kind.FIGURE).toList();
            double firstTop = crossingScene.anchors().stream().filter(a -> a.bar() == 1).findFirst().orElseThrow().top();
            double secondTop = crossingScene.anchors().stream().filter(a -> a.bar() == 2).findFirst().orElseThrow().top();
            if (crossingLines.size() != 2 || Math.abs(crossingLines.get(0).y() - firstTop - localY + .1) > .001)
                throw new AssertionError("Unrelated low notes must not move the first figure before a system break");
            double continued = crossingLines.get(1).y() - secondTop;
            if (low ? continued <= 12 : Math.abs(continued - localY + .1) > .001)
                throw new AssertionError("Continuation carries its staff-relative anchor while clearing notes on the new system");
        }
        String pickup = nativeSource.formatted("", "", continuation, "", 67, 15)
                .replace("<Measure><voice><FiguredBass><ticks>3840</ticks>", "<Measure len='1/2'><voice><FiguredBass><ticks>5/4</ticks>")
                .replaceFirst("<durationType>whole</durationType>", "<durationType>half</durationType>");
        var pickupScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(pickup.getBytes(StandardCharsets.UTF_8))), null);
        var pickupEnd = pickupScore.staves().get(0).get(1).directions().stream()
                .filter(d -> d.extension() != null && d.extension().action().closes()).findFirst().orElseThrow();
        if (!pickupEnd.time().equals(new Time(3, 1)))
            throw new AssertionError("Native figure continuation uses the authored irregular measure duration");
    }

    private static void authoredAppearance() throws Exception {
        String nativeSource = """
                <museScore version="4.70"><Score><Style>%s</Style><Staff><Measure><voice>
                <TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>
                <FiguredBass><ticks>1/4</ticks>%s
                  <FiguredBassItem><digit>6</digit><continuationLine>1</continuationLine></FiguredBassItem>
                  <FiguredBassItem><digit>6</digit></FiguredBassItem>
                </FiguredBass><Chord><durationType>half</durationType><Note><pitch>67</pitch></Note></Chord>
                <Chord><durationType>half</durationType><Note><pitch>69</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var normal = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeSource.formatted("", "")
                .getBytes(StandardCharsets.UTF_8))), null), 100);
        var first = figure(normal);
        double top = normal.anchors().get(0).top();
        if (Math.abs(first.y() - top - 7.51) > .001 || Math.abs(first.figureStyle().leading() - 1.61) > .001)
            throw new AssertionError("Native figured bass defaults anchor the first row in staff spaces " + (first.y()-top) + " " + first.figureStyle());
        String style = "<figuredBassFontSize>16</figuredBassFontSize><figuredBassLineHeight>1.25</figuredBassLineHeight>"
                + "<figuredBassAlignment>1</figuredBassAlignment><figuredBassYOffset>8</figuredBassYOffset>";
        String offset = "<offset x='1' y='2'/><color r='230' g='25' b='40' a='255'/>";
        var styled = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeSource.formatted(style, offset)
                .getBytes(StandardCharsets.UTF_8))), null), 100);
        var label = figure(styled);
        var appearance = label.figureStyle();
        if (Math.abs(label.x() - styled.anchors().get(0).x() - 1) > .001
                || Math.abs(label.y() - styled.anchors().get(0).top() - 8.995) > .001
                || Math.abs(appearance.scale() - 2) > .001 || Math.abs(appearance.leading() - 4.025) > .001
                || label.style().argb() != 0xffe61928)
            throw new AssertionError("Native authored size, alignment, line height, color and offset");
        var line = styled.ink().stream().filter(Scene.ExtensionLine.class::isInstance).map(Scene.ExtensionLine.class::cast)
                .filter(l -> l.kind() == Score.Extension.Kind.FIGURE).findFirst().orElseThrow();
        if (Math.abs(line.y() - label.y() + .2) > .001 || line.line().argb() != label.style().argb())
            throw new AssertionError("Held line inherits its starting figure's color and baseline");
        String xml = """
                <score-partwise><part><measure><attributes><divisions>1</divisions></attributes>
                <figured-bass font-size="12" color="#123456" relative-x="20" default-y="-80" relative-y="-10">
                  <figure><figure-number>6</figure-number><extend type="start" color="#654321"/></figure>
                  <figure><figure-number>4</figure-number></figure><duration>2</duration></figured-bass>
                <note><pitch><step>G</step><octave>4</octave></pitch><type>half</type><duration>2</duration></note>
                <figured-bass><figure><extend type="stop"/></figure><duration>1</duration></figured-bass>
                <note><pitch><step>G</step><octave>4</octave></pitch><type>half</type><duration>2</duration></note>
                </measure></part></score-partwise>
                """;
        var xmlScene = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), 100);
        var xmlLabel = figure(xmlScene);
        if (Math.abs(xmlLabel.y() - xmlScene.anchors().get(0).top() - 9) > .001
                || Math.abs(xmlLabel.x() - xmlScene.anchors().get(0).x() - 2) > .001
                || Math.abs(xmlLabel.figureStyle().scale() - 4.0 / 3) > .001)
            throw new AssertionError("MusicXML figured bass print-style position and font size");
        String svg = Svg.render(xmlScene, new byte[0]);
        var document = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var textRuns = document.getElementsByTagName("text");
        boolean glyph = false;
        for (int i = 0; i < textRuns.getLength(); i++)
            glyph |= textRuns.item(i).getTextContent().equals(Character.toString(0xea5b));
        if (!svg.contains("#123456") || !svg.contains("#654321") || !glyph)
            throw new AssertionError("Styled figures and continuation lines retain music glyphs and independent colors");
    }

    private static void alteredGlyphs() throws Exception {
        String nativeSource = """
                <museScore version="4.70"><Score><Style><figuredBassStyle>%d</figuredBassStyle></Style>
                <Staff><Measure><voice><FiguredBass>
                  <FiguredBassItem><digit>5</digit><suffix>6</suffix></FiguredBassItem>
                  <FiguredBassItem><digit>6</digit><suffix>7</suffix></FiguredBassItem>
                  <FiguredBassItem><digit>4</digit><suffix>7</suffix></FiguredBassItem>
                  <FiguredBassItem><digit>5</digit><suffix>8</suffix></FiguredBassItem>
                </FiguredBass><Chord><durationType>whole</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (int variant : List.of(0, 1)) {
            var scene = Layout.engrave(MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeSource.formatted(variant)
                    .getBytes(StandardCharsets.UTF_8))), null), 100);
            var label = figure(scene);
            if (!label.value().equals("5+\n6\\\n4\\\n5/") || label.figureStyle().alternateGlyphs() != (variant == 1))
                throw new AssertionError("Native figured bass suffix semantics and style survive import");
            var glyphs = figureGlyphs(Svg.render(scene, new byte[0]));
            var expected = variant == 0 ? List.of(0xea57, 0xea5b, 0xea56, 0xea5a)
                    : List.of(0xea59, 0xea6f, 0xea56, 0xea5a);
            if (!glyphs.equals(expected)) throw new AssertionError("Native figured bass variant glyphs " + glyphs);
        }
        String xml = """
                <score-partwise><part><measure><figured-bass>
                  <figure><figure-number>5</figure-number><suffix>backslash</suffix></figure>
                  <figure><figure-number>7</figure-number><suffix>slash</suffix></figure>
                  <figure><figure-number>5</figure-number><suffix>plus</suffix></figure>
                  <figure><figure-number>10</figure-number><suffix>slash</suffix></figure>
                </figured-bass><note><pitch><step>G</step><octave>4</octave></pitch><type>whole</type><duration>4</duration></note>
                </measure></part></score-partwise>
                """;
        var scene = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), 100);
        var glyphs = figureGlyphs(Svg.render(scene, new byte[0]));
        if (!glyphs.equals(List.of(0xea59, 0xecc0, 0xea57, 0xea6c, 0xea51, 0xea50)))
            throw new AssertionError("Explicit slash direction, separate plus and multi-digit interval " + glyphs);
    }

    private static List<Integer> figureGlyphs(String svg) throws Exception {
        var document = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var glyphs = new java.util.ArrayList<Integer>();
        var runs = document.getElementsByTagName("text");
        for (int i = 0; i < runs.getLength(); i++) {
            String value = runs.item(i).getTextContent();
            if (value.isEmpty()) continue;
            int code = value.codePointAt(0);
            if (code >= 0xea50 && code <= 0xea6f || code == 0xecc0) glyphs.add(code);
        }
        return glyphs;
    }

    private static Scene.Label figure(Scene scene) {
        return scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == FIGURED_BASS).findFirst().orElseThrow();
    }

}
