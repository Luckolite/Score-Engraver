package org.scoreengraver;

import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class FullRestSpacingTest {
    static void run() throws Exception {
        for (int beats : new int[]{2, 3, 4})
            for (double scale : new double[]{.7, 1, 1.3})
                for (int minimum : new int[]{0, 8, 12}) verify(beats, scale, minimum, 1.25, .18, 1);
        for (double barNoteDistance : new double[]{1, 2})
            for (double barWidth : new double[]{.1, .3})
                for (double density : new double[]{.8, 1}) verify(4, 1, 0, barNoteDistance, barWidth, density);
    }

    private static void verify(int beats, double scale, int minimum, double barNoteDistance, double barWidth, double density) throws Exception {
        double one = width(beats, scale, minimum, barNoteDistance, barWidth, density, 1);
        double two = width(beats, scale, minimum, barNoteDistance, barWidth, density, 2);
        double expected = Math.max(minimum, barNoteDistance * (1 + scale) / 2 + barWidth
                + 3.5 * Math.pow(beats, Math.log(Score.DEFAULT_SPACING_RATIO) / Math.log(2)) / density);
        check(Math.abs(two - one - expected) < 1e-8, "full-measure rest width follows staff scale, duration and minimum measure width");
    }

    private static double width(int beats, double scale, int minimum, double barNoteDistance, double barWidth,
                                double density, int rests) throws Exception {
        String style = "<Style><minMeasureWidth>" + minimum + "</minMeasureWidth><lastSystemFillLimit>0.95</lastSystemFillLimit>"
                + "<barNoteDistance>" + barNoteDistance + "</barNoteDistance><barWidth>" + barWidth + "</barWidth>"
                + "<spacingDensity>" + density + "</spacingDensity></Style>";
        String duration = beats == 4 ? "whole" : "half";
        String note = "<Chord><durationType>" + duration + "</durationType>" + (beats == 3 ? "<dots>1</dots>" : "")
                + "<Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>";
        String rest = "<Measure><voice><Rest><durationType>measure</durationType><duration>" + beats + "/4</duration></Rest></voice></Measure>";
        Score score = nativeScore("<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Division>480</Division>" + style
                + "<Part><Staff id='1'><StaffType group='pitched'><name>stdNormal</name><mag>" + scale + "</mag></StaffType></Staff>"
                + "<trackName>Flute</trackName><Instrument id='flute'><trackName>Flute</trackName></Instrument></Part><Staff id='1'>"
                + "<Measure><voice><TimeSig><sigN>" + beats + "</sigN><sigD>4</sigD></TimeSig>" + note + "</voice></Measure>"
                + rest.repeat(rests) + "</Staff></Score></museScore>");
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 1, "short measure-rest control has one page");
        return ScaledObstacles.collect(pages.get(0).scene().ink()).stream().filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.STAFF).findFirst().map(line -> line.endX() - line.x()).orElseThrow();
    }

    public static void main(String[] args) throws Exception { run(); }
}
