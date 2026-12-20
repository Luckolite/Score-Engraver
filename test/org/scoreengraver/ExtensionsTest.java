package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.Extension.Kind.*;

/** Cross-page extensions and isolated signs in both import formats. */
final class ExtensionsTest {
    private static void require(boolean value) {
        if (!value) throw new AssertionError("Extension regression");
    }

    private static List<ExtensionLine> lines(Scene scene) {
        return scene.ink().stream().filter(ExtensionLine.class::isInstance).map(ExtensionLine.class::cast).toList();
    }

    private static long symbols(Scene scene, int code) {
        return scene.ink().stream().filter(i -> i instanceof Glyph g && g.code() == code).count();
    }

    private static void pedalStudy(Path file) throws Exception {
        Path study = Path.of("examples/pedal-study.musicxml");
        var scene = Layout.engrave(ScoreFiles.read(study), 120);
        var pedals = lines(scene);
        require(pedals.size() == 3);
        var suspended = pedals.get(0);
        var resumed = pedals.get(1);
        var signed = pedals.get(2);
        require(suspended.start() && !suspended.end() && suspended.changes().size() == 1);
        require(!resumed.start() && resumed.end() && resumed.kind() == PEDAL_HOOK);
        require(signed.start() && !signed.end() && signed.y() == resumed.y());
        for (int code : new int[] {0xe650, 0xe651, 0xe659, 0xe65a})
            require(symbols(scene, code) == 1);
        require(symbols(scene, 0xe655) == 3);
        require(scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() == 0xe655).allMatch(g -> g.y() == signed.y()));

        // A discontinued line can also end on the next page's downbeat.
        String bar = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        Files.writeString(file, """
                <score-partwise><part><measure>
                  <direction><direction-type><pedal type="start" line="yes"/></direction-type></direction>
                  %s
                </measure><measure><print new-page="yes"/>
                  <direction><direction-type><pedal type="discontinue" line="yes"/></direction-type></direction>
                  <direction><direction-type><pedal type="resume" line="yes"/></direction-type></direction>
                  %s
                  <direction><direction-type><pedal type="stop" line="yes"/></direction-type></direction>
                </measure></part></score-partwise>
                """.formatted(bar, bar));
        var pages = Layout.pages(ScoreFiles.read(file), 120, 100);
        require(pages.size() == 2 && lines(pages.get(0).scene()).size() == 1);
        require(!lines(pages.get(0).scene()).get(0).end());
        var afterBreak = lines(pages.get(1).scene());
        require(afterBreak.size() == 1 && !afterBreak.get(0).start() && afterBreak.get(0).end());
    }

    static void run(Path file) throws Exception {
        pedalStudy(file);
        String note = "<note><pitch><step>A</step><octave>4</octave></pitch><duration>2</duration><type>half</type>";
        String plain = note + "</note>";
        String start = note + """
                <notations><ornaments><trill-mark/><wavy-line type="start" number="2"/></ornaments></notations></note>
                """;
        String stop = note + """
                <notations><ornaments><wavy-line type="stop" number="2"/></ornaments></notations></note>
                """;
        String source = """
                <score-partwise><part><measure>
                <direction><direction-type><pedal type="start" line="yes"/></direction-type></direction>
                <direction><direction-type><words>cresc.</words></direction-type>
                  <direction-type><dashes type="start"/></direction-type></direction>
                """ + start + """
                <direction><direction-type><pedal type="change" line="yes"/></direction-type></direction>
                """ + plain + """
                </measure><measure><print new-page="yes"/>
                <direction><direction-type><dashes type="stop"/></direction-type></direction>
                """ + stop + """
                <direction><direction-type><pedal type="stop" line="yes"/></direction-type></direction>
                """ + plain + "</measure></part></score-partwise>";
        Files.writeString(file, source);
        var score = ScoreFiles.read(file);
        var pages = Layout.pages(score, 80, 90);
        require(pages.size() == 2);
        var first = pages.get(0).scene();
        var second = pages.get(1).scene();
        require(lines(first).size() == 3 && lines(second).size() == 2);
        require(lines(first).stream().anyMatch(e -> e.kind() == DASHES && e.start() && e.end()));
        require(lines(first).stream().anyMatch(e -> e.kind() == PEDAL_HOOK && e.changes().size() == 1
                && e.start() && !e.end() && e.below()));
        require(symbols(first, 0xe566) == 1 && symbols(second, 0xe566) == 0);
        require(lines(second).stream().allMatch(e -> !e.start() && e.end() && e.x() < e.endX()));
        var svg = Svg.render(first, new byte[0]);
        require(svg.contains("stroke-dasharray") && svg.contains("cresc.") && svg.contains("class='Trill'"));
        require(!Svg.render(second, new byte[0]).contains("cresc."));

        // Two simultaneous text spans have independent end points, even when
        // the older one closes first. The muted trill must not print a sign.
        String numbered = source.replace(start, start.replace("<trill-mark/>", "<trill-mark print-object='no'/>"));
        String secondStart = "<direction><direction-type><dashes type='start' number='2'/></direction-type></direction>";
        String secondEnd = "<direction><direction-type><dashes type='stop' number='2'/></direction-type></direction>";
        numbered = numbered.replace(plain + "</measure><measure>", secondStart + plain + "</measure><measure>")
                .replace(stop, stop + secondEnd);
        Files.writeString(file, numbered);
        var paired = ScoreFiles.read(file);
        var split = Layout.pages(paired, 80, 90);
        require(symbols(split.get(0).scene(), 0xe566) == 0);
        require(lines(split.get(0).scene()).stream().filter(e -> e.kind() == DASHES).count() == 2);
        require(lines(split.get(1).scene()).stream().anyMatch(e -> e.kind() == DASHES && !e.start() && e.end()));

        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch></Note></Chord>";
        String nativeScore = """
                <museScore version="4.00"><Score><Staff><Measure><voice>
                <Spanner type="Pedal"><Pedal><endHookType>2</endHookType></Pedal></Spanner>
                <Spanner type="Trill"><Trill><subtype>trill</subtype></Trill></Spanner>
                """ + chord + """
                <Spanner type="Pedal"><prev/></Spanner>
                <Spanner type="Pedal"><Pedal><beginHookType>2</beginHookType></Pedal></Spanner>
                """ + chord + """
                <Spanner type="Trill"><prev/></Spanner><Spanner type="Pedal"><prev/></Spanner>
                <Spanner type="Pedal"><Pedal><lineVisible>0</lineVisible></Pedal></Spanner>
                """ + chord.replace("<Note>", "<Ornament><subtype>ornamentTrill</subtype></Ornament><Note>") + """
                <Spanner type="Pedal"><prev/></Spanner>
                """ + chord + "</voice></Measure></Staff></Score></museScore>";
        Files.writeString(file, nativeScore);
        Scene scene = Layout.engrave(ScoreFiles.read(file), 80);
        require(lines(scene).size() == 2 && symbols(scene, 0xe566) == 2);
        require(symbols(scene, 0xe650) == 2 && symbols(scene, 0xe655) == 1);
        require(lines(scene).stream().anyMatch(e -> e.kind() == PEDAL && e.changes().size() == 1));
    }
}
