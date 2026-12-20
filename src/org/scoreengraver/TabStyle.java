package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Native tablature presentation. String and fret numbers retain their musical meaning. */
public record TabStyle(double distance, boolean reversed, boolean onLines, boolean linesThrough,
                       boolean numbers, boolean showRests) {
    public static final TabStyle STANDARD = new TabStyle(1.5, false, true, false, true, true);
    private static final String FRETS = "abcdefghijklmnopqrstuvwxyz";

    public TabStyle {
        if (!Double.isFinite(distance) || distance <= 0)
            throw new IllegalArgumentException("Invalid tablature line distance");
    }

    static TabStyle nativeScore(Element type) {
        return new TabStyle(decimal(type, "lineDistance", STANDARD.distance), number(type, "upsideDown", 0) != 0,
                number(type, "onLines", 1) != 0, number(type, "linesThrough", 0) != 0,
                number(type, "useNumbers", 1) != 0, number(type, "showRests", 1) != 0);
    }

    double position(int string, int lines) {
        int row = reversed ? lines - string : string - 1;
        return (onLines ? row : row - .5) * distance;
    }

    String label(int fret) {
        return !numbers && fret >= 0 && fret < FRETS.length()
                ? Character.toString(FRETS.charAt(fret)) : Integer.toString(fret);
    }
}
