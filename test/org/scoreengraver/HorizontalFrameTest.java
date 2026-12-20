package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class HorizontalFrameTest {
    private static final String MEASURE = "<Measure><voice><Chord><durationType>whole</durationType>"
            + "<Note><pitch>60</pitch><tpc>14</tpc></Note></Chord></voice></Measure>";
    private static final String FRAME = "<HBox><width>12</width><topGap>1</topGap><bottomGap>1</bottomGap>"
            + "<createSystemHeader>0</createSystemHeader>%s</HBox>";
    private static final String TEXT = "<Text><style>frame</style><text>Interlude</text></Text>";

    private static Score score(String bars) throws Exception {
        return nativeScore("<museScore version='4.70'><Score><Style><frameFontSize>10</frameFontSize>"
                + "<frameColor r='24' g='108' b='64' a='255'/></Style><Staff>" + bars + "</Staff></Score></museScore>");
    }

    private static List<Line> staff(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Line.class::isInstance).map(Line.class::cast)
                .filter(line -> line.role() == LineRole.STAFF).toList();
    }

    private static long clefs(Scene scene) {
        return Scene.leaves(scene.ink()).filter(op -> op instanceof Glyph g && g.code() == 0xe050).count();
    }

    private static Caption caption(Scene scene) {
        return Scene.leaves(scene.ink()).filter(Caption.class::isInstance).map(Caption.class::cast)
                .filter(c -> c.text().equals("Interlude")).findFirst().orElseThrow();
    }

    static void run() throws Exception {
        var score = score(MEASURE.repeat(2) + FRAME.formatted(TEXT) + MEASURE.repeat(2));
        check(score.staves().get(0).size() == 4, "horizontal frame does not create a measure");
        var scene = Layout.engrave(score, 120);
        var lines = staff(scene);
        check(lines.size() == 10 && scene.anchors().size() == 4, "horizontal frame splits staff only");
        double left = lines.get(0).endX(), right = lines.get(5).x();
        check(Math.abs(right - left - 14) < 1e-8, "authored horizontal width and gaps");
        check(clefs(scene) == 1, "plain horizontal frame preserves current signatures");
        var text = caption(scene);
        check(text.x() >= left && text.x() + text.content().width(text.size()) <= right + 1e-8
                && text.content().runs().stream().anyMatch(r -> r.style().argb() == 0xff186c40), "frame text and style");

        var header = Layout.engrave(score(MEASURE.repeat(2) + "<HBox><width>12</width></HBox>" + MEASURE.repeat(2)), 120);
        lines = staff(header);
        check(clefs(header) == 2 && lines.size() == 10
                && Math.abs(lines.get(5).x() - lines.get(0).endX() - 12) < 1e-8,
                "default horizontal frame recreates the header without an extra gap");

        var leading = Layout.engrave(score(FRAME.formatted(TEXT) + MEASURE.repeat(4)), 120);
        check(staff(leading).size() == 5 && caption(leading).x() + 14 <= staff(leading).get(0).x() + 1e-8,
                "leading frame reserves width before the first staff rule");
        var trailing = Layout.engrave(score(MEASURE.repeat(4) + FRAME.formatted(TEXT)), 120);
        check(staff(trailing).size() == 5 && caption(trailing).x() >= staff(trailing).get(0).endX(),
                "trailing frame retains its content");
        check(trailing.anchors().size() == 4 && caption(trailing).x() + 12 <= trailing.width(), "trailing frame fits the page");

        var split = score(MEASURE.repeat(2) + FRAME.formatted(TEXT + "<LayoutBreak><subtype>line</subtype></LayoutBreak>")
                + MEASURE.repeat(2));
        var prepared = Layout.prepare(split, split.paper());
        check(prepared.boxes().size() == 2 && prepared.boxes().get(0).end() == 2,
                "horizontal frame can end its preceding system");
        check(caption(prepared.scene()).y() < staff(prepared.scene()).get(5).y(), "frame stays with preceding system");

        String data = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(RasterTest.sample().bytes());
        String image = "<Image><path>" + data + "</path><size w='2' h='2'/><offset x='1' y='1'/></Image>";
        var picture = Layout.engrave(score(MEASURE.repeat(2) + FRAME.formatted(image) + MEASURE.repeat(2)), 120);
        var raster = Scene.leaves(picture.ink()).filter(Raster.class::isInstance).map(Raster.class::cast).findFirst().orElseThrow();
        check(Math.abs(raster.x() - staff(picture).get(0).endX() - 1) < 1e-8
                && raster.width() == 2 && raster.height() == 2, "horizontal frame embeds positioned raster");
    }
}
