package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.check;

/** Native tempo text follows an actual printed meter at its beat, otherwise the note left edge. */
final class NativeTempoAnchorTest {
    private static final String NOTE = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord>";
    private static final String TEMPO = "<Tempo><tempo>2</tempo><followText>1</followText><text><sym>metNoteQuarterUp</sym> = 120</text></Tempo>";

    static void run() throws Exception {
        var written = score(measure(meter(4) + TEMPO + NOTE.repeat(4), "")
                + measure(meter(3) + TEMPO + NOTE.repeat(3), "<LayoutBreak><subtype>line</subtype></LayoutBreak>")
                + measure(TEMPO + NOTE.repeat(3), ""));
        var scene = Layout.pages(written, written.paper()).get(0).scene();
        var tempo = markings(scene);
        var meters = meters(scene);
        check(tempo.size() == 3 && meters.size() == 4, "opening and later printed meter controls");
        near(tempo.get(0).x(), meters.get(0).x(), "opening tempo aligns with printed time signature");
        near(tempo.get(1).x(), meters.get(2).x(), "interior tempo aligns with the changed printed time signature");
        var anchor = scene.anchors().stream().filter(a -> a.bar() == 2 && a.index() == 0).findFirst().orElseThrow();
        var bar = written.staves().get(0).get(2);
        near(tempo.get(2).x(), NativeSymbol.noteLeft(bar, bar.events().get(0), anchor), "system without meter uses note-left position");
        var offset = score(measure(meter(4) + TEMPO.replace("<text>", "<offset x='2' y='-2'/><text>") + NOTE.repeat(4), ""));
        var offsetScene = Layout.pages(offset, offset.paper()).get(0).scene();
        near(markings(offsetScene).get(0).x() - meters(offsetScene).get(0).x(), 2, "native source x offset follows meter anchor");

        var inline = score(measure(meter(4) + NOTE + meter(3) + TEMPO + NOTE.repeat(3), ""));
        var inlineScene = Layout.pages(inline, inline.paper()).get(0).scene();
        check(meters(inlineScene).size() == 4 && markings(inlineScene).size() == 1, "inline meter printed before the tempo beat");
        near(markings(inlineScene).get(0).x(), meters(inlineScene).get(2).x(), "inline native tempo reuses the inline printed meter anchor");
        check(Regression.verifyPages(written) == 1 && Regression.verifyPages(inline) == 1, "native tempo page invariants");
    }

    private static String measure(String voice, String layout) { return "<Measure><voice>" + voice + "</voice>" + layout + "</Measure>"; }
    private static String meter(int beats) { return "<TimeSig><sigN>" + beats + "</sigN><sigD>4</sigD></TimeSig>"; }
    private static Score score(String measures) throws Exception {
        String xml = "<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style><spatium>1.75</spatium>"
                + "<pageWidth>8.5</pageWidth><pageHeight>11</pageHeight><pagePrintableWidth>7</pagePrintableWidth>"
                + "<enableVerticalSpread>0</enableVerticalSpread></Style><Part><Staff id='1'><StaffType group='pitched'/></Staff></Part>"
                + "<Staff id='1'>" + measures + "</Staff></Score></museScore>";
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
    }
    private static List<Label> markings(Scene scene) { return Scene.leaves(scene.ink()).filter(Label.class::isInstance).map(Label.class::cast)
            .filter(l -> l.mark() == Score.Mark.TEMPO).toList(); }
    private static List<Glyph> meters(Scene scene) { return Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
            .filter(g -> g.code() >= 0xe080 && g.code() <= 0xe09f).toList(); }
    private static void near(double a, double b, String message) { check(Math.abs(a - b) < 1e-7, message + " " + a + " vs " + b); }
    public static void main(String[] args) throws Exception { run(); }
}
