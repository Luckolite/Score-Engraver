package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

final class WedgeTest {
    private static void coloredWedge() throws Exception {
        String rest = "<note><rest/><duration>1</duration><type>quarter</type></note>";
        var score = TestScores.parse("<measure><direction><direction-type><dynamics color='#AA0033'><f/>"
                + "</dynamics></direction-type></direction><direction><direction-type>"
                + "<wedge type='crescendo' color='#800000FF'/></direction-type></direction>" + rest
                + "</measure><measure><print new-system='yes'/>" + rest
                + "<direction><direction-type><wedge type='stop'/></direction-type></direction>" + rest + "</measure>");
        var scene = Layout.engrave(score, 90);
        var wedges = Scene.leaves(scene.ink()).filter(Hairpin.class::isInstance).map(Hairpin.class::cast).toList();
        require(wedges.size() == 2 && wedges.stream().allMatch(w -> w.argb() == 0x800000ff));
        String svg = Svg.render(scene, new byte[0]);
        require(svg.contains("fill='#0000ff'") && svg.contains("fill='#aa0033'")
                && svg.contains("&#" + DynamicGlyph.find("f").code + ";"));
    }

    static void run() throws Exception {
        coloredWedge();
        authoredPositions();
        measuredSkyline();
        nativeSegmentPositions();
        nativeWedgeStylePositions();
        continuations();
        nativeLines();
        wavy();
        inheritedStyle();
        dynamicSpacing();
        authoredDynamicPositions();
        dynamicSizes();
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

    private static void measuredSkyline() throws Exception {
        for (String type : List.of("crescendo", "diminuendo")) {
            var score = TestScores.parse("""
                    <measure><direction placement="below"><direction-type><wedge type="%s" spread="36"/>
                    </direction-type></direction><note><rest/><duration>1</duration><type>quarter</type></note>
                    <direction placement="below"><direction-type><wedge type="stop" spread="36"/>
                    </direction-type></direction></measure>
                    """.formatted(type));
            var directions = score.staves().get(0).get(0).directions();
            var marks = new Expressions();
            marks.add(directions.get(0), 20);
            marks.add(directions.get(1), 40);
            var ink = new ArrayList<Ink>();
            var extent = marks.finish(ink, 0, 8, 50, 20, 4, 60, 50, 1, false, 7, true);
            var wedge = ink.stream().filter(Hairpin.class::isInstance).map(Hairpin.class::cast).findFirst().orElseThrow();
            double left = extent.skyline().lower(wedge.x() + .4, wedge.x() + .6);
            double right = extent.skyline().lower(wedge.endX() - .6, wedge.endX() - .4);
            require(type.equals("crescendo") ? right - left > 1.4 : left - right > 1.4);
            require(Math.max(left, right) < wedge.y() + Math.max(wedge.leftGap(), wedge.rightGap()) + .2);
        }
    }

    private static void authoredPositions() throws Exception {
        var score = TestScores.parse("""
                <measure><direction placement="below"><direction-type>
                  <wedge type="crescendo" default-x="20" relative-x="10" default-y="-90" relative-y="-10"/>
                </direction-type></direction><note><rest/><duration>1</duration><type>quarter</type></note>
                <direction placement="below"><direction-type>
                  <wedge type="stop" default-x="80" relative-x="-10" default-y="-110"/>
                </direction-type></direction></measure>""");
        var directions = score.staves().get(0).get(0).directions();
        var marks = new Expressions();
        marks.addAtMeasure(directions.get(0), 20, 10);
        marks.addAtMeasure(directions.get(1), 40, 10);
        var ink = new ArrayList<Ink>();
        marks.finish(ink, 0, 8, 50, 20, 4, 60);
        var wedge = ink.stream().filter(Hairpin.class::isInstance).map(Hairpin.class::cast).findFirst().orElseThrow();
        require(wedge.x() == 13 && wedge.endX() == 17 && wedge.y() == 30 && wedge.endY() == 31);
        var moved = (Hairpin) StaffShift.shift(wedge, 2, 3);
        require(moved.x() == 15 && moved.endX() == 19 && moved.y() == 33 && moved.endY() == 34);
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                  <Spanner type="HairPin"><HairPin><subtype>0</subtype><offset x="1.5" y="2"/></HairPin></Spanner>
                  <Rest><durationType>quarter</durationType></Rest><Spanner type="HairPin"><prev/></Spanner>
                </voice></Measure></Staff></Score></museScore>""");
        var nativeMarks = nativeScore.staves().get(0).get(0).directions();
        require(nativeMarks.get(0).placement().x() == 1.5 && nativeMarks.get(0).placement().y() == 2);
    }

    private static void nativeSegmentPositions() throws Exception {
        var nativeScore = TestScores.nativeScore("""
                <museScore version="4.70"><Score><Staff><Measure><voice>
                  <Spanner type="HairPin"><HairPin><subtype>0</subtype><direction>down</direction>
                    <Segment><subtype>1</subtype><offset x="1.5" y="-2"/><off2 x="-1" y="3"/><autoplace>0</autoplace></Segment>
                    <Segment><subtype>3</subtype><offset x="-1" y="5"/><off2 x="2" y="0"/></Segment>
                  </HairPin></Spanner>
                  <Rest><durationType>quarter</durationType></Rest><Spanner type="HairPin"><prev/></Spanner>
                </voice></Measure></Staff></Score></museScore>""");
        var directions = nativeScore.staves().get(0).get(0).directions();
        require(directions.get(0).wedge().nativePlacement().segments().size() == 2);
        var marks = new Expressions();
        marks.addAtMeasure(directions.get(0), 20, 10);
        var ink = new ArrayList<Ink>();
        marks.finish(ink, 0, 8, 50, 20, 4, 60);
        var first = ink.stream().filter(Hairpin.class::isInstance).map(Hairpin.class::cast).findFirst().orElseThrow();
        require(first.x() == 21.5 && first.endX() == 50.5 && first.y() == 22 && first.endY() == 22);
        ink.clear();
        marks.addAtMeasure(directions.get(1), 40, 10);
        marks.finish(ink, 0, 8, 50, 20, 4, 60);
        var last = ink.stream().filter(Hairpin.class::isInstance).map(Hairpin.class::cast).findFirst().orElseThrow();
        require(last.x() == 7 && last.endX() == 41 && last.y() == 29 && last.endY() == 29);
    }

    private static void nativeWedgeStylePositions() throws Exception {
        String scoreXml = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score>
                %s<Staff><Measure><voice>
                <Spanner type="HairPin"><HairPin><subtype>0</subtype><direction>down</direction>
                  <Segment><subtype>0</subtype><off2 x="-1" y="3"/></Segment>
                </HairPin></Spanner><Rest><durationType>quarter</durationType></Rest>
                <Spanner type="HairPin"><prev/></Spanner>
                </voice></Measure></Staff></Score></museScore>""";
        for (boolean authored : new boolean[]{false, true}) {
            var score = TestScores.nativeScore(scoreXml.formatted(authored
                    ? "<Style><hairpinPosBelow x='1.5' y='5'/></Style>" : ""));
            var directions = score.staves().get(0).get(0).directions();
            require(directions.get(0).wedge().width() == .12 && directions.get(0).wedge().height() == 1.15);
            var marks = new Expressions();
            marks.addAtMeasure(directions.get(0), 20, 10);
            marks.addAtMeasure(directions.get(1), 40, 10);
            var ink = new ArrayList<Ink>();
            marks.finish(ink, 0, 8, 50, 20, 4, 60);
            var wedge = ink.stream().filter(Hairpin.class::isInstance).map(Hairpin.class::cast).findFirst().orElseThrow();
            require(wedge.x() == (authored ? 21.5 : 20) && wedge.endX() == (authored ? 40.5 : 39));
            if (authored) require(wedge.y() == 29 && wedge.endY() == 29);
        }
    }

    private static void continuations() throws Exception {
        String start = "<direction placement='below'><direction-type><wedge type='crescendo' color='#AA3300' "
                + "line-type='dashed' dash-length='8'/></direction-type></direction>";
        String continued = "<direction placement='below'><direction-type><wedge type='continue' spread='8' "
                + "color='#0033CC' relative-x='5' default-y='-100'/></direction-type></direction>";
        String stop = "<direction><direction-type><wedge type='stop' spread='20'/></direction-type></direction>";
        String note = "<note><rest/><duration>1</duration><type>quarter</type></note>";
        var split = TestScores.parse("<measure>" + start + note + "</measure><measure><print new-system='yes'/>"
                + continued + note + stop + "</measure>");
        var fragments = Scene.leaves(Layout.engrave(split, 90).ink()).filter(Hairpin.class::isInstance)
                .map(Hairpin.class::cast).toList();
        require(fragments.size() == 2 && fragments.get(0).argb() == 0xffaa3300 && fragments.get(1).argb() == 0xff0033cc);
        require(fragments.get(1).leftGap() == .4 && fragments.get(1).rightGap() == 1
                && fragments.get(1).stroke().ink() == .8 && fragments.get(1).stroke().gap() == StrokePattern.DASHED.gap());
        var segmented = TestScores.parse("<measure>" + start + note + continued + note + stop + "</measure>");
        fragments = Scene.leaves(Layout.engrave(segmented, 90).ink()).filter(Hairpin.class::isInstance)
                .map(Hairpin.class::cast).toList();
        require(fragments.size() == 2 && fragments.get(0).rightGap() == .4 && fragments.get(1).leftGap() == .4);
        require(Math.abs(fragments.get(0).endX() - fragments.get(1).x()) < 1e-8
                && Math.abs(fragments.get(0).endY() - fragments.get(1).y()) < 1e-8);
        require(fragments.get(0).argb() == 0xffaa3300 && fragments.get(1).argb() == 0xff0033cc);
    }

    private static void authoredDynamicPositions() throws Exception {
        var xml = TestScores.parse("""
                <measure><direction placement="below"><direction-type>
                <dynamics default-x="30" default-y="-90" relative-x="5" halign="left"><f/></dynamics>
                </direction-type></direction><note><rest/><duration>1</duration><type>quarter</type></note></measure>""");
        var xmlDirection = xml.staves().get(0).get(0).directions().get(0);
        var label = dynamicLabel(xmlDirection);
        double inset = DynamicGlyph.measure("f").inset();
        require(label.x() == 13.5 + inset && label.y() == 29);
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Style><dynamicsPosBelow x="2" y="5"/></Style><Staff><Measure><voice>
                <Dynamic><subtype>f</subtype><direction>down</direction><color r="0" g="128" b="0"/></Dynamic>
                <Rest><durationType>quarter</durationType></Rest>
                <Dynamic><subtype>f</subtype><direction>down</direction><offset x="-1" y="0"/><autoplace>0</autoplace></Dynamic>
                <Rest><durationType>quarter</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>""");
        var directions = nativeScore.staves().get(0).get(0).directions();
        label = dynamicLabel(directions.get(0));
        var other = dynamicLabel(directions.get(1));
        require(Math.abs(label.x() - other.x() - 3) < 1e-8 && label.y() == 29 && other.y() == 24);
        require(label.style().argb() == 0xff008000 && !directions.get(1).placement().automatic());
    }

    private static void dynamicSizes() throws Exception {
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Style><dynamicsSize>1.5</dynamicsSize></Style>
                <Staff><Measure><voice><Dynamic><subtype>f</subtype></Dynamic>
                <Rest><durationType>quarter</durationType></Rest></voice></Measure></Staff></Score></museScore>""");
        var direction = nativeScore.staves().get(0).get(0).directions().get(0);
        require(Math.abs(DynamicGlyph.scale(direction.style()) - 1.5) < 1e-8);
        String svg = Svg.render(Layout.engrave(nativeScore, 90), new byte[0]);
        require(svg.contains("font-size='6.0'") && svg.contains("&#" + DynamicGlyph.F.code + ";"));
        var xmlScore = TestScores.parse("""
                <measure><direction><direction-type><dynamics font-size="large" enclosure="rectangle">
                <f/></dynamics></direction-type></direction><note><rest/><duration>1</duration><type>quarter</type></note></measure>""");
        direction = xmlScore.staves().get(0).get(0).directions().get(0);
        require(Math.abs(DynamicGlyph.scale(direction.style()) - 1.2) < 1e-8);
        var metrics = DynamicGlyph.measure(direction.value(), direction.style());
        require(Math.abs(metrics.width() - DynamicGlyph.F.width() * 1.2) < 1e-8);
    }

