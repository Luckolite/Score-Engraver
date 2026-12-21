package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

/** A cutaway between two printed attacks preserves score anchors and clips sustained notation. */
final class TimedStaffInkTest {
    static void run() throws Exception {
        clippedSpans();
        fullyHiddenSpans();
        splitBeam();
        crossMeasureBeam();
        trailingGrace();
        twoStaffMatrix();
    }

    private static void clippedSpans() throws Exception {
        String hide = "<attributes><staff-details print-object='no' print-spacing='yes'/></attributes>";
        String show = "<attributes><staff-details print-object='yes'/></attributes>";
        String note = "<note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration><type>quarter</type>";
        String opening = "<notations><slur type='start' number='1'/></notations><lyric><text>One</text><extend type='start'/></lyric></note>";
        String hidden = "<lyric><text>Hidden</text><extend type='stop'/></lyric></note>";
        String ending = "<notations><slur type='stop' number='1'/></notations><lyric><text>Four</text></lyric></note>";
        String start = "<measure><attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time>"
                + "<clef><sign>G</sign><line>2</line></clef></attributes>";
        String crescendo = "<direction placement='below'><direction-type><wedge type='crescendo'/></direction-type></direction>";
        String stop = "<direction placement='below'><direction-type><wedge type='stop'/></direction-type></direction>";
        Score score = parse(start + crescendo + note + opening + hide + note + hidden + note + "</note>"
                + show + note + ending + stop + "</measure>");
        Scene scene = Layout.engrave(score, 82);
        Scene all = Layout.engrave(score.withStaffVisibility(StaffVisibility.ALL), 82);
        check(scene.anchors().size() == 4 && scene.anchors().equals(all.anchors()), "cutaway preserves all four attack anchors");
        var heads = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(glyph -> Notehead.radius(glyph.code()) > 0).toList();
        check(heads.size() == 2, "only attacks in printed intervals are engraved");
        var rules = Scene.leaves(scene.ink()).filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.STAFF).toList();
        check(rules.size() == 10, "two independent five-line rule runs");
        double hiddenX = scene.anchors().get(2).x();
        check(rules.stream().noneMatch(line -> line.x() < hiddenX && line.endX() > hiddenX), "staff rules stop at the cutaway");
        var lyrics = Scene.leaves(scene.ink()).filter(Caption.class::isInstance).map(Caption.class::cast)
                .filter(caption -> caption.role() == Credits.Role.LYRIC).map(caption -> caption.content().value()).toList();
        check(lyrics.equals(List.of("One", "Four")), "hidden syllable updates links without drawing text");
        var clips = scene.ink().stream().filter(Clipped.class::isInstance).map(Clipped.class::cast).toList();
        check(clips.stream().anyMatch(clip -> clip.item() instanceof Curve && clip.ranges().size() == 2),
                "a slur across the gap retains its shape and both visible pieces");
        check(clips.stream().anyMatch(clip -> clip.item() instanceof Hairpin && clip.ranges().size() == 2),
                "a hairpin across the gap retains both visible pieces");
        String slurStart = "<notations><slur type='start' number='1'/></notations></note>";
        String slurEnd = "<notations><slur type='stop' number='1'/></notations></note>";
        Score hiddenSlur = parse(start + note + "</note>" + hide + note + slurStart + note + slurEnd
                + show + note + "</note></measure>");
        var hiddenScene = Layout.engrave(hiddenSlur, 82);
        check(Scene.leaves(hiddenScene.ink()).noneMatch(Curve.class::isInstance),
                "a slur wholly inside a timed cutaway has no rendered segment");
        check(SlurAudit.segmentCountMatches(hiddenSlur, 0, 1)
                        && !SlurAudit.segmentCountMatches(hiddenSlur, 2, 1)
                        && !SlurAudit.segmentCountMatches(hiddenSlur.withStaffVisibility(StaffVisibility.ALL), 0, 1),
                "slur endpoint count allows hidden timed fragments only while authored visibility applies");
    }

    private static void fullyHiddenSpans() throws Exception {
        String hide = "<attributes><staff-details print-object='no'/></attributes>";
        String show = "<attributes><staff-details print-object='yes'/></attributes>";
        String start = "<measure><attributes><divisions>2</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>";
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>eighth</type>";
        String first = note + "<notations><slur type='start' number='1'/></notations></note>";
        String last = note + "<notations><slur type='stop' number='1'/></notations></note>";
        String concealedStart = note + "<notations><slur type='start' number='2'/></notations></note>";
        String concealedEnd = note + "<notations><slur type='stop' number='2'/></notations></note>";
        String wedge = "<direction placement='below'><direction-type><wedge type='crescendo' number='1'/></direction-type></direction>";
        String stop = wedge.replace("crescendo", "stop");
        Score score = parse(start + first + note + "</note>" + hide + concealedStart + wedge + note + "</note>" + note
                + "</note>" + stop + concealedEnd + show + note + "</note>" + last + "</measure>");
        Score nextBar = parse(start + first + note + "</note>" + hide + concealedStart + wedge + note + "</note>" + note
                + "</note>" + stop + concealedEnd + show + note + "</note>" + last
                + "</measure><measure>" + note + "</note></measure>");
        check(StaffSections.hasTimedGap(nextBar, 0, 1) && !StaffSections.hasTimedGap(nextBar, 1, 2),
                "only the affected measure range may omit authored timed fragments");
        Scene scene = Layout.engrave(score, 100);
        long slurs = Scene.leaves(scene.ink()).filter(Curve.class::isInstance).count();
        check(slurs == 1 && Scene.leaves(scene.ink()).noneMatch(Hairpin.class::isInstance),
                "wholly hidden spans do not add visible curves or wedges");
        check(SpanAudit.timedOmissions(score) == 2, "span audit recognizes concealed source fragments and retains exact visible count");
        Score visible = score.withStaffVisibility(StaffVisibility.ALL);
        check(SpanAudit.timedOmissions(visible) == 0, "forcing all staves visible restores exact imported span counts");
    }
    private static void splitBeam() throws Exception {
        String hide = "<attributes><staff-details print-object='no'/></attributes>";
        String show = "<attributes><staff-details print-object='yes'/></attributes>";
        String start = "<measure><attributes><divisions>2</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>";
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>eighth</type><beam number='1'>%s</beam></note>";
        String begin = String.format(note, "begin"), middle = String.format(note, "continue"), end = String.format(note, "end");
        Scene scene = Layout.engrave(parse(start + begin + middle + hide + middle.repeat(4) + show + middle + end + "</measure>"), 82);
        check(scene.anchors().size() == 8, "all written eighth-note anchors survive cutaway");
        var beams = Scene.leaves(scene.ink()).filter(Beam.class::isInstance).map(Beam.class::cast)
                .filter(beam -> beam.stroke() == Stroke.BEAM).toList();
        check(beams.size() == 2, "the visible attacks form two separate rhythmic beams");
        double hidden = scene.anchors().get(3).x();
        check(beams.stream().noneMatch(beam -> beam.x() < hidden && beam.endX() > hidden), "no beam crosses the hidden interval");
    }

    private static void crossMeasureBeam() throws Exception {
        String hide = "<attributes><staff-details print-object='no'/></attributes>";
        String show = "<attributes><staff-details print-object='yes'/></attributes>";
        String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<type>eighth</type><beam number='1'>%s</beam></note>";
        String begin = String.format(note, "begin"), middle = String.format(note, "continue"), end = String.format(note, "end");
        String start = "<measure><attributes><divisions>2</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>";
        String first = start + begin + middle.repeat(7) + "</measure>";
        String second = "<measure>" + middle.repeat(2) + hide + middle.repeat(4) + show + middle.repeat(2) + "</measure>";
        String third = "<measure>" + middle.repeat(7) + end + "</measure>";
        Scene scene = Layout.engrave(parse(first + second + third), 160);
        var beams = Scene.leaves(scene.ink()).filter(Beam.class::isInstance).map(Beam.class::cast)
                .filter(beam -> beam.stroke() == Stroke.BEAM).toList();
        double incoming = (scene.anchors().get(7).x() + scene.anchors().get(8).x()) / 2;
        double outgoing = (scene.anchors().get(15).x() + scene.anchors().get(16).x()) / 2;
        double hidden = scene.anchors().get(11).x();
        check(beams.size() == 2 && beams.stream().anyMatch(beam -> beam.x() < incoming && beam.endX() > incoming)
                && beams.stream().anyMatch(beam -> beam.x() < outgoing && beam.endX() > outgoing),
                "both visible cross-measure connections survive the cutaway");
        check(beams.stream().noneMatch(beam -> beam.x() < hidden && beam.endX() > hidden),
                "a written beam crossing both boundaries still splits at the invisible interval");
        String tailStart = start.replace("<divisions>2", "<divisions>4");
        String tailFirst = (begin + middle.repeat(7)).replace("<duration>1", "<duration>2");
        String tailNext = (middle.repeat(7) + end).replace("<duration>1", "<duration>2");
        Scene gap = Layout.engrave(parse(tailStart + tailFirst + "<backup><duration>1</duration></backup>"
                + hide + "<forward><duration>1</duration></forward></measure><measure>" + show + tailNext + "</measure>"), 160);
        double boundary = (gap.anchors().get(7).x() + gap.anchors().get(8).x()) / 2;
        check(Scene.leaves(gap.ink()).filter(Beam.class::isInstance).map(Beam.class::cast)
                .filter(beam -> beam.stroke() == Stroke.BEAM)
                .noneMatch(beam -> beam.x() < boundary && beam.endX() > boundary),
                "a cutaway after the final attack disconnects the beam at the measure boundary");
    }
    private static void trailingGrace() throws Exception {
        String hide = "<attributes><staff-details print-object='no'/></attributes>";
        String show = "<attributes><staff-details print-object='yes'/></attributes>";
        String note = "<note><pitch><step>C</step><octave>5</octave></pitch><duration>1</duration><type>quarter</type></note>";
        String grace = "<note><grace/><pitch><step>D</step><octave>5</octave></pitch><type>eighth</type></note>";
        String start = "<measure><attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>";
        Scene scene = Layout.engrave(parse(start + note + hide + note + show + note.repeat(2) + hide + grace + "</measure>"), 82);
        check(scene.anchors().size() == 5, "trailing grace retains its source anchor");
        long heads = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(glyph -> Notehead.radius(glyph.code()) > 0).count();
        check(heads == 4, "a trailing grace shares the final printed interval before a boundary change");
    }

    private static void twoStaffMatrix() throws Exception {
        for (int hiddenStaff : List.of(1, 2)) for (int size : List.of(100, 75))
            for (String spacing : List.of("yes", "no")) for (int begin : List.of(1, 2)) {
                String start = "<measure><attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type>"
                        + "</time><staves>2</staves><clef number='1'><sign>G</sign><line>2</line></clef>"
                        + "<clef number='2'><sign>F</sign><line>4</line></clef><staff-details number='" + hiddenStaff
                        + "'><staff-size>" + size + "</staff-size></staff-details></attributes>";
                String hide = "<attributes><staff-details number='" + hiddenStaff + "' print-object='no' print-spacing='"
                        + spacing + "'/></attributes>";
                String show = "<attributes><staff-details number='" + hiddenStaff + "' print-object='yes'/></attributes>";
                StringBuilder xml = new StringBuilder(start);
                for (int staff : List.of(1, 2)) {
                    if (staff == 2) xml.append("<backup><duration>4</duration></backup>");
                    for (int beat = 0; beat < 4; beat++) {
                        if (staff == 1 && beat == begin) xml.append(hide);
                        if (staff == 1 && beat == 3) xml.append(show);
                        xml.append("<note><pitch><step>C</step><octave>").append(staff == 1 ? 5 : 3)
                                .append("</octave></pitch><duration>1</duration><voice>").append(staff)
                                .append("</voice><type>quarter</type><staff>").append(staff).append("</staff>");
                        if (staff == hiddenStaff && (beat == 0 || beat == 3)) xml.append("<notations><slur type='")
                                .append(beat == 0 ? "start" : "stop").append("' number='1'/></notations>");
                        xml.append("</note>");
                    }
                }
                Score score = parse(xml.append("</measure>").toString());
                Scene scene = Layout.pages(score, Paper.LETTER).get(0).scene();
                long heads = Scene.leaves(scene.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                        .filter(glyph -> Notehead.radius(glyph.code()) > 0).count();
                check(scene.anchors().size() == 8 && heads == 8 - (3 - begin), "scaled or full-size timed staff retains anchors and hides attacks");
                long rules = Scene.leaves(scene.ink()).filter(Line.class::isInstance).map(Line.class::cast)
                        .filter(line -> line.role() == LineRole.STAFF).count();
                check(rules == 15, "two rule runs on the cutaway staff and one on the continuous staff");
                check(hasClippedCurve(scene.ink()), "a paginated slur retains its two printed intervals after staff scaling");
                Scene all = Layout.pages(score.withStaffVisibility(StaffVisibility.ALL), Paper.LETTER).get(0).scene();
                check(Scene.leaves(all.ink()).filter(Glyph.class::isInstance).map(Glyph.class::cast)
                        .filter(glyph -> Notehead.radius(glyph.code()) > 0).count() == 8,
                        "force-visible policy renders all authored attacks");
            }
    }

    private static boolean hasClippedCurve(List<Ink> items) {
        for (Ink item : items) {
            if (item instanceof Clipped clipped && clipped.item() instanceof Curve && clipped.ranges().size() == 2)
                return true;
            if (item instanceof Scaled scaled && hasClippedCurve(scaled.parts())) return true;
        }
        return false;
    }
}