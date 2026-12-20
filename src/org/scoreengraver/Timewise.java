package org.scoreengraver;

import java.util.HashSet;
import java.util.LinkedHashMap;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.Xml.children;

/** Transpose the parser-owned measure/part tree without copying note subtrees. */
final class Timewise {
    private Timewise() {}

    static Element partwise(Element root) throws SAXException {
        var document = root.getOwnerDocument();
        var score = (Element) document.renameNode(root, null, "score-partwise");
        var parts = new LinkedHashMap<String, Element>();
        for (var list : children(score, "part-list")) {
            for (var entry : children(list, "score-part")) {
                String id = entry.getAttribute("id");
                var part = document.createElement("part");
                if (id.isBlank() || parts.putIfAbsent(id, part) != null)
                    throw new SAXException("Missing or duplicate timewise part ID: " + id);
                part.setAttribute("id", id);
            }
        }
        var measures = children(score, "measure");
        if (parts.isEmpty() || measures.isEmpty()) throw new SAXException("Empty timewise score");
        var seen = new HashSet<String>();
        for (var measure : measures) {
            seen.clear();
            String number = measure.getAttribute("number");
            for (var source : children(measure, "part")) {
                String id = source.getAttribute("id");
                var target = parts.get(id);
                if (target == null || !seen.add(id))
                    throw new SAXException("Unknown or duplicate part " + id + " in measure " + number);
                var bar = measure.cloneNode(false);
                while (source.hasChildNodes()) bar.appendChild(source.getFirstChild());
                target.appendChild(bar);
            }
            // Never shift a later measure backward to fill a missing part.
            if (seen.size() != parts.size()) throw new SAXException("Missing part in measure " + number);
            score.removeChild(measure);
        }
        parts.values().forEach(score::appendChild);
        return score;
    }
}
