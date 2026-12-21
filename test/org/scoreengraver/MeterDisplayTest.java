package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Score.*;

/** Display-only changes must not alter the primary metrical grid. */
final class MeterDisplayTest {
    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        var score = ScoreFiles.read(Path.of("examples/dual-meters.musicxml"));
        var bars = score.staves().get(0);
        var relations = AlternateMeter.Relation.values();
        check(bars.size() == relations.length, "meter example coverage");
        for (int i = 0; i < bars.size(); i++) {
            Meter m = bars.get(i).opening().meter();
            var alt = m.alternate();
            check(m.beats() == 3 && m.unit() == 4 && m.duration().equals(new Time(3, 1)), "primary pulse");
            check(alt.relation() == relations[i] && alt.meter().beats() == 6 && alt.meter().unit() == 8,
                    "secondary fraction and relationship");
            var ink = draw(m);
            int relation = switch (alt.relation()) {
                case PARENTHESES -> 0xe094;
                case HYPHEN -> 0xe090;
                case EQUALS -> 0xe08f;
                case SLASH -> 0xe08e;
                default -> 0;
            };
            if (relation != 0) check(has(ink, relation), "relation glyph");
            if (i == 0) check(has(ink, 0xe095), "closing parenthesis");
            if (i == 1) check(ink.stream().filter(Scene.Line.class::isInstance).count() == 6, "both brackets");
            if (i == 2) check(has(ink, 0xeca6) && has(ink, 0xecb7), "secondary dotted beat");
            check(MeterLayout.width(m) > MeterLayout.width(new Meter(3, 4)) + MeterLayout.width(alt.meter()) - 1,
                    "layout reserves both fractions");
        }

