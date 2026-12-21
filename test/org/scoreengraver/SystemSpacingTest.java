package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

final class SystemSpacingTest {
    static void run() throws Exception {
        phraseBreaks();
        keepMeasures();
        xmlSystemKeeps();
        automaticSystems();
        finalSystemSpacing();
        writtenSpacing();
        FullMeasureSpacingTest.run();
        PolyphonicDotSpacingTest.run();
        nativeSpacingControls();
        legacyVerticalSpacing();
        writtenEnsembleSpacing();
        zeroVerticalFill();
        flagClearance();
        lineEnding();
    }

    private static Score spacedNative(String styles) throws Exception {
        String chord = """
                <Chord><durationType>%s</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                """;
        var measures = new StringBuilder();
        for (int i = 0; i < 18; i++) {
            int count = new int[]{8, 4, 16, 2}[i % 4];
            String duration = new String[]{"eighth", "quarter", "16th", "half"}[i % 4];
            measures.append("<Measure><voice>").append(chord.formatted(duration).repeat(count))
                    .append("</voice></Measure>");
        }
        return nativeScore("<museScore version='4.70'><Score><Style>" + styles + "</Style>"
                + "<Part><Staff id='1'><StaffType group='pitched'/></Staff></Part><Staff id='1'>"
                + measures + "</Staff></Score></museScore>");
    }

    private static void nativeSpacingControls() throws Exception {
        Score normal = spacedNative("");
        Score wide = spacedNative("<spacingDensity>0.5</spacingDensity>");
        Score dense = spacedNative("<spacingDensity>1.5</spacingDensity>");
        int systems = Layout.prepare(normal, normal.paper()).boxes().size();
        check(Layout.prepare(wide, wide.paper()).boxes().size() > systems, "authored lower density expands systems");
        check(dense.horizontalStyle().density() == 1.5 && Layout.prepare(dense, dense.paper()).boxes().size() <= systems,
                "authored higher density contracts rhythmic spacing");
        Score limits = spacedNative("<minNoteDistance>1.4</minNoteDistance><minMeasureWidth>20</minMeasureWidth>"
                + "<barNoteDistance>4</barNoteDistance>");
        var style = limits.horizontalStyle();
        check(style.noteDistance() == 1.4 && style.minimumMeasureWidth() == 20 && style.barNoteDistance() == 4,
                "retain native spacing controls");
        check(limits.withStaffVisibility(StaffVisibility.FIT).horizontalStyle().equals(style),
                "retain spacing through display policy");
        check(Layout.prepare(limits, limits.paper()).boxes().size() > systems, "authored measure and note clearances");
    }

    private static void legacyVerticalSpacing() throws Exception {
        String chord = "<Chord><durationType>whole</durationType><Note><pitch>%s</pitch><tpc>%s</tpc></Note></Chord>";
        String upper = "<Measure>" + chord.formatted(64, 18)
                + "<LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>";
        String lower = "<Measure>" + chord.formatted(48, 14) + "</Measure>";
        String source = """
                <museScore version="2.06"><Score>%s
                  <Part><Staff id="1"><StaffType group="pitched"/><bracket type="1" span="2"/></Staff>
                    <Staff id="2"><defaultClef>F</defaultClef><StaffType group="pitched"/><distOffset>0.75</distOffset></Staff>
                  </Part>
                  <Staff id="1">%s</Staff><Staff id="2">%s</Staff>
                </Score></museScore>
                """;
        for (String style : List.of("", "<Style/>")) {
            Score score = nativeScore(source.formatted(style, upper.repeat(3), lower.repeat(3)));
            var spacing = score.paper().spacing();
            check(spacing.fill() == 0 && spacing.maxGap() == 15 && spacing.staves().brace() == 6.5
                    && spacing.staves().clearance() == .5, "legacy native defaults use fixed vertical spread");
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var rules = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                    .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
            check(rules.size() == 30, "three written piano systems");
            for (int row = 0; row < 3; row++) {
                int first = row * 10;
                check(Math.abs(rules.get(first + 5) - rules.get(first + 4) - 7.25) < 1e-6,
                        "legacy brace gap and authored staff offset");
                if (row > 0) check(Math.abs(rules.get(first) - rules.get(first - 1) - 15) < 1e-6,
                        "legacy default maximum inter-system distance");
            }
        }
        String authored = "<Style><enableVerticalSpread>1</enableVerticalSpread><staffDistance>9</staffDistance>"
                + "<akkoladeDistance>7</akkoladeDistance><minVerticalDistance>1.25</minVerticalDistance></Style>";
        var spacing = nativeScore(source.formatted(authored, upper, lower)).paper().spacing();
        check(spacing.fill() == 6 && spacing.maxGap() == 32 && spacing.staves().clearance() == 1.25
                && spacing.staves().ordinary() == 9, "explicit legacy vertical controls take precedence");
    }

