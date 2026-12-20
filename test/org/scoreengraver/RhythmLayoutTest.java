package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

final class RhythmLayoutTest {
    static void run() throws Exception {
        nativeCrossBeams();
        beamGroups();
        tupletBreaks();
        tupletAppearance();
        nativeTupletStyles();
        crossStaffTuplets();
        crossBeamsClearNeighboringHeads();
        nativeTupletGeometry();
        nativeTupletSymbols();
        beamedTupletNumberClearance();
        scaledTupletObstacles();
        octavesAndTuplets();
        octaveScopes();
        legacyOctavePosition();
        legacyOctaveSegments();
        nativeOctaveOffsets();
        nativeOctaveClearance();
        nativeOctaveBeamAndContinuation();
    }

    private static void nativeCrossBeams() throws Exception {
        String xml = """
                <museScore version="4.0"><Score>
                  <Staff id="1"><Measure><voice>
                    <Chord><staffMove>1</staffMove><BeamMode>begin</BeamMode><durationType>16th</durationType>
                      <Note><pitch>48</pitch><tpc>14</tpc></Note></Chord>
                    <Chord><staffMove>1</staffMove><BeamMode>mid</BeamMode><durationType>16th</durationType>
                      <Note><pitch>52</pitch><tpc>18</tpc></Note></Chord>
                    <Chord><BeamMode>mid</BeamMode><durationType>16th</durationType>
                      <Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                    <Chord><BeamMode>end</BeamMode><durationType>16th</durationType>
                      <Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                  </voice></Measure></Staff>
                  <Staff id="2"><Measure><voice><Clef><concertClefType>F</concertClefType></Clef></voice></Measure></Staff>
                </Score></museScore>
                """;
        for (String input : new String[]{xml, xml.replace("staffMove", "move")}) {
            var root = Xml.parse(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
            var scene = Layout.engrave(MuseScore.read(root, null), 96);
            check(scene.anchors().stream().filter(a -> a.staff() == 1).count() == 2, "native staff moves");
            var beams = scene.ink().stream().filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast).toList();
            double shaft = scene.ink().stream().filter(op -> op instanceof Scene.Line l && l.stem())
                    .map(Scene.Line.class::cast).findFirst().orElseThrow().thickness();
            check(shaft == StemWidths.NATIVE_MODERN && beams.size() == 2
                    && beams.stream().allMatch(b -> Math.abs(b.yAt(b.endX() - shaft / 2) - b.yAt(b.x() + shaft / 2) + .5) < 1e-8),
                    "both beams follow hand contours at the native stem edges");
            for (var beam : beams) {
                long stems = scene.ink().stream().filter(op -> op instanceof Scene.Line l && l.x() == l.endX()
                        && l.x() >= beam.x() && l.x() <= beam.endX()
                        && Math.min(l.y(), l.endY()) <= beam.yAt(l.x()) + Math.max(0, beam.thickness())
                        && Math.max(l.y(), l.endY()) >= beam.yAt(l.x()) + Math.min(0, beam.thickness())).count();
                check(stems == 4, "each cross-staff stem touches both beams");
            }
        }
    }

