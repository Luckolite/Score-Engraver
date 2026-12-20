package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

final class SignatureLayoutTest {
    private static void inlineBarlines() throws Exception {
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>";
        String bar = "<measure>" + note.repeat(2) + "%s" + note.repeat(2) + "</measure>";
        String[] styles = {"regular", "dashed", "dotted", "light-light", "light-heavy", "heavy-light",
                "heavy-heavy", "heavy", "short", "tick", "none"};
        for (String style : styles) {
            var score = parse(bar.formatted("<barline location='middle'><bar-style>" + style + "</bar-style></barline>"));
            var scene = Layout.engrave(score.withLastSystemFillLimit(1), 110);
            var lines = inlineRuleLines(scene);
            int count = switch (style) {
                case "none" -> 0;
                case "light-light", "light-heavy", "heavy-light", "heavy-heavy" -> 2;
                default -> 1;
            };
            check(lines.size() == count && score.form().at(1) == Form.Rule.FINAL,
                    "middle barline retains end rule: " + style);
            if (style.equals("dashed") || style.equals("dotted")) check(!lines.get(0).stroke().equals(StrokePattern.SOLID), "inline patterned rule");
            if (style.equals("short") || style.equals("tick"))
                check(lines.get(0).endY() - lines.get(0).y() < 4, "inline short or tick geometry");
            check(scene.anchors().size() == 4 && score.staves().get(0).get(0).events().get(2).onset().equals(new Time(2, 1)),
                    "inline rule preserves source timing");
        }
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String nativeBar = "<museScore version='4.70'><Score><Staff id='1'><Measure><voice>"
                + chord.repeat(2) + "<BarLine><subtype>%s</subtype></BarLine>" + chord.repeat(2)
                + "<BarLine><subtype>double</subtype></BarLine></voice></Measure></Staff></Score></museScore>";
        for (String type : new String[]{"normal", "broken", "double", "start-repeat", "end-repeat", "end-start-repeat"}) {
            var score = nativeScore(nativeBar.formatted(type));
            var scene = Layout.engrave(score.withLastSystemFillLimit(1), 110);
            var lines = inlineRuleLines(scene);
            int count = switch (type) {
                case "end-start-repeat" -> 3;
                case "double", "start-repeat", "end-repeat" -> 2;
                default -> 1;
            };
            check(lines.size() == count && score.form().at(1) == Form.Rule.DOUBLE,
                    "native middle rule distinguished from ending: " + type);
            long dots = Scene.leaves(scene.ink()).filter(item -> item instanceof Scene.Glyph g && g.code() == 0xe044).count();
            check(dots == (type.equals("end-start-repeat") ? 4 : type.contains("repeat") ? 2 : 0), "inline repeat dots");
        }
        for (String placement : new String[]{"upright", "inverted"}) {
            String mark = "<barline location='middle'><bar-style>regular</bar-style><fermata type='" + placement
                    + "'>normal</fermata></barline>";
            var holdScene = Layout.engrave(parse(bar.formatted(mark)).withLastSystemFillLimit(1), 110);
            var middle = inlineRuleLines(holdScene).get(0);
            int code = placement.equals("upright") ? 0xe4c0 : 0xe4c1;
            var hold = Scene.leaves(holdScene.ink()).filter(item -> item instanceof Scene.Glyph g && g.code() == code)
                    .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
            check(Math.abs(hold.x() + Fermata.NORMAL.width / 2 - middle.x()) < 1e-6,
                    "middle-barline fermata shares the timed rule anchor");
        }
        var nativeHold = Layout.engrave(nativeScore(nativeBar.formatted("normal")
                .replaceFirst("<BarLine>", "<Fermata><subtype>fermataAbove</subtype></Fermata><BarLine>"))
                .withLastSystemFillLimit(1), 110);
        var nativeRule = inlineRuleLines(nativeHold).get(0);
        var nativeFermata = Scene.leaves(nativeHold.ink()).filter(item -> item instanceof Scene.Glyph g && g.code() == 0xe4c0)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(Math.abs(nativeFermata.x() + Fermata.NORMAL.width / 2 - nativeRule.x()) < 1e-6,
                "native middle fermata shares timed rule anchor");
        String key = "<attributes><key><fifths>2</fifths></key></attributes>";
        var change = Layout.engrave(parse(bar.formatted("<barline location='middle'><bar-style>regular</bar-style></barline>" + key))
                .withLastSystemFillLimit(1), 110);
        var rule = inlineRuleLines(change).get(0);
        var keys = Scene.leaves(change.ink()).filter(item -> item instanceof Scene.Glyph g && g.code() == 0xe262)
                .map(Scene.Glyph.class::cast).toList();
        check(keys.size() == 2 && keys.stream().allMatch(g -> g.x() > rule.x() && g.x() < change.anchors().get(2).x()),
                "inline signature follows the middle barline");
        String twoStaves = "<measure><attributes><staves>2</staves></attributes>"
                + note.repeat(2) + "<barline location='middle'><bar-style>regular</bar-style></barline>" + note.repeat(2)
                + "<backup><duration>4</duration></backup>" + note.replace("</note>", "<staff>2</staff></note>").repeat(4) + "</measure>";
        var joined = parse(twoStaves);
        check(joined.form().inlineRules().get(0).size() == 2, "middle rule applies to every staff of the MusicXML part");
        var joinedScene = Layout.engrave(joined.withLastSystemFillLimit(1), 110);
        double upper = joinedScene.anchors().get(0).top(), lower = joinedScene.anchors().get(4).top();
        var joinedLines = inlineRuleLines(joinedScene);
        check(joinedLines.size() == 2 && joinedLines.get(0).y() == upper && joinedLines.get(0).endY() == lower
                && joinedLines.get(1).y() == lower && joinedLines.get(0).x() == joinedLines.get(1).x(),
                "middle rule joins both staves of a part");
    }

