package org.scoreengraver;

import org.scoreengraver.Score.TextStyle;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import static org.scoreengraver.Xml.*;

/** Read MuseScore inline markup once for lyrics, directions and page credits. */
final class NativeText {
    private NativeText() {}

    /** Page text uses points. Staff text uses the score's staff-space scale. */
    static TextStyle font(Element node, String prefix, TextStyle base, boolean points) {
        boolean local = prefix.isEmpty();
        String color = local ? "color" : prefix.endsWith("Font")
                ? prefix.substring(0, prefix.length() - 4) + "Color" : prefix + "Color";
        base = base.withColor(NoteColors.nativeColor(node, color, base.argb()));
        int flags = number(node, local ? "fontStyle" : prefix + "Style", -1);
        if (flags >= 0) base = base.withFlags((flags & 1) != 0, (flags & 2) != 0)
                .withDecoration(TextDecoration.nativeFlags(flags));
        String face = text(node, local ? "family" : prefix + "Face");
        if (!face.isBlank()) base = base.withFamilies(TextFonts.parse(face));
        String size = text(node, local ? "size" : prefix + "Size");
        if (size.isBlank()) return base;
        return base.withSize(points ? TextMetrics.points(size, base.size()) : TextMetrics.staffSize(size, base.size()));
    }

    static StyledText musicSize(StyledText text, Element defaults, String prefix, int defaultPoints, int nominalPoints) {
        if (!text.hasNativeMusic()) return text;
        double points = defaults == null ? defaultPoints : decimal(defaults, prefix + "MusicalSymbolSize", defaultPoints);
        if (!(points > 0 && Double.isFinite(points))) points = defaultPoints;
        double factor = points / nominalPoints;
        if (factor == 1) return text;
        return new StyledText(text.value(), text.runs(), text.musicContext(),
                new StyledText.NativeScale(text.nativeScale().scope(), text.musicScale() * factor));
    }

    static double musicPoints(Element style, String field, double fallback) {
        double points = decimal(style, field, fallback);
        return points > 0 && Double.isFinite(points) ? points : fallback;
    }

    static StyledText read(Element item, TextStyle base) {
        return read(item, "text", base);
    }

    static StyledText read(Element item, String field, TextStyle base) {
        return read(item, field, base, base);
    }

    static StyledText read(Element item, String field, TextStyle base, TextStyle inherited) {
        return read(item, field, base, inherited, false);
    }

    static StyledText readAnnotation(Element item, TextStyle base, boolean modern) {
        return read(item, "text", base, base, modern);
    }

    private static StyledText read(Element item, String field, TextStyle base, TextStyle inherited, boolean literalMusic) {
        base = base.withColor(NoteColors.nativeColor(item, base.argb()));
        var words = new StyledText.Builder();
        for (Element text : children(item, field)) append(text, base, words, false, literalMusic);
        return words.build(inherited);
    }

    /** Native lyrics have an independent inline music-symbol size in staff spaces. */
    static StyledText readLyric(Element item, TextStyle base, TextStyle inherited, double musicSize) {
        base = base.withColor(NoteColors.nativeColor(item, base.argb()));
        var words = new StyledText.Builder();
        for (Element text : children(item, "text")) append(text, base, words, false, true, musicSize);
        var content = words.build(inherited);
        return content.value().chars().anyMatch(code -> code >= 0xe000 && code <= 0xf8ff && SmuflGlyphs.find(code) != null)
                ? words.buildLine().strip().nativeLyricMusic() : content;
    }

    /** Score styles may store native inline markup as escaped XML text. */
    static StyledText styleField(Element style, String field, TextStyle base) {
        return styleField(style, field, base, base);
    }

    static StyledText styleField(Element style, String field, TextStyle base, TextStyle inherited) {
        var value = text(style, field);
        if (!value.contains("<") || !children(style, field).stream().allMatch(item -> children(item, null).isEmpty()))
            return read(style, field, base, inherited);
        var decoded = decodedMarkup("<label><text>" + value + "</text></label>");
        return decoded == null ? read(style, field, base, inherited) : read(decoded, "text", base, inherited);
    }

