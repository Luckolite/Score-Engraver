package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.LyricFonts.PLAIN;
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

    double halfWidth() { return halfWidth(content); }
    static double halfWidth(StyledText text) { return text.width(SIZE, TextMetrics::lyricEms) / 2; }
    double size() { return content.height(SIZE); }

    static List<Lyric> musicXml(Element note, LyricFonts.MusicXml fonts) {
        List<Lyric> result = new ArrayList<>();
        // Verse visibility overrides the note's lyric setting, which in turn
        // inherits the note's own visibility when print-lyric is absent.
        boolean show = note.hasAttribute("print-lyric") ? "yes".equals(note.getAttribute("print-lyric"))
                : !"no".equals(note.getAttribute("print-object"));
        for (Element node : children(note, "lyric")) {
            if (node.hasAttribute("print-object") ? "no".equals(node.getAttribute("print-object")) : !show) continue;
            String verse = node.getAttribute("number");
            if (verse.isEmpty()) verse = node.getAttribute("name");
            if (verse.isEmpty()) verse = "1";
            var base = fonts.base(node);
            base = base.withColor(NoteColors.color(node, base.argb()));
            var words = new StyledText.Builder();
            String syllabic = "";
            Extension extension = Extension.NONE;
            for (Element item : children(node, null)) {
                switch (item.getTagName()) {
                    case "text", "elision" -> {
                        String value = item.getTextContent();
                        if (item.getTagName().equals("elision") && value.isBlank()) value = "‿";
                        words.append(value, LyricFonts.MusicXml.run(item, base));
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

    static List<Lyric> nativeScore(Element chord, LyricFonts.Native fonts) throws SAXException {
        List<Lyric> result = new ArrayList<>();
        for (Element node : children(chord, "Lyrics")) {
            if ("0".equals(Xml.text(node, "visible"))) continue;
            int verse = number(node, "no", 0) + 1;
            String length = Xml.text(node, "ticks_f");
            Time span = length.isEmpty() ? Time.ZERO : MuseScore.fraction(length);
            result.add(new Lyric(Integer.toString(verse), "above".equals(Xml.text(node, "placement")),
                    NativeText.read(node, "text", fonts.base(node, verse), PLAIN),
                    joins(Xml.text(node, "syllabic")), span.numerator() > 0 ? Extension.TIMED : Extension.NONE, span));
        }
        return result;
    }

    private static boolean joins(String syllabic) {
        return syllabic.equals("begin") || syllabic.equals("middle");
    }
}
