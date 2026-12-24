package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.Label;
import static org.scoreengraver.Score.Mark;

final class MetronomeTest {
    private static void groupedBeats(Path file) throws Exception {
        String beat = "<metronome-note><metronome-type>16th</metronome-type>"
                + "<metronome-beam>%s</metronome-beam><metronome-beam number='2'>%s</metronome-beam>"
                + "<metronome-tied type='%s'/><metronome-tuplet type='%s' bracket='yes' show-number='both'>"
                + "<actual-notes>3</actual-notes><normal-notes>2</normal-notes></metronome-tuplet></metronome-note>";
        String rhythm = "<metronome-arrows/>" + beat.formatted("begin", "forward hook", "start", "start")
                + beat.formatted("end", "backward hook", "stop", "stop")
                + "<metronome-relation/><metronome-note><metronome-type>quarter</metronome-type>"
                + "<metronome-dot/></metronome-note>";
        String tied = "<beat-unit>quarter</beat-unit><beat-unit-tied><beat-unit>eighth</beat-unit>"
                + "<beat-unit-dot/></beat-unit-tied><per-minute>88</per-minute>";
        String direction = "<direction placement='%s'><direction-type><metronome parentheses='yes'>"
                + "%s</metronome></direction-type></direction>";
        Files.writeString(file, "<score-partwise><part><measure>" + direction.formatted("above", rhythm)
                + direction.formatted("below", tied) + "<note><rest/><duration>4</duration><type>whole</type>"
                + "</note></measure></part></score-partwise>");
        var score = ScoreFiles.read(file);
        var scene = Layout.pages(score, 90, 100).get(0).scene();
        var groups = scene.ink().stream().filter(Scene.Modulation.class::isInstance)
                .map(Scene.Modulation.class::cast).toList();
        if (groups.size() != 2 || scene.anchors().size() != 1)
            throw new AssertionError("Only played events should have anchors");
        var upper = groups.get(0);
        var lower = groups.get(1);
        double staff = scene.anchors().get(0).top();
        if (upper.y() >= staff || lower.y() <= staff + 4 || upper.x() < 0 || lower.x() < 0)
            throw new AssertionError("Pulse placement after pagination");
        var parts = upper.parts();
        var beams = parts.stream().filter(Scene.Beam.class::isInstance).map(Scene.Beam.class::cast).toList();
        if (beams.size() != 3 || beams.stream().filter(b -> b.endX() - b.x() < 1).count() != 2
                || parts.stream().filter(Scene.Line.class::isInstance).count() != 6)
            throw new AssertionError("Pulse beam, hooks and arrows");
        var tuplet = parts.stream().filter(Scene.TupletMark.class::isInstance).map(Scene.TupletMark.class::cast)
                .findFirst().orElseThrow();
        if (!tuplet.bracket() || !tuplet.label().equals("3:2") || upper.y() + tuplet.top() < 0)
            throw new AssertionError("Visible ratio and bracket");
        for (var group : groups)
            if (group.parts().stream().filter(Scene.Curve.class::isInstance).count() != 1
                    || group.parts().stream().noneMatch(p -> p instanceof Scene.Glyph g && g.code() == 0xecb7))
                throw new AssertionError("Pulse tie or augmentation dot");
        if (lower.parts().stream().noneMatch(p -> p instanceof Label l && l.value().equals("88")))
            throw new AssertionError("Tied beat rate");
    }

    private static void nestedBeats() throws Exception {
        String pulse = """
                <metronome-note><metronome-type>eighth</metronome-type>
                  <metronome-tuplet type="%s" bracket="yes" show-number="both">
                    <actual-notes>%d</actual-notes><normal-notes>2</normal-notes>
                  </metronome-tuplet>
                </metronome-note>
                """;
        String inner = pulse.formatted("start", 3) + pulse.formatted("stop", 3);
        String rhythm = pulse.formatted("start", 5) + inner.repeat(2) + pulse.formatted("stop", 5);
        var score = TestScores.parse("<measure><direction><direction-type><metronome>" + rhythm
                + "<metronome-relation>equals</metronome-relation><metronome-note>"
                + "<metronome-type>half</metronome-type></metronome-note></metronome></direction-type>"
                + "</direction><note><rest/><duration>4</duration><type>whole</type></note></measure>");
        var page = Layout.pages(score, 90, 100).get(0).scene();
        var pulseGroup = page.ink().stream().filter(Scene.Modulation.class::isInstance)
                .map(Scene.Modulation.class::cast).findFirst().orElseThrow();
        var marks = pulseGroup.parts().stream().filter(Scene.TupletMark.class::isInstance)
                .map(Scene.TupletMark.class::cast).toList();
        if (marks.size() != 3 || marks.get(0).y() != marks.get(1).y()
                || !marks.get(2).label().equals("5:2") || marks.get(2).bottom() >= marks.get(0).top()
                || pulseGroup.y() + marks.get(2).top() < 0)
            throw new AssertionError("Nested pulse ratios need a clear outer row within the page");
    }

