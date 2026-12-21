package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

/** Direct geometry checks through the shared staff coordinates and the actual layout. */
final class TimedStaffGeometryTest {
    static void run() throws Exception {
        Coordinates.run();
        MixedBeam.run();
        NotationControls.run();
        StaffLayout.run();
        Signatures.run();
        Lyrics.run();
    }

    private static final class Coordinates {
        static void run() {
            for (double ratio : new double[]{.6, 1, 1.3}) {
                var coordinates = new StaffCoordinates(21, 14, ratio);
                var local = new Anchor(1, 2, 3, 21, 17.5, 14, 21.75, 1, 1, 22.3, .12);
                Anchor actual = coordinates.anchor(local);
                check(actual.x() == local.x() && actual.top() == local.top(), "fixed rhythmic column and staff top");
                check(Math.abs(actual.headX() - (21 + .75 * ratio)) < 1e-10, "displaced head scales around its original column");
                check(Math.abs(actual.y() - (14 + 3.5 * ratio)) < 1e-10, "staff pitch distance scales around the common staff top");
                check(actual.staffScale() == ratio && Math.abs(actual.stemWidth() - .12 * ratio) < 1e-10, "staff scale and physical shaft thickness");
                var glyph = new Glyph(0xe0a4, 21.2, 17.5, 1);
                var line = new Line(22.3, 17.5, 22.3, 14.5, .12, LineRole.STEM, StrokePattern.SOLID);
                var scaled = coordinates.transform(List.of(glyph, line));
                var flattened = ScaledObstacles.collect(List.of(scaled));
                var head = (Glyph) flattened.get(0);
                var stem = (Line) flattened.get(1);
                check(Math.abs(head.x() - coordinates.x(glyph.x())) < 1e-10 && Math.abs(head.y() - actual.y()) < 1e-10,
                        "scene and anchor share the same coordinate transformation");
                check(Math.abs(stem.x() - actual.stemX()) < 1e-10 && Math.abs(stem.thickness() - actual.stemWidth()) < 1e-10,
                        "shaft and anchor match after scene transformation");
            }
        }
    }

    private static final class MixedBeam {
        static void run() throws Exception {
            String onset = "<measure><attributes><divisions>2</divisions></attributes>";
            String first = "<note><pitch><step>D</step><octave>5</octave></pitch><duration>1</duration><type>eighth</type><stem>up</stem><beam>begin</beam></note>";
            String second = first.replace("<step>D</step><octave>5</octave>", "<step>B</step><octave>4</octave>").replace("begin", "end");
            var bar = parse(onset + first + second + "</measure>").staves().get(0).get(0);
            var chords = Chord.plan(bar);
            check(chords.size() == 2, "two attacks");
            for (double secondScale : new double[]{.6, 1.3}) {
                double top = 10;
                var stems = new ArrayList<Notation.Stem>();
                for (int i = 0; i < chords.size(); i++) {
                    var chord = chords.get(i);
                    var note = chord.stemNote(bar);
                    double column = 20 + i * 5;
                    var stem = new Notation.Stem(chord.origin(column), top + chord.high(), top + chord.low(),
                            chord.direction(), chord.size(), chord.event(), false, note, note.headScale(), false);
                    var local = new StaffCoordinates(column, top, i == 0 ? 1 : secondScale);
                    stems.add(stem.atStaff(local));
                    check(Math.abs(stems.get(i).axis() - local.x(stem.axis())) < 1e-10, "stem axis follows scaled notehead geometry");
                    check(Math.abs(stems.get(i).base() - local.y(stem.base())) < 1e-10, "stem attachment scales from same staff top");
                }
                var before = List.copyOf(stems);
                List<Ink> ink = new ArrayList<>();
                Notation.flush(ink, stems, top, List.of(), bar);
                var beams = ink.stream().filter(Beam.class::isInstance).map(Beam.class::cast).toList();
                var shafts = ink.stream().filter(Line.class::isInstance).map(Line.class::cast).filter(Line::stem).toList();
                check(beams.size() == 1 && shafts.size() == 2, "mixed staff magnifications keep one authored beam");
                Beam beam = beams.get(0);
                for (int i = 0; i < 2; i++) {
                    var source = before.get(i);
                    var shaft = shafts.get(i);
                    double center = beam.y() + (beam.endY() - beam.y()) * (shaft.x() - beam.x()) / (beam.endX() - beam.x());
                    check(Math.abs(shaft.x() - source.axis()) < 1e-10 && Math.abs(shaft.y() - source.base()) < 1e-10,
                            "beam geometry retains each note's actual scaled shaft attachment");
                    check(Math.abs(center - shaft.endY()) <= beam.thickness() / 2 + 1e-10, "shaft reaches primary beam strip");
                }
            }
        }
    }

