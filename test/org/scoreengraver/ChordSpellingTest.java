package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class ChordSpellingTest {
    private ChordSpellingTest() {}

    static void run() throws Exception {
        check("standard", "bm7/E♭", "B♭7/F♯", "D7/A♭");
        check("german", "hm7/E♭", "B♭7/F♯", "D7/A♭");
        check("germanPure", "hm7/Es", "B7/Fis", "D7/As");
        check("french", "sim7/Mi♭", "Si♭7/Fa♯", "Ré7/La♭");
        check("solfeggio", "sim7/Mi♭", "Si♭7/Fa♯", "Re7/La♭");
    }

    private static void check(String spelling, String minor, String flat, String seventh) throws Exception {
        String source = """
                <museScore version="4.0"><Score><Style>
                  <chordSymbolSpelling>%s</chordSymbolSpelling>
                  <lowerCaseMinorChords>1</lowerCaseMinorChords>
                </Style><Staff><Measure><voice>
                  <Harmony><root>19</root><name>m7</name><bass>11</bass></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                  <Harmony><root>12</root><name>7</name><bass>20</bass></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                  <Harmony><root>16</root><name>7</name><bass>10</bass></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                  <Harmony><harmonyType>2</harmonyType><root>15</root><name>7</name></Harmony>
                  <Rest><durationType>quarter</durationType></Rest>
                </voice></Measure></Staff></Score></museScore>
                """.formatted(spelling);
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var labels = score.staves().get(0).get(0).directions().stream().map(Score.Direction::value).toList();
        if (!labels.equals(List.of(minor, flat, seventh, "57")))
            throw new AssertionError("Chord spelling " + spelling + ": " + labels);
        var svg = Svg.render(Layout.engrave(score, 120), new byte[0]);
        if (svg.split(">7</text>").length != 5 || svg.split(">/</text>").length != 4)
            throw new AssertionError("Raised extensions and slash bass after spelling " + spelling);
    }
}