    /** Native running fields store their inline formatting as escaped XML. */
    static StyledText creditField(Element field, TextStyle base, double musicPoints) {
        String value = field.getTextContent();
        if (!children(field, null).isEmpty() || !MARKUP.matcher(value).find()) return credit(field, base, musicPoints);
        var decoded = decodedMarkup("<text>" + value + "</text>");
        return credit(decoded == null ? field : decoded, base, musicPoints);
    }

    private static final java.util.regex.Pattern MARKUP = java.util.regex.Pattern.compile("<[a-zA-Z][a-zA-Z0-9]*(?:\\s|/|>)");

    private static Element decodedMarkup(String xml) {
        try {
            var bytes = new java.io.ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Xml.parse(bytes);
        } catch (java.io.IOException | org.xml.sax.SAXException | javax.xml.parsers.ParserConfigurationException ignored) {
            return null;
        }
    }

    static StyledText credit(Element text, TextStyle base) {
        return credit(text, base, 0);
    }

    static StyledText credit(Element text, TextStyle base, double musicPoints) {
        var words = new StyledText.Builder();
        append(text, base, words, true, false, musicPoints);
        var result = words.build(new TextStyle(false, false, base.size()));
        return musicPoints > 0 && result.value().chars().anyMatch(code -> code >= 0xe000 && code <= 0xf8ff && SmuflGlyphs.find(code) != null)
                ? words.buildLine().nativePageMusic() : result;
    }

    private static void append(Element parent, TextStyle style, StyledText.Builder words, boolean points, boolean literalMusic) {
        append(parent, style, words, points, literalMusic, 0);
    }

    private static void append(Element parent, TextStyle style, StyledText.Builder words, boolean points, boolean literalMusic, double musicPoints) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeName().equals("sym")) {
                String name = n.getTextContent();
                if (musicPoints > 0) {
                    var literal = SmuflGlyphs.find(name);
                    if (literal != null) {
                        words.append(Character.toString(literal.code()), style.withSize(musicPoints));
                        continue;
                    }
                }
                String sign = switch (name) {
                    case "csymAccidentalFlat", "accidentalFlat" -> literalMusic ? "" : "\u266d";
                    case "csymAccidentalNatural", "accidentalNatural" -> literalMusic ? "" : "\u266e";
                    case "csymAccidentalSharp", "accidentalSharp" -> literalMusic ? "" : "\u266f";
                    default -> Metronome.symbol(name);
                };
                if (sign.isEmpty()) sign = InstrumentDirection.inline(name);
                if (sign.isEmpty()) sign = Navigation.symbol(name);
                // The explicit legacy spacer in dotted metronome text is already supplied by Metronome.
                if (sign.isEmpty() && !name.equals("space")) {
                    var literal = SmuflGlyphs.find(name);
                    if (literal != null) sign = Character.toString(literal.code());
                }
                words.append(sign, style);
            } else if (n.getNodeName().equals("br")) words.append("\n", style);
            else if (n instanceof Element child) {
                if (child.getTagName().equals("font")) {
                    style = style.withSize(
                            points ? TextMetrics.points(child.getAttribute("size"), style.size())
                                    : TextMetrics.staffSize(child.getAttribute("size"), style.size()));
                    if (child.hasAttribute("face")) style = style.withFamilies(TextFonts.parse(child.getAttribute("face")));
                    style = style.withColor(NoteColors.color(child, style.argb()));
                }
                var childStyle = style.withFlags(style.bold() || child.getTagName().equals("b"),
                        style.italic() || child.getTagName().equals("i"))
                        .withDecoration(style.decoration().withTag(child.getTagName()));
                childStyle = switch (child.getTagName()) {
                    case "sup" -> childStyle.withScript(TextStyle.Script.SUPERSCRIPT);
                    case "sub" -> childStyle.withScript(TextStyle.Script.SUBSCRIPT);
                    default -> childStyle;
                };
                append(child, childStyle, words, points, literalMusic, musicPoints);
            } else if (n.getNodeType() == Node.TEXT_NODE || n.getNodeType() == Node.CDATA_SECTION_NODE)
                words.append(n.getNodeValue(), style);
        }
    }
}
