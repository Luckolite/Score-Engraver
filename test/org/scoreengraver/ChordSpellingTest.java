package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class ChordSpellingTest {
    private ChordSpellingTest() {}

    static void run() throws Exception {
        bassCase();
        check("standard", "bm7/E♭", "B♭7/F♯", "D7/A♭");
        check("german", "hm7/E♭", "B♭7/F♯", "D7/A♭");
        check("germanPure", "hm7/Es", "B7/Fis", "D7/As");
        check("french", "sim7/Mi♭", "Si♭7/Fa♯", "Ré7/La♭");
        check("solfeggio", "sim7/Mi♭", "Si♭7/Fa♯", "Re7/La♭");
        legacy("German", "hm7/E♭", "B♭7/F♯", "D7/A♭");
        legacy("FullGerman", "hm7/Es", "B7/Fis", "D7/As");
        legacy("Solfeggio", "sim7/Mi♭", "Si♭7/Fa♯", "Re7/La♭");
        legacy("French", "sim7/Mi♭", "Si♭7/Fa♯", "Ré7/La♭");
        checkStyle("4.0", "<chordSymbolSpelling>standard</chordSymbolSpelling><useGermanNoteNames>1</useGermanNoteNames>",
                "bm7/E♭", "B♭7/F♯", "D7/A♭");
    }

    private static void bassCase() throws Exception {
        String score = """
                <museScore version="%s"><Score><Style><automaticCapitalization>0</automaticCapitalization></Style>
                <Staff><Measure><voice><Harmony><rootCase>%d</rootCase>%s%s</Harmony>
                <Rest><durationType>whole</durationType></Rest></voice></Measure></Staff></Score></museScore>
                """;
        record Format(String version, String chord, String selected, String ignored) {}
        String old = "<root>14</root><name>7</name><base>15</base>";
        String recent = "<harmonyInfo><root>14</root><name>7</name><bass>15</bass></harmonyInfo>";
        for (var format : List.of(new Format("3.6", old, "baseCase", "bassCase"),
                new Format("4.0", old, "baseCase", "bassCase"), new Format("4.50", old, "baseCase", "bassCase"),
                new Format("4.60", recent, "bassCase", "baseCase"), new Format("4.70", recent, "bassCase", "baseCase"))) {
            for (int rootCase : List.of(0, 1)) {
                for (String flag : List.of("<" + format.selected() + ">1</" + format.selected() + ">",
                        "<" + format.selected() + ">0</" + format.selected() + "><" + format.ignored() + ">1</" + format.ignored() + ">")) {
                    String xml = score.formatted(format.version(), rootCase, flag, format.chord());
                    var parsed = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
                    String text = parsed.staves().get(0).get(0).directions().get(0).value();
                    String expected = (rootCase == 0 ? "C7/" : "c7/") + (flag.startsWith("<" + format.selected() + ">1") ? "g" : "G");
                    if (!expected.equals(text)) throw new AssertionError("Native " + format.version() + " chord case: " + text + " vs " + expected);
                }
            }
        }
    }

    private static void check(String spelling, String minor, String flat, String seventh) throws Exception {
        checkStyle("4.0", "<chordSymbolSpelling>" + spelling + "</chordSymbolSpelling>", minor, flat, seventh);
    }

    private static void legacy(String flag, String minor, String flat, String seventh) throws Exception {
        checkStyle("3.6", "<useStandardNoteNames>0</useStandardNoteNames><use" + flag + "NoteNames>1</use" + flag + "NoteNames>",
                minor, flat, seventh);
    }

    private static void checkStyle(String version, String spelling, String minor, String flat, String seventh) throws Exception {
        String source = """
                <museScore version="%s"><Score><Style>
                  %s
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
                """.formatted(version, spelling);
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), null);
        var labels = score.staves().get(0).get(0).directions().stream().map(Score.Direction::value).toList();
        if (!labels.equals(List.of(minor, flat, seventh, "57")))
            throw new AssertionError("Chord spelling " + spelling + ": " + labels);
        var svg = Svg.render(Layout.engrave(score, 120), new byte[0]);
        var texts = Xml.parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8))).getElementsByTagName("text");
        var printed = new java.util.ArrayList<String>();
        for (int i = 0; i < texts.getLength(); i++) printed.add(texts.item(i).getTextContent());
        boolean correct = version.startsWith("4.") ? printed.containsAll(labels)
                : java.util.Collections.frequency(printed, "7") == 3 && java.util.Collections.frequency(printed, "/") == 3
                && printed.contains("57");
        if (!correct) throw new AssertionError("Chord extensions and slash bass after spelling " + spelling + ": " + printed);
    }
}
