package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.Scene.*;

/** Printed dots and ledger lines are independent of the notes' metrical values. */
final class NotePrintTest {
    private static final String HIGH = "<pitch><step>E</step><octave>6</octave></pitch>";
    private static final String LOW = "<pitch><step>C</step><octave>4</octave></pitch>";

    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        expect(note("", HIGH), 1, 3, 1);
        expect(note("print-dot='no'", HIGH), 0, 3, 1);
        expect(note("print-leger='no'", HIGH), 1, 0, 1);
        expect(note("print-dot='no' print-leger='no'", HIGH), 0, 0, 1);
        expect(note("", LOW) + note("print-leger='no' print-dot='no'", "<chord/>" + HIGH), 1, 1, 1);
        expect(note("print-leger='no'", LOW) + note("", "<chord/>" + HIGH), 2, 3, 1);
        expect(note("print-object='no'", LOW), 0, 0, 0);
        expect(note("print-object='no' print-dot='yes'", LOW), 1, 0, 0);
        expect(note("print-object='no' print-leger='yes'", LOW), 0, 1, 0);
        expect(note("print-dot='no'", "<rest/>"), 0, 0, 0);
        expect(note("print-leger='no'", "<rest/>"), 1, 0, 0);
        NoteSpacingTest.run();
    }

    private static String note(String flags, String pitch) {
        return "<note " + flags + ">" + pitch + "<duration>3</duration><type>quarter</type><dot/></note>";
    }

    private static void expect(String notes, int dots, int lines, int stems) throws Exception {
        var xml = "<score-partwise><part><measure><attributes><divisions>2</divisions></attributes>"
                + notes + "</measure></part></score-partwise>";
        var input = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
        var score = MusicXml.read(Xml.parse(input));
        for (var event : score.staves().get(0).get(0).events())
            if (event.dots() != 1 || !event.duration().equals(new Score.Time(3, 2)))
                throw new AssertionError("Printed flags changed the note value");
        int dotCount = 0, lineCount = 0, stemCount = 0;
        for (Ink ink : Layout.engrave(score, 95).ink()) {
            if (ink instanceof Glyph glyph && glyph.code() == 0xe1e7) dotCount++;
            if (ink instanceof Line line) {
                if (line.stem()) stemCount++;
                else if (line.y() == line.endY() && line.thickness() == .16) lineCount++;
            }
        }
        if (dots != dotCount || lines != lineCount || stems != stemCount)
            throw new AssertionError(notes + " printed " + dotCount + " dots, " + lineCount
                    + " ledger lines, " + stemCount + " stems");
    }
}