    private static void wrappedBeats() {
        var first = new MetricModulation.Note("eighth", 0, List.of("begin"), true);
        var last = new MetricModulation.Note("eighth", 0, List.of("end"), false);
        var phrase = new MetricModulation.Group(List.of(first, last), List.of());
        var sequence = new MetricModulation.Group(java.util.Collections.nCopies(6, phrase.notes())
                .stream().flatMap(List::stream).toList(), List.of());
        var equation = new MetricModulation(sequence, phrase, "", true, false);
        for (boolean below : List.of(false, true)) {
            var ink = new java.util.ArrayList<Scene.Ink>();
            var ranges = new java.util.ArrayList<Expressions.Range>();
            MetricLayout.place(equation, 8, below, ink, ranges, 4, 19, 10, 4);
            var range = ranges.get(0);
            var parts = ((Scene.Modulation) ink.get(0)).parts();
            long rows = parts.stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                    .map(Scene.Glyph::y).distinct().count();
            if (rows < 3 || range.left() < 2.75 || range.right() > 19.25
                    || (below ? range.top() <= 14 : range.bottom() >= 10)
                    || parts.stream().filter(Scene.Beam.class::isInstance).count() != 7
                    || parts.stream().filter(Scene.Curve.class::isInstance).count() != 7)
                throw new AssertionError("Wrapped tempo rows must fit and keep beams and ties intact");
        }
        var beam = new MetricModulation.Note("eighth", 0, List.of("continue"), false);
        var longBeam = new MetricModulation.Group(List.of(first, beam, beam, beam, beam, last), List.of());
        var ink = new java.util.ArrayList<Scene.Ink>();
        MetricLayout.place(new MetricModulation(longBeam, phrase, "", false, false), 4, false,
                ink, new java.util.ArrayList<>(), 4, 13, 10, 4);
        var parts = ((Scene.Modulation) ink.get(0)).parts();
        if (!(parts.get(0) instanceof Scene.Scaled scaled) || scaled.factor() >= 1
                || Scene.leaves(parts).filter(Scene.Beam.class::isInstance).count() != 6)
            throw new AssertionError("An indivisible long beam must scale with the equation");
    }

    static void run(Path file) throws Exception {
        if (!Metronome.displayRate("98.99999999999999").equals("99")
                || !Metronome.displayRate("80.81632653061223").equals("80.82")
                || !Metronome.displayRate("81.25").equals("81.25")
                || !Metronome.displayRate("80–90").equals("80–90"))
            throw new AssertionError("Metronome captions must suppress excess decimal precision");
        wrappedBeats();
        nestedBeats();
        groupedBeats(file);
        String xml = """
                <score-partwise><part><measure>
                <direction><direction-type><metronome parentheses="yes">
                  <beat-unit>quarter</beat-unit><beat-unit-dot/><beat-unit-dot/><per-minute>80</per-minute>
                </metronome></direction-type></direction>
                <direction><direction-type><metronome>
                  <beat-unit>16th</beat-unit><beat-unit>half</beat-unit><beat-unit-dot/>
                </metronome></direction-type></direction>
                <direction print-object="no"><direction-type><metronome>
                  <beat-unit>quarter</beat-unit><per-minute>110</per-minute>
                </metronome></direction-type></direction>
                <note><rest/><duration>4</duration><type>whole</type></note>
                </measure></part></score-partwise>
                """;
        String nativeScore = """
                <museScore><Score><Staff id="1"><Measure><voice>
                <Tempo><text>(<sym>metNoteQuarterUp</sym><sym>space</sym><sym>metAugmentationDot</sym><sym>metAugmentationDot</sym> = 80)</text></Tempo>
                <StaffText><text><sym>metNote16thUp</sym> = <sym>metNoteHalfUp</sym><sym>metAugmentationDot</sym></text></StaffText>
                <Tempo><visible>0</visible><text>110</text></Tempo>
                <Rest><durationType>whole</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """;
        for (String source : List.of(xml, nativeScore)) {
            Files.writeString(file, source);
            var scene = Layout.engrave(ScoreFiles.read(file), 90);
            var labels = scene.ink().stream().filter(Label.class::isInstance).map(Label.class::cast).toList();
            if (labels.size() != 2 || labels.get(0).mark() != Mark.TEMPO
                    || !labels.get(0).value().equals("(\ueca5 \uecb7 \uecb7 = 80)")
                    || !labels.get(1).value().equals("\ueca9 = \ueca3 \uecb7"))
                throw new AssertionError("Printed beat, dots or metric modulation: " + labels);
            String svg = Svg.render(scene, new byte[0]);
            if (svg.split("font:3px music", -1).length != 4
                    || svg.split("&#" + 0xecb7 + ";", -1).length != 4)
                throw new AssertionError("SVG metronome runs");
        }
        if (!Metronome.symbol("metNote32ndUp").equals("\uecab")
                || !Metronome.symbol("metNote1024thUp").equals("\uecb5")
                || Metronome.ascent("\uecb5") < 5.3)
            throw new AssertionError("Short beat symbols and flag clearance");
    }
}