    private static Score writtenEnsemble(int staves, int rows, boolean braced) throws Exception {
        return writtenEnsemble(staves, rows, braced, "");
    }

    private static Score writtenEnsemble(int staves, int rows, boolean braced, String styles) throws Exception {
        String note = "<Chord><durationType>whole</durationType><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>";
        String line = "<Measure><voice>" + note + "</voice>%s</Measure>";
        String lineBreak = "<LayoutBreak><subtype>line</subtype></LayoutBreak>";
        var definition = new StringBuilder("<museScore version='4.70'><Score><Style>")
                .append(styles).append("</Style>");
        if (braced) definition.append("<Part>");
        for (int staff = 1; staff <= staves; staff++) {
            if (!braced) definition.append("<Part>");
            definition.append("<Staff id='").append(staff)
                    .append("'><StaffType group='pitched'/>");
            if (braced && staff == 1) definition.append("<bracket type='1' span='").append(staves).append("'/>");
            definition.append("</Staff>");
            if (!braced) definition.append("</Part>");
        }
        if (braced) definition.append("</Part>");
        for (int staff = 1; staff <= staves; staff++) {
            definition.append("<Staff id='").append(staff).append("'>");
            for (int i = 0; i < rows; i++)
                definition.append(line.formatted(staff == 1 && i + 1 < rows ? lineBreak : ""));
            definition.append("</Staff>");
        }
        return nativeScore(definition.append("</Score></museScore>").toString());
    }

