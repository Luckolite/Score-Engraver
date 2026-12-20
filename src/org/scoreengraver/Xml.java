package org.scoreengraver;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

final class Xml {
    private Xml() {}

    static Element parse(InputStream input) throws IOException, SAXException, ParserConfigurationException {
        var factory = DocumentBuilderFactory.newInstance();
        // Android's built-in DOM parser uses a non-expanding XML pull parser
        // and does not expose the desktop JAXP feature switches.
        if (!factory.getClass().getName().equals("org.apache.harmony.xml.parsers.DocumentBuilderFactoryImpl")) {
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        }
        factory.setExpandEntityReferences(false);
        var builder = factory.newDocumentBuilder();
        builder.setEntityResolver((id, system) -> { throw new SAXException("External XML disabled"); });
        return builder.parse(input).getDocumentElement();
    }

    static List<Element> children(Element e, String tag) {
        List<Element> found = new ArrayList<>();
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element child && (tag == null || child.getTagName().equals(tag))) found.add(child);
        return found;
    }

    static List<Element> printedNotations(Element note) {
        var groups = children(note, "notations");
        groups.removeIf(group -> "no".equals(group.getAttribute("print-object")));
        return groups;
    }

    // Most values occur once. Avoid building a list or scanning siblings after the first match.
    private static Element first(Element parent, String tag) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling())
            if (node instanceof Element child && (tag == null || tag.equals(child.getTagName()))) return child;
        return null;
    }

    static boolean has(Element e, String tag) { return first(e, tag) != null; }

    static String text(Element e, String tag) { return text(e, tag, ""); }

    static String text(Element e, String tag, String absent) {
        Element child = first(e, tag);
        if (child == null) return absent;
        String value = child.getTextContent();
        return value == null ? "" : value.trim();
    }

    static int number(Element e, String tag, int fallback) {
        String value = text(e, tag);
        return value.isEmpty() ? fallback : Integer.parseInt(value);
    }

    static Double tenths(Element mark, String name) {
        String raw = mark.getAttribute(name);
        if (raw.isBlank()) return null;
        double value = Double.parseDouble(raw) / 10;
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Invalid MusicXML coordinate");
        return value;
    }

    static double appearanceWidth(Element root, String type, double fallback) {
        for (Element defaults : children(root, "defaults"))
            for (Element appearance : children(defaults, "appearance"))
                for (Element item : children(appearance, "line-width")) {
                    if (!type.equals(item.getAttribute("type"))) continue;
                    try {
                        double width = Double.parseDouble(item.getTextContent().strip()) / 10;
                        if (width > 0 && Double.isFinite(width)) return width;
                    } catch (NumberFormatException ignored) { }
                }
        return fallback;
    }

    static double decimal(Element element, String name, double fallback) {
        String value = text(element, name);
        return value.isBlank() ? fallback : Double.parseDouble(value);
    }
}
