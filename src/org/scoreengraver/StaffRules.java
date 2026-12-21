package org.scoreengraver;

import java.util.HashMap;
import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Per-line overrides, numbered from the bottom. Hiding rules preserves the pitch grid. */
public record StaffRules(boolean invisible, Map<Integer, Double> widths, Map<Integer, StrokePattern> patterns) {
    public StaffRules(boolean invisible, Map<Integer, Double> widths) {
        this(invisible, widths, Map.of());
    }

    static final StaffRules DEFAULT = new StaffRules(false, Map.of());
    static final StaffRules NONE = new StaffRules(true, Map.of());

    public StaffRules {
        widths = Map.copyOf(widths);
        patterns = Map.copyOf(patterns);
        widths.forEach((line, width) -> {
            if (line < 1 || width < 0 || !Double.isFinite(width)) throw new IllegalArgumentException("Invalid staff line");
        });
    }

    double width(int line, double fallback) {
        return invisible ? 0 : widths.getOrDefault(line, fallback);
    }

    // Staff distances are measured between visible outer rules. Keep a
    // virtual grid when the entire staff is blank so it can still carry notes.
    double inset(Score.Bar bar, boolean top) {
        if (!widths.isEmpty() && !invisible) {
            for (int i = 0; i < bar.lines(); i++)
                if (width(top ? bar.lines() - i : i + 1, 1) > 0)
                    return bar.ruleInset() + i * bar.ruleSpacing();
        }
        return bar.ruleInset();
    }

    static StaffRules musicXml(Element detail) {
        return musicXml(detail, number(detail, "staff-lines", 5));
    }

    static StaffRules musicXml(Element detail, int count) {
        if (count == 0) return NONE;
        var widths = new HashMap<Integer, Double>();
        var patterns = new HashMap<Integer, StrokePattern>();
        for (Element item : children(detail, "line-detail")) {
            int line = Integer.parseInt(item.getAttribute("line"));
            if (line < 1 || line > count) continue;
            var pattern = StrokePattern.musicXml(item);
            if (!pattern.solid()) patterns.put(line, pattern);
            if ("no".equals(item.getAttribute("print-object"))) widths.put(line, 0.0);
            else if (item.hasAttribute("width")) {
                double width = Double.parseDouble(item.getAttribute("width")) / 10;
                if (width > 0 && Double.isFinite(width)) widths.put(line, width);
            }
        }
        return widths.isEmpty() && patterns.isEmpty() ? DEFAULT : new StaffRules(false, widths, patterns);
    }
}
