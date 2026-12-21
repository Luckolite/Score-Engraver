package org.scoreengraver;

import java.util.List;

/** String zero is leftmost on vertical grids and bottommost on horizontal grids. */
public record FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres,
                          boolean horizontal, Legend legend, double scale, boolean nut, Geometry geometry,
                          Spacing spacing, Position position, int argb, Fingerings fingerings) {
    public FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres,
                       boolean horizontal, Legend legend, double scale, boolean nut, Geometry geometry,
                       Spacing spacing, Position position, int argb) {
        this(firstFret, rows, markers, dots, barres, horizontal, legend, scale, nut, geometry, spacing, position, argb, Fingerings.NONE);
    }
    static final Score.TextStyle NUMBER_STYLE = new Score.TextStyle(false, false, 1.17);

    /** Per-string finger labels are independent of the stopped frets. */
    public record Fingerings(List<String> labels, Score.TextStyle style, java.util.Map<Integer, Score.TextStyle> overrides,
                             java.util.Map<Integer, FingerOffset> offsets) {
        public Fingerings(List<String> labels, Score.TextStyle style) { this(labels, style, java.util.Map.of()); }
        public Fingerings(List<String> labels, Score.TextStyle style, java.util.Map<Integer, Score.TextStyle> overrides) {
            this(labels, style, overrides, java.util.Map.of());
        }

        static final Fingerings NONE = new Fingerings(List.of(), NUMBER_STYLE);
        static final double GAP = .24;

        public Fingerings {
            labels = List.copyOf(labels);
            overrides = java.util.Map.copyOf(overrides);
            offsets = java.util.Map.copyOf(offsets);
            java.util.Objects.requireNonNull(style);
            for (int index : overrides.keySet())
                if (index < 0 || index >= labels.size()) throw new IllegalArgumentException("Fingering style references an invalid string");
            for (int index : offsets.keySet())
                if (index < 0 || index >= labels.size()) throw new IllegalArgumentException("Fingering offset references an invalid string");
        }

        boolean visible() { return labels.stream().anyMatch(label -> !label.isBlank()); }
        Score.TextStyle style(int index) { return overrides.getOrDefault(index, style); }
        FingerOffset offset(int index) { return offsets.getOrDefault(index, FingerOffset.NONE); }
        double height() {
            double size = 0;
            for (int i = 0; i < labels.size(); i++)
                if (!labels.get(i).isBlank()) size = Math.max(size, style(i).size());
            return size > 0 ? GAP + .76 * size : 0;
        }
        double width(int index) {
            String label = labels.get(index);
            return label.isBlank() ? 0 : overrides.containsKey(index)
                    ? new StyledText.Run(label, style(index)).width() : TextMetrics.ems(label) * style.size();
        }
        double reach() {
            double width = 0;
            for (int i = 0; i < labels.size(); i++) width = Math.max(width, width(i));
            return visible() ? GAP + width : 0;
        }
    }

    public FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres,
                       boolean horizontal, Legend legend, double scale, boolean nut, Geometry geometry,
                       Spacing spacing, Position position) {
        this(firstFret, rows, markers, dots, barres, horizontal, legend, scale, nut, geometry, spacing, position, NoteColors.BLACK);
    }
    /** The authored origin is the grid, independent of the chord legend and marker rows. */
    public record Position(LabelPlacement coordinates, boolean gridBottom, boolean automatic) {
        static final Position AUTO = new Position(LabelPlacement.AUTO, false, true);
        public Position {
            java.util.Objects.requireNonNull(coordinates);
            if (!automatic && coordinates.staffY() == null)
                throw new IllegalArgumentException("Manual diagram needs a vertical origin");
        }
    }

    public FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres,
                       boolean horizontal, Legend legend, double scale, boolean nut, Geometry geometry, Spacing spacing) {
        this(firstFret, rows, markers, dots, barres, horizontal, legend, scale, nut, geometry, spacing, Position.AUTO);
    }
    /** Minimum distances in staff spaces, independent of the board magnification. */
    public record Spacing(double chord, double staff, double clearance) {
        static final Spacing DEFAULT = new Spacing(0, 0, .8);
        static final Spacing NATIVE = new Spacing(1, 1, .5);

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
                           double barreLineWidth, boolean barreSlur, boolean extended, double scoreFactor) {
        public Geometry(double stringGap, double fretGap, double dotDiameter, double nutWidth,
                        double barreLineWidth, boolean barreSlur, boolean extended) {
            this(stringGap, fretGap, dotDiameter, nutWidth, barreLineWidth, barreSlur, extended, 1);
        }
        static final Geometry DEFAULT = new Geometry(.7, .7, .5, .3);
        static final Geometry NATIVE_LEGACY = new Geometry(.7, .8, .5, .3);

        public Geometry(double stringGap, double fretGap, double dotDiameter, double nutWidth) {
            this(stringGap, fretGap, dotDiameter, nutWidth, .85, false);
        }

        public Geometry(double stringGap, double fretGap, double dotDiameter, double nutWidth,
                        double barreLineWidth, boolean barreSlur) {
            this(stringGap, fretGap, dotDiameter, nutWidth, barreLineWidth, barreSlur, false);
        }

        public Geometry {
            if (!(stringGap > 0 && fretGap > 0 && dotDiameter > 0 && nutWidth >= 0
                    && barreLineWidth >= 0 && scoreFactor > 0
                    && Double.isFinite(stringGap + fretGap + dotDiameter + nutWidth + barreLineWidth + scoreFactor)))
                throw new IllegalArgumentException("Invalid diagram measurements");
        }

        Geometry scoreCoordinates(double staffScale) {
            double factor = 1 / staffScale;
            return new Geometry(stringGap * factor, fretGap * factor, dotDiameter * factor, nutWidth * factor,
                    barreLineWidth, barreSlur, extended, factor);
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
    public record Legend(String position, boolean right, String unplayed, Scene.Align chordAlign,
                         Score.TextStyle chordStyle, boolean below, Score.TextStyle numberStyle, HarmonyStructure structure) {
        public Legend(String position, boolean right, String unplayed, Scene.Align chordAlign,
                      Score.TextStyle chordStyle, boolean below, Score.TextStyle numberStyle) {
            this(position, right, unplayed, chordAlign, chordStyle, below, numberStyle, HarmonyStructure.NONE);
        }
        public Legend(String position, boolean right, String unplayed, Scene.Align chordAlign,
                      Score.TextStyle chordStyle, boolean below) {
            this(position, right, unplayed, chordAlign, chordStyle, below, NUMBER_STYLE);
        }
        public Legend(String position, boolean right, String unplayed, Scene.Align chordAlign, Score.TextStyle chordStyle) {
            this(position, right, unplayed, chordAlign, chordStyle, false);
        }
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
            java.util.Objects.requireNonNull(numberStyle);
            java.util.Objects.requireNonNull(structure);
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

    /** The authored axes may be independent; resolved values are local to the drawn grid. */
    public record FingerOrigin(Double x, Double y) {
        public FingerOrigin {
            if (x != null && !Double.isFinite(x) || y != null && !Double.isFinite(y))
                throw new IllegalArgumentException("Invalid fingering origin");
        }
    }

    /** Individual fingering displacement in staff spaces, with positive y downward. */
    public record FingerOffset(double x, double y, FingerOrigin absolute, FingerOrigin resolved) {
        static final FingerOffset NONE = new FingerOffset(0, 0);
        public FingerOffset(double x, double y) { this(x, y, null, null); }

        public FingerOffset {
            if (!Double.isFinite(x) || !Double.isFinite(y)) throw new IllegalArgumentException("Invalid fingering offset");
        }
        boolean visible() { return x != 0 || y != 0 || absolute != null; }

        double localX() { return absolute != null && absolute.x != null ? 0 : x; }
        double localY() { return absolute != null && absolute.y != null ? 0 : y; }
        double drawX(double natural) { return resolved != null && resolved.x != null ? resolved.x : natural; }
        double drawY(double natural) { return resolved != null && resolved.y != null ? resolved.y : natural; }

        FingerOffset resolve(double xOrigin, double bottom, double beat, double staffTop, double scale) {
            if (absolute == null) return this;
            Double resolvedX = absolute.x == null ? null : (beat + absolute.x + x - xOrigin) / scale;
            Double resolvedY = absolute.y == null ? null : (staffTop + absolute.y + y - bottom) / scale;
            return new FingerOffset(x, y, absolute, new FingerOrigin(resolvedX, resolvedY));
        }
    }

    public enum Marker { NONE, OPEN, MUTED }
    public enum DotShape { ROUND, CROSS, SQUARE, TRIANGLE }
    public record Dot(int string, int fret, String finger, DotShape shape, Score.TextStyle fingerStyle, FingerOffset fingerOffset) {
        public Dot(int string, int fret, String finger) { this(string, fret, finger, DotShape.ROUND); }
        public Dot(int string, int fret, String finger, DotShape shape) { this(string, fret, finger, shape, null); }
        public Dot(int string, int fret, String finger, DotShape shape, Score.TextStyle fingerStyle) {
            this(string, fret, finger, shape, fingerStyle, FingerOffset.NONE);
        }
        public Dot {
            java.util.Objects.requireNonNull(shape);
            java.util.Objects.requireNonNull(fingerOffset);
        }
    }
    public record Barre(int left, int right, int fret, Integer argb) {
        public Barre(int left, int right, int fret) { this(left, right, fret, null); }
    }

    public FretDiagram {
        java.util.Objects.requireNonNull(legend);
        java.util.Objects.requireNonNull(geometry);
        java.util.Objects.requireNonNull(spacing);
        java.util.Objects.requireNonNull(position);
        java.util.Objects.requireNonNull(fingerings);
        if (!fingerings.labels().isEmpty() && fingerings.labels().size() != markers.size())
            throw new IllegalArgumentException("Fingering string count differs from diagram");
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

    FretDiagram nativeStaffGeometry(double staffScale) {
        if (!position.gridBottom || staffScale == 1 || geometry.scoreFactor != 1) return this;
        var local = position.coordinates.toStaffCoordinates(staffScale, false);
        return new FretDiagram(firstFret, rows, markers, dots, barres, horizontal, legend, scale, nut,
                geometry.scoreCoordinates(staffScale), spacing, new Position(local, true, position.automatic), argb, fingerings);
    }

    FretDiagram withChordStyle(Score.TextStyle style) {
        if (style.equals(legend.chordStyle)) return this;
        var label = new Legend(legend.position, legend.right, legend.unplayed, legend.chordAlign, style, legend.below, legend.numberStyle, legend.structure);
        return new FretDiagram(firstFret, rows, markers, dots, barres, horizontal, label, scale, nut, geometry, spacing, position, argb, fingerings);
    }

    FretDiagram withChordAlignment(Scene.Align alignment) {
        if (alignment == legend.chordAlign) return this;
        var label = new Legend(legend.position, legend.right, legend.unplayed, alignment, legend.chordStyle,
                legend.below, legend.numberStyle, legend.structure);
        return new FretDiagram(firstFret, rows, markers, dots, barres, horizontal, label, scale, nut, geometry,
                spacing, position, argb, fingerings);
    }

    FretDiagram withChordSide(boolean below) {
        if (legend.below == below) return this;
        var label = new Legend(legend.position, legend.right, legend.unplayed, legend.chordAlign, legend.chordStyle, below, legend.numberStyle, legend.structure);
        return new FretDiagram(firstFret, rows, markers, dots, barres, horizontal, label, scale, nut, geometry, spacing, position, argb, fingerings);
    }

    FretDiagram withHarmonyStructure(HarmonyStructure structure) {
        if (legend.structure.equals(structure)) return this;
        var label = new Legend(legend.position, legend.right, legend.unplayed, legend.chordAlign, legend.chordStyle,
                legend.below, legend.numberStyle, structure);
        return new FretDiagram(firstFret, rows, markers, dots, barres, horizontal, label, scale, nut, geometry, spacing, position, argb, fingerings);
    }

    FretDiagram withPosition(Position value) {
        if (value.equals(position)) return this;
        return new FretDiagram(firstFret, rows, markers, dots, barres, horizontal, legend, scale, nut, geometry, spacing, value, argb, fingerings);
    }

    FretDiagram withBoardColor(int color) {
        if (color == argb) return this;
        return new FretDiagram(firstFret, rows, markers, dots, barres, horizontal, legend, scale, nut, geometry, spacing, position, color, fingerings);
    }

    FretDiagram withFingerings(Fingerings value) {
        if (value.equals(fingerings)) return this;
        return new FretDiagram(firstFret, rows, markers, dots, barres, horizontal, legend, scale, nut, geometry, spacing, position, argb, value);
    }

    double numberScale() { return legend.numberStyle.size() / NUMBER_STYLE.size(); }

    double topRule() { return nut && firstFret == 1 ? Math.max(.08, geometry.nutWidth) : .08; }
    double nutInset() { return (topRule() - .08) / 2; }
    double stringSpan() { return geometry.stringGap * (markers.size() - 1); }
    // Extended diagrams carry strings half a cell past the final fret rule.
    double fretSpan() { return nutInset() + (rows + (geometry.extended ? .5 : 0)) * geometry.fretGap; }
    double fretCenter(int row) { return nutInset() + (row - .5) * geometry.fretGap; }
    double markerRadius() {
        if (position.gridBottom) return .4 * geometry.stringGap;
        // Keep neighboring inferred MusicXML outlines apart on tightly spaced boards.
        double gap = geometry.stringGap / geometry.scoreFactor;
        return geometry.scoreFactor * Math.max(.25 * gap, Math.min(.4 * gap, (gap - .12) / 2));
    }
    double markerOffset() {
        double gap = geometry.barreSlur && barres.stream().anyMatch(b -> b.fret == 1) ? .62 : .20;
        double offset = topRule() / 2 + markerRadius() + gap;
        return legend.unplayed.isBlank() || legend.unplayed.equalsIgnoreCase("x") ? offset : Math.max(.65, offset);
    }
    double gridWidth() { return scale * (horizontal ? fretSpan() : stringSpan()); }
    double gridHeight() { return scale * (horizontal ? stringSpan() : fretSpan()); }
    static final double FINGER_STEP = 1.1;

    /** Fretted finger labels share measured positions between drawing and reservation. */
    record FingerLabel(int string, String text, Score.TextStyle style, double x, double y, double extent,
                       double width, boolean authored, boolean open, FingerOffset offset) {
        boolean positioned() { return offset.visible(); }
        double left(boolean horizontal) { return horizontal && open ? x : x - width / 2; }
        double right(boolean horizontal) { return horizontal && open ? x + width : x + width / 2; }
        double drawX() { return offset.drawX(x); }
        double drawY() { return offset.drawY(y); }
    }

    static double standardFingerSize(String value, Geometry geometry) {
        double room = Math.min(.72, .93 * geometry.stringGap());
        return Math.min(.95, room / TextMetrics.ems(value));
    }

    List<FingerLabel> dotFingerings() {
        java.util.ArrayList<FingerLabel> labels = null;
        int[] counts = null;
        double[] extra = null;
        for (Dot dot : dots) {
            if (dot.finger.isBlank()) continue;
            if (counts == null) {
                labels = new java.util.ArrayList<>();
                counts = new int[markers.size()];
                extra = new double[markers.size()];
            }
            int string = dot.string;
            double shift = stringFingerOffset(string) + counts[string]++ * FINGER_STEP + extra[string];
            boolean authored = dot.fingerStyle != null;
            var style = authored ? dot.fingerStyle : new Score.TextStyle(false, false, standardFingerSize(dot.finger, geometry)).withColor(argb);
            double size = style.size(), width = new StyledText.Run(dot.finger, style).width();
            double x = horizontal ? .65 + shift : string * geometry.stringGap;
            double y = horizontal ? -string * geometry.stringGap + .32 * size : .94 + shift;
            double extent = 1.2 + shift;
            if (authored) {
                if (horizontal) {
                    x += Math.max(0, (width - .72) / 2);
                    extent = Math.max(extent, x + width / 2 + .12);
                    extra[string] += Math.max(0, width + .38 - FINGER_STEP);
                } else {
                    y += Math.max(0, .76 * (size - .95));
                    extent = Math.max(extent, y + .26 * size);
                    extra[string] += Math.max(0, 1.16 * size - FINGER_STEP);
                }
            }
            var offset = dot.fingerOffset();
            x += offset.localX();
            y += offset.localY();
            if (offset.visible())
                extent = Math.max(extent, horizontal ? x + width / 2 + .12 : y + .26 * size);
            labels.add(new FingerLabel(string, dot.finger, style, x, y, extent, width, authored, false, offset));
        }
        return labels == null ? List.of() : labels;
    }

    List<FingerLabel> openFingerings() {
        if (!fingerings.visible()) return List.of();
        var labels = new java.util.ArrayList<FingerLabel>();
        double height = fingerings.height();
        for (int i = 0; i < fingerings.labels.size(); i++) {
            String label = fingerings.labels.get(i);
            if (label.isBlank()) continue;
            var style = fingerings.overrides.getOrDefault(i, fingerings.style.withColor(argb));
            var offset = fingerings.offset(i);
            double x = (horizontal ? Fingerings.GAP : i * geometry.stringGap) + offset.localX();
            double y = (horizontal ? -i * geometry.stringGap + .36 * style.size() : height) + offset.localY();
            double width = fingerings.width(i);
            double extent = horizontal ? Fingerings.GAP + width : height;
            if (offset.visible()) extent = Math.max(extent, horizontal ? x + width : y + .26 * style.size());
            labels.add(new FingerLabel(i, label, style, x, y, extent, width,
                    fingerings.overrides.containsKey(i), true, offset));
        }
        return labels;
    }

    private List<FingerLabel> positionedFingerings() {
        boolean positioned = !fingerings.offsets.isEmpty() || dots.stream().anyMatch(d -> d.fingerOffset.visible());
        if (!positioned) return List.of();
        var labels = new java.util.ArrayList<FingerLabel>();
        for (var finger : openFingerings()) if (finger.positioned()) labels.add(finger);
        for (var finger : dotFingerings()) if (finger.positioned()) labels.add(finger);
        return labels;
    }

    private double fingerAbove() {
        double extent = 0, grid = gridHeight() / scale;
        for (var finger : positionedFingerings())
            extent = Math.max(extent, .8 * finger.style.size() - finger.y - grid);
        return extent;
    }

    private double fingerBelow() {
        double extent = 0;
        for (var finger : positionedFingerings())
            extent = Math.max(extent, finger.y + .26 * finger.style.size());
        return extent;
    }

    // Fingerings share their string coordinate. Distinct labels on one string
    // occupy consecutive rows (or columns for a horizontal board).
    private double fingerSpace() {
        double extent = horizontal ? fingerings.reach() : fingerings.height();
        if (!fingerings.offsets.isEmpty())
            for (var finger : openFingerings()) extent = Math.max(extent, finger.extent);
        for (var finger : dotFingerings()) extent = Math.max(extent, finger.extent());
        return extent;
    }

    double stringFingerOffset(int string) {
        if (fingerings.labels.isEmpty() || fingerings.labels.get(string).isBlank()) return 0;
        return horizontal ? fingerings.reach() : fingerings.height();
    }

    record Reach(double left, double right) {}
    record FingerBounds(double left, double right, double top, double bottom) {}

    private boolean absoluteFingerings() {
        return fingerings.offsets.values().stream().anyMatch(o -> o.absolute != null)
                || dots.stream().anyMatch(d -> d.fingerOffset.absolute != null);
    }

    /** Resolve independent XML axes without translating or resizing the fretboard. */
    FretDiagram resolveFingerings(double center, double bottom, double beat, double staffTop) {
        if (!absoluteFingerings()) return this;
        double xOrigin = center + (horizontal ? .5 : -.5) * gridWidth();
        var resolvedDots = new java.util.ArrayList<Dot>(dots.size());
        for (var dot : dots)
            resolvedDots.add(new Dot(dot.string, dot.fret, dot.finger, dot.shape, dot.fingerStyle,
                    dot.fingerOffset.resolve(xOrigin, bottom, beat, staffTop, scale)));
        var offsets = new java.util.LinkedHashMap<Integer, FingerOffset>();
        fingerings.offsets.forEach((index, offset) -> offsets.put(index, offset.resolve(xOrigin, bottom, beat, staffTop, scale)));
        var resolved = new Fingerings(fingerings.labels, fingerings.style, fingerings.overrides, offsets);
        return new FretDiagram(firstFret, rows, markers, resolvedDots, barres, horizontal, legend, scale, nut,
                geometry, spacing, position, argb, resolved);
    }

    /** Distinguish explicit note-relative labels from the board's natural horizontal space. */
    Reach absoluteFingerReach(Reach natural) {
        if (!absoluteFingerings()) return natural;
        double left = natural.left, right = natural.right;
        for (var finger : positionedFingerings()) {
            var absolute = finger.offset.absolute;
            if (absolute == null || absolute.x == null) continue;
            double anchor = absolute.x + finger.offset.x;
            double inset = finger.width * scale * (horizontal && finger.open ? 0 : .5);
            left = Math.max(left, inset - anchor);
            right = Math.max(right, anchor + finger.width * scale - inset);
        }
        return new Reach(left, right);
    }

    List<FingerBounds> absoluteFingerBounds(double center, double bottom) {
        if (!absoluteFingerings()) return List.of();
        double origin = center + (horizontal ? .5 : -.5) * gridWidth();
        var result = new java.util.ArrayList<FingerBounds>();
        for (var finger : positionedFingerings()) {
            if (finger.offset.resolved == null) continue;
            double x = origin + finger.drawX() * scale, y = bottom + finger.drawY() * scale;
            double inset = finger.width * scale * (horizontal && finger.open ? 0 : .5);
            double size = finger.style.size() * scale;
            result.add(new FingerBounds(x - inset, x - inset + finger.width * scale,
                    y - TextMetrics.inkAscent(finger.text) * size,
                    y + TextMetrics.inkDescent(finger.text) * size));
        }
        return result;
    }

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
                double number = scale * TextMetrics.ems(position) * .65 * numberWidthScale();
                double center = scale * fretCenter(1) - half;
                left = Math.max(left, number - center);
                right = Math.max(right, number + center);
            }
        } else {
            left = right = half + scale * Math.max(.45, Math.max(markerRadius(), geometry.dotDiameter / 2) + .1);
            if (!position.isBlank()) {
                double width = position.equals(Integer.toString(firstFret))
                        ? position.length() * .83 : TextMetrics.ems(position) * 1.4;
                double labeled = half + scale * (.65 + width * numberWidthScale());
                if (legend.right) right = Math.max(right, labeled);
                else left = Math.max(left, labeled);
            }
        }
        if (!horizontal && fingerings.visible()) {
            for (int i = 0; i < markers.size(); i++) {
                double x = scale * (i * geometry.stringGap + fingerings.offset(i).localX()) - half;
                double labelWidth = scale * fingerings.width(i) / 2;
                left = Math.max(left, labelWidth - x);
                right = Math.max(right, labelWidth + x);
            }
        }
        if (!horizontal) for (var finger : dotFingerings()) {
            if (!finger.authored() && !finger.positioned()) continue;
            double x = scale * finger.x() - half;
            double width = scale * finger.width() / 2;
            left = Math.max(left, width - x);
            right = Math.max(right, width + x);
        }
        if (horizontal) for (var finger : positionedFingerings()) {
            double x = half + scale * finger.left(true);
            left = Math.max(left, -x);
            right = Math.max(right, half + scale * finger.right(true));
        }
        double width = HarmonyLayout.width(name, stacks, legend.chordStyle, legend.structure);
        double start = switch (legend.chordAlign) {
            case LEFT -> -half;
            case CENTER -> -width / 2;
            case RIGHT -> half - width;
        };
        return new Reach(Math.max(left, -start), Math.max(right, start + width));
    }

    private double numberWidthScale() {
        return numberScale() * (legend.numberStyle.bold() ? 1.1 : 1);
    }

    private double numberAbove() {
        return legend.position.isBlank() ? 0 : Math.max(0, .5 * numberScale() - fretCenter(1));
    }

    private double numberBelow() {
        return legend.position.isBlank() ? 0 : Math.max(0, fretCenter(1) + .4 * numberScale() - fretSpan());
    }

    private double numberRim() { return 1.65 + Math.max(0, legend.numberStyle.size() - NUMBER_STYLE.size()); }

    double halfWidth(String name) {
        var reach = reach(name, List.of());
        return Math.max(reach.left, reach.right);
    }

    // On rotated boards, outer-string markers and stops project above
    // and below the grid. Move any position label with the outer margin.
    private double horizontalInkRim() {
        double stop = geometry.dotDiameter / 2;
        if (!geometry.barreSlur && !barres.isEmpty()) stop *= Math.max(1, geometry.barreLineWidth);
        double edge = Math.max(markerRadius() + .05, stop + .08);
        if (fingerings.visible()) {
            if (!fingerings.labels.get(0).isBlank()) edge = Math.max(edge, .4 * fingerings.style(0).size());
            int last = markers.size() - 1;
            if (!fingerings.labels.get(last).isBlank()) edge = Math.max(edge, .4 * fingerings.style(last).size());
        }
        for (var finger : dotFingerings())
            if (finger.authored() && (finger.string() == 0 || finger.string() == markers.size() - 1))
                edge = Math.max(edge, .4 * finger.style().size());
        return edge;
    }

    double extraRim() { return Math.max(0, horizontalInkRim() - .5); }

    private double numberInkHeight() { return .76 * legend.numberStyle.size(); }

    // Native rotated boards anchor the lower outer string or the upright number beneath it.
    double nativeAnchorPadding() {
        if (!position.gridBottom) return 0;
        if (!horizontal) return scale * fingerings.height();
        double padding = markerRadius();
        if (fingerings.visible() && !fingerings.labels.get(0).isBlank())
            padding = Math.max(padding, .4 * fingerings.style(0).size());
        if (!legend.right && !legend.position.isBlank()) padding += markerRadius() + numberInkHeight();
        return scale * padding;
    }

    double gridTop(String name) { return gridTop(name, List.of()); }

    double gridTop(String name, List<DegreeStack> stacks) {
        double above = horizontal ? extraRim() + (legend.right && !legend.position.isBlank() ? numberRim() : .5)
                : Math.max(markerOffset() + markerRadius(), numberAbove()) + .32;
        double fingerTop = fingerAbove();
        above = Math.max(above, fingerTop);
        if (name.isBlank() || legend.below) return above * scale;
        double edge = Math.max(horizontal ? .04 : topRule() / 2, fingerTop);
        double label = HarmonyFonts.scale(legend.chordStyle);
        if (nativeBaselineLegend(stacks)) {
            var optical = HarmonyLayout.opticalMetrics(name, stacks, legend.chordStyle, legend.structure);
            var nominal = HarmonyLayout.metrics(name, stacks, legend.chordStyle, legend.structure);
            double markerDrop = HarmonyLayout.opticalDropForClearance(nominal, optical, label);
            double gap;
            if (horizontal) {
                double rim = (topRule() - .04) * scale;
                if (legend.right && !legend.position.isBlank() && position.automatic) rim += numberInkHeight() * scale;
                gap = Math.max(spacing.chord, .55 + markerDrop) + rim;
            } else {
                double markerGap = Math.max(markerOffset() + markerRadius(), numberAbove()) * scale + .57;
                gap = Math.max(markerDrop + Math.max(markerGap, above * scale), spacing.chord + edge * scale);
            }
            return nominal.rise() + gap;
        }
        if (legend.structure.arranged() && !legend.chordStyle.enclosure().visible()) {
            var metrics = HarmonyLayout.metrics(name, stacks, legend.chordStyle, legend.structure);
            return metrics.height() + Math.max(above * scale, spacing.chord + edge * scale);
        }
        if (position.gridBottom) {
            double gap;
            if (horizontal) {
                // Native horizontal legends use the nut allowance and clear a number above the board.
                gap = Math.max(.5, spacing.chord) + (topRule() - .04) * scale;
                if (legend.right && !legend.position.isBlank() && position.automatic)
                    gap += numberInkHeight() * scale;
            } else {
                double markerGap = Math.max(markerOffset() + markerRadius(), numberAbove()) * scale + .55;
                gap = Math.max(markerGap, spacing.chord + edge * scale);
            }
            return chordHeight(name, stacks) - (legend.chordStyle.enclosure().visible() ? 0 : .65 * label)
                    + gap;
        }
        if (legend.chordStyle.enclosure().visible()) {
            var box = HarmonyLayout.frame(name, stacks, legend.chordStyle, legend.structure);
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

    private double boardBelow() {
        return horizontal ? Math.max(fingerBelow(), extraRim() + (legend.right || legend.position.isBlank() ? .5 : numberRim()))
                : Math.max(.15, Math.max(fingerSpace(), numberBelow() + .15));
    }

    private double chordBelowGap() {
        double gap = position.gridBottom ? .5 : Math.max(.5, spacing.chord);
        if (fingerSpace() > 0 || horizontal) gap = Math.max(gap, boardBelow() * scale + .3);
        return gap;
    }

    private boolean nativeBaselineLegend(List<DegreeStack> stacks) {
        return position.gridBottom && legend.structure.typography().baselineText()
                && legend.structure.arrangement() == HarmonyStructure.Arrangement.DEFAULT && legend.structure.groups().size() == 1
                && legend.structure.capo().isBlank() && !legend.structure.nativeBass().stagger() && stacks.isEmpty()
                && !legend.chordStyle.enclosure().visible();
    }

    private double chordAscent(String name, List<DegreeStack> stacks) {
        var style = legend.chordStyle;
        if (style.enclosure().visible()) return HarmonyLayout.frame(name, stacks, style, legend.structure).ascent() + style.enclosure().stroke() / 2;
        if (legend.structure.arranged()) return HarmonyLayout.metrics(name, stacks, style, legend.structure).rise();
        return HarmonyLayout.ASCENT * HarmonyFonts.scale(style) + degreePadding(stacks);
    }

    private double chordHeight(String name, List<DegreeStack> stacks) {
        var style = legend.chordStyle;
        if (style.enclosure().visible()) return HarmonyLayout.frame(name, stacks, style, legend.structure).height() + style.enclosure().stroke();
        if (legend.structure.arranged()) return HarmonyLayout.metrics(name, stacks, style, legend.structure).height();
        return (HarmonyLayout.ASCENT + .65) * HarmonyFonts.scale(style) + 2 * degreePadding(stacks);
    }

    double chordBaseline(String name, List<DegreeStack> stacks) {
        double ascent = chordAscent(name, stacks);
        if (!legend.below) return ascent;
        // Native below legends clear the printed capital height, not the nominal collision box.
        if (nativeBaselineLegend(stacks))
            ascent = HarmonyLayout.opticalMetrics(name, stacks, legend.chordStyle, legend.structure).rise();
        else if (position.gridBottom && !legend.structure.arranged() && !legend.chordStyle.enclosure().visible())
            ascent = 1.5 * HarmonyFonts.scale(legend.chordStyle) + degreePadding(stacks);
        return gridTop(name, stacks) + gridHeight() + chordBelowGap() + ascent;
    }

    // The positioning box includes marker and bottom padding beyond actual board ink.
    double clearancePadding(boolean below) {
        if (!position.gridBottom) return 0;
        if (horizontal) {
            boolean numberOnSide = !legend.position.isBlank() && below == legend.right;
            double rim = extraRim() + (numberOnSide ? numberRim() : .5);
            double ink = horizontalInkRim();
            if (numberOnSide) {
                double extent = below ? .2 * numberScale() + numberInkHeight() : .98 * numberScale();
                ink = Math.max(ink, extent + extraRim());
            }
            return scale * Math.max(0, rim - ink);
        }
        return scale * (below ? .32 - .08 : fingerSpace() == 0 ? .15 - .06 : 0);
    }

    double height(String name, List<DegreeStack> stacks) {
        double grid = gridTop(name, stacks) + gridHeight();
        if (legend.below && !name.isBlank()) return grid + chordBelowGap() + chordHeight(name, stacks);
        return grid + boardBelow() * scale;
    }
}
