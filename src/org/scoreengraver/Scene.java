package org.scoreengraver;

import java.util.List;

/** Device-independent drawing operations in staff spaces. Glyph origins use the SMuFL baseline. */
public record Scene(double width, double height, List<Ink> ink, List<Anchor> anchors) {
    public Scene {
        ink = List.copyOf(ink);
        anchors = List.copyOf(anchors);
    }

    public sealed interface Ink permits Scaled, Modulation, BendStroke, Diagram, MultiRest, Slide, Arpeggio, Caption, Line, Glyph, Beam, Curve, TabNumber, Label, Hairpin, Ottava, ExtensionLine, TupletMark, Bracket {}
    /** Traverse staff-local groups for symbol inventories. */
    public static java.util.stream.Stream<Ink> leaves(List<Ink> items) {
        return items.stream().flatMap(op -> op instanceof Scaled row ? leaves(row.parts()) : java.util.stream.Stream.of(op));
    }

    /** Staff-local ink transformed into the shared page coordinate system. */
    public record Scaled(double x, double y, double factor, List<Ink> parts) implements Ink {
        public Scaled {
            if (!(factor > 0) || !Double.isFinite(factor)) throw new IllegalArgumentException("Invalid ink scale");
            parts = List.copyOf(parts);
        }
    }

    /** Relative ink in a tempo instruction, separate from played notes and staff beams. */
    public record Modulation(double x, double y, List<Ink> parts) implements Ink {
        public Modulation { parts = List.copyOf(parts); }
    }
    public record BendStroke(double x, double y, double endX, double endY, String label, Shape shape) implements Ink {
        public enum Shape { LOCAL, TAB, ABOVE, BELOW }
        public BendStroke(double x, double y, double endX, double endY, String label) {
            this(x, y, endX, endY, label, Shape.LOCAL);
        }

        boolean angled() { return shape == Shape.ABOVE || shape == Shape.BELOW; }
        double corner() { return shape == Shape.ABOVE ? Math.min(y, endY) - 1.45 : Math.max(y, endY) + 1.45; }
        double top() {
            if (angled()) return Math.min(corner(), Math.min(y, endY)) - .1;
            return Math.min(y, endY) - (!label.isEmpty() && endY < y ? 1.65 : .1);
        }
        double bottom() {
            if (angled()) return Math.max(corner(), Math.max(y, endY)) + .1;
            return Math.max(y, endY) + (!label.isEmpty() && endY > y ? 1.65 : .1);
        }
    }
    public record Diagram(double x, double top, String name, FretDiagram frame, List<DegreeStack> stacks) implements Ink {
        public Diagram { stacks = DegreeStack.checked(name, stacks); }
        public Diagram(double x, double top, String name, FretDiagram frame) {
            this(x, top, name, frame, List.of());
        }
    }
    public record MultiRest(int count, double left, double right, double centerY) implements Ink {}
    public record Slide(double x, double y, double endX, double endY, Score.SlideStyle style) implements Ink {
        public Slide(double x, double y, double endX, double endY) {
            this(x, y, endX, endY, Score.SlideStyle.PLAIN);
        }
        double length() { return Math.hypot(endX - x, endY - y); }
        double labelSize() {
            if (style.label().isBlank()) return 0;
            double size = Math.min(1.5, (length() - .6) / TextMetrics.ems(style.label()));
            return size < 1 ? 0 : size;
        }
        double clearance() { return style.wavy() ? .32 : .1; }
    }
    public record Arpeggio(double x, double top, double bottom, Score.RollStyle style) implements Ink {
        public Arpeggio(double x, double top, double bottom) {
            this(x, top, bottom, Score.RollStyle.NORMAL);
        }
    }
    public enum Align { LEFT, CENTER, RIGHT }
    public record Caption(Credits.Role role, StyledText content, double x, double y, double size, Align align) implements Ink {
        public Caption(Credits.Role role, String text, double x, double y, double size, Align align) {
            this(role, new StyledText(text), x, y, size, align);
        }
        public String text() { return content.value(); }
        double halfWidth() {
            return role == Credits.Role.LYRIC ? Lyric.halfWidth(content) : content.width(size) / 2;
        }
    }
    public record Bracket(Score.Join join, double x, double top, double bottom) implements Ink {}
    public record TupletMark(int actual, double left, double right, double y, boolean above, boolean bracket,
                             String label, boolean leftHook, boolean rightHook, double rise) implements Ink {
        public TupletMark(int actual, double left, double right, double y, boolean above, boolean bracket,
                          String label, boolean leftHook, boolean rightHook) {
            this(actual, left, right, y, above, bracket, label, leftHook, rightHook, 0);
        }
        public double yAt(double x) {
            return right <= left ? y : y + rise * ((x - left) / (right - left) - .5);
        }
        double hook() { return above ? .65 : -.65; }
        double top() { return y - extent(false); }
        double bottom() { return y + extent(true); }
        private double extent(boolean below) {
            double text = label.isEmpty() ? 0 : .9;
            if (!bracket) return text;
            double delta = (below ? rise : -rise) / 2;
            double tip = below == above ? Math.abs(hook()) : 0;
            return Math.max(text, Math.max((leftHook ? tip : 0) - delta, (rightHook ? tip : 0) + delta) + .06);
        }
        public TupletMark(int actual, double left, double right, double y, boolean above, boolean bracket) {
            this(actual, left, right, y, above, bracket, Integer.toString(actual), true, true);
        }
        double size() {
            if (label.isEmpty()) return 0;
            return Math.min(1.85, (right - left) * .8 / TextMetrics.ems(label));
        }
        double halfLabel() { return .5 * size() * TextMetrics.ems(label); }
    }
    /** Signed pedal change height and horizontal reach in staff spaces. */
    public record PedalChange(double offset, double height, double reach) {
        static PedalChange standard(double offset, boolean below) {
            return new PedalChange(offset, below ? -1.15 : 1.15, .48);
        }
    }

