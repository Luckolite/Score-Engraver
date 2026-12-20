package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

/** Check visible degree groups without losing selection text or inversion labels. */
public final class DegreeStackTest {
    private DegreeStackTest() {}

    public static void main(String[] args) throws Exception {
        var score = ScoreFiles.read(Path.of("examples/stacked-degrees.musicxml"));
        var expected = List.of("C7(♭9,♯11)/G♭", "A7[♭9,♯11,add♭13]", "D7♭9♯11add♭13", "B7(♭9)",
                "C7(♭9,♯11) | F7[♭9,♯11]", "E7(♭9,♯11)", "A7[♭9,♯11,add♭13]", "G7♭9♯11");
        var directions = score.staves().get(0).stream().flatMap(b -> b.directions().stream())
                .filter(d -> d.mark() == Score.Mark.HARMONY).toList();
        if (!directions.stream().map(Score.Direction::value).toList().equals(expected)
                || !directions.stream().map(d -> d.stacks().size()).toList().equals(List.of(1, 1, 1, 0, 2, 0, 1, 1)))
            throw new AssertionError(directions);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var labels = scene.ink().stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast)
                .filter(l -> l.mark() == Score.Mark.HARMONY).toList();
        var diagram = scene.ink().stream().filter(Scene.Diagram.class::isInstance).map(Scene.Diagram.class::cast)
                .findFirst().orElseThrow();
        if (!diagram.stacks().equals(directions.get(6).stacks()) || labels.size() != 7
                || labels.stream().mapToInt(l -> l.stacks().size()).sum() != 6)
            throw new AssertionError("Score to scene transfer");
        var svg = Svg.render(scene, new byte[0]);
        var root = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
        var runs = Xml.children(root, "text");
        if (Xml.children(root, "path").stream().filter(e -> "DegreeFrame".equals(e.getAttribute("class"))).count() != 10)
            throw new AssertionError("Degree grouping");
        int count = 0;
        for (int i = 0; i < runs.size(); i++) {
            var first = runs.get(i);
            if (!first.getTextContent().equals("♭9")) continue;
            var second = runs.get(i + 1);
            if (!second.getTextContent().equals("♯11") || !first.getAttribute("x").equals(second.getAttribute("x"))
                    || Double.parseDouble(first.getAttribute("y")) >= Double.parseDouble(second.getAttribute("y")))
                throw new AssertionError("Expected aligned rows");
            count++;
        }
        if (count != 7) throw new AssertionError(count);
        System.out.println("Degree checks passed");
    }
}
