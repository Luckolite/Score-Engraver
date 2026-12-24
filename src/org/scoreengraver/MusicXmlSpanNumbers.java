package org.scoreengraver;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.w3c.dom.Element;

/** Preserve document-order pairs before laying out endpoints in musical time. */
final class MusicXmlSpanNumbers {
    private MusicXmlSpanNumbers() {}

    static String number(Element mark, Map<Element, String> identities) {
        return identities.getOrDefault(mark, number(mark));
    }

    private static String number(Element mark) {
        String value = mark.getAttribute("number").strip();
        if (value.isEmpty()) return "1";
        try { return Integer.toString(Integer.parseInt(value)); }
        catch (NumberFormatException invalid) { return value; }
    }

    static Map<Element, String> disambiguate(Element part, String tag, Set<String> startTypes) {
        var groups = new LinkedHashMap<String, List<Element>>();
        var marks = part.getElementsByTagName(tag);
        for (int i = 0; i < marks.getLength(); i++) {
            Element mark = (Element) marks.item(i);
            groups.computeIfAbsent(number(mark), key -> new ArrayList<>()).add(mark);
        }
        var reserved = new HashSet<>(groups.keySet());
        var identities = new IdentityHashMap<Element, String>();
        int next = 1;
        for (var group : groups.values()) {
            var spans = pairs(group, startTypes);
            // Retain the first written number. Assign later pairs independent
            // identities without colliding with any other written number.
            for (int i = 1; i < spans.size(); i++) {
                while (reserved.contains(Integer.toString(next))) next++;
                String identity = Integer.toString(next++);
                reserved.add(identity);
                for (Element mark : spans.get(i)) identities.put(mark, identity);
            }
        }
        return identities;
    }

    private static List<List<Element>> pairs(List<Element> marks, Set<String> starts) {
        var spans = new ArrayList<List<Element>>();
        List<Element> pending = new ArrayList<>();
        boolean opening = false;
        for (Element mark : marks) {
            String type = mark.getAttribute("type");
            boolean start = starts.contains(type);
            if (type.equals("continue")) {
                if (pending.isEmpty()) return List.of();
                pending.add(mark);
            } else if (start || type.equals("stop")) {
                if (pending.isEmpty()) {
                    opening = start;
                    pending.add(mark);
                } else {
                    // A stop can precede its start in the document across
                    // voice blocks. Repeated starts or stops are ambiguous;
                    // leave those numbers to the existing voice-aware resolver.
                    if (opening == start) return List.of();
                    pending.add(mark);
                    spans.add(pending);
                    pending = new ArrayList<>();
                }
            } else return List.of();
        }
        return pending.isEmpty() ? spans : List.of();
    }
}
