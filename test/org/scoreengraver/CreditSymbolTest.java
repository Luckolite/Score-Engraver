package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

/** MusicXML credits may interleave text and independently styled canonical music glyphs. */
final class CreditSymbolTest {
    private static final String DEFAULTS = "<defaults><scaling><millimeters>7</millimeters><tenths>40</tenths></scaling>"
            + "<page-layout><page-height>1600</page-height><page-width>1200</page-width><page-margins type='both'>"
            + "<left-margin>80</left-margin><right-margin>80</right-margin><top-margin>80</top-margin><bottom-margin>80</bottom-margin>"
            + "</page-margins></page-layout></defaults>";
    private static final String NOTE = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>";

    static void run() throws Exception {
        mixedTitle();
        positionedSymbols();
        pageSymbol();
    }

    private static Score score(String credits, boolean twoPages) throws Exception {
        String xml = "<score-partwise version='4.0'>" + DEFAULTS + credits + "<part><measure number='1'>" + NOTE + "</measure>"
                + (twoPages ? "<measure number='2'><print new-page='yes'/>" + NOTE + "</measure>" : "") + "</part></score-partwise>";
        return MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static void mixedTitle() throws Exception {
        String credit = "<credit page='1'><credit-type>title</credit-type><credit-words default-x='600' default-y='1500'"
                + " justify='center' valign='top' font-size='16' font-weight='bold'>Symbols </credit-words>"
                + "<credit-symbol color='#B80030'>segno</credit-symbol><credit-words> and </credit-words>"
                + "<credit-symbol font-size='28'>segno</credit-symbol></credit>";
        var score = score(credit, false);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var caption = captions(scene, Credits.Role.TITLE).get(0);
        var content = caption.content();
        int code = SmuflGlyphs.find("segno").code();
        String symbol = new String(Character.toChars(code));
        check(content.hasCreditMusic() && content.value().equals("Symbols " + symbol + " and " + symbol), "credit symbol interleaves with surrounding words");
        var first = content.inlineAt(content.value().indexOf(code));
        var second = content.inlineAt(content.value().lastIndexOf(code));
        check(first != null && second != null && Math.abs(second.fontSize() / first.fontSize() - 28.0 / 16) < 1e-9,
                "repeated credit glyphs retain distinct per-run point sizes");
        check(content.runs().stream().anyMatch(run -> run.text().contains(symbol) && run.style().bold() && run.style().argb() == 0xffb80030),
                "credit symbol inherits surrounding non-positional formatting");
        var optical = TextMetrics.inkBounds(content, caption.size());
        check(Math.abs(caption.y() - optical.rise() - 10) < 1e-9, "mixed credit top alignment uses actual glyph bounds");
        check(caption.y() + optical.drop() < scene.anchors().get(0).top(), "symbol credits reserve their full outline before music");
        String svg = Svg.render(scene, new byte[0]);
        String token = "&#" + code + ";";
        check(svg.indexOf(token) != svg.lastIndexOf(token) && svg.contains("font:" + first.fontSize() + "px music")
                && svg.contains("font:" + second.fontSize() + "px music"), "both inline glyph sizes reach shared SVG output");
    }

    private static void positionedSymbols() throws Exception {
        String credit = "<credit page='1'><credit-type>title</credit-type>"
                + "<credit-symbol default-x='300' default-y='1500' halign='center' valign='top' font-size='20'>gClef</credit-symbol>"
                + "<credit-symbol default-x='900' default-y='1400' halign='center' valign='top' font-size='30'>fClef</credit-symbol></credit>";
        var score = score(credit, false);
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var captions = captions(scene, Credits.Role.TITLE);
        check(captions.size() == 2 && captions.stream().allMatch(c -> c.content().hasCreditMusic()), "explicit symbol anchors split into independent page blocks");
        near(captions.get(0).x(), 30, "first symbol source x");
        near(captions.get(1).x(), 90, "second symbol source x");
        String svg = Svg.render(scene, new byte[0]);
        for (Caption c : captions) check(svg.contains("font:" + c.size() + "px music"), "positioned glyph paints with its actual point size");
        for (int i = 0; i < captions.size(); i++) {
            Caption c = captions.get(i);
            var bounds = TextMetrics.inkBounds(c.content(), c.size());
            near(c.content().inlineAt(0).fontSize(), c.size(), "plain symbol-only credits retain their font size");
            check(!c.content().runs().isEmpty(), "symbol-only glyph retains a physical point-sized run");
            near(c.y() - bounds.rise(), 10 * (i + 1), "symbol-only credit honors explicit top anchor");
            check(c.y() + bounds.drop() < scene.anchors().get(0).top(), "positioned glyph ink clears music");
        }
    }

    private static void pageSymbol() throws Exception {
        String credit = "<credit page='2'><credit-type>header</credit-type><credit-symbol default-x='600' default-y='1570'"
                + " halign='center' valign='top' font-size='12'>accidentalSharp</credit-symbol></credit>";
        var score = score(credit, true);
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 2 && captions(pages.get(0).scene(), Credits.Role.PAGE).isEmpty(), "page-specific symbol only appears on its own page");
        var caption = captions(pages.get(1).scene(), Credits.Role.PAGE).get(0);
        check(caption.content().hasCreditMusic(), "page-specific credit retains canonical symbol representation");
        var bounds = TextMetrics.inkBounds(caption.content(), caption.size());
        near(caption.x(), 60, "page-specific symbol x position");
        near(caption.y() - bounds.rise(), 3, "page-specific symbol optical top position");
        check(caption.y() + bounds.drop() < pages.get(1).scene().anchors().get(0).top(), "page-specific symbol clears music");
    }

    private static List<Caption> captions(Scene scene, Credits.Role role) {
        return scene.ink().stream().filter(ink -> ink instanceof Caption c && c.role() == role).map(Caption.class::cast).toList();
    }
    private static void near(double actual, double expected, String message) { check(Math.abs(actual - expected) < 1e-9, message); }
    public static void main(String[] args) throws Exception { run(); }
}
