package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

final class AccidentalTest {
    private static Score read(Path file, String text) throws Exception {
        Files.writeString(file, text);
        return ScoreFiles.read(file);
    }

    private static List<Integer> signs(Score score) {
        return Layout.pages(score, 105, 140).stream().flatMap(page -> page.scene().ink().stream())
                .filter(Glyph.class::isInstance).map(Glyph.class::cast).filter(Glyph::noteAccidental)
                .map(Glyph::code).toList();
    }

    static void run(Path file) throws Exception {
        quarterTones(file);
        ties(file);
        staffMoves(file);
        enclosures(file);
    }

    private static void quarterTones(Path file) throws Exception {
        String note = "<note><pitch><step>F</step><alter>%s</alter><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type>%s</note>";
        String sharp = note.formatted("0.5", "");
        String natural = note.formatted("0", "");
        String xml = "<score-partwise><part><measure><attributes><key><fifths>1</fifths></key></attributes>"
                + sharp + sharp + note.formatted("1", "") + note.formatted("-1.5", "")
                + "</measure><measure>" + note.formatted("1.5", "<notations><tied type='start'/></notations>")
                + "</measure><measure>" + note.formatted("1.5", "<notations><tied type='stop'/></notations>")
                + natural + note.formatted("-0.5", "<accidental bracket='yes'>quarter-flat</accidental>")
                + "</measure></part></score-partwise>";
        var score = read(file, xml);
        var events = score.staves().get(0).get(0).events();
        if (events.get(1).alteration() != .5 || events.get(3).alteration() != -1.5
                || !signs(score).equals(List.of(0xe282, 0xe262, 0xe281, 0xe283, 0xe261, 0xe26c, 0xe280, 0xe26d)))
            throw new AssertionError("Quarter-tone changes, key reset, tied continuation and brackets " + signs(score));

        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc>%s</Note></Chord>";
        String sign = "<Accidental><subtype>accidental%s</subtype>%s</Accidental>";
        String nativeXml = "<museScore><Score><Staff id='1'><Measure><voice>"
                + chord.formatted(sign.formatted("QuarterToneFlatStein", ""))
                + chord.formatted(sign.formatted("ThreeQuarterTonesFlatZimmermann", ""))
                + chord.formatted(sign.formatted("QuarterToneSharpStein", "<visible>0</visible>"))
                + chord.formatted(sign.formatted("ThreeQuarterTonesSharpStein", "") + "<centOffset>150</centOffset>")
                + chord.formatted("") + "</voice></Measure></Staff></Score></museScore>";
        var nativeScore = read(file, nativeXml);
        var pitches = nativeScore.staves().get(0).get(0).events().stream().map(Event::alteration).toList();
        if (!pitches.equals(List.of(-.5, -1.5, .5, 1.5, 0.0))
                || !signs(nativeScore).equals(List.of(0xe280, 0xe281, 0xe283)))
            throw new AssertionError("Native offsets must not change ordinary accidental state");
    }

    private static void ties(Path file) throws Exception {
        String note = "<note><pitch><step>F</step>%s<octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type>%s</note>";
        String sharp = "<alter>1</alter>";
        String tie = "<notations><tied type='%s'/></notations>";
        String source = "<score-partwise><part><measure>" + note.formatted(sharp, tie.formatted("start"))
                + "</measure><measure><print new-system='yes'/>%s%s</measure></part></score-partwise>";
        String stop = note.formatted(sharp, tie.formatted("stop"));
        for (boolean raised : new boolean[]{true, false}) {
            String next = note.formatted(raised ? sharp : "", "");
            var score = read(file, source.formatted(stop, next + next));
            if (!signs(score).equals(List.of(0xe262, raised ? 0xe262 : 0xe261)))
                throw new AssertionError("Carried alteration must be restated once at the new attack");
        }
        String caution = "<accidental cautionary='yes'>sharp</accidental>";
        var written = read(file, source.formatted(note.formatted(sharp, caution + tie.formatted("stop")), ""));
        if (!signs(written).equals(List.of(0xe262, 0xe26a, 0xe262, 0xe26b)))
            throw new AssertionError("Preserve explicit reminders on tied notes");
    }

    private static void staffMoves(Path file) throws Exception {
        String chord = "<Chord>%s<durationType>quarter</durationType><Note><pitch>66</pitch><tpc>20</tpc>"
                + "<Accidental><subtype>accidentalSharp</subtype>%s</Accidental></Note></Chord>";
        String staff = "<Staff id='%d'><Measure><voice>%s</voice></Measure></Staff>";
        String move = "<staffMove>-1</staffMove>";
        String lower = staff.formatted(2, chord.formatted(move, ""));
        String rest = "<Rest><durationType>quarter</durationType></Rest>";
        for (String role : List.of("", "<role>1</role>", "<visible>0</visible>", "<bracket>2</bracket>")) {
            String upper = staff.formatted(1, rest + chord.formatted("", role));
            var score = read(file, "<museScore><Score>" + upper + lower + "</Score></museScore>");
            var expected = switch (role) {
                case "<role>1</role>" -> List.of(0xe262, 0xe262);
                // The upper voice is drawn before the moved lower voice.
                case "<bracket>2</bracket>" -> List.of(0xe26c, 0xe262, 0xe26d, 0xe262);
                default -> List.of(0xe262);
            };
            var actual = signs(score);
            if (!actual.equals(expected)) throw new AssertionError("Moved accidental " + role + actual);
        }
        var hidden = read(file, "<museScore><Score>" + staff.formatted(1, chord.formatted("", "<visible>0</visible>"))
                + "</Score></museScore>");
        if (!signs(hidden).isEmpty()) throw new AssertionError("Hidden accidental regenerated");
    }

    private static void enclosures(Path file) throws Exception {
        String note = "<note>%s<pitch><step>%s</step><alter>%d</alter><octave>4</octave></pitch>"
                + "<duration>4</duration><type>whole</type><accidental %s>%s</accidental></note>";
        var score = read(file, "<score-partwise><part><measure>"
                + note.formatted("", "C", 1, "parentheses='yes'", "sharp")
                + note.formatted("<chord/>", "D", -2, "editorial='yes'", "flat-flat")
                + "</measure></part></score-partwise>");
        var scene = Layout.engrave(score, 90);
        var glyphs = scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(Glyph::noteAccidental).sorted(java.util.Comparator.comparingDouble(Glyph::x)).toList();
        if (!glyphs.stream().map(Glyph::code).toList().equals(List.of(0xe26c, 0xe264, 0xe26d, 0xe26a, 0xe262, 0xe26b))
                || glyphs.get(2).x() + .31 >= glyphs.get(3).x())
            throw new AssertionError("Enclosed signs must have disjoint columns");
        double left = scene.anchors().stream().mapToDouble(Anchor::headX).min().orElseThrow();
        double right = scene.anchors().stream().mapToDouble(Anchor::headX).max().orElseThrow();
        if (right - left < 1.7 || glyphs.get(5).x() + .57 >= left - 1.18)
            throw new AssertionError("Whole seconds and ledger clearance");
    }
}
