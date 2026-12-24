package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

final class CurveLayoutTest {
    static void run() throws Exception {
        xmlCurveCoordinates();
        controlOnlySlurAttachment();
        curveAppearance();
        nativeWeights();
        manualPlacement();
        tieClearance();
        automaticTieSides();
        partialChordTieSides();
        balancedStemDirections();
        tieStemSwitches();
        tiesFollowAdjacentAttacksAcrossVoiceChanges();
        slurClearance();
        overlappingSlurs();
        graceSlurDirection();
        mixedStemSlurs();
        voiceSlurSides();
        documentDisjointCrossVoiceSlurs();
        phraseHeight();
        longStemSidePhrase();
        tallHeadClearance();
    }

    private static void tiesFollowAdjacentAttacksAcrossVoiceChanges() throws Exception {
        String note = "<note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration>"
                + "<voice>%s</voice><type>quarter</type><notations><tied type='%s'/></notations></note>";
        String rest = "<note><rest/><duration>1</duration><type>quarter</type></note>";
        var scene = Layout.engrave(parse("<measure>" + note.formatted("1", "start")
                + note.formatted("2", "stop") + note.formatted("1", "start") + rest
                + note.formatted("1", "stop") + "</measure>"), 90);
        long ties = Scene.leaves(scene.ink()).filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).filter(c -> c.kind() == CurveKind.TIE).count();
        check(ties == 1, "a tie follows an adjacent voice change, not a later unrelated stop");
        String backup = "<backup><duration>1</duration></backup>";
        scene = Layout.engrave(parse("<measure>" + note.formatted("1", "start") + backup
                + note.formatted("2", "start") + note.formatted("3", "stop") + "</measure>"), 90);
        ties = Scene.leaves(scene.ink()).filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).filter(c -> c.kind() == CurveKind.TIE).count();
        check(ties == 0, "ambiguous same-pitch voices do not create speculative ties");
        scene = Layout.engrave(parse("<measure>" + note.formatted("1", "start")
                + note.formatted("2", "stop") + "</measure>"), 90);
        ties = Scene.leaves(scene.ink()).filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).filter(c -> c.kind() == CurveKind.TIE).count();
        check(ties == 1, "a final-measure cross-voice tie is not treated as an open release");
    }
    private static void controlOnlySlurAttachment() throws Exception {
        String mixed = """
                <measure><note><pitch><step>F</step><octave>5</octave></pitch><duration>1</duration>
                <type>quarter</type><stem>down</stem><notations><slur type='start' bezier-x='28' bezier-y='22'/></notations></note>
                <note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration><type>quarter</type><stem>up</stem></note>
                <note><pitch><step>B</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type><stem>up</stem></note>
                <note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration>
                <type>quarter</type><stem>up</stem><notations><slur type='stop' bezier-x='-25' bezier-y='22'/></notations></note></measure>
                """;
        var scene = Layout.engrave(parse(mixed), 100);
        var slur = scene.ink().stream().filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast).findFirst().orElseThrow();
        var anchors = scene.anchors();
        check(slur.y() < anchors.get(0).y() && slur.endY() < anchors.get(3).y(),
                "matching positive MusicXML cubic handles attach on the upper side of mixed stems");
        check(Math.abs(slur.leftY() - slur.y() + 2.2) < .01 && Math.abs(slur.rightY() - slur.endY() + 2.2) < .01,
                "control-only slurs retain the written handle height");

        for (int side : new int[]{-1, 1}) {
            String stem = side > 0 ? "down" : "up";
            String xml = "<measure><note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration><type>quarter</type><stem>"+stem
                    + "</stem><notations><slur type='start' bezier-x='18' bezier-y='"+(side*14)+"'/></notations></note>"
                    + "<note><pitch><step>D</step><octave>5</octave></pitch><duration>1</duration><type>quarter</type><stem>"+stem
                    + "</stem><notations><tied type='start'/></notations></note>"
                    + "<note><pitch><step>D</step><octave>5</octave></pitch><duration>1</duration><type>quarter</type><stem>"+stem
                    + "</stem><notations><slur type='stop' bezier-x='-18' bezier-y='"+(side*12)+"'/><tied type='stop'/></notations></note></measure>";
            var curves = Layout.engrave(parse(xml), 48).ink().stream().filter(Scene.Curve.class::isInstance)
                    .map(Scene.Curve.class::cast).toList();
            Scene.Curve phrase = curves.stream().filter(c -> c.kind() == CurveKind.SLUR).findFirst().orElseThrow();
            Scene.Curve tie = curves.stream().filter(c -> c.kind() == CurveKind.TIE).findFirst().orElseThrow();
            check(!CurveGeometry.overlaps(List.of(tie), phrase, .075), "control-only phrase clears an adjacent tie on either side");
            check(Math.abs(phrase.leftY() - phrase.y() + side * 1.4) < .01
                            && Math.abs(phrase.rightY() - phrase.endY() + side * 1.2) < .01,
                    "move free head attachments without changing written cubic handles");
        }
    }

    private static void overlappingSlurs() throws Exception {
        var a = new Scene.Anchor(0, 0, 0, 1, 2, 0, 1, -1);
        var b = new Scene.Anchor(0, 0, 1, 8, 2, 0, 8, -1);
        var c = new Scene.Anchor(0, 0, 2, 2, 2, 0, 2, -1);
        var d = new Scene.Anchor(0, 0, 3, 9, 2, 0, 9, -1);
        var empty = new Curves.SystemLine(0, 10, 0, List.of(a, b, c, d), List.of());
        var prior = SlurFit.fit(empty, a, b, 1, false, false);
        var line = new Curves.SystemLine(0, 10, 0, empty.notes(), List.of(prior));
        var unplaced = SlurFit.fit(line, c, d, 1, false, false, true);
        check(!CurveGeometry.overlaps(List.of(prior), unplaced),
                "independent automatic phrases use separate sides when their outlines would touch");

        String xml = """
                <measure>
                  <note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration>
                    <type>quarter</type><stem>down</stem><notations><slur type="start"/></notations></note>
                  <note><pitch><step>D</step><octave>5</octave></pitch><duration>1</duration>
                    <type>quarter</type><stem>down</stem><notations><tied type="start"/></notations></note>
                  <note><pitch><step>D</step><octave>5</octave></pitch><duration>1</duration>
                    <type>quarter</type><stem>down</stem><notations><slur type="stop"/><tied type="stop"/></notations></note>
                </measure>
                """;
        var curves = Layout.engrave(parse(xml), 100).ink().stream().filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).toList();
        check(curves.size() == 2 && !CurveGeometry.overlaps(List.of(curves.get(0)), curves.get(1)),
                "a phrase clears a tie that arrives at the same final head");
    }

    private static void curveAppearance() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration>"
                + "<type>whole</type><notations>%s</notations></note>";
        var score = parse("<measure>"
                + note.formatted("<slur type='start' number='1' color='#C32148'/>"
                        + "<slur type='start' number='2' print-object='no'/>"
                        + "<tied type='start' color='#800000FF'/>")
                + "</measure><measure><print new-system='yes'/>"
                + note.formatted("<slur type='stop' number='1'/><slur type='stop' number='2'/><tied type='stop'/>")
                + "</measure>");
        var pages = Layout.pages(score, score.paper());
        var curves = pages.stream().flatMap(page -> Scene.leaves(page.scene().ink()))
                .filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast).toList();
        check(curves.stream().filter(c -> c.kind() == CurveKind.SLUR).count() == 2
                && curves.stream().filter(c -> c.kind() == CurveKind.SLUR).allMatch(c -> c.argb() == 0xffc32148),
                "Slur color across systems and hidden slur");
        check(curves.stream().filter(c -> c.kind() == CurveKind.TIE).count() == 2
                && curves.stream().filter(c -> c.kind() == CurveKind.TIE).allMatch(c -> c.argb() == 0x800000ff),
                "Tie color across systems");

        String nativeXml = """
                <museScore><Score><Staff id="1"><Measure><voice><Chord><durationType>half</durationType>
                <Spanner type="Slur"><Slur><lineType>2</lineType><color r="17" g="136" b="0"/>%s</Slur>
                <next><location><fractions>1/2</fractions></location></next></Spanner>
                <Note><pitch>62</pitch></Note></Chord><Chord><durationType>half</durationType>
                <Spanner type="Slur"><prev><location><fractions>-1/2</fractions></location></prev></Spanner>
                <Note><pitch>65</pitch></Note></Chord></voice></Measure></Staff></Score></museScore>
                """;
        var scene = Layout.engrave(nativeScore(nativeXml.formatted("")), 90);
        var nativeCurve = Scene.leaves(scene.ink()).filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).findFirst().orElseThrow();
        check(nativeCurve.argb() == 0xff118800 && !nativeCurve.stroke().solid(), "Native colored dashed slur");
        String svg = Svg.render(scene, new byte[0]);
        check(svg.contains("fill='#118800'") && svg.contains("stroke-dasharray"), "SVG colored dashed curve");
        var hidden = Layout.engrave(nativeScore(nativeXml.formatted("<visible>0</visible>")), 90);
        check(Scene.leaves(hidden.ink()).noneMatch(Scene.Curve.class::isInstance), "Native hidden slur");
    }

    private static void tallHeadClearance() throws Exception {
        for (String side : List.of("above", "below")) {
            int sign = side.equals("above") ? -1 : 1;
            String stem = sign < 0 ? "down" : "up";
            for (String shape : List.of("noteheadRoundBlackLarge", "noteheadLargeArrowUpBlack",
                    "noteheadLargeArrowDownBlack", "noteheadSlashHorizontalEnds", "noteheadHeavyXHat")) {
                String outer = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                        + "<type>quarter</type><stem>" + stem + "</stem>";
                String center = "<note><pitch><step>C</step><octave>" + (sign < 0 ? "5" : "4")
                        + "</octave></pitch><duration>1</duration><type>quarter</type><stem>" + stem
                        + "</stem><notehead smufl='" + shape + "'>other</notehead></note>";
                var score = parse("<measure>" + outer + "<notations><slur type='start' placement='" + side
                        + "'/></notations></note>" + center + outer
                        + "<notations><slur type='stop'/></notations></note></measure>");
                var scene = Layout.engrave(score, 90);
                var curve = scene.ink().stream().filter(op -> op instanceof Scene.Curve c && c.kind() == CurveKind.SLUR)
                        .map(Scene.Curve.class::cast).findFirst().orElseThrow();
                var note = scene.anchors().get(1);
                double reach = Notehead.verticalReach(Notehead.parse(shape).glyph(4), sign);
                check(sign * (curve.yAtX(note.headX()) - note.y()) >= reach + .15,
                        "Slur clearance around tall notehead " + shape + " " + side);
            }
        }
    }

    private static void nativeWeights() throws Exception {
        String xml = """
                <museScore><Score><Style><slurEndWidth>0.08</slurEndWidth>
                <slurMidWidth>0.3</slurMidWidth><slurDottedWidth>0.15</slurDottedWidth></Style>
                <Staff id="1"><Measure><voice><Chord><durationType>half</durationType>
                <Spanner type="Slur"><Slur><lineType>%d</lineType></Slur>
                <next><location><fractions>1/2</fractions></location></next></Spanner>
                <Note><pitch>62</pitch></Note></Chord><Chord><durationType>half</durationType>
                <Spanner type="Slur"><prev><location><fractions>-1/2</fractions></location></prev></Spanner>
                <Note><pitch>65</pitch></Note></Chord></voice></Measure></Staff></Score></museScore>
                """;
        for (int type = 0; type <= 3; type++) {
            var score = nativeScore(xml.formatted(type)).withLastSystemFillLimit(0);
            var arc = Layout.pages(score, 84, 120).get(0).scene().ink().stream()
                    .filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast).findFirst().orElseThrow();
            check(arc.strokeWidth() == (type == 0 ? .08 : .15), "native slur stroke width");
            if (type == 0) check(Math.abs(arc.thickness() - .44) < 1e-6, "native slur spread");
            else {
                double gap = switch (type) { case 1 -> .3; case 2 -> .45; default -> .9; };
                check(Math.abs(arc.stroke().gap() - gap) < 1e-6, "native slur dash spacing");
            }
        }
    }

    private static void xmlCurveCoordinates() throws Exception {
        String note = "<note><pitch><step>%s</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>quarter</type>%s</note>";
        String start = "<notations><slur type='start' orientation='over' default-x='12' default-y='-5'"
                + " relative-x='2' relative-y='3' bezier-x='65' bezier-y='40'/></notations>";
        String stop = "<notations><slur type='stop' default-x='0' default-y='12'"
                + " bezier-x='-55' bezier-y='35'/></notations>";
        var score = parse("<measure>" + note.formatted("E", start) + note.formatted("F", "")
                + note.formatted("G", "") + note.formatted("A", stop) + "</measure>");
        var scene = Layout.engrave(score.withLastSystemFillLimit(0), 110);
        var curve = scene.ink().stream().filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast)
                .findFirst().orElseThrow();
        var a = scene.anchors().get(0);
        var b = scene.anchors().get(3);
        double radius = Notehead.NORMAL.printedRadius(4);
        check(Math.abs(curve.x() - (a.headX() - radius + 1.4)) < 1e-7
                && Math.abs(curve.y() - (a.top() + .2)) < 1e-7
                && Math.abs(curve.endX() - (b.headX() - radius)) < 1e-7
                && Math.abs(curve.endY() - (b.top() - 1.2)) < 1e-7,
                "MusicXML default and relative slur coordinates");
        check(Math.abs(curve.arm() - 6.5) < 1e-7 && Math.abs(curve.rightArm() - 5.5) < 1e-7
                && Math.abs(curve.leftY() - curve.y() + 4) < 1e-7
                && Math.abs(curve.rightY() - curve.endY() + 3.5) < 1e-7,
                "MusicXML independent controls relative to the tips");
        check(SlurAudit.clear(scene), "authored MusicXML slur clears notes and stems");
        String first = "<notations><slur type='start' orientation='over' line-type='dashed' bezier-x='35' bezier-y='35'/></notations>";
        String waypoint = "<notations><slur type='continue' default-x='6.4' default-y='15'"
                + " bezier-x='-30' bezier-y='10' bezier-x2='45' bezier-y2='20'/></notations>";
        String last = "<notations><slur type='stop' bezier-x='-35' bezier-y='35'/></notations>";
        var multi = parse("<measure>" + note.formatted("E", first) + note.formatted("F", "")
                + note.formatted("G", waypoint) + note.formatted("A", last) + "</measure>");
        var connected = Layout.engrave(multi.withLastSystemFillLimit(0), 110);
        var segments = connected.ink().stream().filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).toList();
        check(segments.size() == 2 && Math.abs(segments.get(0).endX() - segments.get(1).x()) < 1e-7
                && Math.abs(segments.get(0).endY() - segments.get(1).y()) < 1e-7,
                "explicit continue joins two cubic segments at the same point");
        check(!segments.get(0).stroke().solid() && segments.get(0).stroke().equals(segments.get(1).stroke())
                && Math.abs(segments.get(0).rightY() - segments.get(0).endY() + 1) < 1e-7
                && Math.abs(segments.get(1).leftY() - segments.get(1).y() + 2) < 1e-7,
                "continue inherits stroke and reads both control handles");
        String tieStart = "<notations><tied type='start' orientation='under' bezier-x='20' bezier-y='-8'/></notations>";
        String tieEnd = "<notations><tied type='stop' bezier-x='-20' bezier-y='-9'/></notations>";
        var tied = Layout.engrave(parse("<measure>" + note.formatted("E", tieStart) + note.formatted("E", tieEnd)
                + note.formatted("F", "") + note.formatted("G", "") + "</measure>"), 110);
        var tie = tied.ink().stream().filter(op -> op instanceof Scene.Curve c && c.kind() == CurveKind.TIE)
                .map(Scene.Curve.class::cast).findFirst().orElseThrow();
        check(Math.abs(tie.leftY() - tie.y() - .8) < 1e-7 && Math.abs(tie.rightY() - tie.endY() - .9) < 1e-7,
                "MusicXML tie controls remain independently editable");
        String timedStart = "<notations><slur type='start' orientation='over' bezier-offset='4' bezier-y='30'/></notations>";
        String timedStop = "<notations><slur type='stop' bezier-offset='-4' bezier-y='30'/></notations>";
        String timedXml = "<measure><attributes><divisions>4</divisions></attributes>"
                + (note.formatted("E", timedStart) + note.formatted("F", "") + note.formatted("G", "")
                + note.formatted("A", timedStop)).replace("<duration>1</duration>", "<duration>4</duration>") + "</measure>";
        var timed = Layout.engrave(parse(timedXml).withLastSystemFillLimit(0), 110);
        var timingCurve = timed.ink().stream().filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast)
                .findFirst().orElseThrow();
        var points = timed.anchors();
        check(Math.abs(timingCurve.arm() - (points.get(1).x() - points.get(0).x())) < 1e-7
                && Math.abs(timingCurve.rightArm() - (points.get(3).x() - points.get(2).x())) < 1e-7,
                "division-based handles follow printed rhythmic spacing");
        var precedence = Layout.engrave(parse(timedXml.replace("bezier-offset='4'", "bezier-offset='4' bezier-x='18'"))
                .withLastSystemFillLimit(0), 110);
        var explicit = precedence.ink().stream().filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).findFirst().orElseThrow();
        check(Math.abs(explicit.arm() - 1.8) < 1e-7, "explicit tenths take precedence over deprecated time offsets");

        String through = "<notations><slur type='start' placement='above' bezier-x='55' bezier-y='45'/></notations>";
        String boundary = "<notations><slur type='continue' default-y='18' bezier-x='-50' bezier-y='25'"
                + " bezier-x2='50' bezier-y2='25'/></notations>";
        String finalMark = "<notations><slur type='stop' bezier-x='-50' bezier-y='45'/></notations>";
        String across = "<measure>" + note.formatted("E", through) + note.formatted("F", "")
                + note.formatted("G", "") + note.formatted("A", "") + "</measure><measure><print new-system='yes'/>"
                + note.formatted("E", boundary) + note.formatted("F", "") + note.formatted("G", "")
                + note.formatted("A", finalMark) + "</measure>";
        var broken = Layout.engrave(parse(across).withLastSystemFillLimit(0), 110);
        var fragments = broken.ink().stream().filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast).toList();
        check(fragments.size() == 2 && Math.abs(fragments.get(0).rightY() - fragments.get(0).endY() + 2.5) < 1e-7
                && Math.abs(fragments.get(1).leftY() - fragments.get(1).y() + 2.5) < 1e-7,
                "system-boundary continue supplies incoming and outgoing handles without a short duplicate");
        check(SlurAudit.clear(broken), "explicit system continuation clears noteheads and stems");

        String cross = across.replace("<measure>", "<measure><attributes><staves>2</staves>"
                        + "<clef number='2'><sign>F</sign><line>4</line></clef></attributes>")
                .replace(note.formatted("E", through), note.formatted("E", through)
                        .replace("<octave>4</octave>", "<octave>3</octave>")
                        .replace("<notations>", "<staff>2</staff><notations>"))
                .replace(note.formatted("A", finalMark), note.formatted("A", finalMark)
                        .replace("<octave>4</octave>", "<octave>3</octave>")
                        .replace("<notations>", "<staff>2</staff><notations>")
                        .replace("bezier-x='-50' bezier-y='45'", "default-y='10' bezier-x='-30' bezier-y='120'"))
                .replace("<type>quarter</type>", "<type>quarter</type><stem>down</stem>");
        String defaults = "<defaults><appearance><line-width type='slur tip'>0.7</line-width>"
                + "<line-width type='slur middle'>3.4</line-width></appearance></defaults>";
        String styled = "<score-partwise>" + defaults + "<part>" + cross + "</part></score-partwise>";
        var crossScore = MusicXml.read(new ByteArrayInputStream(styled.getBytes(StandardCharsets.UTF_8)))
                .withLastSystemFillLimit(0);
        var crossBroken = Layout.pages(crossScore, crossScore.paper()).get(0).scene();
        var crossFragments = crossBroken.ink().stream().filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).toList();
        check(crossFragments.size() == 2 && SlurAudit.clear(crossBroken),
                "continuation across unequal staff positions and a system break");
        check(crossFragments.stream().allMatch(c -> Math.abs(c.strokeWidth() - .07) < 1e-6
                && Math.abs(c.strokeWidth() + .75 * c.thickness() - .34) < 1e-6),
                "MusicXML slur tip and middle widths survive system breaks and manual controls");
    }

    private static void manualPlacement() throws Exception {
        String music = """
                <museScore><Score><Staff id="1"><Measure><voice>
                  <Chord><durationType>quarter</durationType><StemDirection>up</StemDirection>
                    <offset x="0.5" y="-0.5"/><Stem><offset x="0.25" y="0.5"/></Stem>
                    <Note><pitch>64</pitch><tpc>18</tpc><%s x="1" y="2"/></Note>
                    <Note><pitch>71</pitch><tpc>19</tpc></Note>
                    <Arpeggio><%s x="3" y="-0.25"/></Arpeggio></Chord>
                  <Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (String tag : new String[]{"pos", "offset"}) {
            var root = Xml.parse(new ByteArrayInputStream(music.formatted(tag, tag).getBytes(StandardCharsets.UTF_8)));
            var score = MuseScore.read(root, null);
            var events = score.staves().get(0).get(0).events();
            check(events.get(0).step().equals(events.get(2).step()) && events.get(0).onset().equals(Time.ZERO),
                    "written pitch and onset independent of placement");
            var scene = Layout.engrave(score, 100);
            var low = scene.anchors().stream().filter(a -> a.index() == 0).findFirst().orElseThrow();
            var high = scene.anchors().stream().filter(a -> a.index() == 1).findFirst().orElseThrow();
            check(low.x() == high.x() && Math.abs(low.headX() - low.x() - 1.5) < 1e-6
                    && Math.abs(high.headX() - high.x() - .5) < 1e-6, "independent chord and head offsets");
            check(low.y() - low.top() == 5.5 && high.y() - high.top() == 1.5, "vertical offsets");
            check(scene.ink().stream().anyMatch(i -> i instanceof Scene.Line l && l.thickness() == .12
                    && Math.abs(l.x() - low.x() - .75 - Chord.STEM_OFFSET) < 1e-6 && l.y() - low.top() == 4), "independent stem");
            check(scene.ink().stream().anyMatch(i -> i instanceof Scene.Arpeggio a
                    && a.x() >= low.headX() + 1 && Math.abs(a.top() - high.y() + .87) < 1e-6), "displaced roll");
        }

        String voice = "<voice><Chord><durationType>quarter</durationType><offset x='%s'/>"
                + "<Note><pitch>%d</pitch><tpc>%d</tpc></Note></Chord></voice>";
        String duet = "<museScore><Score><Staff id='1'><Measure>" + voice.formatted("-.5", 65, 13)
                + voice.formatted(".5", 64, 18) + "</Measure></Staff></Score></museScore>";
        var root = Xml.parse(new ByteArrayInputStream(duet.getBytes(StandardCharsets.UTF_8)));
        var heads = Layout.engrave(MuseScore.read(root, null), 100).anchors();
        double gap = heads.get(1).headX() - heads.get(0).headX();
        check(heads.get(0).x() == heads.get(1).x() && Math.abs(gap - (2 * Notehead.NORMAL.printedRadius(4) - .12)) < .001,
                "offset seconds preserve authored order and minimum clearance");
    }

    private static void automaticTieSides() throws Exception {
        String attributes = "<attributes><divisions>2</divisions><time><beats>2</beats><beat-type>4</beat-type></time>"
                + "<clef><sign>G</sign><line>2</line></clef></attributes>";
        String note = "<note><pitch><step>%s</step><octave>%d</octave></pitch><duration>1</duration><type>eighth</type>"
                + "%s<beam number='1'>%s</beam>%s</note>";
        for (int order = 0; order < 3; order++) {
            String first = order == 0 ? "B" : order == 1 ? "C" : "F";
            String last = order == 0 ? "B" : order == 1 ? "F" : "C";
            int firstOctave = order == 2 ? 5 : 4;
            int lastOctave = order == 1 ? 5 : 4;
            String xml = attributes + note.formatted(first, firstOctave, "", "begin", "")
                    + note.formatted("B", 4, "", "continue", "<notations><tied type='start'/></notations>")
                    + note.formatted("B", 4, "", "continue", "<notations><tied type='stop'/></notations>")
                    + note.formatted(last, lastOctave, "", "end", "");
            var score = parse("<measure>" + xml + "</measure>");
            int direction = order == 0 ? -1 : 1;
            var chords = Chord.plan(score.staves().get(0).get(0));
            check(chords.stream().allMatch(c -> c.direction() == direction), "automatic beam uses its extremal pitches in either order");
            var scene = Layout.engrave(score, 90);
            var tie = Scene.leaves(scene.ink()).filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast)
                    .filter(c -> c.kind() == CurveKind.TIE).findFirst().orElseThrow();
            check(Math.signum(tie.leftLift()) == direction, "middle-line automatic tie follows the resolved beam stem");
        }
        String whole = "<note><pitch><step>B</step><octave>4</octave></pitch><duration>8</duration><type>whole</type>"
                + "<notations><tied type='%s'/></notations></note>";
        var score = parse("<measure>" + attributes + whole.formatted("start") + "</measure><measure>"
                + whole.formatted("stop") + "</measure>");
        var tie = Scene.leaves(Layout.engrave(score, 90).ink()).filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).filter(c -> c.kind() == CurveKind.TIE).findFirst().orElseThrow();
        check(tie.leftLift() < 0, "stemless note on the middle rule has an upward automatic tie");
    }

    private static void partialChordTieSides() throws Exception {
        for (String subset : List.of("EG", "CEG", "E")) {
            StringBuilder music = new StringBuilder("<measure>");
            for (boolean start : new boolean[]{true, false}) for (String pitch : List.of("C", "E", "G")) {
                music.append("<note>");
                if (!pitch.equals("C")) music.append("<chord/>");
                music.append("<pitch><step>").append(pitch).append("</step><octave>4</octave></pitch>")
                        .append("<duration>2</duration><type>half</type><stem>")
                        .append(start ? "up" : "down").append("</stem>");
                if (subset.contains(pitch)) music.append("<notations><tied type='")
                        .append(start ? "start" : "stop").append("'/></notations>");
                music.append("</note>");
            }
            var scene = Layout.engrave(parse(music.append("</measure>").toString()), 90);
            var ties = Scene.leaves(scene.ink()).filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast)
                    .filter(c -> c.kind() == CurveKind.TIE).sorted(java.util.Comparator.comparingDouble(Scene.Curve::y)).toList();
            check(ties.size() == subset.length(), "each tied chord member has a curve");
            if (subset.length() > 1) check(ties.get(0).leftLift() < 0, "highest tied head curves above");
            check(ties.get(ties.size() - 1).leftLift() > 0, "lowest tied head curves below even when lower chord heads are untied");
            if (subset.length() == 3) check(ties.get(1).leftLift() > 0, "middle tie follows the outgoing chord stem");
        }
    }

    private static void balancedStemDirections() throws Exception {
        String attributes = "<attributes><divisions>2</divisions><time><beats>2</beats><beat-type>4</beat-type></time>"
                + "<clef><sign>G</sign><line>2</line></clef></attributes>";
        String note = "<note><pitch><step>%s</step><octave>%d</octave></pitch><duration>1</duration>"
                + "<type>eighth</type><beam number='1'>%s</beam></note>";
        String beam = note.formatted("G", 4, "begin") + note.formatted("G", 4, "continue")
                + note.formatted("G", 4, "continue") + note.formatted("D", 5, "end");
        var score = parse("<measure>" + attributes + beam + "</measure>");
        check(Chord.plan(score.staves().get(0).get(0)).stream().allMatch(c -> c.direction() == -1),
                "repeated staff positions do not multiply the weight of balanced extrema");
        String distinct = note.formatted("E", 4, "begin") + note.formatted("G", 4, "continue")
                + note.formatted("F", 5, "continue") + note.formatted("C", 5, "end");
        score = parse("<measure>" + attributes + distinct + "</measure>");
        check(Chord.plan(score.staves().get(0).get(0)).stream().allMatch(c -> c.direction() == 1),
                "equal extrema use the signed distances of distinct staff positions");
        String member = "<note>%s<pitch><step>%s</step><octave>%d</octave></pitch>"
                + "<duration>%d</duration><type>%s</type></note>";
        for (String value : List.of("quarter", "eighth")) {
            int duration = value.equals("quarter") ? 2 : 1;
            String chord = member.formatted("", "E", 4, duration, value)
                    + member.formatted("<chord/>", "G", 4, duration, value)
                    + member.formatted("<chord/>", "A", 4, duration, value)
                    + member.formatted("<chord/>", "F", 5, duration, value);
            score = parse("<measure>" + attributes + chord + "</measure>");
            check(Chord.plan(score.staves().get(0).get(0)).get(0).direction() == 1,
                    "isolated balanced chords use the signed distances of staff positions");
            String equalCounts = chord.replace("<step>A</step><octave>4</octave>", "<step>C</step><octave>5</octave>");
            score = parse("<measure>" + attributes + equalCounts + "</measure>");
            check(Chord.plan(score.staves().get(0).get(0)).get(0).direction() == 1,
                    "equal counts can still have different distances from the middle line");
        }
    }

    private static void tieStemSwitches() throws Exception {
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration><type>half</type>"
                + "<stem>%s</stem><notations><tied type='%s'%s/></notations></note>";
        String start = note.formatted("up", "start", "");
        for (boolean split : new boolean[]{false, true}) {
            for (boolean explicit : new boolean[]{false, true}) {
                String stop = note.formatted("down", "stop", explicit ? " orientation='under'" : "");
                String music = split ? start + "</measure><measure><print new-system='yes'/>" + stop : start + stop;
                var score = parse("<measure>" + music + "</measure>");
                var ties = Scene.leaves(Layout.engrave(score, 90).ink()).filter(Scene.Curve.class::isInstance)
                        .map(Scene.Curve.class::cast).filter(c -> c.kind() == CurveKind.TIE).toList();
                check(ties.size() == (split ? 2 : 1) && ties.stream().allMatch(c -> (c.leftLift() > 0) == explicit),
                        "a tie respects either downward stem or an authored endpoint direction across a system break");
            }
        }
    }

    private static void graceSlurDirection() throws Exception {
        String score = """
                <measure><note><grace slash="yes"/><pitch><step>D</step><octave>5</octave></pitch>
                  <type>eighth</type><notations><slur type="start" %s/></notations></note>
                <note><pitch><step>B</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>
                  <notations><slur type="stop"/></notations></note></measure>""";
        for (boolean above : new boolean[]{false, true}) {
            var scene = Layout.engrave(parse(score.formatted(above ? "placement='above'" : "")), 90);
            var curve = Scene.leaves(scene.ink()).filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast)
                    .filter(c -> c.kind() == CurveKind.SLUR).findFirst().orElseThrow();
            check((curve.leftLift() < 0) == above, "grace slurs default below unless an explicit placement is authored");
            if (!above) {
                check(curve.endY() - curve.y() > 1 && curve.leftLift() > .45,
                        "a descending grace slur retains its pitch slope and rounded arch");
            }
        }
        String phrase = """
                <measure>
                  <note><grace slash='yes'/><pitch><step>B</step><octave>4</octave></pitch><type>eighth</type>
                    <stem>up</stem><notations><slur type='start'/></notations></note>
                  <note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration>
                    <type>quarter</type><stem>down</stem></note>
                  <note><pitch><step>D</step><octave>5</octave></pitch><duration>1</duration>
                    <type>quarter</type><stem>down</stem><notations><slur type='stop'/></notations></note>
                </measure>
                """;
        var continued = Layout.engrave(parse(phrase), 90);
        var longSlur = Scene.leaves(continued.ink()).filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).findFirst().orElseThrow();
        check(longSlur.leftLift() < 0 && SlurAudit.clear(continued),
                "a phrase starting on a grace note follows the stems of later principal attacks");
    }

    private static void mixedStemSlurs() throws Exception {
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration><type>half</type>"
                + "<stem>%s</stem><notations><slur type='%s'/></notations></note>";
        String start = note.formatted("up", "start"), stop = note.formatted("down", "stop");
        for (boolean split : new boolean[]{false, true}) {
            String body = start + (split ? "</measure><measure><print new-system='yes'/>" : "") + stop;
            var curves = Scene.leaves(Layout.engrave(parse("<measure>" + body + "</measure>"), 90).ink())
                    .filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast)
                    .filter(c -> c.kind() == CurveKind.SLUR).toList();
            check(curves.size() == (split ? 2 : 1) && curves.stream().allMatch(c -> c.leftLift() < 0),
                    "automatic mixed-stem slurs prefer the upper side across systems");
        }
        String highPhrase = """
                <measure>
                  <note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration>
                    <type>quarter</type><stem>down</stem><notations><slur type='start'/></notations></note>
                  <note><pitch><step>A</step><octave>5</octave></pitch><duration>1</duration>
                    <type>quarter</type><stem>down</stem></note>
                  <note><pitch><step>G</step><octave>5</octave></pitch><duration>1</duration>
                    <type>quarter</type><stem>down</stem></note>
                  <note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration>
                    <type>quarter</type><stem>up</stem><notations><slur type='stop'/></notations></note>
                </measure>
                """;
        var scene = Layout.engrave(parse(highPhrase), 90);
        var curve = Scene.leaves(scene.ink()).filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).findFirst().orElseThrow();
        check(curve.leftLift() < 0 && SlurAudit.clear(scene),
                "mixed endpoint stems retain the upper phrase while clearing high intervening notes");
        var internal = Layout.engrave(parse(highPhrase.replaceFirst("<stem>down</stem>", "<stem>up</stem>")), 90);
        var mixedInterior = Scene.leaves(internal.ink()).filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).findFirst().orElseThrow();
        check(mixedInterior.leftLift() < 0 && SlurAudit.clear(internal),
                "mixed stems inside a single voice establish the upper slur even with two up-stem endpoints");
    }

    private static void voiceSlurSides() throws Exception {
        String note = "<note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration>"
                + "<voice>1</voice><type>quarter</type><stem>%s</stem>%s</note>";
        String lower = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<voice>2</voice><type>quarter</type><stem>down</stem></note>";
        for (boolean overlap : new boolean[]{false, true}) for (String stem : List.of("up", "down")) {
            String body = note.formatted(stem, "<notations><slur type='start'/></notations>")
                    + note.formatted(stem, "<notations><slur type='stop'/></notations>") + note.formatted(stem, "").repeat(2)
                    + "<backup><duration>4</duration></backup>" + (overlap ? lower.repeat(4)
                    : "<forward><duration>2</duration><voice>2</voice></forward>" + lower.repeat(2));
            var scene = Layout.engrave(parse("<measure>" + body + "</measure>"), 90);
            var slur = Scene.leaves(scene.ink()).filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast)
                    .filter(c -> c.kind() == CurveKind.SLUR).findFirst().orElseThrow();
            check((slur.leftLift() < 0) == (overlap || stem.equals("down")),
                    "automatic slurs follow overlapping voice side, otherwise the phrase stems");
        }
    }

    private static void documentDisjointCrossVoiceSlurs() throws Exception {
        // The MusicXML number is reused after the first pair in document order.
        // Its two musical intervals overlap because voice segments use backup.
        String note = "<note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration>"
                + "<voice>%d</voice><type>quarter</type><notations><slur type='%s' number='1'/></notations></note>";
        for (String secondPair : List.of(
                "<backup><duration>3</duration></backup>" + note.formatted(2, "start") + note.formatted(1, "stop"),
                "<backup><duration>2</duration></backup>" + note.formatted(1, "stop")
                        + "<backup><duration>2</duration></backup>" + note.formatted(2, "start"))) {
            String body = note.formatted(1, "start") + "<forward><duration>2</duration></forward>"
                    + note.formatted(2, "stop") + secondPair;
            var score = parse("<measure>" + body + "</measure>");
            var events = score.staves().get(0).get(0).events().stream()
                    .filter(event -> !event.style().endpoints().isEmpty()).toList();
            check(events.size() == 4, "four slur endpoints survive import");
            var first = events.get(0).style().endpoints().get(0);
            var firstStop = events.get(1).style().endpoints().get(0);
            var second = events.get(2).style().endpoints().get(0);
            var secondStop = events.get(3).style().endpoints().get(0);
            check(first.number() == firstStop.number() && second.number() == secondStop.number()
                    && first.number() != second.number(), "document-disjoint cross-voice slurs keep their own endpoints");
            check(Scene.leaves(Layout.engrave(score, 90).ink())
                    .filter(ink -> ink instanceof Scene.Curve curve && curve.kind() == CurveKind.SLUR).count() == 2,
                    "both cross-voice arcs render, including a stop serialized before its start");
        }
    }

    private static void tieClearance() throws Exception {
        StringBuilder stack = new StringBuilder();
        for (String action : List.of("start", "stop")) {
            stack.append("<measure>");
            for (String step : List.of("C", "E", "G", "B"))
                stack.append("<note>").append(step.equals("C") ? "" : "<chord/>")
                        .append("<pitch><step>").append(step).append("</step><octave>4</octave></pitch>")
                        .append("<duration>4</duration><type>whole</type><notations><tied type='")
                        .append(action).append("'/></notations></note>");
            stack.append("</measure>");
        }
        Scene sustained = Layout.engrave(parse(stack.toString()), 100);
        var ties = sustained.ink().stream().filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast).toList();
        check(ties.size() == 4 && ties.stream().map(Scene.Curve::y).distinct().count() == 4
                && ties.stream().filter(c -> c.leftLift() < 0).count() == 2,
                "whole-note chord ties keep four distinct pitches and fan outwards");
        for (int i = 0; i < 4; i++) {
            var note = sustained.anchors().get(i);
            var arc = ties.get(i);
            check(arc.x() > note.headX() + Notehead.NORMAL.printedRadius(1)
                    && Math.abs(arc.y() - note.y()) < .5, "wide head tie stays beside its own pitch");
        }
        Bar bar = parse("<measure><note><rest/><duration>1</duration></note></measure>").staves().get(0).get(0);
        var from = new Scene.Anchor(0, 0, 0, 10, 4.5, 0, 10, -1);
        var to = new Scene.Anchor(0, 0, 1, 40, 4.5, 0, 40, -1);
        var close = new Scene.Anchor(0, 0, 1, 12.5, 4.5, 0, 12.5, -1);
        var clear = new Curves.SystemLine(0, 50, 0, List.of(from, close), List.of());
        var open = TieFit.fit(clear, bar, from, close, 4.5, 1, false);
        check(open.endX() - open.x() > 2 && open.y() < 4 && open.endY() < 4,
                "short tie over exposed heads retains its span");
        var voices = new Curves.SystemLine(0, 50, 0, List.of(from, to), List.of(
                new Scene.Glyph(0xe0a4, 10.73, 4.5, 1),
                new Scene.Line(10.79, 4.5, 10.79, 7, .12),
                new Scene.Beam(10.7, 7, 20, 5, -.5)));
        var below = TieFit.fit(voices, bar, from, to, 4.5, -1, false);
        check(below.yAtX(10.79) > 7.2 && below.endY() < 5, "clear second voice without moving far tip");
        var signs = new Curves.SystemLine(0, 50, 0, List.of(from, to), List.of(
                new Scene.Glyph(0xe1e7, 10.95, 4, 1), new Scene.Glyph(0xe262, 38.12, 4.5, 1)));
        var above = TieFit.fit(signs, bar, from, to, 4.5, 1, false);
        check(above.x() > 11.35 && above.endX() < 38.12, "tie between dot and accidental");
        var header = List.<Scene.Ink>of(new Scene.Glyph(0xe050, 5.1, 2, 1));
        double entry = TieFit.entry(header, 0, header.size(), 8.4);
        check(Math.abs(entry - 8.1) < 1e-6, "tie enters after the clef with breathing room");
        check(TieFit.entry(List.of(new Scene.Glyph(0xe084, 7.5, 2, 1)), 0, 1, 8.4) == 8.4,
                "tie cannot borrow a meter column");
        var incoming = new Curves.SystemLine(8.4, 30, 0, 4, 1, List.of(from), List.of(), 7.85);
        var entryTie = TieFit.fit(incoming, bar, null, from, 4.5, 1, false);
        check(entryTie.endX() - entryTie.x() > 2 && entryTie.endX() < from.headX(),
                "incoming tie uses exposed first note");
        var shortLine = new Curves.SystemLine(0, 11.5, 0, List.of(from), List.of());
        var tip = TieFit.fit(shortLine, bar, from, null, 4.5, 1, false);
        check(tip.yAt(.5) < tip.y() && Math.abs(tip.yAt(.5) - 4) >= .15, "short tie clear of staff line");
    }

    private static void phraseHeight() {
        for (int side : new int[]{1, -1}) {
            var shortSystem = new Curves.SystemLine(0, 8, 0, List.of(), List.of());
            var longSystem = new Curves.SystemLine(0, 100, 0, List.of(), List.of());
            var shortArc = SlurFit.fit(shortSystem, null, null, side, false, false);
            var longArc = SlurFit.fit(longSystem, null, null, side, false, false);
            double shortRise = Math.abs(shortArc.yAt(.5) - shortArc.y());
            double longRise = Math.abs(longArc.yAt(.5) - longArc.y());
            check(shortRise < 1.1 && longRise > 3.7 && longRise < 3.95,
                    "full-system phrase gains a broader arch while a short slur stays compact");
            check(longArc.y() == longArc.endY(), "phrase height preserves level continuation tips");
        }
    }

    private static void longStemSidePhrase() throws Exception {
        String[] steps = {"G", "A", "B", "C", "B", "A", "G", "F"};
        StringBuilder xml = new StringBuilder();
        for (int i = 0; i < steps.length; i++) {
            if (i % 4 == 0) xml.append("<measure>");
            xml.append("<note><pitch><step>").append(steps[i]).append("</step><octave>")
                    .append(i == 3 ? 5 : 4).append("</octave></pitch><duration>1</duration>")
                    .append("<type>quarter</type><stem>").append(i == 3 ? "down" : "up").append("</stem>");
            if (i == 0 || i == 7) xml.append("<notations><slur placement='above' type='")
                    .append(i == 0 ? "start" : "stop").append("'/></notations>");
            xml.append("</note>");
            if (i % 4 == 3) xml.append("</measure>");
        }
        var scene = Layout.engrave(parse(xml.toString()).withLastSystemFillLimit(0), 110);
        var arc = scene.ink().stream().filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).findFirst().orElseThrow();
        check(scene.anchors().get(0).y() - arc.y() > 3.5
                && scene.anchors().get(7).y() - arc.endY() > 3.5,
                "long stem-side phrase attaches beyond its endpoint stems");
        check(Math.abs(arc.leftLift()) < 5 && Math.abs(arc.rightLift()) < 5 && SlurAudit.clear(scene),
                "long stem-side phrase keeps a shallow, clear arch");
    }

    private static void slurClearance() throws Exception {
        for (int side : new int[]{1, -1}) {
            double y = 2 + side * 3;
            var start = new Scene.Anchor(0, 0, 0, 1, y, 0, 1, side);
            var stop = new Scene.Anchor(0, 0, 2, 11, y, 0, 11, side);
            var stems = new java.util.ArrayList<Scene.Ink>();
            for (int x : new int[]{1, 6, 11}) {
                double axis = Notation.Stem.axis(x, side, 1);
                stems.add(new Scene.Line(axis, y, axis, y - side * 3.5, .12));
            }
            var system = new Curves.SystemLine(0, 14, 0, List.of(start, stop), stems);
            var arc = SlurFit.fit(system, start, stop, side, false, false);
            check((y - arc.y()) * side > 2.9 && (y - arc.endY()) * side > 2.9, "slur beside stem ends");
            check(Math.abs(arc.leftLift() + arc.rightLift()) < 2 * arc.arm(), "moderate stem-side arch");

            // The middle stem raises the shoulders before the beam pushes both tips out.
            double beamY = y - side * 3.5;
            stems.add(new Scene.Beam(Notation.Stem.axis(1, side, 1), beamY,
                    Notation.Stem.axis(11, side, 1), beamY, side * .5));
            var beamed = SlurFit.fit(system, start, stop, side, false, false);
            check((beamY - beamed.y()) * side >= .35 && (beamY - beamed.endY()) * side >= .35,
                    "stem-side slur clears both beam ends");
            check(Math.abs(beamed.leftLift() + beamed.rightLift()) < 2 * beamed.arm(),
                    "beam clearance replaces excess lift from interior stems");

            // A single off-centre stem needs more lift on the near shoulder.
            var a = new Scene.Anchor(0, 0, 0, 1, 2, 0, 1, -side);
            var b = new Scene.Anchor(0, 0, 2, 9, 2, 0, 9, -side);
            var obstacle = new Scene.Line(3, 2, 3, 2 - side * 3, .12, true);
            var passage = new Curves.SystemLine(0, 10, 0, List.of(a, b), List.of(obstacle));
            var fitted = SlurFit.fit(passage, a, b, side, false, false);
            check((obstacle.endY() - fitted.yAtX(3)) * side >= .37, "slur retains stem clearance");
            check(Math.abs(fitted.leftLift() + fitted.rightLift()) < 2 * fitted.arm(),
                    "fixed-tip retry softens both shoulders");

            var firstHead = new Scene.Anchor(0, 0, 0, 1, 2 - side * .5, 0, 1, -side);
            var lastHead = new Scene.Anchor(0, 0, 1, 6.24, 2, 0, 6.24, -side);
            var staff = new Curves.SystemLine(0, 8, 0, List.of(firstHead, lastHead), List.of());
            var shortArc = SlurFit.fit(staff, firstHead, lastHead, side, false, false);
            check(side * (2 - shortArc.yAt(.5)) > 2.15, "crest stays clear of outer staff rule");
            check(Math.abs(shortArc.leftLift()) < 1.15 * shortArc.arm(), "staff clearance shared with tips");
        }
        var line = new Curves.SystemLine(0, 80, 0, List.of(), List.of());
        for (double span : new double[]{2, 8, 12, 20, 32, 54}) {
            var a = new Scene.Anchor(0, 0, 0, 1, -1, 0, 1, -1);
            var b = new Scene.Anchor(0, 0, 1, 1 + span, -1, 0, 1 + span, -1);
            var arc = SlurFit.fit(line, a, b, 1, false, false);
            double angle = Math.toDegrees(Math.atan2(Math.abs(arc.leftLift()), arc.arm()));
            check(angle >= 22 && angle <= 58, "rounded slur shoulders");
            double middle = .05 + .75 * arc.thickness();
            check(span == 2 ? middle > .19 && middle < .25 : Math.abs(middle - .29) < 1e-6,
                    "short slurs taper gently and longer phrases keep a consistent weight");
            for (int i = 1; i < 100; i++) {
                double t = i / 100.0;
                check(Math.abs(arc.yAtX(arc.xAt(t)) - arc.yAt(t)) < 1e-7, "slur clearance inversion");
            }
        }
        String first = "<note><pitch><step>C</step><octave>5</octave></pitch>"
                + "<duration>1</duration><type>eighth</type><stem>down</stem>";
        String start = first + "<beam>begin</beam><notations><slur type='start'/></notations></note>";
        String middle = first.replace("<step>C", "<step>A").replace(">5<", ">4<")
                .replace("<stem>down</stem>", "") + "<beam>continue</beam></note>";
        String stop = first + "<beam>end</beam><notations><slur type='stop'/></notations></note>";
        String prefix = "<measure><attributes><divisions>2</divisions></attributes>";
        String grace = "<note><grace slash='yes'/><pitch><step>B</step><octave>5</octave></pitch>"
                + "<type>eighth</type><stem>up</stem><notations><slur type='start' placement='above'/></notations></note>";
        Scene pair = Layout.engrave(parse(prefix + grace + stop.replace(">C<", ">G<")
                .replace("<beam>end</beam>", "") + "</measure>"), 70);
        var shortArc = pair.ink().stream().filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).findFirst().orElseThrow();
        check(shortArc.leftLift() < 0 && shortArc.x() > pair.anchors().get(0).headX() + 1.1
                && Math.abs(shortArc.y() - shortArc.endY()) < shortArc.endX() - shortArc.x()
                && SlurAudit.clear(pair), "short grace slur clears the flag without a spike");
        for (boolean force : new boolean[]{false, true}) {
            String opening = force ? start.replace("type='start'", "type='start' placement='below'") : start;
            Scene scene = Layout.engrave(parse(prefix + opening + middle + stop + "</measure>"), 70);
            check(scene.anchors().stream().allMatch(a -> a.stem() == -1), "shared beam direction");
            check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Curve c
                    && (c.leftLift() > 0) == force), "slur placement");
            check(SlurAudit.clear(scene), "slur crossed notes, beams or stems");
        }
    }
}