    private static List<Scene.Line> inlineRuleLines(Scene scene) {
        double left = scene.anchors().get(1).x(), right = scene.anchors().get(2).x();
        return Scene.leaves(scene.ink()).filter(item -> item instanceof Scene.Line l
                && l.x() == l.endX() && !l.stem() && l.x() > left && l.x() < right).map(Scene.Line.class::cast).toList();
    }

    static void run() throws Exception {
        openingKeySpace();
        inheritedSigns();
        doubleRules();
        inlineBarlines();
        staffSigns();
        staffBarlines();
        partBarlines();
        repeatTips();
        repeatWings();
        repeatDotRows();
        hiddenClefSpace();
        headerSpacing();
        clefBearings();
        meterBearings();
        clefSide();
        courtesySignatures();
        boundarySignatures();
        sharedWarningSpace();
        meterBreaks();
        meterForms();
        compositeMeter();
        meterPresentation();
        signatures();
    }

    private static double firstMeterX(Scene scene) {
        return scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .filter(g -> g.code() == 0xe084).findFirst().orElseThrow().x();
    }

    private static void clefSide() throws Exception {
        String rest = "<note><rest measure='yes'/><duration>4</duration><type>whole</type></note>";
        String measures = "<measure>" + rest + "</measure><measure>%s<attributes>"
                + "<clef after-barline='%s'><sign>F</sign><line>4</line></clef></attributes>"
                + rest + "</measure>";
        checkSide(parse(measures.formatted("", "no")), false, false);
        checkSide(parse(measures.formatted("", "yes")), true, false);
        String mid = measures.replace("</measure><measure>%s", "")
                .replace("<rest measure='yes'/><duration>4</duration><type>whole", "<rest/><duration>2</duration><type>half");
        var inline = parse(mid.formatted("yes"));
        check(!inline.staves().get(0).get(0).courtesy().clefAfterBarline()
                && Layout.engrave(inline, 105).ink().equals(Layout.engrave(parse(mid.formatted("no")), 105).ink()),
                "after-barline has no effect on mid-measure clefs");
        String repeat = "<barline location='left'><repeat direction='forward'/></barline>";
        checkSide(parse(measures.formatted(repeat, "yes")), true, true);
        var split = Layout.engrave(parse(measures.formatted("<print new-system='yes'/>", "yes")), 105);
        var first = split.anchors().get(0);
        var second = split.anchors().get(1);
        var row = split.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .filter(g -> g.clefWidth() > 0 && g.y() >= second.top()).toList();
        check(row.size() == 2 && row.get(0).code() == 0xe050 && row.get(0).scale() == 1
                && row.get(1).code() == 0xe062 && row.get(1).scale() == .8
                && row.get(0).x() + row.get(0).clefWidth() < row.get(1).x(),
                "show the full outgoing clef and then the small change after a system break");
        check(split.ink().stream().noneMatch(op -> op instanceof Scene.Glyph g
                && g.code() == 0xe062 && g.y() < first.top() + 4), "no warning for an after-barline clef");
        var repeated = Layout.engrave(parse(measures.formatted("<print new-system='yes'/>" + repeat, "yes")), 105);
        var dots = repeated.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe044)
                .mapToDouble(op -> ((Scene.Glyph) op).x()).max().orElseThrow();
        check(repeated.ink().stream().anyMatch(op -> op instanceof Scene.Glyph g
                && g.code() == 0xe062 && g.x() > dots + .4), "after-barline clef follows a new-system repeat");
        var keyed = Layout.engrave(parse(measures.formatted("", "yes")
                .replace("<clef ", "<key><fifths>1</fifths></key><clef ")), 105);
        var key = keyed.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe262)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        check(Math.abs(key.y() - keyed.anchors().get(0).top()) < .001
                && keyed.ink().stream().anyMatch(op -> op instanceof Scene.Glyph g
                        && g.code() == 0xe062 && g.x() > key.x() + 1),
                "after-barline clef follows key in the outgoing register");
        String nativeRest = "<Rest><durationType>measure</durationType></Rest>";
        String nativeXml = "<museScore><Score><Staff id='1'><Measure><voice>" + nativeRest
                + "</voice></Measure><Measure><voice><Clef><concertClefType>F</concertClefType>"
                + "<clefToBarlinePos>2</clefToBarlinePos></Clef>" + nativeRest
                + "</voice></Measure></Staff></Score></museScore>";
        checkSide(nativeScore(nativeXml), true, false);
    }

    private static void checkSide(Score score, boolean after, boolean repeat) {
        var scene = Layout.engrave(score, 105);
        var bass = scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe062)
                .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
        double line = scene.ink().stream().filter(op -> op instanceof Scene.Line l && !l.stem()
                && l.x() == l.endX() && l.x() > scene.anchors().get(0).headX())
                .mapToDouble(op -> ((Scene.Line) op).x()).min().orElseThrow();
        check(after ? bass.x() > line : bass.x() + bass.clefWidth() < line, "authored side of barline");
        if (repeat) {
            double dots = scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe044)
                    .mapToDouble(op -> ((Scene.Glyph) op).x()).max().orElseThrow();
            check(bass.x() > dots + .4, "clef clears forward repeat dots");
        }
    }

    private static void meterBearings() throws Exception {
        String xml = """
                <museScore version="%s"><Score><Part><Staff id="1"><defaultClef>G8va</defaultClef></Staff></Part>
                <Staff id="1"><Measure><voice><KeySig><concertKey>-3</concertKey></KeySig>
                <TimeSig><subtype>%d</subtype><sigN>%d</sigN><sigD>%d</sigD></TimeSig>
                <Rest><durationType>measure</durationType></Rest></voice></Measure></Staff></Score></museScore>
                """;
        for (boolean legacy : List.of(false, true)) for (int type : List.of(0, 1, 2)) {
            int unit = type == 2 ? 2 : 4;
            var score = nativeScore(xml.formatted(legacy ? "2.06" : "4.70", type, unit, unit));
            var glyphs = Layout.engrave(score, 110).ink().stream().filter(Scene.Glyph.class::isInstance)
                    .map(Scene.Glyph.class::cast).toList();
            var flats = glyphs.stream().filter(g -> g.code() == 0xe260).toList();
            double clef = glyphs.stream().filter(g -> g.code() == 0xe053).findFirst().orElseThrow().x();
            double time = glyphs.stream().filter(g -> g.code() >= 0xe080 && g.code() <= 0xe08b)
                    .findFirst().orElseThrow().x();
            double gap = legacy ? 1.89 : type == 0 ? 1.76 : 1.815;
            check(flats.size() == 3 && Math.abs(flats.get(0).x() - clef - (legacy ? 3.56 : 3.31)) < .001
                    && Math.abs(flats.get(2).x() - flats.get(0).x() - (legacy ? 2.4 : 2.22)) < .001
                    && Math.abs(time - flats.get(2).x() - gap) < .001,
                    "meter bearings follow the key's printed advance and the time symbol");
        }
    }

    private static void clefBearings() throws Exception {
        String bars = "<Measure><voice><KeySig><concertKey>1</concertKey></KeySig>"
                + "<Rest><durationType>measure</durationType></Rest></voice></Measure>";
        String xml = """
                <museScore version="%s"><Score><Part><Staff id="1"/>
                <Staff id="2"><defaultClef>%s</defaultClef></Staff></Part>
                <Staff id="1">%s</Staff><Staff id="2">%s</Staff></Score></museScore>
                """;
        for (String version : List.of("2.06", "4.70")) for (String type : List.of("G", "F")) {
            var score = nativeScore(xml.formatted(version, type, bars, bars));
            var scene = Layout.engrave(score, 120);
            var glyphs = scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast).toList();
            double clef = glyphs.stream().filter(g -> g.code() == 0xe050).findFirst().orElseThrow().x();
            double gap = (type.equals("G") ? 3.31 : 3.41) + (version.startsWith("2") ? .25 : 0);
            var keys = glyphs.stream().filter(g -> g.code() == 0xe262).toList();
            check(keys.size() == 2 && keys.stream().allMatch(g -> Math.abs(g.x() - clef - gap) < .001),
                    "align keys after the widest printed clef with version-specific bearings");
        }
        for (String rule : List.of("regular", "light-light")) {
            String measures = "<measure><attributes><clef><sign>F</sign></clef></attributes>"
                    + "<note><rest/><duration>4</duration></note><barline location='right'><bar-style>"
                    + rule + "</bar-style></barline></measure><measure><attributes><clef><sign>G</sign></clef>"
                    + "</attributes><note><rest/><duration>4</duration></note></measure>";
            var scene = Layout.engrave(parse(measures), 120);
            double treble = scene.ink().stream().filter(i -> i instanceof Scene.Glyph g && g.code() == 0xe050)
                    .mapToDouble(i -> ((Scene.Glyph) i).x()).findFirst().orElseThrow();
            double first = scene.ink().stream().filter(i -> i instanceof Scene.Line l && l.x() == l.endX() && l.x() > treble)
                    .mapToDouble(i -> ((Scene.Line) i).x()).min().orElseThrow();
            check(Math.abs(first - treble - 2.59) < .01, "compact clef spacing follows the first barline stroke");
        }
    }

    private static void headerSpacing() throws Exception {
        String xml = """
                <museScore><Score><Style>%s</Style><Part>
                <Staff id="1"><StaffType group="pitched"><clef>%d</clef></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice><KeySig><concertKey>%d</concertKey></KeySig>
                <TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig><Rest><durationType>measure</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        String style = """
                <clefLeftMargin>1</clefLeftMargin><keysigLeftMargin>1</keysigLeftMargin>
                <timesigLeftMargin>1.5</timesigLeftMargin><clefKeyDistance>1</clefKeyDistance>
                <clefTimesigDistance>2</clefTimesigDistance><keyTimesigDistance>2</keyTimesigDistance>
                """;
        for (int clef : List.of(0, 1)) for (int key : List.of(0, 2)) {
            var base = nativeScore(xml.formatted("", clef, key));
            var spaced = nativeScore(xml.formatted(style, clef, key));
            double advance = key != 0 ? 1.5 : clef != 0 ? 1.25 : .87;
            double delta = firstMeterX(Layout.engrave(spaced, 110)) - firstMeterX(Layout.engrave(base, 110));
            double reserved = new Signatures.Header(spaced, 0, null).width(0)
                    - new Signatures.Header(base, 0, null).width(0);
            check(Math.abs(delta - advance) < .001 && Math.abs(reserved - advance) < .001,
                    "header spacing reserves only the margin and distances between printed signs");
        }
    }

    private static void hiddenClefSpace() throws Exception {
        String first = """
                <Measure><voice><KeySig><concertKey>1</concertKey></KeySig>
                <Rest><durationType>measure</durationType></Rest></voice></Measure>
                """;
        String xml = """
                <museScore><Score><Style><startBarlineSingle>1</startBarlineSingle></Style><Part>
                <Staff id="1"><StaffType group="pitched"><clef>0</clef></StaffType></Staff>%s</Part>
                <Staff id="1">%s</Staff>%s</Score></museScore>
                """;
        for (boolean mixed : List.of(false, true)) {
            var score = nativeScore(xml.formatted(mixed ? "<Staff id='2'/>" : "", first,
                    mixed ? "<Staff id='2'>" + first + "</Staff>" : ""));
            var scene = Layout.engrave(score, 120);
            double left = scene.ink().stream().filter(op -> op instanceof Scene.Line l && l.x() == l.endX())
                    .mapToDouble(op -> ((Scene.Line) op).x()).min().orElseThrow();
            var keys = scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe262)
                    .mapToDouble(op -> ((Scene.Glyph) op).x()).toArray();
            check(keys.length == (mixed ? 2 : 1) && keys[0] - left > .6
                    && (mixed ? keys[0] == keys[1] && keys[0] - left > 4 : keys[0] - left < 1),
                    "a suppressed clef clears the opening rule and respects the neighboring clef column");
        }
    }

    private static void repeatDotRows() throws Exception {
        String xml = """
                <museScore><Score><Part><Staff id="1"><StaffType group="%s"><lines>%d</lines>
                <lineDistance>%s</lineDistance><small>%d</small></StaffType></Staff></Part>
                <Staff id="1"><Measure><startRepeat/><endRepeat>2</endRepeat><voice>
                <Rest><durationType>measure</durationType></Rest></voice></Measure></Staff></Score></museScore>
                """;
        for (int small : List.of(0, 1)) for (int i = 1; i <= 8; i++) {
            boolean tab = i == 8;
            int lines = tab ? 6 : i;
            double spacing = tab ? 1.5 : 1;
            var score = nativeScore(xml.formatted(tab ? "tablature" : "pitched", lines, spacing, small));
            var ops = ScaledObstacles.collect(Layout.engrave(score, 90).ink());
            var dots = ops.stream().filter(x -> x instanceof Scene.Glyph g && g.code() == 0xe044)
                    .mapToDouble(x -> ((Scene.Glyph) x).y()).sorted().toArray();
            double top = ops.stream().filter(x -> x instanceof Scene.Line l && l.y() == l.endY())
                    .mapToDouble(x -> ((Scene.Line) x).y()).min().orElseThrow();
            double unit = spacing * (small == 1 ? .7 : 1);
            double first = (Math.floor((lines - 1) / 2.0) - .5) * unit;
            double last = (lines - 1) * unit - first;
            check(dots.length == 4 && Math.abs(dots[0] - top - first) < 1e-6 && dots[0] == dots[1]
                    && Math.abs(dots[3] - top - last) < 1e-6 && dots[2] == dots[3], "position repeat dots in spaces");
        }
    }

    private static void repeatWings() throws Exception {
        String measure = """
                <measure><barline location="left"><repeat direction="forward" winged="%s"/></barline>
                <note><rest measure="yes"/><duration>4</duration></note>
                <barline location="right"><repeat direction="backward" winged="%s"/></barline></measure>
                """;
        for (String style : List.of("none", "straight", "curved", "double-straight", "double-curved")) {
            var scene = Layout.engrave(parse(measure.formatted("none", style) + measure.formatted("curved", "none")), 130);
            int count = style.startsWith("double") ? 4 : 2;
            long straight = scene.ink().stream().filter(op -> op instanceof Scene.Line l && l.endX() < l.x()).count();
            long curved = scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && (g.code() == 0xe005 || g.code() == 0xe006)).count();
            long next = scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && (g.code() == 0xe003 || g.code() == 0xe004)).count();
            check(straight == (style.endsWith("straight") ? count : 0) && curved == (style.endsWith("curved") ? count : 0)
                    && next == 2, "independent wings at the same boundary");
        }
    }

    private static void repeatTips() throws Exception {
        String bars = ("<Measure><startRepeat/><endRepeat>2</endRepeat><voice><Rest>"
                + "<durationType>measure</durationType></Rest></voice></Measure>").repeat(2);
        String xml = """
                <museScore><Score><Style><repeatBarTips>%d</repeatBarTips></Style>
                <Part><Staff id="1"><barLineSpan>%d</barLineSpan></Staff><Staff id="2"/></Part>
                <Staff id="1">%s</Staff><Staff id="2">%s</Staff></Score></museScore>
                """;
        for (int tips : List.of(0, 1)) for (int join : List.of(0, 1)) {
            var scene = Layout.engrave(nativeScore(xml.formatted(tips, join, bars, bars)), 120);
            var hooks = scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() >= 0xe003 && g.code() <= 0xe006)
                    .map(Scene.Glyph.class::cast).toList();
            for (int code : List.of(0xe003, 0xe004, 0xe005, 0xe006))
                check(hooks.stream().filter(g -> g.code() == code).count() == tips * (4 - 2 * join),
                        "repeat tip count and direction");
            if (join == 1) {
                double first = scene.anchors().get(0).top();
                double last = scene.anchors().get(scene.anchors().size() - 1).top() + 4;
                check(hooks.stream().allMatch(g -> Math.abs(g.y() - ((g.code() & 1) != 0 ? first : last)) < 1e-6),
                        "repeat tips at outside ends of joined staves");
            }
            check(scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe044).count() == 16,
                    "repeat dots independent of tip style");
        }
    }

    private static void partBarlines() throws Exception {
        String rest = "<note><rest/><duration>4</duration><type>whole</type></note>";
        String second = "<measure>" + rest + "</measure>";
        String part = "<part><measure>%s" + rest + "%s</measure>" + second + "</part>";
        String plain = part.formatted("", "");
        String pair = part.formatted("<attributes><staves>2</staves></attributes>",
                "<barline><bar-style>light-light</bar-style></barline>");
        String bar = "<Measure><voice><Rest><durationType>measure</durationType></Rest>%s</voice></Measure>";
        String doubled = bar.formatted("<BarLine><subtype>double</subtype></BarLine>");
        String ordinary = bar.formatted("");
        for (boolean first : List.of(false, true)) {
            String xml = "<score-partwise>" + (first ? pair + plain : plain + pair) + "</score-partwise>";
            var source = MusicXml.read(Xml.parse(new java.io.ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
            String staff = "<Staff id='%d'>%s" + ordinary + "</Staff>";
            var nativeBars = nativeScore("<museScore><Score>"
                    + staff.formatted(1, first ? doubled : ordinary) + staff.formatted(2, doubled)
                    + staff.formatted(3, first ? ordinary : doubled) + "</Score></museScore>");
            for (var score : List.of(source, nativeBars)) {
                var scene = Layout.engrave(score, 120);
                var rules = scene.ink().stream().filter(x -> x instanceof Scene.Line l && l.x() == l.endX() && !l.stem())
                        .map(Scene.Line.class::cast).toList();
                check(rules.size() == 12, "one plain, two paired, three final and one opening rule");
                double top = scene.anchors().get(0).top() + 2;
                check(rules.stream().filter(l -> l.y() < top && l.endY() > top).count() == (first ? 5 : 4),
                        "only marked staves use a double rule");
            }
        }
    }

    private static void staffBarlines() throws Exception {
        String xml = """
                <museScore><Score><Part>
                <Staff id="1"><barLineSpan>%d</barLineSpan><StaffType group="pitched"><barlines>%d</barlines></StaffType></Staff>
                <Staff id="2"><StaffType group="pitched"><barlines>%d</barlines></StaffType></Staff></Part>
                <Staff id="1">%s</Staff><Staff id="2">%s</Staff></Score></museScore>
                """;
        String bars = "<Measure><voice><Rest><durationType>measure</durationType></Rest></voice></Measure>".repeat(2);
        for (int join : List.of(0, 1)) for (int upper : List.of(0, 1)) for (int lower : List.of(0, 1)) {
            var scene = Layout.engrave(nativeScore(xml.formatted(join, upper, lower, bars, bars)), 120);
            var rules = scene.ink().stream().filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(l -> !l.stem() && l.x() == l.endX()).toList();
            check(rules.size() == 1 + 3 * (upper + lower + join * upper * (1 - lower)),
                    "staff barlines preserve the group opener and authored joins");
            check(rules.stream().filter(l -> l.endY() - l.y() > 4.01).count() == 1 + 3 * join * upper,
                    "join to next staff top belongs to the upper staff");
        }
        String repeat = """
                <museScore><Score><Part><Staff id="1"><StaffType group="pitched"><barlines>0</barlines>
                </StaffType></Staff></Part><Staff id="1">
                <Measure><endRepeat>2</endRepeat><voice><Rest><durationType>measure</durationType></Rest></voice></Measure>
                <Measure><startRepeat/><voice><Rest><durationType>measure</durationType></Rest></voice></Measure>
                </Staff></Score></museScore>
                """;
        var scene = Layout.engrave(nativeScore(repeat), 120);
        check(scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe044).count() == 2
                && scene.ink().stream().filter(op -> op instanceof Scene.Line l && l.x() == l.endX()).count() == 2,
                "a combined repeat retains just its opening sign when the staff hides closing barlines");
    }

    private static void staffSigns() throws Exception {
        String xml = """
                <museScore><Score><Part><Staff id="1"><defaultClef>F</defaultClef>
                <StaffType group="pitched">%s</StaffType></Staff></Part><Staff id="1">
                <Measure><voice><KeySig><concertKey>1</concertKey></KeySig>
                <Rest><durationType>measure</durationType></Rest></voice>
                <LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>
                <Measure><voice><Clef><concertClefType>G</concertClefType></Clef>
                <KeySig><concertKey>-2</concertKey></KeySig><TimeSig><sigN>3</sigN><sigD>4</sigD></TimeSig>
                <Rest><durationType>measure</durationType></Rest></voice></Measure></Staff></Score></museScore>
                """;
        for (String tag : List.of("clef", "keysig", "timesig", "genClef")) {
            var score = nativeScore(xml.formatted("<" + tag + ">0</" + tag + ">"));
            var bars = score.staves().get(0);
            check(bars.get(0).opening().clef().glyph() == 0xe062 && bars.get(1).opening().clef().glyph() == 0xe050
                    && bars.get(1).opening().fifths() == -2 && bars.get(1).events().get(0).duration().equals(new Time(3, 1)),
                    "staff display flags preserve register, key and measure length");
            var signs = Layout.engrave(score, 120).ink().stream().filter(Scene.Glyph.class::isInstance)
                    .map(Scene.Glyph.class::cast).toList();
            check(signs.stream().noneMatch(g -> g.clefWidth() > 0) == tag.equals("clef")
                    && signs.stream().noneMatch(g -> g.code() == 0xe260 || g.code() == 0xe262) == tag.equals("keysig")
                    && signs.stream().noneMatch(g -> g.code() == 0xe083 || g.code() == 0xe084) == tag.equals("timesig"),
                    "staff-local suppression of opening, changed and courtesy signs");
        }
    }

    private static void doubleRules() throws Exception {
        String nativeXml = """
                <museScore><Score><Style>
                <keySigCourtesyBarlineMode>%d</keySigCourtesyBarlineMode>
                <timeSigCourtesyBarlineMode>%d</timeSigCourtesyBarlineMode>
                <genCourtesyKeysig>%d</genCourtesyKeysig><genCourtesyTimesig>%d</genCourtesyTimesig>
                </Style><Staff id="1">
                <Measure><voice><Rest><durationType>measure</durationType></Rest>%s</voice></Measure>
                <Measure><voice><KeySig><concertKey>1</concertKey></KeySig>
                <Rest><durationType>measure</durationType></Rest></voice></Measure>
                <Measure><voice><TimeSig><sigN>3</sigN><sigD>4</sigD></TimeSig>
                <Rest><durationType>measure</durationType></Rest></voice></Measure>
                </Staff></Score></museScore>
                """;
        for (int key : List.of(0, 1, 2)) for (int meter : List.of(0, 1, 2)) for (int print : List.of(0, 1)) {
            var score = nativeScore(nativeXml.formatted(key, meter, print, print, ""));
            for (int boundary : List.of(1, 2)) {
                int mode = boundary == 1 ? key : meter;
                check((score.form().at(boundary) == Form.Rule.DOUBLE) == (mode == 1),
                        "always double rules at internal changes");
                var warning = Signatures.Boundary.at(score, boundary, true);
                check(warning.doubleRule() == (mode == 2 && print == 1),
                        "only add a courtesy rule beside a printed warning");
            }
        }
        var single = nativeScore(nativeXml.formatted(1, 1, 1, 1, "<BarLine><subtype>normal</subtype></BarLine>"));
        check(single.form().at(1) == Form.Rule.SINGLE, "explicit barline overrides automatic double rule");
    }

    private static void inheritedSigns() throws Exception {
        String style = "<Style><genClef>%d</genClef><genKeysig>%d</genKeysig></Style>";
        String bar = "<Measure><voice>%s<Rest><durationType>measure</durationType></Rest></voice>"
                + "<LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>";
        String initial = "<KeySig><concertKey>2</concertKey></KeySig>";
        String changed = "<Clef><concertClefType>F</concertClefType></Clef>"
                + "<KeySig><concertKey>-3</concertKey></KeySig>";
        for (int clef = 0; clef <= 1; clef++) for (int key = 0; key <= 1; key++) {
            String xml = "<museScore><Score>" + style.formatted(clef, key) + "<Staff id='1'>"
                    + bar.formatted(initial) + bar.formatted("") + bar.formatted(changed) + bar.formatted("")
                    + "</Staff></Score></museScore>";
            var score = nativeScore(xml);
            var scene = Layout.engrave(score, 90);
            var signs = scene.ink().stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast).toList();
            check(signs.stream().filter(g -> g.clefWidth() > 0).count() == 3 + 2 * clef,
                    "keep initial, changed and courtesy clefs");
            check(signs.stream().filter(Scene.Glyph::accidental).count() == 8 + 5 * key,
                    "keep initial, changed and courtesy keys");
            check(score.staves().get(0).get(3).opening().fifths() == -3, "unchanged key remains active");
        }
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
}
