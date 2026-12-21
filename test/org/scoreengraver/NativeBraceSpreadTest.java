package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;
import static org.scoreengraver.TestScores.check;

/** Capped braces retain local collision floors without stretching every other gap to the largest. */
final class NativeBraceSpreadTest {
    static void run() throws Exception {
        var ledger = firstPageGaps(score(6.5, true, 36, 0));
        var text = firstPageGaps(score(6.5, true, 60, 25));
        var both = firstPageGaps(score(6.5, true, 36, 25));
        check(ledger[0] > text[0] + 1, "independent native skyline obstacles establish distinct spread floors");
        near(both[0], text[0], "brace cap selects first higher normalized collision floor");
        near(both[2], ledger[2], "larger braced ink gap remains intact");
        near(firstPageGaps(score(8, true, 36, 25))[0], ledger[0], "higher brace cap retains initial collision floor");
        var mild = firstPageGaps(score(6.5, true, 60, 15));
        near(firstPageGaps(score(4, true, 36, 15))[0], mild[0], "lower brace cap enables smaller spread floor");
        near(firstPageGaps(score(6.5, false, 36, 25))[0], ledger[0], "without braces the ordinary largest floor remains");
    }

    private static Score score(double cap, boolean brace, int pitch, int textSize) throws Exception {
        StringBuilder xml = new StringBuilder("""
                <museScore version="4.60"><Score><Style><pageHeight>18</pageHeight><pageWidth>8.5</pageWidth>
                <pagePrintableWidth>7</pagePrintableWidth><enableVerticalSpread>1</enableVerticalSpread>
                <hideEmptyStaves>1</hideEmptyStaves><dontHideStavesInFirstSystem>0</dontHideStavesInFirstSystem>
                <maxPageFillSpread>0</maxPageFillSpread><minStaffSpread>3.5</minStaffSpread><maxStaffSpread>20</maxStaffSpread>
                <spreadSquareBracket>1.2</spreadSquareBracket><spreadCurlyBracket>1.1</spreadCurlyBracket><spreadSystem>2.5</spreadSystem>
                """);
        xml.append("<maxAkkoladeDistance>").append(cap).append("</maxAkkoladeDistance></Style>");
        for (int staff = 1; staff <= 5; staff++) {
            xml.append("<Part><Staff id='" + staff + "'><StaffType group='pitched'/>");
            if (staff == 3 && brace) xml.append("<bracket type='1' span='2' col='0'/>");
            xml.append("</Staff><Instrument/></Part>");
        }
        for (int staff = 1; staff <= 5; staff++) {
            xml.append("<Staff id='" + staff + "'>");
            for (int bar = 0; bar < 3; bar++) {
                xml.append("<Measure><voice>");
                if (staff == 4 && bar == 0 && textSize > 0)
                    xml.append("<StaffText><placement>below</placement><text><font size='" + textSize + "'/>Independent phrase</text></StaffText>");
                if (staff == 2 && bar == 1) xml.append("<Rest><durationType>measure</durationType></Rest>");
                else xml.append("<Chord><durationType>whole</durationType><Note><pitch>"
                        + (staff == 3 && bar == 0 ? pitch : 60) + "</pitch><tpc>14</tpc></Note></Chord>");
                xml.append("</voice>");
                if (staff == 1 && bar < 2)
                    xml.append("<LayoutBreak><subtype>" + (bar == 0 ? "line" : "page") + "</subtype></LayoutBreak>");
                xml.append("</Measure>");
            }
            xml.append("</Staff>");
        }
        xml.append("</Score></museScore>");
        return MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.toString().getBytes(StandardCharsets.UTF_8))), null);
    }

    private static double[] firstPageGaps(Score score) {
        var rows = new TreeSet<Double>();
        Layout.pages(score, score.paper()).get(0).scene().anchors().forEach(a -> rows.add(a.top()));
        var tops = rows.stream().mapToDouble(Double::doubleValue).toArray();
        double[] gaps = new double[tops.length - 1];
        for (int i = 0; i < gaps.length; i++) gaps[i] = tops[i + 1] - tops[i] - 4;
        return gaps;
    }

    private static void near(double a, double b, String message) { check(Math.abs(a - b) < .01, message + " " + a + " vs " + b); }
    public static void main(String[] args) throws Exception { run(); }
}
