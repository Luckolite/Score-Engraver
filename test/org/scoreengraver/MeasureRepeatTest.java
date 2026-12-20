package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class MeasureRepeatTest {
    private static Score parse(String measures) throws Exception {
        String xml = "<score-partwise><part>" + measures + "</part></score-partwise>";
        return MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static void run() throws Exception {
        String note = "<note><pitch><step>D</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";
        String bar = "<measure>" + note + "</measure>";
        String style = "<measure><attributes><measure-style>%s</measure-style></attributes>" + note + "</measure>";
        String stop = style.formatted("<measure-repeat type='stop'/>");
        for (int n : List.of(1, 2, 4)) {
            String start = style.formatted("<measure-repeat type='start'>" + n + "</measure-repeat>");
            var score = parse(bar.repeat(n) + start + bar.repeat(n * 2 - 1) + stop);
            var scene = Layout.engrave(score, 145);
            int symbol = n == 1 ? 0xe500 : n == 2 ? 0xe501 : 0xe502;
            check(scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == symbol).count() == 2,
                    "one sign per complete repeat group");
            check(scene.anchors().size() == n * 3 + 1 && score.staves().get(0).get(3 * n).repeat() == null,
                    "keep written events and stop before next bar");
            check(scene.ink().stream().filter(op -> op instanceof Scene.Glyph g && g.code() == 0xe0a2).count() == n + 1,
                    "hide only repeated whole notes");
            if (n > 1) check(parse(bar.repeat(n) + start + stop).staves().get(0).get(n).repeat() == null,
                    "an interrupted group keeps its original notes");
        }
        String lower = style.formatted("<measure-repeat type='start'>1</measure-repeat>")
                .replace("<measure-style>", "<measure-style number='2'>");
        var pair = parse(bar.replace("<measure>", "<measure><attributes><staves>2</staves></attributes>") + lower);
        check(pair.staves().get(0).get(1).repeat() == null && pair.staves().get(1).get(1).repeat() != null,
                "repeat applies only to selected staff");

        String rest = "<Rest><durationType>measure</durationType></Rest>";
        String measure = "<Measure><measureRepeatCount>%d</measureRepeatCount><voice>%s</voice></Measure>";
        String repeat = "<MeasureRepeat><subtype>4</subtype><durationType>measure</durationType></MeasureRepeat>";
        String xml = "<museScore><Score><Staff id='1'>" + measure.formatted(0, rest).repeat(4)
                + measure.formatted(1, rest) + measure.formatted(2, repeat) + measure.formatted(3, rest)
                + measure.formatted(4, rest) + "</Staff></Score></museScore>";
        var nativeFour = MuseScore.read(Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))), null);
        var rendered = Layout.engrave(nativeFour, 145);
        check(rendered.anchors().size() == 8 && rendered.ink().stream().filter(op -> op instanceof Scene.Glyph g
                && g.code() == 0xe502).count() == 1, "native four-bar repeat");
        check(TurnWindows.measure(nativeFour).quarters(6) == 0, "repeat placeholders are not a page-turn rest");
    }
}
