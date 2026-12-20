package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

final class WedgeTest {
    static void run() throws Exception {
        nativeLines();
        var score = TestScores.parse("""
                <measure>
                <direction><direction-type><wedge type="crescendo" niente="yes" spread="36" line-type="dashed"
                dash-length="8" space-length="4"/></direction-type></direction>
                <note><rest/><duration>1</duration><type>quarter</type></note>
                <direction><direction-type><wedge type="stop" spread="24"/></direction-type></direction>
                <direction><direction-type><wedge type="diminuendo" spread="20" line-type="dotted"/></direction-type></direction>
                <note><rest/><duration>1</duration><type>quarter</type></note>
                <direction><direction-type><wedge type="stop" spread="36" niente="yes"/></direction-type></direction>
                <note><rest/><duration>1</duration><type>quarter</type></note>
                </measure>""");
        var marks = score.staves().get(0).get(0).directions();
        var scene = Layout.engrave(score, 90);
        var pins = Scene.leaves(scene.ink()).filter(Hairpin.class::isInstance).map(Hairpin.class::cast).toList();
        require(pins.size() == 2 && pins.get(0).niente() && pins.get(1).niente());
        require(pins.get(0).leftGap() == 0 && pins.get(0).rightGap() == 1.2);
        require(pins.get(1).leftGap() == 1 && pins.get(1).rightGap() == 0);
        require(pins.get(0).stroke().ink() == .8 && pins.get(0).stroke().gap() == .4);
        require(pins.get(1).stroke().equals(StrokePattern.DOTTED));
        var svg = Svg.render(scene, new byte[0]);
        require(svg.split("&#" + 0xe541 + ";").length == 3 && svg.split("stroke-dasharray").length == 3);
        split(marks.get(0), marks.get(1), true, .25);
        split(marks.get(2), marks.get(3), false, .25);

        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                <Spanner type="HairPin"><HairPin><subtype>1</subtype><direction>up</direction>
                <hairpinHeight>1.8</hairpinHeight><hairpinContHeight>0.7</hairpinContHeight>
                <hairpinCircledTip>1</hairpinCircledTip><lineStyle>dotted</lineStyle><lineWidth>0.21</lineWidth>
                </HairPin></Spanner>
                <Chord><durationType>quarter</durationType><Note><pitch>64</pitch></Note></Chord>
                <Spanner type="HairPin"><prev/></Spanner>
                </voice></Measure></Staff></Score></museScore>""");
        var nativeMarks = nativeScore.staves().get(0).get(0).directions();
        require(!nativeMarks.get(0).below() && nativeMarks.get(0).wedge().width() == .21);
        require(nativeMarks.get(0).wedge().height() == 1.8 && nativeMarks.get(0).wedge().stroke().gap() == .42);
        split(nativeMarks.get(0), nativeMarks.get(1), false, .35);
        var plain = TestScores.parse("""
                <measure>
                <direction><direction-type><wedge type="diminuendo" niente="yes"/></direction-type></direction>
                <note><rest/><duration>1</duration><type>quarter</type></note>
                <direction><direction-type><wedge type="stop" spread="16"/></direction-type></direction>
                <note><rest/><duration>1</duration><type>quarter</type></note>
                </measure>""");
        var sign = Scene.leaves(Layout.engrave(plain, 90).ink()).filter(Hairpin.class::isInstance)
                .map(Hairpin.class::cast).findFirst().orElseThrow();
        require(!sign.niente() && sign.leftGap() == .6 && sign.rightGap() == 0 && sign.stroke().solid());
    }

    private static void nativeLines() throws Exception {
        var score = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                <Spanner type="HairPin"><HairPin><subtype>2</subtype><direction>up</direction>
                <continueText>(cont.)</continueText><endText>fine</endText></HairPin></Spanner>
                <Spanner type="HairPin"><HairPin><subtype>3</subtype><visible>0</visible>
                <beginText>hidden</beginText></HairPin></Spanner>
                <Rest><durationType>half</durationType></Rest>
                <Spanner type="HairPin"><prev/></Spanner><Spanner type="HairPin"><prev/></Spanner>
                <Spanner type="HairPin"><HairPin><subtype>3</subtype><lineStyle>solid</lineStyle></HairPin></Spanner>
                <Rest><durationType>quarter</durationType></Rest><Spanner type="HairPin"><prev/></Spanner>
                </voice><voice>
                <Spanner type="HairPin"><HairPin><subtype>1</subtype></HairPin></Spanner>
                <Rest><durationType>quarter</durationType></Rest><Spanner type="HairPin"><prev/></Spanner>
                </voice></Measure></Staff></Score></museScore>""");
        var all = score.staves().get(0).get(0).directions();
        var ink = new ArrayList<Ink>();
        var marks = new Expressions();
        for (var d : all) marks.add(d, 8 + d.time().numerator() * 20.0 / d.time().denominator());
        marks.finish(ink, 0, 0, 90, 20, 4, 70);
        var words = ink.stream().filter(Label.class::isInstance).map(Label.class::cast).toList();
        require(words.stream().map(Label::value).toList().equals(List.of("cresc.", "fine", "dim.")));
        require(words.stream().allMatch(l -> l.style().italic()));
        var lines = ink.stream().filter(ExtensionLine.class::isInstance).map(ExtensionLine.class::cast).toList();
        require(lines.size() == 2 && !lines.get(0).below() && !lines.get(0).line().stroke().solid());
        require(lines.get(1).below() && lines.get(1).line().stroke().solid());
        require(ink.stream().anyMatch(op -> op instanceof Hairpin pin && pin.endX() == 28));
        require(!marks.continues());

        // Incoming end in voice one is parsed before the source in voice two.
        var reversed = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                <Rest><durationType>half</durationType></Rest>
                <Spanner type="HairPin"><prev><location><voices>1</voices><fractions>-1/2</fractions>
                </location></prev></Spanner>
                <Rest><durationType>quarter</durationType></Rest>
                </voice><voice>
                <Spanner type="HairPin"><HairPin><subtype>2</subtype><beginText>more</beginText></HairPin>
                <next><location><voices>-1</voices><fractions>1/2</fractions></location></next></Spanner>
                <Rest><durationType>half</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>""");
        ink.clear();
        for (var d : reversed.staves().get(0).get(0).directions())
            marks.add(d, 8 + d.time().numerator() * 20.0 / d.time().denominator());
        marks.finish(ink, 0, 0, 90, 20, 4, 70);
        require(ink.stream().anyMatch(op -> op instanceof ExtensionLine line && line.endX() == 48));
        require(ink.stream().anyMatch(op -> op instanceof Label label && label.value().equals("more")));
        require(!marks.continues());
    }

    private static void split(Direction start, Direction end, boolean growing, double continued) {
        var marks = new Expressions();
        var ink = new ArrayList<Ink>();
        marks.add(start, 10);
        marks.finish(ink, 0, 0, 40, 20, 4, 60);
        marks.add(end, 30);
        marks.finish(ink, 0, 0, 40, 20, 4, 60);
        StaffShift.move(ink, new ArrayList<>(), 3);
        var first = (Hairpin) ink.get(0);
        var last = (Hairpin) ink.get(1);
        require(first.niente() == growing && last.niente() != growing);
        require((growing ? last.leftGap() : first.rightGap()) == continued);
        require(first.stroke().equals(last.stroke()) && first.stroke().equals(start.wedge().stroke()));
        require(first.width() == start.wedge().width() && last.width() == first.width());
    }

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Hairpin styling");
    }
}
