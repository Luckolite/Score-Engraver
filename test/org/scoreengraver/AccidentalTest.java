package org.scoreengraver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

final class AccidentalTest {
    private static Score read(Path file, String text) throws Exception {
        Files.writeString(file, text);
        return ScoreFiles.read(file);
    }

    private static List<Integer> signs(Score score) {
        return Layout.pages(score, 105, 140).stream().flatMap(page -> page.scene().ink().stream())
                .filter(Glyph.class::isInstance).map(Glyph.class::cast).filter(Glyph::noteAccidental)
                .map(Glyph::code).toList();
    }

    static void run(Path file) throws Exception {
        columns();
        inkEnvelopes();
        wideNeighborSigns();
        authoredSpacing(file);
        ledgerOverhang();
        ledgerSpans();
        quarterTones(file);
        MicrotoneTest.run();
        ties(file);
        unisons(file);
        staffMoves(file);
        enclosures(file);
    }

    private static void ledgerSpans() throws Exception {
        String note = "<note>%s<pitch><step>%s</step><octave>%d</octave></pitch>"
                + "<duration>1</duration><type>quarter</type></note>";
        String low = note.formatted("", "A", 3);
        for (boolean outside : List.of(false, true)) {
            String second = outside ? note.formatted("<chord/>", "B", 3)
                    : note.formatted("<chord/>", "C", 4) + note.formatted("<chord/>", "D", 4);
            var scene = Layout.engrave(TestScores.parse("<measure>" + low + second + "</measure>"), 90);
            var rules = scene.ink().stream().filter(op -> op instanceof Line l && l.y() == l.endY() && l.thickness() == .16)
                    .map(Line.class::cast).sorted(java.util.Comparator.comparingDouble(Line::y)).toList();
            if (rules.size() != 2 || rules.get(1).endX() - rules.get(1).x() >= 2
                    || (rules.get(0).endX() - rules.get(0).x() > 3) != outside)
                throw new AssertionError("Only an off-staff second needs a wider inner ledger");
        }
    }

    private static void ledgerOverhang() {
        var ink = new java.util.ArrayList<Ink>();
        ink.add(new Glyph(0xe261, 8.44, 5.5, 1, true));
        var ledgers = new LedgerLines();
        ledgers.add(10, 9.08, 10.92, 5, 1);
        ledgers.add(10, 9.08, 10.92, 7, 1);
        ledgers.draw(ink, 0);
        var close = (Line) ink.get(1);
        var distant = (Line) ink.get(2);
        if (Math.abs(close.x() - 9.2) > 1e-6 || close.endX() != 10.92 || distant.x() != 9.08)
            throw new AssertionError("Trim only the overhang facing a natural");
    }

    private static void columns() {
        var lanes = new Accidentals.Columns();
        double natural = lanes.place(0, Accidental.explicit("natural"), 0);
        double flat = lanes.place(1, Accidental.explicit("flat"), 0);
        double sharp = lanes.place(3, Accidental.explicit("sharp"), 0);
        if (Math.abs(natural + .68 + .88) > 1e-6 || Math.abs(flat + .91 + .18 - natural) > 1e-6)
            throw new AssertionError("Narrow signs preserve the right bearing and column gap");
        if (sharp + 1 >= flat || Math.abs(lanes.width() - (1.18 + 1.09 + .86 + .22)) > 1e-6)
            throw new AssertionError("A sharp cannot reuse the narrower natural column");
    }

    private static void inkEnvelopes() {
        Accidental upper = Accidental.explicit("natural-sharp"), lower = Accidental.explicit("flat");
        for (var spacing : List.of(AccidentalSpacing.STANDARD, new AccidentalSpacing(true, .25, .25, .175, .51))) {
            var lanes = new Accidentals.Columns(spacing);
            double a = lanes.place(0, upper, 0), b = lanes.place(3, lower, 0);
            if (a <= b + lower.width(spacing))
                throw new AssertionError("A flat's upper stem overlaps a sharp three spaces above");

            var close = new Accidentals.Columns(spacing);
            Accidental doubleSharp = Accidental.explicit("double-sharp");
            if (close.place(0, doubleSharp, 0) != close.place(1.5, doubleSharp, 0))
                throw new AssertionError("Compact signs should share a clear column");

            var enclosed = new Accidentals.Columns(spacing);
            var bracketed = new Accidental("double-sharp", Accidental.Display.ROUND);
            if (enclosed.place(0, bracketed, 0) == enclosed.place(1.5, bracketed, 0))
                throw new AssertionError("Parentheses contribute their own ink to collision clearance");

            var arrows = new Accidentals.Columns(spacing);
            var tall = new Accidental("flat-up", Accidental.Display.ROUND);
            double first = arrows.place(0, tall, 0), second = arrows.place(2.5, lower, 0);
            if (first <= second + lower.width(spacing))
                throw new AssertionError("Tall accidental variants respect their vertical ink bounds");
        }
    }

