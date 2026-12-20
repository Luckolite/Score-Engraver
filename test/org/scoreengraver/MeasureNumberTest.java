package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.TestScores.*;

final class MeasureNumberTest {
    static void run() throws Exception {
        nativeManual();
        xmlParts();
        xmlRestRange();
    }

    private static List<Scene.Caption> numbers(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Scene.Caption.class::isInstance).map(Scene.Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.MEASURE).toList();
    }

    private static double top(Scene scene, int staff, int measure) {
        return scene.anchors().stream().filter(a -> a.staff() == staff && a.bar() == measure)
                .findFirst().orElseThrow().top();
    }

    private static Score xml(String source) throws Exception {
        return MusicXml.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
    }

    private static void nativeManual() throws Exception {
        String chord = "<voice><Chord><durationType>whole</durationType><Note><pitch>60</pitch><tpc>14</tpc></Note></Chord></voice>";
        String nativeXml = """
                <museScore version="4.70"><Score><Style><showMeasureNumber>0</showMeasureNumber>
                <measureNumberFontSize>8</measureNumberFontSize><measureNumberFontStyle>2</measureNumberFontStyle>
                </Style><Staff>
                """ + "<Measure><measureNumberMode>1</measureNumberMode>" + chord + "</Measure>"
                + """
                <Measure><measureNumberMode>1</measureNumberMode><MeasureNumber>
                  <offset x="2" y="-4"/><size>16</size><family>Courier New</family><color r="255" g="0" b="0" a="255"/>
                </MeasureNumber>
                """ + chord + "</Measure>"
                + "<Measure><measureNumberMode>1</measureNumberMode><MeasureNumber><visible>0</visible></MeasureNumber>"
                + chord + "</Measure>"
                + "<Measure><measureNumberMode>1</measureNumberMode><irregular>1</irregular>" + chord + "</Measure>"
                + "<Measure><measureNumberMode>1</measureNumberMode>" + chord + "</Measure></Staff></Score></museScore>";
        var score = nativeScore(nativeXml);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var labels = numbers(scene);
        check(labels.stream().map(Scene.Caption::text).toList().equals(List.of("1", "2", "4", "4")),
                "forced, hidden and irregular native numbers");
        var local = labels.get(1);
        var style = local.content().runs().get(0).style();
        check(style.italic() && style.argb() == 0xffff0000 && local.size() == labels.get(0).size() * 2,
                "native local number appearance");
        check(Math.abs(local.y() - top(scene, 0, 1) + 4) < 1e-6, "native local number offset");
    }

    private static void xmlParts() throws Exception {
        String duration = "<note><rest/><duration>4</duration><type>whole</type></note>";
        String pair = duration.replace("<type>", "<staff>1</staff><type>") + "<backup><duration>4</duration></backup>"
                + duration.replace("<type>", "<staff>2</staff><type>");
        String metric = "<attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>";
        String source = """
                <score-partwise><part-list><score-part id="A"><part-name>A</part-name></score-part>
                  <score-part id="B"><part-name>B</part-name></score-part></part-list><part id="A">
                <measure number="1"><print><measure-numbering staff="2" system="also-bottom" font-size="12"
                    font-style="italic" font-weight="bold" color="#112233" halign="right" default-x="20"
                    relative-x="5" default-y="30" relative-y="-5" valign="baseline">measure</measure-numbering></print>
                """ + metric.replace("</attributes>", "<staves>2</staves><staff-details number='2'><staff-size>60</staff-size></staff-details></attributes>") + pair + "</measure>"
                + """
                <measure number="2"><print><measure-numbering system="only-top" font-size="10" halign="center"
                    default-y="20" valign="top">measure</measure-numbering></print>
                """ + pair + "</measure><measure number='3'>" + pair + "</measure>"
                + "<measure number='4' text=''>" + pair + "</measure><measure number='5' implicit='yes'>" + pair
                + "</measure></part><part id='B'>"
                + "<measure number='1'>" + metric + duration + "</measure><measure number='2'>" + duration + "</measure>"
                + """
                <measure number="3"><print><measure-numbering system="none" default-y="-60"
                    relative-y="10" font-style="italic">measure</measure-numbering></print>
                """ + duration + "</measure><measure number='4'>" + duration + "</measure><measure number='5'>"
                + duration + "</measure></part></score-partwise>";
        var score = xml(source);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var captions = numbers(scene);
        var ones = captions.stream().filter(c -> c.text().equals("1")).toList();
        check(ones.size() == 2, "also-bottom shows in both source and bottom system part");
        for (int staff = 1; staff <= 2; staff++) {
            double y = top(scene, staff, 0) - 2.5;
            check(ones.stream().anyMatch(c -> Math.abs(c.y() - y) < 1e-6), "XML target staff and relative offset");
        }
        check(Math.abs(ones.get(0).x() - ones.get(1).x()) < 1e-6, "global XML tenths on the small staff");
        check(ones.stream().allMatch(c -> c.align() == Scene.Align.RIGHT && c.content().runs().get(0).style().bold()
                && c.content().runs().get(0).style().italic() && c.content().runs().get(0).style().argb() == 0xff112233),
                "XML number style and color");
        var two = captions.stream().filter(c -> c.text().equals("2")).toList();
        check(two.size() == 1 && two.get(0).align() == Scene.Align.CENTER
                && Math.abs(two.get(0).y() - two.get(0).size() * .72 - top(scene, 0, 1) + 2) < 1e-6,
                "later XML numbering appearance and vertical alignment");
        var three = captions.stream().filter(c -> c.text().equals("3")).toList();
        check(three.size() == 2 && three.stream().anyMatch(c -> Math.abs(c.y() - top(scene, 2, 2) - 5) < 1e-6),
                "independent part numbering below its reference line");
        check(captions.stream().filter(c -> c.text().equals("4")).count() == 1
                        && captions.stream().filter(c -> c.text().equals("5")).count() == 1,
                "explicit blank and implicit labels suppress only their part's number");
    }

    private static void xmlRestRange() throws Exception {
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        String rest = "<note><rest measure='yes'/><duration>4</duration><type>whole</type></note>";
        String source = """
                <score-partwise><part><measure number="1"><attributes><divisions>1</divisions>
                <time><beats>4</beats><beat-type>4</beat-type></time></attributes>
                """ + note + "</measure>"
                + """
                <measure number="2"><print><measure-numbering multiple-rest-always="yes"
                  multiple-rest-range="yes">system</measure-numbering></print>
                  <attributes><measure-style><multiple-rest>3</multiple-rest></measure-style></attributes>
                """ + rest + "</measure><measure number='3'>" + rest + "</measure><measure number='4'>"
                + rest + "</measure><measure number='5'>" + note + "</measure></part></score-partwise>";
        for (boolean always : new boolean[]{true, false}) {
            Score score = xml(always ? source : source.replace("multiple-rest-always=\"yes\"", "multiple-rest-always=\"no\""));
            var scene = Layout.pages(score, score.paper()).get(0).scene();
            var labels = numbers(scene).stream().map(Scene.Caption::text).toList();
            check(labels.equals(always ? List.of("2\u20134") : List.of()),
                    "show authored multiple-rest number range only when requested");
        }
    }
}