    /** One system fragment. Pedal change offsets are relative to its left end. */
    public record ExtensionLine(Score.Extension.Kind kind, double x, double endX, double y, boolean below,
                                boolean start, boolean end, DirectionLine line, List<PedalChange> notches) implements Ink {
        public ExtensionLine(Score.Extension.Kind kind, double x, double endX, double y, boolean below,
                             boolean start, boolean end, List<Double> changes) {
            this(kind, x, endX, y, below, start, end, changes,
                    kind.family() == Score.Extension.Kind.PEDAL
                            ? DirectionLine.pedal(below, kind == Score.Extension.Kind.PEDAL_HOOK)
                                    .fragment(start, end ? DirectionLine.PLAIN : null)
                            : DirectionLine.standard(kind));
        }
        public ExtensionLine(Score.Extension.Kind kind, double x, double endX, double y, boolean below,
                             boolean start, boolean end, List<Double> changes, DirectionLine line) {
            this(kind, x, endX, y, below, start, end, line,
                    changes.stream().map(at -> PedalChange.standard(at, below)).toList());
        }
        public ExtensionLine { notches = List.copyOf(notches); }
        public List<Double> changes() { return notches.stream().map(PedalChange::offset).toList(); }
    }
    public record Ottava(String label, double x, double endX, double y, boolean below, boolean end) implements Ink {}
    /** Soft wrapping keeps the source text intact for selection and accessibility. */
    public record Label(Score.Mark mark, StyledText content, double x, double y, Score.TextStyle style,
                        List<StyledText> rows, double leading, List<DegreeStack> stacks) implements Ink {
        public Label(Score.Mark mark, StyledText content, double x, double y, Score.TextStyle style,
                     List<StyledText> rows, double leading) {
            this(mark, content, x, y, style, rows, leading, List.of());
        }
        public Label {
            stacks = DegreeStack.checked(content.value(), stacks);
            rows = List.copyOf(rows);
            if (!rows.isEmpty() && !(leading > 0 && Double.isFinite(leading)))
                throw new IllegalArgumentException("Wrapped text needs positive line spacing");
        }
        public Label(Score.Mark mark, StyledText content, double x, double y, Score.TextStyle style) {
            this(mark, content, x, y, style, List.of(), 0);
        }
        public Label(Score.Mark mark, String value, double x, double y, Score.TextStyle style) {
            this(mark, new StyledText(value), x, y, style);
        }
        public String value() { return content.value(); }
        public Label(Score.Mark mark, String value, double x, double y) {
            this(mark, value, x, y, Score.TextStyle.standard(mark));
        }
    }
    public record Hairpin(double x, double endX, double y, double leftGap, double rightGap, boolean niente,
                          double width, StrokePattern stroke, boolean wavy) implements Ink {
        public Hairpin(double x, double endX, double y, double leftGap, double rightGap, boolean niente,
                       double width, StrokePattern stroke) {
            this(x, endX, y, leftGap, rightGap, niente, width, stroke, false);
        }
        public Hairpin(double x, double endX, double y, double leftGap, double rightGap) {
            this(x, endX, y, leftGap, rightGap, false, WedgeStyle.PLAIN.width(), StrokePattern.SOLID);
        }
    }
    public record TabNumber(double x, double y, int fret, boolean parentheses, TabStyle style) implements Ink {
        public TabNumber(double x, double y, int fret, boolean parentheses) {
            this(x, y, fret, parentheses, TabStyle.STANDARD);
        }
        public TabNumber(double x, double y, int fret) { this(x, y, fret, false); }
        String text() {
            String value = style.label(fret);
            return parentheses ? "(" + value + ")" : value;
        }
    }
    public record Line(double x, double y, double endX, double endY, double thickness, boolean stem) implements Ink {
        public Line(double x, double y, double endX, double endY, double thickness) {
            this(x, y, endX, endY, thickness, false);
        }
    }
    /** Vertical scale can differ from horizontal scale for tightly stacked heads. */
    public record Glyph(int code, double x, double y, double scale, boolean noteAccidental, double verticalScale) implements Ink {
        public Glyph(int code, double x, double y, double scale, boolean noteAccidental) {
            this(code, x, y, scale, noteAccidental, scale);
        }
        Glyph placed(double x, double y, double factor) {
            return new Glyph(code, x, y, scale * factor, noteAccidental, verticalScale * factor);
        }
        public Glyph(int code, double x, double y, double scale) { this(code, x, y, scale, false); }
        boolean accidental() { return noteAccidental || code >= 0xe260 && code <= 0xe26d; }

