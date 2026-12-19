package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.Label;
import static org.scoreengraver.Score.Mark;

final class MetronomeTest {
    static void run(Path file) throws Exception {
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
