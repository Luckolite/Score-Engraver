package org.scoreengraver;

import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Native tablature presentation. String and fret numbers retain their musical meaning. */
public record TabStyle(double distance, boolean reversed, boolean onLines, boolean linesThrough,
                       boolean numbers, boolean showRests, boolean stemsDown,
                       boolean stemsThrough, boolean stemless) {
    public TabStyle(double distance, boolean reversed, boolean onLines, boolean linesThrough,
                    boolean numbers, boolean showRests) {
        this(distance, reversed, onLines, linesThrough, numbers, showRests, true, false, false);
    }

    public static final TabStyle STANDARD = new TabStyle(1.5, false, true, false, true, true);
    private static final String FRETS = "abcdefghijklmnopqrstuvwxyz";

    public TabStyle {
        if (!Double.isFinite(distance) || distance <= 0)
            throw new IllegalArgumentException("Invalid tablature line distance");
    }

    static TabStyle nativeScore(Element type) {
        return new TabStyle(decimal(type, "lineDistance", STANDARD.distance), number(type, "upsideDown", 0) != 0,
                number(type, "onLines", 1) != 0, number(type, "linesThrough", 0) != 0,
                number(type, "useNumbers", 1) != 0, number(type, "showRests", 0) != 0,
                number(type, "stemsDown", 1) != 0, number(type, "stemsThrough", 1) != 0,
                number(type, "stemless", 0) != 0);
    }

    int direction() { return stemsDown ? -1 : 1; }

    double stemStart(double top, double bottom, double high, double low) {
        double edge = stemsDown ? bottom : top;
        if (!stemsThrough) return edge - direction();
        // Stop short of the fret label, including on chords with several strings.
        return (stemsDown ? low : high) - direction() * (onLines ? 1.05 : .6);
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
