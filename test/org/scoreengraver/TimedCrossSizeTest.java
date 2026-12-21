package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class TimedCrossSizeTest {
    private static final String START = "<measure><attributes><divisions>2</divisions><staves>2</staves>"
            + "<clef number='1'><sign>G</sign><line>2</line></clef><clef number='2'><sign>F</sign><line>4</line></clef></attributes>";
    private static final String UPPER = "<note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration>"
            + "<voice>1</voice><type>eighth</type><stem>down</stem><staff>1</staff><beam>begin</beam></note>";
    private static final String LOWER = "<note><pitch><step>C</step><octave>3</octave></pitch><duration>1</duration>"
            + "<voice>1</voice><type>eighth</type><stem>up</stem><staff>2</staff><beam>end</beam></note>";

    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        for (double rowFactor : new double[]{.7, 1, 1.4}) for (double local : new double[]{.6, 1, 1.3}) {
            mixed(rowFactor, local);
            singleton(rowFactor, local, true);
            if (local == 1) singleton(rowFactor, local, false);
        }
    }

    private static Notation.Stem stem(Score score, int staff, double x, double top) {
        var bar = score.staves().get(staff).get(0);
        var chord = Chord.plan(bar).get(0);
        var event = chord.event();
        return new Notation.Stem(x, top + chord.high(), top + chord.low(), chord.direction(), chord.size(),
                event, false, event, event.headScale(), false, null, List.of());
    }

    private static Notation.Stem physical(Notation.Stem stem, double factor, boolean timed) {
        return new Notation.Stem(stem.x() * factor, stem.high() * factor, stem.low() * factor,
                stem.direction(), stem.size() * factor, stem.note(), stem.division(), stem.baseNote(),
                stem.baseSize() * factor, stem.displacedRight(), null, stem.attachments(),
                timed ? stem.staffScale() * factor : stem.staffScale());
    }

    private static StaffSections sections(Score score) {
        var visible = new java.util.BitSet();
        visible.set(0, 2);
        return new StaffSections(score, 0, 1, visible, new java.util.BitSet());
    }

    private static CrossBeams cross() {
        var cross = new CrossBeams();
        cross.startRow(0, 0);
        cross.startRow(1, 0);
        cross.startRow(2, 0);
        return cross;
    }

    private static void mixed(double rowFactor, double local) throws Exception {
        var score = parse(START + UPPER + LOWER + "</measure>");
        double[] tops = {10, 30};
        double localTop = tops[0] / rowFactor;
        var upper = stem(score, 0, 20 / rowFactor, localTop).atStaff(new StaffCoordinates(20 / rowFactor, localTop, local));
        var lower = stem(score, 1, 34, tops[1]);
        var cross = cross();
        cross.add(0, 0, localTop, upper, rowFactor, true);
        cross.add(0, 1, tops[1], lower, 1, false);
        var ink = new ArrayList<Ink>();
        cross.draw(ink, tops, sections(score));
        var shafts = ink.stream().filter(Line.class::isInstance).map(Line.class::cast).filter(Line::stem).toList();
        var beams = ink.stream().filter(Beam.class::isInstance).map(Beam.class::cast).toList();
        check(shafts.size() == 2 && beams.size() == 1, "mixed cross-staff pair remains one beam with both shafts");
        var expected = physical(upper, rowFactor, true);
        check(Math.abs(shafts.get(0).x() - expected.axis()) < 1e-9
                && Math.abs(shafts.get(0).thickness() - expected.width()) < 1e-9
                && Math.abs(shafts.get(1).x() - lower.axis()) < 1e-9,
                "mixed cross-staff shafts retain actual positions and scale");
        for (Line shaft : shafts) {
            var beam = beams.get(0);
            double center = beam.yAt(shaft.x()) + beam.thickness() / 2;
            check(Math.abs(shaft.endY() - center) <= beam.thickness(), "both mixed shaft tips meet the same strip");
        }
    }

    private static void singleton(double rowFactor, double local, boolean timed) throws Exception {
        String hide = "<attributes><staff-details number='2' print-object='no' print-spacing='no'/></attributes>";
        var score = parse(START + UPPER + hide + LOWER + "</measure>");
        double[] tops = {10, 30};
        double localTop = tops[0] / rowFactor;
        var upper = stem(score, 0, 20 / rowFactor, localTop).atStaff(new StaffCoordinates(20 / rowFactor, localTop, local));
        var lower = stem(score, 1, 34, tops[1]);
        var cross = cross();
        cross.add(0, 0, localTop, upper, rowFactor, timed);
        cross.add(0, 1, tops[1], lower, 1, false);
        var actual = new ArrayList<Ink>();
        cross.draw(actual, tops, sections(score));
        var expected = new ArrayList<Ink>();
        Notation.flush(expected, new ArrayList<>(List.of(physical(upper, rowFactor, timed))), tops[0]);
        check(actual.equals(expected), "isolated cross flag consumes retained timed magnification or legacy ordinary cue behavior");
        var preview = CrossBeams.previewTip(upper, localTop, 4);
        var original = stem(score, 0, 20 / rowFactor, localTop);
        double originalPreview = CrossBeams.previewTip(original, localTop, 4);
        check(Math.abs(preview - (localTop + (originalPreview - localTop) * local)) < 1e-9,
                "cross-stem conservative preview uses local staff scale");
    }
}
