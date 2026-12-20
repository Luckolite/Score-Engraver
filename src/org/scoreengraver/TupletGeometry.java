package org.scoreengraver;

import org.w3c.dom.Element;

/** Native endpoint and staff clearance constraints, in staff spaces. */
public record TupletGeometry(double maximumSlope, double headDistance, double stemDistance, boolean outsideStaff) {
    static final TupletGeometry NATIVE = new TupletGeometry(.5, .5, .5, true);

    static TupletGeometry read(Element style, TupletGeometry defaults) {
        var fallback = defaults == null ? NATIVE : defaults;
        return new TupletGeometry(
                nonnegative(Xml.decimal(style, "tupletMaxSlope", fallback.maximumSlope), fallback.maximumSlope),
                nonnegative(Xml.decimal(style, "tupletVHeadDistance", fallback.headDistance), fallback.headDistance),
                nonnegative(Xml.decimal(style, "tupletVStemDistance", fallback.stemDistance), fallback.stemDistance),
                !java.util.List.of("0", "false").contains(Xml.text(style, "tupletOutOfStaff", fallback.outsideStaff ? "1" : "0")));
    }

    private static double nonnegative(double value, double fallback) {
        return Double.isFinite(value) && value >= 0 ? value : fallback;
    }
}
