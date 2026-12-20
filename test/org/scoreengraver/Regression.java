package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import static org.scoreengraver.Score.*;

public final class Regression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static Score parse(String measures) throws Exception {
        String xml = "<score-partwise><part>" + measures + "</part></score-partwise>";
        return MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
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

    private static Score nativeScore(String xml) throws Exception {
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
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

    private static void pageSpacing() throws Exception {
        String line = "<Measure><LayoutBreak><subtype>line</subtype></LayoutBreak>"
                + "<voice><Rest><durationType>measure</durationType></Rest></voice></Measure>";
        String xml = "<museScore><Score><Style><staffUpperBorder>9</staffUpperBorder>"
                + "<staffLowerBorder>11</staffLowerBorder><minSystemSpread>8</minSystemSpread>"
                + "<maxSystemSpread>12</maxSystemSpread><maxPageFillSpread>8</maxPageFillSpread></Style>"
                + "<Staff id='1'>" + line.repeat(3) + "</Staff></Score></museScore>";
        Score score = nativeScore(xml);
        Paper paper = score.paper();
        check(paper.spacing().lower() == 11 && paper.spacing().fill() == 8, "native spread settings");
        var notes = Layout.pages(score, paper).get(0).scene().anchors();
        check(Math.abs(notes.get(0).top() - paper.top() - 9) < 1e-6, "staff border inside top margin");
        for (int i = 1; i < notes.size(); i++)
            check(Math.abs(notes.get(i).top() - notes.get(i - 1).top() - 16) < 1e-6, "cap sparse system gaps");

        var tight = new Paper(100, 64, 4, 4, 4, 4, 1.75, null, paper.spacing());
        var page = Layout.pages(score, tight).get(0).scene();
        check(page.anchors().size() == 3 && Math.abs(page.anchors().get(2).top() + 4 + 11 - 60) < 1e-6,
                "leave the lower border when music fits");

        var narrow = new Paper(100, 48, 4, 4, 4, 4, 1.75, null, paper.spacing());
        var compact = Layout.pages(score, narrow).get(0).scene().anchors();
        check(compact.size() == 3 && compact.get(2).top() - compact.get(0).top() >= 24,
                "relax borders before shrinking requested system distances");
    }

    private static void staffSpacing() throws Exception {
        String line = "<Measure><LayoutBreak><subtype>line</subtype></LayoutBreak>"
                + "<voice><Rest><durationType>measure</durationType></Rest></voice></Measure>";
        String music = line + line.replace(">line<", ">page<") + line;
        String pair = "<museScore><Score><Style><staffDistance>7</staffDistance><akkoladeDistance>7</akkoladeDistance>"
                + "<maxAkkoladeDistance>7</maxAkkoladeDistance><minVerticalDistance>0.5</minVerticalDistance>"
                + "<spreadSystem>2.5</spreadSystem></Style><Staff id='1'>" + music
                + "</Staff><Staff id='2'>" + music + "</Staff></Score></museScore>";
        for (boolean enabled : new boolean[] {true, false}) {
            var source = nativeScore(enabled ? pair : pair.replace("<Style>", "<Style><enableVerticalSpread>0</enableVerticalSpread>"));
            var sheet = new Paper(100, 62, 4, 4, 4, 4, 1.75, null, source.paper().spacing());
            var pages = Layout.pages(source, sheet);
            check(pages.size() == 2, "keep written turn during vertical spread");
            var first = pages.get(0).scene().anchors();
            var last = pages.get(1).scene().anchors();
            double gap = first.get(1).top() - first.get(0).top() - 4;
            check(Math.abs(gap - (enabled ? 24 / 4.5 : 7)) < .07, "weighted staff distance " + gap);
            check(last.get(1).top() - last.get(0).top() == 11, "single system retains preferred distance");
        }

        String trio = pair.replace("</Style>", "<maxStaffSpread>9</maxStaffSpread></Style>"
                + "<Part><Staff id='1'/></Part><Part><Staff id='2'><bracket type='1' span='2'/></Staff>"
                + "<Staff id='3'/></Part>").replace("</Score>", "<Staff id='3'>" + music + "</Staff></Score>");
        for (boolean enabled : new boolean[] {true, false}) {
            var source = nativeScore(enabled ? trio : trio.replace("<Style>", "<Style><enableVerticalSpread>0</enableVerticalSpread>"));
            var sheet = new Paper(100, 130, 4, 4, 4, 4, 1.75, null, source.paper().spacing());
            var pages = Layout.pages(source, sheet);
            var a = pages.get(0).scene().anchors();
            check(pages.size() == 2 && a.size() == 6, "spread preserves written turns");
            check(a.get(1).top() - a.get(0).top() == (enabled ? 13 : 11), "respect maximum staff spread");
            check(a.get(2).top() - a.get(1).top() == 11, "brace retains preferred gap");
        }

        var upper = new Skyline(100, 0, 4);
        var lower = new Skyline(100, 10, 14);
        upper.note(8, 10, 6.5, 0, 4);
        lower.note(8, 10, 7.5, 10, 14);
        check(upper.staffShift(lower, 0) == -3.5, "normal clearance within a written page");
        upper.note(8, 10, 7, 0, 4);
        check(upper.staffShift(lower, 0) == -2.5, "third ledger line below upper staff");
        upper = new Skyline(100, 0, 4);
        lower.note(8, 10, 7, 10, 14);
        check(upper.staffShift(lower, 0) == -2.5 && upper.staffShift(lower, 1.5) == -4,
                "third ledger line above lower staff and compression floor");
        upper.include(40, 50, 0, 9);
        check(upper.staffShift(lower, 0) == .75, "remote ledger does not push distant text down");
        var fragment = new Skyline(100, 10, 14);
        fragment.note(44, 46, 7, 10, 14);
        lower.merge(fragment);
        check(upper.staffShift(lower, 0) == 1.75, "merged ledger retains local clearance");
        lower.move(1.75);
        check(upper.staffShift(lower, 0) == 0, "clearance accounts for staff movement");

        String bar = "<Measure><voice><Rest><durationType>measure</durationType></Rest></voice></Measure>";
        String style = "<staffDistance>9</staffDistance><akkoladeDistance>7</akkoladeDistance>"
                + "<minStaffSpread>4</minStaffSpread><maxStaffSpread>8</maxStaffSpread>"
                + "<maxAkkoladeDistance>6</maxAkkoladeDistance><minVerticalDistance>0.5</minVerticalDistance>";
        String xml = "<museScore><Score><Style>" + style + "</Style>"
                + "<Part><Staff id='1'/></Part><Part><Staff id='2'><bracket type='1' span='2'/></Staff>"
                + "<Staff id='3'/></Part><Staff id='1'>" + bar + "</Staff><Staff id='2'>" + bar
                + "</Staff><Staff id='3'>" + bar + "</Staff></Score></museScore>";
        for (boolean spread : new boolean[] {true, false}) {
            String input = spread ? xml : xml.replace("<Style>", "<Style><enableVerticalSpread>0</enableVerticalSpread>");
            Score score = nativeScore(input);
            var a = Layout.pages(score, score.paper()).get(0).scene().anchors();
            check(a.get(1).top() - a.get(0).top() == (spread ? 12 : 13), "ordinary staff distance");
            check(a.get(2).top() - a.get(1).top() == (spread ? 10 : 11), "brace distance");
            var distances = score.paper().spacing().staves();
            check(distances.gap(score.braced(1, 2), 5) == (spread ? 4 : 2), "staff spread floor");
        }
    }

    private static void staffGroups() throws Exception {
        var score = ScoreFiles.read(Path.of("examples/staff-groups.musicxml"));
        check(score.joinedBarlines().equals(java.util.Set.of(0, 2)), "nested barline joins preserve piano");
        var scene = Layout.engrave(score, 100);
        var brackets = scene.ink().stream().filter(Scene.Bracket.class::isInstance)
                .map(Scene.Bracket.class::cast).toList();
        check(brackets.stream().map(Scene.Bracket::join).toList()
                .equals(List.of(Join.BRACE, Join.SQUARE, Join.LINE, Join.BRACKET)), "staff group shapes");
        double outside = brackets.get(3).x();
        check(outside < brackets.get(1).x() && outside < brackets.get(2).x()
                && brackets.get(2).x() < brackets.get(0).x(), "nested columns");
        for (var op : scene.ink())
            if (op instanceof Scene.Caption c && c.role() == Credits.Role.INSTRUMENT)
                check(c.x() < outside - 1, "instrument label clears outer group");
        String between = java.nio.file.Files.readString(Path.of("examples/staff-groups.musicxml"))
                .replace(">yes</group-barline>", ">Mensurstrich</group-barline>");
        var choral = MusicXml.read(new ByteArrayInputStream(between.getBytes(StandardCharsets.UTF_8)));
        check(choral.withLastSystemFillLimit(0).mensurstriche().equals(java.util.Set.of(0)),
                "preserve inter-staff rules on reflow");
        var layout = Layout.engrave(choral, 100);
        double upper = layout.anchors().get(0).top();
        double lower = layout.anchors().stream().filter(a -> a.staff() == 1).findFirst().orElseThrow().top();
        check(layout.ink().stream().anyMatch(op -> op instanceof Scene.Line l && l.x() == l.endX()
                && l.y() == upper + 4 && l.endY() == lower), "barline spans only the gap");
        var nativeGroups = nativeScore("""
                <museScore><Score><Part><Staff id="1">
                <bracket type="3" span="2" col="1"/><bracket type="2" span="2" col="0"/>
                </Staff><Staff id="2"/></Part>
                <Staff id="1"><Measure><voice/></Measure></Staff>
                <Staff id="2"><Measure><voice/></Measure></Staff></Score></museScore>
                """);
        check(nativeGroups.groups().stream().map(Group::join).toList().equals(List.of(Join.SQUARE, Join.LINE)),
                "native bracket columns and type numbers");
    }

    private static void staffSpacers() throws Exception {
        String rest = "<voice><Rest><durationType>measure</durationType></Rest></voice>";
        String line = "<LayoutBreak><subtype>line</subtype></LayoutBreak>";
        String xml = """
                <museScore><Score><Style><enableVerticalSpread>0</enableVerticalSpread>
                <staffDistance>8</staffDistance></Style>
                <Part><Staff id="1"/></Part><Part><Staff id="2"><distOffset>1</distOffset></Staff></Part>
                <Staff id="1">
                <Measure>REST</Measure>
                <Measure><vspacerDown>12</vspacerDown>REST LINE</Measure>
                <Measure><vspacerFixed>5</vspacerFixed>REST LINE</Measure>
                <Measure>REST LINE</Measure>
                <Measure>REST</Measure></Staff>
                <Staff id="2">
                <Measure>REST</Measure><Measure>REST</Measure><Measure>REST</Measure>
                <Measure><vspacerUp>11</vspacerUp>REST</Measure>
                <Measure><vspacerUp>4</vspacerUp>REST</Measure></Staff>
                </Score></museScore>
                """.replace("REST", rest).replace("LINE", line);
        var tight = nativeScore(xml.replace(">5</vspacerFixed>", ">2</vspacerFixed>"));
        var pairAtLimit = Layout.prepare(tight, tight.paper()).scene().anchors().stream()
                .filter(a -> a.bar() == 2).toList();
        check(pairAtLimit.get(1).top() - pairAtLimit.get(0).top() >= 8, "protect both clefs in a tight fixed gap");
        for (int offset : new int[]{1, -1}) {
            var score = nativeScore(xml.replace(">1</distOffset>", ">" + offset + "</distOffset>"));
            var anchors = Layout.prepare(score, score.paper()).scene().anchors();
            int[] gaps = {12, 12, 5, 11, 8 + offset};
            for (int i = 0; i < gaps.length; i++) {
                int bar = i;
                var pair = anchors.stream().filter(a -> a.bar() == bar).toList();
                check(pair.get(1).top() - pair.get(0).top() == 4 + gaps[i], "staff spacer in measure " + i);
            }
        }
    }

    private static void verticalSpacing() throws Exception {
        String rest = "<Rest><durationType>measure</durationType></Rest>";
        String note = "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String bar = "<Measure><voice>%s</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>";
        String xml = "<museScore><Score><Style><hideEmptyStaves>1</hideEmptyStaves>"
                + "<dontHideStavesInFirstSystem>1</dontHideStavesInFirstSystem></Style>"
                + "<Staff id='1'>" + bar.formatted(rest).repeat(2) + bar.formatted(note) + "</Staff>"
                + "<Staff id='2'>" + bar.formatted(note).repeat(2) + bar.formatted(rest) + "</Staff></Score></museScore>";
        var score = nativeScore(xml);
        var layout = Layout.prepare(score, score.paper());
        check(layout.boxes().stream().map(Pagination.SystemBox::visibleStaves).toList()
                .equals(java.util.List.of(2, 1, 1)), "keep full opening then hide either silent staff");
        check(layout.scene().anchors().size() == 6, "hidden staves retain silent anchors");
        var full = score.withStaffVisibility(StaffVisibility.ALL);
        var compact = score.withStaffVisibility(StaffVisibility.HIDE_EMPTY);
        check(Layout.prepare(full, full.paper()).boxes().stream().allMatch(row -> row.visibleStaves() == 2),
                "restore all silent staves despite native style");
        var reduced = Layout.prepare(compact, compact.paper());
        check(reduced.boxes().stream().allMatch(row -> row.visibleStaves() == 1)
                && reduced.scene().anchors().size() == 6, "hide silent staves including opening");
        check(compact.staves().equals(score.staves()) && score.withStaffVisibility(StaffVisibility.KEEP_FIRST_SYSTEM) == score,
                "changing the layout policy preserves the source score");
        for (var row : layout.boxes()) {
            var ops = layout.scene().ink().subList(row.firstInk(), row.endInk());
            check(ops.stream().filter(op -> op instanceof Scene.Line l && l.thickness() == .11).count()
                    == row.visibleStaves() * 5L, "only visible staff rules");
        }
        String played = "<measure><note><pitch><step>C</step><octave>4</octave></pitch>"
                + "<duration>4</duration><type>whole</type></note></measure>";
        String line = played.replace("<measure>", "<measure><print new-system='yes'/>");
        Score written = parse(played + line.repeat(2) + line.replace("new-system", "new-page"));
        var rows = Layout.prepare(written, Paper.A4).boxes();
        double used = rows.subList(0, 3).stream().mapToDouble(Pagination.SystemBox::height).sum()
                + rows.get(1).minimumGap() + rows.get(2).minimumGap();
        var pages = Layout.pages(written, Paper.A4.width(), used + 12 - 1);
        check(pages.size() == 2 && pages.get(1).first() == 3, "share a small deficit across written systems");
        check(Layout.pages(written, Paper.A4.width(), used + 12 - 6).size() > 2,
                "retain a turn when the page cannot fit safely");
        var sheet = new Paper(Paper.A4.width(), used + 6, 4, 4, 6, 6, 1.75);
        var fit = StaffFit.fit(written, sheet, 5, Pagination.Fill.SOURCE, Pagination.Turns.SOURCE);
        check(fit.pages().size() == 2 && fit.pages().get(1).first() == 3
                && fit.paper().spaceMm() >= 1.25 && fit.paper().spaceMm() < 1.75,
                "fit the requested turn above minimum size");
        var limited = StaffFit.fit(written, sheet, 6.99, Pagination.Fill.SOURCE, Pagination.Turns.SOURCE);
        check(limited.pages().size() > 2 && limited.paper() == sheet, "keep largest scale on equal page counts");
        var automatic = parse(played + line.repeat(3));
        check(StaffFit.fit(automatic, sheet, 5, Pagination.Fill.SOURCE, Pagination.Turns.RESTS).paper() == sheet,
                "no written page target leaves scale unchanged");
    }

    private static void authoredStaffVisibility() throws Exception {
        String part = "<part id='%s'>%s</part>";
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        String rest = "<note><rest measure='yes'/><duration>4</duration><type>whole</type></note>";
        String measure = "<measure><print new-system='yes'/>%s%s</measure>";
        String all = measure.formatted("", note).repeat(4);
        String details = "<attributes><staff-details print-object='%s' print-spacing='%s'/></attributes>";
        String middle = measure.formatted("", note) + measure.formatted(details.formatted("no", "no"), rest)
                + measure.formatted(details.formatted("no", "yes"), rest) + measure.formatted(details.formatted("yes", "yes"), note);
        var root = Xml.parse(new ByteArrayInputStream(("<score-partwise>" + part.formatted("P1", all)
                + part.formatted("P2", middle) + part.formatted("P3", all) + "</score-partwise>")
                .getBytes(StandardCharsets.UTF_8)));
        var score = MusicXml.read(root);
        var layout = Layout.prepare(score, score.paper());
        check(layout.scene().anchors().size() == 12, "cutaway retains all timing anchors");
        check(layout.boxes().stream().map(Pagination.SystemBox::visibleStaves).toList()
                .equals(java.util.List.of(3, 2, 3, 3)), "cutaway retains blank staff height");
        int[] rules = {15, 10, 10, 15};
        for (int i = 0; i < rules.length; i++) {
            var system = layout.boxes().get(i);
            long lines = layout.scene().ink().subList(system.firstInk(), system.endInk()).stream()
                    .filter(op -> op instanceof Scene.Line l && l.thickness() == .11).count();
            check(lines == rules[i], "hidden staff rules omitted for each system");
        }
        var full = score.withStaffVisibility(StaffVisibility.ALL);
        check(Layout.prepare(full, full.paper()).boxes().stream().allMatch(row -> row.visibleStaves() == 3),
                "all-staves override restores authored hidden rows");
        var inline = Xml.parse(new ByteArrayInputStream(("<score-partwise>" + part.formatted("P1", all)
                + part.formatted("P2", middle) + part.formatted("P3", all) + "</score-partwise>")
                .replace("<print new-system='yes'/>", "").getBytes(StandardCharsets.UTF_8)));
        var single = MusicXml.read(inline);
        var reflow = Layout.engrave(single, 180);
        var heads = reflow.anchors().stream().filter(a -> a.staff() == 1).toList();
        check(heads.size() == 4 && heads.stream().allMatch(a -> a.top() == heads.get(0).top()),
                "partial staff visibility retains the staff position and all anchors");
        double middleTop = heads.get(0).top();
        var middleRules = reflow.ink().stream().filter(op -> op instanceof Scene.Line l && l.thickness() == .11
                        && l.y() == middleTop).map(Scene.Line.class::cast).toList();
        check(middleRules.size() == 2 && middleRules.get(0).endX() < heads.get(1).headX()
                && middleRules.get(1).x() > heads.get(2).headX(), "two printed staff segments with a cutaway opening");
        check(reflow.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe050
                && g.y() > middleTop && g.y() < middleTop + 4).count() == 2,
                "returning staff restores the clef");
        String marked = middle.replaceFirst("</note>", "<notations><slur type='start' placement='above'/></notations></note>");
        int last = marked.lastIndexOf("</note>");
        marked = marked.substring(0, last) + "<notations><slur type='stop'/></notations>" + marked.substring(last);
        var spanning = Xml.parse(new ByteArrayInputStream(("<score-partwise>" + part.formatted("P1", all)
                + part.formatted("P2", marked) + part.formatted("P3", all) + "</score-partwise>")
                .replace("<print new-system='yes'/>", "").getBytes(StandardCharsets.UTF_8)));
        var phrased = Layout.engrave(MusicXml.read(spanning), 180);
        var fragments = phrased.ink().stream().filter(Scene.Curve.class::isInstance).map(Scene.Curve.class::cast).toList();
        check(fragments.size() == 2 && fragments.get(0).endX() < fragments.get(1).x(),
                "slur continues only over printed staff fragments");
    }

