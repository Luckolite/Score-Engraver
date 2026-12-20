package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Scene.*;

final class HeadParenthesesTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static List<Glyph> glyphs(Scene scene, int code) {
        return scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> g.code() == code).toList();
    }

    private static Scene xml(String notes) throws Exception {
        String source = "<score-partwise><part><measure><attributes><divisions>2</divisions></attributes>"
                + notes + "</measure></part></score-partwise>";
        return Layout.engrave(MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))), 100);
    }

    private static Scene nativeChord(String notes) throws Exception {
        String source = "<museScore><Score><Staff id='1'><Measure><voice><Chord><durationType>quarter</durationType>"
                + notes + "</Chord></voice></Measure></Staff></Score></museScore>";
        var root = Xml.parse(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        return Layout.engrave(MuseScore.read(root, null), 100);
    }

    static void run() throws Exception {
        String pair = "<notehead parentheses='yes'>normal</notehead>";
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration>"
                + "<type>quarter</type>" + pair + "</note>";
        var second = xml(note + note.replace("<note>", "<note><chord/>").replace(">C<", ">D<"));
        var left = glyphs(second, HeadParentheses.OPEN);
        var right = glyphs(second, HeadParentheses.CLOSE);
        check(left.size() == 2 && right.size() == 2, "separate pairs around displaced seconds");
        for (var head : glyphs(second, 0xe0a4)) {
            check(left.stream().allMatch(g -> g.x() + .436 * g.scale() < head.x()), "left clears both heads");
            check(right.stream().allMatch(g -> g.x() - .144 * g.scale() > head.x() + 1.18 * head.scale()),
                    "right clears both heads");
        }
        var flag = xml(note.replace(">quarter<", ">eighth<").replace(">2</duration>", ">1</duration>")
                .replace(pair, "<stem>up</stem>" + pair));
        var hook = glyphs(flag, 0xe240).get(0);
        Glyph close = glyphs(flag, HeadParentheses.CLOSE).get(0);
        check(hook.y() + hook.reach(1) < close.y() - close.reach(-1), "clear the up flag");
        var dotted = xml(note.replace(">2</duration>", ">3</duration>").replace("<octave>", "<alter>1</alter><octave>")
                .replace(pair, "<dot/><accidental>sharp</accidental>" + pair));
        check(glyphs(dotted, HeadParentheses.OPEN).get(0).x() < glyphs(dotted, 0xe262).get(0).x()
                && glyphs(dotted, HeadParentheses.CLOSE).get(0).x() > glyphs(dotted, 0xe1e7).get(0).x() + .4,
                "include written sharp and dot");
        var drum = xml(note.replace("<pitch><step>C</step><octave>4</octave></pitch>",
                "<unpitched><display-step>B</display-step><display-octave>4</display-octave></unpitched>")
                .replace(">normal<", ">x<"));
        check(glyphs(drum, 0xe0a9).size() == 1 && glyphs(drum, HeadParentheses.OPEN).size() == 1,
                "parenthesized percussion preserves cross head");

        String c = "<Note><pitch>60</pitch><tpc>14</tpc></Note>";
        var ghost = nativeChord(c.replace("<Note>", "<Note><ghost>1</ghost>"));
        check(glyphs(ghost, HeadParentheses.OPEN).size() == 1, "native ghost");
        var legacy = nativeChord(c.replace("<Note>", "<Note><Symbol><name>noteheadParenthesisRight</name></Symbol>"));
        check(glyphs(legacy, HeadParentheses.OPEN).isEmpty() && glyphs(legacy, HeadParentheses.CLOSE).size() == 1,
                "one-sided legacy symbol");
        var group = nativeChord(c + "<Note><pitch>64</pitch><tpc>18</tpc></Note>"
                + "<NoteParenGroup><Notes><NoteIdx>0</NoteIdx><NoteIdx>1</NoteIdx></Notes></NoteParenGroup>");
        var groupLeft = glyphs(group, HeadParentheses.OPEN);
        check(group.anchors().size() == 2 && groupLeft.size() == 1 && groupLeft.get(0).reach(1) > 1.2,
                "one tall pair spans both members");
    }
}