        inheritedVisibility();
        freeTime();
        nativeStyle();
        nativeImplicitMeter();
        cutNumbers();
        Meter hidden = read("<time print-object='no'><beats>5</beats><beat-type>8</beat-type></time>");
        check(hidden.hidden() && hidden.duration().equals(new Time(5, 2)), "invisible fraction still controls time");
        check(draw(hidden).size() == 1, "only the opening clef is visible");
        var prior = new Signature(Clef.of("G", 2, 0), 0, new Meter(4, 4));
        var change = new Signatures(prior, new Signature(prior.clef(), 0, hidden), false, 4, false);
        check(change.width() == 0, "hidden time consumes no column");
        check(draw(read("<time><senza-misura/></time>")).size() == 1, "no false common meter in free time");
        Meter nativeHidden = read("<TimeSig><visible>0</visible><sigN>5</sigN><sigD>8</sigD></TimeSig>");
        check(nativeHidden.equals(hidden), "native hidden time");
        var mixed = read("<time><beats>3</beats><beat-type>4</beat-type><interchangeable separator='diagonal'>"
                + "<beats>1+2</beats><beat-type>8</beat-type><beats>1</beats><beat-type>4</beat-type>"
                + "</interchangeable></time>");
        check(mixed.duration().equals(new Time(3, 1)) && mixed.alternate().meter().parts().size() == 2
                && has(draw(mixed), 0xe08d), "the alternate composite does not override timing");
        var shortBeat = draw(read("<time symbol='note'><beats>3</beats><beat-type>1024</beat-type></time>"));
        check(shortBeat.stream().anyMatch(i -> i instanceof Scene.Glyph g && g.code() == 0xecb6
                && g.y() + 6.98 * g.scale() <= 4.001), "shortest flag fits inside the staff");
    }

    private static void cutNumbers() throws Exception {
        for (int type : List.of(3, 4)) {
            Meter meter = read("<TimeSig><subtype>" + type + "</subtype><sigN>6</sigN><sigD>8</sigD></TimeSig>");
            var ink = draw(meter);
            var number = ink.stream().filter(i -> i instanceof Scene.Glyph g && g.code() == (type == 3 ? 0xe082 : 0xe083))
                    .map(Scene.Glyph.class::cast).findFirst().orElseThrow();
            check(meter.duration().equals(new Time(3, 1)) && !has(ink, 0xe086) && !has(ink, 0xe088),
                    "cut numeral does not change the stored pulse");
            check(ink.stream().anyMatch(i -> i instanceof Scene.Line l && l.x() == l.endX()
                    && l.x() > number.x() + .75 && l.x() < number.x() + .95
                    && l.y() < number.y() - 1.4 && l.endY() > number.y() + 1.4),
                    "cut stroke centered through the whole numeral");
        }
    }

    private static void nativeImplicitMeter() throws Exception {
        String source = """
                <museScore version="4.70"><Score><Staff><Measure><voice>%s
                  <Chord><durationType>whole</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure><Measure><voice>%s
                  <Chord><durationType>whole</durationType><Note><pitch>67</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>
                """;
        String meter = "<TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>";
        var absent = TestScores.nativeScore(source.formatted("", meter));
        var visible = TestScores.nativeScore(source.formatted(meter, ""));
        var first = absent.staves().get(0).get(0).opening().meter();
        check(first.hidden() && first.duration().equals(new Time(4, 1))
                        && !absent.staves().get(0).get(1).opening().meter().hidden(),
                "implicit native pulse is unprinted until an explicit equal fraction appears");
        var a = Layout.engrave(absent, 100);
        var b = Layout.engrave(visible, 100);
        check(b.anchors().get(0).x() - a.anchors().get(0).x() > 1.8,
                "absent native initial meter releases its signature width");
        check(a.ink().stream().filter(i -> i instanceof Scene.Glyph g && g.code() == 0xe084).count() == 2,
                "later explicit equal native meter appears once");
        var xml = TestScores.parse("<measure><note><rest/><duration>4</duration></note></measure>");
        check(!xml.staves().get(0).get(0).opening().meter().hidden(),
                "generic MusicXML implicit meter retains its existing display");
    }

    private static void nativeStyle() throws Exception {
        String xml = """
                <museScore><Score><Style><timeSigNormalScale w="1.5" h="1.25"/>
                <timeSigNormalNumDist>0.6</timeSigNormalNumDist><timeSigNormalY>1</timeSigNormalY>
                </Style><Staff id="1"><Measure><voice><TimeSig><sigN>12</sigN><sigD>8</sigD></TimeSig>
                <Rest><durationType>measure</durationType></Rest></voice>
                <LayoutBreak><subtype>line</subtype></LayoutBreak></Measure>
                <Measure><voice><TimeSig><subtype>1</subtype><sigN>4</sigN><sigD>4</sigD></TimeSig>
                <Rest><durationType>measure</durationType></Rest></voice></Measure></Staff></Score></museScore>
                """;
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var bars = score.staves().get(0);
        Meter first = bars.get(0).opening().meter();
        check(first.duration().equals(new Time(6, 1)) && bars.get(1).events().get(0).duration().equals(new Time(4, 1)),
                "meter dimensions must leave musical time unchanged");
        var ink = draw(first).stream().filter(i -> i instanceof Scene.Glyph g && g.code() >= 0xe080)
                .map(Scene.Glyph.class::cast).toList();
        check(ink.size() == 3 && ink.get(0).y() == 1.375 && ink.get(2).y() == 4.625
                && Math.abs(ink.get(1).x() - ink.get(0).x() - 1.34 * 1.5) < .001,
                "scaled row separation, offset and number advances");
        check(Math.abs(MeterLayout.width(first) - 1.4 - (1.34 + 1.78) * 1.5) < .001,
                "reserve the scaled number width without scaling the side bearings");
        var common = Layout.engrave(score, 110).ink().stream().filter(i -> i instanceof Scene.Glyph g
                && g.code() == 0xe08a).map(Scene.Glyph.class::cast).toList();
        check(common.size() == 2 && common.stream().allMatch(g -> g.scale() == 1.5 && g.verticalScale() == 1.25),
                "style applies to meter changes and courtesy signs across a break");
    }

    private static void freeTime() throws Exception {
        var prior = new Meter(7, 8);
        for (String sign : List.of("X", "~", "libero")) {
            String xml = "<time symbol='cut'><senza-misura>" + sign + "</senza-misura></time>";
            var time = MeterReader.musicXml(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), prior);
            var ink = draw(time);
            check(time.duration().equals(prior.duration()) && !has(ink, 0xe08b), "free time has its own display");
            if (sign.equals("libero")) {
                check(ink.stream().anyMatch(i -> i instanceof Scene.Label l && sign.equals(l.value())),
                        "free-time text survives");
            } else check(has(ink, sign.equals("X") ? 0xe09c : 0xe09d), "free-time music glyph");
        }
        check(draw(read("<time print-object='no'><senza-misura>X</senza-misura></time>")).size() == 1,
                "hidden free-time sign");
    }

    private static void inheritedVisibility() throws Exception {
        String note = "<note><rest measure='yes'/><duration>5</duration></note>";
        String meter = "<beats>5</beats><beat-type>8</beat-type></time></attributes>";
        String xml = "<score-partwise><part><measure><attributes><divisions>2</divisions></attributes>"
                + note + "</measure><measure><attributes><time print-object='no'>" + meter + note
                + "</measure><measure><print new-system='yes'/>" + note
                + "</measure><measure><attributes><time>" + meter + note + "</measure></part></score-partwise>";
        var score = MusicXml.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
        var bars = score.staves().get(0);
        check(bars.get(2).opening().meter().hidden() && bars.get(2).opening().meter().duration().equals(new Time(5, 2)),
                "an inherited hidden fraction survives a new system");
        check(Signatures.Boundary.at(score, 1, true).time() == 0 && Signatures.Boundary.at(score, 2, true).time() == 0,
                "no courtesy signature for a hidden change");
        check(Signatures.Boundary.at(score, 3, false).time() > 0, "explicit restatement restores the meter");
        var ink = Layout.engrave(score, 110).ink();
        check(ink.stream().filter(i -> i instanceof Scene.Glyph g && g.code() == 0xe085).count() == 1,
                "only the visible restatement prints");
    }

    private static Meter read(String xml) throws Exception {
        var e = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var prior = new Meter(4, 4);
        return e.getTagName().equals("time") ? MeterReader.musicXml(e, prior) : MeterReader.nativeScore(e, prior);
    }

    private static List<Scene.Ink> draw(Meter m) {
        var ink = new ArrayList<Scene.Ink>();
        var sign = new Signature(Clef.of("G", 2, 0), 0, m);
        new Signatures(null, sign, true, 4, false).draw(ink, 0, 0);
        return ink;
    }

    private static boolean has(List<Scene.Ink> ink, int code) {
        return ink.stream().anyMatch(i -> i instanceof Scene.Glyph g && g.code() == code);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