    private static void staffSizes() throws Exception {
        String note = "<note><pitch><step>C</step><octave>5</octave></pitch>"
                + "<duration>1</duration><type>quarter</type></note>";
        String measure = "<measure><attributes>%s</attributes>%s</measure>";
        String part = "<part id='%s'>%s</part>";
        String size = "<staff-details><staff-size>%s</staff-size></staff-details>";
        String regular = measure.formatted("", note.repeat(4));
        String reduced = measure.formatted(size.formatted(70), note.repeat(4));
        String enlarged = measure.formatted(size.formatted(125), note.repeat(4));
        String xml = "<score-partwise>" + part.formatted("P1", regular.repeat(2))
                + part.formatted("P2", reduced + enlarged) + "</score-partwise>";
        var score = MusicXml.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
        var layout = Layout.prepare(score, score.paper());
        check(layout.boxes().size() == 2, "size changes start a system");
        var anchors = layout.scene().anchors();
        for (int bar = 0; bar < 2; bar++) {
            final int b = bar;
            var common = anchors.stream().filter(a -> a.staff() == 0 && a.bar() == b).toList();
            var styled = anchors.stream().filter(a -> a.staff() == 1 && a.bar() == b).toList();
            double factor = bar == 0 ? .7 : 1.25;
            check(common.size() == 4 && styled.size() == 4, "all scaled staff anchors retained");
            for (int i = 0; i < common.size(); i++) {
                var a = common.get(i);
                var c = styled.get(i);
                check(Math.abs(a.x() - c.x()) < 1e-6 && c.staffScale() == factor
                        && Math.abs((a.y() - a.top()) * factor - (c.y() - c.top())) < 1e-6,
                        "scaled staff retains rhythmic grid and written pitch");
            }
        }
        var scaled = layout.scene().ink().stream().filter(Scene.Scaled.class::isInstance)
                .map(Scene.Scaled.class::cast).toList();
        check(scaled.size() == 2 && scaled.get(0).factor() == .7 && scaled.get(1).factor() == 1.25,
                "row drawings use independent staff scales");
        for (var row : scaled) {
            long rules = row.parts().stream().filter(op -> op instanceof Scene.Line l && l.thickness() == .11).count();
            check(rules == 5, "five staff lines before uniform scaling");
        }
        String nativeXml = "<museScore><Score><Part><Staff><StaffType group='pitched'><small>1</small>"
                + "<mag>0.8</mag></StaffType></Staff></Part><Staff><Measure><voice>"
                + "<Chord><durationType>whole</durationType><Note><pitch>60</pitch></Note></Chord>"
                + "</voice></Measure></Staff></Score></museScore>";
        var nativeScore = nativeScore(nativeXml);
        check(Math.abs(nativeScore.systemLayout().staffSize(0, 0) - .56) < 1e-8, "native size and small-staff multiplier");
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
        var crossScore = parse(cross).withLastSystemFillLimit(0);
        var crossBroken = Layout.pages(crossScore, crossScore.paper()).get(0).scene();
        var crossFragments = crossBroken.ink().stream().filter(Scene.Curve.class::isInstance)
                .map(Scene.Curve.class::cast).toList();
        check(crossFragments.size() == 2 && SlurAudit.clear(crossBroken),
                "continuation across unequal staff positions and a system break");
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
        var attacks = Layout.engrave(marked, 40).anchors();
        double signedGap = attacks.get(1).x() - attacks.get(0).x();
        double clearGap = attacks.get(2).x() - attacks.get(1).x();
        check(signedGap > clearGap && signedGap < clearGap + 1.4,
                "sharp shares space with rhythm without losing clearance");
        check(Math.abs(attacks.get(3).x() - attacks.get(2).x() - clearGap) < 1e-6,
                "ordinary beats remain even after accidental");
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
        var wide = new Paper(128, 160, 4, 4, 6, 6, Paper.A4.spaceMm());
        check(styled.spacingRatio() == 1.15 && Layout.prepare(styled, wide).boxes().get(0).end() == 4,
                "flat external spacing keeps a dense written line intact");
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
                && Math.abs(g.x() - a.headX() - 1.25) < .001 && g.y() == a.y() - .25), "native rest dot");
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
        var shortLine = new Curves.SystemLine(0, 11.5, 0, List.of(from), List.of());
        var tip = TieFit.fit(shortLine, bar, from, null, 4.5, 1, false);
        check(tip.yAt(.5) < tip.y() && Math.abs(tip.yAt(.5) - 4) >= .15, "short tie clear of staff line");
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

    private static void duplex() throws Exception {
        String row = "<measure><print new-page='yes'/><note><pitch><step>D</step><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type></note></measure>";
        String xml = """
                <score-partwise><defaults><page-layout>
                  <page-margins type="even"><left-margin>40</left-margin><right-margin>120</right-margin>
                    <top-margin>90</top-margin><bottom-margin>60</bottom-margin></page-margins>
                  <page-margins type="odd"><left-margin>100</left-margin><right-margin>40</right-margin>
                    <top-margin>60</top-margin><bottom-margin>60</bottom-margin></page-margins>
                </page-layout></defaults><part>""" + row.repeat(3) + "</part></score-partwise>";
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        Paper paper = score.paper();
        check(paper.systemArea().right() == 6 && paper.side(1).right() == 12, "common duplex width");
        var pages = Layout.pages(score, paper);
        var even = pages.get(1).scene();
        var odd = pages.get(2).scene();
        var a = even.anchors().get(0);
        var b = odd.anchors().get(0);
        check(Math.abs(b.x() - a.x() - 6) < 1e-6 && Math.abs(a.top() - b.top() - 3) < 1e-6,
                "alternating playback anchors");
        check(even.ink().stream().anyMatch(i -> i instanceof Scene.Line l && l.x() == 4
                && Math.abs(l.endX() - paper.width() + 12) < 1e-6), "even staff margins");

        var rows = new java.util.ArrayList<Pagination.SystemBox>();
        for (int h : new int[]{10, 10, 22, 10}) {
            int i = rows.size();
            rows.add(new Pagination.SystemBox(i, i + 1, false, 0, h, 2, 0, 0, 0, 0, 1, 0, 0));
        }
        var blank = new Scene(100, 100, java.util.List.of(), java.util.List.of());
        var small = new Paper(100, 40, 4, 4, 5, 5, 1.75, new Paper.Margins(4, 4, 12, 12));
        var reduced = small.withStaffHeightMm(5);
        check(reduced.spaceMm() == 1.25 && reduced.spacing().equals(small.spacing()), "five-line staff height");
        for (int parity = 0; parity < 2; parity++) {
            Paper original = small.side(parity), scaled = reduced.side(parity);
            check(Math.abs(original.width() * original.spaceMm() - scaled.width() * scaled.spaceMm()) < 1e-8
                    && Math.abs(original.height() * original.spaceMm() - scaled.height() * scaled.spaceMm()) < 1e-8
                    && Math.abs(original.left() * original.spaceMm() - scaled.left() * scaled.spaceMm()) < 1e-8
                    && Math.abs(original.capacity() * original.spaceMm() - scaled.capacity() * scaled.spaceMm()) < 1e-8,
                    "print scale preserves sheet and two-sided margins");
        }
        var turns = Pagination.fit(blank, rows, small, score.numbering());
        check(turns.size() == 4 && turns.get(2).first() == 2, "reserve taller recto for large system");

        var rules = new Scene(100, 100, java.util.List.of(new Scene.Line(4, 0, 96, 0, .1),
                new Scene.Line(4, 0, 96, 0, .1), new Scene.Line(4, 0, 96, 0, .1)), java.util.List.of());
        var mixed = java.util.List.of(new Pagination.SystemBox(0, 1, false, 0, 10, 0, 0, 1, 0, 0, 1, 0, 0),
                new Pagination.SystemBox(1, 2, false, 0, 10, 7, 1, 2, 0, 0, 1, 0, 0),
                new Pagination.SystemBox(2, 3, false, 0, 10, 1, 2, 3, 0, 0, 1, 0, 0));
        var compact = new Paper(100, 49, 4, 4, 5, 5, 1.75, null, new Paper.VerticalSpacing(0, 0, 8.5, 32, 6, 2.5));
        var fitted = Pagination.fit(rules, mixed, compact, score.numbering()).get(0).scene().ink();
        check(((Scene.Line) fitted.get(1)).y() == 22 && ((Scene.Line) fitted.get(2)).y() == 34,
                "compress only gaps with spare room");
        pageFill(score.numbering());
        automaticTurns(score.numbering());
    }

    private static void turnWindows() throws Exception {
        String pitch = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>";
        String rest = "<note><rest/><duration>1</duration><type>quarter</type></note>";
        String part = "<measure>" + pitch + rest + "</measure><measure>" + rest + pitch + "</measure>";
        var gap = TurnWindows.measure(parse(part));
        check(gap.quarters(1) == 2 && gap.reward(1) == .15, "join rests across the page turn");
        var held = parse(part + "</part><part>" + part.replace(rest, pitch));
        check(TurnWindows.measure(held).quarters(1) == 0, "all staves must be free");
        check(TurnWindows.measure(parse(part.replace(rest, ""))).quarters(1) == 0, "no padding for pickups");
    }

    private static void automaticTurns(Numbering numbering) throws Exception {
        var rows = new java.util.ArrayList<Pagination.SystemBox>();
        var ink = new java.util.ArrayList<Scene.Ink>();
        for (int i = 0; i < 12; i++) {
            ink.add(new Scene.Line(4, 0, 96, 0, .1));
            rows.add(new Pagination.SystemBox(i, i + 1, false, 0, 10, 2, i, i + 1, 0, 0, 1, 0, 0));
        }
        // Four rows only fit by sacrificing both borders and most of the rule spacing.
        var sheet = new Paper(100, 58, 4, 4, 5, 5, 1.75, null, new Paper.VerticalSpacing(2, 2, 6, 32, 6, 2.5));
        var scene = new Scene(100, 144, ink, java.util.List.of());
        var pages = Pagination.fit(scene, rows, sheet, numbering);
        check(pages.size() == 4, "avoid repeatedly compressing automatic pages");
        for (var page : pages) {
            check(page.end() - page.first() == 3, "balance automatic systems across pages");
            var lines = page.scene().ink();
            check(((Scene.Line) lines.get(0)).y() == 7 && ((Scene.Line) lines.get(2)).y() == 41,
                    "reserve both page borders and equalize rule spacing");
        }
        var roomy = new Paper(100, 88, 4, 4, 5, 5, 1.75, null, sheet.spacing());
        var turns = Pagination.fit(scene, rows, roomy, numbering);
        check(turns.stream().map(page -> page.end() - page.first()).toList().equals(List.of(5, 4, 3)),
                "avoid leaving a sparse final page after two full pages");
        String note = "<measure><note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration><type>half</type></note></measure>";
        String pause = "<measure><note><rest/><duration>2</duration><type>half</type></note></measure>";
        var unbroken = TurnWindows.measure(parse(note.repeat(12)));
        check(unbroken.reward(1) == 0, "a playing turn must leave page balance unchanged");
        var windows = TurnWindows.measure(parse((note.repeat(3) + pause).repeat(3)));
        var quiet = Pagination.fit(scene, rows, roomy, numbering, SystemLayout.EMPTY, Pagination.Fill.SOURCE, windows);
        check(quiet.stream().map(Pagination.Page::end).toList().equals(List.of(4, 8, 12)),
                "prefer turns on rests when the page balance permits");
        var last = turns.get(2).scene().ink();
        check(((Scene.Line) last.get(1)).y() - ((Scene.Line) last.get(0)).y() == 22,
                "limit automatic spread to one extra allowance per gap");
        // Three systems fit only by losing every bit of the requested page borders.
        var shortSheet = new Paper(100, 48, 4, 4, 5, 5, 1.75, null, new Paper.VerticalSpacing(3, 3, 4, 32, 6, 2.5));
        var spread = Pagination.fit(scene, rows.subList(0, 6), shortSheet, numbering);
        check(spread.size() == 3 && spread.stream().allMatch(page -> page.end() - page.first() == 2),
                "preserve outer staff margins on repeated crowded pages");
    }

    private static void pageFill(Numbering numbering) {
        var rows = new java.util.ArrayList<Pagination.SystemBox>();
        var ink = new java.util.ArrayList<Scene.Ink>();
        for (int i = 0; i < 4; i++) {
            ink.add(new Scene.Line(4, 0, 96, 0, .1));
            rows.add(new Pagination.SystemBox(i, i + 1, i == 2, 0, 4, 2, i, i + 1, 0, 0, 1, 0, 0));
        }
        var scene = new Scene(100, 100, ink, java.util.List.of());
        var sheet = new Paper(100, 100, 4, 4, 5, 5, 1.75);
        var hints = new SystemLayout(java.util.Map.of(3, new SystemLayout.Insets(0, 0, null, 12.0)),
                java.util.Map.of());
        var pairs = new java.util.ArrayList<Pagination.SystemBox>();
        for (int i = 0; i < 4; i++)
            pairs.add(new Pagination.SystemBox(i, i + 1, i == 2, 0, 14, 2, i, i + 1, 0, 0, 2, 0, 0));
        var paired = Pagination.fit(scene, pairs, sheet, numbering);
        var interior = paired.get(0).scene().ink();
        var last = paired.get(1).scene().ink();
        check(((Scene.Line) interior.get(1)).y() == 12 + 14 + 32, "interior pair uses maximum system spread");
        check(((Scene.Line) last.get(1)).y() == 12 + 14 + 29.5, "final pair counts inner space once");
        for (var fill : Pagination.Fill.values()) {
            var pages = Pagination.fit(scene, rows, sheet, numbering, hints, fill);
            check(pages.size() == 2 && pages.get(1).first() == 2, "fill preserves page break");
            for (int i = 0; i < 2; i++) {
                double natural = i == 0 ? 8.5 : 12;
                double gap = switch (fill) {
                    case SOURCE -> 20.5;
                    case JUSTIFY, BALANCED -> 68;
                    case RAGGED -> natural;
                    case RAGGED_LAST -> i == 0 ? 68 : natural;
                };
                var lines = pages.get(i).scene().ink();
                check(((Scene.Line) lines.get(0)).y() == 12 && ((Scene.Line) lines.get(1)).y() == 16 + gap,
                        "page gap for " + fill + " on page " + (i + 1));
            }
        }

        // Three systems on page one and two on page two. Carry the rule gap,
        // even though the last page has enough room for a much larger gap.
        ink.add(new Scene.Line(4, 0, 96, 0, .1));
        rows.clear();
        for (int i = 0; i < 5; i++)
            rows.add(new Pagination.SystemBox(i, i + 1, i == 3, 0, 4, 2, i, i + 1, 0, 0, 1, 0, 0));
        var five = new Scene(100, 100, ink, List.of());
        var balanced = Pagination.fit(five, rows, sheet, numbering, SystemLayout.EMPTY, Pagination.Fill.BALANCED);
        check(balanced.size() == 2 && balanced.get(1).first() == 3, "retain short final page");
        for (var page : balanced)
            check(((Scene.Line) page.scene().ink().get(1)).y() == 48, "carry the preceding system gap");
        var single = Pagination.fit(five, rows.subList(0, 2), sheet, numbering, SystemLayout.EMPTY, Pagination.Fill.BALANCED);
        check(((Scene.Line) single.get(0).scene().ink().get(1)).y() == 24.5, "natural gap on single page");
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
            check(beams.size() == 2 && beams.stream().allMatch(b -> Math.abs(b.yAt(b.endX() - .06) - b.yAt(b.x() + .06) + .5) < 1e-8),
                    "both beams follow hand contours");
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

    public static void main(String[] files) throws Exception {
        duplex();
        beamGroups();
        nativeCrossBeams();
        Formats.run();
        voices();
        tieClearance();
        verticalSpace();
        restPlacement();
        DrumMapTest.main(new String[0]);
        HarmonyTest.main(new String[0]);
        DivisionsTest.main(new String[0]);
        FiguredBassTest.main(new String[0]);
        technique();
        chordMarks();
        gestures();
        rollsAndSlides();
        verticalSpacing();
        authoredStaffVisibility();
        xmlCurveCoordinates();
        staffSizes();
        turnWindows();
        MeasureRepeatTest.run();
        SlashTest.run();
        CueTest.run();
        HeadParenthesesTest.run();
        BeamShapeTest.run();
        BeamedRestTest.run();
        hiddenNotations();
        phraseBreaks();
        keepMeasures();
        letRing();
        pageSpacing();
        staffSpacing();
        staffSpacers();
        staffGroups();
        writtenSpacing();
        finalSystemSpacing();
        automaticSystems();
        manualPlacement();
        inferredNotation();
        multipleRests();
        repeatBoundaries();
        lyricPlacement();
        styledLyrics();
        styledDirections();
        textFamilies();
        textDecorations();
        expressions();
        rehearsalLabels();
        signatures();
        meterForms();
        compositeMeter();
        meterPresentation();
        meterBreaks();
        boundarySignatures();
        openingKeySpace();
        courtesySignatures();
        sharedWarningSpace();
        slurClearance();
        chordSymbols();
        octavesAndTuplets();
        tupletBreaks();
        String pitch = "<pitch><step>C</step><octave>4</octave></pitch>";
        String note = "<note>" + pitch + "<duration>1</duration><type>16th</type></note>";
        String attributes = "<attributes><divisions>4</divisions></attributes>";
        String bar = "<measure>" + attributes + note.repeat(8) + "</measure>";
        var restScore = parse("<measure><note><rest measure='yes'/><duration>4</duration></note></measure>");
        var rest = Layout.engrave(restScore, 60).anchors().get(0);
        check(rest.headX() > rest.x(), "center whole measure rest independently of beat");
        String row = bar.replace("<measure>", "<measure><print new-system='yes'/>");
        var forced = Layout.pages(parse(bar + row + row.replace("new-system", "new-page")), 114, 160);
        check(forced.get(1).scene().ink().stream().anyMatch(op -> op instanceof Scene.Caption c
                && c.role() == Credits.Role.PAGE && c.text().equals("2") && c.align() == Scene.Align.LEFT),
                "verso page number");
        check(forced.size() == 2 && forced.get(0).end() == 2, "explicit page break");
        var balanced = Layout.pages(parse(row.repeat(5)), 114, 48);
        check(balanced.size() == 2 && balanced.get(0).end() == 3, "avoid orphan system");
        var score = parse(bar);
        var scene = Layout.engrave(score, Layout.DEFAULT_WIDTH);
        check(scene.ink().stream().filter(Scene.Beam.class::isInstance).count() == 4, "beat groups");
        check(scene.equals(Layout.engrave(score, Layout.DEFAULT_WIDTH)), "stable drawing");
        String second = note.replace("<note>", "<note><chord/>").replace("<step>C", "<step>D");
        for (String stem : java.util.List.of("up", "down")) {
            var chord = parse("<measure>" + attributes + note.replace("</note>", "<stem>" + stem
                    + "</stem></note>") + second + "</measure>");
            var heads = Layout.engrave(chord, 100).anchors();
            check(heads.get(0).x() == heads.get(1).x(), "retain shared time");
            check(Math.abs(heads.get(0).headX() - heads.get(1).headX()) > 1, "separate seconds");
        }
        String shortEnd = note.replace("16th", "32nd");
        String pulse = attributes.replace(">4<", ">8<") + note.replace(">1<", ">2<").repeat(2);
        var mixed = Layout.engrave(parse("<measure>" + pulse + shortEnd + "</measure>"), 100);
        check(mixed.ink().stream().filter(Scene.Beam.class::isInstance).count() == 4, "secondary break");
        String start = note.replace("</note>", "<notations><slur type='start' placement='above'/>"
                + "<tied type='start'/></notations></note>");
        String stop = start.replace("'start'", "'stop'");
        var split = Layout.engrave(parse("<measure>" + attributes + start + "</measure>"
                + "<measure><print new-system='yes'/>" + stop + "</measure>"), 100);
        check(split.ink().stream().filter(Scene.Curve.class::isInstance).count() == 4, "split spans");
        String grace = "<note><grace slash='yes'/>" + pitch + "<type>eighth</type></note>";
        for (String lyric : List.of("", "<lyric><text>ah</text></lyric>")) {
            String beat = "<note>" + pitch + "<duration>1</duration><type>quarter</type></note>";
            var pickup = parse("<measure>" + beat + grace + beat.repeat(2)
                    + beat.replace("</note>", lyric + "</note>") + "</measure>").withLastSystemFillLimit(0);
            var wide = Layout.engrave(pickup, 82).anchors();
            check(Math.abs(2 * wide.get(2).x() - wide.get(0).x() - wide.get(3).x()) < .001,
                    "grace note preserves the pulse");
            var narrow = Layout.engrave(pickup, 32).anchors();
            check(narrow.get(1).x() - narrow.get(0).x() >= 1.45 && narrow.get(4).x() < 32,
                    "grace note clears preceding attack on a tight line");
        }
        var interrupted = Layout.engrave(parse("<measure>" + attributes + note + grace + note + "</measure>"), 90);
        check(interrupted.ink().stream().filter(Scene.Beam.class::isInstance).count() == 2, "beam through grace");
        check(interrupted.ink().stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .anyMatch(l -> l.x() != l.endX() && l.y() != l.endY()), "grace slash");
        String declared = "<score-partwise><identification><encoding><supports element='beam' type='yes'/>"
                + "</encoding></identification><part>" + bar + "</part></score-partwise>";
        var flagged = Layout.engrave(MusicXml.read(new ByteArrayInputStream(
                declared.getBytes(StandardCharsets.UTF_8))), 90);
        check(flagged.ink().stream().noneMatch(Scene.Beam.class::isInstance), "declared beam support");
        var compact = Layout.engrave(parse(bar.repeat(3)), 100);
        check(compact.anchors().stream().map(Scene.Anchor::y).distinct().count() == 1, "avoid orphan bar");
        var poly = parse("<measure>" + attributes + "<note><grace/>" + pitch + "<type>eighth</type></note>"
                + note + note.replace("<note>", "<note><chord/>")
                + "<backup><duration>1</duration></backup>"
                + note.replace("<note>", "<note><voice>2</voice>") + note + "</measure>");
        var events = poly.staves().get(0).get(0).events();
        check(events.get(4).onset().equals(new Time(1, 4)), "voice cursor");
        var anchors = Layout.engrave(poly, Layout.DEFAULT_WIDTH).anchors();
        check(anchors.get(0).x() < anchors.get(1).x(), "grace spacing");
        check(anchors.get(1).x() == anchors.get(2).x() && anchors.get(2).x() == anchors.get(3).x(),
                "chord and voice alignment");
        check(new Time(1, 3).plus(new Time(1, 6)).equals(new Time(1, 2)), "exact tuplets");
        for (String file : files) {
            verify(ScoreFiles.read(Path.of(file)));
        }
        System.out.println("Passed");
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

    private static Scene.TupletMark firstTuplet(Scene scene) {
        return scene.ink().stream().filter(Scene.TupletMark.class::isInstance)
                .map(Scene.TupletMark.class::cast).findFirst().orElseThrow();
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

    private static double firstMeterX(Scene scene) {
        return scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .filter(g -> g.code() == 0xe084).findFirst().orElseThrow().x();
    }

    private static void openingKeySpace() throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String passage = "<museScore><Score><Staff id='1'><Measure><voice><KeySig><concertKey>%d</concertKey></KeySig>"
                + chord.repeat(4) + "</voice><LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>"
                + "<Measure><voice>" + chord.repeat(4) + "</voice></Measure></Staff></Score></museScore>";
        Scene noKey = Layout.engrave(nativeScore(passage.formatted(0)), 72);
        Scene oneSharp = Layout.engrave(nativeScore(passage.formatted(1)), 72);
        var plain = noKey.anchors();
        var keyed = oneSharp.anchors();
        double meterShift = firstMeterX(oneSharp) - firstMeterX(noKey);
        check(Math.abs(meterShift - 1.65) < 1e-6, "meter uses spare space beside a bare clef");
        check(Math.abs(keyed.get(0).x() - plain.get(0).x() - meterShift) < 1e-6,
                "same clearance between the printed meter and first note");
        String grace = chord.replace("<Chord>", "<Chord><acciaccatura/>").replace("quarter", "eighth");
        String pickup = passage.formatted(0).replace("<Measure><voice>" + chord, "<Measure><voice>" + grace + chord);
        var ornaments = Layout.engrave(nativeScore(pickup), 72).anchors();
        check(Math.abs(plain.get(4).x() - ornaments.get(4).x() - 1.1) < 1e-6,
                "opening grace note uses the bare clef margin");
        check(Math.abs(ornaments.get(5).x() - ornaments.get(4).x() - 2.05) < 1e-6,
                "opening grace note keeps its distance to the beat");
        var flat = Layout.engrave(nativeScore(passage.formatted(-1)), 72).anchors();
        check(Math.abs(flat.get(4).x() - plain.get(4).x() - 1.6) < 1e-6, "extra space after repeated flat");
        check(Math.abs(keyed.get(4).x() - flat.get(4).x() - .09) < 1e-6, "wider sharp at system opening");
        var pair = Layout.engrave(nativeScore(passage.formatted(-2)), 72).ink().stream()
                .filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .filter(g -> g.code() == 0xe260 && !g.noteAccidental()).toList();
        check(pair.size() == 4 && Math.abs(pair.get(1).x() - pair.get(0).x() - 1.11) < 1e-6,
                "flat columns keep separate bowls");
        check(keyed.get(4).top() > keyed.get(3).top(), "keep written line break after key");
    }

    private static void courtesySignatures() throws Exception {
        String rest = "<Rest><durationType>measure</durationType></Rest>";
        String source = "<museScore><Score><Style>%s</Style><Staff id='1'>"
                + "<Measure><voice><KeySig><concertKey>1</concertKey></KeySig>" + rest
                + "<Clef><concertClefType>F</concertClefType>%s</Clef></voice>"
                + "<LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>"
                + "<Measure><voice><KeySig><concertKey>0</concertKey>%s</KeySig>"
                + "<TimeSig><sigN>3</sigN><sigD>4</sigD>%s</TimeSig>" + rest
                + "</voice></Measure></Staff></Score></museScore>";
        String hide = "<showCourtesySig>0</showCourtesySig>";
        for (int mode = 0; mode < 3; mode++) {
            String xml = switch (mode) {
                case 0 -> source.formatted("", "", "", "");
                case 1 -> source.formatted("<genCourtesyClef>0</genCourtesyClef><genCourtesyKeysig>0</genCourtesyKeysig>"
                        + "<genCourtesyTimesig>0</genCourtesyTimesig>", "", "", "");
                default -> source.formatted("", "<showCourtesyClef>0</showCourtesyClef>", hide, hide);
            };
            Score score = nativeScore(xml);
            var scene = Layout.engrave(score, 90);
            var glyphs = scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast).toList();
            var clefs = glyphs.stream().filter(g -> g.code() == 0xe062).toList();
            var threes = glyphs.stream().filter(g -> g.code() == 0xe083).toList();
            var naturals = glyphs.stream().filter(g -> g.code() == 0xe261).toList();
            int expected = mode == 0 ? 2 : 1;
            check(clefs.size() == expected && threes.size() == expected && naturals.size() == 1,
                    "courtesy visibility and single key cancellation " + mode);
            var natural = naturals.get(0);
            check(clefs.get(0).x() < natural.x() && natural.x() < threes.get(0).x(), "signature order");
            if (mode == 0) {
                var rules = scene.ink().stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                        .filter(l -> l.x() == l.endX() && l.x() > clefs.get(0).x() && l.x() < natural.x()).toList();
                check(rules.size() == 2 && threes.get(0).x() < 86, "double barline before courtesy key and meter");
            }
            check((natural.x() > 60) == (mode == 0) && (clefs.get(0).scale() < 1) == (mode == 0),
                    "warning before the break or full header after it");
        }
    }

    private static void boundarySignatures() throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String clef = "<Clef><concertClefType>F</concertClefType><transposingClefType>F</transposingClefType></Clef>";
        String change = "<KeySig><concertKey>1</concertKey></KeySig><TimeSig><sigN>3</sigN><sigD>4</sigD></TimeSig>";
        for (boolean back : new boolean[]{false, true}) for (boolean forward : new boolean[]{false, true}) {
            String staff = "<Staff id='%d'><Measure><voice>" + chord.repeat(4) + "</voice>"
                    + (back ? "<endRepeat>2</endRepeat>" : "") + "</Measure><Measure>"
                    + (forward ? "<startRepeat/>" : "") + "<voice>%s" + change + chord.repeat(3)
                    + "</voice></Measure></Staff>";
            String xml = "<museScore><Score>" + staff.formatted(1, clef) + staff.formatted(2, "")
                    + "</Score></museScore>";
            var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            var scene = Layout.engrave(MuseScore.read(root, null), 110);
            var glyphs = scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast).toList();
            var keys = glyphs.stream().filter(g -> g.code() == 0xe262).toList();
            var times = glyphs.stream().filter(g -> g.code() == 0xe083).toList();
            double bass = glyphs.stream().filter(g -> g.code() == 0xe062).findFirst().orElseThrow().x();
            check(keys.size() == 2 && times.size() == 2 && keys.get(0).x() == keys.get(1).x()
                    && times.get(0).x() == times.get(1).x(), "align signatures when only one staff changes clef");
            double key = keys.get(0).x(), meter = times.get(0).x();
            check(bass < key && key < meter, "clef, key and meter order");
            var rules = scene.ink().stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(l -> l.x() == l.endX() && l.thickness() >= .16 && l.x() > bass - 4 && l.x() < meter + 5)
                    .map(Scene.Line::x).distinct().sorted().toList();
            check(rules.size() == (back && forward ? 4 : back || forward ? 2 : 1), "separate repeat rules around changes");
            if (!back && !forward) check(bass < rules.get(0) && rules.get(0) < key, "clef before ordinary rule");
            if (back) check(rules.get(1) < bass, "end repeat before change");
            if (forward) check(rules.get(rules.size() - 2) > meter, "start repeat after change");
        }
    }

    private static void sharedWarningSpace() throws Exception {
        var ink = new java.util.ArrayList<Scene.Ink>();
        var octaveClef = new Scene.Glyph(0xe053, 18, 13, .75);
        ink.add(octaveClef);
        var text = new Expressions();
        text.add(new Score.Direction(Score.Time.ZERO, Score.Mark.SYSTEM_TEXT, "rit.", false), 19.5);
        text.finish(ink, 0, 0, 30, 10, 4, 30);
        var rit = ink.stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .findFirst().orElseThrow();
        check(rit.y() < octaveClef.y() - octaveClef.reach(-1) - .5, "text clears the clef octave numeral");
        String first = "<measure><attributes><divisions>4</divisions><staves>2</staves>"
                + "<clef number='1'><sign>G</sign><line>2</line></clef>"
                + "<clef number='2'><sign>F</sign><line>4</line></clef></attributes>";
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>16th</type><staff>1</staff></note>";
        String bass = note.replace(">4</octave>", ">3</octave>").replace(">1</staff>", ">2</staff>");
        String next = "</measure><measure><print new-system='yes'/><attributes>"
                + "<time><beats>3</beats><beat-type>4</beat-type></time>"
                + "<clef number='1'><sign>F</sign><line>4</line></clef></attributes>"
                + "<note><rest/><duration>12</duration></note></measure>";
        String whole = note.replace(">1</duration>", ">16</duration>").replace("16th", "whole");
        String sung = whole.replace("</note>", "<lyric><text>oh</text></lyric></note>");
        String busy = note.repeat(16);
        String ending = note.repeat(15) + note.replace("</note>", "<lyric><text>rainmaker</text></lyric></note>");
        String change = "<attributes><clef number='1'><sign>F</sign><line>4</line></clef></attributes>";
        String longNote = note.replace(">1</duration>", ">8</duration>").replace("16th", "half");
        for (String lead : List.of(longNote, note.repeat(8))) {
            var hands = parse(first + lead + change + longNote
                    + "<backup><duration>16</duration></backup>" + bass.repeat(16) + "</measure>")
                    .withLastSystemFillLimit(0);
            Scene line = Layout.engrave(hands, 78);
            var lower = line.anchors().stream().filter(a -> a.staff() == 1).toList();
            double normal = lower.get(7).x() - lower.get(6).x();
            double across = lower.get(8).x() - lower.get(7).x();
            check(lead.equals(longNote) ? Math.abs(across - normal) < .01 : across > normal + 1,
                    "mid-measure clef uses only the changing staff's free space");
        }
        String interior = next.replace("<print new-system='yes'/>", "")
                .replace("<time><beats>3</beats><beat-type>4</beat-type></time>", "");
        for (String upper : List.of(whole, busy)) {
            var score = parse(first + upper + "<backup><duration>16</duration></backup>"
                    + bass.repeat(16) + interior).withLastSystemFillLimit(0);
            Scene scene = Layout.engrave(score, 72);
            double gap = smallBassClef(scene) - lastBass(scene);
            check(upper.equals(whole) ? gap < 0 : gap > 1, "share space before an interior barline");
        }
        for (int width : new int[]{48, 56}) {
            for (String upper : List.of(whole, sung, busy, ending)) {
                Scene scene = Layout.engrave(parse(first + upper + "<backup><duration>16</duration></backup>"
                        + bass.repeat(16) + next), width);
                double clef = smallBassClef(scene);
                double gap = clef - lastBass(scene);
                boolean room = upper.equals(whole) || upper.equals(sung);
                check(room ? gap < 0 : gap > 1,
                        "share warning space only when the changing staff has room");
                if (upper.equals(ending))
                    check(gap > 5, "last syllable clears warning clef");
                var meters = scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                        .filter(g -> g.code() == 0xe083 && g.x() > clef).toList();
                check(meters.size() == 2 && meters.get(0).x() == meters.get(1).x(), "aligned warning meter");
                double edge = scene.ink().stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                        .filter(l -> l.thickness() == .11).mapToDouble(Scene.Line::endX).max().orElseThrow();
                double tail = edge - meters.get(0).x();
                check(tail > 2 && tail < 2.7, "warning meter keeps its outer bearing");
            }
        }
    }

    private static double lastBass(Scene scene) {
        return scene.anchors().stream().filter(a -> a.bar() == 0 && a.staff() == 1)
                .mapToDouble(Scene.Anchor::headX).max().orElseThrow();
    }

    private static double smallBassClef(Scene scene) {
        return scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .filter(g -> g.code() == 0xe062 && g.scale() < 1).findFirst().orElseThrow().x();
    }

    private static void meterBreaks() throws Exception {
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String bar = "<Measure><voice><TimeSig><sigN>%d</sigN><sigD>4</sigD></TimeSig>%s</voice></Measure>";
        String common = bar.formatted(4, chord.repeat(4));
        String triple = bar.formatted(3, chord.repeat(3));
        String shortNote = chord.replace("quarter", "16th");
        String dense = bar.formatted(4, shortNote.repeat(16)).repeat(2);
        String middle = bar.formatted(3, shortNote.repeat(12)).repeat(2);
        String stable = common.repeat(3) + triple.repeat(2);
        String excursion = common.repeat(2) + triple + common.repeat(2);
        String forced = excursion.replaceFirst("</Measure>",
                "<LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>");
        record Case(String bars, int width, int firstBreak) {}
        for (var example : java.util.List.of(new Case(stable, 80, 3), new Case(excursion, 86, 2),
                new Case(forced, 86, 1), new Case(excursion, 150, 5))) {
            String xml = "<museScore><Score><Staff id='1'>" + example.bars + "</Staff></Score></museScore>";
            var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            var paper = new Paper(example.width, 160, 4, 4, 6, 6, 1.75);
            var lines = Layout.prepare(MuseScore.read(root, null), paper).boxes();
            check(lines.get(0).end() == example.firstBreak, "meter transition and line width " + example.width);
        }
        String input = "<museScore><Score><Staff id='1'>" + dense + middle + dense + "</Staff></Score></museScore>";
        var root = Xml.parse(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
        var score = MuseScore.read(root, null);
        var layout = Layout.prepare(score, new Paper(64, 160, 4, 4, 6, 6, 1.75));
        check(layout.boxes().stream().map(Pagination.SystemBox::end).toList().equals(List.of(1, 2, 4, 5, 6)),
                "keep short meter passage together without squeezing longer bars");
    }

    private static void meterForms() throws Exception {
        String time = "<measure><attributes><divisions>2</divisions><time symbol='%s'><beats>%s</beats>"
                + "<beat-type>%d</beat-type></time></attributes>%s</measure>";
        String note = "<note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>eighth</type></note>";
        Score score = parse(time.formatted("common", "4", 4, note.repeat(8))
                + time.formatted("cut", "2", 2, note.repeat(8))
                + time.formatted("normal", "3 + 2", 8, note.repeat(5))
                + time.formatted("normal", "2+3", 8, note.repeat(5)));
        var bars = score.staves().get(0);
        for (int i = 0; i < bars.size(); i++) {
            Meter meter = bars.get(i).opening().meter();
            check(meter.duration().equals(i < 2 ? new Time(4, 1) : new Time(5, 2)), "meter duration");
            var chords = Chord.plan(bars.get(i));
            int split = i < 2 ? 4 : i == 2 ? 3 : 2;
            for (int j = 1; j < chords.size(); j++)
                check((chords.get(j).group() != chords.get(j - 1).group()) == (j == split), "written beam groups");
        }
        var glyphs = Layout.engrave(score, 240).ink().stream().filter(Scene.Glyph.class::isInstance)
                .map(Scene.Glyph.class::cast).map(Scene.Glyph::code).filter(c -> c >= 0xe080 && c <= 0xe08f).toList();
        check(glyphs.equals(java.util.List.of(0xe08a, 0xe08b, 0xe083, 0xe08d, 0xe082, 0xe088,
                0xe082, 0xe08d, 0xe083, 0xe088)), "symbolic and additive meter glyphs");
        String nativeTime = "<TimeSig><subtype>%d</subtype><sigN>%d</sigN><sigD>%d</sigD>"
                + "<textN>%s</textN><textD>%s</textD></TimeSig>";
        String[] cases = {nativeTime.formatted(1, 4, 4, "", ""), nativeTime.formatted(2, 2, 2, "", ""),
                nativeTime.formatted(0, 5, 8, "3+2", "8"), nativeTime.formatted(0, 5, 8, "2+3", "8"),
                nativeTime.formatted(0, 5, 8, "2++2", "")};
        for (int i = 0; i < cases.length; i++) {
            var root = Xml.parse(new ByteArrayInputStream(cases[i].getBytes(StandardCharsets.UTF_8)));
            var actual = MeterReader.nativeScore(root, new Meter(4, 4));
            check(actual.equals(i < bars.size() ? bars.get(i).opening().meter() : new Meter(5, 8)),
                    "native meter form and custom label fallback");
        }
        MeterLabelTest.run();
        MeterDisplayTest.run();
        KeySignatureTest.run();
        ClefDisplayTest.run();
        NotePrintTest.run();
        StringTechniqueTest.run();
        OrnamentTest.run();
        ChordLineTest.run();
    }

    private static void compositeMeter() throws Exception {
        String note = "<note><pitch><step>A</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>eighth</type></note>";
        var score = parse("<measure><attributes><divisions>2</divisions><time>"
                + "<beats>2</beats><beat-type>4</beat-type><beats>3</beats><beat-type>8</beat-type>"
                + "</time></attributes>" + note.repeat(7) + "</measure>");
        Meter meter = score.staves().get(0).get(0).opening().meter();
        check(meter.duration().equals(new Time(7, 2)) && meter.groups().equals(java.util.List.of(2, 2, 3)),
                "composite meter preserves both durations");
        var scene = Layout.engrave(score, 110);
        var glyphs = scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .map(Scene.Glyph::code).filter(c -> c >= 0xe080 && c <= 0xe08f).toList();
        check(glyphs.equals(java.util.List.of(0xe082, 0xe084, 0xe08d, 0xe083, 0xe088)),
                "two stacked fractions separated by plus");
        var beams = scene.ink().stream().filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast).toList();
        double split = (scene.anchors().get(3).headX() + scene.anchors().get(4).headX()) / 2;
        check(beams.size() == 3 && beams.stream().noneMatch(b -> b.x() < split && b.endX() > split),
                "composite beat group boundary");
    }

    private static void meterPresentation() throws Exception {
        String source = "<measure><attributes><time %s><beats>%s</beats><beat-type>%d</beat-type>"
                + "</time></attributes><note><rest measure='yes'/><duration>%d</duration><type>whole</type>"
                + "</note></measure>";
        var score = parse(source.formatted("symbol='single-number'", "3", 4, 3)
                + source.formatted("symbol='note'", "3", 4, 3)
                + source.formatted("symbol='dotted-note'", "6", 8, 3)
                + source.formatted("separator='diagonal'", "3", 4, 3));
        var bars = score.staves().get(0);
        check(bars.stream().allMatch(bar -> bar.opening().meter().duration().equals(new Time(3, 1))),
                "meter presentation does not change rhythm");
        var glyphs = Layout.engrave(score, 240).ink().stream().filter(Scene.Glyph.class::isInstance)
                .map(Scene.Glyph.class::cast).map(Scene.Glyph::code)
                .filter(c -> c >= 0xe080 && c <= 0xe08f || c >= 0xeca0 && c <= 0xecb7).toList();
        check(glyphs.equals(java.util.List.of(0xe083, 0xe083, 0xeca6, 0xe082, 0xeca6, 0xecb7, 0xe083, 0xe084)),
                "single number, downstem note, dotted note and diagonal fraction");
        var nativeTime = Xml.parse(new ByteArrayInputStream(
                "<TimeSig><sigN>3</sigN><sigD>4</sigD><textN>3</textN></TimeSig>".getBytes(StandardCharsets.UTF_8)));
        check(MeterReader.nativeScore(nativeTime, new Meter(4, 4)).equals(bars.get(0).opening().meter()),
                "MuseScore single-number signature");
    }

    private static void signatures() throws Exception {
        String note = "<note><pitch><step>F</step><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type></note>";
        String clef = "<clef><sign>F</sign><line>4</line></clef>";
        String change = "<attributes>" + clef + "<key><fifths>1</fifths></key></attributes>";
        String reset = "<attributes><time><beats>3</beats><beat-type>4</beat-type></time>"
                + "<key><fifths>0</fifths></key></attributes>";
        Score score = parse("<measure>" + note + change + note + note + "</measure>"
                + "<measure>" + reset + note + "</measure>");
        var bars = score.staves().get(0);
        var events = bars.get(0).events();
        check(events.get(0).accidental().isEmpty() && events.get(1).accidental().equals("natural")
                && events.get(2).accidental().isEmpty(), "key defaults at exact change time");
        check(bars.get(1).opening().meter().beats() == 3 && bars.get(1).events().get(0).accidental().isEmpty(),
                "carry clef and reset key");
        var scene = Layout.engrave(score, 90);
        var notes = scene.anchors();
        check(notes.get(0).y() - notes.get(1).y() == 6 && notes.get(1).y() == notes.get(3).y(),
                "clef only affects following notes");
        var symbols = scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast).toList();
        check(symbols.stream().anyMatch(g -> g.code() == 0xe062 && g.x() > notes.get(0).x()
                && g.x() < notes.get(1).x()), "inline bass clef");
        check(symbols.stream().filter(g -> g.code() == 0xe261).count() == 2, "natural and key cancellation");
        check(symbols.stream().anyMatch(g -> g.code() == 0xe083 && g.x() > notes.get(2).x()
                && g.x() < notes.get(3).x()), "changed meter before note");
        var closing = parse("<measure>" + note + change + "</measure><measure>" + note + "</measure>");
        check(closing.staves().get(0).get(0).closing().clef().bottomStep() == 30
                && closing.staves().get(0).get(1).opening().clef().bottomStep() == 18, "closing clef");
    }

    private static void rehearsalLabels() throws Exception {
        String direction = "<direction placement='%s'><direction-type>%s</direction-type></direction>";
        String rehearsal = direction.formatted("above", "<rehearsal>B</rehearsal>");
        String words = direction.formatted("above", "<words font-weight='bold'>B</words>");
        String rest = "<note><rest/><duration>1</duration><type>quarter</type></note>";
        for (String pair : new String[]{words + rehearsal, rehearsal + words}) {
            Score score = parse("<measure>" + pair + words.replace("above", "below")
                    + words.replace(">B<", ">B7<") + rest + words + rest + "</measure>");
            check(score.staves().get(0).get(0).directions().size() == 5, "retain original directions");
            var labels = Layout.engrave(score, 110).ink().stream().filter(Scene.Label.class::isInstance)
                    .map(Scene.Label.class::cast).toList();
            check(labels.size() == 4 && labels.stream().filter(l -> l.mark() == Mark.REHEARSAL).count() == 1
                    && labels.stream().filter(l -> l.mark() == Mark.WORDS && l.value().equals("B")).count() == 2
                    && labels.stream().anyMatch(l -> l.value().equals("B7")), "merge only coincident rehearsal text");
        }
    }

    private static void expressions() throws Exception {
        String pitch = "<pitch><step>%s</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type>";
        String tenuto = "<notations><articulations><tenuto/></articulations></notations>";
        String chord = "<measure><note>" + pitch.formatted("C") + tenuto + "</note><note><chord/>"
                + pitch.formatted("E") + tenuto + "</note></measure>";
        for (String input : new String[]{chord, chord.replaceFirst(tenuto, "")}) {
            var marked = Layout.engrave(parse(input), 80);
            check(marked.ink().stream().filter(op -> op instanceof Scene.Glyph g
                    && (g.code() == 0xe4a4 || g.code() == 0xe4a5)).count() == 1,
                    "one tenuto for a chord regardless of which head carries it");
        }
        Score score = parse("""
                <measure><attributes><divisions>4</divisions></attributes>
                  <direction placement="above"><direction-type><words>A &amp; B &lt; C</words></direction-type></direction>
                  <direction><direction-type><dynamics><mf/></dynamics></direction-type></direction>
                  <direction print-object="no"><direction-type><words>hidden</words></direction-type></direction>
                  <direction><direction-type><wedge number="2" type="crescendo"/></direction-type>
                    <offset>2</offset></direction>
                  <note><rest/><duration>4</duration><type>quarter</type></note>
                  <note><rest/><duration>4</duration><type>quarter</type></note>
                </measure>
                <measure><print new-system="yes"/>
                  <note><rest/><duration>4</duration><type>quarter</type></note>
                  <direction><direction-type><wedge number="2" type="stop"/></direction-type></direction>
                </measure>
                """);
        Scene scene = Layout.engrave(score, 80);
        var wedges = scene.ink().stream().filter(Scene.Hairpin.class::isInstance)
                .map(Scene.Hairpin.class::cast).toList();
        check(wedges.size() == 2, "hairpin split");
        var a = scene.anchors();
        check(Math.abs(wedges.get(0).x() - (a.get(0).x() + a.get(1).x()) / 2) < 1e-6, "direction offset");
        check(wedges.get(0).leftGap() == 0 && wedges.get(0).rightGap() == wedges.get(1).rightGap()
                && wedges.get(1).leftGap() > 0 && wedges.get(1).rightGap() > wedges.get(1).leftGap(),
                "hairpin opening");
        String crescendo = """
                <measure>
                  <direction><direction-type><dynamics><mp/></dynamics><wedge type="crescendo"/></direction-type></direction>
                  <note><rest/><duration>1</duration><type>quarter</type></note>
                  %s
                  <direction><direction-type><wedge type="stop"/><dynamics><sfz/></dynamics></direction-type></direction>
                  <direction placement="above"><direction-type><dynamics><fp/></dynamics></direction-type></direction>
                  <note><rest/><duration>1</duration><type>quarter</type></note>
                </measure>
                """;
        var shortWedge = Layout.engrave(parse(crescendo.formatted("")), 100);
        var shortPin = shortWedge.ink().stream().filter(Scene.Hairpin.class::isInstance)
                .map(Scene.Hairpin.class::cast).findFirst().orElseThrow();
        check(shortWedge.ink().stream().noneMatch(op -> op instanceof Scene.Label l
                && l.mark() == Mark.DYNAMIC && shortPin.y() - l.y() < 1.6), "short wedge on separate row");
        var linked = Layout.engrave(parse(crescendo.formatted(
                "<note><rest/><duration>1</duration><type>quarter</type></note>")), 100);
        var wedge = linked.ink().stream().filter(Scene.Hairpin.class::isInstance)
                .map(Scene.Hairpin.class::cast).findFirst().orElseThrow();
        var signs = linked.ink().stream().filter(Scene.Label.class::isInstance)
                .map(Scene.Label.class::cast).filter(l -> l.mark() == Mark.DYNAMIC).toList();
        check(signs.size() == 3 && signs.get(1).value().equals("sfz"), "simultaneous dynamics on both sides");
        check(wedge.x() - signs.get(0).x() - DynamicGlyph.MP.right > .89
                && signs.get(1).x() + DynamicGlyph.SFZ.left - wedge.endX() > .89, "hairpin clears both signs");
        check(Math.abs(wedge.y() - signs.get(1).y() + .55) < 1e-6, "hairpin meets dynamic axis");
        String linkedSvg = Svg.render(linked, new byte[0]);
        check(linkedSvg.contains("&#" + 0xe539 + ";") && linkedSvg.contains("&#" + 0xe534 + ";"), "engraved sfz and fp");
        String stacked = "<direction placement='above'><direction-type><words>espr.</words>"
                + "</direction-type></direction>";
        String nativeText = "<museScore version='4.0'><Score><Staff id='1'><Measure><voice>"
                + "<StaffText><text><i>First<br/>Second</i></text></StaffText>"
                + "<Rest><durationType>quarter</durationType></Rest></voice></Measure></Staff></Score></museScore>";
        var nativeRoot = Xml.parse(new ByteArrayInputStream(nativeText.getBytes(StandardCharsets.UTF_8)));
        var words = parse("<measure>" + stacked.replace("espr.", "First\nSecond").replace("above", "below")
                + "<note><rest/><duration>1</duration><type>quarter</type></note></measure>");
        for (var example : new Score[]{words, MuseScore.read(nativeRoot, null)}) {
            var block = Layout.engrave(example, 80);
            var lines = block.ink().stream().filter(Scene.Label.class::isInstance)
                    .map(Scene.Label.class::cast).toList();
            check(lines.stream().map(Scene.Label::value).toList().equals(java.util.List.of("First", "Second"))
                    && lines.get(0).x() == lines.get(1).x() && lines.get(1).y() - lines.get(0).y() > 2,
                    "stack printed instructions in source order");
        }
        var dense = parse("<measure>" + stacked.repeat(6)
                + "<note><rest/><duration>1</duration><type>quarter</type></note></measure>");
        verify(dense);
        Scene expanded = Layout.engrave(dense, 80);
        check(expanded.anchors().get(0).top() > 10, "expand margin for stacked instructions");
        String svg = Svg.render(scene, new byte[0]);
        check(svg.contains("A &amp; B &lt; C") && !svg.contains("hidden"), "visible escaped words");
        check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Label l
                && l.mark() == Mark.DYNAMIC && l.y() > a.get(0).top() + 4), "dynamic below");
    }

    private static void textDecorations() throws Exception {
        var xml = parse("""
                <measure><direction><direction-type>
                  <words underline="2" overline="1" line-through="1">steady</words>
                </direction-type></direction><direction><direction-type>
                  <rehearsal underline="1">A</rehearsal>
                </direction-type></direction>
                <note><rest/><duration>4</duration><type>whole</type></note></measure>
                """);
        var page = Layout.pages(xml, Paper.A4).get(0).scene();
        var label = page.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.value().equals("steady")).findFirst().orElseThrow();
        var rules = new TextDecoration(2, 1, 1);
        check(label.style().decoration().equals(rules), "text decoration counts retained");
        check(label.content().scaled(2).runs().get(0).style().decoration().equals(rules), "scaled text decoration");
        String svg = Svg.render(page, new byte[0]);
        check(svg.contains("text-decoration-line:underline;text-decoration-style:double")
                && svg.contains("text-decoration-line:overline") && svg.contains("text-decoration-line:line-through"),
                "SVG text decoration lines");
        String nativeXml = """
                <museScore version="4.0"><Score><Staff id="1"><Measure><voice>
                  <StaffText><text><u>steady <s>now</s></u> plain</text></StaffText>
                  <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var nativeScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8))), null);
        var text = Layout.pages(nativeScore, Paper.A4).get(0).scene().ink().stream()
                .filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).findFirst().orElseThrow();
        var runs = text.content().runs();
        check(runs.size() == 3 && runs.get(0).style().decoration().underline() == 1
                && runs.get(1).style().decoration().equals(new TextDecoration(1, 0, 1))
                && runs.get(2).style().decoration().equals(TextDecoration.NONE), "nested native decorations");
        var creditsRoot = Xml.parse(new ByteArrayInputStream("""
                <score-partwise><credit><credit-type>title</credit-type>
                  <credit-words font-family="serif" underline="1">Decorated title</credit-words>
                </credit></score-partwise>
                """.getBytes(StandardCharsets.UTF_8)));
        var credit = Credits.musicXml(creditsRoot).get(0).content().runs().get(0).style();
        check(credit.decoration().underline() == 1 && credit.families().equals(java.util.List.of("serif")),
                "uniform credit retains explicit appearance");
    }

    private static void textFamilies() throws Exception {
        var xml = parse("""
                <measure><direction><direction-type>
                  <words font-family="Courier New, monospace">steady</words>
                </direction-type></direction><direction><direction-type>
                  <rehearsal font-family="sans-serif">A</rehearsal>
                </direction-type></direction>
                <note><rest/><duration>4</duration><type>whole</type></note></measure>
                """);
        String nativeXml = """
                <museScore version="4.0"><Score><Staff id="1"><Measure><voice>
                  <StaffText><text><font face="Courier New, monospace"/>steady</text></StaffText>
                  <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var nativeScore = MuseScore.read(Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8))), null);
        for (var score : new Score[]{xml, nativeScore}) {
            var page = Layout.pages(score, Paper.A4).get(0).scene();
            var text = page.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                    .filter(label -> label.value().equals("steady")).findFirst().orElseThrow();
            var families = java.util.List.of("Courier New", "monospace");
            check(text.content().runs().get(0).style().families().equals(families), "font family fallback order");
            check(text.content().scaled(2).runs().get(0).style().families().equals(families),
                    "font family preserved through scaling");
            String svg = Svg.render(page, new byte[0]);
            check(svg.contains("font-family:&quot;Courier New&quot;,monospace,serif"), "SVG font fallback");
            if (score == xml) check(svg.contains("font-family:sans-serif,serif"), "framed text font retained");
        }
        check(TextFonts.parse("serif, malicious;fill:red, Sans-Serif").equals(java.util.List.of("serif", "sans-serif")),
                "unsafe font names rejected");
        var mono = new TextStyle(false, false, 2).withFamilies(java.util.List.of("monospace"));
        check(new StyledText.Run("WWW", mono).width() == new StyledText.Run("iii", mono).width(),
                "monospaced text reserves equal advances");
    }

    private static void styledDirections() throws Exception {
        String nativeXml = """
                <museScore version="4.0"><Score><Staff id="1"><Measure><voice>
                  <SystemText><text><b>Play </b><i><font size="15"/>softly<br/>  with</i> care</text></SystemText>
                  <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        var root = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        var nativeScore = MuseScore.read(root, null);
        var xml = parse("""
                <measure><direction placement="below"><direction-type>
                  <words font-weight="bold">Play </words>
                  <words font-style="italic" font-size="15">softly&#10;  with</words><words> care</words>
                  <words default-x="120" font-weight="bold">Separate</words>
                </direction-type></direction>
                <note><rest/><duration>4</duration><type>whole</type></note></measure>
                """);
        for (var score : new Score[]{nativeScore, xml}) {
            var page = Layout.pages(score, Paper.A4).get(0).scene();
            var labels = page.ink().stream().filter(Scene.Label.class::isInstance)
                    .map(Scene.Label.class::cast).toList();
            check(labels.size() == (score == xml ? 3 : 2), "distinct positioned staff text");
            var first = labels.get(0);
            var second = labels.get(1);
            check(first.mark() == (score == xml ? Mark.WORDS : Mark.SYSTEM_TEXT)
                    && first.value().equals("Play softly") && second.value().equals("  with care"),
                    "mixed staff text keeps spacing across breaks");
            check(first.x() == second.x() && second.y() - first.y() >= 3.75
                    && (score == xml ? first.y() > page.anchors().get(0).top() + 4
                                     : second.y() < page.anchors().get(0).top()), "staff text block clearance");
            var runs = first.content().runs();
            check(runs.size() == 2 && runs.get(0).style().bold() && runs.get(1).style().italic()
                    && runs.get(1).style().size() == 3 && !second.content().runs().get(1).style().italic(),
                    "mixed sizes and nested emphasis survive pagination");
            String svg = Svg.render(page, new byte[0]);
            check(svg.contains("font:bold 1.8px serif'>Play </tspan>")
                    && svg.contains("font:italic 3.0px serif'>  with</tspan>"), "style continues across lines");
        }
    }

    private static void styledLyrics() throws Exception {
        var xml = parse("""
                <measure><note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration>
                  <type>whole</type>
                  <lyric><text font-weight="bold">  Day</text><elision/><text font-style="italic"
                    font-size="15">break &amp; dawn  </text></lyric>
                  <lyric number="2"><text font-size="8">Sky</text></lyric>
                </note></measure>
                """);
        String nativeXml = """
                <museScore><Score><Staff id="1"><Measure><voice><Chord><durationType>whole</durationType>
                  <Note><pitch>60</pitch><tpc>14</tpc></Note>
                  <Lyrics><text><b>Day</b>‿<i><font size="15"/>break &amp; dawn</i></text></Lyrics>
                  <Lyrics><no>1</no><text><font size="8"/>Sky</text></Lyrics>
                </Chord></voice></Measure></Staff></Score></museScore>
                """;
        var root = Xml.parse(new ByteArrayInputStream(nativeXml.getBytes(StandardCharsets.UTF_8)));
        var nativeScore = MuseScore.read(root, null);
        var words = xml.staves().get(0).get(0).events().get(0).style().lyrics();
        check(words.equals(nativeScore.staves().get(0).get(0).events().get(0).style().lyrics()),
                "matching styled verses across formats");
        for (Score score : new Score[]{xml, nativeScore}) {
            var page = Layout.pages(score, Paper.A4).get(0).scene();
            var captions = page.ink().stream().filter(Scene.Caption.class::isInstance)
                    .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.LYRIC).toList();
            var first = captions.get(0);
            check(first.text().equals("Day‿break & dawn") && first.size() == 3
                    && first.content().runs().size() == 3 && first.x() == page.anchors().get(0).x(),
                    "single centered caption retains styled runs after pagination");
            check(captions.get(1).size() == 1.6 && captions.get(1).y() - first.y() > 2.5,
                    "verse clearance accounts for enlarged syllables");
            String svg = Svg.render(page, new byte[0]);
            check(svg.contains("font:bold 2.0px serif'>Day</tspan>")
                    && svg.contains("font:italic 3.0px serif'>break &amp; dawn</tspan>"), "styled SVG runs");
        }
    }

    private static void lyricPlacement() throws Exception {
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type>";
        String plain = "<measure>" + (note + "</note>").repeat(4) + "</measure>";
        String sung = plain.replaceFirst("</note>", "<lyric><text>Bright</text></lyric></note>");
        String verse = """
                <lyric number="1"><text>first</text></lyric>
                <lyric number="2" print-object="yes"><text>second</text></lyric>
                <lyric number="3" print-object="no"><text>third</text></lyric>
                """;
        for (String flags : List.of("print-lyric='no'", "print-object='no'",
                "print-object='no' print-lyric='yes'", "print-lyric='yes'")) {
            String example = plain.replaceFirst("<note>", "<note " + flags + ">")
                    .replaceFirst("</note>", verse + "</note>");
            var scene = Layout.engrave(parse(example), 104);
            var printed = scene.ink().stream().filter(Scene.Caption.class::isInstance)
                    .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.LYRIC)
                    .map(Scene.Caption::text).toList();
            check(printed.equals(flags.contains("print-lyric='yes'") ? List.of("first", "second")
                    : List.of("second")), "lyric visibility overrides " + flags + printed);
            check(scene.anchors().size() == 4, "hidden note keeps the lyric anchor");
        }
        var instrumental = Layout.engrave(parse(plain.repeat(2)), 104).anchors();
        var vocal = Layout.engrave(parse(sung.repeat(2)), 104).anchors();
        for (int i = 0; i < vocal.size(); i++)
            check(Math.abs(vocal.get(i).x() - instrumental.get(i).x()) < 1e-6,
                    "words may use empty space beneath the header and across a barline");

        // Narrow lowercase letters fit beneath the unmodified pulse. Wide syllables
        // must instead add room for their ink and a visible word separator.
        String pair = "<measure>" + (note + "<lyric><text>%s</text></lyric></note>").repeat(2)
                + (note + "</note>").repeat(2) + "</measure>";
        var narrow = Layout.engrave(parse(pair.formatted("trill", "still")), 34);
        var wide = Layout.engrave(parse(pair.formatted("warmth", "moon")), 34);
        double tight = narrow.anchors().get(1).x() - narrow.anchors().get(0).x();
        double loose = wide.anchors().get(1).x() - wide.anchors().get(0).x();
        check(tight < loose, "syllable advances follow the printed letters");
        for (var passage : List.of(narrow, wide)) {
            var captions = passage.ink().stream().filter(Scene.Caption.class::isInstance)
                    .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.LYRIC).toList();
            var a = captions.get(0);
            var b = captions.get(1);
            check(b.x() - a.x() >= a.halfWidth() + b.halfWidth() + .84, "word separator");
        }

        String first = note + "<lyric number='1'><syllabic>begin</syllabic><text>Sil</text></lyric>"
                + "<lyric number='2'><text>Sky</text><extend type='start'/></lyric>"
                + "<lyric placement='above'><text>A &amp; B</text></lyric></note>";
        String last = note + "<lyric number='1'><syllabic>end</syllabic><text>ver</text></lyric>"
                + "<lyric number='2'><extend type='stop'/></lyric></note>";
        var score = parse("<measure>" + first + "</measure><measure><print new-page='yes'/>" + last + "</measure>");
        var pages = Layout.pages(score, Paper.A4);
        check(pages.size() == 2, "lyric page turn");
        for (var page : pages) {
            var scene = page.scene();
            var text = scene.ink().stream().filter(Scene.Caption.class::isInstance)
                    .map(Scene.Caption.class::cast).filter(c -> c.role() == Credits.Role.LYRIC).toList();
            check(text.size() == (page.first() == 0 ? 3 : 1), "verse count");
            var firstNote = scene.anchors().get(0);
            for (var c : text) {
                check(c.x() == firstNote.x(), "syllable alignment");
                check(c.text().equals("A & B") ? c.y() < firstNote.top() : c.y() > firstNote.top() + 4,
                        "verse placement");
            }
            check(text.stream().map(Scene.Caption::y).distinct().count() == text.size(), "distinct verse rows");
            check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Line l && l.thickness() == .1
                    && l.endX() > l.x()), "melisma continuation");
            check(scene.ink().stream().anyMatch(op -> op instanceof Scene.Line l && l.thickness() == .12
                    && l.endX() > l.x()), "word continuation");
        }
        String pickup = "<measure>" + first + "</measure><measure><print new-page='yes'/>";
        var continued = Layout.pages(parse(pickup + last.replace("ver", "very") + "</measure>"), Paper.A4)
                .get(1).scene();
        var plainStart = Layout.pages(parse(pickup + note + "</note></measure>"), Paper.A4).get(1).scene();
        check(Math.abs(continued.anchors().get(0).x() - plainStart.anchors().get(0).x()) < 1e-6,
                "carried hyphen shares the header without moving the beat");
        var syllable = continued.ink().stream().filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.text().equals("very")).findFirst().orElseThrow();
        check(continued.ink().stream().anyMatch(op -> op instanceof Scene.Line l && l.thickness() == .12
                        && l.endX() - l.x() >= .59 && l.endX() <= syllable.x() - syllable.halfWidth() - .24),
                "carried hyphen remains visible to the left of the first syllable");
        String eighth = note.replace("quarter", "eighth").replace(">1<", ">2<") + "</note>";
        String dotted = eighth.replace(">2<", ">3<").replace("</note>", "<dot/></note>");
        var syncopation = parse("<measure><attributes><divisions>4</divisions></attributes>" + dotted
                + eighth + eighth.replace("eighth", "16th").replace(">2<", ">1<") + eighth + "</measure>");
        var chords = Chord.plan(syncopation.staves().get(0).get(0));
        check(chords.stream().map(Chord::group).distinct().count() == 1, "syncopated primary beam");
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
        check(scene.ink().stream().filter(op -> op instanceof Scene.Line l && l.thickness() == .5).count() == 2,
                "shared heavy rule and final");
        var split = parse("<measure><barline location='left'><ending type='start' number='1,2'>"
                + "1 &amp; 2</ending></barline>" + rest + "</measure><measure><print new-page='yes'/>"
                + rest + "<barline><ending type='stop' number='1,2'/></barline></measure>");
        var pages = Layout.pages(split, Paper.A4);
        check(pages.size() == 2 && split.form().endings().get(0).end() == 2, "ending over page turn");
        for (var page : pages) {
            var ink = page.scene().ink();
            check(ink.stream().filter(op -> op instanceof Scene.Line l && l.thickness() == .13).count() == 2,
                    "one hook on each fragment");
            check(ink.stream().filter(op -> op instanceof Scene.Label l && l.mark() == Mark.ENDING).count()
                    == (page.first() == 0 ? 1 : 0), "single ending label");
        }
        check(Svg.render(pages.get(0).scene(), new byte[0]).contains("1 &amp; 2"), "escaped ending");
    }

    // Expand the notehead ellipse by the Bravura dot radius. Both glyph
    // origins are on their left edge, so compare centres in staff spaces.
    private static void verifyDot(Scene.Glyph dot, java.util.List<Scene.Ink> system) {
        double r = .2 * dot.scale();
        for (var op : system) {
            if (!(op instanceof Scene.Glyph head)) continue;
            double radius = Notehead.radius(head.code()) * head.scale();
            if (radius == 0) continue;
            double dx = (head.x() + radius - dot.x() - r) / (radius + r);
            double dy = (head.y() - dot.y()) / (.5 * head.scale() + r);
            check(dx * dx + dy * dy >= 1, "augmentation dot overlaps notehead");
        }
    }

    static int verifyPages(Score score) {
        var prepared = Layout.prepare(score, score.paper());
        for (var box : prepared.boxes()) {
            check(Double.isFinite(box.minimumGap()) && box.minimumGap() <= 3.00001, "invalid system clearance");
            double top = prepared.scene().anchors().subList(box.firstAnchor(), box.endAnchor()).stream()
                    .mapToDouble(Scene.Anchor::top).min().orElse(box.bottom());
            var system = prepared.scene().ink().subList(box.firstInk(), box.endInk());
            for (var op : system) {
                if (op instanceof Scene.Glyph g && g.code() == 0xe1e7) verifyDot(g, system);
                if (op instanceof Scene.Caption c && switch (c.role()) {
                    case TITLE, SUBTITLE, COMPOSER, LYRICIST, ARRANGER -> true;
                    default -> false;
                }) check(c.y() + c.size() * .25 < top, "heading touches music");
            }
        }
        var continuous = prepared.scene();
        var pages = prepared.pages();
        int expected = score.staves().stream().flatMap(java.util.List::stream)
                .mapToInt(b -> b.events().size()).sum();
        check(expected == continuous.anchors().size(), "missing events before pagination");
        int bar = 0, anchor = 0, ink = 0;
        int parity = 0;
        for (var page : pages) {
            Paper sheet = score.paper().side(parity);
            parity ^= 1;
            check(page.first() == bar && page.end() > bar, "non-contiguous pages");
            for (var staff : score.staves())
                for (int i = bar + 1; i < page.end(); i++)
                    check(staff.get(i).before() != Break.PAGE, "missed page break");
            var scene = page.scene();
            for (var a : scene.anchors()) {
                var source = continuous.anchors().get(anchor++);
                check(a.bar() >= bar && a.bar() < page.end() && a.bar() == source.bar()
                        && a.staff() == source.staff() && a.index() == source.index(), "wrong page anchor");
                check(a.y() > 0 && a.y() < scene.height() && Math.abs(a.x() - source.x() - sheet.left() + score.paper().left()) < 1e-7
                        && a.x() > 0 && a.x() < scene.width()
                        && Math.abs((a.y() - a.top()) - (source.y() - source.top())) < 1e-7,
                        "page anchor position");
            }
            var lyricEnds = new java.util.HashMap<Double, Double>();
            for (var op : scene.ink()) {
                if (op instanceof Scene.Caption c) {
                    if (c.role() == Credits.Role.LYRIC) {
                        double half = c.halfWidth();
                        check(c.x() - half >= lyricEnds.getOrDefault(c.y(), 0.0)
                                && c.x() + half <= scene.width(), "overlapping lyric");
                        lyricEnds.put(c.y(), c.x() + half);
                    }
                    check(c.y() > 0 && c.y() < scene.height(), "caption outside page");
                    if (c.role() == Credits.Role.PAGE) {
                        check(c.y() + c.size() * .3 < sheet.top(), "header outside margin");
                        continue;
                    }
                    if (c.role() == Credits.Role.FOOTER) {
                        check(c.y() - c.size() > sheet.height() - sheet.bottom(), "footer outside margin");
                        continue;
                    }
                    if (c.role() == Credits.Role.TITLE) check(bar == 0, "title outside first page");
                }
                if (op instanceof Scene.Diagram d) {
                    double half = d.frame().halfWidth(d.name());
                    check(d.x() >= half && d.x() + half <= scene.width() && d.top() >= 0
                            && d.top() + d.frame().height(d.name()) <= scene.height(), "diagram outside page");
                }
                if (op instanceof Scene.Arpeggio a)
                    check(a.x() > 0 && a.x() < scene.width() && a.top() >= 0 && a.bottom() <= scene.height()
                            && a.top() < a.bottom(), "arpeggio bounds");
                if (op instanceof Scene.Slide s)
                    check(s.x() > 0 && s.endX() <= scene.width() && s.x() < s.endX()
                            && Math.min(s.y(), s.endY()) >= 0 && Math.max(s.y(), s.endY()) <= scene.height(),
                            "slide bounds");
                check(op.getClass() == continuous.ink().get(ink++).getClass(), "page primitive");
            }
            bar = page.end();
        }
        check(bar == score.staves().get(0).size() && anchor == continuous.anchors().size()
                && ink == continuous.ink().size(), "lost page content");
        return pages.size();
    }

    static int verify(Score score) {
        var scene = Layout.engrave(score, Layout.DEFAULT_WIDTH);
        for (var op : scene.ink()) {
            if (op instanceof Scene.Label l)
                check(l.x() >= 0 && l.x() < scene.width() && l.y() >= 2 && l.y() + .6 <= scene.height(),
                        "label outside");
            if (op instanceof Scene.Hairpin h)
                check(h.x() < h.endX() && h.y() > .6 && h.y() + .6 < scene.height(), "hairpin outside");
        }
        var ids = new HashSet<String>();
        var columns = new java.util.HashMap<String, Double>();
        int count = 0;
        for (var staff : score.staves()) for (var bar : staff) count += bar.events().size();
        for (var a : scene.anchors()) {
            check(ids.add(a.staff() + "/" + a.bar() + "/" + a.index()), "duplicate anchor");
            check(a.x() > 0 && a.x() < scene.width() && a.y() > 0 && a.y() < scene.height(), "outside");
            var e = score.staves().get(a.staff()).get(a.bar()).events().get(a.index());
            String key = a.bar() + "/" + e.onset() + "/" + e.graceIndex();
            Double previous = columns.put(key, a.x());
            check(previous == null || previous == a.x(), "misaligned onset");
        }
        check(ids.size() == count, "missing anchor");
        return count;
    }
}
