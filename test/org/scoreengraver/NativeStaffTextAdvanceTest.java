package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.check;

/** Native plain staff-text sizing is independent from the musical-symbol annotation path. */
final class NativeStaffTextAdvanceTest {
    static void run() throws Exception {
        var source = source("3:15   Brightly", "Edwin", 1);
        var scene = Layout.pages(source, source.paper()).get(0).scene();
        var text = words(scene).content();
        check(NativeTextAdvance.applies(text), "ordinary native default staff text uses measured advances");
        check(!text.hasNativeMusic(), "ordinary annotation preserves its note anchor and skyline role");
        double expected = NativeTextAdvance.advance(text.value(), text.runs().get(0).style());
        check(Math.abs(text.width(2.4) - expected) < 1e-8, "staff text layout and measured native advance agree");
        check(Svg.render(scene, new byte[0]).contains("lengthAdjust='spacingAndGlyphs'"), "staff text calibrated SVG run");
        check(!NativeTextAdvance.applies(words(Layout.pages(source("3:15   Brightly", "sans-serif", 1), source.paper()).get(0).scene()).content()),
                "explicit other family retains its own metrics");
        check(!NativeTextAdvance.applies(words(Layout.pages(source("Brightly <sym>fermataAbove</sym>", "Edwin", 1), source.paper()).get(0).scene()).content()),
                "mixed musical glyph annotation preserves existing shaping");
    }
    private static Score source(String text, String family, int flags) throws Exception {
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>"
                + "<staffTextFontFace>" + family + "</staffTextFontFace><staffTextFontSize>12</staffTextFontSize><staffTextFontStyle>" + flags + "</staffTextFontStyle>"
                + "</Style><Staff id='1'><Measure><voice><StaffText><text>" + text + "</text></StaffText>"
                + "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord></voice></Measure></Staff></Score></museScore>";
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
    }
    private static Label words(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.WORDS).findFirst().orElseThrow();
    }
    public static void main(String[] args) throws Exception { run(); }
}
