package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.Score.Time;
import static org.scoreengraver.Xml.*;

/** Syllable plus optional word boundary or extension. Duration reaches the final sung onset. */
public record Lyric(String verse, boolean above, String text, boolean hyphen, Extension extension, Time span) {
    public enum Extension { NONE, START, CONTINUE, STOP, TIMED, SINGLE }
    static final double SIZE = 2;

    double halfWidth() { return TextMetrics.ems(text) * SIZE / 2; }

    static List<Lyric> musicXml(Element note) {
        List<Lyric> result = new ArrayList<>();
        for (Element node : children(note, "lyric")) {
            if ("no".equals(node.getAttribute("print-object"))) continue;
            String verse = node.getAttribute("number");
            if (verse.isEmpty()) verse = node.getAttribute("name");
            if (verse.isEmpty()) verse = "1";
            var words = new StringBuilder();
            String syllabic = "";
            Extension extension = Extension.NONE;
            for (Element item : children(node, null)) {
                switch (item.getTagName()) {
                    case "text" -> words.append(item.getTextContent());
                    case "elision" -> words.append(item.getTextContent().isBlank() ? "‿" : item.getTextContent());
                    case "syllabic" -> syllabic = item.getTextContent().strip();
                    case "extend" -> extension = switch (item.getAttribute("type")) {
                        case "start" -> Extension.START;
                        case "continue" -> Extension.CONTINUE;
                        case "stop" -> Extension.STOP;
                        default -> Extension.SINGLE;
                    };
                }
            }
            result.add(new Lyric(verse, "above".equals(node.getAttribute("placement")), words.toString().strip(),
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
            result.add(new Lyric(verse, "above".equals(Xml.text(node, "placement")), Xml.text(node, "text"),
                    joins(Xml.text(node, "syllabic")), span.numerator() > 0 ? Extension.TIMED : Extension.NONE, span));
        }
        return result;
    }

    private static boolean joins(String syllabic) {
        return syllabic.equals("begin") || syllabic.equals("middle");
    }
}