    private static Label dynamicLabel(Direction direction) {
        var marks = new Expressions();
        var ink = new ArrayList<Ink>();
        marks.addAtMeasure(direction, 20, 10);
        marks.finish(ink, 0, 8, 50, 20, 4, 60);
        return ink.stream().filter(Label.class::isInstance).map(Label.class::cast).findFirst().orElseThrow();
    }

    private static void dynamicSpacing() throws Exception {
        var score = TestScores.nativeScore("""
                <museScore><Score><Style>
                <autoplaceHairpinDynamicsDistance>0.5</autoplaceHairpinDynamicsDistance>
                <dynamicsPlacement>0</dynamicsPlacement><dynamicsFrameType>2</dynamicsFrameType>
                <dynamicsFramePadding>0.28</dynamicsFramePadding>
                </Style><Staff><Measure><voice>
                <Dynamic><subtype>mf</subtype></Dynamic>
                <Spanner type="HairPin"><HairPin><subtype>1</subtype></HairPin></Spanner>
                <Rest><durationType>quarter</durationType></Rest>
                <Spanner type="HairPin"><prev/></Spanner>
                <Dynamic><subtype>p</subtype><direction>down</direction><frameType>0</frameType></Dynamic>
                </voice></Measure></Staff></Score></museScore>""");
        var directions = score.staves().get(0).get(0).directions();
        var inherited = directions.get(0);
        var override = directions.get(3);
        require(!inherited.below() && inherited.style().enclosure().shape() == Enclosure.Shape.CIRCLE
                && inherited.style().enclosure().padding() == .28);
        require(override.below() && !override.style().enclosure().visible());
        var joined = TestScores.parse("""
                <measure><attributes><staves>2</staves></attributes>
                <note><rest/><duration>1</duration><type>quarter</type></note></measure>
                <measure><note><rest/><duration>1</duration><type>quarter</type></note></measure>""");
        for (var rule : List.of(Form.Rule.NONE, Form.Rule.SINGLE, Form.Rule.DOUBLE, Form.Rule.FINAL)) {
            var form = new Form(java.util.Map.of(1, rule), java.util.Set.of(), List.of());
            var bars = new Barlines(form, 0, 2, 0, false);
            bars.set(1, 30, Signatures.Boundary.EMPTY);
            var marks = new Expressions();
            var ink = new ArrayList<Ink>();
            marks.add(new Direction(Time.ZERO, Mark.DYNAMIC, "mf", true), 9);
            marks.add(directions.get(1), 9);
            marks.add(directions.get(2), 31.6);
            bars.direction(marks, new Direction(Time.ZERO, Mark.DYNAMIC, "p", true), 31.6, 30, 1, 0, joined, 1);
            marks.finish(ink, 0, 0, 50, 20, 4, 60);
            var pin = ink.stream().filter(Hairpin.class::isInstance).map(Hairpin.class::cast).findFirst().orElseThrow();
            require(Math.abs(pin.x() - (9 + DynamicGlyph.MF.width() / 2 + .5)) < .001);
            if (rule == Form.Rule.NONE)
                require(Math.abs(pin.endX() - (31.6 - DynamicGlyph.P.width() / 2 - .5)) < .001);
            else require(pin.endX() < 30 - Barlines.closing(form, 1));
        }
    }

