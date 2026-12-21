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

    /** Score styles may store native inline markup as escaped XML text. */
    static StyledText styleField(Element style, String field, TextStyle base) {
        return styleField(style, field, base, base);
    }

    static StyledText styleField(Element style, String field, TextStyle base, TextStyle inherited) {
        var value = text(style, field);
        if (!value.contains("<") || !children(style, field).stream().allMatch(item -> children(item, null).isEmpty()))
            return read(style, field, base, inherited);
        try {
            String xml = "<label><text>" + value + "</text></label>";
            var bytes = new java.io.ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return read(Xml.parse(bytes), "text", base, inherited);
        } catch (java.io.IOException | org.xml.sax.SAXException | javax.xml.parsers.ParserConfigurationException ignored) {
            return read(style, field, base, inherited);
        }
    }

    static StyledText credit(Element text, TextStyle base) {
        var words = new StyledText.Builder();
        append(text, base, words, true, false);
        return words.build(new TextStyle(false, false, base.size()));
    }

    private static void append(Element parent, TextStyle style, StyledText.Builder words, boolean points, boolean literalMusic) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeName().equals("sym")) {
                String name = n.getTextContent();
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
                append(child, style.withFlags(style.bold() || child.getTagName().equals("b"),
                        style.italic() || child.getTagName().equals("i"))
                        .withDecoration(style.decoration().withTag(child.getTagName())), words, points, literalMusic);
            } else if (n.getNodeType() == Node.TEXT_NODE || n.getNodeType() == Node.CDATA_SECTION_NODE)
                words.append(n.getNodeValue(), style);
        }
    }
}
