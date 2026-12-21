package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

final class VoiceLayoutTest {
    static void run() throws Exception {
        voices();
        timedVoices();
        overlappingVoiceFlags();
        shaftsClearOtherVoiceHeads();
        adjacentFlagsAndSplitSigns();
        restPlacement();
        restsClearIsolatedShafts();
        restsClearFinalBeams();
        flagsClearLedgerRules();
        graceVoiceClearance();
        beamedShaftsClearFlags();
        dotAppearance();
        wideDotClearance();
        scaledDotRows();
        legacyDotAppearance();
        verticalSpace();
        inferredNotation();
        multipleRests();
        repeatBoundaries();
    }

    private static void timedVoices() throws Exception {
        String attributes = "<attributes><divisions>2</divisions><time><beats>4</beats><beat-type>4</beat-type></time>"
                + "<clef><sign>G</sign><line>2</line></clef></attributes>";
        String quarter = "<note><pitch><step>F</step><octave>5</octave></pitch><duration>2</duration>"
                + "<voice>1</voice><type>quarter</type></note>";
        String lower = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration>"
                + "<voice>2</voice><type>quarter</type></note>";
        String backup = "<backup><duration>8</duration></backup>";
        String gap = "<forward><duration>2</duration><voice>2</voice></forward>";
        var score = parse("<measure>" + attributes + quarter.repeat(4) + backup + gap + lower + "</measure>");
        check(voiceOneDirections(score).equals(List.of(-1, 1, -1, -1)),
                "a sparse second voice changes stem direction only during its occupied interval");
        String rest = "<note><rest/><duration>2</duration><voice>2</voice><type>quarter</type></note>";
        score = parse("<measure>" + attributes + quarter.repeat(4) + backup + rest + lower + rest.repeat(2) + "</measure>");
        check(voiceOneDirections(score).equals(List.of(1, 1, 1, 1)),
                "visible rests retain the polyphonic stem side");
        String hidden = rest.replace("<note>", "<note print-object='no'>");
        score = parse("<measure>" + attributes + quarter.repeat(4) + backup + hidden + lower + hidden.repeat(2) + "</measure>");
        check(voiceOneDirections(score).equals(List.of(-1, 1, -1, -1)),
                "hidden rests do not force polyphonic stem direction");
        String hiddenNote = lower.replace("<note>", "<note print-object='no'>");
        score = parse("<measure>" + attributes + quarter.repeat(4) + backup + gap + hiddenNote + "</measure>");
        check(voiceOneDirections(score).equals(List.of(-1, -1, -1, -1)),
                "hidden notes do not force visible voices to adopt polyphonic stems");
        String held = lower.replace("duration>2", "duration>4").replace("type>quarter", "type>half");
        score = parse("<measure>" + attributes + quarter.repeat(4) + backup + gap + held + "</measure>");
        check(voiceOneDirections(score).equals(List.of(-1, 1, 1, -1)),
                "a sustained note forces voice stems throughout its occupied interval");
        String eighth = quarter.replace("duration>2", "duration>1").replace("type>quarter", "type>eighth")
                .replace("</note>", "<beam number='1'>%s</beam></note>");
        String beam = eighth.formatted("begin") + eighth.formatted("continue").repeat(2) + eighth.formatted("end");
        score = parse("<measure>" + attributes + beam.repeat(2) + backup + gap + lower + "</measure>");
        check(voiceOneDirections(score).equals(List.of(1, 1, 1, 1, -1, -1, -1, -1)),
                "a beam crossing the occupied interval retains the shared voice side");
    }

    private static List<Integer> voiceOneDirections(Score score) {
        return Chord.plan(score.staves().get(0).get(0)).stream().filter(chord -> chord.event().voice().equals("1"))
                .map(Chord::direction).toList();
    }

