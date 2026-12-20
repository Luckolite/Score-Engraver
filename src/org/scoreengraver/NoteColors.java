package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;

/** Straight ARGB. Stems inherit a MusicXML note color, not its notehead override. */
public record NoteColors(int head, int stem, int flag, int accidental, List<Integer> dots, int slash) {
    static final int BLACK = 0xff000000;
    static final NoteColors DEFAULT = new NoteColors(BLACK, BLACK, BLACK, BLACK, List.of());

    public NoteColors(int head, int stem, int flag, int accidental, List<Integer> dots) {
        this(head, stem, flag, accidental, dots, BLACK);
    }

    public NoteColors { dots = List.copyOf(dots); }
    int dot(int index) { return index < dots.size() ? dots.get(index) : BLACK; }

    private static NoteColors of(int head, int stem, int flag, int accidental, List<Integer> dots, int slash) {
        return head == BLACK && stem == BLACK && flag == BLACK && accidental == BLACK && dots == null && slash == BLACK
                ? DEFAULT : new NoteColors(head, stem, flag, accidental, dots == null ? List.of() : dots, slash);
    }

    private static List<Integer> add(List<Integer> dots, int index, int value) {
        if (value == BLACK) return dots;
        if (dots == null) dots = new ArrayList<>();
        while (dots.size() < index) dots.add(BLACK);
        dots.add(value);
        return dots;
    }

    static int color(Element element, int fallback) {
        String value = element.getAttribute("color");
        if ((value.length() != 7 && value.length() != 9) || value.charAt(0) != '#') return fallback;
        int result = value.length() == 7 ? 255 : 0;
        for (int i = 1; i < value.length(); i++) {
            int digit = Character.digit(value.charAt(i), 16);
            if (digit < 0) return fallback;
            result = result << 4 | digit;
        }
        return result;
    }

    static NoteColors musicXml(Element note) {
        int base = color(note, BLACK), head = base, stem = base, accidental = BLACK, index = 0;
        List<Integer> dots = null;
        for (var node = note.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element child)) continue;
            switch (child.getTagName()) {
                case "notehead" -> head = color(child, base);
                case "stem" -> stem = color(child, base);
                case "accidental" -> accidental = color(child, BLACK);
                case "dot" -> dots = add(dots, index++, color(child, BLACK));
            }
        }
        return of(head, stem, BLACK, accidental, dots, base);
    }

    private static int channel(Element color, String name, int fallback) {
        if (!color.hasAttribute(name)) return fallback;
        int value = Integer.parseInt(color.getAttribute(name));
        if (value < 0 || value > 255) throw new NumberFormatException();
        return value;
    }

    private static int nativeColor(Element item) { return nativeColor(item, BLACK); }

    static int nativeColor(Element item, int fallback) { return nativeColor(item, "color", fallback); }

    static int nativeColor(Element item, String property, int fallback) {
        for (var node = item.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element color) || !color.getTagName().equals(property)) continue;
            try {
                return channel(color, "a", 255) << 24 | channel(color, "r", 0) << 16
                        | channel(color, "g", 0) << 8 | channel(color, "b", 0);
            } catch (NumberFormatException malformed) {
                return fallback;
            }
        }
        return fallback;
    }

    static NoteColors nativeScore(Element chord, Element note) {
        int stem = BLACK, flag = BLACK, accidental = BLACK, slash = BLACK, index = 0;
        List<Integer> dots = null;
        for (var node = chord.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element child)) continue;
            switch (child.getTagName()) {
                case "Stem" -> stem = nativeColor(child);
                case "Hook" -> flag = nativeColor(child);
                case "StemSlash" -> slash = nativeColor(child);
            }
        }
        for (var node = note.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element child)) continue;
            switch (child.getTagName()) {
                case "Accidental" -> accidental = nativeColor(child);
                case "NoteDot" -> dots = add(dots, index++, nativeColor(child));
            }
        }
        return of(nativeColor(note), stem, flag, accidental, dots, slash);
    }
}
