package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.check;

/** Numeric native tempo advance follows the source face without distorting the adjacent music glyph. */
final class NativeTempoNumericTextTest {
    static void run() throws Exception {
        var score = source("<sym>metNoteQuarterUp</sym> = 120", "Edwin", 1);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var content = tempo(scene).content();
        check(NativeTextAdvance.applies(content), "native default bold numeric tempo supports measured source advance");
        var segments = NativeTextAdvance.segments(content);
        check(segments.size() == 1 && content.value().substring(segments.get(0).start(), segments.get(0).end()).equals(" = 120"),
                "music glyph remains separate from numeric text advance");
        double expected = 2.4 * (2 * .2873 + .6098 + 3 * .5796);
        near(segments.get(0).advance(), expected, "native numeric font advance");
        near(content.width(2.4), expected + content.inlineAt(0).width(), "native tempo reservation uses measured advance");
        String svg = Svg.render(scene, new byte[0]);
        check(svg.contains("textLength='" + expected + "' lengthAdjust='spacingAndGlyphs'"), "SVG preserves calibrated numeric width");
        var custom = tempo(Layout.pages(source("<sym>metNoteQuarterUp</sym> = 120", "sans-serif", 1), score.paper()).get(0).scene()).content();
        check(!NativeTextAdvance.applies(custom), "authored different font retains its own metrics");
        var mixed = tempo(Layout.pages(source("Allegro <sym>metNoteQuarterUp</sym> = 120", "Edwin", 1), score.paper()).get(0).scene()).content();
        check(!NativeTextAdvance.applies(mixed), "unmeasured textual tempo retains ordinary shaping");
    }
    private static Score source(String text, String family, int flags) throws Exception {
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style>"
                + "<tempoFontFace>" + family + "</tempoFontFace><tempoFontSize>12</tempoFontSize><tempoFontStyle>" + flags + "</tempoFontStyle>"
                + "</Style><Staff id='1'><Measure><voice><Tempo><tempo>2</tempo><followText>1</followText><text>" + text + "</text></Tempo>"
                + "<Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord></voice></Measure></Staff></Score></museScore>";
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
    }
    private static Label tempo(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.TEMPO).findFirst().orElseThrow();
    }
    private static void near(double a, double b, String message) { check(Math.abs(a - b) < 1e-8, message + " " + a + " vs " + b); }
    public static void main(String[] args) throws Exception { run(); }
}
