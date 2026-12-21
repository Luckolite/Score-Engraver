package org.scoreengraver;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Logical native system objects. Additional printed instances are saved as linked source elements. */
final class NativeSystemObjects {
    static final NativeSystemObjects NONE = new NativeSystemObjects(Map.of());
    private final Map<Element, Integer> groups;

    private NativeSystemObjects(Map<Element, Integer> groups) { this.groups = groups; }

    static NativeSystemObjects read(Element document) {
        String version = document.getAttribute("version");
        if (!version.startsWith("3.") && !version.startsWith("4.")) return NONE;
        var score = children(document, "Score").stream().findFirst().orElse(null);
        if (score == null) return NONE;
        var items = new java.util.ArrayList<Element>();
        var links = new HashMap<String, String>();
        for (Element staff : children(score, "Staff")) {
            var nodes = staff.getElementsByTagName("*");
            for (int i = 0; i < nodes.getLength(); i++) {
                if (!(nodes.item(i) instanceof Element item) || !systemMark(item.getTagName())) continue;
                items.add(item);
                String eid = text(item, "eid"), linked = text(item, "linkedTo");
                if (!eid.isBlank() && !linked.isBlank()) links.put(eid, linked);
            }
        }
        var keys = new HashMap<String, Integer>();
        var groups = new IdentityHashMap<Element, Integer>();
        int next = 0;
        for (Element item : items) {
            String eid = text(item, "eid"), linked = text(item, "linkedTo");
            String key = root(linked.isBlank() ? eid : linked, links);
            if (key.isBlank()) groups.put(item, next++);
            else {
                Integer group = keys.get(key);
                if (group == null) { group = next++; keys.put(key, group); }
                groups.put(item, group);
            }
        }
        return new NativeSystemObjects(groups);
    }

    private static boolean systemMark(String name) {
        return switch (name) {
            case "Tempo", "SystemText", "RehearsalMark", "Marker", "Jump" -> true;
            default -> false;
        };
    }

    private static String root(String key, Map<String, String> links) {
        if (!links.containsKey(key)) return key;
        var seen = new HashSet<String>();
        while (links.containsKey(key) && seen.add(key)) key = links.get(key);
        return key;
    }

    void attach(Element item, List<Direction> directions, int first) {
        Integer group = groups.get(item);
        if (group == null) return;
        for (int i = first; i < directions.size(); i++) {
            var direction = directions.get(i);
            // Native system objects are point marks, so their source token identifies a linked group.
            directions.set(i, direction.withSystemRelation(SystemRelation.NATIVE_SYSTEM_OBJECT).systemCopy(group));
        }
    }
}
