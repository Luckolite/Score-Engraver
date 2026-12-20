package org.scoreengraver;

import java.util.Set;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Multi-measure rest geometry, with optional traditional 4-, 2- and 1-bar glyphs. */
public record MultiRestStyle(double thickness, double cap, double height, double margin, double numberPosition,
                             boolean singleRest, boolean singleNumber, boolean mask, int oldStyleLimit,
                             double spacing, Set<Integer> symbolBars) {
    static final MultiRestStyle DEFAULT = new MultiRestStyle(.7, .2, 2, 1.25, -.5, true, true, true, 0, .85, Set.of());

    public MultiRestStyle {
        symbolBars = Set.copyOf(symbolBars);
        if (!(thickness > 0 && cap > 0 && height > 0 && margin >= 0 && spacing >= 0)
                || !Double.isFinite(thickness + cap + height + margin + numberPosition + spacing))
            throw new IllegalArgumentException("Invalid multi-measure rest geometry");
    }

    static MultiRestStyle nativeScore(Element styles) {
        for (Element style : children(styles, "Style")) {
            int limit = number(style, "oldStyleMultiMeasureRests", 0) == 0
                    ? 0 : number(style, "mmRestOldStyleMaxMeasures", 9);
            return new MultiRestStyle(decimal(style, "mmRestHBarThickness", DEFAULT.thickness),
                    decimal(style, "mmRestHBarVStrokeThickness", DEFAULT.cap),
                    decimal(style, "mmRestHBarVStrokeHeight", DEFAULT.height),
                    decimal(style, "multiMeasureRestMargin", DEFAULT.margin),
                    decimal(style, "mmRestNumberPos", DEFAULT.numberPosition),
                    number(style, "singleMeasureMMRestUseNormalRest", 1) != 0,
                    number(style, "singleMeasureMMRestShowNumber", 1) != 0,
                    number(style, "mmRestNumberMaskHBar", 1) != 0,
                    limit, decimal(style, "mmRestOldStyleSpacing", DEFAULT.spacing), Set.of());
        }
        return DEFAULT;
    }

    MultiRestStyle withSymbols(Set<Integer> bars) {
        return bars.isEmpty() ? this : new MultiRestStyle(thickness, cap, height, margin, numberPosition,
                singleRest, singleNumber, mask, oldStyleLimit, spacing, bars);
    }

    boolean symbols(int first, int count) {
        return count == 1 && singleRest || count <= oldStyleLimit || symbolBars.contains(first);
    }

    static int symbolCount(int count) { return count / 4 + Integer.bitCount(count % 4); }

    double symbolWidth(int count) {
        int n = symbolCount(count);
        return .5 * n + (count % 2 == 1 ? .63 : 0) + spacing * (n - 1);
    }
}
