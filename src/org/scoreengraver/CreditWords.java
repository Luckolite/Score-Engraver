package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.TextStyle;

/** Consecutive MusicXML credit text runs inherit formatting; explicit page origins start new blocks. */
final class CreditWords {
    record Block(Element anchor, StyledText content, double points) {}

    private CreditWords() {}

    static List<Element> elements(Element credit) {
        return Xml.children(credit, null).stream().filter(item -> item.getTagName().equals("credit-words")
                || item.getTagName().equals("credit-symbol")).collect(JavaCompat.immutableList());
    }

    static List<Block> read(List<Element> words, double fallback) {
        var blocks = new ArrayList<Block>();
        TextStyle inherited = new TextStyle(false, false, fallback);
        StyledText.Builder text = null;
        Element anchor = null;
        double points = fallback;
        boolean music = false;
        for (Element word : words) {
            TextStyle style = inherit(word, inherited);
            if (anchor == null || word.hasAttribute("default-x") || word.hasAttribute("default-y")) {
                if (anchor != null) finish(blocks, anchor, text, points, music);
                anchor = word;
                points = style.size();
                text = new StyledText.Builder();
                music = false;
            }
            if (word.getTagName().equals("credit-symbol")) {
                var glyph = SmuflGlyphs.find(word.getTextContent().trim());
                if (glyph != null) {
                    text.append(new String(Character.toChars(glyph.code())), style);
                    music = true;
                }
            } else text.append(word.getTextContent(), style);
            inherited = style;
        }
        if (anchor != null) finish(blocks, anchor, text, points, music);
        return List.copyOf(blocks);
    }

    private static void finish(List<Block> blocks, Element anchor, StyledText.Builder text, double points, boolean music) {
        var content = music ? text.buildLine().strip().creditMusic() : text.build(new TextStyle(false, false, points));
        if (!content.value().isBlank()) blocks.add(new Block(anchor, content, points));
    }

    private static TextStyle inherit(Element word, TextStyle previous) {
        var parsed = TextDecoration.musicXml(word);
        var decoration = new TextDecoration(word.hasAttribute("underline") ? parsed.underline() : previous.decoration().underline(),
                word.hasAttribute("overline") ? parsed.overline() : previous.decoration().overline(),
                word.hasAttribute("line-through") ? parsed.strike() : previous.decoration().strike());
        return new TextStyle(word.hasAttribute("font-weight") ? "bold".equals(word.getAttribute("font-weight")) : previous.bold(),
                word.hasAttribute("font-style") ? "italic".equals(word.getAttribute("font-style")) : previous.italic(),
                TextMetrics.points(word.getAttribute("font-size"), previous.size()))
                .withFamilies(word.hasAttribute("font-family") ? TextFonts.parse(word.getAttribute("font-family")) : previous.families())
                .withDecoration(decoration)
                .withColor(word.hasAttribute("color") ? NoteColors.color(word, previous.argb()) : previous.argb());
    }
}
