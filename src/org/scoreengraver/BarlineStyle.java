package org.scoreengraver;

import java.util.Map;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Barline stroke widths and clear distances in staff spaces. */
public record BarlineStyle(double light, double heavy, double paired, double pairGap, double endGap, double dotGap,
                           boolean repeatTips, Map<Repeat, Wing> wings) {
    public record Repeat(int boundary, boolean forward) {}
    public enum Wing { NONE, STRAIGHT, CURVED, DOUBLE_STRAIGHT, DOUBLE_CURVED }

    public BarlineStyle(double light, double heavy, double paired, double pairGap, double endGap, double dotGap,
                        boolean repeatTips) {
        this(light, heavy, paired, pairGap, endGap, dotGap, repeatTips, Map.of());
    }

    public BarlineStyle(double light, double heavy, double paired, double pairGap, double endGap, double dotGap) {
        this(light, heavy, paired, pairGap, endGap, dotGap, false);
    }

    static final BarlineStyle DEFAULT = new BarlineStyle(.18, .55, .18, .37, .37, .37);
    static final BarlineStyle LEGACY = new BarlineStyle(.16, .50, .16, .37, .37, .37);

    public BarlineStyle {
        wings = Map.copyOf(wings);
        if (!(light > 0 && heavy > 0 && paired > 0 && pairGap >= 0 && endGap >= 0 && dotGap >= 0)
                || !Double.isFinite(light + heavy + paired + pairGap + endGap + dotGap))
            throw new IllegalArgumentException("Invalid barline style");
    }

    static BarlineStyle nativeScore(Element styles, boolean legacy) {
        var s = legacy ? LEGACY : DEFAULT;
        for (Element style : children(styles, "Style"))
            s = new BarlineStyle(decimal(style, "barWidth", s.light), decimal(style, "endBarWidth", s.heavy),
                    decimal(style, "doubleBarWidth", s.paired), decimal(style, "doubleBarDistance", s.pairGap),
                    decimal(style, "endBarDistance", s.endGap), decimal(style, "repeatBarlineDotSeparation", s.dotGap),
                    number(style, "repeatBarTips", 0) != 0);
        return s;
    }

    BarlineStyle withWings(Map<Repeat, Wing> settings) {
        return settings.isEmpty() ? this : new BarlineStyle(light, heavy, paired, pairGap, endGap, dotGap, repeatTips, settings);
    }

    Wing wing(int boundary, boolean forward) {
        Wing fallback = repeatTips ? Wing.CURVED : Wing.NONE;
        return wings.isEmpty() ? fallback : wings.getOrDefault(new Repeat(boundary, forward), fallback);
    }

    double width(Form.Rule rule) {
        return switch (rule) {
            case NONE -> 0;
            case SINGLE, DASHED, DOTTED, SHORT, TICK -> light();
            case HEAVY -> heavy();
            case DOUBLE -> doubleSpace() + paired();
            case HEAVY_DOUBLE -> 2 * heavy() + endGap();
            default -> endWidth();
        };
    }

    double doubleSpace() { return paired + pairGap; }
    double endWidth() { return light + endGap + heavy; }
    double dotOffset() { return endWidth() + dotGap + .2; }
    double repeatSpace() { return dotOffset() + .23; }
}
