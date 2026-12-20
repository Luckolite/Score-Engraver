package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Cancellation is a display policy. The incoming fifths always govern note spelling. */
final class KeySignatureTest {
    private static final int FLAT = 0xe260, NATURAL = 0xe261, SHARP = 0xe262;

    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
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
                .filter(g -> !g.noteAccidental() && g.code() >= FLAT && g.code() <= SHARP)
                .sorted(Comparator.comparingDouble(Glyph::x)).toList();
    }

    private static void expect(Scene scene, Integer... after) {
        List<Integer> codes = keys(scene).stream().skip(3).map(Glyph::code).toList();
        if (!codes.equals(List.of(after))) throw new AssertionError("Unexpected key glyphs " + codes);
    }
}
