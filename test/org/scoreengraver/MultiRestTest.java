package org.scoreengraver;

import static org.scoreengraver.TestScores.*;

final class MultiRestTest {
    static void run() throws Exception {
        String rest = "<note><rest measure='yes'/><duration>4</duration></note></measure>";
        String first = "<measure><attributes><staff-details><staff-lines>%d</staff-lines></staff-details>"
                + "<measure-style><multiple-rest %s>%d</multiple-rest></measure-style></attributes>";
        for (int lines = 1; lines <= 5; lines++) {
            var score = parse(first.formatted(lines, "", 2) + rest + "<measure>" + rest);
            var scene = Layout.engrave(score, 100);
            var bar = group(scene);
            double top = scene.anchors().get(0).top();
            check(bar.centerY() == top + (lines - 1) * .5 && scene.anchors().get(1).y() == bar.centerY(),
                    "rest and anchors follow staff height");
            check(bar.wholeY() == top + Math.max(0, (lines - 3) * .5), "whole rest follows available staff rules");
            check(bar.numberY() == top - (lines == 1 ? 2 : 1.5), "number above top rule");
            check(!bar.symbols() && bar.style().thickness() == .7 && bar.style().cap() == .2
                    && Math.abs(new RestGroups(score).margin() - 1.34) < 1e-6, "H-bar defaults");
        }
        var symbols = parse(first.formatted(5, "use-symbols='yes'", 7) + rest + ("<measure>" + rest).repeat(6)
                + first.formatted(5, "", 2) + rest + "<measure>" + rest);
        var scene = Layout.engrave(symbols, 100);
        var groups = scene.ink().stream().filter(Scene.MultiRest.class::isInstance).map(Scene.MultiRest.class::cast).toList();
        check(groups.size() == 2 && groups.get(0).symbols() && !groups.get(1).symbols() && scene.anchors().size() == 9,
                "symbol choice stays with the requested run");
        String svg = Svg.render(scene, new byte[0]);
        for (int glyph : new int[]{0xe4e1, 0xe4e2, 0xe4e3})
            check(svg.contains("&#" + glyph + ";"), "4 + 2 + 1 rest symbols");

        String staff = "<museScore version='4.70'><Score><Style><createMultiMeasureRests>1</createMultiMeasureRests>"
                + "<minEmptyMeasures>1</minEmptyMeasures>%s</Style><Staff id='1'>%s</Staff></Score></museScore>";
        String empty = "<Measure><voice><Rest><durationType>measure</durationType></Rest></voice></Measure>";
        String style = "<mmRestHBarThickness>1</mmRestHBarThickness><mmRestHBarVStrokeThickness>0.34</mmRestHBarVStrokeThickness>"
                + "<mmRestHBarVStrokeHeight>2.6</mmRestHBarVStrokeHeight><multiMeasureRestMargin>1.7</multiMeasureRestMargin>"
                + "<mmRestNumberPos>2.5</mmRestNumberPos><singleMeasureMMRestUseNormalRest>0</singleMeasureMMRestUseNormalRest>";
        var custom = nativeScore(staff.formatted(style, empty));
        var bar = group(Layout.engrave(custom, 100));
        check(!bar.symbols() && bar.masked() && bar.style().height() == 2.6 && bar.style().cap() == .34
                && bar.style().thickness() == 1 && Math.abs(new RestGroups(custom).margin() - 1.79) < 1e-6,
                "native single-bar count, masked number and stroke settings");
        String hide = "<singleMeasureMMRestShowNumber>0</singleMeasureMMRestShowNumber>";
        check(!group(Layout.engrave(nativeScore(staff.formatted(hide, empty)), 100)).numbered(), "single silent bar");
        String traditional = "<oldStyleMultiMeasureRests>1</oldStyleMultiMeasureRests>"
                + "<mmRestOldStyleMaxMeasures>7</mmRestOldStyleMaxMeasures>";
        for (int n : new int[]{7, 8})
            check(group(Layout.engrave(nativeScore(staff.formatted(traditional, empty.repeat(n))), 100)).symbols() == (n == 7),
                    "native traditional limit");
    }

    private static Scene.MultiRest group(Scene scene) {
        return scene.ink().stream().filter(Scene.MultiRest.class::isInstance)
                .map(Scene.MultiRest.class::cast).findFirst().orElseThrow();
    }
}
