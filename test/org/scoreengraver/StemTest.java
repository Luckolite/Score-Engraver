package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;

/** Signed staff-space checks for automatic and manually adjusted free stems. */
final class StemTest {
    private static final String SCORE = "<museScore><Score><Staff><Measure><voice>%s</voice></Measure></Staff></Score></museScore>";
    private static final String CHORD = """
            <Chord><durationType>quarter</durationType><StemDirection>%s</StemDirection>
              <Stem><userLen>%s</userLen></Stem>
              <Note><pitch>67</pitch><tpc>15</tpc><mirror>%s</mirror></Note></Chord>
            """;

    private static Scene render(Path file, String input) throws Exception {
        Files.writeString(file, input);
        return Layout.engrave(ScoreFiles.read(file), 95);
    }

    private static List<Line> stems(Scene scene) {
        return scene.ink().stream().filter(Line.class::isInstance).map(Line.class::cast)
                .filter(l -> l.thickness() == .12).toList();
    }

    private static void near(double actual, double expected) {
        if (Math.abs(actual - expected) > .001) throw new AssertionError(actual + " vs " + expected);
    }

    private static void beamClearance() {
        var ink = new java.util.ArrayList<Ink>();
        ink.add(new Glyph(0xe050, 6, 5, .75));
        ink.add(new Glyph(0xe260, 2, 3, 1, true));
        var signs = BeamClearance.collect(ink, 1);
        ink.add(new Beam(0, 0, 10, -.5, .5));
        ink.add(new Beam(0, .78, 10, .28, .5));
        double dy = BeamClearance.fit(ink, signs, 2, 1);
        near(dy, -.08);
        near(((Beam) ink.get(3)).yAt(2) + .5, 3 - 1.76 - .14);
        near(((Beam) ink.get(2)).endY(), -.5 + dy);
        ink.clear();
        ink.add(new Beam(4, 1.4, 10, 1.4, .5));
        near(BeamClearance.fit(ink, signs, 0, 1), 5 - .75 * (4.4 + .14) - 1.9);
        ink.clear();
        ink.add(new Beam(0, 4.1, 4, 4.1, -.5));
        near(BeamClearance.fit(ink, signs, 0, -1), .25);
    }

