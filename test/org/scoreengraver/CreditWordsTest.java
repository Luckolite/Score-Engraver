package org.scoreengraver;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TestScores.*;

final class CreditWordsTest {
    private static final String DEFAULTS = "<defaults><scaling><millimeters>7</millimeters><tenths>40</tenths></scaling>"
            + "<page-layout><page-height>1600</page-height><page-width>1200</page-width><page-margins type='both'>"
            + "<left-margin>80</left-margin><right-margin>80</right-margin><top-margin>80</top-margin><bottom-margin>80</bottom-margin>"
            + "</page-margins></page-layout></defaults>";
    private static final String NOTE = "<note><pitch><step>C</step><octave>5</octave></pitch><duration>4</duration><type>whole</type></note>";

    private static Score parseScore(String xml) throws Exception {
        return MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    static void run() throws Exception {
        inheritedFormatting();
        titlePositions();
        runningPositions();
    }

    public static void main(String[] args) throws Exception { run(); }

    private static void inheritedFormatting() throws Exception {
        String xml = "<credit><credit-words font-size='24' font-weight='bold' font-style='italic' font-family='serif'"
                + " color='#123456' underline='1' overline='2'>First</credit-words><credit-words> continuation</credit-words>"
                + "<credit-words font-size='12' font-weight='normal' underline='0'> reset</credit-words>"
                + "<credit-words color='#000000'> black</credit-words></credit>";
        var root = Xml.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var blocks = CreditWords.read(Xml.children(root, "credit-words"), 24);
        check(blocks.size() == 1 && blocks.get(0).content().value().equals("First continuation reset black"),
                "unpositioned fragments remain one sequential credit");
        var runs = blocks.get(0).content().runs();
        check(runs.size() == 3, "omitted formatting inherits rather than splitting identical runs");
        var first = runs.get(0).style();
        check(first.bold() && first.italic() && first.size() == 24 && first.families().equals(List.of("serif"))
                && first.argb() == 0xff123456 && first.decoration().underline() == 1 && first.decoration().overline() == 2,
                "credit text inherits explicit weight, family, size, color and decorations");
        var reset = runs.get(1).style();
        check(!reset.bold() && reset.italic() && reset.size() == 12 && reset.decoration().underline() == 0
                && reset.decoration().overline() == 2 && reset.argb() == first.argb(), "explicit resets preserve other inherited formatting");
        check(runs.get(2).style().argb() == NoteColors.BLACK && runs.get(2).style().size() == 12,
                "later credit color change preserves inherited point size");
    }

    private static void titlePositions() throws Exception {
        String credit = "<credit><credit-type>title</credit-type><credit-words default-x='400' default-y='1480'"
                + " font-size='24' font-weight='bold' halign='center' valign='top'>First</credit-words>"
                + "<credit-words> continuation</credit-words><credit-words default-x='800' default-y='1380'"
                + " halign='center' valign='top'>Second</credit-words><credit-words> tail</credit-words></credit>";
        var score = parseScore("<score-partwise>" + DEFAULTS + credit + "<part><measure>" + NOTE + "</measure></part></score-partwise>");
        var entries = score.credits();
        check(entries.size() == 2 && entries.get(0).position().x() == 40 && entries.get(1).position().x() == 80,
                "explicit second page origin creates a separately anchored credit fragment");
        check(entries.get(0).text().equals("First continuation") && entries.get(1).text().equals("Second tail")
                && entries.stream().allMatch(entry -> entry.content().runs().get(0).style().bold()),
                "text remains sequential within each block and inherited weight crosses explicit origins");
        var scene = Layout.pages(score, score.paper()).get(0).scene();
        var captions = scene.ink().stream().filter(Caption.class::isInstance).map(Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.TITLE).toList();
        check(captions.size() == 2 && captions.get(0).x() == 40 && captions.get(1).x() == 80,
                "both independent credit blocks appear at their authored x anchors");
    }

    private static void runningPositions() throws Exception {
        String credit = "<credit page='2'><credit-type>header</credit-type><credit-words default-x='250' default-y='1540'"
                + " halign='center' valign='top' font-size='10' font-weight='bold'>Left</credit-words>"
                + "<credit-words default-x='850' default-y='1540' halign='center' valign='top'>Right</credit-words></credit>";
        var score = parseScore("<score-partwise>" + DEFAULTS + credit + "<part><measure>" + NOTE
                + "</measure><measure><print new-page='yes'/>" + NOTE + "</measure></part></score-partwise>");
        var pages = Layout.pages(score, score.paper());
        check(pages.size() == 2, "page-specific running credit source retains its authored page turn");
        var captions = pages.get(1).scene().ink().stream().filter(Caption.class::isInstance).map(Caption.class::cast)
                .filter(c -> c.role() == Credits.Role.PAGE && List.of("Left", "Right").contains(c.text())).toList();
        check(captions.size() == 2 && captions.get(0).x() == 25 && captions.get(1).x() == 85
                && captions.stream().allMatch(c -> c.content().runs().get(0).style().bold()),
                "page-specific separately anchored words inherit formatting across credit blocks");
    }
}
