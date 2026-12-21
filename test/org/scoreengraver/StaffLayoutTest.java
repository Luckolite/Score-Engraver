package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

final class StaffLayoutTest {
    static void run() throws Exception {
        openingRules();
        nativeHiddenOpeningRules();
        strokeWidths();
        barlinePatterns();
        staffWidths();
        individualRules();
        staffSpacing();
        slopedSkylineContours();
        dynamicSkylineContours();
        measuredHeadSkyline();
        staffGroups();
        partNameGeometry();
        partNameDisplays();
        groupNameDisplays();
        nativeSections();
        groupGeometry();
        staffSpacers();
        outerStaffSpacers();
        legacyXmlStaffSpacing();
        verticalSpacing();
        authoredStaffVisibility();
        exportedEmptyStaffVisibility();
        TimedStaffDisplayTest.run();
        TimedStaffProfileTest.run();
        TimedStaffSizeTest.run();
        TimedStaffGeometryTest.run();
        TimedCurveSizeTest.run();
        TimedTabSizeTest.run();
        TimedTabLayoutTest.run();
        TimedCrossSizeTest.run();
        TimedDirectionSizeTest.run();
        TimedRepeatSizeTest.run();
        nativeEmptyStaffPolicies();
        nativeCutaway();
        staffSizes();
        impliedStaffSizes();
        pitchedStaffLines();
        pitchedRuleDistances();
        nativeStaffProfiles();
        nativeProfileBarlines();
    }

    private static void nativeEmptyStaffPolicies() throws Exception {
        String note = "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String rest = "<Rest><durationType>measure</durationType><duration>4/4</duration></Rest>";
        String staff = "<Staff id='%s'><Measure><voice>%s</voice><LayoutBreak><subtype>line</subtype></LayoutBreak>"
                + "</Measure><Measure><voice>%s</voice></Measure></Staff>";
        String definition = "<Staff id='%s'><StaffType group='pitched'/>%s</Staff>";
        for (boolean modern : new boolean[]{false, true}) {
            for (int mode = 1; mode <= 3; mode++) {
                for (boolean hasMusic : new boolean[]{false, true}) {
                    String property = "<hideWhenEmpty>" + (modern ? new String[]{"on", "off", "auto"}[mode - 1] : mode)
                            + "</hideWhenEmpty>";
                    String staves = definition.formatted(2, modern ? "" : property)
                            + definition.formatted(3, modern ? "" : property);
                    String xml = "<museScore version='" + (modern ? "4.70" : "3.02") + "'><Score><Style>"
                            + "<hideEmptyStaves>1</hideEmptyStaves><dontHideStavesInFirstSystem>1</dontHideStavesInFirstSystem>"
                            + "</Style><Part>" + definition.formatted(1, "") + "</Part><Part>" + staves
                            + (modern ? property : "") + "</Part>" + staff.formatted(1, note, note)
                            + staff.formatted(2, hasMusic ? note : rest, hasMusic ? note : rest)
                            + staff.formatted(3, rest, rest) + "</Score></museScore>";
                    var score = nativeScore(xml);
                    var rows = Layout.prepare(score, score.paper()).boxes().stream().map(Pagination.SystemBox::visibleStaves).toList();
                    int later = mode == 2 || hasMusic && (modern || mode == 3) ? 3 : hasMusic ? 2 : 1;
                    int opening = mode == 3 ? 3 : later;
                    check(rows.equals(List.of(opening, later)), "native part and staff emptiness policies");
                    var all = score.withStaffVisibility(StaffVisibility.ALL);
                    check(Layout.prepare(all, all.paper()).boxes().stream().allMatch(box -> box.visibleStaves() == 3),
                            "explicit show-all override bypasses native emptiness policy");
                }
            }
        }
        String rescue = "<showIfSystemEmpty>1</showIfSystemEmpty>";
        String xml = "<museScore version='4.70'><Score><Style><hideEmptyStaves>1</hideEmptyStaves>"
                + "<dontHideStavesInFirstSystem>0</dontHideStavesInFirstSystem></Style><Part>"
                + definition.formatted(1, rescue) + "</Part><Part>" + definition.formatted(2, rescue)
                + "</Part>" + staff.formatted(1, rest, rest) + staff.formatted(2, rest, rest) + "</Score></museScore>";
        var score = nativeScore(xml);
        check(Layout.prepare(score, score.paper()).boxes().stream().allMatch(box -> box.visibleStaves() == 2),
                "rescue all flagged staves when an entire system is empty");
    }

    private static void nativeCutaway() throws Exception {
        String note = "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
        String rest = "<Rest><durationType>measure</durationType><duration>4/4</duration></Rest>";
        String measure = "<Measure><voice>%s</voice>%s</Measure>";
        String line = "<LayoutBreak><subtype>line</subtype></LayoutBreak>";
        String upper = measure.formatted(note, "") + measure.formatted(note, line) + measure.formatted(note, "").repeat(2);
        String lower = measure.formatted(rest, "") + measure.formatted(note, line) + measure.formatted(rest, "").repeat(2);
        String xml = "<museScore version='4.70'><Score><Part><Staff id='1'><StaffType group='pitched'/></Staff></Part>"
                + "<Part><Staff id='2'><StaffType group='pitched'/><cutaway>1</cutaway></Staff></Part>"
                + "<Staff id='1'>" + upper + "</Staff><Staff id='2'>" + lower + "</Staff></Score></museScore>";
        var score = nativeScore(xml);
        var pages = Layout.pages(score, score.paper());
        var ink = pages.stream().flatMap(p -> Scene.leaves(p.scene().ink())).toList();
        long rules = ink.stream().filter(item -> item instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF).count();
        long clefs = ink.stream().filter(item -> item instanceof Scene.Glyph g && g.code() == 0xe050).count();
        long rests = ink.stream().filter(item -> item instanceof Scene.Glyph g && g.code() >= 0xe4e0 && g.code() <= 0xe4ef).count();
        check(rules == 15 && clefs == 2 && rests == 0, "native cutaway omits silent rules, rests and reentry clef");
        check(pages.stream().mapToInt(p -> p.scene().anchors().size()).sum() == 8, "cutaway preserves playback anchors");
        var all = score.withStaffVisibility(StaffVisibility.ALL);
        check(Layout.pages(all, all.paper()).stream().flatMap(p -> Scene.leaves(p.scene().ink()))
                .filter(item -> item instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF).count() == 20,
                "show-all overrides native cutaway");
    }

