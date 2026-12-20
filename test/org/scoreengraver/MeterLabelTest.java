package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Score.*;

final class MeterLabelTest {
    private static final Meter BAR = new Meter(5, 8);

    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        Meter single = read("3 + 2", "");
        check(single.groups().equals(List.of(3, 2)) && single.symbol() == MeterSymbol.SINGLE_NUMBER,
                "a single row can still group the beats");
        check(glyphs(single).stream().allMatch(g -> g.y() == 2), "single row centered vertically");
        expect("2+2", "", 0xe082, 0xe08d, 0xe082);
        expect("6", "", 0xe086);
        expect("2", "2", 0xe082, 0xe082);
        expect("", "16", 0xe085, 0xe081, 0xe086);
        expect("02", "04", 0xe080, 0xe082, 0xe080, 0xe084);
        expect("(3+2)", "8", 0xe092, 0xe083, 0xe08d, 0xe082, 0xe093, 0xe088);
        expect("3x2", "8", 0xe083, 0xe091, 0xe082, 0xe088);
        expect("3½", "", 0xe083, 0xe098);
        expect("C", "", 0xe08a);
        expect("2+3", "4+8", 0xe082, 0xe08d, 0xe083, 0xe084, 0xe08d, 0xe088);
        Meter wide = read("2+3", "16");
        check(sign(wide).width() > sign(BAR).width(), "upper row reserves space");
        check(sign(read("2", "2+3")).width() == sign(wide).width(), "lower row reserves space");
        check(!wide.equals(read("2+3", "4")), "replacement-only change is visible");
        for (String invalid : List.of("3+?", "(3", "3)", "3+", "free"))
            check(read(invalid, "8").equals(BAR), "unsupported label falls back as a whole");
    }

    private static Meter read(String upper, String lower) throws Exception {
        String xml = "<TimeSig><sigN>5</sigN><sigD>8</sigD><textN>" + upper
                + "</textN><textD>" + lower + "</textD></TimeSig>";
        var time = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        Meter meter = MeterReader.nativeScore(time, new Meter(4, 4));
        check(meter.duration().equals(BAR.duration()), "display leaves timing intact");
        return meter;
    }

    private static Signatures sign(Meter meter) {
        return new Signatures(null, new Signature(Clef.of("G", 2, 0), 0, meter), true, 4, false);
    }

    private static List<Scene.Glyph> glyphs(Meter meter) {
        var ink = new ArrayList<Scene.Ink>();
        sign(meter).draw(ink, 0, 0);
        return ink.stream().filter(Scene.Glyph.class::isInstance).map(Scene.Glyph.class::cast)
                .filter(g -> g.code() >= 0xe080 && g.code() < 0xe0a0).toList();
    }

    private static void expect(String upper, String lower, Integer... codes) throws Exception {
        Meter meter = read(upper, lower);
        check(meter.groups().isEmpty(), "display-only labels cannot regroup beats");
        check(glyphs(meter).stream().map(Scene.Glyph::code).toList().equals(List.of(codes)), upper + "/" + lower);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
