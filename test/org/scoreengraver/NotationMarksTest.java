package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

final class NotationMarksTest {
    static void run() throws Exception {
        hiddenNotations();
        letRing();
        gestures();
        rollWaves();
        musicWaves();
        nativeRolls();
        authoredRolls();
        authoredFermatas();
        nativeFermataAppearance();
        gradualTempoSpans();
        nativeTrillLines();
        nativeSegmentPositions();
        nativeArticulationAppearance();
        clusterArticulations();
        rollsAndSlides();
        chordMarks();
        shortMarks();
        stackedMarks();
        technique();
        chordSymbols();
    }

    private static void hiddenNotations() throws Exception {
        String note = """
                <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>
                <type>eighth</type><time-modification><actual-notes>3</actual-notes>
                <normal-notes>2</normal-notes></time-modification>%s
                <notations><articulations><tenuto/></articulations></notations></note>
                """;
        String group = """
                <notations print-object="no"><slur type="%1$s"/><tuplet type="%1$s"/>
                <articulations><accent/><breath-mark/></articulations>
                <technical><fingering>2</fingering></technical><arpeggiate/></notations>
                """;
        String bar = "<measure><attributes><divisions>3</divisions></attributes>%s</measure>";
        var control = parse(bar.formatted(note.formatted("").repeat(3))).staves().get(0).get(0);
        String notes = note.formatted(group.formatted("start")) + note.formatted("")
                + note.formatted(group.formatted("stop"));
        var hidden = parse(bar.formatted(notes)).staves().get(0).get(0);
        check(!control.events().get(0).marks().isEmpty() && hidden.equals(control),
                "hidden notation must leave timing and visible sibling marks intact");
        var visible = parse(bar.formatted(notes.replace("print-object=\"no\"", ""))).staves().get(0).get(0);
        check(!visible.tuplets().isEmpty() && !visible.directions().isEmpty()
                && !visible.events().equals(control.events()), "visible notation control");
    }