    private static void writtenEnsembleSpacing() throws Exception {
        for (int staves : new int[]{2, 3, 4}) {
            int rows = staves == 4 ? 10 : 7;
            List<Integer> expected = staves == 2 ? List.of(6, 1)
                    : staves == 3 ? List.of(4, 3) : List.of(3, 3, 3, 1);
            for (boolean braced : new boolean[]{false, true}) {
                Score source = writtenEnsemble(staves, rows, braced);
                var pages = Layout.pages(source, source.paper());
                check(pages.stream().map(p -> p.end() - p.first()).toList().equals(expected),
                        "complete written systems fill ensemble pages in source order");
            }
        }
        for (boolean braced : new boolean[]{false, true}) {
            Score source = writtenEnsemble(2, 3, braced);
            var scene = Layout.pages(source, source.paper()).get(0).scene();
            var rules = Scene.leaves(scene.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                    .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
            double staff = rules.get(5) - rules.get(4), system = rules.get(10) - rules.get(9);
            check(Math.abs(staff - (braced ? 6.5 : 8.114)) < .2, "weighted inner staff spread");
            check(Math.abs(system - (braced ? 22.704 : 20.284)) < .5, "weighted system spread and brace cap");
        }
    }

    private static void zeroVerticalFill() throws Exception {
        Score zero = writtenEnsemble(2, 3, false, "<maxPageFillSpread>0</maxPageFillSpread>");
        Score fixed = writtenEnsemble(2, 3, false, "<enableVerticalSpread>0</enableVerticalSpread>");
        check(zero.paper().spacing().spread() && zero.paper().spacing().fill() == 0
                && !fixed.paper().spacing().spread(), "zero spread allowance is distinct from disabled spread");
        for (Score score : List.of(zero, fixed)) {
            var page = Layout.pages(score, score.paper()).get(0).scene();
            var rules = Scene.leaves(page.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                    .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
            double staff = rules.get(5) - rules.get(4), system = rules.get(10) - rules.get(9);
            check(Math.abs(staff - (score == zero ? 3.614 : 6.5)) < .15
                    && Math.abs(system - (score == zero ? 9.033 : 15)) < .5,
                    "zero fill keeps measured minimum gaps without disabling vertical spread");
        }
        Score solo = writtenEnsemble(1, 3, false, "<maxPageFillSpread>0</maxPageFillSpread>");
        var page = Layout.pages(solo, solo.paper()).get(0).scene();
        var rules = Scene.leaves(page.ink()).filter(op -> op instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).map(Scene.Line::y).distinct().sorted().toList();
        check(Math.abs(rules.get(5) - rules.get(4) - 8.5) < 1e-6, "no solo system spread allowance");
    }

    private static void lineEnding() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>";
        String bar = "<measure>" + note.repeat(4) + "</measure>";
        var score = parse(bar.repeat(2) + bar.replace("<measure>", "<measure><print new-system='yes'/>"));
        for (int width : new int[]{55, 75, 95}) {
            var notes = Layout.engrave(score, width).anchors();
            double beat = notes.get(7).headX() - notes.get(6).headX();
            double tail = width - 4 - notes.get(7).headX();
            double toRule = tail - score.form().strokes().light() / 2;
            check(Math.abs(toRule + Chord.STEM_OFFSET - beat) < .02, "last beat follows the justified pulse");
            check(Math.abs(notes.get(1).headX() - notes.get(0).headX() - beat) < 1e-6,
                    "adjust the complete line uniformly");
        }
    }

    private static void flagClearance() throws Exception {
        String pair = """
                <note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration>
                  <type>16th</type><stem>up</stem></note>
                <note><rest/><duration>1</duration><type>16th</type></note>
                """;
        String chord = "<harmony><root><root-step>C</root-step></root><kind>major-seventh</kind></harmony>";
        var score = parse("<measure><attributes><divisions>4</divisions></attributes>"
                + (chord + pair.repeat(2)).repeat(2) + "</measure>").withLastSystemFillLimit(0);
        var anchors = Layout.engrave(score, 35).anchors();
        for (int i = 0; i < 8; i += 2)
            check(anchors.get(i + 1).headX() - anchors.get(i).headX() >= Chord.FLAG_GAP - 1e-8,
                    "chord names must leave room for each flag before a rest");
    }

    private static void phraseBreaks() throws Exception {
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>";
        String bar = "<measure>" + note.repeat(4) + "</measure>";
        String start = note.replace("</note>", "<notations><slur type='start'/></notations></note>");
        String stop = note.replace("</note>", "<notations><slur type='stop'/></notations></note>");
        String pair = "<measure>" + note.repeat(3) + start + "</measure><measure>" + stop + note.repeat(3) + "</measure>";
        var paper = new Paper(72, 160, 4, 4, 6, 6, 1.75);
        check(Layout.prepare(parse(bar.repeat(5)), paper).boxes().get(0).end() == 2, "density control");
        String passage = bar + pair + bar.repeat(2);
        var rows = Layout.prepare(parse(passage), paper).boxes();
        check(rows.size() == 2 && rows.get(0).end() == 3, "prefer an intact slur between similar options");
        var forced = parse(passage.replace("<measure>" + stop, "<measure><print new-system='yes'/>" + stop));
        check(Layout.prepare(forced, paper).boxes().get(0).end() == 2, "written break wins over slur");
    }

    private static void xmlSystemKeeps() throws Exception {
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>";
        String bar = "<measure>" + note.repeat(4) + "</measure>";
        var paper = new Paper(80, 160, 4, 4, 6, 6, 1.75);
        var plain = parse(bar.repeat(6));
        int turn = Layout.prepare(plain, paper).boxes().get(0).end();
        check(turn > 0 && turn < 6, "XML keep control system turn");
        String kept = "<measure><print new-system='no'/>" + note.repeat(4) + "</measure>";
        var score = parse(bar.repeat(turn) + kept + bar.repeat(5 - turn));
        check(score.staves().get(0).get(turn).before() == Break.KEEP, "read XML same-system request");
        check(Layout.prepare(score, paper).boxes().stream().noneMatch(box -> box.first() == turn),
                "honor XML same-system request when another break fits");
        var forced = parse(bar + "<measure><print new-page='yes' new-system='no'/>" + note.repeat(4) + "</measure>");
        check(forced.staves().get(0).get(1).before() == Break.PAGE, "explicit page break takes precedence over conflicting keep");
    }

    private static void keepMeasures() throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String bar = "<Measure><voice>" + chord.repeat(4) + "</voice>%s</Measure>";
        String plain = bar.formatted("");
        String keep = "<LayoutBreak><subtype>nobreak</subtype></LayoutBreak>";
        String page = "<LayoutBreak><subtype>page</subtype></LayoutBreak>";
        String xml = "<museScore><Score><Staff id='1'>" + plain.repeat(2) + bar.formatted(keep)
                + plain.repeat(3) + "</Staff></Score></museScore>";
        Score score = nativeScore(xml);
        check(score.staves().get(0).get(3).before() == Break.KEEP, "keep applies to following boundary");
        var paper = new Paper(80, 160, 4, 4, 6, 6, 1.75);
        check(Layout.prepare(nativeScore(xml.replace(keep, "")), paper).boxes().get(0).end() == 3,
                "unconstrained passage balances three bars per line");
        var kept = Layout.prepare(score, paper).boxes();
        check(kept.size() == 2 && kept.get(0).end() != 3, "reflow keeps the middle two bars together");
        check(Reflow.ALL.apply(score, false).staves().get(0).get(3).before() == Break.KEEP,
                "reflow respects keep-together requests");
        String frame = "<VBox><Text><style>Title</style><text>Section B</text></Text></VBox>";
        var source = nativeScore(xml.replace(keep, page).replace(plain + plain + "</Staff>",
                plain + frame + plain + "</Staff>").replaceFirst("<Measure>",
                "<Measure><userStretch>1.5</userStretch>"));
        check(Reflow.SOURCE.apply(source, false) == source, "source mode leaves input alone");
        var newPages = Reflow.PAGES.apply(source, false);
        var newLines = Reflow.ALL.apply(source, true);
        check(newPages.staves().get(0).get(3).before() == Break.SYSTEM
                && newPages.staves().get(0).get(0).stretch() == 1.5, "page reflow keeps lines and stretch");
        check(newLines.staves().get(0).get(3).before() == Break.AUTO
                && newLines.staves().get(0).get(0).stretch() == 1, "line reflow and stretch reset");
        check(source.staves().get(0).get(3).before() == Break.PAGE
                && source.staves().get(0).get(0).stretch() == 1.5, "source breaks and stretch survive");
        check(Layout.prepare(newLines, Paper.A4).boxes().stream().anyMatch(box -> box.first() == 5)
                && !newLines.systemLayout().framesAt(5).isEmpty(), "section heading retains its system");
        var chain = nativeScore(xml.replace(plain, bar.formatted(keep)));
        check(Layout.prepare(chain, paper).boxes().size() == 2, "wide chain needs just one split");
        for (String both : List.of(keep + page, page + keep)) {
            var forced = nativeScore(xml.replace(keep, both));
            check(Layout.pages(forced, paper).get(1).first() == 3, "page break overrides keep");
        }
    }

