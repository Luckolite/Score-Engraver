package org.scoreengraver;

import java.util.Map;
import java.util.HashMap;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Independent movements start on a new system, with optional numbering and long-name resets. */
public record SectionBreaks(Map<Integer, Start> starts) {
    static final SectionBreaks NONE = new SectionBreaks(Map.of());
    public record Start(boolean resetNumbers, boolean longNames) {}

    public SectionBreaks { starts = Map.copyOf(starts); }

    static SectionBreaks nativeScore(Element score) {
        var starts = new HashMap<Integer, Start>();
        for (Element staff : children(score, "Staff")) {
            int measure = 0;
            for (Element item : children(staff, null)) {
                String tag = item.getTagName();
                if (tag.equals("Measure")) {
                    if (has(item, "multiMeasureRest")) continue;
                    measure++;
                } else if (!tag.equals("VBox") && !tag.equals("TBox") && !tag.equals("HBox")) continue;
                for (Element next : children(item, "LayoutBreak"))
                    if ("section".equals(text(next, "subtype")))
                        starts.putIfAbsent(measure, new Start(number(next, "startWithMeasureOne", 1) != 0,
                                number(next, "startWithLongNames", 1) != 0));
            }
        }
        return starts.isEmpty() ? NONE : new SectionBreaks(starts);
    }

    boolean at(int measure) { return starts.containsKey(measure); }
    boolean resetNumbers(int measure) { var start = starts.get(measure); return start != null && start.resetNumbers(); }
    boolean longNames(int measure) { var start = starts.get(measure); return start != null && start.longNames(); }
}
