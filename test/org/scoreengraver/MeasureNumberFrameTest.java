package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

/** Native ordinary, alternate, and explicitly overridden measure-number frames. */
final class MeasureNumberFrameTest {
    private static final String STYLE = "<showMeasureNumber>1</showMeasureNumber><showMeasureNumberOne>1</showMeasureNumberOne>"
            + "<measureNumberSystem>0</measureNumberSystem><measureNumberInterval>1</measureNumberInterval>"
            + "<measureNumberFrameType>1</measureNumberFrameType><measureNumberFramePadding>.3</measureNumberFramePadding>"
            + "<measureNumberFrameWidth>.12</measureNumberFrameWidth><measureNumberFontSize>10</measureNumberFontSize>"
            + "<measureNumberAlternateFrameType>2</measureNumberAlternateFrameType><measureNumberAlternateFontSize>15</measureNumberAlternateFontSize>"
            + "<measureNumberAlternatePosAbove x='0' y='-4'/>";
    private static final String NOTE = "<voice><Chord><durationType>whole</durationType><Note><pitch>72</pitch><tpc>14</tpc></Note></Chord></voice>";

    static void run() throws Exception {
        var ordinary = captions(STYLE, "", "");
        check(ordinary.size() == 3 && ordinary.stream().allMatch(c -> c.enclosure().shape() == Enclosure.Shape.RECTANGLE),
                "ordinary measure numbers use authored frame");
        for (Caption caption : ordinary) {
            var frame = caption.measureFrame();
            check(Math.abs(frame.width() - frame.height()) < 1e-9 && Math.abs(frame.width() - 2.16) < .05,
                    "native one-digit labels have optical square minimum");
            near(caption.frameStroke(), .12, "authored border width");
            near(caption.measureFrameLeft(frame) - caption.frameStroke() / 2, caption.x(), "left aligned native frame follows the authored edge");
        }
        var multi = captions(STYLE, "<noOffset>9</noOffset>", "");
        check(multi.stream().allMatch(c -> c.measureFrame().width() > c.measureFrame().height() + .4),
                "native multi-digit frame widens without extra height");
        var local = captions(STYLE, "", "<MeasureNumber><style>measure_number_alternate</style><text>2</text></MeasureNumber>");
        check(local.get(0).enclosure().shape() == Enclosure.Shape.RECTANGLE
                && local.get(1).enclosure().shape() == Enclosure.Shape.CIRCLE && local.get(2).enclosure().shape() == Enclosure.Shape.RECTANGLE,
                "local native alternate number chooses its own frame");
        check(local.get(1).size() > local.get(0).size() * 1.49 && local.get(1).y() < local.get(0).y() - 1.5,
                "alternate number uses its own font and authored vertical position");
        var global = captions(STYLE + "<measureNumberTextStyle>measure_number_alternate</measureNumberTextStyle>", "",
                "<MeasureNumber><style>measure_number</style><text>2</text></MeasureNumber>");
        check(global.get(0).enclosure().shape() == Enclosure.Shape.CIRCLE && global.get(1).enclosure().shape() == Enclosure.Shape.RECTANGLE,
                "global alternate defaults can be overridden locally");
        for (var align : List.of(Align.CENTER, Align.RIGHT)) {
            var aligned = captions(STYLE + "<measureNumberHPlacement>" + align.name().toLowerCase(java.util.Locale.ROOT)
                    + "</measureNumberHPlacement>", "", "").get(0);
            var frame = aligned.measureFrame();
            double edge = aligned.measureFrameLeft(frame) + (align == Align.CENTER ? frame.width() / 2
                    : frame.width() + aligned.frameStroke() / 2);
            near(edge, aligned.x(), "framed number aligns its outer bounds according to the source");
        }
        physical();
        measurePlacement();
        var removed = captions(STYLE, "", "<MeasureNumber><frameType>0</frameType><text>2</text></MeasureNumber>");
        check(!removed.get(1).enclosure().visible(), "local frame can be explicitly hidden");
        var added = captions(STYLE.replace("<measureNumberFrameType>1", "<measureNumberFrameType>0"), "",
                "<MeasureNumber><frameType>2</frameType><text>2</text></MeasureNumber>");
        check(added.get(1).enclosure().shape() == Enclosure.Shape.CIRCLE && added.get(1).enclosure().padding() == .3,
                "local enabled frame retains hidden source padding");
    }

