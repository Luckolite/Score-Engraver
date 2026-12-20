package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Barline stroke widths and clear distances in staff spaces. */
public record BarlineStyle(double light, double heavy, double paired, double pairGap, double endGap, double dotGap) {
    static final BarlineStyle DEFAULT = new BarlineStyle(.18, .55, .18, .37, .37, .37);
    static final BarlineStyle LEGACY = new BarlineStyle(.16, .50, .16, .37, .37, .37);

    public BarlineStyle {
        if (!(light > 0 && heavy > 0 && paired > 0 && pairGap >= 0 && endGap >= 0 && dotGap >= 0)
                || !Double.isFinite(light + heavy + paired + pairGap + endGap + dotGap))
            throw new IllegalArgumentException("Invalid barline style");
    }

    static BarlineStyle nativeScore(Element styles, boolean legacy) {
        var s = legacy ? LEGACY : DEFAULT;
        for (Element style : children(styles, "Style"))
            s = new BarlineStyle(decimal(style, "barWidth", s.light), decimal(style, "endBarWidth", s.heavy),
                    decimal(style, "doubleBarWidth", s.paired), decimal(style, "doubleBarDistance", s.pairGap),
                    decimal(style, "endBarDistance", s.endGap), decimal(style, "repeatBarlineDotSeparation", s.dotGap));
        return s;
    }

    double doubleSpace() { return paired + pairGap; }
    double endWidth() { return light + endGap + heavy; }
    double dotOffset() { return endWidth() + dotGap + .2; }
    double repeatSpace() { return dotOffset() + .23; }
}