    private static final class NotationControls {
        private static final String OPEN = "<measure><attributes><divisions>2</divisions></attributes>";
        private static final String EIGHTH = "<note><pitch><step>D</step><octave>5</octave></pitch><duration>1</duration><type>eighth</type><stem>up</stem><beam>begin</beam></note>";

        static void run() throws Exception {
            for (double secondScale : new double[]{.6, 1.3}) {
                String second = EIGHTH.replace("<step>D</step><octave>5</octave>", "<step>B</step><octave>4</octave>").replace("begin", "end");
                Score score = parse(OPEN + EIGHTH + second + "</measure>");
                var result = draw(score, secondScale);
                List<Glyph> heads = result.ink.stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                        .filter(g -> Notehead.radius(g.code()) > 0).toList();
                List<Line> shafts = result.ink.stream().filter(Line.class::isInstance).map(Line.class::cast).filter(Line::stem).toList();
                check(heads.size() == 2 && shafts.size() == 2 && result.ink.stream().filter(Beam.class::isInstance).count() == 1,
                        "two actual heads and shafts retain one mixed-size beam");
                for (int i = 0; i < 2; i++) {
                    var a = result.anchors.get(i);
                    var head = heads.get(i);
                    var shaft = shafts.get(i);
                    double ratio = i == 0 ? 1 : secondScale;
                    check(a.x() == 20 + i * 5 && a.top() == 10 && a.staffScale() == ratio, "actual anchors preserve common rhythmic grid and local scale");
                    check(Math.abs(a.y() - head.y()) < 1e-10 && Math.abs(a.headX() - head.x() - Notehead.radius(head.code()) * head.scale()) < 1e-10,
                            "printed head center matches anchor after local magnification");
                    check(Math.abs(a.stemX() - shaft.x()) < 1e-10 && Math.abs(a.stemWidth() - shaft.thickness()) < 1e-10,
                            "printed physical shaft matches anchor");
                }
            }
        }

        private record Result(List<Ink> ink, List<Anchor> anchors) {}

        private static Result draw(Score score, double secondScale) {
            List<Ink> ink = new ArrayList<>();
            List<Anchor> anchors = new ArrayList<>();
            var bars = score.staves().get(0);
            var bar = bars.get(0);
            var curves = new Curves(bars, score.staves(), Set.of(), score.systemLayout());
            new Notation(ink, anchors, 0, 0, 10, null, new TupletLayout(), curves, 1, null,
                    SystemLayout.StaffLines.DEFAULT, StaffRules.DEFAULT, null)
                    .draw(bar, Chord.plan(bar), 30, 40, event -> 20 + event.onset().quarters() * 10,
                            List.of(), event -> event.onset().equals(Score.Time.ZERO) ? 1 : secondScale);
            return new Result(ink, anchors);
        }
    }

    private static final class StaffLayout {
        private static final String OPEN = "<measure><attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>";
        private static final String NOTE = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>";
        private static String details(int size, int lines) {
            return "<attributes><staff-details><staff-size>" + size + "</staff-size><staff-lines>" + lines + "</staff-lines></staff-details></attributes>";
        }

