package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class TimedTabSizeTest {
    private static final String HEADER = """
            <museScore version="4.70"><Score><Part><Staff id="1">
            <StaffType group="tablature"><lines>6</lines><lineDistance>1.5</lineDistance>
            <stemsThrough>%d</stemsThrough><stemless>%d</stemless><minimStyle>%d</minimStyle>
            </StaffType><defaultClef>TAB</defaultClef></Staff></Part><Staff id="1">
            <Measure><voice><TimeSig><sigN>2</sigN><sigD>4</sigD></TimeSig>
            """;
    private static final String CLOSE = "</voice></Measure></Staff></Score></museScore>";
    private static final String HALF = "<Chord><durationType>half</durationType><duration>1/4</duration>%s"
            + "<Note><pitch>%d</pitch><tpc>%d</tpc><string>%d</string><fret>0</fret></Note></Chord>";
    private static final String PAIR = "<TremoloTwoChord><subtype>c16</subtype></TremoloTwoChord>";

    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        pairedTremolo();
        beamAndDots();
    }

    private static void pairedTremolo() throws Exception {
        for (int through = 0; through < 2; through++) for (int stemless = 0; stemless < 2; stemless++) {
            for (int minim = 0; minim < 3; minim++) {
                var bar = nativeScore(HEADER.formatted(through, stemless, minim) + HALF.formatted(PAIR, 64, 18, 0)
                        + HALF.formatted("",55,15,2) + CLOSE).staves().get(0).get(0);
                var tab = bar.tabStyle();
                double top = 10, bottom = top + bar.height();
                var a = new TabRhythm.Attack(bar.events().get(0), 20, top, top, List.of());
                var b = new TabRhythm.Attack(bar.events().get(1), 35, top + 3, top + 3, List.of());
                var original = new ArrayList<Ink>();
                TabRhythm.pair(original, tab, a, b, top, bottom);
                for (double firstScale : new double[]{.6, 1, 1.3}) for (double lastScale : new double[]{.6, 1, 1.3}) {
                    var ink = new ArrayList<Ink>();
                    TabRhythm.pairScaled(ink, tab, new TabRhythm.PlacedAttack(a, new StaffCoordinates(a.x(), top, firstScale), bottom),
                            new TabRhythm.PlacedAttack(b, new StaffCoordinates(b.x(), top, lastScale), bottom), top);
                    if (firstScale == 1 && lastScale == 1) check(ink.equals(original), "unit local scales preserve existing paired TAB ink");
                    var strips = ink.stream().filter(Beam.class::isInstance).map(Beam.class::cast)
                            .filter(beam -> beam.stroke() == Stroke.ALTERNATING).toList();
                    var stems = ink.stream().filter(Line.class::isInstance).map(Line.class::cast).filter(Line::stem).toList();
                    check(strips.size() == 2 && stems.size() == (stemless == 1 || minim == 0 ? 0 : 2),
                            "mixed staff sizes retain two alternating strokes and authored stem policy");
                    if (!stems.isEmpty()) {
                        check(stems.get(0).x() == a.x() && stems.get(1).x() == b.x(), "both mixed-size stems retain their own attack column");
                        check(Math.abs(stems.get(0).thickness() - Chord.stemWidth(a.note()) * firstScale) < 1e-10
                                && Math.abs(stems.get(1).thickness() - Chord.stemWidth(b.note()) * lastScale) < 1e-10,
                                "each paired TAB shaft uses its own magnification");
                    }
                    double size = Math.max(firstScale, lastScale);
                    check(Math.abs(strips.get(0).thickness() - original.stream().filter(Beam.class::isInstance).map(Beam.class::cast)
                            .filter(beam -> beam.stroke() == Stroke.ALTERNATING).findFirst().orElseThrow().thickness() * size) < 1e-10,
                            "shared alternating strokes take the larger local staff thickness");
                }
            }
        }
    }

    private static void beamAndDots() throws Exception {
        String note = "<Chord><BeamMode>no</BeamMode><durationType>eighth</durationType><dots>2</dots>"
                + "<Note><pitch>64</pitch><tpc>18</tpc><string>0</string><fret>0</fret></Note></Chord>";
        for (int through = 0; through < 2; through++) {
            var bar = nativeScore(HEADER.formatted(through, 0, 2) + note + CLOSE).staves().get(0).get(0);
            var tab = bar.tabStyle();
            var event = bar.events().get(0);
            int sign = tab.direction(event.stem());
            double x = 20, top = 10, base = tab.stemStart(top, top + bar.height(), top, top, sign);
            var stem = new Notation.Stem(x - sign * Chord.stemOffset(event), base, base, sign, 1, event,
                    false, event, 0, false, null);
            var shape = event.style().beamShape();
            double unscaledLength = TabRhythm.beamLength(bar, stem, top, 1, 1, shape, false);
            var reference = new ArrayList<Ink>();
            TabRhythm.deferredDots(reference, tab, stem, true);
            for (double scale : new double[]{.6, 1.3}) {
                var coordinates = new StaffCoordinates(x, top, scale);
                var scaledStem = stem.atStaff(coordinates);
                double actual = TabRhythm.beamLength(bar, scaledStem, top, scale, 1, shape, false);
                check(Math.abs(actual - unscaledLength * scale) < 1e-9, "tab flag and beam stem reach scale with local grid");
                var scaled = new ArrayList<Ink>();
                TabRhythm.deferredDots(scaled, tab, scaledStem, true);
                check(scaled.size() == reference.size(), "deferred augmentation dot policy preserved");
                for (int i = 0; i < scaled.size(); i++) {
                    Glyph expected = (Glyph) coordinates.ink(reference.get(i));
                    Glyph actualDot = (Glyph) scaled.get(i);
                    check(Math.abs(expected.x() - actualDot.x()) < 1e-10
                            && Math.abs(expected.y() - actualDot.y()) < 1e-10
                            && Math.abs(expected.scale() - actualDot.scale()) < 1e-10,
                            "deferred TAB dots align with scaled shaft and retain local glyph size");
                }
            }
        }
    }
}