    private static void voices() throws Exception {
        String pitch = "<pitch><step>B</step><octave>4</octave></pitch>";
        String upper = "<note>" + pitch + "<duration>1</duration><voice>1</voice><type>quarter</type></note>";
        String lower = upper.replace("voice>1", "voice>2");
        String start = "<measure>" + upper + "<backup><duration>1</duration></backup>";
        String third = upper.replace("step>B", "step>G").replace("<note>", "<note><chord/>");
        for (String notes : List.of("<measure>" + upper + third, start + lower.replace("step>B", "step>G"))) {
            var stack = Layout.engrave(parse(notes + "</measure>"), 100);
            var heads = stack.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe0a4)
                    .map(Scene.Glyph.class::cast).toList();
            check(heads.size() == 2 && heads.stream().allMatch(g -> g.scale() == 1.08 && g.verticalScale() < 1),
                    "thirds retain optical width without vertical overlap");
            check(Svg.render(stack, new byte[0]).contains("transform='matrix(1 0 0 "), "SVG scales about the pitch");
        }
        var unison = Layout.engrave(parse(start + lower + "</measure>"), 100);
        check(unison.ink().stream().anyMatch(op -> op instanceof Scene.Glyph g && g.code() == 0xe0a4
                && g.verticalScale() == 1.08), "shared unison retains full optical height");
        var a = unison.anchors();
        check(a.size() == 2 && a.get(0).stem() == 1 && a.get(1).stem() == -1, "opposing stems");
        check(a.get(0).headX() == a.get(1).headX() && unison.ink().stream()
                .filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe0a4).count() == 1, "shared head");
        for (String other : java.util.List.of(lower.replace("step>B", "step>A"),
                lower.replace("quarter", "half").replace("duration>1", "duration>2"))) {
            var pair = Layout.engrave(parse(start + other + "</measure>"), 100).anchors();
            check(Math.abs(pair.get(0).headX() - pair.get(1).headX()) > 1, "displaced voices");
        }
        String pair = start + lower + "</measure>";
        String sharp = pair.replace("</step>", "</step><alter>1</alter>")
                .replace("</note>", "<accidental>sharp</accidental></note>");
        var same = Layout.engrave(parse(sharp), 100);
        check(same.ink().stream().filter(i -> i instanceof Scene.Glyph g && g.code() == 0xe262).count() == 1,
                "shared unison prints one sharp");
        var close = Layout.engrave(parse(sharp.replaceFirst("step>B", "step>C")
                .replaceFirst("octave>4", "octave>5")), 100);
        var signs = close.ink().stream().filter(i -> i instanceof Scene.Glyph g && g.code() == 0xe262)
                .map(Scene.Glyph.class::cast).toList();
        check(signs.size() == 2 && Math.abs(signs.get(0).x() - signs.get(1).x()) > 1,
                "accidentals in neighbouring voices use separate lanes");
        check(close.anchors().get(0).headX() < close.anchors().get(1).headX(), "seconds use inside stems");
        String dotted = pair.replaceFirst("</note>", "<dot/></note>");
        var unequal = Layout.engrave(parse(dotted), 100);
        var dot = unequal.ink().stream().filter(i -> i instanceof Scene.Glyph g && g.code() == 0xe1e7)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(unequal.anchors().stream().allMatch(h -> dot.x() > h.headX() + .8),
                "dot clears both heads of a split unison");
        var seconds = Layout.engrave(parse(pair.replaceFirst("step>B", "step>C").replaceFirst("octave>4", "octave>5")
                .replace("</note>", "<dot/></note>")), 100);
        var dots = seconds.ink().stream().filter(i -> i instanceof Scene.Glyph g && g.code() == 0xe1e7)
                .map(Scene.Glyph.class::cast).toList();
        check(dots.size() == 2 && Math.abs(dots.get(0).x() - dots.get(1).x()) < .001
                && Math.abs(dots.get(0).y() - dots.get(1).y()) >= 1, "dots align in separate spaces");

        var rest = Layout.engrave(parse(start + lower.replace(pitch, "<rest/>") + "</measure>"), 100).anchors();
        check(rest.get(1).y() - rest.get(0).y() >= 2, "lower rest clears upper voice");
        String begin = "<tied type='start'/>", end = "<tied type='stop'/>";
        String tied = upper.replace("</note>", "<notations>%s</notations></note>");
        var chain = parse("<measure>" + tied.formatted(begin) + tied.formatted(begin + end)
                + tied.formatted(end) + "</measure>");
        check(Layout.engrave(chain, 100).ink().stream().filter(Scene.Curve.class::isInstance).count() == 2,
                "end prior tie before opening next");
        var split = parse("<measure>" + tied.formatted(begin) + "</measure><measure><print new-system='yes'/>"
                + tied.formatted(end) + "</measure>");
        var ties = Layout.engrave(split, 80).ink().stream().filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).toList();
        check(ties.size() == 2 && ties.stream().allMatch(c -> Math.abs(c.leftLift()) <= .32 * (c.endX() - c.x())),
                "gentle short tie continuations");
    }

    private static void adjacentFlagsAndSplitSigns() throws Exception {
        String flagged = """
                <measure><attributes><divisions>4</divisions></attributes>
                <note><pitch><step>D</step><octave>5</octave></pitch><duration>2</duration><voice>1</voice>
                  <type>eighth</type><stem>up</stem></note>
                <backup><duration>2</duration></backup>
                <note><pitch><step>C</step><octave>4</octave></pitch><duration>3</duration><voice>2</voice>
                  <type>eighth</type><dot/><stem>up</stem></note>
                <note><chord/><pitch><step>E</step><octave>4</octave></pitch><duration>3</duration><voice>2</voice>
                  <type>eighth</type><dot/><stem>up</stem></note></measure>
                """;
        var flagScene = Layout.engrave(parse(flagged), 100);
        var flags = flagScene.ink().stream().filter(op -> op instanceof Scene.Glyph glyph && glyph.flag())
                .map(Scene.Glyph.class::cast).sorted(java.util.Comparator.comparingDouble(Scene.Glyph::x)).toList();
        check(flags.size() == 2 && flags.get(1).x() > VoiceClearance.flagRight(flags.get(0)),
                "independent upward flags on staggered shafts have distinct horizontal space");
        String split = """
                <measure><attributes><divisions>4</divisions></attributes>
                <note><pitch><step>B</step><alter>1</alter><octave>4</octave></pitch><duration>3</duration><voice>1</voice>
                  <type>eighth</type><dot/><accidental>sharp</accidental><stem>up</stem></note>
                <backup><duration>3</duration></backup>
                <note><pitch><step>F</step><octave>4</octave></pitch><duration>12</duration><voice>2</voice>
                  <type>half</type><dot/><stem>up</stem></note>
                <note><chord/><pitch><step>B</step><octave>4</octave></pitch><duration>12</duration><voice>2</voice>
                  <type>half</type><dot/><stem>up</stem></note></measure>
                """;
        var signScene = Layout.engrave(parse(split), 100);
        var flag = signScene.ink().stream().filter(op -> op instanceof Scene.Glyph glyph && glyph.flag())
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        var natural = signScene.ink().stream().filter(op -> op instanceof Scene.Glyph glyph && glyph.code() == 0xe261)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(natural.x() > VoiceClearance.flagRight(flag), "a split natural clears the preceding voice's flag");
    }

    private static void shaftsClearOtherVoiceHeads() throws Exception {
        String xml = """
                <measure><attributes><divisions>4</divisions></attributes>
                <note><pitch><step>B</step><octave>3</octave></pitch><duration>1</duration><voice>1</voice>
                  <type>16th</type><stem>down</stem></note>
                <backup><duration>1</duration></backup>
                <note><pitch><step>C</step><alter>1</alter><octave>5</octave></pitch><duration>16</duration>
                  <voice>2</voice><type>whole</type><accidental>sharp</accidental></note>
                <note><chord/><pitch><step>G</step><octave>5</octave></pitch><duration>16</duration>
                  <voice>2</voice><type>whole</type></note>
                <backup><duration>16</duration></backup>
                <note><pitch><step>E</step><octave>5</octave></pitch><duration>4</duration><voice>3</voice>
                  <type>quarter</type><stem>up</stem></note></measure>
                """;
        var scene = Layout.engrave(parse(xml), 100);
        var whole = scene.ink().stream().filter(op -> op instanceof Scene.Glyph glyph && glyph.code() == 0xe0a2)
                .map(Scene.Glyph.class::cast).toList();
        var shaft = scene.ink().stream().filter(op -> op instanceof Scene.Line line && line.stem()
                && line.endY() < line.y()).map(Scene.Line.class::cast).findFirst().orElseThrow();
        check(whole.size() == 2 && whole.stream().allMatch(glyph -> shaft.x() - shaft.thickness() / 2
                > glyph.x() + 1.688 * glyph.scale()), "a displaced quarter shaft clears the other voice's whole-note chord");
    }

    private static void overlappingVoiceFlags() throws Exception {
        String note = "<note><pitch><step>%s</step>%s<octave>4</octave></pitch>"
                + "<duration>%d</duration><voice>%d</voice><type>%s</type>%s</note>";
        String backup = "<backup><duration>%d</duration></backup>";
        String begin = "<measure><attributes><divisions>4</divisions></attributes>";
        String headConflict = begin + note.formatted("F", "", 2, 1, "eighth", "") + backup.formatted(2)
                + note.formatted("F", "", 4, 2, "quarter", "") + backup.formatted(4)
                + note.formatted("F", "", 8, 3, "half", "") + "</measure>";
        var heads = Layout.engrave(parse(headConflict), 100);
        var flag = heads.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.flag())
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(heads.anchors().get(2).headX() - .6 > VoiceClearance.flagRight(flag),
                "an eighth flag clears a displaced half-note head of another voice");
        String dotConflict = begin + note.formatted("G", "<alter>1</alter>", 6, 1, "quarter", "<dot/><accidental>sharp</accidental>")
                + backup.formatted(6) + note.formatted("F", "<alter>-1</alter>", 4, 2, "quarter", "<accidental>flat</accidental>")
                + backup.formatted(4) + note.formatted("G", "", 2, 3, "eighth", "") + "</measure>";
        var dots = Layout.engrave(parse(dotConflict), 100);
        var dot = dots.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe1e7)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        var laterFlag = dots.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.flag())
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(dot.x() > VoiceClearance.flagRight(laterFlag), "an aligned augmentation dot clears a neighboring isolated flag");
        for (String third : List.of("A", "F")) {
            String signConflict = begin + note.formatted("A", "<alter>1</alter>", 6, 1, "quarter", "<dot/><accidental>sharp</accidental>")
                    + backup.formatted(6) + note.formatted("A", "<alter>-1</alter>", 4, 2, "quarter", "<accidental>flat</accidental>")
                    + backup.formatted(4) + note.formatted(third, "", 2, 3, "eighth", "") + "</measure>";
            var scene = Layout.engrave(parse(signConflict), 100);
            var sharp = scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe262)
                    .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
            var freeFlag = scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.flag())
                    .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
            check(freeFlag.x() > sharp.x() + Accidental.inkWidth(sharp.code()) * sharp.scale()
                    || VoiceClearance.flagRight(freeFlag) < sharp.x(), "split-unison accidental and flag retain separate horizontal positions");
        }
    }

    private static void flagsClearLedgerRules() throws Exception {
        var score = parse("<measure><note><pitch><step>A</step><octave>3</octave></pitch>"
                + "<duration>1</duration><type>eighth</type></note></measure>");
        Event event = score.staves().get(0).get(0).events().get(0);
        var source = new Notation.Stem(0, 6, 6, 1, 1, event, false, event, 1, false);
        double axis = source.axis();
        var ink = new java.util.ArrayList<Scene.Ink>();
        ink.add(Scene.Line.stem(axis, source.base(), 2, source.width(), event));
        ink.add(new Scene.Glyph(0xe240, axis - source.width() / 2, 2, 1));
        ink.add(Scene.Line.ledger(axis + .65, axis + 1.2, 5, .1));
        FlagClearance.ledgerTails(ink, 0, List.of(source));
        var shaft = (Scene.Line) ink.get(0);
        var flag = (Scene.Glyph) ink.get(1);
        check(shaft.y() == source.base() && shaft.endY() == flag.y()
                && flag.y() + flag.reach(1) < 4.95, "upward flag clears a ledger without disconnecting from its shaft");
    }

    private static void graceVoiceClearance() throws Exception {
        String grace = "<note><grace slash='yes'/><pitch><step>%s</step><octave>%d</octave></pitch>"
                + "<voice>%d</voice><type>16th</type><stem>up</stem></note>";
        String beat = "<note><pitch><step>%s</step><octave>4</octave></pitch>"
                + "<duration>1</duration><voice>%d</voice><type>quarter</type></note>";
        var score = parse("<measure>" + grace.formatted("C", 4, 1) + beat.formatted("G", 1)
                + "<backup><duration>1</duration></backup>" + grace.formatted("D", 4, 2)
                + beat.formatted("E", 2) + "</measure>");
        var scene = Layout.engrave(score, 100);
        var graceHeads = scene.anchors().stream().filter(anchor ->
                score.staves().get(anchor.staff()).get(anchor.bar()).events().get(anchor.index()).grace()).toList();
        check(graceHeads.size() == 2 && Math.abs(graceHeads.get(0).headX() - graceHeads.get(1).headX()) > .6,
                "simultaneous grace notes in separate voices keep independent head clearance");

        scene = Layout.engrave(parse("<measure>" + grace.formatted("C", 3, 1) + beat.formatted("G", 1)
                + "</measure>"), 100);
        var flag = scene.ink().stream().filter(op -> op instanceof Scene.Glyph glyph && glyph.flag())
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(scene.ink().stream().filter(op -> op instanceof Scene.Line line && line.role() == Scene.LineRole.LEDGER)
                .map(Scene.Line.class::cast).filter(line -> line.endX() > flag.x() && line.x() < VoiceClearance.flagRight(flag))
                .allMatch(line -> flag.y() + flag.reach(1) < line.y() - line.thickness() / 2
                        || flag.y() - flag.reach(-1) > line.y() + line.thickness() / 2),
                "a low grace-note flag clears its ledger rules");
        check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Line line && line.role() == Scene.LineRole.PLAIN
                && Math.abs(line.y() - flag.y() - 1.53) < .001 && Math.abs(line.endY() - flag.y() - .67) < .001),
                "the grace slash remains attached after extending the stem");
    }

    private static void beamedShaftsClearFlags() throws Exception {
        String xml = """
                <measure><attributes><divisions>4</divisions></attributes>
                <note><pitch><step>D</step><octave>4</octave></pitch><duration>2</duration>
                  <voice>1</voice><type>eighth</type><stem>up</stem><beam>begin</beam></note>
                <note><pitch><step>B</step><octave>3</octave></pitch><duration>2</duration>
                  <voice>1</voice><type>eighth</type><stem>up</stem><beam>end</beam></note>
                <backup><duration>4</duration></backup>
                <note><pitch><step>G</step><octave>5</octave></pitch><duration>2</duration>
                  <voice>2</voice><type>eighth</type><stem>down</stem><beam>none</beam></note>
                </measure>
                """;
        var scene = Layout.engrave(parse(xml), 100);
        var flag = scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.flag())
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        var anchor = scene.anchors().get(0);
        check(anchor.stemX() - anchor.stemWidth() / 2 > VoiceClearance.flagRight(flag),
                "beamed shaft avoids the isolated opposing flag at the same onset");
    }

    private static void restsClearFinalBeams() throws Exception {
        String xml = """
                <measure><attributes><divisions>4</divisions></attributes>
                <note><pitch><step>E</step><octave>5</octave></pitch><duration>2</duration>
                  <voice>1</voice><type>eighth</type><stem>down</stem><beam>begin</beam></note>
                <note><pitch><step>D</step><octave>5</octave></pitch><duration>2</duration>
                  <voice>1</voice><type>eighth</type><stem>down</stem><beam>end</beam></note>
                <backup><duration>4</duration></backup>
                <note><rest/><duration>3</duration><voice>2</voice><type>eighth</type><dot/></note>
                </measure>
                """;
        Scene scene = Layout.engrave(parse(xml), 100);
        var rest = scene.ink().stream().filter(op -> op instanceof Scene.Glyph glyph && glyph.rest())
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        var shaft = scene.ink().stream().filter(op -> op instanceof Scene.Line line && line.stem())
                .map(Scene.Line.class::cast).findFirst().orElseThrow();
        var dot = scene.ink().stream().filter(op -> op instanceof Scene.Glyph glyph && glyph.code() == 0xe1e7)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        var anchor = scene.anchors().get(2);
        check(rest.y() - rest.reach(-1) > Math.max(shaft.y(), shaft.endY())
                && Math.abs(anchor.y() - rest.y()) < 1e-8 && Math.abs(rest.y() - dot.y()) < 1,
                "automatic rest clearance uses final beamed shafts and moves the anchor and augmentation dot together");
    }

    private static void restsClearIsolatedShafts() throws Exception {
        String xml = """
                <measure><attributes><divisions>4</divisions></attributes>
                <note><pitch><step>E</step><octave>5</octave></pitch><duration>1</duration>
                  <voice>1</voice><type>16th</type><stem>down</stem></note>
                <backup><duration>1</duration></backup>
                <note><rest/><duration>3</duration><voice>2</voice><type>eighth</type><dot/></note>
                </measure>
                """;
        Scene scene = Layout.engrave(parse(xml), 100);
        var rest = scene.ink().stream().filter(op -> op instanceof Scene.Glyph glyph && glyph.rest())
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        var shaft = scene.ink().stream().filter(op -> op instanceof Scene.Line line && line.stem())
                .map(Scene.Line.class::cast).findFirst().orElseThrow();
        var flag = scene.ink().stream().filter(op -> op instanceof Scene.Glyph glyph && glyph.flag())
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(rest.y() - rest.reach(-1) > Math.max(shaft.y(), shaft.endY())
                && rest.y() - rest.reach(-1) > flag.y() + flag.reach(1),
                "automatic lower rest clears a neighboring down-stem flag and shaft");
    }

    private static void restPlacement() throws Exception {
        String measure = """
                <measure><attributes><clef><sign>%s</sign><line>%d</line></clef></attributes>
                  <note><rest><display-step>C</display-step><display-octave>4</display-octave></rest>
                  <duration>1</duration><type>quarter</type></note></measure>
                """;
        var scene = Layout.engrave(parse(measure.formatted("G", 2) + measure.formatted("F", 4)), 100);
        var first = scene.anchors().get(0);
        var last = scene.anchors().get(1);
        check(first.y() - first.top() == 5 && last.y() - last.top() == -1, "rest follows active clef");
        var voices = Layout.engrave(ScoreFiles.read(Path.of("examples/rest-voices.musicxml")), 100);
        var pinned = voices.anchors().get(0);
        check(pinned.y() - pinned.top() == -1, "authored rest survives automatic voice placement");
        var rests = voices.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.rest())
                .map(Scene.Glyph.class::cast).toList();
        check(rests.size() == 16, "four rests in each column");
        for (var a : rests) for (var b : rests) {
            if (a == b || a.x() != b.x() || a.y() > b.y()) continue;
            check(a.y() + a.reach(1) < b.y() - b.reach(-1), "automatic rests clear neighboring voices");
        }
        String nativeXml = """
                <museScore version="4.0"><Score><Staff id="1"><Measure><voice>
                  <Rest><durationType>quarter</durationType><dots>1</dots><offset x="1" y="-2"/>
                    <NoteDot><offset x=".3" y=".25"/></NoteDot></Rest>
                  <Rest><durationType>quarter</durationType><pos x="0" y="2"/></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var nativeScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8))), null);
        var shifted = Layout.engrave(nativeScore, 100);
        var a = shifted.anchors().get(0);
        var b = shifted.anchors().get(1);
        check(a.y() == a.top() && b.y() == b.top() + 4 && a.headX() == a.x() + 1, "native rest offsets");
        check(shifted.ink().stream().anyMatch(op -> op instanceof Scene.Glyph g && g.code() == 0xe1e7
                && Math.abs(g.x() - a.headX() - DotStyle.restRight(nativeScore.staves().get(0).get(0).events().get(0))
                - .5 - .3) < .001 && g.y() == a.y() - .25), "native rest dot");
    }

    private static void dotAppearance() throws Exception {
        String style = "<dotNoteDistance>1</dotNoteDistance><dotDotDistance>1.2</dotDotDistance><dotMag>1.5</dotMag>";
        String xml = """
                <museScore version="4.7"><Score><Style>%s</Style><Staff id="1"><Measure><voice>
                  <Chord><durationType>quarter</durationType><dots>2</dots><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                  <Rest><durationType>quarter</durationType><dots>2</dots></Rest>
                  <Chord><small>1</small><durationType>quarter</durationType><dots>2</dots>
                    <Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (boolean custom : new boolean[]{false, true}) {
            var root = Xml.parse(new ByteArrayInputStream(xml.formatted(custom ? style : "").getBytes(StandardCharsets.UTF_8)));
            var score = MuseScore.read(root, null);
            var scene = Layout.engrave(score, 120);
            var dots = scene.ink().stream().filter(op -> op instanceof Scene.Glyph glyph && glyph.code() == 0xe1e7)
                    .map(Scene.Glyph.class::cast).sorted(java.util.Comparator.comparingDouble(Scene.Glyph::x)).toList();
            check(dots.size() == 6, "two dots per native attack");
            var events = score.staves().get(0).get(0).events();
            for (int i = 0; i < events.size(); i++) {
                var event = events.get(i);
                var anchor = scene.anchors().get(i);
                var a = dots.get(2 * i);
                var b = dots.get(2 * i + 1);
                double scale = event.headScale();
                double radius = event.step() == null ? DotStyle.restRight(event) : event.inkHeadRadius();
                check(Math.abs(a.x() - anchor.headX() - (radius + (custom ? 1 : .5)) * scale) < .001,
                        "native authored dot distance from glyph edge");
                check(Math.abs(b.x() - a.x() - (custom ? 1.2 : .65) * scale) < .001, "dot-to-dot distance follows cue scale");
                check(Math.abs(a.scale() - (custom ? 1.5 : 1) * scale) < .001, "authored dot magnification");
            }
        }
    }

    private static void legacyDotAppearance() throws Exception {
        String source = "<museScore version='2.06'><Score><Style>STYLE</Style><Staff id='1'><Measure>"
                + "<Chord><durationType>quarter</durationType><dots>2</dots><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>"
                + "</Measure></Staff></Score></museScore>";
        for (boolean custom : new boolean[]{false, true}) {
            String style = custom ? "<dotNoteDistance>.8</dotNoteDistance><dotDotDistance>.9</dotDotDistance>" : "";
            var score = nativeScore(source.replace("STYLE", style));
            var scene = Layout.engrave(score, 120);
            var dots = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe1e7)
                    .map(Scene.Glyph.class::cast).sorted(java.util.Comparator.comparingDouble(Scene.Glyph::x)).toList();
            var event = score.staves().get(0).get(0).events().get(0);
            var anchor = scene.anchors().get(0);
            check(dots.size() == 2 && Math.abs(dots.get(0).x() - anchor.headX() - event.inkHeadRadius() - (custom ? .8 : .35)) < .001,
                    "legacy v2 dot distance from glyph edge");
            check(Math.abs(dots.get(1).x() - dots.get(0).x() - (custom ? .9 : .5)) < .001,
                    "legacy v2 default and authored inter-dot distances");
        }
    }

    private static void wideDotClearance() throws Exception {
        String dotted = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<voice>1</voice><type>quarter</type><dot/><dot/><stem>up</stem></note>";
        for (String head : java.util.List.of("<notehead smufl='noteheadClusterDoubleWholeBottom'>other</notehead>",
                "<notehead-text><display-text>WIDE</display-text></notehead-text>")) {
            for (boolean separate : java.util.List.of(false, true)) {
                String neighbor = "<note>" + (separate ? "" : "<chord/>")
                        + "<pitch><step>A</step><octave>4</octave></pitch><duration>1</duration><voice>"
                        + (separate ? "2" : "1") + "</voice><type>quarter</type><stem>"
                        + (separate ? "down" : "up") + "</stem>" + head + "</note>";
                var scene = Layout.engrave(parse("<measure>" + dotted + (separate ? "<backup><duration>1</duration></backup>" : "")
                        + neighbor + "</measure>"), 115);
                var glyphs = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Glyph).map(Scene.Glyph.class::cast).toList();
                var dots = glyphs.stream().filter(g -> g.code() == 0xe1e7).toList();
                var wide = glyphs.stream().filter(g -> Notehead.radius(g.code()) > 0)
                        .max(java.util.Comparator.comparingDouble(g -> Notehead.radius(g.code()) * g.scale())).orElseThrow();
                check(dots.size() == 2 && dots.get(0).x() >= wide.x() + 2 * Notehead.radius(wide.code()) * wide.scale(),
                        "Augmentation dots clear a neighboring wide head");
            }
        }
    }

    private static void scaledDotRows() throws Exception {
        String note = "<Note><pitch>%d</pitch><tpc>%d</tpc></Note>";
        String chord = "<Chord><durationType>quarter</durationType><dots>1</dots><StemDirection>%s</StemDirection>%s</Chord>";
        for (double spacing : new double[]{.5, .75, 1.5}) for (boolean separate : java.util.List.of(false, true)) {
            String xml = "<museScore version='4.7'><Score><Style><dotMag>3</dotMag></Style><Part><Staff id='1'>"
                    + "<StaffType group='pitched'><lines>5</lines><lineDistance>" + spacing + "</lineDistance>"
                    + "</StaffType></Staff></Part><Staff id='1'><Measure><voice>";
            String first = note.formatted(67, 15), second = note.formatted(69, 17);
            String music = separate ? chord.formatted("up", first) + "</voice><voice>" + chord.formatted("down", second)
                    : chord.formatted("up", first + second);
            xml += music + "</voice></Measure></Staff></Score></museScore>";
            var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
            var scene = Layout.engrave(score, 100);
            var dots = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe1e7)
                    .map(Scene.Glyph.class::cast).toList();
            check(dots.size() == 2, "Two magnified native dots");
            var a = dots.get(0);
            var b = dots.get(1);
            check(Math.hypot(a.x() - b.x(), a.y() - b.y()) >= .4 * 3, "Magnified augmentation dots keep their ink separate");
            double rows = Math.abs(a.y() - b.y()) / spacing;
            check(Math.abs(rows - Math.rint(rows)) < .001, "Dot movement follows pitched staff space");
        }
    }

    private static void verticalSpace() throws Exception {
        var beam = new Scene.Beam(1, 5, 8, 4.5, -.5);
        check(beam.top() == 4 && beam.bottom() == 5, "beam extends towards heads");
        var up = new Scene.Glyph(0xe240, 0, 0, 1);
        var down = new Scene.Glyph(0xe241, 0, 0, 1);
        check(up.reach(1) > 3 && up.reach(-1) < .1 && up.reach(1) == down.reach(-1), "flag direction");
        String measure = """
                <measure><print new-system="yes"/>
                  <direction placement="above"><direction-type>
                    <words font-size="10" font-weight="bold">Am</words>
                    <words font-style="italic">in tempo</words>
                  </direction-type></direction>
                  <note><pitch><step>A</step><octave>5</octave></pitch>
                    <duration>1</duration><type>quarter</type><stem>up</stem></note>
                </measure>
                """;
        var page = Layout.pages(parse(measure.repeat(2)), 100, 60).get(0);
        var scene = page.scene();
        check(page.end() == 2 && scene.ink().stream().anyMatch(op -> op instanceof Scene.Line l
                && l.x() == l.endX() && l.y() - l.endY() > 2 && l.y() - l.endY() < 3),
                "short outward stem");
        check(scene.ink().stream().filter(op -> op instanceof Scene.Label l && l.mark() == Mark.WORDS)
                .count() == 4, "italic staff directions");
        String svg = Svg.render(scene, new byte[0]);
        check(svg.contains("font:bold 2.0px serif") && svg.contains("font:italic 1.8px serif"),
                "staff text formatting survives pagination");
    }

    private static void inferredNotation() throws Exception {
        String note = "<note><pitch><step>D</step><octave>4</octave></pitch><duration>%d</duration>%s</note>";
        String ratio = "<time-modification><actual-notes>3</actual-notes><normal-notes>2</normal-notes></time-modification>";
        var notes = parse("<measure><attributes><divisions>12</divisions></attributes>"
                + note.formatted(9, "") + note.formatted(4, ratio) + note.formatted(6, "<type>quarter</type>")
                + "<note><rest/><duration>3</duration></note></measure>").staves().get(0).get(0).events();
        check(notes.get(0).value() == 8 && notes.get(0).dots() == 1 && notes.get(1).value() == 8
                && notes.get(1).duration().equals(new Time(1, 3)) && notes.get(2).value() == 4
                && notes.get(3).value() == 16, "infer absent types while preserving timing and explicit values");

        String bar = "<Measure>%s<voice><Rest><durationType>measure</durationType></Rest></voice></Measure>";
        String xml = "<museScore><Score><Style><createMultiMeasureRests>1</createMultiMeasureRests>"
                + "<minEmptyMeasures>2</minEmptyMeasures></Style><Staff id='1'>" + bar.formatted("").repeat(2)
                + bar.formatted("<breakMultiMeasureRest>1</breakMultiMeasureRest>") + bar.formatted("").repeat(2)
                + "<Measure><voice><Fermata><subtype>fermataAbove</subtype></Fermata>"
                + "<Fermata><subtype>fermataAbove</subtype></Fermata>"
                + "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>"
                + "</voice></Measure></Staff></Score></museScore>";
        var score = nativeScore(xml);
        check(score.form().multipleRests().equals(java.util.Map.of(0, 2, 2, 3)), "native counted rest breaks");
        check(score.staves().get(0).get(5).directions().size() == 1, "duplicate native fermata");
        var scene = Layout.engrave(score, 100);
        check(scene.anchors().size() == 6 && scene.ink().stream().filter(Scene.MultiRest.class::isInstance).count() == 2,
                "automatic rests keep playback positions");

        String counted = "<museScore><Score><Style><createMultiMeasureRests>1</createMultiMeasureRests>"
                + "<lastSystemFillLimit>0</lastSystemFillLimit></Style><Staff id='1'>"
                + bar.formatted("").repeat(40) + "</Staff></Score></museScore>";
        var grouped = nativeScore(counted);
        var ending = Layout.engrave(grouped, 100);
        check(ending.anchors().size() == 40 && ending.ink().stream().anyMatch(item -> item instanceof Scene.Line l
                && l.y() == l.endY() && Math.abs(l.endX() - 96) < 1e-6), "counted rests share one printed width");
    }

    private static void multipleRests() throws Exception {
        String rest = "<note><rest measure='yes'/><duration>4</duration></note>";
        String grouped = "<measure><attributes><measure-style><multiple-rest>3</multiple-rest>"
                + "</measure-style></attributes>" + rest + "</measure>";
        String silent = "<measure>" + rest + "</measure>";
        String note = "<measure><note><pitch><step>C</step><octave>4</octave></pitch>"
                + "<duration>4</duration><type>whole</type></note></measure>";
        var pages = Layout.pages(parse(grouped + silent.repeat(2)
                + note.replace("<measure>", "<measure><print new-page='yes'/>")), 100, 80);
        var first = pages.get(0);
        check(first.end() == 3 && pages.get(1).first() == 3, "rest group preserves measure indices");
        var a = first.scene().anchors();
        check(a.size() == 3 && a.get(0).x() < a.get(1).x() && a.get(1).x() < a.get(2).x(),
                "rest group retains individual playback anchors");
        check(first.scene().ink().stream().anyMatch(op -> op instanceof Scene.MultiRest r && r.count() == 3),
                "one rest sign for three silent bars");
        for (String middle : java.util.List.of(note, silent.replace("<measure>", "<measure><print new-system='yes'/>"),
                silent.replace("<measure>", "<measure><direction><direction-type><words>Wait</words></direction-type></direction>"))) {
            var unsafe = Layout.engrave(parse(grouped + middle + silent), 100);
            check(unsafe.ink().stream().noneMatch(Scene.MultiRest.class::isInstance), "preserve intervening content");
        }
        String wedge = "<direction><direction-type><wedge type='%s'/></direction-type></direction>";
        var change = parse(silent.replace("<measure>", "<measure>" + wedge.formatted("crescendo"))
                + note.replace("<measure>", "<measure><print new-system='yes'/>" + wedge.formatted("stop")));
        var pins = Layout.engrave(change, 100).ink().stream().filter(Scene.Hairpin.class::isInstance)
                .map(Scene.Hairpin.class::cast).toList();
        check(pins.size() == 1 && pins.get(0).rightGap() == .6, "end hairpin at line break");
    }

    private static void repeatBoundaries() throws Exception {
        String rest = "<note><rest measure='yes'/><duration>4</duration></note>";
        String forward = "<barline location='left'><repeat direction='forward'/></barline>";
        String backward = "<barline><repeat direction='backward'/></barline>";
        var score = parse("<measure>" + rest + backward + "</measure><measure>" + forward + rest
                + "<barline><bar-style>light-light</bar-style></barline></measure><measure>" + rest + "</measure>");
        check(score.form().at(1) == Form.Rule.BACKWARD && score.form().forwards().contains(1),
                "combined repeat");
        check(score.form().at(2) == Form.Rule.DOUBLE && score.form().at(3) == Form.Rule.FINAL,
                "double and automatic final");
        var scene = Layout.engrave(score, 100);
        check(scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe044).count() == 4,
                "both pairs of repeat dots");
        check(scene.ink().stream().filter(op -> op instanceof Scene.Line l && l.thickness() == .55).count() == 2,
                "shared heavy rule and final");
        var split = parse("<measure><barline location='left'><ending type='start' number='1,2'>"
                + "1 &amp; 2</ending></barline>" + rest + "</measure><measure><print new-page='yes'/>"
                + rest + "<barline><ending type='stop' number='1,2'/></barline></measure>");
        var pages = Layout.pages(split, Paper.A4);
        check(pages.size() == 2 && split.form().endings().get(0).end() == 2, "ending over page turn");
        for (var page : pages) {
            var ink = page.scene().ink();
            check(ink.stream().filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.PLAIN
                    && l.thickness() == .11).count() == 2, "one hook on each fragment");
            check(ink.stream().filter(op -> op instanceof Scene.Label l && l.mark() == Mark.ENDING).count()
                    == (page.first() == 0 ? 1 : 0), "single ending label");
        }
        check(Svg.render(pages.get(0).scene(), new byte[0]).contains("1 &amp; 2"), "escaped ending");
    }
}
