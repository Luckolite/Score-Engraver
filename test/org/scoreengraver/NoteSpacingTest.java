package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

/** Invisible notes can carry timing without occupying independently printed spacing. */
final class NoteSpacingTest {
    private static final String ATTRIBUTES = "<measure><attributes><divisions>16</divisions><time><beats>4</beats>"
            + "<beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>";
    private static final String QUARTER = "<note><pitch><step>C</step><octave>5</octave></pitch><duration>16</duration><type>quarter</type></note>";
    private static final String HIDDEN = "<note print-object='no' print-spacing='no'><pitch><step>D</step><octave>4</octave></pitch>"
            + "<duration>1</duration><type>64th</type></note>";

    static void run() throws Exception {
        denseHidden();
        openingAndClosingSilence();
        printedOverrides();
        clefBoundaries();
        hiddenChordMember();
    }

    private static void denseHidden() throws Exception {
        String attributes = "<measure><attributes><divisions>16</divisions><time><beats>4</beats><beat-type>4</beat-type>"
                + "</time><staves>2</staves><clef number='1'><sign>G</sign><line>2</line></clef>"
                + "<clef number='2'><sign>F</sign><line>4</line></clef></attributes>";
        String upper = QUARTER.replace("</note>", "<staff>1</staff></note>").repeat(4);
        String lower = "<note print-object='no' print-spacing='no'><pitch><step>D</step><octave>4</octave></pitch>"
                + "<duration>1</duration><voice>2</voice><type>64th</type><staff>2</staff></note>";
        String begin = attributes + upper + "<backup><duration>64</duration></backup>";
        Score forward = parse(begin + "<forward><duration>64</duration><voice>2</voice><staff>2</staff></forward></measure>");
        Score invisible = parse(begin + lower.repeat(64) + "</measure>");
        Score reserved = parse(begin + lower.replace("print-spacing='no'", "print-spacing='yes'").repeat(64) + "</measure>");
        check(visible(forward).equals(visible(invisible)), "hidden no-spacing subdivisions cannot widen the visible staff");
        check(!visible(forward).equals(visible(reserved)), "explicitly reserved hidden notes retain rhythmic spacing");
        check(Layout.engrave(invisible, 100).anchors().size() == 68, "all hidden subdivisions still have playback anchors");
        var ordinary = parse(ATTRIBUTES + QUARTER.repeat(4) + "</measure>");
        var noSpacing = parse(ATTRIBUTES + QUARTER.replace("<note>", "<note print-spacing='no'>").repeat(4) + "</measure>");
        check(visible(ordinary).equals(visible(noSpacing)), "visible notes keep their normal spacing");
    }

    private static void openingAndClosingSilence() throws Exception {
        String forward = "<forward><duration>32</duration></forward>";
        List<Double> leading = null, trailing = null;
        for (boolean start : List.of(true, false)) {
            String silent = HIDDEN.repeat(32), notes = QUARTER.repeat(2);
            Score written = parse(ATTRIBUTES + (start ? silent + notes : notes + silent) + "</measure>");
            Score implicit = parse(ATTRIBUTES + (start ? forward + notes : notes + forward) + "</measure>");
            var positions = visible(written);
            check(positions.equals(visible(implicit)), "hidden no-spacing and forward intervals have the same printed note positions");
            var scene = Layout.engrave(written.withLastSystemFillLimit(1), 240);
            check(scene.anchors().size() == 34, "all leading or trailing hidden anchors survive");
            double previous = Double.NEGATIVE_INFINITY;
            for (Anchor anchor : scene.anchors()) {
                check(anchor.x() >= previous, "hidden anchor coordinates retain musical order");
                previous = anchor.x();
            }
            if (start) leading = positions;
            else trailing = positions;
        }
        check(leading.get(0) > trailing.get(0), "written leading silence reserves elapsed space before the first note");
        var allHidden = Layout.engrave(parse(ATTRIBUTES + HIDDEN.repeat(64) + "</measure>"), 100);
        check(allHidden.anchors().size() == 64 && allHidden.anchors().stream().allMatch(a -> Double.isFinite(a.x())),
                "a fully hidden measure retains all source anchor positions");
        check(Scene.leaves(allHidden.ink()).noneMatch(op -> op instanceof Glyph glyph && Notehead.radius(glyph.code()) > 0),
                "the fully unprinted measure contains no notehead ink");
    }

    private static void printedOverrides() throws Exception {
        String marked = "<note print-object='no' print-spacing='no' print-dot='yes' print-leger='yes' print-lyric='yes'>"
                + "<pitch><step>E</step><octave>6</octave></pitch><duration>12</duration><type>eighth</type><dot/>"
                + "<lyric><text>Anchor</text></lyric></note>";
        Scene scene = Layout.engrave(parse(ATTRIBUTES + QUARTER + marked + "<forward><duration>4</duration></forward>"
                + QUARTER.repeat(2) + "</measure>"), 100);
        check(Scene.leaves(scene.ink()).anyMatch(op -> op instanceof Glyph g && g.code() == 0xe1e7),
                "explicit printed dot survives on a hidden attack");
        check(Scene.leaves(scene.ink()).anyMatch(op -> op instanceof Line l && l.role() == LineRole.LEDGER),
                "explicit printed ledgers survive on a hidden attack");
        check(Scene.leaves(scene.ink()).anyMatch(op -> op instanceof Caption c && c.text().equals("Anchor")),
                "explicit printed lyric survives on a hidden attack");
    }

    private static void clefBoundaries() throws Exception {
        String invisible = QUARTER.replace("<note>", "<note print-object='no' print-spacing='no'>");
        String clef = "<attributes><clef><sign>F</sign><line>4</line></clef></attributes>";
        for (String body : List.of(QUARTER + invisible + clef + QUARTER.repeat(2) + "</measure>",
                QUARTER + invisible.repeat(3) + "</measure><measure>" + clef + QUARTER.repeat(4) + "</measure>"))
            check(!Layout.engrave(parse(ATTRIBUTES + body), 100).anchors().isEmpty(),
                    "no-spacing notes are compatible with inline and courtesy clef spacing");
    }

    private static void hiddenChordMember() throws Exception {
        String member = "<note print-object='no' print-spacing='no'><chord/><pitch><step>A</step><octave>6</octave></pitch>"
                + "<duration>16</duration><type>quarter</type></note>";
        Score single = parse(ATTRIBUTES + QUARTER.repeat(4) + "</measure>");
        Score chord = parse(ATTRIBUTES + QUARTER + member + QUARTER.repeat(3) + "</measure>");
        check(visible(single).equals(visible(chord)), "a hidden chord member does not change its visible sibling's spacing");
        check(Layout.engrave(chord, 100).anchors().size() == 5, "hidden chord member retains its indexed anchor");
    }

    private static List<Double> visible(Score score) {
        Scene scene = Layout.engrave(score.withLastSystemFillLimit(1), 240);
        return scene.anchors().stream().filter(anchor -> score.staves().get(anchor.staff()).get(anchor.bar())
                .events().get(anchor.index()).visible()).map(Anchor::x).toList();
    }
}
