package org.scoreengraver;

import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class FullMeasureSpacingTest {
    static void run() throws Exception {
        for (int beats : new int[]{2, 3, 4})
            for (double scale : new double[]{.7, 1, 1.3})
                for (int minimum : new int[]{0, 8, 12}) verify(beats, scale, minimum, 1.25, .18, 1);
        for (double barNoteDistance : new double[]{1, 2})
            for (double barWidth : new double[]{.1, .3})
                for (double density : new double[]{.8, 1}) verify(4, 1, 0, barNoteDistance, barWidth, density);
        sustainedNotes();
        sustainedAccidentals();
        scaledSustainedNotes();
    }

    private static void sustainedNotes() throws Exception {
        // Natural widths measured between consecutive complete one-note measures.
        for (double[] sample : new double[][]{
                {1, 4, 0, 1, 1.5, 4.930}, {2, 4, 0, .7, 1.5, 8.930},
                {2, 4, 8, 1, 1.5, 8}, {2, 4, 12, 1, 1.5, 12},
                {3, 4, 0, 1, 1.5, 10.180}, {3, 4, 0, .7, 1.5, 13.930},
                {3, 8, 0, 1, 1.5, 7.684}, {3, 8, 0, .7, 1.5, 9.763},
                {4, 4, 0, 1, 1.5, 9.401}, {4, 4, 12, 1, 1.5, 12},
                {6, 4, 0, 1, 1.5, 16.401}, {3, 2, 0, 1, 1.5, 14.651},
                {7, 8, 0, .7, 1.5, 17.263}, {7, 16, 0, 1, 1.5, 10.290},
                {7, 16, 0, 1, 1.2, 10.873}, {7, 8, 0, 1, 1.8, 13.984},
                {8, 4, 0, 1, 1.5, 13.668}, {8, 4, 0, 1, 1.8, 22.268},
                {1, 4, 0, 1.52, 1.5, 4.230}, {2, 4, 0, 1.52, 1.5, 4.884},
                {3, 4, 0, 1.52, 1.5, 7.474}, {3, 8, 0, 2, 1.5, 7.034},
                {4, 4, 0, 3, 1.5, 4.422}, {6, 4, 0, 4, 1.5, 8.502},
                {7, 4, 0, 5, 1.5, 9.513}, {7, 8, 0, 5, 1.5, 9.124},
                {7, 16, 0, 10, 1.5, 9.556}, {8, 4, 0, 10, 1.5, 5.082}}) {
            int beats = (int) sample[0], unit = (int) sample[1], minimum = (int) sample[2];
            double density = sample[3], ratio = sample[4];
            String type = switch (beats * 4 / unit) {
                case 1 -> "quarter";
                case 2, 3 -> "half";
                case 4, 6, 7 -> "whole";
                case 8 -> "breve";
                default -> throw new IllegalArgumentException();
            };
            if (beats == 7 && unit == 16) type = "quarter";
            int dots = beats == 7 ? 2 : beats == 3 || beats == 6 ? 1 : 0;
            String note = chord(type, dots);
            double one = width(beats, unit, 1, minimum, 1.25, .18, density, ratio, note, note, 1);
            double two = width(beats, unit, 1, minimum, 1.25, .18, density, ratio, note, note, 2);
            check(Math.abs(two - one - sample[5]) < .002, "sustained note natural width: " + beats + "/" + unit + " density " + density);
        }
    }

    private static void verify(int beats, double scale, int minimum, double barNoteDistance, double barWidth, double density) throws Exception {
        String note = chord(beats == 4 ? "whole" : "half", beats == 3 ? 1 : 0);
        String rest = "<Rest><durationType>measure</durationType><duration>" + beats + "/4</duration></Rest>";
        double one = width(beats, 4, scale, minimum, barNoteDistance, barWidth, density, Score.DEFAULT_SPACING_RATIO, note, rest, 1);
        double two = width(beats, 4, scale, minimum, barNoteDistance, barWidth, density, Score.DEFAULT_SPACING_RATIO, note, rest, 2);
        double expected = Math.max(minimum, barNoteDistance * (1 + scale) / 2 + barWidth
                + 3.5 * Math.pow(beats, Math.log(Score.DEFAULT_SPACING_RATIO) / Math.log(2)) / density);
        check(Math.abs(two - one - expected) < 1e-8, "full-measure rest width follows staff scale, duration and minimum measure width");
    }

    private static void scaledSustainedNotes() throws Exception {
        verifyScaledNote(1, 4, "quarter", 0, .6, 1, 1.5, 4.680);
        verifyScaledNote(1, 4, "quarter", 0, 1.2, 1, 1.5, 4.899);
        verifyScaledNote(1, 4, "quarter", 0, 1.5, 1, 1.5, 5.568);
        verifyScaledNote(2, 4, "half", 0, .8, 1, 1.5, 6.555);
        verifyScaledNote(2, 4, "half", 0, 1.3, 1, 1.5, 6.614);
        verifyScaledNote(3, 4, "half", 1, 1.5, 1, 1.5, 10.005);
        verifyScaledNote(3, 8, "quarter", 1, .8, 1, 1.5, 7.173);
        verifyScaledNote(3, 8, "quarter", 1, 1.3, .8, 1.5, 8.656);
        verifyScaledNote(4, 4, "whole", 0, .6, .8, 1.5, 9.112);
        verifyScaledNote(4, 4, "whole", 0, 1.3, 1, 1.2, 6.654);
        verifyScaledNote(8, 4, "breve", 0, .6, 1, 1.2, 7.483);
        verifyScaledNote(8, 4, "breve", 0, 1.5, 1, 1.5, 14.194);
    }

    private static void verifyScaledNote(int beats, int unit, String type, int dots, double scale,
                                         double density, double ratio, double expected) throws Exception {
        String note = chord(type, dots);
        double one = width(beats, unit, scale, 0, 1.25, .18, density, ratio, note, note, 1);
        double two = width(beats, unit, scale, 0, 1.25, .18, density, ratio, note, note, 2);
        check(Math.abs(two - one - expected) < .002, "scaled sustained measure width: " + beats + "/" + unit + " scale " + scale);
    }

    private static void sustainedAccidentals() throws Exception {
        String[] signs = {"flat", "natural", "sharp", "double-sharp", "double-flat"};
        int[] pitches = {66, 67, 66, 69, 65}, spellings = {8, 15, 20, 29, 1};
        double[] expected = {7.142, 7.014, 7.306, 7.430, 7.814};
        for (int i = 0; i < signs.length; i++) {
            String note = chord("half", 0).replace("<pitch>67</pitch><tpc>15</tpc>",
                    "<pitch>" + pitches[i] + "</pitch><tpc>" + spellings[i] + "</tpc>"
                            + (i == 1 ? "<Accidental><subtype>accidentalNatural</subtype><role>1</role></Accidental>" : ""));
            verifyAccidentalWidth(note, "", 1.25, expected[i], signs[i]);
        }
        String sharp = chord("half", 0).replace("<pitch>67</pitch><tpc>15</tpc>", "<pitch>66</pitch><tpc>20</tpc>");
        verifyAccidentalWidth(sharp, "<barAccidentalDistance>0.3</barAccidentalDistance>", 1.25, 6.956, "bar accidental clearance");
        verifyAccidentalWidth(sharp, "<accidentalNoteDistance>0.6</accidentalNoteDistance>", 1.25, 7.656, "accidental-note clearance");
        verifyAccidentalWidth(sharp, "", 2, 7.430, "larger bar-note clearance");
    }

    private static void verifyAccidentalWidth(String note, String styles, double barNoteDistance, double expected, String name) throws Exception {
        double one = width(2, 4, 1, 0, barNoteDistance, .18, 1, 1.5, note, note, 1, styles);
        double two = width(2, 4, 1, 0, barNoteDistance, .18, 1, 1.5, note, note, 2, styles);
        check(Math.abs(two - one - expected) < .002, "isolated accidental width: " + name);
    }

    private static String chord(String duration, int dots) {
        return "<Chord><durationType>" + duration + "</durationType>" + (dots > 0 ? "<dots>" + dots + "</dots>" : "")
                + "<Note><pitch>67</pitch><tpc>15</tpc></Note></Chord>";
    }

    private static double width(int beats, int unit, double scale, int minimum, double barNoteDistance, double barWidth,
                                double density, double ratio, String first, String repeat, int count) throws Exception {
        return width(beats, unit, scale, minimum, barNoteDistance, barWidth, density, ratio, first, repeat, count, "");
    }

    private static double width(int beats, int unit, double scale, int minimum, double barNoteDistance, double barWidth,
                                double density, double ratio, String first, String repeat, int count, String extraStyles) throws Exception {
        String style = "<Style><minMeasureWidth>" + minimum + "</minMeasureWidth><lastSystemFillLimit>0.95</lastSystemFillLimit>"
                + "<barNoteDistance>" + barNoteDistance + "</barNoteDistance><barWidth>" + barWidth + "</barWidth>"
                + "<spacingDensity>" + density + "</spacingDensity><measureSpacing>" + ratio + "</measureSpacing>" + extraStyles + "</Style>";
        String measure = "<Measure><voice>" + repeat + "</voice></Measure>";
        Score score = nativeScore("<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Division>480</Division>" + style
                + "<Part><Staff id='1'><StaffType group='pitched'><name>stdNormal</name><mag>" + scale + "</mag></StaffType></Staff>"
                + "<trackName>Flute</trackName><Instrument id='flute'><trackName>Flute</trackName></Instrument></Part><Staff id='1'>"
                + "<Measure><voice><TimeSig><sigN>" + beats + "</sigN><sigD>" + unit + "</sigD></TimeSig>" + first + "</voice></Measure>"
                + measure.repeat(count) + "</Staff></Score></museScore>");
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 1, "short measure-width control has one page");
        return ScaledObstacles.collect(pages.get(0).scene().ink()).stream().filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.STAFF).findFirst().map(line -> line.endX() - line.x()).orElseThrow();
    }

    public static void main(String[] args) throws Exception { run(); }
}
