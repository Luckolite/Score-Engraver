package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Credits.Role;

/** Typeset the title block in physical point sizes, reserving space before pagination. */
final class Heading {
    private final double left, right, unitsPerPoint;
    private final List<Credits.Entry> credits;

    Heading(List<Credits.Entry> credits, Paper paper, double width) {
        this.credits = credits;
        left = paper.left();
        right = width - paper.right();
        unitsPerPoint = 25.4 / (72 * paper.spaceMm());
    }

    double above(List<Ink> ink, double edge) {
        double bottom = edge - 2;
        // Work upwards from the music. The two attribution columns share their top.
        var lyrics = lines(Role.LYRICIST);
        var music = lines(Role.COMPOSER, Role.ARRANGER);
        double y = bottom - Math.max(height(lyrics), height(music));
        draw(ink, lyrics, left, y, Align.LEFT);
        draw(ink, music, right, y, Align.RIGHT);
        var titles = lines(Role.TITLE, Role.SUBTITLE);
        if (y < bottom && !titles.isEmpty()) y -= .55;
        y -= height(titles);
        draw(ink, titles, (left + right) / 2, y, Align.CENTER);
        return y == bottom ? edge : y;
    }

    double below(List<Ink> ink, double edge) {
        var rights = lines(Role.RIGHTS);
        if (rights.isEmpty()) return edge;
        draw(ink, rights, (left + right) / 2, edge + 2, Align.CENTER);
        return edge + 2 + height(rights);
    }

    private record Row(Role role, String text, double size) {}

    private static double height(List<Row> rows) {
        return rows.stream().mapToDouble(row -> row.size * 1.23).sum();
    }

    private static void draw(List<Ink> ink, List<Row> rows, double x, double y, Align align) {
        for (var row : rows) {
            ink.add(new Caption(row.role, row.text, x, y + row.size * .91, row.size, align));
            y += row.size * 1.23;
        }
    }

    private List<Row> lines(Role... roles) {
        var rows = new ArrayList<Row>();
        boolean split = credits.stream().anyMatch(c -> c.role() == Role.LYRICIST)
                && credits.stream().anyMatch(c -> c.role() == Role.COMPOSER || c.role() == Role.ARRANGER);
        for (Role role : roles) {
            double width = right - left;
            if (split && (role == Role.COMPOSER || role == Role.ARRANGER || role == Role.LYRICIST))
                width = width * .48;
            for (var entry : credits) {
                if (entry.role() != role) continue;
                double size = entry.points() * unitsPerPoint;
                for (String line : entry.text().split("\\R")) {
                    String current = "";
                    for (String token : line.strip().split("\\s+")) {
                        String next = current.isEmpty() ? token : current + " " + token;
                        if (!current.isEmpty() && ems(next) * size > width) {
                            rows.add(row(role, current, size, width));
                            current = token;
                        } else current = next;
                    }
                    if (!current.isEmpty()) rows.add(row(role, current, size, width));
                }
            }
        }
        return rows;
    }

    private static Row row(Role role, String text, double size, double width) {
        return new Row(role, text, Math.min(size, width / ems(text)));
    }

    // Conservative serif advances keep the layout independent of desktop font APIs.
    static double ems(String text) {
        return text.codePoints().mapToDouble(c -> {
            if ("ilj.,:;!'| ".indexOf(c) >= 0) return .34;
            if ("MWmw@%".indexOf(c) >= 0 || c >= 0x2e80) return 1;
            return Character.isUpperCase(c) ? .8 : .57;
        }).sum();
    }
}
