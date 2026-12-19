package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.scoreengraver.Score.*;

/** Original fixtures. Run through Regression. */
final class Formats {
    private static final String NATIVE = """
            <museScore version="4.00"><Score><Staff><Measure><voice>
              <KeySig><accidental>1</accidental></KeySig>
              <Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes></Tuplet>
              <Chord><durationType>eighth</durationType><Note><pitch>65</pitch><tpc>13</tpc></Note></Chord>
              <Chord><durationType>eighth</durationType><Note><pitch>65</pitch><tpc>13</tpc></Note></Chord>
              <Chord><durationType>eighth</durationType><Note><pitch>66</pitch><tpc>20</tpc></Note></Chord>
              <endTuplet/>
              <Rest><visible>0</visible><durationType>quarter</durationType><dots>1</dots></Rest>
            </voice><voice>
              <location><fractions>1/4</fractions></location>
              <Chord><durationType>half</durationType><Note><pitch>60</pitch><tpc>26</tpc></Note></Chord>
            </voice></Measure></Staff></Score></museScore>
            """;
    private static final String XML = """
            <score-partwise><part><measure><note><rest/><duration>1</duration>
            <type>quarter</type></note></measure></part></score-partwise>
            """;

    static void run() throws Exception {
        Path file = Files.createTempFile("engraver-", ".score");
        try {
            Files.writeString(file, NATIVE);
            Score plain = ScoreFiles.read(file);
            var notes = plain.staves().get(0).get(0).events();
            require(notes.get(0).accidental().equals("natural"));
            require(notes.get(1).accidental().isEmpty());
            require(notes.get(2).accidental().equals("sharp"));
            require(notes.get(2).onset().equals(new Time(2, 3)));
            require(notes.get(3).duration().equals(new Time(3, 2)));
            require(!notes.get(3).visible());
            require(notes.get(4).step() == 27 && notes.get(4).alter() == 1);
            require(notes.get(4).onset().equals(new Time(1, 1)));
            require(Layout.engrave(plain, 150).ink().stream()
                    .noneMatch(op -> op instanceof Scene.Glyph g && g.code() == 0xe4e5));
            archive(file, "folder/score.mscx", NATIVE);
            require(ScoreFiles.read(file).equals(plain));
            archive(file, "nested/part.musicxml", XML);
            require(ScoreFiles.read(file).equals(MusicXml.read(
                    new ByteArrayInputStream(XML.getBytes(StandardCharsets.UTF_8)))));
            archive(file, "missing.xml", null);
            try {
                ScoreFiles.read(file);
                throw new AssertionError("Missing archive member accepted");
            } catch (IOException expected) {
                require(expected.getMessage().contains("Missing score member"));
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void archive(Path path, String member, String content) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.putNextEntry(new ZipEntry("META-INF/container.xml"));
            zip.write(("<container><rootfiles><rootfile full-path='style.mss'/><rootfile full-path='"
                    + member + "'/></rootfiles></container>").getBytes(StandardCharsets.UTF_8));
            if (content != null) {
                zip.putNextEntry(new ZipEntry(member));
                zip.write(content.getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("Format regression");
    }
}
