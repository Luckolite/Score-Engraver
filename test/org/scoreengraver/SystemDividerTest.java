package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.TestScores.*;

final class SystemDividerTest {
    static void run() throws Exception {
        nativeDividers();
        xmlDividers();
    }

    private static List<Scene.Glyph> dividers(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .filter(glyph -> glyph.code() >= 0xe007 && glyph.code() <= 0xe009).toList();
    }

    private static List<Scene.Line> staffRules(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Scene.Line.class::isInstance).map(Scene.Line.class::cast)
                .filter(line -> line.role() == Scene.LineRole.STAFF).sorted(java.util.Comparator.comparingDouble(Scene.Line::y)).toList();
    }

    private static Score nativeScoreWithDividers(String style, boolean pageBreak) throws Exception {
        var measures = new StringBuilder();
        String chord = "<voice><Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord></voice>";
        for (int i = 0; i < 8; i++) {
            measures.append("<Measure>").append(chord);
            if (i == 1 || i == 3 || i == 5) measures.append("<LayoutBreak><subtype>")
                    .append(i == 3 && pageBreak ? "page" : "line").append("</subtype></LayoutBreak>");
            measures.append("</Measure>");
        }
        return nativeScore("<museScore version='4.70'><Score><Style><dividerLeft>1</dividerLeft><dividerRight>1</dividerRight>"
                + style + "</Style><Staff>" + measures + "</Staff></Score></museScore>");
    }

    private static void nativeDividers() throws Exception {
        String custom = """
                <dividerLeftSym>systemDividerLong</dividerLeftSym><dividerRightSym>systemDividerExtraLong</dividerRightSym>
                <dividerLeftSize>1.5</dividerLeftSize><dividerRightSize>0.75</dividerRightSize>
                <dividerLeftX>2</dividerLeftX><dividerLeftY>-1</dividerLeftY><dividerRightX>-2</dividerRightX><dividerRightY>1</dividerRightY>
                """;
        var score = nativeScoreWithDividers(custom, false);
        var page = Layout.pages(score, score.paper()).get(0).scene();
        var items = dividers(page);
        check(items.size() == 6, "native dividers between four systems");
        var first = items.get(0);
        var second = items.get(1);
        check(first.code() == 0xe008 && first.scale() == 1.5 && second.code() == 0xe009 && second.scale() == .75,
                "native divider symbols and scale");
        var rules = staffRules(page);
        double center = (rules.get(4).y() + rules.get(5).y()) / 2;
        check(Math.abs(first.x() + 6.252 * .75 - rules.get(5).x() - 2) < 1e-6
                        && Math.abs(first.y() - (4.2 - .24) * .75 - center + 1) < 1e-6,
                "native left divider barline alignment and offsets");
        check(Math.abs(second.y() - (4.244 - .28) * .375 - center - 1) < 1e-6,
                "native right divider vertical offset");
        score = nativeScoreWithDividers(
                "<dividerLeftAlignToSystemBarline>0</dividerLeftAlignToSystemBarline>"
                        + "<dividerRightAlignToSystemBarline>0</dividerRightAlignToSystemBarline>", true);
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 2 && pages.stream().allMatch(p -> dividers(p.scene()).size() == 2),
                "never draw a divider across a page break");
        items = dividers(pages.get(0).scene());
        check(Math.abs(items.get(0).x() - score.paper().left()) < 1e-6
                        && Math.abs(items.get(1).x() + 4.232 - score.paper().width() + score.paper().right()) < 1e-6,
                "native page-margin alignment");
    }

    private static void xmlDividers() throws Exception {
        String defaults = """
                <defaults><system-layout><system-dividers><left-divider print-object="yes"/>
                <right-divider print-object="yes"/></system-dividers></system-layout></defaults>
                """;
        String rightOnly = """
                <print new-system="yes"><system-layout><system-dividers><left-divider print-object="no"/>
                <right-divider print-object="yes"/></system-dividers></system-layout></print>
                """;
        String custom = """
                <print new-system="yes"><system-layout><system-dividers>
                  <left-divider print-object="yes" default-x="10" relative-x="5" default-y="30" relative-y="-5"
                    font-size="40" color="#ff0000" halign="left" valign="baseline"/>
                  <right-divider print-object="no"/></system-dividers></system-layout></print>
                """;
        String note = "<note><rest/><duration>4</duration><type>whole</type></note>";
        String xml = "<score-partwise>" + defaults + "<part><measure><attributes><divisions>1</divisions>"
                + "<time><beats>4</beats><beat-type>4</beat-type></time></attributes>" + note + "</measure><measure>"
                + rightOnly + note + "</measure><measure>" + custom + note
                + "</measure><measure><print new-system='yes'/>" + note + "</measure></part></score-partwise>";
        var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var items = dividers(scene);
        check(items.size() == 4, "XML system-specific divider visibility restores the default on the next system");
        var red = items.stream().filter(g -> g.argb() == 0xffff0000).findFirst().orElseThrow();
        check(Math.abs(red.scale() - 40 * 25.4 / (72 * 4 * score.paper().spaceMm())) < 1e-6,
                "XML divider font-size in points");
        var rules = staffRules(scene);
        check(Math.abs(red.x() - score.paper().left() - 1.5) < 1e-6
                        && Math.abs(red.y() - rules.get(10).y() + 2.5) < 1e-6,
                "XML global divider coordinates, alignment and color");
    }
}
