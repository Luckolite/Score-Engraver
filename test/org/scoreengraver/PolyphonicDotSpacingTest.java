package org.scoreengraver;

import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.TestScores.*;

final class PolyphonicDotSpacingTest {
    static void run() throws Exception {
        Score clear = score(62, 67, true);
        Score contested = score(62, 62, true);
        Score upperDot = score(67, 79, true);
        Score plain = score(62, 67, false);
        Score tied = tiedSustain();
        Score displaced = score(62, 67, true, true);
        check(shares(clear) == 1, "a sustained augmentation dot can share an empty vertical portion of the next voice column");
        check(shares(contested) == 0, "a next note on the dot's row retains its collision clearance");
        check(shares(upperDot) == 0, "a raised augmentation dot retains space as the next voice rises into its row");
        check(shares(plain) == 0, "parallel voices without an augmentation dot keep their ordinary spacing");
        check(shares(tied) == 1, "ordinary tie endpoints do not prevent safe sharing of a sustained dot");
        var moved = PolyphonicDotSpacing.shares(displaced.staves().get(0).get(0), Chord.plan(displaced.staves().get(0).get(0)), 1);
        check(moved.size() == 1 && moved.values().iterator().next().trailing() > 1,
                "a manually displaced dot retains bearing for the second upcoming attack");
        check(Math.abs(firstShortGap(clear) - 1.65) < .05, "the clear sixteenth attacks retain their independent rhythmic gap");
        check(firstShortGap(contested) > 2.2, "the shared column does not compress through the dot's ink");
        var scene = Layout.pages(clear, clear.paper()).get(0).scene();
        check(Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph g && g.code() == 0xe1e7).count() == 1,
                "sharing the horizontal column retains the written augmentation dot");
    }

    private static Score tiedSustain() throws Exception {
        String first = "<measure><attributes><divisions>16</divisions><time><beats>4</beats><beat-type>4</beat-type></time>"
                + "<clef><sign>G</sign><line>2</line></clef></attributes>"
                + "<note><pitch><step>D</step><octave>4</octave></pitch><duration>48</duration><tie type='start'/>"
                + "<voice>1</voice><type>half</type><dot/><stem>down</stem><notations><tied type='start'/></notations></note>"
                + "<note><pitch><step>D</step><octave>4</octave></pitch><duration>16</duration><tie type='stop'/>"
                + "<voice>1</voice><type>quarter</type><stem>down</stem><notations><tied type='stop'/></notations></note>"
                + "<backup><duration>64</duration></backup>";
        String second = "<note><pitch><step>%s</step><octave>4</octave></pitch><duration>4</duration>"
                + "<voice>2</voice><type>16th</type><stem>up</stem></note>";
        return parse(first + second.formatted("D") + second.formatted("G").repeat(15) + "</measure>");
    }

    private static int shares(Score score) {
        Bar bar = score.staves().get(0).get(0);
        return PolyphonicDotSpacing.shares(bar, Chord.plan(bar), 1).size();
    }

    private static double firstShortGap(Score score) {
        Bar bar = score.staves().get(0).get(0);
        var attacks = Layout.pages(score, score.paper()).get(0).scene().anchors().stream()
                .filter(a -> bar.events().get(a.index()).voice().equals("2"))
                .filter(a -> bar.events().get(a.index()).onset().compareTo(new Time(1, 4)) <= 0)
                .sorted(java.util.Comparator.comparing(a -> bar.events().get(a.index()).onset())).toList();
        check(attacks.size() == 2, "two first sixteenth attacks have indexed playback anchors");
        return attacks.get(1).headX() - attacks.get(0).headX();
    }

    private static Score score(int sustained, int next, boolean dotted) throws Exception {
        return score(sustained, next, dotted, false);
    }

    private static Score score(int sustained, int next, boolean dotted, boolean movedDot) throws Exception {
        String sustainedChord = chord(sustained, "half", "down", dotted);
        if (movedDot) sustainedChord = sustainedChord.replace("<Chord>", "<Chord><offset x='-.5' y='0'/>")
                .replace("</Note>", "<NoteDot><offset x='2.1' y='0'/></NoteDot></Note>");
        String longer = sustainedChord + chord(sustained, dotted ? "quarter" : "half", "down", false);
        StringBuilder shorter = new StringBuilder();
        for (int pitch : new int[]{62, next, 74, 77, 79, 81, 83, 81, 79, 77, 74, 69, 67, 64, 65, 67})
            shorter.append(chord(pitch, "16th", "up", false));
        return nativeScore("<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Division>480</Division>"
                + "<Style><minMeasureWidth>0</minMeasureWidth><lastSystemFillLimit>.95</lastSystemFillLimit></Style>"
                + "<Part><Staff id='1'><StaffType group='pitched'><name>stdNormal</name></StaffType></Staff>"
                + "<trackName>Piano</trackName><Instrument id='piano'><trackName>Piano</trackName></Instrument></Part>"
                + "<Staff id='1'><Measure><voice><TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>" + longer
                + "</voice><voice>" + shorter + "</voice></Measure></Staff></Score></museScore>");
    }

    private static String chord(int pitch, String duration, String stem, boolean dotted) {
        int tpc = switch (pitch % 12) {
            case 0 -> 14;
            case 2 -> 16;
            case 4 -> 18;
            case 5 -> 13;
            case 7 -> 15;
            case 9 -> 17;
            case 11 -> 19;
            default -> throw new IllegalArgumentException("Expected a natural pitch");
        };
        return "<Chord><durationType>" + duration + "</durationType>" + (dotted ? "<dots>1</dots>" : "")
                + "<StemDirection>" + stem + "</StemDirection><Note><pitch>" + pitch + "</pitch><tpc>" + tpc + "</tpc></Note></Chord>";
    }

    public static void main(String[] args) throws Exception { run(); }
}
