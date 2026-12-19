package org.scoreengraver;

import org.scoreengraver.Score.TextStyle;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import static org.scoreengraver.Xml.children;

/** Read MuseScore inline markup once for lyrics, directions and page credits. */
final class NativeText {
    private NativeText() {}

    static StyledText read(Element item, TextStyle base) {
        return read(item, "text", base);
    }

    static StyledText read(Element item, String field, TextStyle base) {
        var words = new StyledText.Builder();
        for (Element text : children(item, field)) append(text, base, words, false);
        return words.build(base);
    }

    static StyledText credit(Element text, TextStyle base) {
        var words = new StyledText.Builder();
        append(text, base, words, true);
        return words.build(new TextStyle(false, false, base.size()));
    }

    private static void append(Element parent, TextStyle style, StyledText.Builder words, boolean points) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeName().equals("sym")) {
                words.append(switch (n.getTextContent()) {
                    case "metNoteHalfUp" -> beat("half");
                    case "unicodeNoteQuarterUp", "metNoteQuarterUp" -> beat("quarter");
                    case "metNote8thUp" -> beat("eighth");
                    case "metAugmentationDot" -> ".";
                    default -> Navigation.symbol(n.getTextContent());
                }, style);
            } else if (n.getNodeName().equals("br")) words.append("\n", style);
            else if (n instanceof Element child) {
                if (child.getTagName().equals("font")) {
                    style = new TextStyle(style.bold(), style.italic(),
                            points ? TextMetrics.points(child.getAttribute("size"), style.size())
                                    : TextMetrics.staffSize(child.getAttribute("size"), style.size()));
                }
                append(child, new TextStyle(style.bold() || child.getTagName().equals("b"),
                        style.italic() || child.getTagName().equals("i"), style.size()), words, points);
            } else if (n.getNodeType() == Node.TEXT_NODE || n.getNodeType() == Node.CDATA_SECTION_NODE)
                words.append(n.getNodeValue(), style);
        }
    }

    static String beat(String unit) {
        return switch (unit) {
            case "half" -> "\ueca3";
            case "quarter" -> "\ueca5";
            case "eighth" -> "\ueca7";
            case "16th" -> "\ueca9";
            default -> unit;
        };
    }
}
