package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.Score.Mark.HARMONY;

/** Exercise MusicXML chord spelling through the public reader, layout and SVG output. */
public final class HarmonyTest {
    private HarmonyTest() {}

    private static void check(String expected, String harmony) throws Exception {
        String source = """
                <score-partwise version="4.0">
                  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
                  <part id="P1"><measure number="1"><attributes><divisions>4</divisions></attributes>
                    <harmony>%s</harmony><note><rest/><duration>16</duration><type>whole</type></note>
                  </measure></part>
                </score-partwise>
                """.formatted(harmony);
        var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var scene = Layout.engrave(score, 100);
        var labels = scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).map(Scene.Label::value).toList();
        if (!labels.equals(java.util.List.of(expected)) || !Svg.render(scene, new byte[0]).contains(expected))
            throw new AssertionError(expected + " vs " + labels);
    }

    public static void main(String[] args) throws Exception {
        String c = "<root><root-step>C</root-step></root>";
        String sharp = "<root><root-step>C</root-step><root-alter>1</root-alter></root>";
        check("C♯/E♯", sharp + "<kind>major</kind><inversion>1</inversion>");
        check("Cdim7/B♭♭", c + "<kind>diminished-seventh</kind><inversion>3</inversion>");
        check("C7♭5/G♭", c + """
                <kind>dominant</kind><inversion>2</inversion>
                <degree><degree-value>5</degree-value><degree-alter>-1</degree-alter><degree-type>alter</degree-type></degree>
                """);
        check("C△7(+11,omit3)/G", c + """
                <kind use-symbols="yes" parentheses-degrees="yes">major-seventh</kind><inversion>1</inversion>
                <degree><degree-value>11</degree-value><degree-alter plus-minus="yes">1</degree-alter>
                  <degree-type text="">add</degree-type></degree>
                <degree><degree-value>3</degree-value><degree-alter>0</degree-alter>
                  <degree-type text="omit">subtract</degree-type></degree>
                """);
        check("C-[△7]", c + """
                <kind use-symbols="yes" bracket-degrees="yes">major-minor</kind>
                <degree><degree-value symbol="major">7</degree-value><degree-alter>0</degree-alter>
                  <degree-type>alter</degree-type></degree>
                """);
        check("B♭m7 on ♯F", """
                <root><root-step text="B♭">B</root-step><root-alter print-object="no">-1</root-alter></root>
                <kind text="m7">minor-seventh</kind><inversion>2</inversion>
                <bass><bass-separator> on </bass-separator><bass-step>F</bass-step><bass-alter location="left">1</bass-alter></bass>
                """);
        check("♭VII6", """
                <numeral><numeral-root text="VII">7</numeral-root><numeral-alter>-1</numeral-alter></numeral>
                <kind>major</kind><inversion text="6">1</inversion>
                """);
        check("C7 | Dm/F", c + "<kind>dominant</kind><root><root-step>D</root-step></root>"
                + "<kind>minor</kind><inversion>1</inversion>");
        check("N.C.", c + "<kind>none</kind>");
        check("C(+0.5)m", "<root><root-step>C</root-step><root-alter>0.5</root-alter></root><kind>minor</kind>");
        System.out.println("Harmony checks passed");
    }
}
