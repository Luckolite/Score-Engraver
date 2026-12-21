package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.Mark.FINGERING;

final class FingeringTest {
    private static List<Label> fingers(Scene scene) {
        return scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == FINGERING).toList();
    }

    static void run() throws Exception {
        explicitSigns();
        authoredStyles();
        nativePhysicalSizing();
        nativeGuitarSide();
        nativeHammerCaption();
        nativeStyledNoteCaption();
        nativeStringFrame();
        authoredPositions();
        stackedTechniques();
        var study = Layout.engrave(ScoreFiles.read(Path.of("examples/fingering.musicxml")), 100);
        var labels = fingers(study);
        var expected = List.of("1⁀2", "(4)", "3", "5‿3", "0", "p", "2", "i", "m", "a");
        if (!labels.stream().map(Label::value).toList().containsAll(expected) || labels.size() != expected.size())
            throw new AssertionError("Fingering labels " + labels);
        var strings = labels.stream().filter(l -> l.style().enclosure().shape() == Enclosure.Shape.CIRCLE).toList();
        if (strings.size() != 1 || !strings.get(0).value().equals("2")
                || strings.get(0).y() <= study.anchors().get(4).top() + 4)
            throw new AssertionError("Standalone string position or duplicate fret number");
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice><Chord>
                  <durationType>quarter</durationType><Note><pitch>69</pitch>
                  <Fingering><style>string_number</style><text>4</text></Fingering>
                  </Note></Chord></voice></Measure></Staff></Score></museScore>
                """;
        var nativeRoot = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        var nativeLabels = fingers(Layout.engrave(MuseScore.read(nativeRoot, null), 70));
        if (nativeLabels.size() != 1 || !nativeLabels.get(0).style().equals(strings.get(0).style()))
            throw new AssertionError("Native string number enclosure");
        String svg = Svg.render(study, new byte[0]);
        for (int code : new int[] {0xed20, 0xed21, 0xed28, 0xed29, 0xed17, 0xed19, 0xed1a, 0xed1b})
            if (!svg.contains("&#" + code + ";")) throw new AssertionError("Missing fingering glyph " + code);
        if (svg.contains("&#" + 0xed10 + ";") || !svg.contains(">0</text>"))
            throw new AssertionError("Ordinary digits should remain text");

        String xml = """
                <score-partwise><part><measure>
                <note><pitch><step>F</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><technical><fingering>1</fingering></technical></notations>
                <notations print-object="no"><technical><string>3</string></technical></notations></note>
                <note><chord/><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                <notations><technical><fingering substitution="yes">2</fingering></technical></notations></note>
                </measure></part></score-partwise>
                """;
        var chord = Layout.engrave(MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), 70);
        if (fingers(chord).size() != 2) throw new AssertionError("Unexpected chord fingering or hidden string");
    }

    private static void nativeStringFrame() throws Exception {
        var score = TestScores.nativeScore("""
                <museScore version="4.70"><Score><Style><stringNumberFontSize>16</stringNumberFontSize>
                <stringNumberFramePadding>0.4</stringNumberFramePadding><stringNumberFrameWidth>0.2</stringNumberFrameWidth>
                <stringNumberFrameFgColor r="255" g="0" b="0" a="255"/>
                <stringNumberFrameBgColor r="0" g="0" b="255" a="255"/>
                </Style><Staff><Measure><voice><Chord><durationType>whole</durationType><Note><pitch>72</pitch>
                <Fingering><style>string_number</style><text>3</text></Fingering>
                </Note></Chord></voice></Measure></Staff></Score></museScore>
                """);
        var style = score.staves().get(0).get(0).directions().get(0).style();
        if (Math.abs(style.size() - 3.2) > 1e-9
                || !style.enclosure().equals(new Enclosure(Enclosure.Shape.CIRCLE, .4, .2, 0, 0xffff0000, 0xff0000ff).withNativeGeometry()))
            throw new AssertionError("Native string-number frame defaults " + style);
    }

    private static void nativeGuitarSide() throws Exception {
        String source = """
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                <lhGuitarFingeringFontSize>8</lhGuitarFingeringFontSize><rhGuitarFingeringFontSize>8</rhGuitarFingeringFontSize>
                <rhGuitarFingeringFontStyle>2</rhGuitarFingeringFontStyle>
                <lhGuitarFingeringColor r="255" g="0" b="0" a="255"/>
                </Style><Staff><Measure><voice>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc>
                <Fingering><style>guitar_fingering_lh</style><text>2</text></Fingering></Note>
                <Note><pitch>69</pitch><tpc>17</tpc><Fingering><style>guitar_fingering_lh</style><text>3</text></Fingering></Note></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>72</pitch><tpc>14</tpc>
                <Fingering><style>guitar_fingering_rh</style><text>p</text></Fingering></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        var score = TestScores.nativeScore(source);
        var scene = Layout.engrave(score, 90);
        var labels = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(label -> label.mark() == Score.Mark.LEFT_GUITAR_FINGERING || label.mark() == Score.Mark.RIGHT_GUITAR_FINGERING).toList();
        if (labels.size() != 3) throw new AssertionError("Native guitar fingering count");
        var low = labels.stream().filter(label -> label.value().equals("2")).findFirst().orElseThrow();
        var high = labels.stream().filter(label -> label.value().equals("3")).findFirst().orElseThrow();
        var right = labels.stream().filter(label -> label.value().equals("p")).findFirst().orElseThrow();
        var lowRange = Fingering.guitarRange(low);
        var highRange = Fingering.guitarRange(high);
        var rightRange = Fingering.guitarRange(right);
        if (Math.abs((lowRange.top() + lowRange.bottom()) / 2 - scene.anchors().get(0).y()) > 1e-6
                || Math.abs((highRange.top() + highRange.bottom()) / 2 - scene.anchors().get(1).y()) > 1e-6
                || lowRange.right() > highRange.left() - .49
                || !right.style().italic() || rightRange.bottom() > scene.anchors().get(2).top() - .49
                || low.style().argb() != 0xffff0000)
            throw new AssertionError("Native guitar fingering side lanes, center or right-hand typography " + labels);
        String accidental = source.replace("<pitch>67</pitch><tpc>15</tpc>", "<pitch>68</pitch><tpc>22</tpc><Accidental><subtype>sharp</subtype></Accidental>");
        var varied = Layout.engrave(TestScores.nativeScore(accidental), 90);
        var sign = Scene.leaves(varied.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(Glyph::noteAccidental).findFirst().orElseThrow();
        for (var label : Scene.leaves(varied.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.LEFT_GUITAR_FINGERING).toList()) {
            if (Fingering.guitarRange(label).right() > sign.x() - .45)
                throw new AssertionError("Native guitar fingering accidental collision");
        }
    }

    private static void nativeHammerCaption() throws Exception {
        for (boolean tab : new boolean[] {false, true}) {
            for (int dependent : new int[] {0, 1}) {
                String type = tab ? "<StaffType group='tablature'><lines>6</lines><showTabFingering>1</showTabFingering></StaffType>"
                        : "<StaffType group='pitched'/>";
                String xml = """
                        <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                        <hammerOnPullOffTappingFontSize>8</hammerOnPullOffTappingFontSize>
                        <hammerOnPullOffTappingFontSpatiumDependent>%1$d</hammerOnPullOffTappingFontSpatiumDependent>
                        <hammerOnPullOffTappingColor r="255" g="0" b="0" a="255"/>
                        </Style><Part><Staff id="1">%2$s</Staff></Part><Staff id="1"><Measure><voice>
                        <Chord><durationType>half</durationType><Note><pitch>67</pitch><tpc>15</tpc><string>0</string><fret>3</fret>
                        <Fingering><style>hammer_on_pull_off</style><sizeIsSpatiumDependent>%3$d</sizeIsSpatiumDependent><text>H</text></Fingering></Note></Chord>
                        <Chord><durationType>half</durationType><Note><pitch>69</pitch><tpc>17</tpc><string>0</string><fret>5</fret>
                        <Fingering><style>hammer_on_pull_off</style><offset x=".8" y="-1.2"/><text>P</text></Fingering></Note></Chord>
                        </voice></Measure></Staff></Score></museScore>
                        """.formatted(dependent, type, 1 - dependent);
                var score = TestScores.nativeScore(xml);
                var bar = score.staves().get(0).get(0);
                for (int i = 0; i < bar.directions().size(); i++) {
                    var d = bar.directions().get(i);
                    if (d.mark() != Score.Mark.GUITAR_HAMMER_FINGERING || d.style().argb() != 0xffff0000
                            || Math.abs(d.style().size() - 1.6) > 1e-9)
                        throw new AssertionError("Native hammer caption style");
                    var resolved = NativeTextSizing.atStaff(d, .7, 1.25);
                    boolean fixed = i == 0 ? dependent == 1 : dependent == 0;
                    double factor = fixed ? TextMetrics.nativePhysicalScale(1.25, .7) : 1;
                    if (Math.abs(resolved.style().size() - 1.6 * factor) > 1e-9)
                        throw new AssertionError("Native hammer caption physical sizing");
                }
                var scene = Layout.engrave(score, 90);
                var labels = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                        .filter(l -> l.mark() == Score.Mark.GUITAR_HAMMER_FINGERING).toList();
                if (labels.size() != 2) throw new AssertionError("Native hammer caption count");
                for (int i = 0; i < labels.size(); i++) {
                    var label = labels.get(i);
                    var note = bar.events().get(i);
                    var anchor = scene.anchors().get(i);
                    var bounds = Fingering.guitarRange(label);
                    double noteLeft = tab ? anchor.headX() - new TabNumber(0, 0, note.style().fret().number(), false,
                            bar.tabStyle(), false, note.headScale()).halfWidth()
                            : anchor.headX() - note.inkHeadRadius() * note.headScale();
                    if (Math.abs((bounds.left() + bounds.right()) / 2 - noteLeft - (i == 0 ? 0 : .8)) > 1e-6
                            || Math.abs(label.y() - anchor.y() + (i == 0 ? 0 : 1.2)) > 1e-6)
                        throw new AssertionError("Native hammer note-relative placement " + bounds + " " + anchor);
                }
            }
        }
    }

    private static void nativeStyledNoteCaption() throws Exception {
        String[] styles = {"user_1", "staff", "system", "expression", "Sticking", "Title", "Tempo", "Rehearsal Mark"};
        String[] prefixes = {"user1", "staffText", "systemText", "expression", "sticking", "title", "tempo", "rehearsalMark"};
        double[] defaults = {0, -1, -2, 2.5, 0, 0, -2, -2};
        int[] center = {4, 5, 7};
        for (int mode = 0; mode < 4; mode++) for (int i = 0; i < styles.length; i++) {
            String prefix = prefixes[i];
            String global = mode == 1 ? "<" + prefix + "Offset x='.7' y='.4'/>"
                    : mode == 2 ? "<" + prefix + "PosAbove x='.8' y='.6'/>"
                    : mode == 3 ? "<" + prefix + "Position>right</" + prefix + "Position>" : "";
            boolean pos = mode == 2 && (i == 1 || i == 2 || i == 6 || i == 7);
            boolean offset = mode == 1 && i != 1 && i != 2 && i != 7;
            double expectedX = pos ? .8 : offset ? .7 : 0;
            double expectedY = pos ? .6 : offset ? .4 : defaults[i];
            boolean centered = i == center[0] || i == center[1] || i == center[2];
            var score = TestScores.nativeScore("""
                    <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                    <%1$sFontSize>12</%1$sFontSize><%1$sFontStyle>0</%1$sFontStyle><%1$sFrameType>0</%1$sFrameType>
                    <%1$sColor r="255" g="0" b="0" a="255"/><%1$sFontSpatiumDependent>0</%1$sFontSpatiumDependent>
                    %2$s</Style><Staff><Measure><voice><Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc>
                    <Fingering><style>%3$s</style><sizeIsSpatiumDependent>1</sizeIsSpatiumDependent><text>X</text></Fingering>
                    </Note></Chord></voice></Measure></Staff></Score></museScore>
                    """.formatted(prefix, global, styles[i]));
            var d = score.staves().get(0).get(0).directions().get(0);
            if (d.mark() != Score.Mark.STYLED_FINGERING || d.style().argb() != 0xffff0000
                    || d.content().nativeScale().scope() != StyledText.NativeScale.Scope.STAFF
                    || d.placement().align() != (mode == 3 ? Align.RIGHT : centered ? Align.CENTER : Align.LEFT)
                    || Math.abs(d.placement().x() - expectedX) > 1e-9 || Math.abs(d.placement().y() - expectedY) > 1e-9)
                throw new AssertionError("Native named note caption " + styles[i] + " " + d);
            var scene = Layout.engrave(score, 90);
            var label = Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                    .filter(l -> l.mark() == Score.Mark.STYLED_FINGERING).findFirst().orElseThrow();
            var bounds = Fingering.guitarRange(label);
            var anchor = scene.anchors().get(0);
            var e = score.staves().get(0).get(0).events().get(0);
            double left = anchor.headX() - e.inkHeadRadius() * e.headScale() + expectedX;
            double actual = mode == 3 ? bounds.right() : centered ? (bounds.left() + bounds.right()) / 2 : bounds.left();
            double vertical = i == 0 || i == 5 ? bounds.top() : label.y();
            if (Math.abs(actual - left) > 1e-6 || Math.abs(vertical - anchor.y() - expectedY) > 1e-6)
                throw new AssertionError("Native named note-relative caption " + styles[i] + " " + label);
        }
        var score = TestScores.nativeScore("""
                <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                <user1FontSpatiumDependent>1</user1FontSpatiumDependent>
                </Style><Staff><Measure><voice><Chord><durationType>whole</durationType><Note><pitch>72</pitch>
                <Fingering><sizeIsSpatiumDependent>0</sizeIsSpatiumDependent><style>user_1</style><text>A</text></Fingering>
                <Fingering><style>user_1</style><sizeIsSpatiumDependent>0</sizeIsSpatiumDependent><text>B</text></Fingering>
                <Fingering><style>LH Guitar Fingering</style><text>3</text></Fingering>
                <Fingering><style>User 1</style><text>X</text></Fingering>
                </Note></Chord></voice></Measure></Staff></Score></museScore>
                """);
        var marks = score.staves().get(0).get(0).directions();
        if (marks.get(0).content().nativeScale().scope() != StyledText.NativeScale.Scope.STAFF
                || marks.get(1).content().nativeScale().scope() != StyledText.NativeScale.Scope.PHYSICAL
                || marks.get(2).mark() != Score.Mark.LEFT_GUITAR_FINGERING
                || marks.get(3).mark() != Score.Mark.STYLED_FINGERING)
            throw new AssertionError("Native note style declaration order and legacy aliases");
    }

    private static void nativePhysicalSizing() throws Exception {
        for (int dependent : new int[] {0, 1}) {
            String xml = """
                    <museScore version="4.70"><programVersion>4.7.0</programVersion><Score><Style>
                    <fingeringFontSpatiumDependent>%1$d</fingeringFontSpatiumDependent>
                    <stringNumberFontSpatiumDependent>%1$d</stringNumberFontSpatiumDependent>
                    <lhGuitarFingeringFontSpatiumDependent>%1$d</lhGuitarFingeringFontSpatiumDependent>
                    </Style><Staff><Measure><voice><Chord><durationType>whole</durationType><Note><pitch>72</pitch>
                    <Fingering><text>3</text></Fingering>
                    <Fingering><style>string_number</style><text>2</text></Fingering>
                    <Fingering><style>guitar_fingering_lh</style><text>1</text></Fingering>
                    <Fingering><sizeIsSpatiumDependent>%2$d</sizeIsSpatiumDependent><text>4</text></Fingering>
                    </Note></Chord></voice></Measure></Staff></Score></museScore>
                    """.formatted(dependent, 1-dependent);
            var directions = TestScores.nativeScore(xml).staves().get(0).get(0).directions();
            if (directions.size() != 4) throw new AssertionError("Native fingering count");
            for (double[] device : new double[][] {{1, 1.25}, {1, 2.5}, {.7, 1.75}}) {
                double expected = 1.6 * TextMetrics.nativePhysicalScale(device[1], device[0]);
                for (int i = 0; i < directions.size(); i++) {
                    var source = directions.get(i);
                    boolean fixed = i < 3 && dependent == 0 || i == 3 && dependent == 1;
                    var resolved = NativeTextSizing.atStaff(source, device[0], device[1]);
                    if (fixed && (resolved.content().runs().size() != 1
                            || Math.abs(resolved.content().runs().get(0).style().size() - expected) > 1e-9
                            || Math.abs(resolved.style().size() - expected) > 1e-9))
                        throw new AssertionError("Physical fingering size");
                    if (!fixed && !source.equals(resolved))
                        throw new AssertionError("Staff-relative native fingering");
                    if (i == 1 && (!source.style().enclosure().equals(resolved.style().enclosure())
                            || !resolved.style().enclosure().visible()))
                        throw new AssertionError("String-number circle remains staff-relative");
                }
            }
        }
    }

    private static void authoredPositions() throws Exception {
        String note = "<measure><note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration>"
                + "<type>quarter</type><notations><technical><fingering %s>2</fingering>"
                + "</technical></notations></note></measure>";
        var plain = Layout.engrave(TestScores.parse(note.formatted("")), 90);
        var shifted = Layout.engrave(TestScores.parse(note.formatted("relative-x='8' relative-y='12'")), 90);
        Label a = fingers(plain).get(0), b = fingers(shifted).get(0);
        double dx = b.x() - shifted.anchors().get(0).headX() - (a.x() - plain.anchors().get(0).headX());
        double dy = b.y() - shifted.anchors().get(0).top() - (a.y() - plain.anchors().get(0).top());
        if (Math.abs(dx - .8) > 1e-6 || Math.abs(dy + 1.2) > 1e-6)
            throw new AssertionError("Relative fingering offset " + dx + ", " + dy);
        var absolute = Layout.engrave(TestScores.parse(note.formatted("default-y='100'")), 90);
        if (Math.abs(fingers(absolute).get(0).y() - absolute.anchors().get(0).top() + 10) > 1e-6)
            throw new AssertionError("Staff-relative fingering baseline");
        String nativeNote = """
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Note><pitch>72</pitch><Fingering><offset x="0.8" y="-1.2"/><text>2</text></Fingering></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """;
        var nativeScore = TestScores.nativeScore(nativeNote);
        var nativeScene = Layout.engrave(nativeScore, 90);
        Label nativeFinger = fingers(nativeScene).get(0);
        if (Math.abs(nativeFinger.y() - nativeScene.anchors().get(0).top()
                - (b.y() - shifted.anchors().get(0).top())) > 1e-6)
            throw new AssertionError("Native fingering offset");
    }

    private static void authoredStyles() throws Exception {
        String note = "<note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration>"
                + "<type>quarter</type><notations><technical>%s</technical></notations></note>";
        var score = TestScores.parse("<measure>" + note.formatted(
                "<fingering font-size='16' font-weight='bold' color='#FF0000'>2</fingering>"
                + "<fingering font-size='20' font-style='italic'>4</fingering>") + "</measure>");
        var scene = Layout.engrave(score, 90);
        var labels = fingers(scene);
        if (labels.size() != 2) throw new AssertionError("Styled fingering count");
        var red = labels.get(0).content().runs().get(0).style();
        var italic = labels.get(1).content().runs().get(0).style();
        if (!red.bold() || red.size() != 3.2 || red.argb() != 0xffff0000
                || !italic.italic() || italic.size() != 4)
            throw new AssertionError("Fingering local text styles");
        if (labels.get(1).y() >= labels.get(0).y() - 2)
            throw new AssertionError("Large styled fingers must reserve separate rows");
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice><Chord><durationType>quarter</durationType>
                <Note><pitch>72</pitch><Fingering><size>16</size><color r="255" g="0" b="0" a="255"/>
                <text><b><font size="16"/>2</b></text></Fingering></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """);
        var nativeRed = fingers(Layout.engrave(nativeScore, 90)).get(0).content().runs().get(0).style();
        if (!red.equals(nativeRed)) throw new AssertionError("Native and MusicXML authored fingering styles");
        String svg = Svg.render(scene, new byte[0]);
        if (!svg.contains("#ff0000") || !svg.contains("font:bold 3.2px") || !svg.contains("font:italic 4.0px"))
            throw new AssertionError("Styled fingering SVG");
    }

    private static void explicitSigns() throws Exception {
        String xml = """
                <museScore><Score><Staff><Measure><voice>
                <StaffText><text>on <sym>guitarString10</sym></text></StaffText>
                <Chord><durationType>quarter</durationType><Note><pitch>65</pitch>
                  <Fingering><text><sym>fingering2Italic</sym></text></Fingering>
                  <Symbol><name>fingeringQLower</name></Symbol>
                </Note></Chord>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch>
                  <Fingering><style>string_number</style><text><sym>guitarString13</sym></text></Fingering>
                  <Fingering><text>[7/9]</text></Fingering>
                </Note></Chord></voice></Measure></Staff></Score></museScore>""";
        var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var scene = Layout.engrave(MuseScore.read(root, null), 88);
        var labels = fingers(scene);
        if (labels.stream().noneMatch(l -> l.value().equals("13") && l.style().enclosure().visible()))
            throw new AssertionError("String number must have one circle " + labels);
        var svg = Svg.render(scene, new byte[0]);
        for (int code : new int[] {0xe84a, 0xed82, 0xed8e, 0xed2a, 0xed25, 0xed2e, 0xed27, 0xed2b})
            if (!svg.contains("&#" + code + ";")) throw new AssertionError("Explicit fingering " + code);
        if (!Metronome.unicode("\ued82").equals("2") || !Metronome.unicode("\ue84a").equals("10")
                || !Metronome.unicode("\ued8e").equals("q"))
            throw new AssertionError("Text equivalents for explicit fingering symbols");
    }

    private static void stackedTechniques() {
        for (boolean below : new boolean[]{false, true}) {
            for (String value : List.of("keyboardBebung4DotsBelow", "(3)", "654", "circled")) {
                var expressions = new Expressions();
                var ink = new java.util.ArrayList<Ink>();
                var directions = new java.util.ArrayList<Score.Direction>();
                if (value.equals("circled"))
                    Fingering.stringNumber("10", below ? "below" : "above", Score.Time.ZERO, directions);
                else directions.add(new Score.Direction(Score.Time.ZERO,
                        value.startsWith("keyboard") ? Score.Mark.STRING_TECHNIQUE : FINGERING, value, below));
                for (int i = 0; i < 20; i++) expressions.add(directions.get(0), 5 + 2 * i);
                var extent = expressions.finish(ink, 0, 0, 60, 20, 4, 80);
                var rows = ink.stream().map(op -> op instanceof Label l ? l.y() : ((Glyph) op).y()).distinct().count();
                if (ink.size() != 20 || rows != 2 || (below ? extent.bottom() - 24 : 20 - extent.top()) > 6)
                    throw new AssertionError("Technique rows " + value + " " + rows);
            }
        }
    }
}