    private static void wideNeighborSigns() throws Exception {
        String signed = "<note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration>"
                + "<voice>1</voice><type>quarter</type><stem>up</stem><accidental>sharp</accidental></note>";
        for (String head : List.of("<notehead smufl='noteheadClusterDoubleWholeBottom'>other</notehead>",
                "<notehead-text><display-text>WIDE</display-text></notehead-text>")) {
            for (boolean separate : List.of(false, true)) {
                String neighbor = "<note>" + (separate ? "" : "<chord/>") + "<pitch><step>"
                        + (separate ? "A" : "F") + "</step><octave>4</octave></pitch><duration>1</duration><voice>"
                        + (separate ? "2" : "1") + "</voice><type>quarter</type><stem>"
                        + (separate ? "down" : "up") + "</stem>" + head + "</note>";
                var score = TestScores.parse("<measure>" + signed + (separate ? "<backup><duration>1</duration></backup>" : "")
                        + neighbor + "</measure>");
                var scene = Layout.engrave(score, 115);
                var glyphs = Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph).map(Glyph.class::cast).toList();
                var sharp = glyphs.stream().filter(Glyph::noteAccidental).findFirst().orElseThrow();
                var wide = glyphs.stream().filter(g -> Notehead.radius(g.code()) > 0)
                        .max(java.util.Comparator.comparingDouble(g -> Notehead.radius(g.code()) * g.scale())).orElseThrow();
                if (sharp.x() + Accidental.inkWidth(sharp.code()) * sharp.scale() > wide.x())
                    throw new AssertionError("Accidental collides with adjacent wide head");
            }
        }
    }

    private static void authoredSpacing(Path file) throws Exception {
        String note = "<Chord><durationType>quarter</durationType><Note><pitch>%d</pitch><tpc>%d</tpc>"
                + "<Accidental><subtype>accidentalSharp</subtype><role>1</role>%s</Accidental></Note></Chord>";
        for (boolean custom : new boolean[]{false, true}) {
            String style = custom ? "<accidentalNoteDistance>.8</accidentalNoteDistance><accidentalDistance>.6</accidentalDistance>"
                    + "<bracketedAccidentalPadding>.6</bracketedAccidentalPadding>" : "";
            String xml = "<museScore version='4.7'><Score><Style>" + style + "</Style><Staff id='1'><Measure><voice>"
                    + note.formatted(66, 20, "") + note.formatted(61, 21, "")
                    + note.formatted(65, 25, "<bracket>1</bracket>")
                    + note.formatted(68, 22, "<bracket>2</bracket>") + "</voice></Measure></Staff></Score></museScore>";
            var score = read(file, xml);
            var scene = Layout.engrave(score, 125);
            var events = score.staves().get(0).get(0).events();
            var ink = scene.ink().stream().filter(op -> op instanceof Glyph g && g.noteAccidental())
                    .map(Glyph.class::cast).sorted(java.util.Comparator.comparingDouble(Glyph::x)).toList();
            if (ink.size() != 8) throw new AssertionError("Native authored signs");
            double gap = custom ? .8 : .25;
            double ledgerGap = custom ? .8 : .51;
            double bracket = custom ? .6 : .175;
            double head = events.get(0).printedHeadRadius();
            if (Math.abs(scene.anchors().get(0).headX() - head - ink.get(0).x() - Accidental.inkWidth(0xe262) - gap) > .001
                    || Math.abs(scene.anchors().get(1).headX() - head - ink.get(1).x() - Accidental.inkWidth(0xe262) - ledgerGap) > .001)
                throw new AssertionError("Native in-staff/ledger accidental-to-head gap");
            for (int index : new int[]{2, 5}) {
                double width = index == 2 ? .564 : .308;
                if (Math.abs(ink.get(index + 1).x() - ink.get(index).x() - width - bracket) > .001
                        || Math.abs(ink.get(index + 2).x() - ink.get(index + 1).x() - Accidental.inkWidth(0xe262) - bracket) > .001)
                    throw new AssertionError("Native authored enclosure padding");
            }
            AccidentalSpacing spacing = AccidentalSpacing.of(events.get(0));
            var lanes = new Accidentals.Columns(spacing);
            double first = lanes.place(0, Accidental.explicit("sharp"), 0);
            double second = lanes.place(1, Accidental.explicit("sharp"), 0);
            if (Math.abs(first - second - Accidental.inkWidth(0xe262) - (custom ? .6 : .25)) > .001)
                throw new AssertionError("Native authored column gap");
        }
    }

    private static void quarterTones(Path file) throws Exception {
        String note = "<note><pitch><step>F</step><alter>%s</alter><octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type>%s</note>";
        String sharp = note.formatted("0.5", "");
        String natural = note.formatted("0", "");
        String xml = "<score-partwise><part><measure><attributes><key><fifths>1</fifths></key></attributes>"
                + sharp + sharp + note.formatted("1", "") + note.formatted("-1.5", "")
                + "</measure><measure>" + note.formatted("1.5", "<notations><tied type='start'/></notations>")
                + "</measure><measure>" + note.formatted("1.5", "<notations><tied type='stop'/></notations>")
                + natural + note.formatted("-0.5", "<accidental bracket='yes'>quarter-flat</accidental>")
                + "</measure></part></score-partwise>";
        var score = read(file, xml);
        var events = score.staves().get(0).get(0).events();
        if (events.get(1).alteration() != .5 || events.get(3).alteration() != -1.5
                || !signs(score).equals(List.of(0xe282, 0xe262, 0xe281, 0xe283, 0xe261, 0xe26c, 0xe280, 0xe26d)))
            throw new AssertionError("Quarter-tone changes, key reset, tied continuation and brackets " + signs(score));

        String chord = "<Chord><durationType>quarter</durationType><Note><pitch>60</pitch><tpc>14</tpc>%s</Note></Chord>";
        String sign = "<Accidental><subtype>accidental%s</subtype>%s</Accidental>";
        String nativeXml = "<museScore><Score><Staff id='1'><Measure><voice>"
                + chord.formatted(sign.formatted("QuarterToneFlatStein", ""))
                + chord.formatted(sign.formatted("ThreeQuarterTonesFlatZimmermann", ""))
                + chord.formatted(sign.formatted("QuarterToneSharpStein", "<visible>0</visible>"))
                + chord.formatted(sign.formatted("ThreeQuarterTonesSharpStein", "") + "<centOffset>150</centOffset>")
                + chord.formatted("") + "</voice></Measure></Staff></Score></museScore>";
        var nativeScore = read(file, nativeXml);
        var pitches = nativeScore.staves().get(0).get(0).events().stream().map(Event::alteration).toList();
        if (!pitches.equals(List.of(-.5, -1.5, .5, 1.5, 0.0))
                || !signs(nativeScore).equals(List.of(0xe280, 0xe281, 0xe283)))
            throw new AssertionError("Native offsets must not change ordinary accidental state");
    }

    private static void ties(Path file) throws Exception {
        String note = "<note><pitch><step>F</step>%s<octave>4</octave></pitch>"
                + "<duration>1</duration><type>quarter</type>%s</note>";
        String sharp = "<alter>1</alter>";
        String tie = "<notations><tied type='%s'/></notations>";
        String source = "<score-partwise><part><measure>" + note.formatted(sharp, tie.formatted("start"))
                + "</measure><measure><print new-system='yes'/>%s%s</measure></part></score-partwise>";
        String stop = note.formatted(sharp, tie.formatted("stop"));
        for (boolean raised : new boolean[]{true, false}) {
            String next = note.formatted(raised ? sharp : "", "");
            var score = read(file, source.formatted(stop, next + next));
            if (!signs(score).equals(List.of(0xe262, raised ? 0xe262 : 0xe261)))
                throw new AssertionError("Carried alteration must be restated once at the new attack");
        }
        String caution = "<accidental cautionary='yes'>sharp</accidental>";
        var written = read(file, source.formatted(note.formatted(sharp, caution + tie.formatted("stop")), ""));
        if (!signs(written).equals(List.of(0xe262, 0xe26a, 0xe262, 0xe26b)))
            throw new AssertionError("Preserve explicit reminders on tied notes");
    }

    private static void unisons(Path file) throws Exception {
        String note = "<note><pitch><step>F</step><alter>%s</alter><octave>4</octave></pitch>"
                + "<duration>1</duration><voice>%d</voice><type>quarter</type>%s</note>";
        String natural = note.formatted("0", 1, "");
        String sharp = note.formatted("1", 2, "");
        String back = "<backup><duration>1</duration></backup>";
        String score = "<score-partwise><part><measure>%s</measure></part></score-partwise>";
        for (var attack : List.of(natural + back + sharp, sharp + back + natural)) {
            for (String next : List.of(natural, sharp)) {
                var parsed = read(file, score.formatted(attack + next + next));
                var scene = Layout.engrave(parsed, 100);
                var marks = scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                        .filter(Glyph::noteAccidental).sorted(java.util.Comparator.comparingDouble(Glyph::x)).toList();
                var heads = scene.anchors().subList(0, 2).stream().sorted(java.util.Comparator.comparingDouble(Anchor::headX)).toList();
                if (marks.size() != 3 || marks.get(0).code() != 0xe262 || marks.get(1).code() != 0xe261
                        || marks.get(2).code() != (next.equals(natural) ? 0xe261 : 0xe262))
                    throw new AssertionError("Both simultaneous spellings and one reminder required");
                if (heads.get(0).x() != heads.get(1).x() || marks.get(1).x() <= heads.get(0).headX() + .7
                        || marks.get(1).x() + .68 >= heads.get(1).headX() - .59)
                    throw new AssertionError("Split accidental must sit between simultaneous noteheads");
            }
        }
        String stop = note.formatted("1", 1, "<notations><tied type='stop'/></notations>");
        for (var attack : List.of(stop + back + sharp, sharp + back + stop)) {
            if (!signs(read(file, score.formatted(attack + sharp))).equals(List.of(0xe262)))
                throw new AssertionError("A fresh attack establishes pitch beside a carried note");
        }
        for (String stem : List.of("up", "down")) {
            String pair = natural + note.formatted("1", 1, "").replace("<note>", "<note><chord/>");
            var chord = read(file, score.formatted(pair.replace("</note>", "<stem>" + stem + "</stem></note>")));
            var heads = Layout.engrave(chord, 100).anchors();
            if (Math.abs(heads.get(0).headX() - heads.get(1).headX()) < 1 || signs(chord).size() != 2)
                throw new AssertionError("Chromatic unison on one stem");
        }
    }

    private static void staffMoves(Path file) throws Exception {
        String chord = "<Chord>%s<durationType>quarter</durationType><Note><pitch>66</pitch><tpc>20</tpc>"
                + "<Accidental><subtype>accidentalSharp</subtype>%s</Accidental></Note></Chord>";
        String staff = "<Staff id='%d'><Measure><voice>%s</voice></Measure></Staff>";
        String move = "<staffMove>-1</staffMove>";
        String lower = staff.formatted(2, chord.formatted(move, ""));
        String rest = "<Rest><durationType>quarter</durationType></Rest>";
        for (String role : List.of("", "<role>1</role>", "<visible>0</visible>", "<bracket>2</bracket>")) {
            String upper = staff.formatted(1, rest + chord.formatted("", role));
            var score = read(file, "<museScore><Score>" + upper + lower + "</Score></museScore>");
            var expected = switch (role) {
                case "<role>1</role>" -> List.of(0xe262, 0xe262);
                // The upper voice is drawn before the moved lower voice.
                case "<bracket>2</bracket>" -> List.of(0xe26c, 0xe262, 0xe26d, 0xe262);
                default -> List.of(0xe262);
            };
            var actual = signs(score);
            if (!actual.equals(expected)) throw new AssertionError("Moved accidental " + role + actual);
        }
        var hidden = read(file, "<museScore><Score>" + staff.formatted(1, chord.formatted("", "<visible>0</visible>"))
                + "</Score></museScore>");
        if (!signs(hidden).isEmpty()) throw new AssertionError("Hidden accidental regenerated");
    }

    private static void enclosures(Path file) throws Exception {
        String note = "<note>%s<pitch><step>%s</step><alter>%d</alter><octave>4</octave></pitch>"
                + "<duration>4</duration><type>whole</type><accidental %s>%s</accidental></note>";
        var score = read(file, "<score-partwise><part><measure>"
                + note.formatted("", "C", 1, "parentheses='yes'", "sharp")
                + note.formatted("<chord/>", "D", -2, "editorial='yes'", "flat-flat")
                + "</measure></part></score-partwise>");
        var scene = Layout.engrave(score, 90);
        var glyphs = scene.ink().stream().filter(Glyph.class::isInstance).map(Glyph.class::cast)
                .filter(Glyph::noteAccidental).sorted(java.util.Comparator.comparingDouble(Glyph::x)).toList();
        if (!glyphs.stream().map(Glyph::code).toList().equals(List.of(0xe26c, 0xe264, 0xe26d, 0xe26a, 0xe262, 0xe26b))
                || glyphs.get(2).x() + .31 >= glyphs.get(3).x())
            throw new AssertionError("Enclosed signs must have disjoint columns");
        double left = scene.anchors().stream().mapToDouble(Anchor::headX).min().orElseThrow();
        double right = scene.anchors().stream().mapToDouble(Anchor::headX).max().orElseThrow();
        if (right - left < 1.7 || glyphs.get(5).x() + .57 >= left - 1.18)
            throw new AssertionError("Whole seconds and ledger clearance");
    }
}