        static void run() throws Exception {
            for (int first : new int[]{70, 100}) {
                int second = 170 - first;
                for (int lines : new int[]{3, 5}) {
                    Score score = parse(OPEN + details(first, 5) + NOTE.repeat(2) + details(second, lines) + NOTE.repeat(2)
                            + "</measure><measure>" + NOTE.repeat(4) + "</measure>");
                    var scene = Layout.engrave(score, 110);
                    check(scene.anchors().size() == 8, "timed size retains all anchors");
                    var ink = ScaledObstacles.collect(scene.ink());
                    for (int i = 0; i < 8; i++) {
                        var a = scene.anchors().get(i);
                        double scale = (i < 2 ? first : second) / 100.0;
                        check(Math.abs(a.staffScale() - scale) < 1e-10, "actual anchor magnification follows authored size");
                        var rules = ink.stream().filter(Line.class::isInstance).map(Line.class::cast)
                                .filter(line -> line.role() == LineRole.STAFF && line.x() <= a.x() && line.endX() >= a.x())
                                .sorted(Comparator.comparingDouble(Line::y)).toList();
                        check(rules.size() == (i < 2 ? 5 : lines), "actual staff rule count follows combined line profile");
                        for (int n = 1; n < rules.size(); n++)
                            check(Math.abs(rules.get(n).y() - rules.get(n - 1).y() - scale) < 1e-9, "actual line spacing follows local size");
                        check(Math.abs(rules.get(0).y() - a.top()) < 1e-9, "staff top shared by visible rule and anchor");
                        check(Math.abs(a.y() - a.top() - 3 * scale) < 1e-9, "note pitch tracks local rule spacing");
                        var head = ink.stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                                .filter(g -> Notehead.radius(g.code()) > 0 && Math.abs(g.x() + Notehead.radius(g.code()) * g.scale() - a.headX()) < 1e-7)
                                .findFirst().orElseThrow();
                        check(Math.abs(head.scale() - Notehead.NORMAL.opticalScale(4) * scale) < 1e-9, "head glyph magnification follows staff scale");
                    }
                }
            }
            String start = "<measure><attributes><divisions>1</divisions><staves>2</staves><time><beats>4</beats><beat-type>4</beat-type></time>"
                    + "<clef number='1'><sign>G</sign><line>2</line></clef><clef number='2'><sign>F</sign><line>4</line></clef></attributes>";
            String upper = NOTE.replace("</note>", "<voice>1</voice><staff>1</staff></note>");
            String lower = NOTE.replace("<step>G</step><octave>4</octave>", "<step>C</step><octave>3</octave>")
                    .replace("</note>", "<voice>2</voice><staff>2</staff></note>");
            Score ensemble = parse(start + upper.repeat(2) + details(60, 5).replace("<staff-details>", "<staff-details number='1'>")
                    + upper.repeat(2) + "<backup><duration>4</duration></backup>" + lower.repeat(4) + "</measure>");
            var ensembleScene = Layout.engrave(ensemble, 100);
            var firstStaff = ensembleScene.anchors().stream().filter(a -> a.staff() == 0).toList();
            var secondStaff = ensembleScene.anchors().stream().filter(a -> a.staff() == 1).toList();
            for (int beat = 0; beat < 4; beat++) {
                check(firstStaff.get(beat).x() == secondStaff.get(beat).x(), "different timed scales retain common ensemble column");
                check(Math.abs(firstStaff.get(beat).staffScale() - (beat < 2 ? 1 : .6)) < 1e-10
                        && secondStaff.get(beat).staffScale() == 1, "authored staff scope does not magnify the neighbor");
            }
            check(secondStaff.get(0).top() > firstStaff.get(0).top() + 4, "mixed staff scale preserves row clearance");
        }
    }

    private static final class Signatures {
        static void run() throws Exception {
            String opening = "<measure><attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>";
            String note = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>";
            String change = "<attributes><staff-details><staff-size>60</staff-size></staff-details><clef><sign>F</sign><line>4</line></clef></attributes>";
            String next = "</measure><measure><attributes><clef><sign>G</sign><line>2</line></clef></attributes>";
            Score score = parse(opening + note.repeat(2) + change + note.repeat(2) + next + note.repeat(4) + "</measure>");
            var scene = Layout.engrave(score, 110);
            var signs = ScaledObstacles.collect(scene.ink()).stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                    .filter(g -> g.code() == 0xe050 || g.code() == 0xe062).toList();
            check(signs.size() == 3, "opening and both authored clef changes retained");
            check(signs.get(0).scale() == 1 && Math.abs(signs.get(1).scale() - Score.Clef.DEFAULT_CHANGE_SCALE * .6) < 1e-9
                    && Math.abs(signs.get(2).scale() - Score.Clef.DEFAULT_CHANGE_SCALE * .6) < 1e-9, "inline and inherited boundary clefs retain local magnification");
            check(signs.get(1).x() < scene.anchors().get(2).x() && signs.get(2).x() < scene.anchors().get(4).x(),
                    "size change does not detach signatures from their attacks");
        }
    }

    private static final class Lyrics {
        static void run() throws Exception {
            String start = "<measure><attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>";
            String first = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type><lyric><syllabic>single</syllabic><text>Fire</text></lyric></note>";
            String second = first.replace("Fire", "Water");
            String size = "<attributes><staff-details><staff-size>60</staff-size></staff-details></attributes>";
            Score score = parse(start + first + size + second + first.replace("Fire", "Wind") + second.replace("Water", "Earth") + "</measure>");
            var scene = Layout.engrave(score, 100);
            var lyrics = scene.ink().stream().filter(Caption.class::isInstance).map(Caption.class::cast)
                    .filter(caption -> caption.role() == Credits.Role.LYRIC).toList();
            check(lyrics.size() == 4, "all lyric syllables print");
            double originalSize = lyrics.get(0).size();
            for (int i = 0; i < 4; i++) {
                double factor = i == 0 ? 1 : .6;
                var caption = lyrics.get(i);
                var anchor = scene.anchors().get(i);
                check(Math.abs(caption.size() - originalSize * factor) < 1e-9, "lyric sizes track the attack staff scale");
                check(Math.abs(caption.x() - anchor.x()) < 1e-9, "lyric remains centered on its own rhythmic column");
                check(caption.y() > anchor.top() + 4 * anchor.staffScale(), "syllables remain below their actual staff");
            }
        }
    }
}