    private static void inheritedStyle() throws Exception {
        var score = TestScores.nativeScore("""
                <museScore><Score><Style>
                <hairpinHeight>1.15</hairpinHeight><hairpinContHeight>0.4</hairpinContHeight>
                <hairpinLineWidth>0.12</hairpinLineWidth><hairpinPlacement>0</hairpinPlacement>
                <hairpinLineStyle>dashed</hairpinLineStyle><hairpinDashLineLen>3</hairpinDashLineLen>
                <hairpinLineLineStyle>dotted</hairpinLineLineStyle><hairpinFontSize>11</hairpinFontSize>
                <hairpinDecrescText>decresc.</hairpinDecrescText><hairpinDecrescContText>(less)</hairpinDecrescContText>
                </Style><Staff><Measure><voice>
                <Spanner type="HairPin"><HairPin><subtype>1</subtype></HairPin></Spanner>
                <Rest><durationType>quarter</durationType></Rest><Spanner type="HairPin"><prev/></Spanner>
                <Spanner type="HairPin"><HairPin><subtype>3</subtype></HairPin></Spanner>
                <Rest><durationType>quarter</durationType></Rest><Spanner type="HairPin"><prev/></Spanner>
                <Spanner type="HairPin"><HairPin><subtype>0</subtype><direction>down</direction>
                <hairpinHeight>2.4</hairpinHeight><lineWidth>0.21</lineWidth><lineStyle>solid</lineStyle>
                </HairPin></Spanner>
                <Rest><durationType>quarter</durationType></Rest><Spanner type="HairPin"><prev/></Spanner>
                </voice></Measure></Staff></Score></museScore>""");
        var list = score.staves().get(0).get(0).directions();
        var pin = list.get(0).wedge();
        require(!list.get(0).below() && pin.height() == 1.15 && pin.continuation() == .4);
        require(pin.width() == .12 && pin.stroke().ink() == .36);
        var line = list.get(2);
        require(line.value().equals("decresc.") && line.style().size() == 2.2 && !line.below());
        require(line.extension().text().continuation().value().equals("(less)"));
        require(line.extension().line().stroke().gap() == .24);
        var local = list.get(4);
        require(local.below() && local.wedge().height() == 2.4 && local.wedge().width() == .21);
        require(local.wedge().stroke().solid() && local.wedge().continuation() == .4);
    }

