package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class PositionedCreditTest {
    private static final String DEFAULTS = "<defaults><scaling><millimeters>7</millimeters><tenths>40</tenths></scaling>"
            + "<page-layout><page-height>1600</page-height><page-width>1200</page-width><page-margins type='both'>"
            + "<left-margin>80</left-margin><right-margin>80</right-margin><top-margin>80</top-margin><bottom-margin>80</bottom-margin>"
            + "</page-margins></page-layout></defaults>";
    private static final String BODY = "<part><measure><note><pitch><step>C</step><octave>4</octave></pitch>"
            + "<duration>4</duration><type>whole</type></note></measure></part>";

    static void run() throws Exception {
        positioned();
        overlap();
        nonOverlappingOrder();
    }

    public static void main(String[] args) throws Exception { run(); }

    private static String credit(String role, int y, int size, String valign, String text) {
        return "<credit page='1'><credit-type>" + role + "</credit-type><credit-words default-x='600' default-y='" + y
                + "' font-size='" + size + "' justify='center' valign='" + valign + "'>" + text + "</credit-words></credit>";
    }

    private static Score score(String credits) throws Exception {
        String xml = "<score-partwise>" + DEFAULTS + credits + BODY + "</score-partwise>";
        return MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static Caption caption(Scene page, Credits.Role role) {
        return page.ink().stream().filter(x -> x instanceof Caption c && c.role() == role)
                .map(Caption.class::cast).findFirst().orElseThrow();
    }

    private static double anchor(Caption caption, double fraction) {
        var b = TextMetrics.inkBounds(caption.content(), caption.size());
        if (fraction == 0) return caption.y() - b.rise();
        if (fraction == .5) return caption.y() + (b.drop() - b.rise()) / 2;
        if (fraction == 1) return caption.y() + b.drop();
        return caption.y();
    }

    private static void positioned() throws Exception {
        var score = score(credit("title",1480,24,"top","TITLE Ascenders")
                + credit("subtitle",1400,12,"middle","subtitle descenders")
                + credit("composer",1200,12,"bottom","Composer")
                + credit("lyricist",1280,12,"baseline","Lyricist"));
        var page = Layout.pages(score, score.paper()).get(0).scene();
        for (var entry : score.credits()) {
            var actual = caption(page, entry.role());
            check(Math.abs(anchor(actual, entry.position().baselineFraction()) - entry.position().y()) < 1e-9,
                    "positioned credit respects its authored physical vertical alignment");
        }
    }

    private static void nonOverlappingOrder() throws Exception {
        var score = score(credit("title",1480,24,"top","TITLE Ascenders")
                + credit("subtitle",1400,12,"middle","subtitle descenders")
                + credit("composer",1330,12,"bottom","Composer")
                + credit("lyricist",1280,12,"baseline","Lyricist"));
        var page = Layout.pages(score, score.paper()).get(0).scene();
        for (var entry : score.credits()) {
            var actual = caption(page, entry.role());
            check(Math.abs(anchor(actual, entry.position().baselineFraction()) - entry.position().y()) < 1e-9,
                    "non-overlapping authored attribution positions keep their source vertical order");
        }
    }

    private static void overlap() throws Exception {
        var score = score(credit("title",1480,24,"top","TITLE Ascenders")
                + credit("subtitle",1470,12,"top","subtitle descenders"));
        var page = Layout.pages(score, score.paper()).get(0).scene();
        var title = caption(page, Credits.Role.TITLE);
        var subtitle = caption(page, Credits.Role.SUBTITLE);
        check(Math.abs(anchor(title, 0) - 12) < 1e-9 && anchor(subtitle, 0) >= anchor(title, 1),
                "existing positioned credit collision ordering remains effective");
    }
}
