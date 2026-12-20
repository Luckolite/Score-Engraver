package org.scoreengraver;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Native files serialize after-grace chords before their owner, in reverse written order. */
final class GraceOrder {
    private GraceOrder() {}

    record NativeVoice(List<Element> items, Map<Element, Integer> originalIndices) {
        int index(Element item, int fallback) { return originalIndices.getOrDefault(item, fallback); }
    }

    enum Kind { REGULAR, BEFORE, AFTER }

    static Kind nativeKind(Element chord) {
        for (var node = chord.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element item)) continue;
            String name = item.getTagName();
            if (name.startsWith("grace")) return name.endsWith("after") ? Kind.AFTER : Kind.BEFORE;
            if (name.equals("acciaccatura") || name.equals("appoggiatura")) return Kind.BEFORE;
        }
        return Kind.REGULAR;
    }

    static boolean musicXmlAfter(Element note) {
        for (var node = note.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element grace) || !grace.getTagName().equals("grace")) continue;
            return grace.hasAttribute("steal-time-previous") && !grace.hasAttribute("steal-time-following");
        }
        return false;
    }

    static NativeVoice nativeVoice(Element layer) {
        List<Element> source = children(layer, null);
        if (source.stream().noneMatch(item -> item.getTagName().equals("Chord") && nativeKind(item) == Kind.AFTER))
            return new NativeVoice(source, Map.of());
        List<Element> ordered = new ArrayList<>();
        List<List<Element>> after = new ArrayList<>();
        Map<Element, Integer> indices = new IdentityHashMap<>();
        int ordinal = 0;
        for (int i = 0; i < source.size(); i++) {
            Element item = source.get(i);
            Element beam = null;
            if (item.getTagName().equals("Beam") && i + 1 < source.size()
                    && source.get(i + 1).getTagName().equals("Chord") && nativeKind(source.get(i + 1)) == Kind.AFTER) {
                beam = item;
                item = source.get(++i);
            }
            Kind kind = nativeKind(item);
            if (item.getTagName().equals("Chord") && kind != Kind.REGULAR) {
                indices.put(item, ++ordinal);
                if (kind == Kind.AFTER) {
                    after.add(beam == null ? List.of(item) : List.of(beam, item));
                    continue;
                }
            }
            ordered.add(item);
            if (!item.getTagName().equals("Chord") && !item.getTagName().equals("Rest") || kind != Kind.REGULAR) continue;
            for (int j = after.size() - 1; j >= 0; j--) ordered.addAll(after.get(j));
            after.clear();
            ordinal = 0;
        }
        // Preserve malformed orphan grace chords rather than dropping their notation.
        for (var packet : after) ordered.addAll(packet);
        return new NativeVoice(ordered, indices);
    }
}