    private static void wavy() throws Exception {
        var score = TestScores.parse("""
                <measure>
                <direction><direction-type><wedge type="diminuendo" line-type="wavy"/></direction-type></direction>
                <note><rest/><duration>1</duration><type>quarter</type></note>
                <direction><direction-type><wedge type="stop" niente="yes"/></direction-type></direction>
                <note><rest/><duration>1</duration><type>quarter</type></note>
                </measure>""");
        var marks = score.staves().get(0).get(0).directions();
        require(marks.get(0).wedge().wavy());
        split(marks.get(0), marks.get(1), false, .25);
        String svg = Svg.render(Layout.engrave(score, 90), new byte[0]);
        require(svg.split("HairpinWave").length == 3 && svg.contains("&#" + 0xe541 + ";"));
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
        var words = Scene.leaves(ink).filter(Label.class::isInstance).map(Label.class::cast).toList();
        require(words.stream().map(Label::value).toList().equals(List.of("cresc.", "fine", "dim.")));
        require(words.stream().allMatch(l -> l.style().italic()));
        var lines = Scene.leaves(ink).filter(ExtensionLine.class::isInstance).map(ExtensionLine.class::cast).toList();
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
        require(Scene.leaves(ink).anyMatch(op -> op instanceof ExtensionLine line && line.endX() == 48));
        require(Scene.leaves(ink).anyMatch(op -> op instanceof Label label && label.value().equals("more")));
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
        require(first.wavy() == start.wedge().wavy() && last.wavy() == first.wavy());
    }

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Hairpin styling");
    }
}
