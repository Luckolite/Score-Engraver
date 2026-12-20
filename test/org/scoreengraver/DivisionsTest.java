package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Score.Time;

/** Decimal timing must survive a voice rewind, a resolution change and an inherited measure. */
public final class DivisionsTest {
    private DivisionsTest() {}

    private static final String STUDY = """
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>Flute</part-name></score-part></part-list>
              <part id="P1">
                <measure number="1">
                  <attributes><divisions>2.5</divisions><time><beats>1</beats><beat-type>4</beat-type></time></attributes>
                  <note><pitch><step>C</step><octave>5</octave></pitch><duration>1.25</duration><type>eighth</type>
                    <notations><slur type="start" bezier-offset="0.625"/></notations></note>
                  <direction><direction-type><words>dolce</words></direction-type><offset>-.625</offset></direction>
                  <harmony><root><root-step>G</root-step></root><kind>major</kind><offset>+.625</offset></harmony>
                  <attributes><divisions>1.5</divisions></attributes>
                  <forward><duration>.375</duration></forward>
                  <backup><duration>.375</duration></backup>
                  <note><pitch><step>D</step><octave>5</octave></pitch><duration>.75</duration>
                    <notations><slur type="stop" bezier-offset="0.375"/></notations></note>
                </measure>
                <measure number="2"><note><rest/><duration>1.50</duration><type>quarter</type></note></measure>
              </part>
            </score-partwise>
            """;

    private static Score read(String xml) throws Exception {
        return MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static void reject(String xml) throws Exception {
        try {
            read(xml);
            throw new AssertionError("Expected invalid timing rejection");
        } catch (IllegalArgumentException | ArithmeticException expected) {
            // Unrepresentable times must not be rounded or wrap around.
        }
    }

    public static void main(String[] args) throws Exception {
        var score = read(STUDY);
        var bars = score.staves().get(0);
        var events = bars.get(0).events();
        var half = new Time(1, 2);
        if (!events.get(1).onset().equals(half) || !events.get(1).duration().equals(half)
                || events.get(1).value() != 8 || !bars.get(1).events().get(0).duration().equals(new Time(1, 1)))
            throw new AssertionError("Changed or inherited divisions");
        for (var event : events)
            if (!Double.valueOf(.25).equals(event.style().endpoints().get(0).slurPlacement().musicXml().controlTime()))
                throw new AssertionError("Slur control offset");
        if (!bars.get(0).directions().stream().map(Score.Direction::time).toList()
                .equals(List.of(new Time(1, 4), new Time(3, 4))))
            throw new AssertionError("Signed direction and harmony offsets");
        Layout.engrave(score, 100);
        // A decimal onset can fit in a long while scaling to a compound pulse would overflow it.
        var compound = read("""
                <score-partwise version="4.0">
                  <part-list><score-part id="P1"><part-name>Flute</part-name></score-part></part-list>
                  <part id="P1"><measure number="1">
                    <attributes><divisions>1</divisions><time><beats>6</beats><beat-type>8</beat-type></time></attributes>
                    <note><pitch><step>C</step><octave>5</octave></pitch>
                      <duration>.500000000000000001</duration><type>eighth</type></note>
                    <note><pitch><step>D</step><octave>5</octave></pitch>
                      <duration>.499999999999999999</duration><type>eighth</type></note>
                    <note><rest/><duration>2</duration><type>half</type></note>
                  </measure></part>
                </score-partwise>
                """);
        Layout.engrave(compound, 100);
        for (var raw : List.of("0", "-1.5", "NaN", "1.0e2", "", "9".repeat(100)))
            reject(STUDY.replace(">2.5<", ">" + raw + "<"));
        for (var raw : List.of("0", "-1", "1.5.0", "1e-1", "0.00000000000000000001"))
            reject(STUDY.replace(">1.25<", ">" + raw + "<"));
        var a = new Time(333333333333L, 1000000000000L);
        var b = new Time(333333333334L, 1000000000000L);
        if (a.compareTo(b) >= 0 || !a.plus(b).plus(a).equals(new Time(1, 1))
                || !a.scaled(1000000000, 1000000000).equals(a))
            throw new AssertionError("Intermediate overflow before fraction reduction");
        System.out.println("Decimal timing checks passed");
    }
}
