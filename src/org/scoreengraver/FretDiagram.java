package org.scoreengraver;

import java.util.List;

/** Strings are indexed from the left of the printed grid, frets from one at its top. */
public record FretDiagram(int firstFret, int rows, List<Marker> markers, List<Dot> dots, List<Barre> barres) {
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
    double gridWidth() { return STRING * (markers.size() - 1); }
    double halfWidth(String name) {
        double bearing = firstFret == 1 ? .45 : .65 + Integer.toString(firstFret).length() * .83;
        return Math.max(gridWidth() / 2 + bearing, TextMetrics.ems(name) * 1.1);
    }
    double gridTop(String name) { return (name.isBlank() ? 0 : 2.5) + 1.2; }
    double height(String name) {
        return gridTop(name) + rows * FRET + (dots.stream().anyMatch(d -> !d.finger.isBlank()) ? 1.2 : .15);
    }
}
