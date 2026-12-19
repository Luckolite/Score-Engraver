package org.scoreengraver;

import java.util.List;

/** Device-independent drawing operations in staff spaces. Glyph origins use the SMuFL baseline. */
public record Scene(double width, double height, List<Ink> ink, List<Anchor> anchors) {
    public Scene {
        ink = List.copyOf(ink);
        anchors = List.copyOf(anchors);
    }

    public sealed interface Ink permits Caption, Line, Glyph, Beam, Curve, TabNumber, Label, Hairpin, Ottava, TupletMark, Bracket {}
    public enum Align { LEFT, CENTER, RIGHT }
    public record Caption(Credits.Role role, String text, double x, double y, double size, Align align) implements Ink {}
    public record Bracket(Score.Join join, double x, double top, double bottom) implements Ink {}
    public record TupletMark(int actual, double left, double right, double y, boolean above, boolean bracket) implements Ink {}
    public record Ottava(String label, double x, double endX, double y, boolean below, boolean end) implements Ink {}
    public record Label(Score.Mark mark, String value, double x, double y) implements Ink {}
    public record Hairpin(double x, double endX, double y, double leftGap, double rightGap) implements Ink {}
    public record TabNumber(double x, double y, int fret) implements Ink {}
    public record Line(double x, double y, double endX, double endY, double thickness) implements Ink {}
    public record Glyph(int code, double x, double y, double scale) implements Ink {}
    public record Beam(double x, double y, double endX, double endY, double thickness) implements Ink {}
    /** Cubic centreline with independent shoulder heights and a tapered outline. */
    public record Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                        double leftLift, double rightLift, double thickness) implements Ink {
        public double arm() { return (endX - x) * (kind == Score.CurveKind.TIE ? .29 : .25); }
        public double leftY() { return y + (endY - y) * arm() / (endX - x) + leftLift; }
        public double rightY() { return endY - (endY - y) * arm() / (endX - x) + rightLift; }
        public double xAt(double t) { return cubic(x, x + arm(), endX - arm(), endX, t); }
        public double yAt(double t) { return cubic(y, leftY(), rightY(), endY, t); }

        private static double cubic(double a, double b, double c, double d, double t) {
            double u = 1 - t;
            return u * u * u * a + 3 * u * u * t * b + 3 * u * t * t * c + t * t * t * d;
        }
    }
    public record Anchor(int staff, int bar, int index, double x, double y, double top, double headX, int stem) {}
}
