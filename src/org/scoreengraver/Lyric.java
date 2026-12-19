package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.scoreengraver.Score.TextStyle;
import org.xml.sax.SAXException;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.Xml.*;

/** Syllable plus optional word boundary or extension. Duration reaches the final sung onset. */
public record Lyric(String verse, boolean above, StyledText content, boolean hyphen, Extension extension, Time span) {
    public Lyric(String verse, boolean above, String text, boolean hyphen, Extension extension, Time span) {
        this(verse, above, new StyledText(text), hyphen, extension, span);
    }

    public String text() { return content.value(); }

    public enum Extension { NONE, START, CONTINUE, STOP, TIMED, SINGLE }
    static final double SIZE = 2;

    private static final TextStyle PLAIN = new TextStyle(false, false, SIZE);

    double halfWidth() { return content.width(SIZE) / 2; }
    double size() { return content.height(SIZE); }

    private static void nativeRuns(Element parent, TextStyle style, StyledText.Builder words) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element child) {
                if (child.getTagName().equals("font")) {
                    style = new TextStyle(style.bold(), style.italic(),
                            TextMetrics.staffSize(child.getAttribute("size"), style.size()));
                }
                nativeRuns(child, new TextStyle(style.bold() || child.getTagName().equals("b"),
                        style.italic() || child.getTagName().equals("i"), style.size()), words);
            } else if (n.getNodeType() == Node.TEXT_NODE || n.getNodeType() == Node.CDATA_SECTION_NODE)
                words.append(n.getNodeValue(), style);
        }
    }

    static List<Lyric> musicXml(Element note) {
        List<Lyric> result = new ArrayList<>();
        for (Element node : children(note, "lyric")) {
            if ("no".equals(node.getAttribute("print-object"))) continue;
            String verse = node.getAttribute("number");
            if (verse.isEmpty()) verse = node.getAttribute("name");
            if (verse.isEmpty()) verse = "1";
            var words = new StyledText.Builder();
            String syllabic = "";
            Extension extension = Extension.NONE;
            for (Element item : children(node, null)) {
                switch (item.getTagName()) {
                    case "text", "elision" -> {
                        String value = item.getTextContent();
                        if (item.getTagName().equals("elision") && value.isBlank()) value = "‿";
                        words.append(value, TextMetrics.musicXmlStyle(item, SIZE));
                    }
                    case "syllabic" -> syllabic = item.getTextContent().strip();
                    case "extend" -> extension = switch (item.getAttribute("type")) {
                        case "start" -> Extension.START;
                        case "continue" -> Extension.CONTINUE;
                        case "stop" -> Extension.STOP;
                        default -> Extension.SINGLE;
                    };
                }
            }
            result.add(new Lyric(verse, "above".equals(node.getAttribute("placement")), words.build(PLAIN),
                    joins(syllabic), extension, Time.ZERO));
        }
        return result;
    }

    static List<Lyric> nativeScore(Element chord) throws SAXException {
        List<Lyric> result = new ArrayList<>();
        for (Element node : children(chord, "Lyrics")) {
            if ("0".equals(Xml.text(node, "visible"))) continue;
            String verse = Integer.toString(number(node, "no", 0) + 1);
            String length = Xml.text(node, "ticks_f");
            Time span = length.isEmpty() ? Time.ZERO : MuseScore.fraction(length);
            var words = new StyledText.Builder();
            for (Element text : children(node, "text")) nativeRuns(text, PLAIN, words);
            result.add(new Lyric(verse, "above".equals(Xml.text(node, "placement")), words.build(PLAIN),
                    joins(Xml.text(node, "syllabic")), span.numerator() > 0 ? Extension.TIMED : Extension.NONE, span));
        }
        return result;
    }

    private static boolean joins(String syllabic) {
        return syllabic.equals("begin") || syllabic.equals("middle");
    }
}
