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
        return nativeScore("<museScore version='4.70'><programVersion>4.7.5</programVersion><Score><Style><frameFontSize>10</frameFontSize>"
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

    private static double textY(Scene scene, String text) {
        return Scene.leaves(scene.ink()).filter(Caption.class::isInstance).map(Caption.class::cast)
                .filter(c -> c.text().equals(text)).findFirst().orElseThrow().y();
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

        var overlay = Layout.engrave(score(MEASURE.repeat(2)
                + "<HBox><width>0</width><createSystemHeader>0</createSystemHeader>" + TEXT + "</HBox>"
                + MEASURE.repeat(2)), 120);
        lines = staff(overlay);
        check(lines.size() == 10 && Math.abs(lines.get(5).x() - lines.get(0).endX()) < 1e-8,
                "zero-width frame preserves continuous staff positions");
        check(Math.abs(caption(overlay).x() - lines.get(0).endX()) < 1e-8
                && caption(overlay).size() > 1, "authored zero-width overlay remains visible");

        var backwards = Layout.engrave(score(MEASURE.repeat(2)
                + "<HBox><width>-3</width><createSystemHeader>0</createSystemHeader>" + TEXT + "</HBox>"
                + MEASURE.repeat(2)), 120);
        lines = staff(backwards);
        check(lines.size() == 10 && Math.abs(lines.get(5).x() - lines.get(0).endX() + 3) < 1e-8,
                "negative horizontal spacer preserves authored staff overlap");
        check(Math.abs(caption(backwards).x() - lines.get(0).endX()) < 1e-8,
                "negative spacer text remains anchored at the previous rule end");

        var nestedScore = score("<VBox><height>8</height><boxAutoSize>0</boxAutoSize>"
                + FRAME.formatted(TEXT) + "</VBox>" + MEASURE.repeat(4));
        var nested = Layout.engrave(nestedScore, 120);
        check(staff(nested).size() == 5 && nestedScore.systemLayout().framesAt(0).get(0).horizontalChildren().size() == 1,
                "horizontal frame inside a vertical frame does not interrupt the staff");
        var nestedCaption = caption(nested);
        double nestedTop = nestedCaption.y() - .91 * nestedCaption.size();
        check(Math.abs(staff(nested).get(0).y() - nestedTop - 15) < 1e-6,
                "nested frame content starts at its authored height plus the native frame-to-system clearance");

        var detached = score(FRAME.formatted(TEXT + "<LayoutBreak><subtype>line</subtype></LayoutBreak>")
                + MEASURE.repeat(4));
        var detachedLayout = Layout.prepare(detached, detached.paper());
        check(detachedLayout.boxes().size() == 2 && detachedLayout.boxes().get(0).first() == 0
                && detachedLayout.boxes().get(0).end() == 0, "leading break-ending frame receives its own system");
        check(caption(detachedLayout.scene()).y() < staff(detachedLayout.scene()).get(0).y()
                && detachedLayout.scene().anchors().size() == 4, "independent row keeps content and playback order");
        var detachedPage = score(FRAME.formatted(TEXT + "<LayoutBreak><subtype>page</subtype></LayoutBreak>")
                + MEASURE.repeat(4));
        var detachedPages = Layout.pages(detachedPage, detachedPage.paper());
        check(detachedPages.size() == 2 && detachedPages.get(0).scene().anchors().isEmpty()
                && detachedPages.get(1).scene().anchors().size() == 4, "leading frame can occupy its own page");

        String breakFrame = FRAME.formatted(TEXT + "<LayoutBreak><subtype>line</subtype></LayoutBreak>");
        String secondFrame = FRAME.formatted(TEXT.replace("Interlude", "Study") + "<LayoutBreak><subtype>page</subtype></LayoutBreak>");
        var consecutive = score(MEASURE.repeat(2) + breakFrame + secondFrame + MEASURE.repeat(2));
        var consecutiveLayout = Layout.prepare(consecutive, consecutive.paper());
        check(consecutiveLayout.boxes().size() == 3 && consecutiveLayout.boxes().get(1).first() == 2
                && consecutiveLayout.boxes().get(1).end() == 2, "consecutive frame breaks retain a separate row");
        check(consecutiveLayout.boxes().get(2).pageBreak() && consecutiveLayout.scene().anchors().size() == 4,
                "the final frame's page break controls the next measure");

        String vertical = "<VBox><height>8</height><boxAutoSize>0</boxAutoSize>"
                + "<Text><style>subtitle</style><text>Vertical</text></Text></VBox>";
        var mixed = Layout.prepare(score(MEASURE.repeat(2) + FRAME.formatted(TEXT) + vertical + MEASURE.repeat(2)),
                score.paper());
        check(mixed.boxes().size() == 2 && caption(mixed.scene()).y() < textY(mixed.scene(), "Vertical"),
                "horizontal frame before vertical frame ends the previous music system");
        var reverse = Layout.prepare(score(MEASURE.repeat(2) + vertical + FRAME.formatted(TEXT) + MEASURE.repeat(2)),
                score.paper());
        check(reverse.boxes().size() == 2 && textY(reverse.scene(), "Vertical") < caption(reverse.scene()).y(),
                "vertical frame before horizontal frame remains above the next system");
        String secondVertical = vertical.replace("Vertical", "Below");
        var sandwich = Layout.prepare(score(MEASURE.repeat(2) + vertical + FRAME.formatted(TEXT)
                + secondVertical + MEASURE.repeat(2)), score.paper());
        check(textY(sandwich.scene(), "Vertical") < caption(sandwich.scene()).y()
                && caption(sandwich.scene()).y() < textY(sandwich.scene(), "Below")
                && sandwich.scene().anchors().size() == 4, "mixed frame groups preserve their source ordering");

        var tiny = score("<HBox><width>1</width><createSystemHeader>0</createSystemHeader></HBox>" + MEASURE);
        var tinyRule = staff(Layout.pages(tiny, tiny.paper()).get(0).scene()).get(0);
        check(tinyRule.endX() < tiny.paper().width() * .55, "small frame does not force final system justification");
        var largeTail = score(MEASURE + "<HBox><width>20</width><createSystemHeader>0</createSystemHeader></HBox>");
        var tailRule = staff(Layout.pages(largeTail, largeTail.paper()).get(0).scene()).get(0);
        check(Math.abs(tailRule.endX() + 20 - (largeTail.paper().width() - largeTail.paper().right())) < .2,
                "final frame is included in the final-system fill decision");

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
