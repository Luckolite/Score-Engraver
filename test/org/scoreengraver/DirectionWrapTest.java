package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Score.*;

final class DirectionWrapTest {
    static void run() throws Exception {
        customDynamics();
        staggeredCues();
        var marks = new Expressions();
        var ink = new ArrayList<Scene.Ink>();
        marks.reserveNumber(5, 3, 20, 1);
        marks.add(new Direction(Time.ZERO, Mark.REHEARSAL, "A", false), 8);
        marks.add(new Direction(Time.ZERO, Mark.DYNAMIC, "mp", true), 21.6, 20.43);
        marks.add(new Direction(Time.ZERO, Mark.CRESCENDO, "1", true), 21.6);
        marks.add(new Direction(Time.ZERO, Mark.STOP, "1", true), 34);
        marks.finish(ink, 0, 8, 40, 20, 4, 60);
        require(ink.stream().anyMatch(op -> op instanceof Scene.Label l && l.mark() == Mark.REHEARSAL
                && l.y() < 17));
        require(ink.stream().anyMatch(op -> op instanceof Scene.Label l && l.mark() == Mark.DYNAMIC
                && Math.abs(l.x() + DynamicGlyph.MP.left - 20.43) < .001));
        require(ink.stream().anyMatch(op -> op instanceof Scene.Hairpin h
                && h.x() > 20.43 + DynamicGlyph.MP.width()));
        var plain = new TextStyle(false, false, 2);
        var italic = new TextStyle(false, true, 2);
        var content = new StyledText("Play softly until the echo fades", List.of(
                new StyledText.Run("Play softly until ", plain),
                new StyledText.Run("the echo fades", italic)));
        for (boolean below : new boolean[]{false, true}) {
            var d = new Direction(Time.ZERO, Mark.WORDS, content, below, plain, -1, null);
            var shortLine = place(d, 62).get(0);
            require(shortLine.rows().isEmpty() && shortLine.x() == 19.5);
            var label = place(d, 37).get(0);
            require(label.x() == 19.5 && label.content().equals(content));
            require(label.rows().size() >= 2 && label.leading() >= 2);
            require(String.join(" ", label.rows().stream().map(StyledText::value).toList()).equals(d.value()));
            for (var row : label.rows()) require(label.x() + row.width(2) <= 37);
            require(label.rows().get(label.rows().size() - 1).runs().get(0).style().italic());
            var svg = Svg.render(new Scene(45, 50, List.of(label), List.of()), new byte[0]);
            require(svg.contains("Play") && svg.contains("fades"));
        }
        var phrase = new StyledText("Play softly and let the sound fade");
        var balanced = phrase.balancedWrap(phrase.width(2) - 1, 2);
        require(balanced.size() == 2 && balanced.get(1).value().endsWith("sound fade"));
        var manual = place(new Direction(Time.ZERO, Mark.WORDS, "Play softly\nthen fade", false), 37);
        require(manual.size() == 2 && manual.get(1).y() > manual.get(0).y());
        require(place(new Direction(Time.ZERO, Mark.EXPRESSION, "morendo", true), 23).get(0).rows().isEmpty());
    }

    private static void staggeredCues() {
        for (boolean below : new boolean[]{false, true}) {
            var marks = new Expressions();
            var ink = new ArrayList<Scene.Ink>();
            // Every cue overlaps its neighbour but clears the next one along.
            for (int i = 0; i < 20; i++)
                marks.add(new Direction(Time.ZERO, i % 2 == 0 ? Mark.WORDS : Mark.EXPRESSION,
                        "cue " + i, below), 4 + 4 * i);
            marks.finish(ink, 0, 2, 96, 20, 4, 100);
            var labels = ink.stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).toList();
            require(labels.size() == 20);
            double near = labels.get(0).y(), far = labels.get(1).y();
            require(below ? near > 24 && far > near + 2.5 : near < 20 && far < near - 2.5);
            for (int i = 2; i < labels.size(); i++)
                require(Math.abs(labels.get(i).y() - labels.get(i % 2).y()) < .001);

            // A stem pushes the first cue out. The second can fit inside it,
            // but a third crossing both must clear the outer cue again.
            ink.clear();
            ink.add(new Scene.Line(4, 17.35, 4, 26.7, .15));
            for (int i = 0; i < 3; i++)
                marks.add(new Direction(Time.ZERO, Mark.WORDS, "cue " + i, below), i == 0 ? 4 : 7);
            marks.finish(ink, 0, 2, 40, 20, 4, 50);
            var staggered = ink.stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).toList();
            require(Math.abs(staggered.get(0).y() - far) < .001 && Math.abs(staggered.get(1).y() - near) < .001);
            require(below ? staggered.get(2).y() > far + 2.5 : staggered.get(2).y() < far - 2.5);