    private static void beamGroups() throws Exception {
        String start = "<measure><attributes><divisions>4</divisions>";
        String pitch = "<note><pitch><step>C</step><octave>4</octave></pitch>";
        String eighth = pitch + "<duration>2</duration><type>eighth</type>";
        String attack = eighth + "</note>";
        String held = pitch + "<duration>4</duration><type>quarter</type></note>";
        String sync = start + "</attributes>" + attack.repeat(3) + held + attack.repeat(3) + "</measure>";
        var pulses = Chord.plan(parse(sync).staves().get(0).get(0));
        check(pulses.stream().map(Chord::group).toList().equals(java.util.List.of(0, 0, 0, 1, 2, 2, 2)),
                "syncopation occupies the outside eighth of each half bar");
        String pair = pitch + "<duration>3</duration><type>eighth</type><dot/></note>";
        String across = start + "</attributes>" + held.replace(">4</duration>", ">6</duration>")
                .replace("</note>", "<dot/></note>") + pair.repeat(2) + held + "</measure>";
        var paired = Chord.plan(parse(across).staves().get(0).get(0));
        check(paired.get(1).group() == paired.get(2).group(), "dotted pair across mid-bar");
        String broken = sync.replaceFirst("<type>eighth</type>", "<type>eighth</type><beam>end</beam>");
        var separated = Chord.plan(parse(broken).staves().get(0).get(0));
        check(separated.get(0).group() != separated.get(1).group(), "respect explicit beam boundary");
        String tagged = start + "</attributes>" + eighth + "<beam>begin</beam></note>" + eighth
                + "<beam>end</beam></note></measure>";
        String bare = start + "</attributes>" + (eighth + "</note>").repeat(2) + "</measure>";
        var spelled = parse(tagged + bare).staves().get(0);
        check(Chord.plan(spelled.get(1)).stream().map(Chord::group).distinct().count() == 2,
                "preserve separate flags after a written group without encoding declaration");
        var other = parse(tagged + bare.replace("<type>", "<voice>2</voice><type>")).staves().get(0);
        check(Chord.plan(other.get(1)).stream().map(Chord::group).distinct().count() == 1,
                "another voice retains inferred beams");
        String five = start + "<time><beats>5</beats><beat-type>4</beat-type></time></attributes>"
                + (pitch + "<duration>2</duration><type>eighth</type></note>").repeat(10) + "</measure>";
        var groups = Chord.plan(parse(five).staves().get(0).get(0)).stream().map(Chord::group).toList();
        check(groups.equals(java.util.List.of(0, 0, 0, 0, 0, 0, 1, 1, 1, 1)), "5/4 regular eighths");
        String three = start + "<time><beats>3</beats><beat-type>8</beat-type></time></attributes>"
                + (pitch + "<duration>1</duration><type>16th</type></note>").repeat(6) + "</measure>";
        check(Chord.plan(parse(three).staves().get(0).get(0)).stream().map(Chord::group).distinct().count() == 1,
                "3/8 primary beam");
        String bridge = start + "<staves>2</staves><clef number='2'><sign>F</sign><line>4</line></clef></attributes>"
                + pitch + "<duration>3</duration><voice>5</voice><type>eighth</type><dot/><staff>2</staff>"
                + "<beam>begin</beam></note>" + pitch + "<duration>1</duration><voice>5</voice>"
                + "<type>16th</type><staff>1</staff><beam>end</beam>"
                + "<beam number='2'>backward hook</beam></note></measure>";
        Scene scene = Layout.engrave(parse(bridge), 96);
        var beams = scene.ink().stream().filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast).toList();
        check(beams.size() == 2 && beams.get(1).endX() < beams.get(1).x(), "cross-staff backward hook");
        check(scene.anchors().size() == 2 && scene.anchors().stream().allMatch(a ->
                a.staff() == 0 ? a.stem() == -1 && a.y() < beams.get(0).top()
                        : a.stem() == 1 && a.y() > beams.get(0).bottom()), "opposed stems");
        check(scene.ink().stream().noneMatch(i -> i instanceof Scene.Glyph g && g.flag()), "no extra flags");
        var main = beams.get(0);
        var hook = beams.get(1);
        check(main.endY() < main.y() && Math.abs((main.endY() - main.y()) / (main.endX() - main.x())
                - (hook.endY() - hook.y()) / (hook.endX() - hook.x())) < 1e-8, "parallel rising beam and hook");
        var separate = Layout.engrave(parse(bridge.replaceFirst("<voice>5", "<voice>6")), 96);
        check(separate.ink().stream().noneMatch(Scene.Beam.class::isInstance), "independent voices");
        String phrased = bridge.replace("</attributes>", "<staff-details number='2'><staff-size>%d</staff-size>"
                + "</staff-details></attributes>").replace("<beam>begin</beam></note>",
                "<beam>begin</beam><notations><slur type='start' placement='above'/></notations></note>")
                .replace("<beam number='2'>backward hook</beam></note>",
                        "<beam number='2'>backward hook</beam><notations><slur type='stop'/></notations></note>");
        for (int percent : new int[]{65, 125}) {
            var mixed = Layout.engrave(parse(phrased.formatted(percent)), 96);
            double factor = percent / 100.;
            var strips = mixed.ink().stream().filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast).toList();
            check(strips.size() == 2 && strips.stream().allMatch(b -> Math.abs(Math.abs(b.thickness())
                    - .5 * Math.max(1, factor)) < 1e-8), "shared beam uses a consistent thickness");
            var stems = mixed.ink().stream().filter(op -> op instanceof Scene.Line l && l.stem())
                    .map(Scene.Line.class::cast).toList();
            check(stems.size() == 2 && stems.stream().anyMatch(l -> Math.abs(l.thickness() - .12 * factor) < 1e-8),
                    "mixed-scale stems retain their staff thickness");
            var primary = strips.get(0);
            check(Math.abs(primary.x() - stems.get(0).x() + stems.get(0).thickness() / 2) < 1e-8
                    && Math.abs(primary.endX() - stems.get(1).x() - stems.get(1).thickness() / 2) < 1e-8
                    && Math.abs(strips.get(1).x() - primary.endX()) < 1e-8,
                    "beam and backward hook reach the outside edges of unequal stems");
            check(SlurAudit.clear(mixed), "mixed-scale cross-staff slur clears both hands");
        }
        var original = new Scene.Curve(CurveKind.SLUR, 3, 4, 23, 6, -2, -3, .2);
        var scaled = (Scene.Curve) ScaledObstacles.collect(java.util.List.of(
                new Scene.Scaled(5, 7, .65, java.util.List.of(original)))).get(0);
        for (int i = 0; i <= 8; i++) {
            double t = i / 8.;
            check(Math.abs(scaled.xAt(t) - (5 + .65 * original.xAt(t))) < 1e-8
                    && Math.abs(scaled.yAt(t) - (7 + .65 * original.yAt(t))) < 1e-8,
                    "scaled curve obstacle matches its rendered outline geometry");
        }
    }

    private static Scene.TupletMark firstTuplet(Scene scene) {
        return scene.ink().stream().filter(Scene.TupletMark.class::isInstance)
                .map(Scene.TupletMark.class::cast).findFirst().orElseThrow();
    }

    private static void crossBeamsClearNeighboringHeads() throws Exception {
        String measure = "<measure><attributes><divisions>4</divisions><staves>2</staves>"
                + "<clef number='1'><sign>G</sign><line>2</line></clef>"
                + "<clef number='2'><sign>F</sign><line>4</line></clef></attributes>";
        String note = "<note><pitch><step>%s</step><octave>%d</octave></pitch><duration>%d</duration>"
                + "<voice>%d</voice><type>%s</type><stem>%s</stem><staff>%d</staff>%s</note>";
        String[] steps = {"C", "G", "D", "B", "G", "F", "G", "E"};
        int[] octaves = {4, 3, 4, 3, 4, 4, 3, 4};
        int[] staves = {1, 2, 1, 2, 1, 1, 2, 2};
        for (int i = 0; i < steps.length; i++) {
            String beam = i % 4 == 0 ? "begin" : i % 4 == 3 ? "end" : "continue";
            measure += note.formatted(steps[i], octaves[i], 2, 1, "eighth", staves[i] == 1 ? "down" : "up",
                    staves[i], "<beam>" + beam + "</beam>");
        }
        for (int voice = 2; voice <= 3; voice++) {
            measure += "<backup><duration>16</duration></backup>";
            String[] harmony = voice == 2 ? new String[]{"F", "B", "E", "F"} : new String[]{"C", "C", "B", "E"};
            for (String pitch : harmony)
                measure += note.formatted(pitch, pitch.equals("B") ? 3 : 4, 4, voice, "quarter", "down", 1, "");
        }
        Score score = parse(measure + "</measure>");
        Scene scene = Layout.pages(score, score.paper()).get(0).scene();
        var ink = ScaledObstacles.collect(scene.ink());
        var beams = ink.stream().filter(op -> op instanceof Scene.Beam).toList();
        var heads = ink.stream().filter(op -> op instanceof Scene.Glyph glyph && Notehead.radius(glyph.code()) > 0)
                .map(op -> BeamClearance.bounds((Scene.Glyph) op, true)).toList();
        check(beams.size() == 2 && BeamClearance.clear(beams, heads),
                "the inter-staff corridor leaves space for an unrelated upper-staff notehead");
    }

    private static void crossStaffTuplets() throws Exception {
        String start = "<measure><attributes><divisions>3</divisions><staves>2</staves>"
                + "<clef number='2'><sign>F</sign><line>4</line></clef></attributes>";
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<voice>1</voice><type>eighth</type><time-modification><actual-notes>3</actual-notes>"
                + "<normal-notes>2</normal-notes></time-modification><staff>%d</staff>%s</note>";
        String opening = "<notations><tuplet type='start' bracket='yes'/></notations>";
        String closing = "<notations><tuplet type='stop'/></notations>";
        for (int lastStaff : new int[]{1, 2}) {
            String xml = start + note.formatted(1, opening) + note.formatted(2, "")
                    + note.formatted(lastStaff, closing) + "</measure>";
            var score = parse(xml);
            var span = score.staves().get(0).get(0).tuplets().get(0);
            check(span.route() != null && span.route().voices().size() == 2
                    && span.end().equals(new Time(1, 1)), "cross-staff logical tuplet retains all members and duration");
            var scene = Layout.engrave(score, 100);
            var mark = firstTuplet(scene);
            check(mark.bracket() && mark.label().equals("3")
                    && scene.anchors().stream().allMatch(a -> a.x() > mark.left() && a.x() < mark.right()),
                    "cross-staff bracket spans every rhythmic attack");
        }
        String independent = start + note.formatted(1, opening) + note.formatted(1, "")
                + note.formatted(1, closing) + "<backup><duration>3</duration></backup>"
                + note.formatted(2, opening) + note.formatted(2, "") + note.formatted(2, closing) + "</measure>";
        var separate = parse(independent);
        check(separate.staves().stream().allMatch(staff -> staff.get(0).tuplets().size() == 1
                && staff.get(0).tuplets().get(0).route() == null), "independent staves may reuse tuplet numbers");
        String boundary = start + note.formatted(1, opening) + "</measure>"
                + "<measure><print new-system='yes'/>" + note.formatted(2, "") + note.formatted(2, closing) + "</measure>";
        var splitScore = parse(boundary);
        var routes = new CrossTuplets(splitScore);
        var firstVisible = new java.util.BitSet();
        var secondVisible = new java.util.BitSet();
        routes.show(firstVisible, 0, 1);
        routes.show(secondVisible, 1, 2);
        check(firstVisible.cardinality() == 1 && firstVisible.get(0)
                && secondVisible.cardinality() == 1 && secondVisible.get(1),
                "cross-staff tuplet retains only the participating staff on each system");
        var split = Layout.engrave(splitScore, 100);
        var fragments = split.ink().stream().filter(Scene.TupletMark.class::isInstance)
                .map(Scene.TupletMark.class::cast).toList();
        check(fragments.size() == 2 && fragments.stream().filter(t -> t.label().equals("3")).count() == 1
                && fragments.stream().allMatch(Scene.TupletMark::bracket),
                "cross-staff tuplet carries its bracket across a system break");
        String nestedOpen = "<notations><tuplet type='start' number='1' bracket='yes'/>"
                + "<tuplet type='start' number='2' bracket='yes'/></notations>";
        String nestedClose = "<notations><tuplet type='stop' number='2'/><tuplet type='stop' number='1'/></notations>";
        var nested = parse(start + note.formatted(1, nestedOpen) + note.formatted(2, "") + note.formatted(2, nestedClose) + "</measure>");
        check(nested.staves().get(0).get(0).tuplets().stream().filter(t -> t.route() != null).count() == 2,
                "nested tuplets retain separate cross-staff routes");
        String nativeXml = """
                <museScore version="4.0"><Score><Staff id="1"><Measure><voice>
                  <Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes><bracketType>0</bracketType></Tuplet>
                  <Chord><BeamMode>begin</BeamMode><durationType>eighth</durationType><Note><pitch>67</pitch></Note></Chord>
                  <Chord><staffMove>1</staffMove><BeamMode>mid</BeamMode><durationType>eighth</durationType><Note><pitch>60</pitch></Note></Chord>
                  <Chord><staffMove>1</staffMove><BeamMode>end</BeamMode><durationType>eighth</durationType><Note><pitch>64</pitch></Note></Chord>
                  <endTuplet/></voice></Measure></Staff>
                  <Staff id="2"><Measure><voice><Clef><concertClefType>F</concertClefType></Clef></voice></Measure></Staff>
                </Score></museScore>
                """;
        var nativeScore = nativeScore(nativeXml);
        var nativeSpan = nativeScore.staves().get(0).get(0).tuplets().get(0);
        check(nativeSpan.route() != null && nativeSpan.route().voices().containsKey(1),
                "native moved chords participate in the logical tuplet");
        var whollyMoved = nativeScore(nativeXml.replace("<Chord><BeamMode>begin</BeamMode>",
                "<Chord><staffMove>1</staffMove><BeamMode>begin</BeamMode>"));
        var visible = new java.util.BitSet();
        new CrossTuplets(whollyMoved).show(visible, 0, 1);
        check(visible.cardinality() == 1 && visible.get(1),
                "a wholly moved native tuplet does not force an empty source staff to be printed");
        var nativeMark = firstTuplet(Layout.engrave(nativeScore, 100));
        check(!nativeMark.bracket() && nativeMark.label().equals("3"), "continuous cross-staff beam suppresses automatic bracket");
        String forced = nativeXml.replace("<bracketType>0</bracketType>", "<bracketType>1</bracketType>")
                .replace("<Score>", "<Score><Style><tupletDirection>1</tupletDirection>%s</Style>");
        var crossFlat = firstTuplet(Layout.engrave(nativeScore(forced.formatted("<tupletMaxSlope>0</tupletMaxSlope>")), 100));
        var crossRaised = firstTuplet(Layout.engrave(nativeScore(forced.formatted("<tupletMaxSlope>0</tupletMaxSlope>"
                + "<tupletVStemDistance>1.5</tupletVStemDistance><tupletVHeadDistance>1.5</tupletVHeadDistance>")), 100));
        check(crossFlat.bracket() && Math.abs(crossFlat.rise()) < 1e-8
                && Math.abs(crossRaised.y() - crossFlat.y() + 1) < 1e-8, "cross-staff brackets preserve authored slope and clearance");
    }

    private static void scaledTupletObstacles() {
        var mark = new Scene.TupletMark(3, 3, 17, 4, true, true, "3", true, true, -.5);
        for (double factor : new double[]{.65, 1.25}) {
            var scaled = (Scene.TupletMark) ScaledObstacles.collect(java.util.List.of(
                    new Scene.Scaled(5, 7, factor, java.util.List.of(mark)))).get(0);
            check(Math.abs(scaled.top() - (7 + factor * mark.top())) < 1e-8
                    && Math.abs(scaled.bottom() - (7 + factor * mark.bottom())) < 1e-8
                    && Math.abs(scaled.hook() - factor * mark.hook()) < 1e-8
                    && Math.abs(scaled.appearance().bracketWidth() - factor * mark.appearance().bracketWidth()) < 1e-8,
                    "scaled tuplet obstacles preserve the printed number and bracket bounds");
        }
    }

    private static void beamedTupletNumberClearance() throws Exception {
        String note = "<note><pitch><step>%s</step><octave>%d</octave></pitch><duration>1</duration>"
                + "<type>eighth</type><stem>up</stem><time-modification><actual-notes>3</actual-notes>"
                + "<normal-notes>2</normal-notes></time-modification><beam>%s</beam>%s</note>";
        String xml = "<measure><attributes><divisions>3</divisions></attributes>"
                + note.formatted("G", 4, "begin", "<notations><tuplet type='start' bracket='no' placement='above'/></notations>")
                + note.formatted("B", 4, "continue", "")
                + note.formatted("D", 5, "end", "<notations><tuplet type='stop'/></notations>") + "</measure>";
        var scene = Layout.engrave(parse(xml), 100);
        var number = firstTuplet(scene);
        var beam = scene.ink().stream().filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast)
                .findFirst().orElseThrow();
        double center = (number.left() + number.right()) / 2;
        double outside = beam.yAt(center) + Math.min(0, beam.thickness());
        check(!number.bracket() && number.above() && number.bottom() < outside
                && outside - number.y() > 1 && outside - number.y() < 1.6,
                "a number-only tuplet follows the beam at the label instead of its distant endpoints");
    }

    private static void nativeTupletSymbols() throws Exception {
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch></Note></Chord>";
        String input = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>"
                + "<tupletUseSymbols>1</tupletUseSymbols><tupletNumberType>1</tupletNumberType>"
                + "<tupletFontSize>%d</tupletFontSize></Style><Staff><Measure><voice>"
                + "<Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes></Tuplet>"
                + note.repeat(3) + "<endTuplet/></voice></Measure></Staff></Score></museScore>";
        for (int size : new int[]{6, 15}) {
            var scene = Layout.engrave(nativeScore(input.formatted(size)), 100);
            var mark = firstTuplet(scene);
            check(mark.label().equals("3:2") && mark.symbolScale() == 1
                    && Math.abs(mark.halfLabel() * 2 - 2.904) < 1e-8,
                    "native music-font tuplet ratio retains semantic digits and staff-relative size");
            var svg = Svg.render(scene, new byte[0]);
            check(svg.contains("&#59523;") && svg.contains("&#59530;") && svg.contains("&#59522;"),
                    "tuplet symbols use the engraving font in the shared output");
        }
    }

    private static void nativeTupletGeometry() throws Exception {
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>%d</pitch></Note></Chord>";
        String template = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>"
                + "<tupletDirection>%d</tupletDirection>%s</Style><Staff><Measure><voice>"
                + "<Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes></Tuplet>"
                + note.formatted(60) + note.formatted(64) + note.formatted(67)
                + "<endTuplet/></voice></Measure></Staff></Score></museScore>";
        var standard = firstTuplet(Layout.engrave(nativeScore(template.formatted(1, "")), 100));
        var flat = firstTuplet(Layout.engrave(nativeScore(template.formatted(1,
                "<tupletMaxSlope>0</tupletMaxSlope>")), 100));
        check(Math.abs(flat.rise()) < 1e-8 && standard.rise() != 0, "authored native tuplet slope cap");
        var inside = firstTuplet(Layout.engrave(nativeScore(template.formatted(1,
                "<tupletOutOfStaff>0</tupletOutOfStaff>")), 100));
        check(inside.y() > standard.y() && Math.abs(inside.rise()) > Math.abs(standard.rise()),
                "native tuplets can follow the stems inside the staff");
        var stems = firstTuplet(Layout.engrave(nativeScore(template.formatted(1,
                "<tupletVStemDistance>1.5</tupletVStemDistance>")), 100));
        check(Math.abs(standard.y() - stems.y() - 1) < .15, "authored stem-side tuplet clearance");
        var below = firstTuplet(Layout.engrave(nativeScore(template.formatted(2, "")), 100));
        var heads = firstTuplet(Layout.engrave(nativeScore(template.formatted(2,
                "<tupletVHeadDistance>1.5</tupletVHeadDistance>")), 100));
        check(heads.y() > below.y() + .15 && Math.abs(heads.rise()) > Math.abs(below.rise()),
                "authored notehead-side tuplet clearance");
    }

    private static void nativeTupletStyles() throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>%d</pitch></Note></Chord>";
        String source = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score>%s"
                + "<Staff><Measure><voice><Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes>"
                + "%s</Tuplet>" + chord.formatted(60) + chord.formatted(64) + chord.formatted(67)
                + "<endTuplet/></voice></Measure></Staff></Score></museScore>";
        var mark = firstTuplet(Layout.engrave(nativeScore(source.formatted("", "")), 110));
        check(mark.appearance().bracketWidth() == .1 && mark.hook() == .75
                && !mark.appearance().bold() && mark.appearance().italic(), "native tuplet defaults");
        String style = "<Style><tupletDirection>2</tupletDirection><tupletNumberType>1</tupletNumberType>"
                + "<tupletBracketType>1</tupletBracketType><tupletBracketWidth>.25</tupletBracketWidth>"
                + "<tupletBracketHookHeight>1.1</tupletBracketHookHeight><tupletFontSize>15</tupletFontSize>"
                + "<tupletFontFace>Arial</tupletFontFace><tupletFontStyle>1</tupletFontStyle></Style>";
        var styled = firstTuplet(Layout.engrave(nativeScore(source.formatted(style, "")), 110));
        check(!styled.above() && styled.bracket() && styled.label().equals("3:2")
                && styled.appearance().bracketWidth() == .25 && styled.hook() == -1.1,
                "tuplet inherits native bracket and number settings");
        check(styled.appearance().families().equals(java.util.List.of("Arial"))
                && styled.appearance().bold() && !styled.appearance().italic()
                && Math.abs(styled.appearance().numberScale() * 1.85 - 3) < 1e-8, "native tuplet font style");
        var local = firstTuplet(Layout.engrave(nativeScore(source.formatted(style,
                "<direction>1</direction><numberType>0</numberType><bracketType>2</bracketType>")), 110));
        check(local.above() && !local.bracket() && local.label().equals("3"), "tuplet item overrides inherited settings");
    }

    private static void tupletAppearance() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>eighth</type>";
        String tuplet = "<tuplet type='start' bracket='yes' placement='above' %s>%s</tuplet>";
        String xml = "<measure>" + note + "<notations>" + tuplet + "</notations></note>"
                + note + "</note>" + note + "<notations><tuplet type='stop'/></notations></note></measure>";
        var plain = firstTuplet(Layout.engrave(parse(xml.formatted("", "")), 110));
        var styled = Layout.engrave(parse(xml.formatted("color='#804080C0' relative-x='5' relative-y='20' line-shape='curved'",
                "<tuplet-actual><tuplet-number color='#008000' font-size='large' font-style='normal'>3</tuplet-number></tuplet-actual>")), 110);
        var mark = firstTuplet(styled);
        check(mark.appearance().color() == 0x804080c0 && mark.appearance().numberColor() == 0xff008000
                && mark.appearance().curved() && mark.appearance().bold() && !mark.appearance().italic(),
                "Independent tuplet bracket and number styling");
        check(Math.abs(mark.left() - plain.left() - .5) < 1e-6 && mark.size() > plain.size(),
                "Authored tuplet x position and number size");
        check(mark.y() < plain.y() - 1, "Authored tuplet vertical offset");
        String svg = Svg.render(styled, new byte[0]);
        check(svg.contains("color='#4080c0'") && svg.contains("color='#008000'") && svg.matches("(?s).*d=\u0027M[^\u0027]*C[^\u0027]*\u0027.*"),
                "Curved colored tuplet engraving");
        var typed = Layout.engrave(parse(xml.formatted("show-number='both' show-type='both'",
                "<tuplet-actual><tuplet-number>3</tuplet-number><tuplet-type>eighth</tuplet-type><tuplet-dot/></tuplet-actual>"
                + "<tuplet-normal><tuplet-number>2</tuplet-number><tuplet-type>quarter</tuplet-type></tuplet-normal>")), 110);
        var typedMark = firstTuplet(typed);
        check(typedMark.label().equals("3 \ueca7 \uecb7:2 \ueca5"), "Independent written tuplet beat glyphs and numbers");
        String typedSvg = Svg.render(typed, new byte[0]);
        check(typedSvg.contains("&#60581;") && typedSvg.contains("&#60599;") && typedSvg.contains("&#60583;"),
                "Music-font tuplet label and augmentation dot in SVG");
        var typesOnly = firstTuplet(Layout.engrave(parse(xml.formatted("show-number='none' show-type='actual'", "")), 110));
        check(typesOnly.label().equals("\ueca7"), "Tuplet note symbols can be displayed without numbers");
        String nativeXml = """
                <museScore><Score><Staff><Measure><voice>
                <Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes><bracketType>1</bracketType>
                  <direction>up</direction><color r="64" g="128" b="192"/>
                  <Number><color r="32" g="80" b="16"/><fontStyle>0</fontStyle></Number>%s</Tuplet>
                %s<endTuplet/></voice></Measure></Staff></Score></museScore>
                """;
        String chord = "<Chord><durationType>eighth</durationType><Note><pitch>67</pitch></Note></Chord>";
        var nativeScore = nativeScore(nativeXml.formatted("", chord.repeat(3)));
        var nativeMark = firstTuplet(Layout.engrave(nativeScore, 90));
        check(nativeMark.label().equals("3") && nativeMark.appearance().numberColor() == 0xff205010
                && nativeMark.appearance().color() == 0xff4080c0 && !nativeMark.appearance().bold(),
                "Native tuplet number appearance retains automatic number");
        var hidden = nativeScore(nativeXml.formatted("<visible>0</visible>", chord.repeat(3)));
        check(Layout.engrave(hidden, 90).ink().stream().noneMatch(Scene.TupletMark.class::isInstance)
                && hidden.staves().get(0).get(0).events().equals(nativeScore.staves().get(0).get(0).events()),
                "Hidden native tuplet preserves scaled duration");
    }

    private static void tupletBreaks() throws Exception {
        String opening = "<measure><attributes><divisions>3</divisions></attributes>";
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>eighth</type>";
        String start = note + "<notations><tuplet type='start' placement='below' bracket='yes' show-number='both'/>"
                + "</notations></note>";
        String stop = note + "<notations><tuplet type='stop'/></notations></note>";
        String ascending = opening + start + note + "</note>" + stop.replace(">G<", ">A<") + "</measure>";
        var up = firstTuplet(Layout.engrave(parse(ascending), 110));
        check(up.rise() == -.5 && up.yAt(up.left()) == up.y() + .25 && up.yAt(up.right()) == up.y() - .25,
                "below bracket follows upward step");
        String descending = ascending.replace(">A<", ">F<").replace("below", "above").replace("eighth", "quarter");
        var down = firstTuplet(Layout.engrave(parse(descending), 110));
        check(down.above() && down.rise() == .5, "above bracket follows downward step");
        String leap = ascending.replace(">A</step><octave>4", ">A</step><octave>6").replace("eighth", "quarter");
        var steep = firstTuplet(Layout.engrave(parse(leap), 110));
        check(steep.rise() < 0 && steep.rise() >= -1.5, "limit steep bracket");
        var moved = new java.util.ArrayList<Scene.Ink>();
        moved.add(up);
        StaffShift.move(moved, new java.util.ArrayList<>(), 3, 7);
        var shifted = (Scene.TupletMark) moved.get(0);
        check(shifted.rise() == up.rise() && shifted.yAt(up.left() + 3) == up.yAt(up.left()) + 7,
                "preserve slope when positioning staff");
        String beamed = ascending.replace("below", "above").replace("<type>eighth</type>",
                "<type>eighth</type><stem>up</stem>").replaceFirst("<notations>", "<beam>begin</beam><notations>")
                .replace("</stem></note>", "</stem><beam>continue</beam></note>")
                .replace("</stem><notations>", "</stem><beam>end</beam><notations>");
        Scene group = Layout.engrave(parse(beamed), 110);
        var markAbove = firstTuplet(group);
        var beam = group.ink().stream().filter(Scene.Beam.class::isInstance)
                .map(Scene.Beam.class::cast).findFirst().orElseThrow();
        double gap = beam.y() - markAbove.yAt(beam.x());
        check(gap >= 1 && markAbove.rise() < 0
                && Math.abs(gap - (beam.endY() - markAbove.yAt(beam.endX()))) < .001, "bracket parallel to beam");
        String joined = opening + start + "</measure><measure>" + note + "</note>" + stop + "</measure>";
        Scene scene = Layout.engrave(parse(joined), 110);
        var marks = scene.ink().stream().filter(Scene.TupletMark.class::isInstance)
                .map(Scene.TupletMark.class::cast).toList();
        check(marks.size() == 1 && marks.get(0).label().equals("3:2") && !marks.get(0).above()
                && marks.get(0).leftHook() && marks.get(0).rightHook(), "joined tuplet across barline");
        var pages = Layout.pages(parse(joined.replace("</measure><measure>", "</measure><measure><print new-page='yes'/>")),
                110, 80);
        check(pages.size() == 2, "tuplet page turn");
        for (var page : pages) {
            var mark = page.scene().ink().stream().filter(Scene.TupletMark.class::isInstance)
                    .map(Scene.TupletMark.class::cast).findFirst().orElseThrow();
            check(mark.rise() == 0 && mark.leftHook() == (page.first() == 0) && mark.rightHook() == (page.first() == 1)
                    && mark.label().isEmpty() == (page.first() == 1), "open fragment ends and single label");
        }
        Score truncated = parse(joined.replace(stop, note + "</note>"));
        check(truncated.staves().get(0).stream().allMatch(b -> b.tuplets().isEmpty()), "unclosed MusicXML span");
        String hidden = joined.replace("bracket='yes'", "bracket='no'").replace("'both'", "'none'");
        check(Layout.engrave(parse(hidden), 110).ink().stream().noneMatch(Scene.TupletMark.class::isInstance),
                "explicitly suppressed tuplet");
        String inner = "<tuplet type='start' number='2' bracket='yes' show-number='both' placement='below'>"
                + "<tuplet-actual><tuplet-number>5</tuplet-number></tuplet-actual>"
                + "<tuplet-normal><tuplet-number>4</tuplet-number></tuplet-normal></tuplet>";
        String nested = opening + start + note + "<notations>" + inner + "</notations></note>"
                + (note + "</note>").repeat(3) + note + "<notations><tuplet number='2' type='stop'/></notations></note>"
                + stop + "</measure>";
        var layer = Layout.engrave(parse(nested), 110).ink().stream().filter(Scene.TupletMark.class::isInstance)
                .map(Scene.TupletMark.class::cast).toList();
        check(layer.size() == 2 && layer.get(0).label().equals("5:4") && layer.get(1).label().equals("3:2")
                && layer.get(1).y() - layer.get(0).y() > 2, "separate inner and outer brackets");
    }

    private static void octaveScopes() throws Exception {
        String first = "<note><pitch><step>C</step><octave>6</octave></pitch><duration>1</duration>"
                + "<voice>1</voice><type>quarter</type></note>";
        String second = first.replace("<octave>6", "<octave>4").replace("<voice>1", "<voice>2");
        String start = "<direction><direction-type><octave-shift type='down' number='1'/></direction-type>"
                + "<voice>1</voice></direction>";
        String stop = start.replace("type='down'", "type='stop'");
        String other = start.replace("type='down'", "type='up' size='15'").replace("<voice>1", "<voice>2");
        String endOther = other.replace("type='up'", "type='stop'");
        var score = parse("<measure>" + start + first.repeat(3) + stop + first
                + "<backup><duration>4</duration></backup>" + second + other + second.repeat(2) + endOther + second
                + "</measure>");
        var notes = score.staves().get(0).get(0).events();
        check(notes.stream().filter(e -> e.voice().equals("1")).map(Event::step).toList()
                .equals(java.util.List.of(35, 35, 35, 42)), "octave range retains its own voice");
        check(notes.stream().filter(e -> e.voice().equals("2")).map(Event::step).toList()
                .equals(java.util.List.of(28, 42, 42, 28)), "overlapping reused number resolves a separate voice");
        var fragments = Scene.leaves(Layout.engrave(score, 100).ink()).filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).toList();
        check(fragments.size() == 2 && fragments.stream().allMatch(Scene.Ottava::end)
                && fragments.stream().anyMatch(Scene.Ottava::below)
                && fragments.stream().anyMatch(o -> !o.below()), "independent printed octave ranges");

        // A numbered voice scope adds to the staff-wide shift and ends independently.
        String outer = start.replace("<voice>1</voice>", "");
        String inner = start.replace("number='1'", "number='2' size='15'");
        String innerEnd = inner.replace("type='down'", "type='stop'").replace("<voice>1</voice>", "");
        var nested = parse("<measure>" + outer + first + inner + first + innerEnd + first
                + outer.replace("type='down'", "type='stop'") + first + "</measure>");
        check(nested.staves().get(0).get(0).events().stream().map(Event::step).toList()
                .equals(java.util.List.of(35, 21, 35, 42)), "nested range restores underlying shift");

        // A hidden octave line still changes the displayed pitch.
        var hidden = parse("<measure>" + start.replace("<direction>", "<direction print-object='no'>")
                + first + stop + first + "</measure>");
        check(hidden.staves().get(0).get(0).events().stream().map(Event::step).toList()
                .equals(java.util.List.of(35, 42)), "hidden octave shift retains pitch meaning");
        check(Scene.leaves(Layout.engrave(hidden, 80).ink()).noneMatch(Scene.Ottava.class::isInstance),
                "hidden octave shift has no printed fragment");

        // Offsets address musical time, even when the direction appears after notes.
        var delayed = parse("<measure>" + first + first
                + start.replace("<voice>", "<offset>-2</offset><voice>") + stop + first + "</measure>");
        check(delayed.staves().get(0).get(0).events().stream().map(Event::step).toList()
                .equals(java.util.List.of(35, 35, 42)), "octave shift endpoints sorted by written time");
        var styled = parse("<measure>" + start.replace("number='1'", "number='1' dash-length='9' space-length='7'"
                + " font-size='15' relative-x='5' default-y='80'") + first.repeat(2) + stop + "</measure>");
        var printed = Scene.leaves(Layout.engrave(styled, 80).ink()).filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
        double glyphSize = styled.paper().spaceMm() * OctaveGlyph.SIZE * 72 / 25.4;
        check(Math.abs(printed.style().glyphScale() - 15 / glyphSize) < 1e-8 && printed.style().line().stroke().ink() == .9
                && printed.style().line().stroke().gap() == .7, "authored MusicXML octave line style");

        String continuation = start.replace("type='down'", "type='continue' color='#0033CC' dash-length='9' relative-x='5'");
        String split = "<measure>" + start + first.repeat(2) + "</measure><measure><print new-system='yes'/>"
                + continuation + first.repeat(2) + stop + first + "</measure>";
        var continued = parse(split);
        var splitNotes = continued.staves().get(0).stream().flatMap(bar -> bar.events().stream())
                .map(Event::step).toList();
        check(splitNotes.equals(java.util.List.of(35, 35, 35, 35, 42)), "continuation leaves octave pitch scope intact");
        var splitFragments = Scene.leaves(Layout.engrave(continued, 100).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(splitFragments.size() == 2 && !splitFragments.get(0).end()
                && splitFragments.get(1).end() && splitFragments.get(1).label().equals("8va")
                && splitFragments.get(1).argb() == 0xff0033cc
                && splitFragments.get(1).style().line().stroke().ink() == .9
                && splitFragments.get(1).style().line().stroke().gap() == StrokePattern.OCTAVE.gap(),
                "written continuation updates the next fragment's appearance");
        var hiddenOpening = parse(split.replace(start, start.replace("<direction>", "<direction print-object='no'>")));
        check(Scene.leaves(Layout.engrave(hiddenOpening, 100).ink()).noneMatch(Scene.Ottava.class::isInstance),
                "a continuation inherits an invisible opening range");
        var hiddenContinuation = parse(split.replace(continuation,
                continuation.replace("<direction>", "<direction print-object='no'>")));
        var firstOnly = Scene.leaves(Layout.engrave(hiddenContinuation, 100).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(firstOnly.size() == 1 && !firstOnly.get(0).end(), "authored hidden continuation suppresses only its fragment");
        var reflowed = Scene.leaves(Layout.engrave(Reflow.ALL.apply(continued, false), 180).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(reflowed.size() == 1 && reflowed.get(0).argb() == NoteColors.BLACK,
                "reflow does not add a redundant octave fragment");

        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch></Note></Chord>";
        String nativeOpen = "<museScore><Score><Staff><Measure><voice>";
        String nativeClose = "</voice></Measure></Staff></Score></museScore>";
        String openOne = "<Spanner type='Ottava'><Ottava><subtype>8va</subtype></Ottava>"
                + "<next><location><fractions>1/2</fractions></location></next></Spanner>";
        String openTwo = openOne.replace("8va", "15mb");
        String close = "<Spanner type='Ottava'><prev><location><fractions>-1/2</fractions></location></prev></Spanner>";
        var nativeOverlap = nativeScore(nativeOpen + openOne + chord + openTwo + chord
                + close + chord + close + chord + nativeClose);
        var nativeFragments = Scene.leaves(Layout.engrave(nativeOverlap, 100).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(nativeFragments.size() == 2 && nativeFragments.get(0).label().equals("8va")
                && nativeFragments.get(1).label().equals("15mb")
                && nativeFragments.get(0).endX() < nativeFragments.get(1).endX(),
                "native octave brackets match reciprocal locations");
        var legacyOverlap = nativeScore(nativeOpen + "<Ottava id='3'><subtype>8va</subtype></Ottava>" + chord
                + "<Ottava id='4'><subtype>15mb</subtype></Ottava>" + chord + "<endSpanner id='3'/>" + chord
                + "<endSpanner id='4'/>" + chord + nativeClose);
        var legacyFragments = Scene.leaves(Layout.engrave(legacyOverlap, 100).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(legacyFragments.size() == 2 && legacyFragments.get(0).label().equals("8va")
                && legacyFragments.get(1).label().equals("15mb"), "legacy octave ids match non-LIFO endpoints");
        var hiddenNative = nativeScore(nativeOpen + openOne.replace("<Ottava>", "<Ottava><visible>0</visible>")
                + chord.repeat(2) + close + chord + nativeClose);
        check(Scene.leaves(Layout.engrave(hiddenNative, 100).ink()).noneMatch(Scene.Ottava.class::isInstance),
                "native hidden octave scope has no printed fragment");
    }

    private static void legacyOctavePosition() throws Exception {
        String source = """
                <museScore version="2.06"><Score>
                  <Staff id="1"><Measure><Rest><durationType>quarter</durationType></Rest></Measure></Staff>
                  <Staff id="2"><Measure><Ottava id="1"><subtype>8va</subtype>%s</Ottava>
                    <Chord><move>-1</move><durationType>quarter</durationType>
                      <Note><pitch>72</pitch><tpc>14</tpc></Note></Chord>
                    <endSpanner id="1"/>
                  </Measure></Staff>
                </Score></museScore>
                """;
        String segment = "<Segment><subtype>0</subtype><pos x='60' y='-12'/></Segment>";
        Score positioned = nativeScore(source.formatted(segment));
        var upper = positioned.staves().get(0).get(0);
        var lower = positioned.staves().get(1).get(0);
        check(upper.events().stream().anyMatch(e -> e.step() != null) && lower.events().isEmpty(),
                "cross-staff note keeps its written staff");
        check(upper.directions().stream().noneMatch(d -> d.mark() == Mark.OCTAVE)
                && lower.directions().stream().anyMatch(d -> d.mark() == Mark.OCTAVE
                && d.placement().staffY() == -12 && !d.placement().automatic()),
                "a fixed legacy octave remains on its authored staff");
        var scene = Layout.engrave(positioned, 100);
        var rules = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        var octave = Scene.leaves(scene.ink()).filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
        check(Math.abs(octave.y() - rules.get(5) + 12) < 1e-8 && octave.end()
                && rules.get(5) - rules.get(4) >= 12
                && octave.style().edgeAligned()
                && octave.style().glyphBaseline(false) == OctaveGlyph.ASCENT * octave.style().glyphScale(),
                "legacy octave keeps its source vertical position and reserves inter-staff clearance");
        Score automatic = nativeScore(source.formatted(""));
        check(automatic.staves().get(0).get(0).directions().stream().anyMatch(d -> d.mark() == Mark.OCTAVE),
                "unpositioned octave still follows cross-staff notes");
        var below = nativeScore(source.formatted(segment.replace("-12", "8")).replace("8va", "8vb"));
        var belowScene = Layout.engrave(below, 100);
        var belowRules = Scene.leaves(belowScene.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        var belowOctave = Scene.leaves(belowScene.ink()).filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
        check(belowOctave.below() && Math.abs(belowOctave.y() - belowRules.get(5) - 8) < 1e-8
                && belowOctave.style().edgeAligned()
                && belowOctave.style().glyphBaseline(true) == .05 * belowOctave.style().glyphScale(),
                "legacy below-staff octave position uses the staff top as its origin");
    }

    private static void legacyOctaveSegments() throws Exception {
        String chord = "<Chord><durationType>whole</durationType><Note><pitch>72</pitch><tpc>14</tpc></Note></Chord>";
        String turn = "<LayoutBreak><subtype>line</subtype></LayoutBreak>";
        String source = """
                <museScore version="2.06"><Score><Staff id="1">
                  <Measure><Ottava id="1"><subtype>8va</subtype>
                    <Segment><subtype>1</subtype><pos x="10" y="-6"/></Segment>
                    <Segment><subtype>2</subtype><pos x="5" y="-9"/></Segment>
                    <Segment><subtype>3</subtype><pos x="5" y="-12"/></Segment>
                  </Ottava>%s%s</Measure>
                  <Measure>%s%s</Measure>
                  <Measure>%s<endSpanner id="1"/></Measure>
                </Staff></Score></museScore>
                """.formatted(chord, turn, chord, turn, chord);
        Score score = nativeScore(source);
        var scene = Layout.engrave(score, 100);
        var rules = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        var lines = Scene.leaves(scene.ink()).filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(lines.size() == 3, "three authored legacy octave fragments");
        for (int i = 0; i < lines.size(); i++) {
            var octave = lines.get(i);
            check(Math.abs(octave.y() - rules.get(5 * i) + 6 + 3 * i) < 1e-8
                    && octave.end() == (i == 2), "legacy fragment preserves its own vertical position");
        }
        var reflowed = Layout.engrave(Reflow.ALL.apply(score, false), 100);
        var single = Scene.leaves(reflowed.ink()).filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(single.size() == 1 && single.get(0).end(), "reflow uses the first position for a joined octave bracket");
    }

    private static void nativeOctaveClearance() throws Exception {
        String source = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style><ottavaMinDistance>%s</ottavaMinDistance></Style>
                  <Part><Staff id="1"><StaffType group="pitched"/></Staff><Instrument id="piano"/></Part>
                  <Staff id="1"><Measure><voice>
                    <Spanner type="Ottava"><Ottava><subtype>%s</subtype></Ottava>
                      <next><location><fractions>3/4</fractions></location></next></Spanner>
                    %s
                    <Spanner type="Ottava"><prev><location><fractions>-3/4</fractions></location></prev></Spanner>
                    %s
                  </voice></Measure></Staff></Score></museScore>
                """;
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>%d</pitch><tpc>%d</tpc></Note></Chord>";
        for (boolean below : new boolean[]{false, true}) {
            String label = below ? "8vb" : "8va";
            String normal = chord.formatted(below ? 64 : 76, 18);
            String extreme = chord.formatted(below ? 47 : 93, below ? 19 : 17);
            String underLabel = extreme + normal.repeat(2), underDash = normal + extreme + normal;
            double labelY = octaveY(nativeScore(source.formatted(".7", label, underLabel, normal)));
            double dashY = octaveY(nativeScore(source.formatted(".7", label, underDash, normal)));
            check(Math.abs(Math.abs(labelY - dashY) - 1.5) < .15,
                    "native octave label reserves its exact local ink beyond the dash");
            double close = octaveY(nativeScore(source.formatted(".3", label, underDash, normal)));
            double distant = octaveY(nativeScore(source.formatted("1.5", label, underDash, normal)));
            check(Math.abs(Math.abs(distant - close) - 1.2) < .01,
                    "native octave clearance follows authored minimum distance");
        }
    }

    private static void nativeOctaveBeamAndContinuation() throws Exception {
        String source = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style/>
                  <Part><Staff id="1"><StaffType group="pitched"/></Staff><Instrument id="piano"/></Part>
                  <Staff id="1"><Measure><voice>
                    <Spanner type="Ottava"><Ottava><subtype>8va</subtype></Ottava>
                      <next><location><fractions>1/2</fractions></location></next></Spanner>
                    %s
                    <Spanner type="Ottava"><prev><location><fractions>-1/2</fractions></location></prev></Spanner>
                    <Rest><durationType>half</durationType></Rest>
                  </voice></Measure></Staff></Score></museScore>
                """;
        StringBuilder notes = new StringBuilder();
        int[] pitches = {60, 64, 67, 71}, classes = {14, 18, 15, 19};
        for (int i = 0; i < pitches.length; i++) notes.append("""
                <Chord><durationType>eighth</durationType><StemDirection>up</StemDirection><BeamMode>%s</BeamMode>
                <Note><pitch>%d</pitch><tpc>%d</tpc></Note></Chord>
                """.formatted(i == 0 ? "begin" : "mid", pitches[i], classes[i]));
        check(Math.abs(octaveY(nativeScore(source.formatted(notes))) + 2.509) < .35,
                "sloped beam clearance uses its local edge beneath the octave label");
        String quarter = "<Chord><durationType>quarter</durationType><Note><pitch>76</pitch><tpc>18</tpc></Note></Chord>";
        String turn = "<LayoutBreak><subtype>line</subtype></LayoutBreak>";
        var continued = nativeScore("""
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style/>
                  <Part><Staff id="1"><StaffType group="pitched"/></Staff><Instrument id="piano"/></Part>
                  <Staff id="1"><Measure>%s<voice><Spanner type="Ottava"><Ottava><subtype>8va</subtype></Ottava>
                    <next><location><measures>2</measures></location></next></Spanner>%s</voice></Measure>
                  <Measure>%s<voice>%s</voice></Measure><Measure><voice>
                    <Spanner type="Ottava"><prev><location><measures>-2</measures></location></prev></Spanner>
                    %s</voice></Measure></Staff></Score></museScore>
                """.formatted(turn, quarter.repeat(4), turn, quarter.repeat(4), quarter.repeat(4)));
        var scene = Layout.pages(continued, continued.paper()).get(0).scene();
        var fragments = Scene.leaves(scene.ink()).filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(fragments.size() == 2 && Math.abs(fragments.get(1).x() - 12.883) < .3,
                "native octave continuation begins before the first occupied column");
    }

    private static double octaveY(Score score) {
        var scene = Layout.engrave(score, 100);
        var octave = Scene.leaves(scene.ink()).filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
        return octave.y() - scene.anchors().get(0).top();
    }

    private static void nativeOctaveOffsets() throws Exception {
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String source = """
                <museScore version="4.70"><programVersion>4.7.5</programVersion><Score><Style/>
                  <Staff id="1"><Measure><voice>
                    <Spanner type="Ottava"><Ottava><subtype>%s</subtype>%s</Ottava>
                      <next><location><fractions>1/2</fractions></location></next></Spanner>
                    %s
                    <Spanner type="Ottava"><prev><location><fractions>-1/2</fractions></location></prev></Spanner>
                    %s
                  </voice></Measure></Staff></Score></museScore>
                """;
        for (boolean below : new boolean[]{false, true}) {
            String label = below ? "8vb" : "8va";
            String offset = "<Segment><subtype>0</subtype><offset x='2' y='%s'/><off2 x='3' y='2'/></Segment>"
                    .formatted(below ? "8" : "-8");
            var base = Layout.engrave(nativeScore(source.formatted(label, "", note.repeat(2), note.repeat(2))), 100);
            var shifted = Layout.engrave(nativeScore(source.formatted(label, offset, note.repeat(2), note.repeat(2))), 100);
            var original = Scene.leaves(base.ink()).filter(Scene.Ottava.class::isInstance)
                    .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
            var octave = Scene.leaves(shifted.ink()).filter(Scene.Ottava.class::isInstance)
                    .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
            double top = shifted.anchors().get(0).top();
            check(Math.abs(octave.x() - original.x() - 2) < 1e-8
                    && Math.abs(octave.endX() - original.endX() - 5) < 1e-8,
                    "native octave segment offset translates both ends and extends the terminal anchor");
            check(Math.abs(octave.y() - top - (below ? 12 : -8)) < 1e-8 && octave.below() == below,
                    "modern octave offset respects staff-edge coordinates");
            String near = "<Segment><subtype>0</subtype><offset x='0' y='%s'/></Segment>".formatted(below ? "1" : "-1");
            var automatic = Layout.engrave(nativeScore(source.formatted(label, near, note.repeat(2), note.repeat(2))), 100);
            var autoLine = Scene.leaves(automatic.ink()).filter(Scene.Ottava.class::isInstance)
                    .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
            check(Math.abs(autoLine.y() - automatic.anchors().get(0).top()
                    - (original.y() - base.anchors().get(0).top())) < 1e-8, "native octave default autoplace avoids ink");
            String manual = near.replace("<subtype>0</subtype>", "<subtype>0</subtype><autoplace>0</autoplace>");
            var fixed = Layout.engrave(nativeScore(source.formatted(label, manual, note.repeat(2), note.repeat(2))), 100);
            var fixedLine = Scene.leaves(fixed.ink()).filter(Scene.Ottava.class::isInstance)
                    .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
            check(Math.abs(fixedLine.y() - fixed.anchors().get(0).top() - (below ? 5 : -1)) < 1e-8,
                    "disabled segment autoplace honors the exact authored position");
            String field = below ? "ottavaPosBelow" : "ottavaPosAbove";
            String style = "<Style><" + field + " x='2' y='" + (below ? 8 : -8) + "'/></Style>";
            String styledSource = source.replace("<Style/>", style);
            var styled = Layout.engrave(nativeScore(styledSource.formatted(label, "", note.repeat(2), note.repeat(2))), 100);
            var styledLine = Scene.leaves(styled.ink()).filter(Scene.Ottava.class::isInstance)
                    .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
            check(Math.abs(styledLine.x() - original.x() - 2) < 1e-8
                    && Math.abs(styledLine.endX() - original.endX() - 2) < 1e-8
                    && Math.abs(styledLine.y() - styled.anchors().get(0).top() - (below ? 12 : -8)) < 1e-8,
                    "native octave style placement applies to both anchors and staff edge");
            String extension = "<Segment><subtype>0</subtype><off2 x='3' y='2'/></Segment>";
            var extended = Layout.engrave(nativeScore(styledSource.formatted(label, extension, note.repeat(2), note.repeat(2))), 100);
            var extendedLine = Scene.leaves(extended.ink()).filter(Scene.Ottava.class::isInstance)
                    .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
            check(Math.abs(extendedLine.x() - styledLine.x()) < 1e-8
                    && Math.abs(extendedLine.endX() - styledLine.endX() - 3) < 1e-8,
                    "native segment without offset inherits its style coordinates");
            String override = "<Segment><subtype>0</subtype><offset x='1' y='%s'/><off2 x='3' y='0'/></Segment>"
                    .formatted(below ? "4" : "-4");
            var overridden = Layout.engrave(nativeScore(styledSource.formatted(label, override, note.repeat(2), note.repeat(2))), 100);
            var overrideLine = Scene.leaves(overridden.ink()).filter(Scene.Ottava.class::isInstance)
                    .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
            check(Math.abs(overrideLine.x() - original.x() - 1) < 1e-8
                    && Math.abs(overrideLine.endX() - original.endX() - 4) < 1e-8
                    && Math.abs(overrideLine.y() - overridden.anchors().get(0).top() - (below ? 8 : -4)) < 1e-8,
                    "native segment offset overrides its style anchor");
        }
    }

    private static void octavesAndTuplets() throws Exception {
        String eighth = "<note><pitch><step>C</step><octave>6</octave></pitch><duration>1</duration>"
                + "<type>eighth</type><time-modification><actual-notes>3</actual-notes>"
                + "<normal-notes>2</normal-notes></time-modification>";
        String triplet = eighth + "<notations><tuplet type='start' bracket='yes'/></notations></note>"
                + eighth + "</note>" + eighth + "<notations><tuplet type='stop'/></notations></note>";
        String shift = "<direction><direction-type><octave-shift type='down' size='8'/></direction-type></direction>";
        Score score = parse("<measure><attributes><divisions>3</divisions></attributes>" + shift + triplet
                + "</measure><measure>" + triplet + shift.replace("down", "stop") + triplet + "</measure>");
        var bars = score.staves().get(0);
        check(bars.get(0).events().get(0).step() == 35 && bars.get(1).events().get(3).step() == 42,
                "octave shift and restore");
        check(bars.get(1).tuplets().size() == 2 && bars.get(1).tuplets().get(0).end().equals(new Time(1, 1)),
                "written triplet span");
        var scene = Layout.engrave(score, 100);
        check(scene.ink().stream().filter(Scene.TupletMark.class::isInstance).count() == 3, "tuplet labels");
        check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o && o.end()
                && o.label().equals("8va") && !o.below()), "octave line");
        String nativeShift = """
                <museScore><Score><Style><ottavaNumbersOnly>1</ottavaNumbersOnly></Style>
                <Staff><Measure><voice>
                  <Spanner type="Ottava"><Ottava><subtype>15mb</subtype>%s</Ottava></Spanner>
                  <Chord><durationType>quarter</durationType><Note><pitch>48</pitch></Note></Chord>
                  <Spanner type="Ottava"><prev/></Spanner>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (boolean abbreviated : new boolean[] {true, false}) {
            String override = abbreviated ? "" : "<numbersOnly>0</numbersOnly>";
            var shifted = Layout.engrave(nativeScore(nativeShift.formatted(override)), 80);
            String label = abbreviated ? "15" : "15mb";
            check(shifted.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o && o.end()
                    && o.below() && o.label().equals(label)), "octave style preserves direction and local override");
            check(Svg.render(shifted, new byte[0]).contains("&#" + (abbreviated ? 0xe514 : 0xe51d) + ";"),
                    "octave sign uses its music glyph");
        }
        var savedModern = nativeShift.formatted("").replace("<museScore>",
                "<museScore version='4.70'><programVersion>4.7.5</programVersion>")
                .replace("<Style><ottavaNumbersOnly>1</ottavaNumbersOnly></Style>", "");
        check(Layout.engrave(nativeScore(savedModern), 80).ink().stream().anyMatch(op -> op instanceof Scene.Ottava o
                && o.label().equals("15")), "saved modern native files inherit numeric octave labels");
        String styledShift = nativeShift.formatted("""
                <lineStyle>solid</lineStyle><lineWidth>0.28</lineWidth>
                <endHookType>1</endHookType><endHookHeight>-2.1</endHookHeight>
                <beginText><text>lower</text></beginText>
                """);
        var authored = Layout.engrave(nativeScore(styledShift), 80);
        var octaveLine = authored.ink().stream().filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
        check(octaveLine.label().equals("lower") && octaveLine.style().line().stroke().solid()
                && Math.abs(octaveLine.style().line().width() - .28) < 1e-8
                && Math.abs(octaveLine.style().line().end().up() - 2.1) < 1e-8, "custom octave label and stroke");
        var large = Layout.engrave(nativeScore(styledShift.replace("<ottavaNumbersOnly>",
                "<ottavaMusicalSymbolSize>15</ottavaMusicalSymbolSize><ottavaNumbersOnly>")), 80);
        check(large.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o && o.style().glyphScale() == 1.5),
                "native octave music symbol size");
        var bare = Layout.engrave(nativeScore(styledShift.replace(
                "<Style><ottavaNumbersOnly>1</ottavaNumbersOnly></Style>", "")), 80);
        check(bare.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o && o.style().glyphScale() == 1.25),
                "native octave size without an authored style");
        var offset = Layout.engrave(nativeScore(styledShift.replace("<endHookHeight>-2.1</endHookHeight>",
                "<endHookHeight>-2.1</endHookHeight><Segment><off2 x='-1.2' y='0'/></Segment>")), 80);
        var shortened = offset.ink().stream().filter(Scene.Ottava.class::isInstance)
                .map(Scene.Ottava.class::cast).findFirst().orElseThrow();
        check(Math.abs(octaveLine.endX() - shortened.endX() - 1.2) < 1e-8, "authored octave endpoint offset");
        var hiddenLine = Layout.engrave(nativeScore(styledShift.replace("<lineWidth>", "<lineVisible>0</lineVisible><lineWidth>")), 80);
        check(hiddenLine.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o
                && !o.style().visible() && o.label().equals("lower")), "octave line visibility independent of label");
        var continuation = nativeShift.formatted("""
                <beginText><text><sym>quindicesima</sym></text></beginText>
                <continueText><text><sym>quindicesimaBassa</sym></text></continueText>
                """).replace("<Spanner type=\"Ottava\"><prev/></Spanner>",
                "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure><Measure><voice>"
                        + "<Chord><durationType>quarter</durationType><Note><pitch>48</pitch></Note></Chord>"
                        + "<Spanner type=\"Ottava\"><prev/></Spanner>");
        var fragments = Scene.leaves(Layout.engrave(nativeScore(continuation), 80).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(fragments.size() == 2 && fragments.get(0).label().equals("15") && !fragments.get(0).end()
                && fragments.get(1).label().equals("15mb") && fragments.get(1).end()
                && fragments.get(0).style().line().end().equals(DirectionLine.End.NONE), "authored octave continuation");
        String nativeDefault = continuation.replace("<beginText><text><sym>quindicesima</sym></text></beginText>", "")
                .replace("<continueText><text><sym>quindicesimaBassa</sym></text></continueText>", "");
        var repeated = Scene.leaves(Layout.engrave(nativeScore(nativeDefault), 80).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(repeated.size() == 2 && repeated.stream().allMatch(o -> o.label().equals("15")),
                "native octave labels repeat their default across systems");
        String nativeStyle = nativeDefault.replace("</Style>",
                "<ottava15MBnoText>&lt;sym&gt;quindicesimaBassa&lt;/sym&gt;</ottava15MBnoText>"
                        + "<ottava15MBnoContinueText></ottava15MBnoContinueText></Style>");
        var styled = Scene.leaves(Layout.engrave(nativeScore(nativeStyle), 80).ink())
                .filter(Scene.Ottava.class::isInstance).map(Scene.Ottava.class::cast).toList();
        check(styled.size() == 2 && styled.get(0).label().equals("15mb") && styled.get(1).label().isEmpty(),
                "native global octave style preserves independent opening and continuation text");
        for (double length : new double[] {.4, 1.2, 4.69, 17.84, 101.2}) {
            var pattern = StrokePattern.octave(length);
            if (length < 1.3) check(pattern.solid(), "short octave stroke stays visible");
            else {
                double repeats = (length - pattern.ink()) / (pattern.ink() + pattern.gap());
                check(repeats >= 1 && Math.abs(repeats - Math.rint(repeats)) < 1e-8,
                        "last octave dash ends at the hook");
            }
        }
        var boundary = Layout.engrave(parse("<measure><attributes><divisions>3</divisions></attributes>"
                + shift + triplet + "</measure><measure>" + shift.replace("down", "stop")
                + triplet + "</measure>"), 100);
        double last = boundary.anchors().get(2).x(), next = boundary.anchors().get(3).x();
        check(boundary.ink().stream().anyMatch(op -> op instanceof Scene.Ottava o && o.end()
                && o.endX() > last && o.endX() < next && boundary.ink().stream().anyMatch(
                part -> part instanceof Scene.Line l && l.x() == l.endX() && !l.stem()
                        && l.x() > o.endX() && l.x() < next)), "octave hook precedes the barline");
    }
}