    private static void measurePlacement() throws Exception {
        String bar = STYLE + "<measureNumberHPlacement>center</measureNumberHPlacement>";
        var barline = captions(bar, "", "");
        var left = captions(STYLE + "<measureNumberAlignToBarline>0</measureNumberAlignToBarline>", "", "");
        var center = captions(bar + "<measureNumberAlignToBarline>0</measureNumberAlignToBarline>", "", "");
        var right = captions(STYLE + "<measureNumberHPlacement>right</measureNumberHPlacement>"
                + "<measureNumberAlignToBarline>0</measureNumberAlignToBarline>", "", "");
        check(left.get(0).x() > barline.get(0).x() + 2, "inside first measure numbers follow the initial signature header");
        for (int i = 0; i < center.size(); i++) {
            near(center.get(i).x(), (left.get(i).x() + right.get(i).x()) / 2, "number follows measure midpoint");
            if (i + 1 < center.size()) near(right.get(i).x(), barline.get(i + 1).x(), "right alignment uses next barline");
            if (i > 0) near(left.get(i).x(), barline.get(i).x(), "inside ordinary measure begins at current barline");
        }
    }

    private static void physical() throws Exception {
        String global = STYLE + "<measureNumberTextStyle>measure_number_alternate</measureNumberTextStyle>";
        for (boolean dependent : List.of(false, true)) {
            String style = global + "<measureNumberAlternateFontSpatiumDependent>" + (dependent ? 1 : 0)
                    + "</measureNumberAlternateFontSpatiumDependent>";
            var normal = measureAppearance(style, 1, 1.75);
            for (double factor : List.of(.6, 1.3)) {
                var cue = measureAppearance(style, factor, 1.75);
                near(cue.caption().size(), normal.caption().size(), "native measure number text is score-relative");
                near(cue.caption().y(), -4 * factor, "authored native staff-space offset follows local rules");
            }
            var small = measureAppearance(style, 1, 1.25);
            var large = measureAppearance(style, 1, 2.5);
            double ratio = dependent ? 1 : 2;
            near(small.caption().size(), large.caption().size() * ratio, "native point font follows its scope");
            near(small.caption().frameStroke(), large.caption().frameStroke() * ratio, "native frame stroke follows its scope");
            var overridden = captions(style + "<spatium>1.25</spatium>", "", "<MeasureNumber><style>measure_number_alternate</style>"
                    + "<sizeIsSpatiumDependent>" + (dependent ? 0 : 1) + "</sizeIsSpatiumDependent><text>2</text></MeasureNumber>");
            double localRatio = dependent ? 1.4 : 1 / 1.4;
            check(Math.abs(overridden.get(1).size() / overridden.get(0).size() - localRatio) < .02,
                    "local native measure number font scope overrides its inherited size correctly");
            near(overridden.get(1).frameStroke(), overridden.get(0).frameStroke() * localRatio, "local border stroke follows scope");
        }
    }

    private static MeasureNumbers.Placed measureAppearance(String style, double factor, double space) throws Exception {
        var root = Xml.parse(new ByteArrayInputStream(("<museScore version='4.70'><Score><Style>" + style
                + "</Style></Score></museScore>").getBytes(StandardCharsets.UTF_8)));
        var appearance = MeasureNumbers.Appearance.nativeStyle(Xml.children(Xml.children(root, "Score").get(0), "Style").get(0), true);
        return appearance.place("2", 0, 0, 4 * factor, factor, new Paper(120, 160, 8, 8, 8, 8, space));
    }

    private static List<Caption> captions(String style, String first, String local) throws Exception {
        String xml = "<museScore version='4.70'><Score><Style>" + style + "</Style><Part><Staff id='1'/></Part><Staff id='1'>"
                + "<Measure>" + first + NOTE + "</Measure><Measure><measureNumberMode>1</measureNumberMode>" + local + NOTE
                + "</Measure><Measure>" + NOTE + "</Measure></Staff></Score></museScore>";
        var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var score = MuseScore.read(root, null);
        var page = Layout.pages(score, score.paper()).get(0).scene();
        return page.ink().stream().filter(ink -> ink instanceof Caption c && c.role() == Credits.Role.MEASURE)
                .map(Caption.class::cast).toList();
    }

    private static void near(double actual, double expected, String message) {
        check(Math.abs(actual - expected) < 1e-9, message);
    }

    public static void main(String[] args) throws Exception { run(); }
}
