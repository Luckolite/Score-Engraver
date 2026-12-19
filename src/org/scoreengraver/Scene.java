package org.scoreengraver;

import java.util.List;

/** Device-independent drawing operations in staff spaces. Glyph origins use the SMuFL baseline. */
public record Scene(double width, double height, List<Ink> ink, List<Anchor> anchors) {
    public Scene {
        ink = List.copyOf(ink);
        anchors = List.copyOf(anchors);
    }

    public sealed interface Ink permits Line, Glyph, Beam, Curve, TabNumber, Label, Hairpin, Ottava, TupletMark {}
    public record TupletMark(int actual, double left, double right, double y, boolean above, boolean bracket) implements Ink {}
    public record Ottava(String label, double x, double endX, double y, boolean below, boolean end) implements Ink {}
    public record Label(Score.Mark mark, String value, double x, double y) implements Ink {}
    public record Hairpin(double x, double endX, double y, double leftGap, double rightGap) implements Ink {}
    public record TabNumber(double x, double y, int fret) implements Ink {}
    public record Line(double x, double y, double endX, double endY, double thickness) implements Ink {}
    public record Glyph(int code, double x, double y, double scale) implements Ink {}
    public record Beam(double x, double y, double endX, double endY, double thickness) implements Ink {}
    public record Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                        double lift, double thickness) implements Ink {}
    public record Anchor(int staff, int bar, int index, double x, double y, double top, double headX) {}
}
