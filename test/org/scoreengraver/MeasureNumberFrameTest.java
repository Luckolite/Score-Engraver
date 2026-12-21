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
        bracketClearance();
        nativeSkyline();
        nativeBelowAlignment();
        nativeOpeningHeader();
        var removed = captions(STYLE, "", "<MeasureNumber><frameType>0</frameType><text>2</text></MeasureNumber>");
        check(!removed.get(1).enclosure().visible(), "local frame can be explicitly hidden");
        var added = captions(STYLE.replace("<measureNumberFrameType>1", "<measureNumberFrameType>0"), "",
                "<MeasureNumber><frameType>2</frameType><text>2</text></MeasureNumber>");
        check(added.get(1).enclosure().shape() == Enclosure.Shape.CIRCLE && added.get(1).enclosure().padding() == .3,
                "local enabled frame retains hidden source padding");
    }

    private static void nativeOpeningHeader() throws Exception {
        String style = STYLE + "<measureNumberAlign>left,top</measureNumberAlign><measureNumberPosAbove x='0' y='-2'/>";
        String xml = "<museScore version='4.70'><Score><Style>" + style + "</Style><Part><Staff id='1'/></Part><Staff id='1'>"
                + "<Measure>" + NOTE + "</Measure><Measure>" + NOTE + "</Measure><Measure>" + NOTE + "</Measure></Staff></Score></museScore>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var number = scene.ink().stream().filter(ink -> ink instanceof Caption c && c.role() == Credits.Role.MEASURE && c.text().equals("1"))
                .map(Caption.class::cast).findFirst().orElseThrow();
        var clef = scene.ink().stream().filter(ink -> ink instanceof Glyph g && g.clefWidth() > 0).map(Glyph.class::cast).findFirst().orElseThrow();
        var mark = SmuflGlyphs.mark(clef, SmuflGlyphs.find(clef.code()));
        var frame = number.measureFrame();
        double left = number.measureFrameLeft(frame);
        check(left < mark.right() && left + frame.width() > mark.left(), "opening frame control overlaps clef horizontally");
        double bottom = number.y() + frame.height() - frame.ascent() + number.frameStroke() / 2;
        check(bottom <= mark.top() - .5 + 1e-9, "native automatic number includes the opening clef in local clearance");
    }

    private static void nativeBelowAlignment() throws Exception {
        for (boolean framed : List.of(false, true)) {
            String style = (framed ? STYLE : STYLE.replace("<measureNumberFrameType>1", "<measureNumberFrameType>0"))
                    + "<measureNumberPlacementMode>below-system</measureNumberPlacementMode><measureNumberPosBelow x='0' y='2'/>";
            var base = measureAppearance(style + "<measureNumberAlign>left,baseline</measureNumberAlign>", 1, 1.75, false);
            var center = measureAppearance(style + "<measureNumberAlign>left,center</measureNumberAlign>", 1, 1.75, false);
            var top = measureAppearance(style + "<measureNumberAlign>left,top</measureNumberAlign>", 1, 1.75, false);
            double expected = framed ? 8.267 : 7.427;
            check(Math.abs(base.caption().y() - expected) < .12, "native below baseline accounts for printed text or frame height");
            check(Math.abs(center.caption().y() - base.caption().y() - .714) < .06, "native center alignment resolves optical midpoint");
            check(Math.abs(top.caption().y() - base.caption().y() - 1.427) < .08, "native top alignment advances full optical height");
        }
        var scene = nativeGroupScene(true, .5);
        var number = scene.ink().stream().filter(ink -> ink instanceof Caption c && c.role() == Credits.Role.MEASURE && c.text().equals("1"))
                .map(Caption.class::cast).findFirst().orElseThrow();
        var bracket = scene.ink().stream().filter(ink -> ink instanceof Bracket b && b.join() == Score.Join.BRACKET)
                .map(Bracket.class::cast).findFirst().orElseThrow();
        var hook = SmuflGlyphs.find(0xe004);
        var frame = number.measureFrame();
        check(number.measureFrameLeft(frame) < bracket.x() - bracket.width() / 2 + hook.left() + hook.width(),
                "native below bracket test overlaps horizontally");
        check(number.y() - frame.ascent() - number.frameStroke() / 2 >= bracket.bottom() + .5 + hook.descent() + .5 - 1e-9,
                "native below number frame clears bottom group hook");
        for (boolean below : List.of(false, true)) {
            double old = nativeGroupBaseline(below, .5);
            double dense = nativeGroupBaseline(below, 2);
            near(dense - old, below ? 1.5 : -1.5, "authored native clearance applies to both bracket hooks");
        }
    }

    private static Scene nativeGroupScene(boolean below, double gap) throws Exception {
        String style = STYLE + "<measureNumberPlacementMode>" + (below ? "below-system" : "above-system") + "</measureNumberPlacementMode>"
                + "<measureNumberMinDistance>" + gap + "</measureNumberMinDistance><measureNumberPosAbove x='0' y='-2'/>"
                + "<measureNumberPosBelow x='0' y='0'/>";
        String notes = "<Measure>" + NOTE + "</Measure><Measure>" + NOTE + "</Measure>";
        String xml = "<museScore version='4.70'><Score><Style>" + style + "</Style><Part><Staff id='1'><bracket type='0' span='2' col='0'/></Staff>"
                + "<Staff id='2'/></Part><Staff id='1'>" + notes + "</Staff><Staff id='2'>" + notes + "</Staff></Score></museScore>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        return Layout.pages(score, score.paper()).get(0).scene();
    }

    private static double nativeGroupBaseline(boolean below, double gap) throws Exception {
        var scene = nativeGroupScene(below, gap);
        var number = scene.ink().stream().filter(ink -> ink instanceof Caption c && c.role() == Credits.Role.MEASURE && c.text().equals("1"))
                .map(Caption.class::cast).findFirst().orElseThrow();
        var bracket = scene.ink().stream().filter(ink -> ink instanceof Bracket b && b.join() == Score.Join.BRACKET)
                .map(Bracket.class::cast).findFirst().orElseThrow();
        return number.y() - (below ? bracket.bottom() : bracket.top());
    }

    private static void nativeSkyline() throws Exception {
        for (int pitch : List.of(84, 96)) {
            double zero = nativeNumberBaseline(pitch, 0, true);
            double half = nativeNumberBaseline(pitch, .5, true);
            double two = nativeNumberBaseline(pitch, 2, true);
            near(half, zero - .5, "native measure number follows authored skyline clearance");
            near(two, zero - 2, "native measure number reserves larger authored note clearance");
            check(Math.abs(zero - (pitch == 84 ? -2.954 : -6.454)) < .45,
                    "native high-note number is moved outside its actual local notation range");
            near(nativeNumberBaseline(pitch, 2, false), -2, "native manual measure number bypasses automatic placement");
            near(nativeNumberBaseline(pitch, 2, true, .5, false), half, "local native measure number clearance overrides score style");
            near(nativeNumberBaseline(pitch, 2, true, -1.0, false), two, "native negative local clearance inherits score style");
        }
        double below = nativeNumberBaseline(36, .5, true, null, true);
        check(below > 10, "native below-system number clears low ledger-note ink");
        near(nativeNumberBaseline(36, 2, true, null, true), below + 1.5, "below-system number follows authored gap");
    }

    private static double nativeNumberBaseline(int pitch, double gap, boolean automatic) throws Exception {
        return nativeNumberBaseline(pitch, gap, automatic, null, false);
    }

    private static double nativeNumberBaseline(int pitch, double gap, boolean automatic, Double localGap, boolean below) throws Exception {
        String notes = ("<Chord><durationType>quarter</durationType><Note><pitch>" + pitch
                + "</pitch><tpc>14</tpc></Note></Chord>").repeat(4);
        String number = "<MeasureNumber><autoplace>" + (automatic ? 1 : 0) + "</autoplace>"
                + (localGap == null ? "" : "<minDistance>" + localGap + "</minDistance>") + "<text>2</text></MeasureNumber>";
        String style = STYLE + "<measureNumberAlignToBarline>0</measureNumberAlignToBarline><measureNumberHPlacement>center</measureNumberHPlacement>"
                + "<measureNumberMinDistance>" + gap + "</measureNumberMinDistance><measureNumberPosAbove x='0' y='-2'/>"
                + (below ? "<measureNumberPlacementMode>below-system</measureNumberPlacementMode><measureNumberPosBelow x='0' y='2'/>" : "");
        String xml = "<museScore version='4.70'><Score><Style>" + style + "</Style><Part><Staff id='1'/></Part><Staff id='1'>"
                + "<Measure><voice>" + notes + "</voice></Measure><Measure><measureNumberMode>1</measureNumberMode>" + number
                + "<voice>" + notes + "</voice></Measure><Measure><voice>" + notes + "</voice></Measure></Staff></Score></museScore>";
        var score = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var caption = scene.ink().stream().filter(ink -> ink instanceof Caption c && c.role() == Credits.Role.MEASURE && c.text().equals("2"))
                .map(Caption.class::cast).findFirst().orElseThrow();
        double top = scene.anchors().stream().filter(anchor -> anchor.bar() == 1).mapToDouble(Anchor::top).findFirst().orElseThrow();
        return caption.y() - top;
    }

    private static void bracketClearance() throws Exception {
        String group = "<part-list><part-group type='start' number='1'><group-symbol>bracket</group-symbol></part-group>"
                + "<score-part id='P1'><part-name>One</part-name></score-part>"
                + "<score-part id='P2'><part-name>Two</part-name></score-part><part-group type='stop' number='1'/></part-list>";
        String note = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        for (boolean authored : List.of(false, true)) {
            String number = authored ? "<measure-numbering default-y='16'>system</measure-numbering>" : "";
            String xml = "<score-partwise>" + group + "<part id='P1'><measure number='1'>" + note
                    + "</measure><measure number='2'><print new-system='yes'>" + number + "</print>" + note + "</measure></part>"
                    + "<part id='P2'><measure number='1'>" + note + "</measure><measure number='2'><print new-system='yes'/>"
                    + note + "</measure></part></score-partwise>";
            var score = MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            var scene = Layout.engrave(score, 110);
            var caption = scene.ink().stream().filter(ink -> ink instanceof Caption c && c.role() == Credits.Role.MEASURE && c.text().equals("2"))
                    .map(Caption.class::cast).findFirst().orElseThrow();
            var bracket = scene.ink().stream().filter(ink -> ink instanceof Bracket b && b.join() == Score.Join.BRACKET && b.top() > caption.y())
                    .map(Bracket.class::cast).min(java.util.Comparator.comparingDouble(Bracket::top)).orElseThrow();
            var hook = SmuflGlyphs.find(0xe003);
            double hookLeft = bracket.x() - bracket.width() / 2 + hook.left();
            check(caption.x() < hookLeft + hook.width() && caption.x() + caption.halfWidth()*2 > hookLeft,
                    "bracket control has actual horizontal hook overlap");
            if (authored) near(caption.y(), bracket.top() - 1.6, "explicit XML number y remains source-authored");
            else check(caption.y() <= bracket.top() - .5 + hook.descent() - hook.height() - .35 + 1e-9,
                    "automatic opening measure number has vertical bracket hook clearance");
        }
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
        return measureAppearance(style, factor, space, true);
    }

    private static MeasureNumbers.Placed measureAppearance(String style, double factor, double space, boolean alternate) throws Exception {
        var root = Xml.parse(new ByteArrayInputStream(("<museScore version='4.70'><Score><Style>" + style
                + "</Style></Score></museScore>").getBytes(StandardCharsets.UTF_8)));
        var appearance = MeasureNumbers.Appearance.nativeStyle(Xml.children(Xml.children(root, "Score").get(0), "Style").get(0), alternate);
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
