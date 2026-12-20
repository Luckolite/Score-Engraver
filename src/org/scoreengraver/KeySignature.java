package org.scoreengraver;

import java.util.List;
import java.util.Objects;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Tonal key and the notation requested when entering it. */
public record KeySignature(int fifths, Naturals naturals, Integer cancelled, List<KeyStep> steps, boolean hidden) {
    public enum Naturals { DEFAULT, BEFORE, AFTER, BEFORE_BARLINE }

    public KeySignature(int fifths) { this(fifths, Naturals.DEFAULT, null); }

    public KeySignature(int fifths, Naturals naturals, Integer cancelled) {
        this(fifths, naturals, cancelled, List.of());
    }

    public KeySignature(int fifths, Naturals naturals, Integer cancelled, List<KeyStep> steps) {
        this(fifths, naturals, cancelled, steps, false);
    }

    // Visibility and cancellation policy do not reset accidental state.
    boolean sameKey(KeySignature other) {
        return this == other || other != null && fifths == other.fifths && steps.equals(other.steps);
    }

    public KeySignature {
        steps = List.copyOf(steps);
        Objects.requireNonNull(naturals);
        if (fifths < -7 || fifths > 7 || cancelled != null && (cancelled < -7 || cancelled > 7))
            throw new IllegalArgumentException("Unsupported key signature");
    }

    static KeySignature nativeScore(int fifths, int style) {
        return nativeScore(fifths, style, null);
    }

    static KeySignature nativeScore(int fifths, int style, Element item) {
        var mode = switch (style) {
            case 1 -> Naturals.BEFORE;
            case 2 -> Naturals.AFTER;
            default -> Naturals.DEFAULT;
        };
        boolean hidden = item != null && "0".equals(text(item, "visible"));
        if (item != null && has(item, "CustDef"))
            return new KeySignature(0, mode, null, KeyStep.nativeScore(item, fifths), hidden);
        return new KeySignature(fifths, mode, null, List.of(), hidden);
    }

    static KeySignature musicXml(Element key) {
        boolean hidden = "no".equals(key.getAttribute("print-object"));
        if (has(key, "key-step")) return new KeySignature(0, Naturals.DEFAULT, null, KeyStep.musicXml(key), hidden);
        int fifths = number(key, "fifths", 0);
        for (Element cancel : children(key, "cancel")) {
            var mode = switch (cancel.getAttribute("location")) {
                case "right" -> Naturals.AFTER;
                case "before-barline" -> Naturals.BEFORE_BARLINE;
                default -> Naturals.BEFORE;
            };
            return new KeySignature(fifths, mode, Integer.parseInt(cancel.getTextContent().strip()), List.of(), hidden);
        }
        return new KeySignature(fifths, Naturals.DEFAULT, null, List.of(), hidden);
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