    private static void letRing() throws Exception {
        String note = "<note>%s<pitch><step>%s</step><octave>4</octave></pitch><duration>3</duration>"
                + "<type>quarter</type><dot/><notations><tied type='%s' %s/></notations></note>";
        var chord = parse("<measure><attributes><divisions>2</divisions></attributes>"
                + note.formatted("", "D", "let-ring", "")
                + note.formatted("<chord/>", "F", "let-ring", "")
                + note.formatted("<chord/>", "A", "let-ring", "")
                + note.formatted("", "B", "start", "")
                + note.formatted("", "C", "let-ring", "print-object='no'") + "</measure>");
        var scene = Layout.engrave(chord, 90);
        var arcs = scene.ink().stream().filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast).toList();
        check(arcs.size() == 3 && arcs.stream().allMatch(c -> c.kind() == CurveKind.LET_RING
                && c.endX() < scene.anchors().get(3).x() && Math.abs(c.endX() - arcs.get(0).endX()) < .001),
                "only explicit visible let-ring marks share an ending");
        check(arcs.get(0).leftLift() > 0 && arcs.get(2).leftLift() < 0, "outer ties fan away from the chord");
        String last = "<measure>" + note.formatted("", "D", "start", "placement='below'");
        var release = Layout.engrave(parse(last + "</measure>"), 90);
        check(release.ink().stream().anyMatch(op -> op instanceof Scene.Curve c
                && c.kind() == CurveKind.LET_RING && c.leftLift() > 0), "open tie on final written attack");
        var repeat = Layout.engrave(parse(last + "<barline><repeat direction='backward'/></barline></measure>"), 90);
        check(repeat.ink().stream().noneMatch(Scene.Curve.class::isInstance), "retain open repeat ties");
        var nativeMark = nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Note><pitch>62</pitch><LaissezVib><up>up</up></LaissezVib></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """);
        check(Layout.engrave(nativeMark, 90).ink().stream().anyMatch(op -> op instanceof Scene.Curve c
                && c.kind() == CurveKind.LET_RING && c.leftLift() < 0), "native let-ring respects written direction");
    }

    private static void authoredFermatas() throws Exception {
        String note = "<measure><note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type><notations><fermata font-size='x-large' %s>normal</fermata></notations></note></measure>";
        var base = Layout.engrave(parse(note.formatted("")), 90);
        var moved = Layout.engrave(parse(note.formatted("relative-x='8' relative-y='12' color='#804080C0'")), 90);
        var a = Scene.leaves(base.ink()).filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe4c0)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        var b = Scene.leaves(moved.ink()).filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe4c0)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(b.scale() == 1.5 && b.argb() == 0x804080c0 && Math.abs(b.x() - a.x() - .8) < 1e-9
                && Math.abs(b.y() - a.y() + 1.2) < 1e-9, "Styled fermata position and scale");
        var absolute = Layout.engrave(parse(note.formatted("default-y='100'")), 90);
        var hold = Scene.leaves(absolute.ink()).filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe4c0)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(Math.abs(hold.y() - absolute.anchors().get(0).top() + 10) < 1e-9,
                "Fermata authored staff baseline");
        var nativeScore = nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Articulation><subtype>fermataShortAbove</subtype><offset x=".8" y="-1.2"/><color r="16" g="64" b="128"/></Articulation>
                <Note><pitch>69</pitch></Note></Chord></voice></Measure></Staff></Score></museScore>
                """);
        var nativeScene = Layout.engrave(nativeScore, 90);
        var nativeHold = Scene.leaves(nativeScene.ink()).filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe4c4)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(nativeHold.argb() == 0xff104080, "Native fermata color");
    }

    private static void authoredRolls() throws Exception {
        String note = "<note>%s<pitch><step>%s</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type><notations><arpeggiate %s/></notations></note>";
        String bar = "<measure>" + note.formatted("", "C", "%s") + note.formatted("<chord/>", "G", "%s") + "</measure>";
        var baseline = Layout.engrave(parse(bar.formatted("", "")), 90);
        var moved = Layout.engrave(parse(bar.formatted("relative-x='-8' relative-y='-10' color='#804080C0'",
                "relative-y='20'")), 90);
        var a = Scene.leaves(baseline.ink()).filter(Scene.Arpeggio.class::isInstance)
                .map(Scene.Arpeggio.class::cast).findFirst().orElseThrow();
        var b = Scene.leaves(moved.ink()).filter(Scene.Arpeggio.class::isInstance)
                .map(Scene.Arpeggio.class::cast).findFirst().orElseThrow();
        double baselineX = a.x() - baseline.anchors().get(0).headX();
        double movedX = b.x() - moved.anchors().get(0).headX();
        check(Math.abs(movedX - baselineX + .8) < 1e-9 && b.argb() == 0x804080c0, "Authored roll shift and color");
        check(Math.abs((b.top() - moved.anchors().get(1).y()) - (a.top() - baseline.anchors().get(1).y()) + 2) < 1e-9
                && Math.abs((b.bottom() - moved.anchors().get(0).y()) - (a.bottom() - baseline.anchors().get(0).y()) - 1) < 1e-9,
                "Authored roll end offsets");
        var absolute = Layout.engrave(parse(bar.formatted("default-y='-60'", "default-y='15'")), 90);
        var c = Scene.leaves(absolute.ink()).filter(Scene.Arpeggio.class::isInstance)
                .map(Scene.Arpeggio.class::cast).findFirst().orElseThrow();
        double top = absolute.anchors().get(0).top();
        check(Math.abs(c.top() - top + 1.5) < 1e-9 && Math.abs(c.bottom() - top - 6) < 1e-9,
                "Authored roll absolute endpoints");
        var nativeScore = nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Arpeggio><subtype>1</subtype><color r="16" g="80" b="32"/></Arpeggio>
                <Note><pitch>60</pitch></Note><Note><pitch>67</pitch></Note></Chord></voice></Measure></Staff></Score></museScore>
                """);
        var nativeScene = Layout.engrave(nativeScore, 90);
        var d = Scene.leaves(nativeScene.ink()).filter(Scene.Arpeggio.class::isInstance)
                .map(Scene.Arpeggio.class::cast).findFirst().orElseThrow();
        check(d.argb() == 0xff105020 && Svg.render(nativeScene, new byte[0]).contains("color='#105020'"),
                "Native arpeggio glyph color");
    }

    private static void nativeRolls() throws Exception {
        for (int subtype = 0; subtype <= 5; subtype++) {
            Score score = nativeScore("""
                    <museScore version="4.00"><Score><Staff><Measure><voice>
                      <Chord><durationType>whole</durationType>
                        <Arpeggio><subtype>%d</subtype><userLen1>1.25</userLen1><userLen2>2</userLen2></Arpeggio>
                        <Note><pitch>60</pitch></Note><Note><pitch>67</pitch></Note>
                      </Chord>
                    </voice></Measure></Staff></Score></museScore>
                    """.formatted(subtype));
            var scene = Layout.engrave(score, 80);
            var rolls = scene.ink().stream().filter(Scene.Arpeggio.class::isInstance)
                    .map(Scene.Arpeggio.class::cast).toList();
            check(rolls.size() == 1, "one marked chord");
            var roll = rolls.get(0);
            double edge = roll.x() + switch (roll.style()) {
                case NORMAL -> .33;
                case UP, DOWN -> .653;
                case STRAIGHT_UP, STRAIGHT_DOWN -> .456;
                case BRACKET -> .8;
            };
            check(scene.anchors().get(0).headX() - edge >= 1.14, "roll clears the chord");
            double pad = subtype >= 4 ? .78 : .62;
            check(Math.abs(roll.top() - (scene.anchors().get(1).y() - pad - 1.25)) < .001
                    && Math.abs(roll.bottom() - (scene.anchors().get(0).y() + pad + 2)) < .001,
                    "two independent native roll extensions");
            if (subtype >= 4)
                check(Svg.render(scene, new byte[0]).contains("&#" + (subtype == 4 ? 0xeb78 : 0xeb7c) + ";"),
                        "straight arpeggio arrowhead");
        }
    }

    private static void musicWaves() throws Exception {
        var style = new SlideStyle(SlideLine.WAVY, "");
        var scene = new Scene(20, 20, List.of(
                new Scene.Slide(2, 8, 6, 5, style),
                new Scene.Slide(8, 5, 12, 8, style),
                new Scene.ExtensionLine(Extension.Kind.TRILL, 2, 7, 10, false, true, true, List.of()),
                new Scene.ExtensionLine(Extension.Kind.WAVE, 8, 8.2, 10, false, true, true, List.of())), List.of());
        String svg = Svg.render(scene, new byte[0]);
        var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var runs = root.getElementsByTagName("text");
        check(runs.getLength() == 4, "one music-font run per wave");
        for (int i = 0; i < 4; i++) {
            int code = i < 2 ? 0xeaaf : 0xeaa4;
            check(runs.item(i).getTextContent().equals(Character.toString(code).repeat(i == 3 ? 1 : 5)),
                    "glissando and trill glyph runs");
        }
    }

    private static void rollWaves() throws Exception {
        for (var style : List.of(RollStyle.UP, RollStyle.DOWN, RollStyle.NORMAL)) {
            var scene = new Scene(20, 20, List.of(new Scene.Arpeggio(8, 4, 12, style)), List.of());
            String svg = Svg.render(scene, new byte[0]);
            var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
            var glyphs = root.getElementsByTagName("text");
            check(glyphs.getLength() == (style == RollStyle.NORMAL ? 1 : 2), "full music-font waves");
            boolean down = style == RollStyle.DOWN;
            var body = glyphs.item(down ? 1 : 0);
            check(body.getTextContent().length() >= 2 && body.getTextContent().chars()
                    .allMatch(c -> c == (down ? 0xeaaa : 0xeaa9)), "arpeggio direction");
            if (style != RollStyle.NORMAL) {
                var tip = glyphs.item(down ? 0 : 1);
                check(tip.getTextContent().equals(Character.toString(down ? 0xeaae : 0xeaad)),
                        "arrow at the indicated end of the roll");
            }
        }
    }

    private static void gestures() throws Exception {
        String low = "<note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>";
        String high = low.replace("step>E", "step>G").replace("octave>4", "octave>5");
        String chord = high.replace("<note>", "<note><chord/>");
        String end = "</notations></note>";
        String roll = low + "<notations><arpeggiate/>" + end
                + chord + "<notations><arpeggiate direction='up'/>" + end;
        String block = low + "<notations><non-arpeggiate type='bottom'/>" + end
                + chord + "<notations><non-arpeggiate type='top'/>" + end;
        String start = low + "<notations><glissando type='start'>gliss.</glissando>" + end;
        String stop = high + "<notations><glissando type='stop'/>" + end;
        Score score = parse("<measure>" + roll + roll.replace("'up'", "'down'") + block
                + "</measure><measure>" + start + stop + "</measure>");
        var scene = Layout.pages(score, 100, 80).get(0).scene();
        var shapes = scene.ink().stream().filter(Scene.Arpeggio.class::isInstance)
                .map(i -> ((Scene.Arpeggio) i).style()).toList();
        check(shapes.equals(java.util.List.of(RollStyle.UP, RollStyle.DOWN, RollStyle.BRACKET)), "roll directions");
        String svg = Svg.render(scene, new byte[0]);
        check(svg.contains("class='Glissando'") && svg.contains("rotate(") && svg.contains("gliss.")
                && svg.split("class='RollArrow'").length == 3, "glissando and arrow paths");
        var split = parse("<measure>" + start + "</measure><measure><print new-page='yes'/>" + stop + "</measure>");
        var pages = Layout.pages(split, 100, 80);
        check(pages.size() == 2, "explicit glissando page break");
        for (var page : pages) {
            var fragment = page.scene().ink().stream().filter(Scene.Slide.class::isInstance)
                    .map(Scene.Slide.class::cast).findFirst().orElseThrow();
            check(fragment.endY() < fragment.y() && fragment.endX() - fragment.x() > 1,
                    "broken glissando retains its slope and clears the new system header");
            check(fragment.style().wavy() && fragment.style().label().isEmpty() == (page.first() > 0),
                    "glissando label only at start");
        }
        for (String pattern : java.util.List.of("dotted", "dashed")) {
            String opening = start.replace("glissando", "slide").replace("type='start'",
                    "type='start' line-type='" + pattern + "'");
            var patterned = parse("<measure>" + opening + stop.replace("glissando", "slide") + "</measure>");
            var drawing = Svg.render(Layout.engrave(patterned, 100), new byte[0]);
            check(drawing.contains(pattern.equals("dotted") ? "DottedSlide" : "DashedSlide"), "slide pattern");
        }
        var straight = parse("<measure>" + start.replace("type='start'", "type='start' line-type='solid'")
                + stop + "</measure>");
        check(Layout.engrave(straight, 100).ink().stream().anyMatch(i -> i instanceof Scene.Slide s
                && !s.style().wavy()), "explicit solid glissando");
    }

    private static void rollsAndSlides() throws Exception {
        String pitched = "<pitch><step>F</step><octave>4</octave></pitch>";
        String roll = "<notations><arpeggiate number='1'/></notations>";
        String chord = "<note>" + pitched + "<duration>1</duration><type>quarter</type><staff>1</staff>" + roll + "</note>";
        String twoHands = "<measure><attributes><staves>2</staves></attributes>" + chord
                + "<backup><duration>1</duration></backup>" + chord.replace("staff>1", "staff>2") + "</measure>";
        var score = parse(twoHands + "</part><part><measure>" + chord + "</measure>");
        var scene = Layout.pages(score, 100, 100).get(0).scene();
        var waves = scene.ink().stream().filter(Scene.Arpeggio.class::isInstance)
                .map(Scene.Arpeggio.class::cast).toList();
        check(waves.size() == 2, "same roll number in separate parts");
        check(waves.get(0).top() < scene.anchors().get(0).y()
                && waves.get(0).bottom() > scene.anchors().get(1).y()
                && waves.get(0).bottom() < scene.anchors().get(2).top(), "two-staff arpeggio");
        String technique = "<notations><technical><fingering>2</fingering></technical><slide type='";
        var slide = parse("<measure><note><grace/>" + pitched + "<type>eighth</type>" + technique
                + "start'/></notations></note><note>" + pitched.replace("step>F", "step>A")
                + "<duration>1</duration><type>quarter</type>" + technique + "stop'/></notations></note></measure>");
        var page = Layout.pages(slide, 100, 80).get(0).scene();
        var line = page.ink().stream().filter(Scene.Slide.class::isInstance)
                .map(Scene.Slide.class::cast).findFirst().orElseThrow();
        check(line.x() > page.anchors().get(0).headX() && line.endX() < page.anchors().get(1).headX()
                && line.y() > line.endY() && line.endX() - line.x() > 1, "grace slide clearance");
        var flag = page.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .filter(Scene.Glyph::flag).findFirst().orElseThrow();
        check(line.x() > flag.x() + Chord.FLAG_WIDTH * flag.scale(), "grace slide clears the flag");
        check(page.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .map(Scene.Label::x).distinct().count() == 2, "fingerings track grace and principal note");
        String attack = """
                <note>%s<pitch><step>%s</step>%s<octave>4</octave></pitch><duration>1</duration>
                <type>16th</type><stem>up</stem>%s</note>
                """;
        String link = "<beam number='1'>end</beam><notations><slide type='%s'/></notations>";
        String sharp = "<alter>1</alter>";
        var compact = Layout.engrave(parse("<measure><attributes><divisions>4</divisions></attributes>"
                + attack.formatted("", "E", "", link.formatted("start"))
                + attack.formatted("<chord/>", "F", "", "")
                + attack.formatted("", "A", sharp, link.formatted("stop"))
                + attack.formatted("<chord/>", "B", sharp, "") + "</measure>"), 80);
        var stroke = compact.ink().stream().filter(Scene.Slide.class::isInstance)
                .map(Scene.Slide.class::cast).findFirst().orElseThrow();
        var signs = compact.ink().stream().filter(Scene.Glyph.class::isInstance)
                .map(Scene.Glyph.class::cast).filter(Scene.Glyph::noteAccidental).toList();
        check(signs.size() == 2 && signs.stream().allMatch(g -> g.x() > stroke.endX())
                && stroke.x() > compact.anchors().get(1).headX() + .64 && stroke.length() > 1,
                "short slide clears displaced seconds and both accidental columns");
        check(Svg.render(page, new byte[0]).contains("class='Slide'")
                && Svg.render(scene, new byte[0]).contains("class='Arpeggio'"), "spanning symbols in SVG");
    }

    private static void chordMarks() throws Exception {
        String[] xml = {"turn", "inverted-turn", "turn slash='yes'", "vertical-turn",
                "inverted-vertical-turn", "inverted-mordent", "mordent", "inverted-mordent long='yes'"};
        String[] nativeNames = {"Turn", "TurnInverted", "TurnSlash", "TurnUp", "TurnUpS",
                "ShortTrill", "Mordent", "Tremblement"};
        var measure = new StringBuilder("<measure>");
        var nativeBar = new StringBuilder("<museScore><Score><Staff><Measure><voice>");
        for (int i = 0; i < xml.length; i++) {
            measure.append("<note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration>"
                    + "<type>quarter</type><notations><ornaments><" + xml[i] + "/></ornaments></notations></note>");
            nativeBar.append("<Chord><durationType>quarter</durationType><Ornament><subtype>ornament"
                    + nativeNames[i] + "</subtype></Ornament><Note><pitch>62</pitch><tpc>16</tpc></Note></Chord>");
        }
        nativeBar.append("</voice></Measure></Staff></Score></museScore>");
        var nativeScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(
                nativeBar.toString().getBytes(StandardCharsets.UTF_8))), null);
        for (var score : List.of(nativeScore, parse(measure + "</measure>"))) {
            var scene = Layout.engrave(score, 140);
            var symbols = scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                    .filter(g -> g.code() >= 0xe567 && g.code() <= 0xe56e).toList();
            check(symbols.size() == xml.length, "all turn and mordent variants");
            for (int i = 0; i < xml.length; i++) {
                var g = symbols.get(i);
                check(g.code() == 0xe567 + i && g.y() < scene.anchors().get(i).top(), "ornament type and side");
            }
        }
        for (String side : List.of("above", "below")) {
            String attack = """
                    <note><pitch><step>E</step><octave>5</octave></pitch><duration>1</duration><type>32nd</type>
                    <notations><ornaments><inverted-mordent long="yes" placement="%s"/></ornaments></notations></note>
                    """.formatted(side);
            var dense = Layout.engrave(parse("<measure><attributes><divisions>8</divisions></attributes>"
                    + attack.repeat(32) + "</measure>"), 104);
            var ornaments = dense.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                    .filter(g -> g.code() == 0xe56e).toList();
            check(ornaments.size() == 32, "all dense mordents retained");
            for (int i = 1; i < ornaments.size(); i++) {
                var g = ornaments.get(i);
                var previous = ornaments.get(i - 1);
                check(g.x() - previous.x() < 3.94 && Math.abs(g.y() - previous.y()) >= 1.2,
                        "adjacent long mordents clear each other");
                if (i >= 2) check(Math.abs(g.y() - ornaments.get(i - 2).y()) < .01, "reuse ornament row");
            }
        }
        var voices = Layout.engrave(parse("""
                <measure><note><pitch><step>E</step><octave>5</octave></pitch><duration>1</duration>
                  <voice>1</voice><type>quarter</type><stem>up</stem><notations><articulations>
                  <tenuto/><staccatissimo placement="below"/><accent print-object="no"/>
                  </articulations></notations></note><backup><duration>1</duration></backup>
                  <note><rest/><duration>1</duration><voice>2</voice><type>quarter</type></note></measure>
                """), 80);
        var marks = voices.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .filter(g -> g.code() >= 0xe4a0 && g.code() < 0xe4c0).toList();
        check(marks.size() == 2 && marks.get(0).code() == 0xe4a4 && marks.get(1).code() == 0xe4a7,
                "voice side, explicit override and hidden mark");
        var stem = voices.ink().stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .filter(l -> l.thickness() == .12 && l.x() == l.endX()).findFirst().orElseThrow();
        check(marks.get(0).y() < Math.min(stem.y(), stem.endY()) - .4
                && marks.get(1).y() > voices.anchors().get(1).y() + 1.5, "clear upper stem and lower rest");
    }

    private static Scene nativePositionedSpan(String type, String fields, String style) throws Exception {
        String header = "<museScore version='4.70'><Score><Style>%s</Style><Staff id='1'><Measure><voice>";
        String opening = "<Spanner type='%s'><%s>%s</%s><next><location><measures>1</measures><fractions>1/2</fractions></location></next></Spanner>";
        String closing = "<Spanner type='%s'><prev><location><measures>-1</measures><fractions>-1/2</fractions></location></prev></Spanner>";
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String split = "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>";
        String xml = header.formatted(style) + opening.formatted(type, type, fields, type) + note.repeat(4)
                + split + note.repeat(2) + closing.formatted(type) + note.repeat(2) + "</voice></Measure></Staff></Score></museScore>";
        return Layout.engrave(nativeScore(xml), 100);
    }

    private static List<Scene.ExtensionFragment> nativeFragments(Scene scene) {
        return Scene.leaves(scene.ink(), false).filter(Scene.ExtensionFragment.class::isInstance)
                .map(Scene.ExtensionFragment.class::cast).toList();
    }

    private static void nativeSegmentPositions() throws Exception {
        String first = "<Segment><offset x='.4' y='-3.4'/><off2 x='1.2' y='.5'/></Segment>";
        String second = "<Segment><offset x='.8' y='-4.1'/><off2 x='.6' y='-.25'/></Segment>";
        String[] kinds = {"LetRing", "GradualTempoChange", "Trill", "Vibrato"};
        for (String kind : kinds) {
            String fields = kind.equals("LetRing") ? "<placement>above</placement>" : "";
            Scene baseline = nativePositionedSpan(kind, fields, "");
            Scene authored = nativePositionedSpan(kind, fields + first + second, "");
            Scene one = nativePositionedSpan(kind, fields + first, "");
            var base = nativeFragments(baseline);
            var moved = nativeFragments(authored);
            var partial = nativeFragments(one);
            check(base.size() == 2 && moved.size() == 2 && partial.size() == 2, "native instruction fragments " + kind);
            for (int i = 0; i < 2; i++) {
                var original = base.get(i);
                var adjusted = moved.get(i);
                double dx = i == 0 ? .4 : .8, end = i == 0 ? 1.6 : 1.4;
                double expectedY = i == 0 ? -3.4 : -4.1;
                double top = authored.anchors().get(i * 4).top();
                if (kind.equals("GradualTempoChange")) {
                    var line = original.parts().stream().filter(Scene.ExtensionLine.class::isInstance).map(Scene.ExtensionLine.class::cast).findFirst().orElseThrow();
                    var changed = adjusted.parts().stream().filter(Scene.ExtensionLine.class::isInstance).map(Scene.ExtensionLine.class::cast).findFirst().orElseThrow();
                    check(Math.abs(changed.x() - line.x() - dx) < .001 && Math.abs(changed.endX() - line.endX() - end) < .001
                            && Math.abs(changed.y() - top - expectedY) < .001, "independent native tempo fragment endpoints");
                } else if (kind.equals("LetRing")) {
                    var label = original.parts().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).findFirst().orElseThrow();
                    var changed = adjusted.parts().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).findFirst().orElseThrow();
                    check(changed.value().equals("let ring") && Math.abs(changed.x() - label.x() - dx) < .001
                            && Math.abs(changed.y() - top - expectedY - .55) < .001, "native guitar repeated label position");
                    check(adjusted.parts().stream().anyMatch(Scene.ExtensionLine.class::isInstance), "native short continuation can retain dashes");
                } else {
                    var glyph = original.parts().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast).findFirst().orElseThrow();
                    var changed = adjusted.parts().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast).findFirst().orElseThrow();
                    double bottom = expectedY - (kind.equals("Trill") && i == 1 ? .468 : 0);
                    check(Math.abs(changed.x() - glyph.x() - dx) < .001
                            && Math.abs(changed.y() + changed.reach(1) - top - bottom) < .001,
                            "native repeated-symbol fragment position " + kind);
                }
            }
            var source = base.get(1).parts();
            var fallback = partial.get(1).parts();
            double shift = one.anchors().get(4).top() - baseline.anchors().get(4).top();
            check(source.size() == fallback.size(), "style fallback after the last authored segment " + kind);
            for (int i = 0; i < source.size(); i++)
                check(StaffShift.shift(source.get(i), 0, shift).equals(fallback.get(i)),
                        "later unedited native segment restores its score style " + kind);
        }
        for (String kind : List.of("GradualTempoChange", "Trill", "Vibrato")) {
            String prefix = kind.equals("GradualTempoChange") ? "tempoChange" : kind.toLowerCase(java.util.Locale.ROOT);
            Scene standard = nativePositionedSpan(kind, "", "");
            Scene global = nativePositionedSpan(kind, "", "<" + prefix + "PosAbove x='.4' y='-3.4'/>");
            var original = nativeFragments(standard);
            var changed = nativeFragments(global);
            for (int i = 0; i < 2; i++) {
                double top = global.anchors().get(i * 4).top();
                if (kind.equals("GradualTempoChange")) {
                    var a = (Scene.ExtensionLine) original.get(i).parts().get(0);
                    var b = (Scene.ExtensionLine) changed.get(i).parts().get(0);
                    check(Math.abs(b.x() - a.x() - .4) < .001 && Math.abs(b.endX() - a.endX() - .4) < .001
                            && Math.abs(b.y() - top + 3.4) < .001, "global native tempo position on every system");
                } else {
                    var a = (Scene.Glyph) original.get(i).parts().get(0);
                    var b = (Scene.Glyph) changed.get(i).parts().get(0);
                    double bottom = -3.4 - (kind.equals("Trill") && i == 1 ? .468 : 0);
                    check(Math.abs(b.x() - a.x() - .4) < .001
                            && Math.abs(b.y() + b.reach(1) - top - bottom) < .001,
                            "global native glyph span position on every system " + kind);
                }
            }
        }
        var custom = nativeFragments(nativePositionedSpan("LetRing", "<beginText>LOCAL</beginText>", ""));
        var labels = custom.stream().map(fragment -> fragment.parts().stream().filter(Scene.Label.class::isInstance)
                .map(Scene.Label.class::cast).findFirst().orElseThrow().value()).toList();
        check(labels.equals(List.of("LOCAL", "let ring")), "native guitar uses its score-style continuation label");
        var noRepeat = nativeFragments(nativePositionedSpan("LetRing", "<continueText></continueText>", ""));
        check(noRepeat.get(1).parts().stream().noneMatch(Scene.Label.class::isInstance), "explicit empty continuation label");
        for (String kind : List.of("PalmMute", "Rasgueado")) {
            var repeat = nativeFragments(nativePositionedSpan(kind, "", ""));
            check(repeat.stream().allMatch(fragment -> fragment.parts().stream().anyMatch(Scene.Label.class::isInstance)),
                    "native guitar continuation text " + kind);
        }
        var tempo = nativeFragments(nativePositionedSpan("GradualTempoChange", "<beginText>rit.</beginText>", ""));
        check(tempo.get(1).parts().stream().noneMatch(Scene.Label.class::isInstance), "native tempo label does not repeat by default");
        check(nativeFragments(nativePositionedSpan("HarmonicMark", "<beginText>Harm.</beginText>", "")).isEmpty(),
                "native harmonic text line is TAB-only");
        Scene up = nativePositionedSpan("Trill", "<subtype>upprall</subtype>", "");
        var trill = nativeFragments(up);
        var continuation = (Scene.Glyph) trill.get(1).parts().get(0);
        check(continuation.code() == 0xe59d && Math.abs(continuation.y() + continuation.reach(1) - up.anchors().get(4).top() + .555) < .001,
                "up-prall continuation returns to the ordinary zigzag staff position");
        check(trill.stream().allMatch(part -> part.parts().get(part.parts().size() - 1) instanceof Scene.Glyph g && g.code() == 0xe59e),
                "native prall closes each printed zigzag fragment");
    }

    private static void nativeTrillLines() throws Exception {
        String header = "<museScore version='4.70'><Score><Style>%s</Style><Staff id='1'><Measure><voice>";
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String opening = "<Spanner type='Trill'><Trill><subtype>%s</subtype>%s</Trill><next/></Spanner>";
        String closing = "<Spanner type='Trill'><prev/></Spanner>";
        String footer = "</voice></Measure></Staff></Score></museScore>";
        String body = note.repeat(3) + closing + note + footer;
        String[] names = {"trill", "prallprall", "upprall", "downprall"};
        int[] prefix = {0xe566, 0xeaa4, 0xe59a, 0xe594};
        int[] counts = {10, 11, 14, 13};
        double[] bottoms = {-.555, -.968, -.554, -.555};
        for (int i = 0; i < names.length; i++) {
            var scene = Layout.engrave(nativeScore(header.formatted("") + opening.formatted(names[i], "") + body), 90);
            var glyphs = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Glyph g && NativeTrill.glyph(g.code()) != null)
                    .map(Scene.Glyph.class::cast).toList();
            check(glyphs.size() == counts[i] && glyphs.get(0).code() == prefix[i], "native trill opening and wave count " + names[i]);
            var sign = glyphs.get(0);
            check(Math.abs(sign.y() + sign.reach(1) - scene.anchors().get(0).top() - bottoms[i]) < .06,
                    "native trill opening skyline placement " + names[i]);
            int waveCode = i < 2 ? 0xeaa4 : 0xe59d;
            var waves = glyphs.stream().filter(g -> g.code() == waveCode).toList();
            double advance = i < 2 ? .88 : .688;
            for (int j = 1; j < waves.size(); j++)
                check(Math.abs(waves.get(j).x() - waves.get(j - 1).x() - advance) < .001,
                        "native trill repeated-glyph spacing " + names[i]);
            if (i >= 2) check(glyphs.get(glyphs.size() - 1).code() == 0xe59e, "native trill terminal stroke");
            var accidental = Layout.engrave(nativeScore(header.formatted("") + opening.formatted(names[i],
                    "<Accidental><subtype>accidentalSharp</subtype></Accidental>") + body), 90);
            check(Scene.leaves(accidental.ink()).anyMatch(op -> op instanceof Scene.Glyph g && g.code() == 0xe262
                    && Math.abs(g.scale() - .6) < .001), "native trill auxiliary accidental");
        }
        var base = Layout.engrave(nativeScore(header.formatted("") + opening.formatted("trill", "") + body), 90);
        var changed = Layout.engrave(nativeScore(header.formatted("<trillMinDistance>1.2</trillMinDistance>") + opening.formatted("trill", "") + body), 90);
        var first = Scene.leaves(base.ink()).filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe566).map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        var gap = Scene.leaves(changed.ink()).filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe566).map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(Math.abs((first.y() - base.anchors().get(0).top()) - (gap.y() - changed.anchors().get(0).top()) - .7) < .001,
                "native trill authored skyline distance");
        var positioned = Layout.engrave(nativeScore(header.formatted("") + opening.formatted("trill",
                "<Segment><offset x='.3' y='-3'/></Segment><color r='20' g='80' b='160'/>") + body), 90);
        var moved = Scene.leaves(positioned.ink()).filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe566).map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(Math.abs(moved.x() - first.x() - .3) < .001 && Math.abs(moved.y() + moved.reach(1) - positioned.anchors().get(0).top() + 3) < .001
                && moved.argb() == 0xff1450a0, "native trill authored position and color");
        var hidden = Layout.engrave(nativeScore(header.formatted("") + opening.formatted("trill", "<visible>0</visible>") + body), 90);
        check(Scene.leaves(hidden.ink()).noneMatch(op -> op instanceof Scene.Glyph g && NativeTrill.glyph(g.code()) != null), "hidden trill line");
        String split = "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>";
        var continued = Layout.engrave(nativeScore(header.formatted("") + opening.formatted("trill", "")
                + note.repeat(4) + split + body), 90);
        var waves = Scene.leaves(continued.ink()).filter(op -> op instanceof Scene.Glyph g && g.code() == 0xeaa4)
                .map(Scene.Glyph.class::cast).toList();
        check(waves.stream().map(Scene.Glyph::y).distinct().count() == 2, "trill continues across system break");
    }

    private static void gradualTempoSpans() throws Exception {
        String header = "<museScore version='4.70'><Score><Style>%s</Style><Staff id='1'><Measure><voice>";
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String opening = "<Spanner type='GradualTempoChange'><GradualTempoChange>%s</GradualTempoChange><next/></Spanner>";
        String closing = "<Spanner type='GradualTempoChange'><prev/></Spanner>";
        String body = note.repeat(3) + closing + note + "</voice></Measure></Staff></Score></museScore>";
        var score = nativeScore(header.formatted("") + opening.formatted("<tempoChangeType>ritardando</tempoChangeType>") + body);
        var scene = Layout.engrave(score, 90);
        var line = Scene.leaves(scene.ink()).filter(Scene.ExtensionLine.class::isInstance).map(Scene.ExtensionLine.class::cast).findFirst().orElseThrow();
        check(line.kind() == Extension.Kind.NATIVE_TEXT && line.line().width() == .15 && !line.below()
                && Math.abs(line.y() - scene.anchors().get(0).top() + 2) < .001
                && Math.abs(line.endX() - scene.anchors().get(3).headX() + 1.65) < .001, "native gradual tempo line");
        check(Scene.leaves(scene.ink()).noneMatch(op -> op instanceof Scene.Label l && l.mark() == Mark.EXTENSION),
                "native tempo subtype alone does not invent a printed label");
        var authored = Layout.engrave(nativeScore(header.formatted("") + opening.formatted("<beginText>rit. molto</beginText>") + body), 90);
        var label = Scene.leaves(authored.ink()).filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == Mark.EXTENSION).findFirst().orElseThrow();
        check(label.value().equals("rit. molto") && label.style().bold() && label.style().size() == 2.4
                && Math.abs(label.y() - authored.anchors().get(0).top() + 2) < .001
                && Scene.leaves(authored.ink()).noneMatch(Scene.ExtensionLine.class::isInstance), "short tempo instruction preserves its words");
        var changed = Layout.engrave(nativeScore(header.formatted("<tempoChangeLineWidth>0.25</tempoChangeLineWidth>"
                + "<tempoChangePosAbove x='0.4' y='-3'/>") + opening.formatted("") + body), 90);
        var modified = Scene.leaves(changed.ink()).filter(Scene.ExtensionLine.class::isInstance).map(Scene.ExtensionLine.class::cast).findFirst().orElseThrow();
        check(modified.line().width() == .25 && Math.abs(modified.y() - changed.anchors().get(0).top() + 3) < .001
                && Math.abs(modified.x() - line.x() - .4) < .001 && Math.abs(modified.endX() - line.endX() - .4) < .001,
                "authored native tempo line style and position");
    }

    private static Scene nativeFermataStyle(String style, String local) throws Exception {
        String xml = "<museScore version='4.70'><Score><Style>" + style + "</Style><Staff id='1'><Measure><voice>"
                + "<Fermata><subtype>fermataAbove</subtype>" + local + "</Fermata>"
                + "<Chord><durationType>quarter</durationType><StemDirection>up</StemDirection>"
                + "<Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>"
                + "<Fermata><subtype>fermataAbove</subtype></Fermata><Chord><small>1</small>"
                + "<durationType>quarter</durationType><StemDirection>up</StemDirection>"
                + "<Note><pitch>67</pitch><tpc>15</tpc></Note></Chord></voice></Measure></Staff></Score></museScore>";
        var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        return Layout.engrave(MuseScore.read(root, null), 100);
    }

    private static List<Scene.Glyph> fermataGlyphs(Scene scene) {
        return Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Glyph g && (g.code() == 0xe4c0 || g.code() == 0xe4c1))
                .map(Scene.Glyph.class::cast).toList();
    }

    private static void nativeFermataAppearance() throws Exception {
        var normal = nativeFermataStyle("", "");
        var spaced = nativeFermataStyle("<fermataMinDistance>1</fermataMinDistance>", "");
        String authored = "<fermataPosAbove x='0.5' y='-1.5'/>";
        var placed = nativeFermataStyle(authored, "");
        var local = nativeFermataStyle(authored, "<offset x='0.2' y='-2'/>");
        var holds = fermataGlyphs(normal);
        check(holds.size() == 2 && holds.get(0).scale() == 1 && Math.abs(holds.get(1).scale() - .7) < .001,
                "Cue-sized native fermata");
        double y = holds.get(0).y() - normal.anchors().get(0).y();
        check(Math.abs(fermataGlyphs(spaced).get(0).y() - spaced.anchors().get(0).y() - y + .6) < .001,
                "Native authored fermata minimum distance");
        var style = fermataGlyphs(placed).get(0);
        var override = fermataGlyphs(local).get(0);
        check(Math.abs(style.x() + Fermata.NORMAL.width / 2 - placed.anchors().get(0).headX() - .5) < .001
                && style.y() - placed.anchors().get(0).y() < y - .5,
                "Native authored fermata style position follows staff-relative offset");
        check(Math.abs(override.x() + Fermata.NORMAL.width / 2 - local.anchors().get(0).headX() - .2) < .001
                && Math.abs(override.y() - local.anchors().get(0).y() - y + 2) < .001,
                "Local fermata offset overrides score style");
        var xml = Layout.engrave(parse("<measure><note><cue/><pitch><step>G</step><octave>4</octave></pitch>"
                + "<duration>1</duration><type size='cue'>quarter</type><notations><fermata/></notations></note></measure>"), 100);
        check(Math.abs(fermataGlyphs(xml).get(0).scale() - .7) < .001, "MusicXML cue fermata");
    }

    private static Scene articulationStyle(String style, String small, String tag, String subtype) throws Exception {
        String nativeScore = "<museScore version='4.70'><Score><Style>" + style + "</Style>"
                + "<Staff id='1'><Measure><voice><Chord><durationType>quarter</durationType><StemDirection>up</StemDirection>"
                + small + "<" + tag + "><subtype>" + subtype + "</subtype><direction>up</direction></" + tag + ">"
                + "<Note><pitch>67</pitch><tpc>15</tpc></Note></Chord></voice></Measure></Staff></Score></museScore>";
        var root = Xml.parse(new ByteArrayInputStream(nativeScore.getBytes(StandardCharsets.UTF_8)));
        return Layout.engrave(MuseScore.read(root, null), 100);
    }

    private static Scene.Glyph firstArticulation(Scene scene) {
        return Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Glyph g && Articulations.symbol(g.code()) != null)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
    }

    private static void nativeArticulationAppearance() throws Exception {
        String mag = "<articulationMag>1.5</articulationMag>";
        String distance = "<articulationMinDistance>1</articulationMinDistance>";
        for (String tag : List.of("Articulation", "Ornament")) {
            String name = tag.equals("Articulation") ? "articAccentAbove" : "ornamentTrill";
            var normal = articulationStyle("", "", tag, name);
            var spaced = articulationStyle(distance, "", tag, name);
            var enlarged = articulationStyle(mag, "", tag, name);
            var cue = articulationStyle(mag, "<small>1</small>", tag, name);
            var ordinary = firstArticulation(normal);
            var moved = firstArticulation(spaced);
            double normalY = ordinary.y() - normal.anchors().get(0).y();
            double spacedY = moved.y() - spaced.anchors().get(0).y();
            check(Math.abs(Math.abs(spacedY) - Math.abs(normalY) - .6) < .01, "Native authored articulation minimum distance");
            check(Math.abs(firstArticulation(enlarged).scale() - 1.5) < .001
                    && Math.abs(firstArticulation(cue).scale() - 1.05) < .001, "Native articulation magnification and cue scale");
        }
        var shortNormal = articulationStyle("", "", "Articulation", "articStaccatoAbove");
        var shortSpaced = articulationStyle(distance, "", "Articulation", "articStaccatoAbove");
        check(Math.abs(firstArticulation(shortNormal).y() - shortNormal.anchors().get(0).y()
                - firstArticulation(shortSpaced).y() + shortSpaced.anchors().get(0).y()) < .001,
                "Native short articulation retains its staff-space row");
        var xmlCue = Layout.engrave(parse("<measure><note><cue/><pitch><step>G</step><octave>4</octave></pitch>"
                + "<duration>1</duration><type size='cue'>quarter</type><notations><articulations><accent/>"
                + "</articulations></notations></note></measure>"), 100);
        check(Math.abs(firstArticulation(xmlCue).scale() - .7) < .001, "MusicXML cue articulation magnification");
    }

    private static void clusterArticulations() throws Exception {
        for (String name : List.of("noteheadClusterWhole3rd", "noteheadClusterDoubleWhole3rd"))
            for (String mark : List.of("staccato", "tenuto")) {
                var scene = Layout.engrave(parse("<measure><note><pitch><step>G</step><octave>4</octave></pitch>"
                        + "<duration>1</duration><type>quarter</type><stem>down</stem><notehead smufl='" + name
                        + "'>other</notehead><notations><articulations><" + mark + " placement='above'/>"
                        + "</articulations></notations></note></measure>"), 105);
                var head = scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && Notehead.radius(g.code()) > 0)
                        .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
                var articulation = firstArticulation(scene);
                check(articulation.y() + articulation.reach(1) <= head.y()
                        - Notehead.verticalReach(head.code(), -1) * head.verticalScale() + .001,
                        "Articulation clears measured tall cluster ink");
            }
    }

    private static void stackedMarks() throws Exception {
        String note = """
                <measure><note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration>
                <type>quarter</type><notations><articulations>%s</articulations></notations></note></measure>""";
        List<Scene.Glyph> reference = null;
        for (String order : List.of("<staccato/><tenuto/><accent/>", "<accent/><tenuto/><staccato/>",
                "<tenuto/><accent/><staccato/>")) {
            var scene = Layout.engrave(parse(note.formatted(order)), 80);
            var marks = scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                    .filter(g -> Articulations.symbol(g.code()) != null).toList();
            check(marks.stream().map(Scene.Glyph::code).toList().equals(List.of(0xe4a3, 0xe4a5, 0xe4a1)),
                    "dot, tenuto and accent ordered outwards");
            if (reference != null) check(marks.equals(reference), "stable articulation placement");
            reference = marks;
        }
    }

    private static void shortMarks() throws Exception {
        var scene = Layout.engrave(parse("""
                <measure>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><articulations><detached-legato/></articulations></notations></note>
                <note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><articulations><tenuto/></articulations></notations></note>
                <note><pitch><step>B</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><articulations><staccato/></articulations></notations></note>
                <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><articulations><staccato/></articulations></notations></note>
                </measure>"""), 90);
        var marks = Scene.leaves(scene.ink()).filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .filter(g -> Articulations.symbol(g.code()) != null).toList();
        check(marks.size() == 5, "short articulation count");
        double top = scene.anchors().get(0).top();
        double[] centers = {3.5, 4.5, .5, .5, 6.09};
        for (int i = 0; i < centers.length; i++) {
            var g = marks.get(i);
            var sign = Articulations.symbol(g.code());
            double center = g.y() + (sign.descent() - sign.ascent()) / 2;
            check(Math.abs(center - top - centers[i]) < .05, "interline or ledger placement " + i);
        }
        var stem = Layout.engrave(parse("""
                <measure><attributes><divisions>2</divisions></attributes>
                <note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>eighth</type>
                <stem>up</stem><beam number="1">begin</beam>
                <notations><articulations><staccato placement="above"/></articulations></notations></note>
                <note><pitch><step>B</step><octave>4</octave></pitch><duration>1</duration><type>eighth</type>
                <stem>up</stem><beam number="1">end</beam>
                <notations><articulations><tenuto placement="above"/></articulations></notations></note>
                </measure>"""), 90);
        var beam = stem.ink().stream().filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast)
                .findFirst().orElseThrow();
        check(stem.ink().stream().filter(op -> op instanceof Scene.Glyph g
                && (g.code() == 0xe4a2 || g.code() == 0xe4a4) && g.y() < beam.yAt(g.x()) - .2).count() == 2,
                "forced marks clear the beam");
        var accents = Layout.engrave(parse("""
                <measure>
                <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><articulations><strong-accent/></articulations></notations></note>
                <note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><articulations><strong-accent type="down" placement="above"/></articulations></notations></note>
                </measure>"""), 90);
        var points = accents.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .filter(g -> g.code() == 0xe4ac || g.code() == 0xe4ad).toList();
        check(points.size() == 2 && points.get(0).code() == 0xe4ac && points.get(1).code() == 0xe4ad
                && points.stream().allMatch(g -> g.y() < accents.anchors().get(0).top()),
                "vertical accent point independent of placement");
    }

    private static void technique() throws Exception {
        String note = "<note><pitch><step>C</step><octave>5</octave></pitch>"
                + "<duration>1</duration><type>eighth</type>";
        var music = parse("<measure><attributes><divisions>2</divisions></attributes>" + note + """
                <notations><technical><up-bow/><fingering placement="below">2</fingering></technical>
                <articulations><detached-legato/></articulations></notations></note>
                """ + (note + "</note>").repeat(2) + """
                <note><rest/><duration>1</duration><type>eighth</type>
                  <notations><fermata type="inverted"/></notations></note></measure>
                """);
        Scene scene = Layout.pages(music, 100, 80).get(0).scene();
        var glyphs = scene.ink().stream().filter(Scene.Glyph.class::isInstance)
                .map(Scene.Glyph.class::cast).toList();
        check(glyphs.stream().noneMatch(Scene.Glyph::flag), "trailing eighth rest completes beam group");
        check(glyphs.stream().filter(g -> g.code() >= 0xe4a2 && g.code() <= 0xe4a5).count() == 2,
                "detached legato combines dot and dash");
        double top = scene.anchors().get(0).top();
        check(glyphs.stream().anyMatch(g -> g.code() == 0xe612 && g.y() < top), "up bow");
        check(glyphs.stream().anyMatch(g -> g.code() == 0xe4c1 && g.y() > top + 4), "inverted fermata");
        check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Label l && l.mark() == Mark.FINGERING
                && l.value().equals("2") && l.y() > top + 4), "lower fingering");
    }

    private static void chordSymbols() throws Exception {
        var score = parse("""
                <measure><attributes><staves>2</staves></attributes>
                <harmony><root><root-step>B</root-step><root-alter>-1</root-alter></root>
                  <kind>minor-seventh</kind><bass><bass-step>D</bass-step></bass></harmony>
                <note><rest/><duration>1</duration><type>quarter</type></note>
                </measure>
                """);
        var scene = Layout.engrave(score, 70);
        check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Label l
                && l.mark() == Mark.HARMONY && l.value().equals("B♭m7/D")), "slash chord");
        check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Bracket b
                && b.join() == Join.BRACE && b.bottom() - b.top() > 16), "grand staff brace");
    }
}
