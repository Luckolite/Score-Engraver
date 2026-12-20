package org.scoreengraver;

import java.util.Objects;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Tonal key and the notation requested when entering it. */
public record KeySignature(int fifths, Naturals naturals, Integer cancelled) {
    public enum Naturals { DEFAULT, BEFORE, AFTER, BEFORE_BARLINE }

    public KeySignature(int fifths) { this(fifths, Naturals.DEFAULT, null); }

    public KeySignature {
        Objects.requireNonNull(naturals);
        if (fifths < -7 || fifths > 7 || cancelled != null && (cancelled < -7 || cancelled > 7))
            throw new IllegalArgumentException("Unsupported key signature");
    }

    static KeySignature nativeScore(int fifths, int style) {
        var mode = switch (style) {
            case 1 -> Naturals.BEFORE;
            case 2 -> Naturals.AFTER;
            default -> Naturals.DEFAULT;
        };
        return new KeySignature(fifths, mode, null);
    }

    static KeySignature musicXml(Element key) {
        int fifths = number(key, "fifths", 0);
        for (Element cancel : children(key, "cancel")) {
            var mode = switch (cancel.getAttribute("location")) {
                case "right" -> Naturals.AFTER;
                case "before-barline" -> Naturals.BEFORE_BARLINE;
                default -> Naturals.BEFORE;
            };
            return new KeySignature(fifths, mode, Integer.parseInt(cancel.getTextContent().strip()));
        }
        return new KeySignature(fifths);
    }

    int cancellationCount(int previous) {
        if (fifths == previous || naturals == Naturals.DEFAULT && fifths != 0) return 0;
        int old = cancelled == null ? previous : cancelled;
        return old * fifths <= 0 ? Math.abs(old) : Math.max(0, Math.abs(old) - Math.abs(fifths));
    }

    boolean trailing(int previous) {
        // Native changes between flats and sharps always cancel the old key first.
        return naturals == Naturals.AFTER && (cancelled != null || previous * fifths > 0);
    }
}