    private static void automaticSystems() throws Exception {
        String bar = "<measure><note><pitch><step>D</step><octave>5</octave></pitch><duration>3</duration>"
                + "<type>half</type><dot/></note><note><rest/><duration>1</duration><type>quarter</type></note></measure>";
        Score score = parse(bar.repeat(25));
        var wide = new Paper(122, 180, 4, 4, 6, 6, Paper.A4.spaceMm());
        var layout = Layout.prepare(score, wide);
        check(layout.boxes().size() == 3, "automatic lines use spare space in long durations");
        for (var row : layout.boxes()) {
            int count = row.end() - row.first();
            check(count >= 8 && count <= 9, "balance unwritten line breaks");
        }
        var narrow = new Paper(84, 180, 4, 4, 6, 6, Paper.A4.spaceMm());
        check(Layout.prepare(score, narrow).boxes().size() > 3, "respect minimum note spacing on narrow paper");
    }

    private static void finalSystemSpacing() throws Exception {
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String source = "<museScore><Score><Style><lastSystemFillLimit>%s</lastSystemFillLimit></Style>"
                + "%s<Staff id='1'><Measure><voice>" + note.repeat(4) + "</voice></Measure></Staff></Score></museScore>";
        String part = "<Part><Staff id='1'/><Instrument><longName>Clarinet in B-flat</longName></Instrument></Part>";
        for (String limit : new String[]{"0", "0.3", "1", "-1"}) {
            for (String caption : new String[]{"", part}) {
                String xml = source.formatted(limit, caption);
                Score score = nativeScore(xml);
                Scene scene = Layout.engrave(score, 114);
                var notes = scene.anchors();
                double gap = notes.get(1).headX() - notes.get(0).headX();
                boolean filled = limit.equals("0") || (!caption.isEmpty() && !limit.equals("1"));
                check(Main.LastSystem.SOURCE.apply(score) == score, "preserve imported spacing by default");
                for (var mode : List.of(Main.LastSystem.JUSTIFY, Main.LastSystem.RAGGED)) {
                    var copy = mode.apply(score);
                    check(copy.staves().equals(score.staves()) && copy.systemLayout() == score.systemLayout(),
                            "preserve notation and layout hints");
                    var rendered = Layout.pages(copy, copy.paper(), Pagination.Fill.BALANCED).get(0).scene();
                    var positions = rendered.anchors();
                    double step = positions.get(1).headX() - positions.get(0).headX();
                    check(mode == Main.LastSystem.JUSTIFY ? step > 12 : Math.abs(step - 3.5) < 1e-6,
                            "last system override independent of page fill");
                }
                double end = scene.ink().stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                        .filter(l -> l.y() == l.endY()).mapToDouble(Scene.Line::endX).max().orElseThrow();
                if (filled) {
                    check(gap > 12 && Math.abs(end - 110) < 1e-6, "fill includes label and header");
                } else {
                    double tail = end - notes.get(3).headX();
                    check(Math.abs(gap - 3.5) < 1e-6 && tail >= 3 && tail < 3.5, "short line spacing and final clearance");
                }
            }
        }
    }

