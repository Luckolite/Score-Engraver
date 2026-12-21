package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.check;

/** Native horizontal frame captions use authored music-font sizes and optical clearance. */
final class NativeHorizontalTextTest {
    private static final String NOTE = "<Measure><voice><Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc>"
            + "</Note></Chord></voice></Measure>";

    static void run() throws Exception {
        var normal = score(1.75, false, 20, 10, 0);
        var large = score(1.75, false, 20, 20, 0);
        var a = caption(normal);
        var b = caption(large);
        check(a.content().hasCreditMusic() && a.content().hasScript(), "native HBox retains script and canonical music symbol");
        near(glyph(a).fontSize(), 10 * 25.4 / (72 * 1.75) * .8, "native frame musical point size");
        near(glyph(b).fontSize(), 2 * glyph(a).fontSize(), "native HBox larger musical glyph stays physical");
        check(glyph(caption(score(1.75, false, 20, 10, 30))).fontSize() > glyph(b).fontSize(), "native local musical size overrides frame style");
        var page = page(large);
        var bounds = NativeFrameMetrics.richBounds(b.content(), b.size());
        near(b.y() - bounds.rise(), page.anchors().get(0).top(), "native HBox glyph top follows the staff top");
        check(b.y() + bounds.drop() > page.anchors().get(0).top() + 4, "oversized native glyph stays full-size beyond staff height");
        var prepared = Layout.prepare(large, large.paper());
        var continuous = prepared.scene().ink().stream().filter(Caption.class::isInstance).map(Caption.class::cast)
                .filter(c -> c.content().hasCreditMusic()).findFirst().orElseThrow();
        var optical = NativeFrameMetrics.richBounds(continuous.content(), continuous.size());
        check(prepared.boxes().get(0).bottom() >= continuous.y() + optical.drop() - 1e-8, "oversized frame text contributes to system bottom");
        var rules = Scene.leaves(page.ink()).filter(Line.class::isInstance).map(Line.class::cast).filter(l -> l.role() == LineRole.STAFF).toList();
        check(rules.size() == 10 && b.x() > rules.get(0).endX() + .09,
                "frame text clears the preceding barline without extending staff rules");
        check(glyph(caption(score(1.75, false, 2, 20, 0))).fontSize() < glyph(b).fontSize(), "short authored HBox avoids horizontal overlap");
        near(glyph(caption(score(1.25, false, 20, 10, 0))).fontSize(), 2 * glyph(caption(score(2.5, false, 20, 10, 0))).fontSize(),
                "fixed native HBox music size stays physical");
        near(glyph(caption(score(1.25, true, 20, 10, 0))).fontSize(), glyph(caption(score(2.5, true, 20, 10, 0))).fontSize(),
                "staff-dependent native HBox music size stays relative");
    }

    private static Score score(double space, boolean dependent, double width, double music, double local) throws Exception {
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style><spatium>" + space + "</spatium>"
                + "<frameFontSize>10</frameFontSize><frameFontSpatiumDependent>" + (dependent ? 1 : 0) + "</frameFontSpatiumDependent>"
                + "<frameMusicalSymbolSize>" + music + "</frameMusicalSymbolSize><enableVerticalSpread>0</enableVerticalSpread>"
                + "</Style><Part><Staff id='1'><StaffType group='pitched'/></Staff></Part><Staff id='1'>" + NOTE
                + "<HBox><width>" + width + "</width><createSystemHeader>0</createSystemHeader><Text><style>frame</style>"
                + (local > 0 ? "<musicSymbolSize>" + local + "</musicSymbolSize>" : "")
                + "<text>Frame<sup>2</sup> <sym>gClef</sym></text></Text></HBox>" + NOTE + "</Staff></Score></museScore>";
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
    }
    private static Scene page(Score score) { return Layout.pages(score, score.paper()).get(0).scene(); }
    private static Caption caption(Score score) {
        return page(score).ink().stream().filter(Caption.class::isInstance).map(Caption.class::cast)
                .filter(c -> c.content().hasCreditMusic()).findFirst().orElseThrow();
    }
    private static NativeTextSymbol.Inline glyph(Caption caption) {
        return caption.content().inlineAt(caption.text().indexOf(SmuflGlyphs.find("gClef").code()));
    }
    private static void near(double a, double b, String message) { check(Math.abs(a - b) < 1e-8, message + " " + a + " vs " + b); }
    public static void main(String[] args) throws Exception { run(); HorizontalFrameTest.run(); }
}
