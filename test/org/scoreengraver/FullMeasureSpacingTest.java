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
        centeredRestFinalSystems();
        justifiedRestSpring();
        justifiedSubdivisionSpring();
    }

    private static void centeredRestFinalSystems() throws Exception {
        String rest = "<Rest><durationType>measure</durationType><duration>4/4</duration></Rest>";
        String dotted = chord("half", 1) + "<Rest><durationType>quarter</durationType></Rest>";
        for (boolean mixed : new boolean[]{false, true}) {
            double[] thresholds = mixed ? new double[]{.28, .36, .43} : new double[]{.27, .35, .42};
            for (int count = 1; count <= 3; count++) {
                double limit = thresholds[count - 1];
                for (boolean filled : new boolean[]{false, true}) {
                    double fill = filled ? limit - .02 : limit;
                    StringBuilder part = new StringBuilder("<Part>");
                    StringBuilder staves = new StringBuilder();
                    for (int staff = 1; staff <= 3; staff++) {
                        part.append("<Staff id=\"" + staff + "\"><StaffType group=\"pitched\"><name>stdNormal</name></StaffType></Staff>");
                        String attack = mixed && staff == 1 ? dotted : chord("whole", 0);
                        staves.append("<Staff id=\"" + staff + "\"><Measure><voice><TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>"
                                + attack + "</voice></Measure>" + ("<Measure><voice>" + rest + "</voice></Measure>").repeat(count) + "</Staff>");
                    }
                    part.append("<trackName>Test</trackName><Instrument id=\"flute\"><trackName>Test</trackName></Instrument></Part>");
                    Score score = nativeScore("<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Division>480</Division>"
                            + "<Style><Spatium>1.75</Spatium><minMeasureWidth>8</minMeasureWidth><spacingDensity>1.38</spacingDensity>"
                            + "<measureSpacing>1.15</measureSpacing><lastSystemFillLimit>" + fill + "</lastSystemFillLimit></Style>"
                            + part + staves + "</Score></museScore>");
                    var page = Layout.pages(score, score.paper()).get(0).scene();
                    Line rule = staffRule(page);
                    double span = rule.endX() - rule.x();
                    check(filled ? span > 90 : span < 50, "include centered rests in final system fill");
                    if (!filled) {
                        var ending = page.ink().stream().filter(Line.class::isInstance).map(Line.class::cast)
                                .filter(line -> line.x() == line.endX() && Math.abs(line.x() + line.thickness() / 2 - rule.endX()) < .001)
                                .findFirst();
                        check(ending.isPresent(), "final barline finishes on the ragged staff edge");
                    }
                }
            }
        }
    }

    private static void justifiedRestSpring() throws Exception {
        String rest = "<Rest><durationType>measure</durationType><duration>4/4</duration></Rest>";
        String measure = "<Measure><voice>" + chord("quarter", 0).repeat(4) + "</voice></Measure>";
        for (int minimum : new int[]{0, 8}) {
            Score score = nativeScore("<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Division>480</Division>"
                    + "<Style><Spatium>1.75</Spatium><minMeasureWidth>" + minimum + "</minMeasureWidth><spacingDensity>1</spacingDensity>"
                    + "<measureSpacing>1.5</measureSpacing><lastSystemFillLimit>0</lastSystemFillLimit></Style>"
                    + "<Part><Staff id='1'><StaffType group='pitched'><name>stdNormal</name></StaffType></Staff><trackName>Flute</trackName>"
                    + "<Instrument id='flute'><trackName>Flute</trackName></Instrument></Part>"
                    + "<Staff id='1'><Measure><voice><TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>" + rest + "</voice></Measure>"
                    + measure.repeat(3) + "</Staff></Score></museScore>");
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var first = scene.anchors().stream().filter(anchor -> anchor.bar() == 1).findFirst().orElseThrow();
            double onset = first.headX() + .59 - staffRule(scene).x();
            check(Math.abs(onset - 23.969) < .8, "minimum measure width preserves the centered-rest duration spring");
        }
    }

    private static void justifiedSubdivisionSpring() throws Exception {
        String upper = chord("quarter", 0).repeat(3);
        String lower = chord("eighth", 0).repeat(6);
        StringBuilder staff = new StringBuilder();
        for (int i = 1; i <= 2; i++) {
            String music = i == 1 ? upper : lower;
            String ending = i == 1 ? chord("16th", 0).repeat(12) : lower;
            staff.append("<Staff id='" + i + "'><Measure><voice><TimeSig><sigN>3</sigN><sigD>4</sigD></TimeSig>"
                    + music + "</voice></Measure>" + ("<Measure><voice>" + music + "</voice></Measure>").repeat(2)
                    + "<Measure><voice>" + ending + "</voice></Measure></Staff>");
        }
        Score score = nativeScore("<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Division>480</Division>"
                + "<Style><Spatium>1.75</Spatium><minMeasureWidth>8</minMeasureWidth><spacingDensity>1.5</spacingDensity>"
                + "<measureSpacing>1.8</measureSpacing><lastSystemFillLimit>0</lastSystemFillLimit></Style>"
                + "<Part><Staff id='1'><StaffType group='pitched'><name>stdNormal</name></StaffType></Staff>"
                + "<Staff id='2'><StaffType group='pitched'><name>stdNormal</name></StaffType></Staff>"
                + "<trackName>Piano</trackName><Instrument id='piano'><trackName>Piano</trackName></Instrument></Part>"
                + staff + "</Score></museScore>");
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        Line rule = staffRule(scene);
        var bars = scene.ink().stream().filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.PLAIN && line.x() == line.endX()
                        && line.y() <= rule.y() + .5 && line.endY() > rule.y() + .5)
                .mapToDouble(line -> line.x() - rule.x()).sorted().distinct().toArray();
        check(bars.length == 6 && Math.abs(bars[3] - 74.484) < .4,
                "fully justified short subdivisions retain native duration ratio");
    }

    private static Line staffRule(Scene scene) {
        return ScaledObstacles.collect(scene.ink()).stream().filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.STAFF).findFirst().orElseThrow();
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
        Line rule = staffRule(pages.get(0).scene());
        return rule.endX() - rule.x();
    }

    public static void main(String[] args) throws Exception { run(); }
}