    private static void writtenSpacing() throws Exception {
        String rest = "<note><rest measure='yes'/><duration>4</duration><type>whole</type></note></measure>";
        String row = "<measure><print new-system='yes'/>" + rest + ("<measure>" + rest).repeat(15);
        Score rests = parse("<measure>" + rest + row + row);
        var prepared = Layout.prepare(rests, Paper.A4);
        check(prepared.boxes().size() == 3 && prepared.boxes().get(2).first() == 17,
                "written middle and final lines retain sixteen independent rests");
        var anchors = prepared.scene().anchors();
        for (int i = 2; i < anchors.size(); i++) if (i != 17)
            check(anchors.get(i).headX() - anchors.get(i - 1).headX() >= 4.9, "silent bar width");
        var narrow = new Paper(64, 150, 4, 4, 6, 6, Paper.A4.spaceMm());
        check(Layout.prepare(rests, narrow).boxes().size() > 3, "split an infeasible written line");

        String sustained = "<note><pitch><step>C</step><octave>4</octave></pitch>"
                + "<duration>4</duration><type>whole</type></note></measure>";
        for (String ending : java.util.List.of(rest, sustained)) {
            var score = parse("<measure>" + rest + "<measure><print new-system='yes'/>"
                    + ending + "<measure>" + ending);
            for (double width : new double[]{120, 160}) {
                var line = Layout.engrave(score, width).anchors();
                double gap = line.get(2).headX() - line.get(1).headX();
                check(gap >= 8 && gap <= 11, "short ending leaves space without stretching sustained bars");
            }
        }

        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String bar = "<Measure>%s<voice>" + chord.repeat(4) + "</voice></Measure>";
        for (String tag : new String[]{"stretch", "userStretch"}) {
            String xml = "<museScore><Score><Staff id='1'>" + bar.formatted("")
                    + bar.formatted("<" + tag + ">1.5</" + tag + ">") + "</Staff></Score></museScore>";
            var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            var notes = Layout.engrave(MuseScore.read(root, null), 96).anchors();
            double plain = notes.get(1).x() - notes.get(0).x();
            double wide = notes.get(5).x() - notes.get(4).x();
            check(Math.abs(wide / plain - 1.5) < 1e-8, "native relative measure spacing");
        }
        String plainNote = "<note><pitch><step>G</step><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type></note>";
        String sharp = plainNote.replace("<step>G</step>", "<step>A</step><alter>1</alter>");
        var marked = parse("<measure>" + plainNote + sharp + plainNote.repeat(2) + "</measure>")
                .withLastSystemFillLimit(0);
        var attacks = Layout.engrave(marked, 34).anchors();
        double signedGap = attacks.get(1).x() - attacks.get(0).x();
        double clearGap = attacks.get(2).x() - attacks.get(1).x();
        check(signedGap > clearGap && signedGap < clearGap + 1.4,
                "sharp shares space with rhythm without losing clearance");
        check(Math.abs(attacks.get(3).x() - attacks.get(2).x() - clearGap) < 1e-6,
                "ordinary beats remain even after accidental");
        for (int width : new int[]{40, 50, 60}) {
            var even = Layout.engrave(marked, width).anchors();
            double pulse = even.get(2).x() - even.get(1).x();
            check(Math.abs(even.get(1).x() - even.get(0).x() - pulse) < 1e-6,
                    "an accidental inside the available gap leaves even beats aligned");
        }
        String brief = plainNote.replace("quarter", "32nd").replace("<step>G", "<step>D").replace("octave>4", "octave>5");
        var shortRun = parse("<measure><attributes><divisions>8</divisions></attributes>" + brief.repeat(8)
                + plainNote.replace("<duration>1", "<duration>8").repeat(3) + "</measure>").withLastSystemFillLimit(0);
        var expanded = Layout.engrave(shortRun, 85).anchors();
        double shortStep = expanded.get(1).x() - expanded.get(0).x();
        double longStep = expanded.get(9).x() - expanded.get(8).x();
        check(Math.abs(longStep / shortStep - Math.pow(shortRun.spacingRatio(), 3)) < 1e-6,
                "expanded thirty-second notes follow the pulse without stretching head clearance");
        var crowded = Layout.engrave(shortRun, 39).anchors();
        for (int i = 1; i < 8; i++)
            check(crowded.get(i).x() - crowded.get(i - 1).x() >= 1.45 - 1e-6,
                    "crowded thirty-second notes retain head clearance");
        String dottedBeat = plainNote.replace("<duration>1", "<duration>3").replace("</note>", "<dot/></note>");
        String halfBeat = plainNote.replace("quarter", "eighth");
        var dottedBar = parse("<measure><attributes><divisions>2</divisions></attributes>"
                + dottedBeat + halfBeat + plainNote.replace("<duration>1", "<duration>2").repeat(2)
                + "</measure>").withLastSystemFillLimit(0);
        var spaced = Layout.engrave(dottedBar, 42).anchors();
        double quarterGap = spaced.get(3).x() - spaced.get(2).x();
        double dottedGap = spaced.get(1).x() - spaced.get(0).x();
        double ratioPower = Math.log(dottedBar.spacingRatio()) / Math.log(2);
        double dotExtra = dottedGap - quarterGap * Math.pow(1.5, ratioPower);
        check(dotExtra > 0 && dotExtra < Chord.DOT_ADVANCE / 2, "long beat absorbs most of its dot");
        String upper = plainNote.replace("<duration>1", "<duration>2").replace("</note>", "<staff>1</staff></note>");
        String lower = halfBeat.replace("</note>", "<staff>2</staff></note>");
        for (boolean simultaneous : new boolean[]{false, true}) {
            String bass = simultaneous ? lower : "<forward><duration>1</duration></forward>";
            var hands = parse("<measure><attributes><divisions>2</divisions><staves>2</staves></attributes>"
                    + upper.repeat(4) + "<backup><duration>8</duration></backup>" + bass + lower + "</measure>")
                    .withLastSystemFillLimit(0);
            var positions = Layout.engrave(hands, 76).anchors().stream()
                    .mapToDouble(Scene.Anchor::x).sorted().distinct().toArray();
            check(positions.length == 5, "simultaneous attacks align across staves");
            double firstHalf = positions[1] - positions[0];
            double secondHalf = positions[2] - positions[1];
            double full = positions[3] - positions[2];
            check(Math.abs(firstHalf - (simultaneous ? secondHalf : full / 2)) < 1e-6,
                    "interleaved spacing follows the shortest duration at the previous attack");
        }
        String sixteenth = plainNote.replace("quarter", "16th");
        String below = sixteenth.replace(">G<", ">C<");
        String above = below.replace(">4</octave>", ">6</octave>");
        String run = "<measure><attributes><divisions>4</divisions></attributes>"
                + below + below + above + above + sixteenth.repeat(12) + "</measure>";
        var ledgerNotes = Layout.engrave(parse(run).withLastSystemFillLimit(0), 46).anchors();
        double opposite = ledgerNotes.get(2).x() - ledgerNotes.get(1).x();
        check(ledgerNotes.get(1).x() - ledgerNotes.get(0).x() > opposite + .1
                && ledgerNotes.get(3).x() - ledgerNotes.get(2).x() > opposite + .1,
                "only ledger lines on the same side need extra room");
        String eighth = chord.replace("quarter", "eighth");
        String mixed = "<Measure><voice>" + eighth + chord + eighth + chord.repeat(2) + "</voice></Measure>";
        String source = "<museScore><Score>%s<Staff id='1'>%s</Staff></Score></museScore>";
        for (double ratio : new double[]{1, 1.1, 1.5, 2}) {
            String style = "<Style><measureSpacing>" + ratio + "</measureSpacing></Style>";
            String xml = source.formatted(style, mixed);
            var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            var notes = Layout.engrave(MuseScore.read(root, null), 96).anchors();
            double shortGap = notes.get(1).headX() - notes.get(0).headX();
            double longGap = notes.get(2).headX() - notes.get(1).headX();
            check(Math.abs(longGap / shortGap - ratio) < 1e-8, "duration doubling uses saved spacing ratio");
        }
        String dense = "<Measure><voice>" + chord.replace("quarter", "16th").repeat(16) + "</voice></Measure>";
        String section = dense.repeat(3) + dense.replace("<voice>", "<LayoutBreak><subtype>line</subtype></LayoutBreak><voice>");
        String xml = source.formatted("", section + dense);
        String external = "<museScore><Style><measureSpacing>1.15</measureSpacing></Style></museScore>";
        var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var style = Xml.parse(new ByteArrayInputStream(external.getBytes(StandardCharsets.UTF_8)));
        var styled = MuseScore.read(root, style);
        var wide = new Paper(160, 160, 4, 4, 6, 6, Paper.A4.spaceMm());
        check(styled.spacingRatio() == 1.15 && Layout.prepare(styled, wide).boxes().get(0).end() == 4,
                "flat external spacing keeps a readable written line intact");
        var densePaper = new Paper(128, 160, 4, 4, 6, 6, Paper.A4.spaceMm());
        var readable = Layout.prepare(styled, densePaper).boxes();
        check(readable.get(0).end() == 3 && readable.get(1).end() == 4,
                "overflow splits after the longest readable prefix, preserving the written break");
    }
}
