package org.scoreengraver;

import java.util.List;

/** String zero is leftmost on vertical grids and bottommost on horizontal grids. */
public record FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres,
                          boolean horizontal, Legend legend, double scale, boolean nut, Geometry geometry,
                          Spacing spacing) {
    /** Minimum distances in staff spaces, independent of the board magnification. */
    public record Spacing(double chord, double staff, double clearance) {
        static final Spacing DEFAULT = new Spacing(0, 0, .8);

        public Spacing {
            if (!Double.isFinite(chord + staff + clearance)) throw new IllegalArgumentException("Invalid board spacing");
            chord = Math.max(0, chord);
            staff = Math.max(0, staff);
            clearance = Math.max(0, clearance);
        }
    }

    public FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres,
                       boolean horizontal, Legend legend, double scale, boolean nut, Geometry geometry) {
        this(firstFret, rows, markers, dots, barres, horizontal, legend, scale, nut, geometry, Spacing.DEFAULT);
    }

    /** Board measurements in staff spaces, before applying local magnification. */
    public record Geometry(double stringGap, double fretGap, double dotDiameter, double nutWidth,
                           double barreLineWidth, boolean barreSlur, boolean extended) {
        static final Geometry DEFAULT = new Geometry(.78, .91, .58, .27);

        public Geometry(double stringGap, double fretGap, double dotDiameter, double nutWidth) {
            this(stringGap, fretGap, dotDiameter, nutWidth, .85, false);
        }

        public Geometry(double stringGap, double fretGap, double dotDiameter, double nutWidth,
                        double barreLineWidth, boolean barreSlur) {
            this(stringGap, fretGap, dotDiameter, nutWidth, barreLineWidth, barreSlur, false);
        }

        public Geometry {
            if (!(stringGap > 0 && fretGap > 0 && dotDiameter > 0 && nutWidth >= 0
                    && barreLineWidth >= 0 && Double.isFinite(stringGap + fretGap + dotDiameter + nutWidth + barreLineWidth)))
                throw new IllegalArgumentException("Invalid diagram measurements");
        }
    }

    public FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres,
                       boolean horizontal, Legend legend, double scale, boolean nut) {
        this(firstFret, rows, markers, dots, barres, horizontal, legend, scale, nut, Geometry.DEFAULT);
    }

    public FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres,
                       boolean horizontal, Legend legend) {
        this(firstFret, rows, markers, dots, barres, horizontal, legend, 1, true);
    }

    /** Display-only text is separate from the fret used to locate dots and barres. */
    public record Legend(String position, boolean right, String unplayed, Scene.Align chordAlign, Score.TextStyle chordStyle) {
        public Legend(String position, boolean right, String unplayed, Scene.Align chordAlign) {
            this(position, right, unplayed, chordAlign, HarmonyFonts.BASE);
        }

        public Legend(String position, boolean right, String unplayed) {
            this(position, right, unplayed, Scene.Align.CENTER);
        }

        public Legend {
            java.util.Objects.requireNonNull(position);
            java.util.Objects.requireNonNull(unplayed);
            java.util.Objects.requireNonNull(chordAlign);
            java.util.Objects.requireNonNull(chordStyle);
        }

        static Legend standard(int firstFret) {
            return new Legend(firstFret > 1 ? Integer.toString(firstFret) : "", false, "x");
        }
    }

    public FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres,
                       boolean horizontal) {
        this(firstFret, rows, markers, dots, barres, horizontal, Legend.standard(firstFret));
    }

    public FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres) {
        this(firstFret, rows, markers, dots, barres, false);
    }

    public enum Marker { NONE, OPEN, MUTED }
    public enum DotShape { ROUND, CROSS, SQUARE, TRIANGLE }
    public record Dot(int string, int fret, String finger, DotShape shape) {
        public Dot(int string, int fret, String finger) { this(string, fret, finger, DotShape.ROUND); }
        public Dot { java.util.Objects.requireNonNull(shape); }
    }
    public record Barre(int left, int right, int fret) {}

    public FretDiagram {
        java.util.Objects.requireNonNull(legend);
        java.util.Objects.requireNonNull(geometry);
        java.util.Objects.requireNonNull(spacing);
        if (!(scale > 0 && Double.isFinite(scale))) throw new IllegalArgumentException("Invalid diagram magnification");
        markers = List.copyOf(markers);
        dots = List.copyOf(dots);
        barres = List.copyOf(barres);
        if (firstFret < 1 || rows < 1 || rows > 24 || markers.size() < 2 || markers.size() > 24)
            throw new IllegalArgumentException("Invalid fret diagram size");
        for (Dot dot : dots)
            if (dot.string < 0 || dot.string >= markers.size() || dot.fret < 1 || dot.fret > rows)
                throw new IllegalArgumentException("Dot outside fret diagram");
        for (Barre barre : barres)
            if (barre.left < 0 || barre.right >= markers.size() || barre.left >= barre.right
                    || barre.fret < 1 || barre.fret > rows)
                throw new IllegalArgumentException("Barre outside fret diagram");
    }

    FretDiagram withChordStyle(Score.TextStyle style) {
        if (style.equals(legend.chordStyle)) return this;
        var label = new Legend(legend.position, legend.right, legend.unplayed, legend.chordAlign, style);
        return new FretDiagram(firstFret, rows, markers, dots, barres, horizontal, label, scale, nut, geometry, spacing);
    }

    double topRule() { return nut && firstFret == 1 ? Math.max(.08, geometry.nutWidth) : .08; }
    double nutInset() { return (topRule() - .08) / 2; }
    double stringSpan() { return geometry.stringGap * (markers.size() - 1); }
    // Extended diagrams carry strings half a cell past the final fret rule.
    double fretSpan() { return nutInset() + (rows + (geometry.extended ? .5 : 0)) * geometry.fretGap; }
    double fretCenter(int row) { return nutInset() + (row - .5) * geometry.fretGap; }
    double markerRadius() {
        // Keep neighboring outlines apart on tightly spaced boards.
        double gap = geometry.stringGap;
        return Math.max(.25 * gap, Math.min(.4 * gap, (gap - .12) / 2));
    }
    double markerOffset() {
        double gap = geometry.barreSlur && barres.stream().anyMatch(b -> b.fret == 1) ? .62 : .20;
        double offset = topRule() / 2 + markerRadius() + gap;
        return legend.unplayed.isBlank() || legend.unplayed.equalsIgnoreCase("x") ? offset : Math.max(.65, offset);
    }
    double gridWidth() { return scale * (horizontal ? fretSpan() : stringSpan()); }
    double gridHeight() { return scale * (horizontal ? stringSpan() : fretSpan()); }
    static final double FINGER_STEP = 1.1;

    // Fingerings share the string coordinate. Multiple stops on one
    // string need separate rows (or columns for a horizontal board).
    private double fingerSpace() {
        int[] counts = null;
        int depth = 0;
        for (Dot dot : dots) {
            if (dot.finger.isBlank()) continue;
            if (counts == null) counts = new int[markers.size()];
            depth = Math.max(depth, ++counts[dot.string]);
        }
        return depth == 0 ? 0 : 1.2 + (depth - 1) * FINGER_STEP;
    }

    record Reach(double left, double right) {}

    // Reserve each edge independently: a position legend, a horizontal
    // board's markers, or an aligned chord may project to just one side.
    Reach reach(String name, List<DegreeStack> stacks) {
        double half = gridWidth() / 2;
        double left, right;
        String position = legend.position;
        if (horizontal) {
            left = half + scale * Math.max(1, markerOffset() + markerRadius() + .12);
            right = half + scale * Math.max(.45, fingerSpace());
            if (!position.isBlank()) {
                double number = scale * TextMetrics.ems(position) * .65;
                double center = scale * fretCenter(1) - half;
                left = Math.max(left, number - center);
                right = Math.max(right, number + center);
            }
        } else {
            left = right = half + scale * Math.max(.45, Math.max(markerRadius(), geometry.dotDiameter / 2) + .1);
            if (!position.isBlank()) {
                double width = position.equals(Integer.toString(firstFret))
                        ? position.length() * .83 : TextMetrics.ems(position) * 1.4;
                double labeled = half + scale * (.65 + width);
                if (legend.right) right = Math.max(right, labeled);
                else left = Math.max(left, labeled);
            }
        }
        double width = HarmonyLayout.width(name, stacks, legend.chordStyle);
        double start = switch (legend.chordAlign) {
            case LEFT -> -half;
            case CENTER -> -width / 2;
            case RIGHT -> half - width;
        };
        return new Reach(Math.max(left, -start), Math.max(right, start + width));
    }

    double halfWidth(String name) {
        var reach = reach(name, List.of());
        return Math.max(reach.left, reach.right);
    }

    // On rotated boards, outer-string markers and stops project above
    // and below the grid. Move any position label with the outer margin.
    double extraRim() {
        double stop = geometry.dotDiameter / 2;
        if (!geometry.barreSlur && !barres.isEmpty()) stop *= Math.max(1, geometry.barreLineWidth);
        return Math.max(0, Math.max(markerRadius() + .05, stop + .08) - .5);
    }

    double gridTop(String name) { return gridTop(name, List.of()); }

    double gridTop(String name, List<DegreeStack> stacks) {
        double above = horizontal ? extraRim() + (legend.right && !legend.position.isBlank() ? 1.65 : .5)
                : markerOffset() + markerRadius() + .32;
        if (name.isBlank()) return above * scale;
        double edge = horizontal ? .04 : topRule() / 2;
        double label = HarmonyFonts.scale(legend.chordStyle);
        if (legend.chordStyle.enclosure().visible()) {
            var box = HarmonyLayout.frame(name, stacks, legend.chordStyle);
            return box.height() + legend.chordStyle.enclosure().stroke()
                    + Math.max(above * scale, spacing.chord + edge * scale);
        }
        return 2 * degreePadding(stacks) + Math.max(2.5 * label + above * scale,
                HarmonyLayout.ASCENT * label + spacing.chord + edge * scale);
    }
    double degreePadding(List<DegreeStack> stacks) {
        return DegreeStack.padding(stacks) * HarmonyFonts.scale(legend.chordStyle);
    }

    double height(String name) { return height(name, List.of()); }

    double height(String name, List<DegreeStack> stacks) {
        double below = horizontal ? extraRim() + (legend.right || legend.position.isBlank() ? .5 : 1.65)
                : Math.max(.15, fingerSpace());
        return gridTop(name, stacks) + gridHeight() + below * scale;
    }
}
