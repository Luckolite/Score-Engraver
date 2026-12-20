package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.Mark.HARMONY;

/** Exercise MusicXML chord spelling through the public reader, layout and SVG output. */
public final class HarmonyTest {
    private HarmonyTest() {}

    private static List<Element> check(String expected, String harmony) throws Exception {
        String source = """
                <score-partwise version="4.0">
                  <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
                  <part id="P1"><measure number="1"><attributes><divisions>4</divisions><key><fifths>0</fifths></key></attributes>
                    <harmony>%s</harmony><note><rest/><duration>16</duration><type>whole</type></note>
                  </measure></part>
                </score-partwise>
                """.formatted(harmony);
        var score = MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var scene = Layout.engrave(score, 100);
        var labels = scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == HARMONY).map(Scene.Label::value).toList();
        var svg = Svg.render(scene, new byte[0]);
        var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var runs = Xml.children(root, "text").stream()
                .filter(e -> e.getAttribute("style").contains("sans-serif")).toList();
        var text = new StringBuilder();
        for (var run : runs) text.append(run.getTextContent());
        if (!labels.equals(List.of(expected)) || !text.toString().equals(expected))
            throw new AssertionError(expected + " vs " + labels + " and SVG " + text);
        return runs;
    }

    public static void main(String[] args) throws Exception {
        String c = "<root><root-step>C</root-step></root>";
        String sharp = "<root><root-step>C</root-step><root-alter>1</root-alter></root>";
        var split = check("C♯m7/G♭", sharp + """
                <kind>minor-seventh</kind><bass><bass-step>G</bass-step><bass-alter>-1</bass-alter></bass>
                """);
        if (!split.stream().map(Element::getTextContent).toList().equals(List.of("C", "♯", "m", "7", "/", "G", "♭")))
            throw new AssertionError("Chord spelling and inversion");
        double rootY = Double.parseDouble(split.get(0).getAttribute("y"));
        double previous = Double.NEGATIVE_INFINITY;
        for (var run : split) {
            double x = Double.parseDouble(run.getAttribute("x"));
            double y = Double.parseDouble(run.getAttribute("y"));
            boolean raised = List.of("♯", "♭", "7").contains(run.getTextContent());
            if (x <= previous || (raised ? y >= rootY : y != rootY))
                throw new AssertionError("Accidental, extension and inversion baselines");
            previous = x;
        }
        if (check("C6/9", c + "<kind text='6/9'>other</kind>").size() != 2)
            throw new AssertionError("Combined sixth and ninth");
        if (check("Chorus", c + "<kind text='horus'>other</kind>").size() != 1)
            throw new AssertionError("Authored words remain intact");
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
        String name = "C♯m7/G♯";
        var frame = new FretDiagram(1, 4, List.of(FretDiagram.Marker.NONE, FretDiagram.Marker.NONE), List.of(), List.of());
        var diagram = new Scene.Diagram(20, 10, name, frame);
        var scene = new Scene(40, 30, List.of(diagram), List.of());
        var svg = Svg.render(scene, new byte[0]);
        var document = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var label = Xml.children(document, "text").get(0);
        if (!label.getTextContent().equals("C")
                || Math.abs(Double.parseDouble(label.getAttribute("x")) + frame.halfWidth(name) - diagram.x()) > 1e-6)
            throw new AssertionError("Fret diagram chord centering");
        roman();
        DegreeStackTest.main(args);
        System.out.println("Harmony checks passed");
    }

    private static void roman() throws Exception {
        String dominant = "<numeral><numeral-root text='V'>5</numeral-root></numeral><kind>dominant</kind>";
        String minor = "<numeral><numeral-root text='ii'>2</numeral-root></numeral><kind>minor</kind>";
        check("V7/ii", dominant + minor);
        String local = "<numeral-key><numeral-fifths>-2</numeral-fifths><numeral-mode>major</numeral-mode></numeral-key>";
        String applied = dominant.replace("</numeral>", local + "</numeral>") + "<inversion>1</inversion>" + minor;
        var keyed = check("B♭: V65/ii", applied);
        if (!keyed.get(2).getAttribute("x").equals(keyed.get(3).getAttribute("x")))
            throw new AssertionError("Local key preserves figured inversion");
        var numeric = check("B♭: 57", dominant.replace("text='V'", "text='5'").replace("</numeral>", local + "</numeral>"));
        if (numeric.size() != 3 || !numeric.get(1).getTextContent().equals("5")
                || Double.parseDouble(numeric.get(2).getAttribute("y")) >= Double.parseDouble(numeric.get(1).getAttribute("y")))
            throw new AssertionError("Number chart extensions rise above the root");
        check("♭6maj7", "<numeral><numeral-root>6</numeral-root><numeral-alter>-1</numeral-alter></numeral>"
                + "<kind>major-seventh</kind>");
        check("V65/ii", applied.replace("<numeral-key>", "<numeral-key print-object='no'>"));
        check("f♯: V65/ii", applied.replace("-2", "3").replace("major", "harmonic minor"));
        check("V7/b♭: ii", dominant + minor.replace("</numeral>", local.replace("-2", "-5")
                .replace("major", "melodic minor") + "</numeral>"));
        check("V7/ii", "<function>V</function><kind>dominant</kind><function>ii</function><kind>minor</kind>");
        if (check("57/G", dominant.replace("text='V'", "") + "<bass><bass-step>G</bass-step></bass>").size() != 4)
            throw new AssertionError("Number chart with slash bass");
        if (check("123", "<function>123</function><kind>major</kind>").size() != 1)
            throw new AssertionError("Preserve unrelated numeric text");
        check("2m", minor.replace("text='ii'", "text='2'"));
        check("2m", minor.replace("text='ii'", ""));
        check("iiMin", minor.replace("<kind>", "<kind text='Min'>"));
        check("viiø7", "<function>vii</function><kind>half-diminished</kind>");
        check("V6/5", dominant + "<inversion text='6/5'>1</inversion>");
        check("V43", dominant + "<inversion>2</inversion>");
        check("V42", dominant + "<inversion>3</inversion>");
        check("ii64", minor + "<inversion>2</inversion>");
        var figures = check("V65/ii", dominant + "<inversion>1</inversion>" + minor);
        if (!figures.get(1).getAttribute("x").equals(figures.get(2).getAttribute("x"))
                || Double.parseDouble(figures.get(1).getAttribute("y")) >= Double.parseDouble(figures.get(2).getAttribute("y")))
            throw new AssertionError("Inversion figures share one column");
    }
}
