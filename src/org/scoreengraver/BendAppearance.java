package org.scoreengraver;

import static org.scoreengraver.Score.*;

/** Printed bend stroke, arrow and independent amount caption. */
public record BendAppearance(double width, double arrowWidth, double arrowHeight, TextStyle caption, int argb, boolean legacy, int localAngle) {
    public BendAppearance(double width, double arrowWidth, double arrowHeight, TextStyle caption, int argb) {
        this(width, arrowWidth, arrowHeight, caption, argb, false, 0);
    }

    public BendAppearance(double width, double arrowWidth, double arrowHeight, TextStyle caption, int argb, boolean legacy) {
        this(width, arrowWidth, arrowHeight, caption, argb, legacy, 0);
    }

    BendAppearance withLocalAngle(int side) {
        return new BendAppearance(width, arrowWidth, arrowHeight, caption, argb, legacy, side);
    }

    public BendAppearance {
        if (!(width > 0 && arrowWidth > 0 && arrowHeight > 0) || !Double.isFinite(width + arrowWidth + arrowHeight))
            throw new IllegalArgumentException("Invalid bend appearance");
        java.util.Objects.requireNonNull(caption);
        if (localAngle < -1 || localAngle > 1) throw new IllegalArgumentException("Invalid bend orientation");
    }

    static BendAppearance standard(Scene.BendStroke.Shape shape) {
        boolean local = shape == Scene.BendStroke.Shape.LOCAL;
        double width = local ? .12 : shape == Scene.BendStroke.Shape.TAB ? .15 : .13;
        return new BendAppearance(width, local ? .54 : 1, local ? .58 : 1,
                TextStyle.standard(Mark.WORDS).withSize(local ? 1.45 : 1.6), NoteColors.BLACK);
    }
}