        static final double FLAG_REACH = 3.26;
        boolean flag() { return code >= 0xe240 && code <= 0xe24f; }

        boolean rest() { return code >= 0xe4e3 && code <= 0xe4ed; }

        // Staff-space bounds include the octave numerals above and below a clef.
        double clefWidth() {
            return scale * switch (code) {
                case 0xe050, 0xe051, 0xe052, 0xe053, 0xe054, 0xe05c, 0xe05d,
                        0xe062, 0xe063, 0xe064, 0xe065, 0xe066 -> 2.8;
                case 0xe069 -> 1.53;
                case 0xe06a -> 1.25;
                case 0xe06d -> 1.65;
                case 0xe06e -> 1.11;
                default -> 0;
            };
        }

        double reach(int side) {
            if (code >= 0xe050 && code <= 0xe06e) return verticalScale * switch (code) {
                case 0xe050 -> side < 0 ? 4.40 : 2.64;
                case 0xe051, 0xe052 -> side < 0 ? 4.40 : 3.52;
                case 0xe053, 0xe054 -> side < 0 ? 5.28 : 2.64;
                case 0xe05c -> 2.03;
                case 0xe05d -> side < 0 ? 2.03 : 2.96;
                case 0xe062 -> side < 0 ? 1.05 : 2.54;
                case 0xe063, 0xe064 -> side < 0 ? 1.05 : 2.98;
                case 0xe065, 0xe066 -> side < 0 ? 1.98 : 2.54;
                case 0xe069 -> 1;
                case 0xe06a -> side < 0 ? 1.85 : 1.86;
                case 0xe06d -> side < 0 ? 3.06 : 3;
                case 0xe06e -> side < 0 ? 2.02 : 2.04;
                default -> .8;
            };
            if (code == HeadParentheses.OPEN || code == HeadParentheses.CLOSE) return .724 * verticalScale;
            var micro = Microtone.glyph(code);
            if (micro != null) return scale * (side < 0 ? micro.ascent() : micro.descent());
            if (noteAccidental) return scale * switch (code) {
                case 0xe260, 0xe264, 0xe266 -> side < 0 ? 1.76 : .71;
                case 0xe263 -> .51;
                case 0xe267, 0xe268 -> side < 0 ? 1.76 : 1.4;
                case 0xe26a, 0xe26b -> 1;
                case 0xe26c, 0xe26d -> .76;
                default -> 1.4;
            };
            var ornament = Articulations.symbol(code);
            if (ornament != null) return (side < 0 ? ornament.ascent() : ornament.descent()) * scale;
            if (rest()) {
                double extent = switch (code) {
                    case 0xe4e5 -> 1.5;
                    case 0xe4e6 -> side > 0 ? 1.01 : .70;
                    case 0xe4e7 -> side > 0 ? 2 : .72;
                    case 0xe4e8 -> side > 0 ? 2 : 1.71;
                    case 0xe4e9 -> side > 0 ? 3.02 : 1.72;
                    case 0xe4ea -> side > 0 ? 3 : 2.76;
                    case 0xe4eb -> side > 0 ? 4 : 2.79;
                    case 0xe4ec -> side > 0 ? 4 : 3.78;
                    case 0xe4ed -> side > 0 ? 3.98 : 4.79;
                    default -> .8;
                };
                return extent * scale;
            }
            // Flags hang towards the head. Extra strokes extend beyond the stem tip.
            if (code >= 0xe080 && code <= 0xe09f) return .8 * verticalScale;
            if (!flag()) return .8 * scale;
            int inward = (code & 1) == 0 ? 1 : -1;
            int level = (code - 0xe240) / 2;
            double outside = level == 7 ? 4.85 : .08 + .78 * Math.max(0, level - 1);
            return (side == inward ? FLAG_REACH : outside) * verticalScale;
        }
    }
    public enum Stroke { BEAM, TREMOLO, ALTERNATING }
    public record Beam(double x, double y, double endX, double endY, double thickness, Stroke stroke) implements Ink {
        public Beam(double x, double y, double endX, double endY, double thickness) {
            this(x, y, endX, endY, thickness, Stroke.BEAM);
        }
        double yAt(double at) {
            return x == endX ? y : y + (endY - y) * (at - x) / (endX - x);
        }
        double top() { return Math.min(y, endY) + Math.min(0, thickness); }
        double bottom() { return Math.max(y, endY) + Math.max(0, thickness); }
    }
    /** Cubic centreline with independent shoulder heights and a tapered outline. */
    public record Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                        double leftLift, double rightLift, double thickness, StrokePattern stroke,
                        double explicitArm, double explicitRightArm, double strokeWidth) implements Ink {
        public Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                     double leftLift, double rightLift, double thickness, StrokePattern stroke,
                     double explicitArm, double explicitRightArm) {
            this(kind, x, y, endX, endY, leftLift, rightLift, thickness, stroke, explicitArm, explicitRightArm,
                    !stroke.solid() ? SlurStyle.DEFAULT.dotted()
                            : kind == Score.CurveKind.SLUR ? SlurStyle.DEFAULT.tip() : .045);
        }

        public Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                     double leftLift, double rightLift, double thickness, StrokePattern stroke, double explicitArm) {
            this(kind, x, y, endX, endY, leftLift, rightLift, thickness, stroke, explicitArm, explicitArm);
        }

        public Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                     double leftLift, double rightLift, double thickness, StrokePattern stroke) {
            this(kind, x, y, endX, endY, leftLift, rightLift, thickness, stroke, 0);
        }

        public Curve(Score.CurveKind kind, double x, double y, double endX, double endY,
                     double leftLift, double rightLift, double thickness) {
            this(kind, x, y, endX, endY, leftLift, rightLift, thickness, StrokePattern.SOLID);
        }

        Curve withStroke(StrokePattern pattern) {
            return stroke.equals(pattern) ? this : new Curve(kind, x, y, endX, endY, leftLift, rightLift, thickness, pattern, explicitArm, explicitRightArm);
        }

        // Shorter relative arms give long phrases a rounded entrance and exit.
        static double slurArmRatio(double span) {
            return span <= 8 ? .25 : Math.max(.125, Math.sqrt(.5 / span));
        }

        public double arm() {
            if (explicitArm > 0) return explicitArm;
            double span = endX - x;
            return span * (kind == Score.CurveKind.SLUR ? slurArmRatio(span)
                    : kind == Score.CurveKind.TIE ? .29 : .25);
        }
        public double leftY() { return y + (endY - y) * arm() / (endX - x) + leftLift; }
        public double rightArm() { return explicitRightArm > 0 ? explicitRightArm : arm(); }
        public double rightY() { return endY - (endY - y) * rightArm() / (endX - x) + rightLift; }
        // Invert the increasing horizontal cubic for symmetric control arms.
        static double parameter(double fraction, double armRatio) {
            double t = fraction;
            double slope = 3 * armRatio, bend = 1 - slope;
            int steps = armRatio < .22 ? 5 : 3;
            for (int i = 0; i < steps; i++)
                t -= (t * (slope + bend * t * (3 - 2 * t)) - fraction) / (slope + 6 * bend * t * (1 - t));
            return t;
        }

        double yAtX(double at) {
            double span = endX - x;
            if (arm() == rightArm()) return yAt(parameter((at - x) / span, arm() / span));
            double low = 0, high = 1;
            for (int i = 0; i < 36; i++) {
                double middle = (low + high) / 2;
                if (xAt(middle) < at) low = middle;
                else high = middle;
            }
            return yAt((low + high) / 2);
        }

        public double xAt(double t) { return cubic(x, x + arm(), endX - rightArm(), endX, t); }
        public double yAt(double t) { return cubic(y, leftY(), rightY(), endY, t); }

        private static double cubic(double a, double b, double c, double d, double t) {
            double u = 1 - t;
            return u * u * u * a + 3 * u * u * t * b + 3 * u * t * t * c + t * t * t * d;
        }
    }
    public record Anchor(int staff, int bar, int index, double x, double y, double top, double headX, int stem, double staffScale) {
        public Anchor(int staff, int bar, int index, double x, double y, double top, double headX, int stem) {
            this(staff, bar, index, x, y, top, headX, stem, 1);
        }
    }
}