    static void run(Path file) throws Exception {
        beamClearance();
        Glyph highClef = new Glyph(0xe053, 0, 0, .75);
        near(highClef.clefWidth(), 2.1);
        near(highClef.reach(-1), 5.28 * .75);
        near(new Glyph(0xe052, 0, 0, .75).reach(1), 3.52 * .75);
        var ledgers = new LedgerLines();
        ledgers.add(4, 3, 5, -1, 1);
        ledgers.add(2.4, 1.4, 3.4, -1, 1);
        ledgers.add(4, 3.7, 5.7, -1, 1);
        var rules = new java.util.ArrayList<Ink>();
        ledgers.draw(rules, 0);
        if (rules.size() != 2) throw new AssertionError("Share ledger lines across voices");
        near(((Line) rules.get(1)).x() - ((Line) rules.get(0)).endX(), .10);
        near(((Line) rules.get(1)).endX(), 5.7);

        var adjusted = render(file, SCORE.formatted(CHORD.formatted("up", 1.5, "right")
                + CHORD.formatted("up", -1, "left") + CHORD.formatted("down", 1.5, "left")
                + CHORD.formatted("down", -1, "right")));
        var lines = stems(adjusted);
        var heads = adjusted.ink().stream().filter(op -> op instanceof Glyph g && g.code() == 0xe0a4)
                .map(Glyph.class::cast).toList();
        double[] lengths = {5, 2.5, -4, -1.5};
        for (int i = 0; i < lengths.length; i++) {
            var a = adjusted.anchors().get(i);
            var line = lines.get(i);
            near(line.y() - line.endY(), lengths[i]);
            Glyph head = heads.get(i);
            double radius = Notehead.radius(head.code()) * head.scale();
            near(2 * radius, 1.2744);
            near(head.x() + radius, a.headX());
            double inset = radius - line.thickness() / 2;
            near(a.headX() - line.x(), i == 0 || i == 3 ? inset : -inset);
            near(a.y(), line.y());
        }

        String note = "<Chord><durationType>quarter</durationType><Note><pitch>%d</pitch><tpc>%d</tpc></Note></Chord>";
        var range = render(file, SCORE.formatted(note.formatted(48, 14) + note.formatted(71, 19)
                + note.formatted(89, 13)));
        lines = stems(range);
        near(lines.get(0).endY(), range.anchors().get(0).top() + 2);
        near(lines.get(1).y() - lines.get(1).endY(), -3);
        near(lines.get(2).endY(), range.anchors().get(2).top() + 2);

        int value = 8;
        for (var type : List.of("eighth", "16th", "32nd", "64th", "128th", "256th", "512th", "1024th")) {
            String flagged = CHORD.replace("quarter", type).formatted("up", .5, "left");
            var single = render(file, SCORE.formatted(flagged));
            var stem = stems(single).get(0);
            var flag = single.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                    .filter(g -> g.code() >= 0xe240 && g.code() < 0xe250).findFirst().orElseThrow();
            near(flag.y(), stem.endY());
            near(stem.y() - stem.endY(), 4);
            near(flag.code(), 0xe240 + 2 * (Integer.numberOfTrailingZeros(value) - 3));
            var down = render(file, SCORE.formatted(CHORD.replace("quarter", type).formatted("down", 0, "right")));
            var lower = down.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                    .filter(Glyph::flag).findFirst().orElseThrow();
            near(lower.y(), stems(down).get(0).endY());
            near(lower.scale(), 1);
            if (lower.y() - lower.reach(-1) < down.anchors().get(0).y() + .67)
                throw new AssertionError("Flag touches head: " + type);
            var inferred = Durations.infer(Durations.length(value, 1));
            if (inferred.value() != value || inferred.dots() != 1) throw new AssertionError(type);
            value *= 2;
        }

        var shortValues = Layout.engrave(ScoreFiles.read(Path.of("examples/short-values.musicxml")), 120);
        var rests = shortValues.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(Glyph::rest).toList();
        if (rests.size() != 7) throw new AssertionError("Missing short rests");
        for (int i = 0; i < rests.size(); i++) near(rests.get(i).code(), 0xe4e7 + i);
        near(rests.get(6).reach(-1), 4.79);
        near(rests.get(6).reach(1), 3.98);

        String dotted = """
                <Chord><dots>1</dots><durationType>eighth</durationType><StemDirection>up</StemDirection>
                  <Stem><userLen>%s</userLen></Stem><Note><pitch>67</pitch><tpc>15</tpc>
                  <dotPosition>%s</dotPosition></Note></Chord>
                """;
        var beamed = render(file, SCORE.formatted(dotted.formatted(2, "up") + dotted.formatted(-1, "down")));
        lines = stems(beamed);
        near(lines.get(0).endY(), lines.get(1).endY());
        var beamedDot = beamed.ink().stream().filter(op -> op instanceof Glyph g && g.code() == 0xe1e7)
                .map(Glyph.class::cast).findFirst().orElseThrow();
        double ordinary = .95 + Notehead.NORMAL.printedRadius(4) - Chord.STANDARD_RADIUS;
        near(beamedDot.x() - beamed.anchors().get(0).headX(), ordinary);
        for (String direction : List.of("up", "down")) {
            String attack = dotted.formatted(0, "up").replace(">1</dots>", ">2</dots>")
                    .replace("<StemDirection>up", "<StemDirection>" + direction);
            var isolated = render(file, SCORE.formatted(attack));
            var marks = isolated.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast).toList();
            var flag = marks.stream().filter(Glyph::flag).findFirst().orElseThrow();
            var pair = marks.stream().filter(g -> g.code() == 0xe1e7).toList();
            near(pair.get(1).x() - pair.get(0).x(), .55);
            if (direction.equals("down")) near(pair.get(0).x() - isolated.anchors().get(0).headX(), ordinary);
            else if (pair.get(0).x() < flag.x() + 1.30) throw new AssertionError("Dots touch the up flag");
        }
        var xml = render(file, """
                <score-partwise><part><measure>
                  <attributes><divisions>2</divisions><time><beats>3</beats><beat-type>4</beat-type></time></attributes>
                  <note><pitch><step>G</step><octave>4</octave></pitch><duration>3</duration>
                    <type>quarter</type><dot placement="above"/></note>
                  <note><pitch><step>G</step><octave>4</octave></pitch><duration>3</duration>
                    <type>quarter</type><dot placement="below"/></note>
                </measure></part></score-partwise>
                """);
        for (var scene : List.of(beamed, xml)) {
            var dots = scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                    .filter(g -> g.code() == 0xe1e7).toList();
            near(dots.get(0).y() - scene.anchors().get(0).y(), -.5);
            near(dots.get(1).y() - scene.anchors().get(1).y(), .5);
        }
    }
}
