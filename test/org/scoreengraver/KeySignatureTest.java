package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Cancellation is a display policy. The incoming fifths always govern note spelling. */
final class KeySignatureTest {
    private static final int FLAT = 0xe260, NATURAL = 0xe261, SHARP = 0xe262;

    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        customKeys();
        expect(nativeScene(0, -1), FLAT);
        expect(nativeScene(1, -1), NATURAL, NATURAL, FLAT);
        expect(nativeScene(2, -1), FLAT, NATURAL, NATURAL);
        expect(nativeScene(2, 1), NATURAL, NATURAL, NATURAL, SHARP);
        for (int mode = 0; mode < 3; mode++) expect(nativeScene(mode, 0), NATURAL, NATURAL, NATURAL);

        expect(xmlScene("", false), FLAT);
        expect(xmlScene("left", false), NATURAL, NATURAL, FLAT);
        expect(xmlScene("right", false), FLAT, NATURAL, NATURAL);
        Scene leading = xmlScene("before-barline", false);
        expect(leading, NATURAL, NATURAL, FLAT);
        List<Glyph> keys = keys(leading);
        if (leading.ink().stream().noneMatch(op -> op instanceof Line l && l.x() == l.endX()
                && !l.stem() && l.x() > keys.get(4).x() && l.x() < keys.get(5).x()))
            throw new AssertionError("Cancellation should precede the barline");
        for (String side : List.of("left", "right", "before-barline")) {
            Scene split = xmlScene(side, true);
            if (keys(split).stream().filter(g -> g.code() == NATURAL).count() != 2)
                throw new AssertionError("Courtesy naturals must appear exactly once");
        }
    }

    private static void customKeys() throws Exception {
        Scene xml = Layout.engrave(ScoreFiles.read(Path.of("examples/custom-keys.musicxml")), 140);
        List<Glyph> signs = keys(xml);
        if (!signs.stream().map(Glyph::code).toList().equals(List.of(SHARP, FLAT, NATURAL, NATURAL, 0xe282))
                || Math.abs(signs.get(0).y() - signs.get(1).y() - 1.5) > .001
                || Math.abs(signs.get(0).y() - signs.get(2).y()) > .001)
            throw new AssertionError("Mixed key signs, explicit octave or cancellation: " + signs);
        expectNotes(xml, NATURAL, SHARP, NATURAL, FLAT, NATURAL, 0xe282);

        // Clear the local F natural when the key changes at beat three,
        // even though both custom keys have a nominal fifths count of zero.
        String note = "<note><pitch><step>F</step><alter>%d</alter><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type></note>";
        String key = "<attributes><key><key-step>F</key-step><key-alter>%d</key-alter></key></attributes>";
        String inline = "<score-partwise><part><measure>" + key.formatted(1)
                + note.formatted(1) + note.formatted(0) + key.formatted(-1)
                + note.formatted(-1) + note.formatted(0) + "</measure></part></score-partwise>";
        Scene changed = Layout.engrave(MusicXml.read(Xml.parse(stream(inline))), 105);
        expectNotes(changed, NATURAL, NATURAL);
        if (!keys(changed).stream().map(Glyph::code).toList().equals(List.of(SHARP, FLAT)))
            throw new AssertionError("Inline custom key did not change");

        String nativeXml = """
                <museScore><Score><Staff id="1"><Measure><voice>
                <KeySig><concertKey>%d</concertKey><custom>1</custom>
                <CustDef><sym>accidentalSharp</sym><def degree="3" octAlt="1"/></CustDef>
                <CustDef><sym>accidentalFlat</sym><def degree="6" octAlt="0"/></CustDef></KeySig>
                <Chord><durationType>half</durationType><Note><pitch>66</pitch><tpc>20</tpc></Note></Chord>
                <Chord><durationType>half</durationType><Note><pitch>70</pitch><tpc>12</tpc></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        Scene mixed = Layout.engrave(MuseScore.read(Xml.parse(stream(nativeXml.formatted(0))), null), 105);
        List<Glyph> marks = keys(mixed);
        if (marks.size() != 2 || marks.get(0).code() != SHARP || marks.get(1).code() != FLAT
                || Math.abs(marks.get(0).y() - marks.get(1).y() - 1.5) > .001)
            throw new AssertionError("Native custom key order or octave: " + marks);
        expectNotes(mixed);
        Scene transposed = Layout.engrave(MuseScore.read(Xml.parse(stream(nativeXml.formatted(2))), null), 105);
        if (!keys(transposed).stream().map(Glyph::code).toList().equals(List.of(SHARP, SHARP)))
            throw new AssertionError("Native base key should retain F sharp and add G sharp");
        expectNotes(transposed, FLAT);
    }

    private static void expectNotes(Scene scene, Integer... expected) {
        var actual = scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(Glyph::noteAccidental).sorted(Comparator.comparingDouble(Glyph::x)).map(Glyph::code).toList();
        if (!actual.equals(List.of(expected))) throw new AssertionError("Unexpected note signs " + actual);
    }

    private static Scene nativeScene(int mode, int next) throws Exception {
        String measure = "<Measure><voice><KeySig><concertKey>%d</concertKey></KeySig>"
                + "<Rest><durationType>measure</durationType></Rest></voice></Measure>";
        String xml = "<museScore><Score><Style><keySigNaturals>" + mode + "</keySigNaturals></Style>"
                + "<Staff id='1'>" + measure.formatted(-3) + measure.formatted(next) + "</Staff></Score></museScore>";
        return Layout.engrave(MuseScore.read(Xml.parse(stream(xml)), null), 105);
    }

    private static Scene xmlScene(String side, boolean split) throws Exception {
        String rest = "<note><rest measure='yes'/><duration>4</duration><type>whole</type></note>";
        String cancel = side.isEmpty() ? "" : "<cancel location='" + side + "'>-3</cancel>";
        String xml = "<score-partwise><part><measure><attributes><key><fifths>-3</fifths></key></attributes>"
                + rest + "</measure><measure>" + (split ? "<print new-system='yes'/>" : "")
                + "<attributes><key>" + cancel + "<fifths>-1</fifths></key></attributes>"
                + rest + "</measure></part></score-partwise>";
        return Layout.engrave(MusicXml.read(Xml.parse(stream(xml))), 105);
    }

    private static ByteArrayInputStream stream(String xml) {
        return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
    }

    private static List<Glyph> keys(Scene scene) {
        return scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(g -> !g.noteAccidental() && g.code() >= FLAT && g.code() <= 0xe283)
                .sorted(Comparator.comparingDouble(Glyph::x)).toList();
    }

    private static void expect(Scene scene, Integer... after) {
        List<Integer> codes = keys(scene).stream().skip(3).map(Glyph::code).toList();
        if (!codes.equals(List.of(after))) throw new AssertionError("Unexpected key glyphs " + codes);
    }
}