            // Same-onset cues still need separate rows outside the staff ink.
            ink.clear();
            ink.add(new Scene.Line(4, 16, 4, 28, .15));
            for (int i = 0; i < 3; i++) marks.add(new Direction(Time.ZERO, Mark.WORDS, "cue " + i, below), 4);
            marks.finish(ink, 0, 2, 40, 20, 4, 50);
            double previous = below ? 28 : 16;
            for (var part : ink) if (part instanceof Scene.Label label) {
                require(below ? label.y() > previous + 1 : label.y() <= previous - 1);
                previous = label.y();
            }
        }
    }

    private static List<Scene.Label> place(Direction d, double right) {
        var directions = new Expressions();
        var ink = new ArrayList<Scene.Ink>();
        directions.add(d, 20);
        directions.finish(ink, 0, 3, right, 20, 4, 70);
        StaffShift.move(ink, new ArrayList<>(), 2);
        return ink.stream().filter(Scene.Label.class::isInstance).map(Scene.Label.class::cast).toList();
    }

    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("Direction wrapping");
    }

    private static void customDynamics() throws Exception {
        var nativeScore = TestScores.nativeScore("""
                <museScore><Score><Staff><Measure><voice>
                <StaffText><text>sub. <sym>dynamicPP</sym></text></StaffText>
                <Dynamic><subtype>other-dynamics</subtype><text><sym>dynamicForte</sym> subito</text></Dynamic>
                <Chord><durationType>quarter</durationType><Note><pitch>64</pitch></Note></Chord>
                <Dynamic><subtype>other-dynamics</subtype><text><sym>dynamicSforzato</sym></text></Dynamic>
                <Dynamic><subtype>other-dynamics</subtype></Dynamic>
                <Dynamic><visible>0</visible><subtype>other-dynamics</subtype><text>hidden</text></Dynamic>
                <Chord><durationType>quarter</durationType><Note><pitch>66</pitch></Note></Chord>
                </voice></Measure></Staff></Score></museScore>""");
        var directions = nativeScore.staves().get(0).get(0).directions();
        require(directions.stream().map(Direction::value).toList().equals(List.of("sub. \ue52b", "\ue522 subito", "sfz")));
        require(directions.get(1).below() && directions.get(1).mark() == Mark.DYNAMIC);
        String svg = Svg.render(Layout.engrave(nativeScore, 90), new byte[0]);
        for (var glyph : List.of(DynamicGlyph.PP, DynamicGlyph.F, DynamicGlyph.SFZ))
            require(svg.contains("&#" + glyph.code + ";"));
        for (var glyph : DynamicGlyph.values())
            require(Metronome.unicode(Character.toString(glyph.code)).equals(glyph.text));
        var score = TestScores.parse("""
                <measure><direction><direction-type><dynamics>
                <other-dynamics smufl="dynamicFortePiano"/>
                <other-dynamics smufl="unknown">echo</other-dynamics>
                </dynamics></direction-type></direction>
                <note><rest/><duration>1</duration><type>quarter</type></note></measure>""");
        require(score.staves().get(0).get(0).directions().stream().map(Direction::value).toList().equals(List.of("fp", "echo")));
        for (boolean below : new boolean[]{false, true}) {
            var marks = new Expressions();
            var ink = new ArrayList<Scene.Ink>();
            for (int i = 0; i < 20; i++) marks.add(new Direction(Time.ZERO, Mark.DYNAMIC, "mf", below), 6 + 2.6 * i);
            marks.finish(ink, 0, 0, 75, 20, 4, 80);
            var labels = ink.stream().map(Scene.Label.class::cast).toList();
            require(labels.size() == 20 && labels.stream().map(Scene.Label::y).distinct().count() == 2);
            double gap = labels.get(1).y() - labels.get(0).y();
            require(below ? gap > 2.7 : gap < -2.7);
        }
    }
}