    private static void nativeHiddenOpeningRules() throws Exception {
        String note = "<Measure><voice><Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc>"
                + "</Note></Chord></voice></Measure>";
        for (int hidden = 0; hidden < 3; hidden++) {
            var xml = new StringBuilder("<museScore version='4.70'><Score><Style><startBarlineMultiple>1"
                    + "</startBarlineMultiple></Style>");
            for (int staff = 0; staff < 3; staff++) {
                xml.append("<Part><Staff id='").append(staff + 1).append("'><StaffType group='pitched'/>");
                if (staff == hidden) xml.append("<hideSystemBarLine>1</hideSystemBarLine>");
                xml.append("</Staff></Part>");
            }
            for (int staff = 0; staff < 3; staff++) xml.append("<Staff id='").append(staff + 1)
                    .append("'>").append(note).append("</Staff>");
            var score = nativeScore(xml.append("</Score></museScore>").toString());
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var lines = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast).toList();
            double left = lines.stream().filter(l -> l.role() == Scene.LineRole.STAFF)
                    .mapToDouble(Scene.Line::x).min().orElseThrow();
            var opening = lines.stream().filter(l -> l.x() == l.endX() && l.x() == left && l.endY() > l.y()).toList();
            double top0 = scene.anchors().get(0).top(), top1 = scene.anchors().get(1).top(), top2 = scene.anchors().get(2).top();
            check(opening.size() == (hidden == 1 ? 2 : 1), "native hidden opening segment count");
            check(opening.get(0).y() == (hidden == 0 ? top1 : top0)
                    && opening.get(0).endY() == (hidden == 0 ? top2 + 4 : hidden == 1 ? top1 : top2),
                    "native opening rule ends at the next staff even if that staff hides its own segment");
            if (hidden == 1)
                check(opening.get(1).y() == top2 && opening.get(1).endY() == top2 + 4,
                        "native opening rule resumes after hidden middle staff");
        }
    }

    private static long openingRules(List<Scene.Ink> ink) {
        double left = ink.stream().filter(op -> op instanceof Scene.Line l && l.thickness() == .11)
                .mapToDouble(op -> ((Scene.Line) op).x()).min().orElseThrow();
        return ink.stream().filter(op -> op instanceof Scene.Line l && l.x() == l.endX()
                && l.x() == left && l.thickness() == .18 && !l.stem()).count();
    }

    private static void individualRules() throws Exception {
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        String bar = "<measure><attributes><staff-details>%s</staff-details></attributes>" + note + "</measure>";
        String edge = "<staff-details number='%d'><staff-lines>5</staff-lines>"
                + "<line-detail line='%d' print-object='no'/></staff-details>";
        var pair = parse("<measure><print><staff-layout number='2'><staff-distance>140</staff-distance></staff-layout>"
                + "</print><attributes><staves>2</staves>" + edge.formatted(1, 1) + edge.formatted(2, 5)
                + "</attributes>" + note + "<backup><duration>4</duration></backup>"
                + note.replace("</note>", "<staff>2</staff></note>") + "</measure>");
        var pairAnchors = Layout.engrave(pair, 100).anchors();
        check(Math.abs(pairAnchors.get(1).top() - pairAnchors.get(0).top() - 16) < 1e-6,
                "staff distance begins and ends at the visible rules");
        String detail = "<staff-lines>5</staff-lines><line-detail line='2' print-object='no'/>"
                + "<line-detail line='4' width='2.1' line-type='dashed'/><line-detail line='1' line-type='dotted'/>";
        var score = parse(bar.formatted(detail) + "<measure>" + note + "</measure>"
                + bar.formatted("<staff-lines>0</staff-lines>") + bar.formatted("<staff-lines>5</staff-lines>"));
        var scene = Layout.engrave(score, 160);
        var rules = scene.ink().stream().filter(x -> x instanceof Scene.Line l && l.y() == l.endY())
                .map(Scene.Line.class::cast).toList();
        var anchors = scene.anchors();
        check(anchors.size() == 4 && anchors.get(0).top() == anchors.get(1).top()
                && anchors.stream().allMatch(a -> Math.abs(a.y() - a.top() - 5) < 1e-6), "hidden rules preserve pitch");
        check(rules.stream().filter(l -> l.thickness() == .11).count() == 8
                && rules.stream().filter(l -> l.thickness() == .16).count() == 3, "hidden staff lines and restoration");
        check(rules.stream().filter(l -> l.stroke().equals(StrokePattern.DASHED)).count() == 1
                && rules.stream().filter(l -> l.stroke().equals(StrokePattern.DOTTED)).count() == 1,
                "individual dash patterns reset with staff lines");
        double top = anchors.get(0).top();
        check(rules.stream().anyMatch(l -> Math.abs(l.thickness() - .21) < 1e-6 && Math.abs(l.y() - top - 1) < 1e-6)
                && rules.stream().noneMatch(l -> Math.abs(l.y() - top - 3) < 1e-6), "line numbers count from the bottom");
        var nativeSource = nativeScore("""
                <museScore><Score><Part><Staff id="1"><StaffType group="pitched"><invisible>1</invisible></StaffType>
                </Staff></Part><Staff id="1"><Measure><voice><Chord><durationType>whole</durationType>
                <Note><pitch>60</pitch><tpc>14</tpc></Note></Chord></voice></Measure></Staff></Score></museScore>
                """);
        var hidden = Layout.engrave(nativeSource, 100);
        check(hidden.anchors().size() == 1 && hidden.ink().stream().noneMatch(x -> x instanceof Scene.Line l && l.y() == l.endY())
                && hidden.ink().stream().anyMatch(x -> x instanceof Scene.Line l && l.x() == l.endX())
                && hidden.ink().stream().anyMatch(x -> x instanceof Scene.Glyph g && g.clefWidth() > 0),
                "an invisible staff retains its notes, barlines and clef");
    }

    private static void staffWidths() throws Exception {
        String legacy = """
                <museScore version="2.06"><Score><Style>%s</Style><Staff id="1"><Measure>
                <Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                </Measure></Staff></Score></museScore>
                """;
        for (boolean override : List.of(false, true)) {
            String style = override ? "<staffLineWidth>0.14</staffLineWidth><ledgerLineLength>0.49</ledgerLineLength>" : "";
            var old = Layout.engrave(nativeScore(legacy.formatted(style)), 90);
            double stroke = override ? .14 : .08, reach = Notehead.NORMAL.printedRadius(4) + (override ? .49 : .38);
            check(old.ink().stream().filter(i -> i instanceof Scene.Line l && l.thickness() == stroke).count() == 5
                    && old.ink().stream().anyMatch(i -> i instanceof Scene.Line l && l.thickness() == .16
                    && Math.abs(l.endX() - l.x() - 2 * reach) < 1e-6), "legacy staff widths and ledger extension");
        }
        var xml = MusicXml.read(new ByteArrayInputStream(("<score-partwise version='4.0'><defaults><appearance>"
                + "<line-width type='staff'>1.5</line-width><line-width type='leger'>2.3</line-width>"
                + "<line-width type='light barline'>2.6</line-width><line-width type='heavy barline'>7</line-width>"
                + "</appearance></defaults><part-list><score-part id='P1'><part-name>Solo</part-name></score-part>"
                + "</part-list><part id='P1'><measure number='1'><attributes><divisions>1</divisions><key><fifths>1</fifths><key-octave number='1'>6</key-octave>"
                + "</key></attributes><note><pitch><step>C</step><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type></note></measure></part></score-partwise>").getBytes(StandardCharsets.UTF_8)));
        var nativeSource = nativeScore("""
                <museScore><Score><Style><staffLineWidth>0.15</staffLineWidth><ledgerLineWidth>0.23</ledgerLineWidth>
                <ledgerLineLength>0.61</ledgerLineLength><barWidth>0.26</barWidth><endBarWidth>0.7</endBarWidth></Style>
                <Part><Staff id="1"><StaffType group="pitched"><lines>1</lines></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice><KeySig><concertKey>2</concertKey></KeySig>
                <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """);
        for (var source : List.of(xml, nativeSource)) {
            var lines = Layout.engrave(source, 90).ink().stream().filter(op -> op instanceof Scene.Line l && !l.stem())
                    .map(Scene.Line.class::cast).toList();
            check(lines.stream().filter(l -> l.thickness() == .15).count() == (source == xml ? 5 : 1), "authored staff line width");
            var ledgers = lines.stream().filter(l -> Math.abs(l.thickness() - .23) < 1e-6).toList();
            check(ledgers.size() == 4, "styled key signature ledgers");
            var ledger = ledgers.get(ledgers.size() - 1);
            double extension = source == xml ? .33 : .61;
            var key = ledgers.get(0);
            check(Math.abs(key.endX() - key.x() - Accidental.advance(0xe262) - 2 * extension) < 1e-6,
                    "key ledger extension beyond the accidental");
            double reach = Notehead.NORMAL.printedRadius(4) + extension;
            check(Math.abs(ledger.endX() - ledger.x() - 2 * reach) < 1e-6, "ledger extension beyond a notehead");
            check(lines.stream().anyMatch(l -> l.thickness() == .26) && lines.stream().anyMatch(l -> l.thickness() == .7),
                    "authored light and heavy rule widths");
        }
    }

    private static void barlinePatterns() throws Exception {
        String bar = "<measure><note><rest measure='yes'/><duration>4</duration></note>"
                + "<barline location='right'><bar-style>%s</bar-style></barline></measure>";
        var xml = parse(bar.formatted("dashed") + bar.formatted("dotted") + bar.formatted("short") + bar.formatted("tick"));
        String measure = "<Measure><voice><Rest><durationType>measure</durationType></Rest>"
                + "<BarLine>%s</BarLine></voice></Measure>";
        var nativeBars = nativeScore("<museScore><Score><Staff id='1'>"
                + measure.formatted("<subtype>dashed</subtype>") + measure.formatted("<subtype>dotted</subtype>")
                + measure.formatted("<spanFromOffset>2</spanFromOffset><spanToOffset>-2</spanToOffset>")
                + measure.formatted("<spanFromOffset>-1</spanFromOffset><spanToOffset>-7</spanToOffset>")
                + "</Staff></Score></museScore>");
        for (var source : List.of(xml, nativeBars)) {
            var scene = Layout.engrave(source, 130);
            var lines = scene.ink().stream().filter(x -> x instanceof Scene.Line l && l.x() == l.endX() && !l.stem())
                    .map(Scene.Line.class::cast).toList();
            check(lines.size() == 4 && lines.get(0).stroke().equals(new StrokePattern(.72, .36, StrokePattern.Cap.BUTT))
                    && lines.get(1).stroke().equals(new StrokePattern(.18, .36, StrokePattern.Cap.BUTT)),
                    "dashed and dotted bar stroke lengths");
            double top = scene.anchors().get(0).top();
            check(Math.abs(lines.get(2).y() - top - 1) < 1e-6 && Math.abs(lines.get(2).endY() - top - 3) < 1e-6
                    && Math.abs(lines.get(3).y() - top + .5) < 1e-6 && Math.abs(lines.get(3).endY() - top - .5) < 1e-6,
                    "short and tick bar endpoints");
            String svg = Svg.render(scene, new byte[0]);
            check(svg.contains("stroke-dasharray='0.72 0.36'") && svg.contains("stroke-dasharray='0.18 0.36'"),
                    "barline patterns survive vector output");
        }
    }

    private static void strokeWidths() throws Exception {
        String bar = "<Measure><voice><Rest><durationType>measure</durationType></Rest>%s</voice></Measure>";
        String measures = bar.formatted("") + bar.formatted("<BarLine><subtype>double</subtype></BarLine>") + bar.formatted("");
        String score = "<museScore version='%s'><Score><Style><startBarlineSingle>1</startBarlineSingle>%s</Style>"
                + "<Staff id='1'>" + measures + "</Staff></Score></museScore>";
        String custom = "<barWidth>0.26</barWidth><doubleBarWidth>0.31</doubleBarWidth><endBarWidth>0.7</endBarWidth>"
                + "<doubleBarDistance>0.42</doubleBarDistance><endBarDistance>0.49</endBarDistance>";
        for (String version : List.of("4.70", "2.06", "custom")) {
            boolean legacy = version.equals("2.06"), wide = version.equals("custom");
            var scene = Layout.engrave(nativeScore(score.formatted(wide ? "4.70" : version, wide ? custom : "")), 120);
            var rules = scene.ink().stream().filter(x -> x instanceof Scene.Line l && l.x() == l.endX() && !l.stem())
                    .map(Scene.Line.class::cast).sorted(java.util.Comparator.comparingDouble(Scene.Line::x)).toList();
            double light = wide ? .26 : legacy ? .16 : .18;
            double heavy = wide ? .7 : legacy ? .50 : .55;
            double pair = wide ? .31 : light;
            check(rules.stream().map(Scene.Line::thickness).toList().equals(List.of(light, light, pair, pair, light, heavy)),
                    "opening, single, double and final bar widths");
            check(Math.abs(rules.get(3).x() - rules.get(2).x() - pair - (wide ? .42 : .37)) < 1e-6
                    && Math.abs(rules.get(5).x() - rules.get(4).x() - (light + heavy) / 2 - (wide ? .49 : .37)) < 1e-6,
                    "clear distance between rule edges");
        }
    }

    private static void openingRules() throws Exception {
        String rest = "<Rest><durationType>measure</durationType></Rest>";
        String staff = "<Staff id='%d'><Measure><voice>" + rest + "</voice></Measure></Staff>";
        for (int single : List.of(0, 1)) {
            String style = "<Style><startBarlineSingle>" + single + "</startBarlineSingle>"
                    + "<startBarlineMultiple>" + (1 - single) + "</startBarlineMultiple></Style>";
            String xml = "<museScore><Score>" + style + staff.formatted(1) + "%s</Score></museScore>";
            check(openingRules(Layout.engrave(nativeScore(xml.formatted("")), 100).ink()) == single, "solo start rule");
            check(openingRules(Layout.engrave(nativeScore(xml.formatted(staff.formatted(2))), 100).ink())
                    == 1 - single, "ensemble start rule");
        }
        var repeat = Layout.engrave(parse("<measure><barline location='left'><repeat direction='forward'/>"
                + "</barline><note><rest/><duration>4</duration><type>whole</type></note></measure>"), 100);
        check(openingRules(repeat.ink()) == 0 && repeat.ink().stream().filter(op -> op instanceof Scene.Glyph g
                && g.code() == 0xe044).count() == 2, "opening repeat independent of solo rule");
    }

    private static void slopedSkylineContours() {
        var below = new Skyline(100, 0, 4);
        below.include(new Expressions.Range(20, 40, 4, 8.5, .2));
        check(below.lower(20, 21) < 5.2 && below.lower(39, 40) > 8.2,
                "sloped beam preserves the local lower clearance");
        var above = new Skyline(100, 0, 4);
        above.include(new Expressions.Range(20, 40, -5, -.5, -.2));
        check(above.upper(20, 21) > -1.5 && above.upper(39, 40) < -4.5,
                "sloped beam preserves the local upper clearance");
    }

    private static void dynamicSkylineContours() {
        var glyph = DynamicGlyph.MF;
        var style = TextStyle.standard(Mark.DYNAMIC).withMusicFont("Leland");
        var bands = glyph.bands(20, 6, style);
        var last = bands.get(bands.size() - 1);
        check(last.bottom() < bands.get(bands.size() / 2).bottom(), "curved dynamic edge has lower ink reach");
        var forte = DynamicGlyph.F.bands(20, 6, style);
        check(forte.get(3).bottom() + .4 < forte.get(2).bottom(),
                "forte descender clears the right interior of the glyph");
        var precise = new Skyline(100, 0, 4, .055, true);
        var bounds = new Expressions.Range(19.75, 20 + glyph.width(style) + .25, 6 - glyph.ascent, 6 + glyph.descent);
        precise.include(bounds.withPreciseParts(bands.stream().map(b ->
                new Expressions.Range(b.left(), b.right(), b.top(), b.bottom()).withPrecisePadding(0))
                .collect(JavaCompat.immutableList())));
        var broad = new Skyline(100, 0, 4);
        broad.include(bounds);
        double right = last.right();
        check(precise.lower(right + .15, right + .2) < broad.lower(right + .15, right + .2),
                "measured skyline leaves room at curved glyph edge");
    }

    private static void measuredHeadSkyline() {
        var guitar = new Scene.Glyph(0xe0a4, 20, 6.5, 1.08, false);
        var percussion = new Scene.Glyph(0xe0a9, 20, 7, 1, false);
        var upper = new Expressions().finish(new java.util.ArrayList<>(List.of(guitar)), 0, 0, 100,
                0, 4, 100, 100, 2, false, 0, true).skyline();
        var lower = new Expressions().finish(new java.util.ArrayList<>(List.of(percussion)), 0, 0, 100,
                7.5, 4, 100, 100, 2, false, 0, true).skyline();
        check(Math.abs(upper.lower(20, 21) - 7.04) < .001
                        && Math.abs(lower.upper(20, 21) - 6.5) < .001,
                "measured staff clearance follows the engraved filled and cross head outlines");
        check(Math.abs(upper.separation(lower) + .54) < .001,
                "independent staff clearance does not include artificial head margin");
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

        // Facing stems leave room within the rule gap. Changing only the
        // native ink clearance should enlarge it only when that room runs out.
        String facing = """
                <museScore><Score><Style><staffDistance>6.5</staffDistance>
                <minVerticalDistance>%s</minVerticalDistance></Style>
                <Staff id="1"><Measure><voice><Chord><StemDirection>down</StemDirection>
                <durationType>quarter</durationType><Note><pitch>60</pitch></Note>
                </Chord></voice></Measure></Staff>
                <Staff id="2"><Measure><voice><Chord><StemDirection>up</StemDirection>
                <durationType>quarter</durationType><Note><pitch>74</pitch></Note>
                </Chord></voice></Measure></Staff></Score></museScore>
                """;
        for (double clearance : new double[]{.5, 1, 2}) {
            var source = nativeScore(facing.formatted(clearance));
            var anchors = Layout.pages(source, source.paper()).get(0).scene().anchors();
            double gap = anchors.get(1).top() - anchors.get(0).top() - 4;
            check(gap == Math.max(6.5, 5.5 + clearance), "independent staff and ink spacing " + gap);
        }
        var upper = new Skyline(100, 0, 4);
        var lower = new Skyline(100, 10, 14);
        check(upper.staffShift(lower, 0, .5) == -4, "written page clearance");
        upper.note(8, 10, 6.5, 0, 4);
        lower.note(8, 10, 7.5, 10, 14);
        check(upper.staffShift(lower, 0, 1) == -3.5, "one-space clearance below the ledger threshold");
        upper.note(8, 10, 7, 0, 4);
        check(upper.staffShift(lower, 0, .5) == -2.5, "third ledger line below upper staff");
        check(upper.staffShift(lower, 0, 3) == -1.5, "preserve larger authored ink clearance");
        upper = new Skyline(100, 0, 4);
        lower.note(8, 10, 7, 10, 14);
        check(upper.staffShift(lower, 0, 1) == -2.5 && upper.staffShift(lower, 1.5, .5) == -4,
                "third ledger line above lower staff and compression floor");
        upper.include(40, 50, 0, 9);
        check(upper.staffShift(lower, 0, 1) == .75, "remote ledger does not push distant text down");
        var fragment = new Skyline(100, 10, 14);
        fragment.note(44, 46, 7, 10, 14);
        lower.merge(fragment);
        check(upper.staffShift(lower, 0, 1) == 1.75, "merged ledger retains local clearance");
        lower.move(1.75);
        check(upper.staffShift(lower, 0, 1) == 0, "clearance accounts for staff movement");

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
            check(Math.abs(a.get(2).top() - a.get(1).top() - (spread ? 10 : 11)) < 1e-8, "brace distance");
            var distances = score.paper().spacing().staves();
            check(distances.gap(score.braced(1, 2), 5) == (spread ? 4 : 2), "staff spread floor");
        }
    }

    private static void groupGeometry() throws Exception {
        var visible = new java.util.BitSet();
        visible.set(0, 5);
        for (int span = 1; span <= 5; span++) {
            var columns = new StaffGroups.Columns(java.util.List.of(new Group(0, span - 1, Join.BRACE)), span);
            var ink = new java.util.ArrayList<Scene.Ink>();
            columns.draw(ink, 5, new double[5], new double[]{4, 15, 26, 37, 48}, visible);
            var brace = (Scene.Bracket) ink.get(0);
            check(brace.width() == new double[]{.36, .905, 1.3, 1.563, 1.563}[span - 1]
                    && Math.abs(5 - brace.x() - .356) < 1e-6, "brace width follows staff count");
            String svg = Svg.render(new Scene(100, 60, ink, java.util.List.of()), new byte[0]);
            check(svg.contains("&#" + 0xe000 + ";") && svg.contains("transform='matrix("), "scalable brace glyph");
        }
        String nativeXml = "<museScore version='%s'><Score>%s<Part><Staff id='1'>"
                + "<bracket type='1' span='2'/><bracket type='0' span='2' col='1'/></Staff><Staff id='2'/></Part>"
                + "<Staff id='1'><Measure><voice/></Measure></Staff><Staff id='2'><Measure><voice/></Measure></Staff>"
                + "</Score></museScore>";
        var legacy = nativeScore(nativeXml.formatted("2.06", "<Style/>")).groups().get(0);
        check(legacy.width() == 1.367 && legacy.gap() == .313, "legacy brace");
        var grouped = nativeScore(nativeXml.formatted("4.70", "<Style><akkoladeBarDistance>0.75</akkoladeBarDistance>"
                + "<bracketWidth>0.6</bracketWidth><bracketDistance>0.9</bracketDistance></Style>"));
        var groups = grouped.groups();
        check(groups.get(0).gap() == .756 && groups.get(1).width() == .6 && groups.get(1).gap() == .9,
                "native group distance and stroke overrides");
        var scene = Layout.engrave(grouped, 100);
        String svg = Svg.render(scene, new byte[0]);
        check(svg.contains("&#" + 0xe003 + ";") && svg.contains("&#" + 0xe004 + ";"), "engraved bracket tips");
        String xml = "<score-partwise><defaults><appearance><line-width type='bracket'>5</line-width></appearance>"
                + "</defaults><part><measure><attributes><staves>2</staves><part-symbol>bracket</part-symbol>"
                + "</attributes></measure></part></score-partwise>";
        var music = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        check(music.groups().get(0).width() == .5, "MusicXML bracket width");
    }

    private static void nativeSections() throws Exception {
        String chord = "<Chord><durationType>whole</durationType><Note><pitch>71</pitch><tpc>19</tpc></Note></Chord>";
        String line = "<LayoutBreak><subtype>line</subtype></LayoutBreak>";
        String section = "<LayoutBreak><subtype>section</subtype>OPTIONS</LayoutBreak>";
        String source = "<museScore version='4.70'><Score><Style><hideInstrumentNameIfOneInstrument>0</hideInstrumentNameIfOneInstrument>"
                + "<enableIndentationOnFirstSystem>1</enableIndentationOnFirstSystem><firstSystemIndentationValue>5</firstSystemIndentationValue>"
                + "<showMeasureNumber>1</showMeasureNumber><showMeasureNumberOne>0</showMeasureNumberOne></Style>"
                + "<Part><Staff id='1'/><Instrument><longName>Piano</longName><shortName>Pno.</shortName></Instrument></Part><Staff id='1'>"
                + "<Measure><voice><TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>" + chord + "</voice>" + section + "</Measure>"
                + "<Measure><voice><KeySig><accidental>2</accidental></KeySig>" + chord + "</voice>" + line + "</Measure>"
                + "<Measure><voice>" + chord + "</voice></Measure></Staff></Score></museScore>";
        for (boolean reset : new boolean[]{true, false}) {
            String options = reset ? "" : "<startWithMeasureOne>0</startWithMeasureOne><startWithLongNames>0</startWithLongNames>";
            var score = nativeScore(source.replace("OPTIONS", options));
            check(score.systemLayout().sections().at(1) && score.staves().get(0).get(1).before().forced(), "section starts a new system");
            check(score.numbering().labels().equals(reset ? List.of("1", "1", "2") : List.of("1", "2", "3")), "section measure-number reset");
            check(score.numbering().measure(1, true).isEmpty() && score.numbering().measure(2, true).equals(reset ? "2" : "3"),
                    "section opening suppresses automatic measure number");
            check(Signatures.Boundary.at(score, 1, true).equals(Signatures.Boundary.EMPTY), "no courtesy before a new section");
            check(Math.abs(Signatures.start(score, 0, 1).width() - Signatures.start(score, 0, 2).width()) < 1e-6,
                    "unchanged time signature is not repeated at the section opening");
            var scene = Layout.engrave(score, 120);
            var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                    .filter(c -> c.role() == Credits.Role.INSTRUMENT).map(Scene.Caption::text).toList();
            check(labels.equals(reset ? List.of("Piano", "Piano", "Pno.") : List.of("Piano", "Pno.", "Pno.")),
                    "section long instrument label selection");
            var staff = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(lineInk -> lineInk.role() == Scene.LineRole.STAFF).toList();
            check(staff.get(0).endX() < 60 && staff.get(5).x() >= Paper.LETTER.left() + 5 - 1e-6, "section final system ragged and next system indented");
            check(Reflow.ALL.apply(score, false).staves().get(0).get(1).before().forced(), "reflow preserves section boundary");
        }
    }

    private static void groupNameDisplays() throws Exception {
        String note = "<note><rest/><duration>4</duration><type>whole</type></note>";
        String measures = "<measure>" + note + "</measure><measure><print new-system='yes'/>" + note + "</measure>";
        String xml = "<score-partwise><part-list>"
                + "<part-group type='start' number='1'><group-name>Unused</group-name><group-name-display><display-text font-weight='bold'>Orchestra</display-text></group-name-display>"
                + "<group-abbreviation>Orch.</group-abbreviation><group-symbol>bracket</group-symbol></part-group>"
                + "<part-group type='start' number='2'><group-name>Strings</group-name><group-abbreviation>Unused</group-abbreviation>"
                + "<group-abbreviation-display><display-text font-style='italic'>Str.</display-text></group-abbreviation-display><group-symbol>bracket</group-symbol></part-group>"
                + "<score-part id='P1'><part-name>Violin</part-name><part-abbreviation>Vln.</part-abbreviation></score-part>"
                + "<score-part id='P2'><part-name>Cello</part-name><part-abbreviation>Vc.</part-abbreviation></score-part>"
                + "<part-group type='stop' number='2'/>"
                + "<score-part id='P3'><part-name>Flute</part-name><part-abbreviation>Fl.</part-abbreviation></score-part>"
                + "<part-group type='stop' number='1'/></part-list>"
                + "<part id='P1'>" + measures + "</part><part id='P2'>" + measures + "</part><part id='P3'>" + measures + "</part></score-partwise>";
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        check(score.names().groupLabels().size() == 2, "read group caption spans from existing staff group parser");
        var scene = Layout.engrave(score, 140);
        var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.INSTRUMENT).toList();
        check(labels.stream().map(Scene.Caption::text).toList().equals(List.of("Violin", "Cello", "Flute", "Strings", "Orchestra",
                "Vln.", "Vc.", "Fl.", "Str.", "Orch.")), "named group columns and abbreviation overrides");
        var inner = labels.get(3);
        var outer = labels.get(4);
        check(outer.x() < inner.x() && inner.x() < labels.get(0).x() && labels.get(0).x() == labels.get(2).x(),
                "nested group labels occupy independent outside columns");
        check(inner.y() > labels.get(0).y() && inner.y() < labels.get(1).y()
                && outer.y() > inner.y() && outer.y() < labels.get(2).y(), "group names center on their staff spans");
        check(outer.content().runs().get(0).style().bold() && labels.get(8).content().runs().get(0).style().italic(),
                "group name/abbreviation display formatting");
        var hidden = MusicXml.read(new ByteArrayInputStream(xml.replace("<group-name-display>", "<group-name-display print-object='no'>")
                .getBytes(StandardCharsets.UTF_8)));
        check(Layout.engrave(hidden, 140).ink().stream().noneMatch(op -> op instanceof Scene.Caption c && c.text().equals("Orchestra")),
                "group display visibility overrides ordinary name");
    }

    private static void partNameDisplays() throws Exception {
        String note = "<note><rest/><duration>4</duration><type>whole</type></note>";
        String xml = "<score-partwise><part-list><score-part id='P1'><part-name print-object='no'>Clarinet</part-name>"
                + "<part-name-display><display-text font-size='12'>Clarinet in B</display-text><accidental-text font-size='8'>flat</accidental-text>"
                + "<display-text font-weight='bold'>&#10;Solo</display-text></part-name-display>"
                + "<part-abbreviation>Cl.</part-abbreviation><part-abbreviation-display><display-text>Cl.</display-text></part-abbreviation-display>"
                + "</score-part></part-list><part id='P1'><measure>" + note + "</measure>"
                + "<measure><print><part-abbreviation-display><display-text font-weight='bold' color='#006699'>A.</display-text></part-abbreviation-display></print>"
                + note + "</measure><measure><print new-system='yes'/>" + note + "</measure>"
                + "<measure><print new-system='yes'><part-abbreviation-display print-object='no'/></print>" + note + "</measure>"
                + "<measure><print new-system='yes'/>" + note + "</measure>"
                + "<measure><print new-system='yes'><part-abbreviation-display><display-text>B.</display-text></part-abbreviation-display></print>"
                + note + "</measure></part></score-partwise>";
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        check(score.names().hasLabel(0) && score.names().hasLabel(2) && !score.names().hasLabel(3)
                && !score.names().hasLabel(4) && score.names().hasLabel(5), "formatted part name visibility timeline");
        var scene = Layout.engrave(score, 120);
        var labels = Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.INSTRUMENT).toList();
        check(labels.stream().map(Scene.Caption::text).toList().equals(List.of("Clarinet in B\u266d", "Solo", "A.", "B.")),
                "formatted part names, multiline display and mid-system abbreviation changes");
        check(labels.get(0).content().runs().size() == 2 && labels.get(0).content().runs().get(1).style().size() < labels.get(0).size()
                && labels.get(1).content().runs().get(0).style().bold(), "formatted name runs retain sizes/weight");
        check(labels.get(2).content().runs().get(0).style().argb() == 0xff006699,
                "new system abbreviation retains authored color");
        check(labels.get(0).y() < labels.get(1).y() && labels.get(0).x() == labels.get(1).x(), "multiline instrument label alignment");
    }

    private static void partNameGeometry() throws Exception {
        String note = "<voice><Chord><durationType>whole</durationType><Note><pitch>71</pitch><tpc>19</tpc></Note></Chord></voice>";
        String nativeSource = "<museScore version='4.70'><Score><Style><enableIndentationOnFirstSystem>1</enableIndentationOnFirstSystem>"
                + "<firstSystemIndentationValue>12</firstSystemIndentationValue><hideInstrumentNameIfOneInstrument>0</hideInstrumentNameIfOneInstrument>"
                + "<instrumentNameOffset>2</instrumentNameOffset><longInstrumentFontSize>12</longInstrumentFontSize>"
                + "<longInstrumentFontStyle>1</longInstrumentFontStyle><shortInstrumentFontSize>8</shortInstrumentFontSize></Style>"
                + "<Part><Staff id='1'/><Instrument><longName>I</longName><shortName>I</shortName></Instrument></Part>"
                + "<Staff id='1'><Measure>" + note + "<LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>"
                + "<Measure>" + note + "</Measure></Staff></Score></museScore>";
        var nativeScore = nativeScore(nativeSource);
        var page = Layout.pages(nativeScore, nativeScore.paper()).get(0).scene();
        var lines = Scene.leaves(page.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .filter(line -> line.role() == Scene.LineRole.STAFF).toList();
        check(Math.abs(lines.get(0).x() - nativeScore.paper().left() - 12) < 1e-6,
                "first system indentation is a minimum, beyond the part name");
        var labels = Scene.leaves(page.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.INSTRUMENT).toList();
        check(labels.size() == 2 && Math.abs(labels.get(0).size() - 2.4) < 1e-6 && Math.abs(labels.get(1).size() - 1.6) < 1e-6
                && labels.get(0).content().runs().get(0).style().bold(), "native instrument name fonts and scale");
        check(Math.abs(lines.get(0).x() - labels.get(0).x() - 2) < 1e-6, "native instrument name offset");

        String xmlNote = "<note><rest/><duration>4</duration><type>whole</type></note>";
        String xml = "<score-partwise><part-list><score-part id='P1'><part-name print-object='no'>Violin</part-name>"
                + "</score-part></part-list><part id='P1'><measure>" + xmlNote + "</measure>"
                + "<measure><print new-system='yes'/>" + xmlNote + "</measure></part></score-partwise>";
        var hidden = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        check(hidden.horizontalStyle().firstSystemIndent() == 5, "hidden XML label retains conventional first-system indent");
        var explicit = MusicXml.read(new ByteArrayInputStream(xml.replace("<measure>",
                "<measure><print><system-layout><system-margins><left-margin>30</left-margin></system-margins></system-layout></print>")
                .getBytes(StandardCharsets.UTF_8)));
        check(explicit.horizontalStyle().firstSystemIndent() == 0 && explicit.systemLayout().at(0).left() == 3,
                "explicit XML first system margin takes precedence");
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
        check(openingRules(layout.ink()) == 1, "inter-staff barlines preserve the ensemble start rule");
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

    private static void legacyXmlStaffSpacing() throws Exception {
        String note = "<note><rest/><duration>4</duration><type>whole</type><staff>%d</staff></note>";
        String reset = "<backup><duration>4</duration></backup>";
        String body = String.format(note, 1) + reset + String.format(note, 2) + reset + String.format(note, 3);
        String source = "<score-partwise><part><measure number='1'>"
                + "<print staff-spacing='120'><staff-layout number='2'><staff-distance>100</staff-distance></staff-layout></print>"
                + "<attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time><staves>3</staves></attributes>"
                + body + "</measure><measure number='2'><print new-system='yes'/>" + body + "</measure></part>"
                + "<part><measure number='1'><attributes><divisions>1</divisions></attributes>" + String.format(note, 1)
                + "</measure><measure number='2'>" + String.format(note, 1) + "</measure></part></score-partwise>";
        var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var layout = score.systemLayout();
        check(layout.staffGap(0, 1) == 10 && layout.staffGap(0, 2) == 12 && layout.staffGap(0, 3) == null,
                "legacy XML spacing excludes the following part and yields to explicit staff distance");
        check(layout.staffGap(1, 1) == null && layout.staffGap(1, 2) == null, "legacy XML spacing is system-local");
        var tops = Layout.prepare(score, score.paper()).scene().anchors().stream().filter(a -> a.bar() == 0)
                .map(Scene.Anchor::top).distinct().toList();
        check(tops.get(1) - tops.get(0) == 14 && tops.get(2) - tops.get(1) == 16, "legacy XML spacing in layout");
    }

    private static void outerStaffSpacers() throws Exception {
        String chord = "<voice><Chord><durationType>whole</durationType><Note><pitch>71</pitch><tpc>19</tpc></Note></Chord></voice>";
        String line = "<LayoutBreak><subtype>line</subtype></LayoutBreak>";
        String base = "<museScore version='4.00'><Score><Style><enableVerticalSpread>0</enableVerticalSpread>"
                + "<minSystemDistance>8</minSystemDistance><maxSystemDistance>8</maxSystemDistance></Style>"
                + "<Staff id='1'>" + "<Measure>FIRST" + chord + line + "</Measure>"
                + "<Measure>SECOND" + chord + line + "</Measure><Measure>" + chord + "</Measure></Staff></Score></museScore>";
        for (String spacer : new String[]{"vspacerUp", "vspacerDown", "vspacerFixed"}) {
            for (int index = 0; index < 2; index++) {
                String control = "<" + spacer + ">30</" + spacer + ">";
                var score = nativeScore(base.replace("FIRST", index == 0 ? control : "")
                        .replace("SECOND", index == 1 ? control : ""));
                check(Regression.verifyPages(score) == 1, "outer spacer page ink clearance");
                var pages = Layout.pages(score, score.paper());
                var tops = pages.get(0).scene().anchors().stream().map(Scene.Anchor::top).distinct().toList();
                check(pages.size() == 1 && tops.size() == 3, "outer spacer stays on source page");
                double topSpace = spacer.equals("vspacerUp") && index == 0 ? 30 : 7;
                int expanded = spacer.equals("vspacerUp") ? index - 1 : index;
                check(Math.abs(tops.get(0) - score.paper().top() - topSpace) < 1e-6, "outer spacer top");
                for (int i = 0; i < 2; i++)
                    check(Math.abs(tops.get(i + 1) - tops.get(i) - 4 - (expanded == i ? 30 : 8)) < 1e-6,
                            "outer spacer rule distance " + spacer);
            }
        }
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
        String page = bar.replace(">line<", ">page<");
        var fitting = Main.applyStaves(nativeScore("<museScore><Score><Staff id='1'>"
                + bar.formatted(rest) + page.formatted(rest) + bar.formatted(rest)
                + "</Staff><Staff id='2'>" + bar.formatted(note) + page.formatted(note) + bar.formatted(note)
                + "</Staff></Score></museScore>"), "--staves=fit");
        var tight = new Paper(100, 42, 4, 4, 4, 4, 1.75);
        var fitted = Layout.prepare(fitting, tight);
        check(fitted.boxes().stream().map(Pagination.SystemBox::visibleStaves).toList()
                .equals(java.util.List.of(2, 1, 2)), "only collapse rests on an overfull written page");
        check(fitted.pages().size() == 2 && fitted.scene().anchors().size() == 6, "fit without losing rest anchors");
        check(Layout.prepare(fitting, Paper.A4).boxes().stream().allMatch(row -> row.visibleStaves() == 2),
                "leave roomy pages intact");
        check(Layout.prepare(full.withStaffVisibility(StaffVisibility.FIT), tight).boxes().stream()
                .allMatch(row -> row.visibleStaves() == 2), "automatic turns alone never collapse empty staves");
        var piano = new Score(fitting.staves(), java.util.List.of(new Group(0, 1, Join.BRACE)), java.util.Set.of(),
                tight, fitting.form(), fitting.credits(), fitting.numbering(), fitting.names(), StaffVisibility.FIT);
        check(Layout.prepare(piano, tight).boxes().stream().allMatch(row -> row.visibleStaves() == 2),
                "keep both hands of a braced grand staff");
        var reduced = Layout.prepare(compact, compact.paper());
        check(reduced.boxes().stream().allMatch(row -> row.visibleStaves() == 1)
                && reduced.scene().anchors().size() == 6, "hide silent staves including opening");
        check(compact.staves().equals(score.staves()) && score.withStaffVisibility(StaffVisibility.KEEP_FIRST_SYSTEM) == score,
                "changing the layout policy preserves the source score");
        for (var row : layout.boxes()) {
            var ops = layout.scene().ink().subList(row.firstInk(), row.endInk());
            check(openingRules(ops) == (row.visibleStaves() > 1 ? 1 : 0), "use the visible system size");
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

    private static void exportedEmptyStaffVisibility() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        String rest = "<note><rest measure='yes'/><duration>4</duration><type>whole</type></note>";
        String first = "<measure number='1'><attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>%s</measure>";
        String system = "<measure number='%d'><print new-system='yes'/>%s%s</measure>";
        String upper = first.formatted(note) + system.formatted(2, "", note) + system.formatted(3, "", note)
                + system.formatted(4, "", note);
        String source = "<score-partwise version='4.0'><identification><encoding><software>%s</software></encoding></identification>"
                + "<part-list><score-part id='P1'><part-name>One</part-name></score-part><score-part id='P2'><part-name>Two</part-name></score-part></part-list>"
                + "<part id='P1'>" + upper + "</part><part id='P2'>%s</part></score-partwise>";
        String implicit = "<attributes><staff-details print-object='no'/></attributes>";
        String cutaway = "<attributes><staff-details print-object='no' print-spacing='yes'/></attributes>";
        String lower = first.formatted(rest) + system.formatted(2, "", note) + system.formatted(3, implicit, rest)
                + system.formatted(4, "", note);
        Score score = MusicXml.read(new ByteArrayInputStream(source.formatted("MuseScore Studio 4.7.5", lower)
                .getBytes(StandardCharsets.UTF_8)));
        check(score.visibility() == StaffVisibility.HIDE_EMPTY, "recover exported empty-staff policy");
        var layout = Layout.prepare(score, score.paper());
        check(layout.boxes().stream().map(Pagination.SystemBox::visibleStaves).toList().equals(List.of(1, 2, 1, 2)),
                "unmarked first empty system stays collapsed and active staves return");
        check(layout.scene().anchors().size() == 8, "all hidden-rest and returning-note anchors remain available");
        for (String xml : List.of(source.formatted("Another editor", lower),
                source.formatted("MuseScore Studio 4.7.5", lower.replace(implicit, cutaway)),
                source.formatted("MuseScore Studio 4.7.5", lower.replace(system.formatted(3, implicit, rest), system.formatted(3, implicit, note))))) {
            Score authored = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            check(authored.visibility() == StaffVisibility.AUTHORED
                            && authored.systemLayout().display(1, 3, 4) == SystemLayout.StaffDisplay.CUTAWAY,
                    "preserve persistent intentional cutaways and hidden active staff");
        }
        String mixed = lower.replace(system.formatted(2, "", note), system.formatted(2,
                "<attributes><staff-details print-object='yes'/></attributes>", note));
        Score mixedScore = MusicXml.read(new ByteArrayInputStream(source.formatted("MuseScore Studio 4.7.5", mixed)
                .getBytes(StandardCharsets.UTF_8)));
        check(mixedScore.visibility() == StaffVisibility.AUTHORED
                        && mixedScore.systemLayout().display(1, 2, 3) == SystemLayout.StaffDisplay.HIDE
                        && mixedScore.systemLayout().display(1, 3, 4) == SystemLayout.StaffDisplay.SHOW,
                "local empty-system hint stays scoped when explicit visibility also exists");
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
            check(openingRules(layout.scene().ink().subList(system.firstInk(), system.endInk())) == (i == 2 ? 2 : 1),
                    "cutaway splits the rule, collapsed staves do not");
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

    private static void nativeStaffProfiles() throws Exception {
        String opening = """
                <museScore version="4.70"><Score><Part><Staff id="1">
                <StaffType group="pitched"><lines>5</lines></StaffType><defaultClef>G</defaultClef>
                </Staff></Part><Staff id="1">
                """;
        String end = "</Staff></Score></museScore>";
        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>";
        String measure = "<Measure>%s<voice>%s" + chord + "</voice></Measure>";
        String profile = "<StaffTypeChange><StaffType group='pitched'>%s</StaffType></StaffTypeChange>";
        String first = measure.formatted("", "");
        String shape = profile.formatted("<lines>3</lines><noteheadScheme>shape-4</noteheadScheme>");
        Score changed = nativeScore(opening + first + measure.formatted(shape, "") + end);
        var scene = Layout.engrave(changed, 120);
        var lines = scene.ink().stream().filter(i -> i instanceof Scene.Line l && l.role() == Scene.LineRole.STAFF)
                .map(Scene.Line.class::cast).toList();
        check(lines.size() == 8 && lines.get(4).endX() == lines.get(5).x()
                && scene.anchors().get(0).top() == scene.anchors().get(1).top(), "native staff profile changes rules in one system");
        check(changed.staves().get(0).get(0).events().get(0).style().head() == Notehead.NORMAL
                && changed.staves().get(0).get(1).events().get(0).style().head() != Notehead.NORMAL,
                "native staff type notehead scheme changes");
        String hidden = profile.formatted("<invisible>1</invisible><clef>0</clef><keysig>0</keysig><timesig>0</timesig>");
        String signs = """
                <Clef><concertClefType>F</concertClefType><transposingClefType>F</transposingClefType></Clef>
                <KeySig><concertKey>2</concertKey></KeySig><TimeSig><sigN>3</sigN><sigD>4</sigD></TimeSig>
                """;
        String reset = profile.formatted("");
        String authored = opening + first + measure.formatted(hidden, signs) + measure.formatted(reset, "") + end;
        Score restored = nativeScore(authored);
        var bars = restored.staves().get(0);
        check(bars.get(1).opening().clef().hidden() && bars.get(1).opening().key().hidden()
                && bars.get(1).opening().meter().hidden(), "profile hides the underlying written signatures");
        check(bars.get(2).opening().clef().glyph() == 0xe062 && !bars.get(2).opening().clef().hidden()
                && bars.get(2).opening().fifths() == 2 && !bars.get(2).opening().key().hidden()
                && bars.get(2).opening().meter().beats() == 3 && !bars.get(2).opening().meter().hidden(),
                "restoring the profile reveals the authored signatures and their intervening changes");
        var rules = Layout.engrave(restored, 120).ink().stream().filter(i -> i instanceof Scene.Line l
                && l.role() == Scene.LineRole.STAFF).map(Scene.Line.class::cast).toList();
        check(rules.size() == 10 && rules.get(4).endX() < rules.get(5).x(), "invisible rule segment retains music");
        var explicitlyHidden = nativeScore(authored.replace("<Clef>", "<Clef><visible>0</visible>"));
        check(explicitlyHidden.staves().get(0).get(2).opening().clef().hidden(), "explicitly hidden clef remains hidden");
    }

    private static void nativeProfileBarlines() throws Exception {
        String head = """
                <museScore version="4.70"><Score><Part><Staff id="1">
                <StaffType group="pitched"><barlines>%d</barlines></StaffType></Staff></Part><Staff id="1">
                """;
        String note = "<voice><Chord><durationType>whole</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord></voice>";
        String profile = "<StaffTypeChange><StaffType group='pitched'><barlines>%d</barlines></StaffType></StaffTypeChange>";
        for (int initial : List.of(0, 1)) {
            String first = "<Measure>" + note + "</Measure>";
            String second = "<Measure>" + profile.formatted(1 - initial) + note + "</Measure>";
            String last = "<Measure>" + profile.formatted(initial) + note + "</Measure>";
            String source = head.formatted(initial) + first + second + last + "</Staff></Score></museScore>";
            Score score = nativeScore(source);
            var scene = Layout.engrave(score, 120);
            var rules = scene.ink().stream().filter(i -> i instanceof Scene.Line l && l.role() == Scene.LineRole.PLAIN
                    && l.x() == l.endX() && Math.abs(l.endY() - l.y()) == 4).toList();
            check(rules.size() == (initial == 0 ? 1 : 3), "native profile toggles each closing barline");
            String repeated = head.formatted(initial) + first.replace("</Measure>", "<endRepeat>2</endRepeat></Measure>")
                    + second.replace("<Measure>", "<Measure><startRepeat/>") + last + "</Staff></Score></museScore>";
            var repeat = Layout.engrave(nativeScore(repeated), 120);
            long dots = repeat.ink().stream().filter(i -> i instanceof Scene.Glyph g && g.code() == 0xe044).count();
            check(dots == (initial == 0 ? 2 : 4), "opening repeat survives while prior profile suppresses its closing partner");
        }
    }

    private static void pitchedRuleDistances() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Part><Staff id="1">
                <StaffType group="pitched"><lines>%d</lines><lineDistance>%s</lineDistance></StaffType>
                </Staff></Part><Staff id="1"><Measure><voice>
                  <KeySig><concertKey>2</concertKey></KeySig><TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>
                  <Chord><durationType>quarter</durationType><dots>1</dots><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>
                  <Chord><durationType>quarter</durationType><dots>1</dots><Note><pitch>64</pitch><tpc>18</tpc></Note></Chord>
                  <Chord><durationType>quarter</durationType><Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>
                </voice></Measure><Measure>%s<voice><Rest><durationType>measure</durationType><duration>4/4</duration></Rest></voice></Measure>
                </Staff></Score></museScore>
                """;
        for (int lines : List.of(3, 4, 5)) for (double distance : List.of(.75, 1.2, 1.5, 2.0)) {
            Score score = nativeScore(source.formatted(lines, distance, ""));
            var bars = score.staves().get(0);
            check(bars.get(0).pitchedSpacing() == distance && bars.get(0).height() == (lines - 1) * distance,
                    "Native pitched rule distance is retained independently of glyph magnification");
            check(Reflow.ALL.apply(score, true).staves().get(0).get(0).pitchedSpacing() == distance,
                    "Reflow preserves authored pitched rule distance");
            var scene = Layout.engrave(score, 100);
            var notes = scene.anchors().stream().filter(a -> a.bar() == 0).toList();
            for (int i = 0; i < notes.size(); i++)
                check(Math.abs(notes.get(i).y() - notes.get(i).top() - (5 - i) * distance) < .001,
                        "Native pitch slots scale from the virtual five-line staff");
            double top = notes.get(0).top();
            var rules = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(l -> l.role() == Scene.LineRole.STAFF).toList();
            check(rules.size() == lines, "Native authored number of staff rules");
            for (int i = 0; i < lines; i++)
                check(Math.abs(rules.get(i).y() - top - i * distance) < .001, "Native staff rules use the authored spacing");
            var glyphs = Scene.leaves(scene.ink()).filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast).toList();
            var clef = glyphs.stream().filter(g -> g.code() == 0xe050).findFirst().orElseThrow();
            var keys = glyphs.stream().filter(g -> g.code() == 0xe262).toList();
            var dots = glyphs.stream().filter(g -> g.code() == 0xe1e7).toList();
            check(Math.abs(clef.y() - top - 3 * distance) < .001 && clef.scale() == 1,
                    "Clef anchor scales while its glyph stays the normal physical size");
            check(keys.size() == 2 && Math.abs(keys.get(1).y() - top - 1.5 * distance) < .001,
                    "Key signature anchors follow the pitched staff grid");
            check(dots.size() == 2 && Math.abs(dots.get(0).y() - top - 4.5 * distance) < .001
                    && Math.abs(dots.get(1).y() - top - 3.5 * distance) < .001,
                    "Dotted heads on rules move their dots to the scaled space above");
            var rest = scene.anchors().stream().filter(a -> a.bar() == 1).findFirst().orElseThrow();
            double restRow = (Math.ceil((lines - 1) / 2.0) - 1) * distance;
            check(Math.abs(rest.y() - rest.top() - Math.max(0, restRow)) < .001,
                    "Whole rest hangs from the correct authored rule");
            var ledgers = Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                    .filter(l -> l.role() == Scene.LineRole.LEDGER).toList();
            check(ledgers.stream().anyMatch(l -> Math.abs(l.y() - top - 5 * distance) < .001)
                    && ledgers.stream().allMatch(l -> Math.abs((l.y() - top) / distance - Math.rint((l.y() - top) / distance)) < .001),
                    "Ledger rules remain on the same scaled pitch grid");
        }
        String change = "<StaffTypeChange><StaffType group='pitched'><lines>5</lines><lineDistance>1.5</lineDistance>"
                + "</StaffType></StaffTypeChange>";
        var changed = nativeScore(source.formatted(5, .75, change));
        var bars = changed.staves().get(0);
        check(bars.get(0).pitchedSpacing() == .75 && bars.get(1).pitchedSpacing() == 1.5,
                "Pitched spacing follows measure-local native staff type changes");
        var changedScene = Layout.engrave(changed, 100);
        var rest = changedScene.anchors().stream().filter(a -> a.bar() == 1).findFirst().orElseThrow();
        check(Math.abs(rest.y() - rest.top() - 1.5) < .001, "Local staff profile controls following rest geometry");
    }

    private static void pitchedStaffLines() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        String measure = "<measure><attributes><staff-details><staff-lines>%d</staff-lines></staff-details></attributes>"
                + note + "</measure>";
        String nativeXml = """
                <museScore><Score><Part><Staff id="1"><StaffType group="pitched"><lines>%d</lines></StaffType></Staff></Part>
                <Staff id="1"><Measure><voice><Chord><durationType>whole</durationType>
                <Note><pitch>67</pitch><tpc>15</tpc></Note></Chord></voice></Measure></Staff></Score></museScore>
                """;
        for (int n = 1; n <= 7; n++) {
            for (var score : List.of(parse(measure.formatted(n)), nativeScore(nativeXml.formatted(n)))) {
                var scene = Layout.engrave(score, 100);
                var head = scene.anchors().get(0);
                var rules = scene.ink().stream().filter(x -> x instanceof Scene.Line l && l.thickness() == .11).toList();
                check(rules.size() == n && Math.abs(head.y() - ((Scene.Line) rules.get(0)).y() - 3) < 1e-6,
                        "treble note measured from the first written staff line");
                check(scene.ink().stream().filter(x -> x instanceof Scene.Line l && l.y() == l.endY()
                        && l.thickness() == .16).count() == Math.max(0, 4 - n), "ledgers below the last written rule");
            }
        }
        var keyed = Layout.engrave(parse(measure.formatted(1).replace("<attributes>",
                "<attributes><key><fifths>7</fifths></key>")), 100);
        check(keyed.ink().stream().filter(x -> x instanceof Scene.Line l && l.y() == l.endY()
                && l.thickness() == .16).count() == 9, "key and note ledgers on a single line");
        var change = Layout.engrave(parse(measure.formatted(3) + "<measure>" + note + "</measure>"
                + measure.formatted(5)), 180);
        check(change.anchors().get(0).top() == change.anchors().get(1).top()
                && change.anchors().get(1).top() < change.anchors().get(2).top(), "staff line inheritance and change");
    }

    private static void impliedStaffSizes() throws Exception {
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        String xml = """
                <measure><attributes><staff-details><staff-type>%s</staff-type>%s</staff-details></attributes>%s</measure>
                <measure><attributes><staff-details><staff-lines>5</staff-lines></staff-details></attributes>%s</measure>
                <measure><attributes><staff-details><staff-type>regular</staff-type></staff-details></attributes>%s</measure>
                """;
        for (String type : List.of("regular", "alternate", "cue", "ossia", "editorial")) {
            boolean reduced = !(type.equals("regular") || type.equals("alternate"));
            for (boolean explicit : List.of(false, true)) {
                String size = explicit ? "<staff-size>83</staff-size>" : "";
                var score = parse(xml.formatted(type, size, note, note, note));
                var anchors = Layout.engrave(score, 120).anchors();
                double expected = explicit ? .83 : reduced ? .7 : 1;
                check(anchors.stream().map(Scene.Anchor::staffScale).toList().equals(List.of(expected, expected, 1.0)),
                        "staff type, explicit size, inheritance and restoration");
            }
        }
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
                check(a.x() == c.x() && c.staffScale() == factor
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
}
