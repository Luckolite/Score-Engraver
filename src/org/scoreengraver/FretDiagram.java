package org.scoreengraver;

import java.util.List;

/** String zero is leftmost on vertical grids and bottommost on horizontal grids. */
public record FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres,
                          boolean horizontal) {
    public FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres) {
        this(firstFret, rows, markers, dots, barres, false);
    }

    public enum Marker { NONE, OPEN, MUTED }
    public record Dot(int string, int fret, String finger) {}
    public record Barre(int left, int right, int fret) {}

    public FretDiagram {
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

    static final double STRING = .78, FRET = .91;
    double stringSpan() { return STRING * (markers.size() - 1); }
    double fretSpan() { return rows * FRET; }
    double gridWidth() { return horizontal ? fretSpan() : stringSpan(); }
    double gridHeight() { return horizontal ? stringSpan() : fretSpan(); }
    private boolean fingered() { return dots.stream().anyMatch(d -> !d.finger.isBlank()); }

    private double sideBearing() {
        if (!horizontal) return firstFret == 1 ? .45 : .65 + Integer.toString(firstFret).length() * .83;
        double markers = fingered() ? 1.2 : 1;
        double number = firstFret == 1 ? 0 : TextMetrics.ems(Integer.toString(firstFret)) * .6;
        return Math.max(markers, number);
    }

    double halfWidth(String name) { return halfWidth(name, List.of()); }
    double halfWidth(String name, List<DegreeStack> stacks) {
        return Math.max(gridWidth() / 2 + sideBearing(), HarmonyLayout.width(name, stacks) / 2);
    }
    double gridTop(String name) { return (name.isBlank() ? 0 : 2.5) + (horizontal ? .5 : 1.2); }
    double height(String name) {
        double below = horizontal ? (firstFret > 1 ? 1.65 : .5) : (fingered() ? 1.2 : .15);
        return gridTop(name) + gridHeight() + below;
    }
}
