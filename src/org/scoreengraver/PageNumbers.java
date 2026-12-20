package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Printed page names and authored empty pages are independent of physical page indices. */
public record PageNumbers(int offset, Map<Integer, Directive> directives) {
    static final PageNumbers NONE = new PageNumbers(0, Map.of());

    public record Directive(int blanks, String label) {
        public Directive {
            if (blanks < 0) throw new IllegalArgumentException("Invalid blank page count");
            if (label == null) label = "";
        }
    }

    public PageNumbers { directives = Map.copyOf(directives); }

    static PageNumbers nativeScore(Element score) {
        int offset = number(score, "page-offset", 0);
        return offset == 0 ? NONE : new PageNumbers(offset, Map.of());
    }

    static PageNumbers musicXml(Element root) {
        var directives = new HashMap<Integer, Directive>();
        for (Element part : children(root, "part")) {
            int index = 0;
            for (Element measure : children(part, "measure")) {
                for (Element print : children(measure, "print")) {
                    if (!"yes".equals(print.getAttribute("new-page"))) continue;
                    String raw = print.getAttribute("blank-page");
                    int blanks = raw.isEmpty() ? 0 : Integer.parseInt(raw);
                    String label = print.getAttribute("page-number");
                    if (blanks > 0 || !label.isEmpty())
                        directives.merge(index, new Directive(Math.max(0, blanks), label), (a, b) ->
                                new Directive(Math.max(a.blanks, b.blanks), a.label.isEmpty() ? b.label : a.label));
                }
                index++;
            }
        }
        return directives.isEmpty() ? NONE : new PageNumbers(0, directives);
    }

    int blankBefore(int measure) {
        var directive = directives.get(measure);
        return directive == null ? 0 : directive.blanks;
    }

    String labelAt(int measure) {
        var directive = directives.get(measure);
        return directive == null ? "" : directive.label;
    }

    int side(int physicalIndex) { return Math.floorMod(offset + (long) physicalIndex, 2); }
}
