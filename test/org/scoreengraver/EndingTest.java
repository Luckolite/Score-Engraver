package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class EndingTest {
    static void run() throws Exception {
        String note = "<note><rest/><duration>4</duration><type>whole</type></note>";
        String bars = "<measure><barline location='left'><ending number='1' type='start' %s/></barline>"
                + note + "</measure><measure>" + note + "<barline><ending number='1' %s/></barline></measure>";
        String plain = bars.formatted("", "type='stop'");
        var form = parse(plain).form();
        var first = segment(form, 0, 1);
        var last = segment(form, 1, 2);
        check(first.size() == 3 && last.size() == 2, "one hook per system with no repeated label");
        var line = (Line) first.get(0);
        var label = (Label) first.get(2);
        check(line.thickness() == .11 && near(((Line) first.get(1)).endY() - line.y(), 2.2)
                && near(((Line) last.get(1)).endY() - line.y(), 2.2), "ending rule and hook heights");
        check(label.value().equals("1.") && near(label.x() - line.x(), .6)
                && near(label.y() - line.y(), 2.2), "ending label baseline");
        check(segment(parse(bars.formatted("", "type='discontinue'")).form(), 1, 2).size() == 1,
                "discontinued ending has no closing hook");
        String hidden = bars.formatted("print-object='no'", "type='stop'");
        check(parse(hidden).form().endings().isEmpty(), "hidden ending");
        var score = read("<defaults><appearance><line-width type='ending'>2</line-width></appearance></defaults>"
                + "<part>" + hidden + "</part><part>" + bars.formatted("text-x='14' text-y='-16' end-length='33'",
                        "type='stop' end-length='25'") + "</part>");
        var custom = segment(score.form(), 0, 2);
        var rule = (Line) custom.get(0);
        var text = (Label) custom.get(2);
        check(rule.thickness() == .2 && near(((Line) custom.get(1)).endY() - rule.y(), 3.3)
                && near(((Line) custom.get(3)).endY() - rule.y(), 2.5), "visible part supplies independent jogs");
        check(near(text.x() - rule.x(), 1.4) && near(text.y() - rule.y(), 1.6), "MusicXML ending text offsets");

        var localSkyline = new Skyline(60, 0, 4);
        localSkyline.include(45, 58, -10, 0);
        var boundaries = new Barlines(form, 0, 2, 0, false);
        boundaries.set(2, 40, Signatures.Boundary.EMPTY);
        var localInk = new ArrayList<Ink>();
        check(boundaries.endings(localInk, localSkyline, -10) == -10
                && near(((Line) localInk.get(0)).y(), -3.3), "distant high mark leaves bracket near the staff");
        localSkyline.include(9, 15, -12, 0);
        check(boundaries.endings(new ArrayList<>(), localSkyline, -12) < -14, "local ink lifts the bracket");

        String nativeXml = "<museScore version='4.70'><Score><Style><voltaLineWidth>0.21</voltaLineWidth>"
                + "<voltaLineStyle>dashed</voltaLineStyle><voltaHook>3</voltaHook><voltaOffset x='1.2' y='2.9'/>"
                + "</Style><Staff id='1'><Measure><voice><Spanner type='Volta'><Volta><beginText>First</beginText>"
                + "<endHookType>1</endHookType>%s</Volta><next><location><measures>1</measures></location></next>"
                + "</Spanner><Rest><durationType>measure</durationType></Rest></voice></Measure></Staff></Score></museScore>";
        var style = nativeScore(nativeXml.formatted("")).form().endings().get(0).style();
        check(!style.stroke().solid() && style.width() == .21 && style.startHook() == 3 && style.endHook() == 3
                && style.textX() == 1.2 && style.textY() == 2.9, "native volta defaults");
        var local = nativeScore(nativeXml.formatted("<beginHookType>0</beginHookType><lineWidth>0.19</lineWidth>"
                + "<endHookHeight>2.7</endHookHeight>"));
        var overridden = segment(local.form(), 0, 1);
        check(overridden.size() == 3 && ((Line) overridden.get(0)).thickness() == .19
                && near(((Line) overridden.get(2)).endY() - ((Line) overridden.get(0)).y(), 2.7),
                "local volta settings override the style");
        check(nativeScore(nativeXml.formatted("<visible>0</visible>")).form().endings().isEmpty(), "hidden volta");
    }

    private static Score read(String xml) throws Exception {
        return MusicXml.read(new ByteArrayInputStream(("<score-partwise>" + xml + "</score-partwise>")
                .getBytes(StandardCharsets.UTF_8)));
    }

    private static List<Ink> segment(Form form, int first, int end) {
        var bars = new Barlines(form, first, end, 0, false);
        for (int i = first + 1; i <= end; i++) bars.set(i, 20 * (i - first), Signatures.Boundary.EMPTY);
        var ink = new ArrayList<Ink>();
        bars.endings(ink, new Skyline(50, 0, 4), 0);
        return ink;
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < .0001; }
}
