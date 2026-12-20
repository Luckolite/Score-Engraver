package org.scoreengraver;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Tonal key and the notation requested when entering it. */
public record KeySignature(int fifths, Naturals naturals, Integer cancelled, List<KeyStep> steps, boolean hidden,
                           List<Octave> octaves, Spacing spacing) {
    public KeySignature(int fifths, Naturals naturals, Integer cancelled, List<KeyStep> steps, boolean hidden,
                        List<Octave> octaves) {
        this(fifths, naturals, cancelled, steps, hidden, octaves, Spacing.DEFAULT);
    }

    public record Spacing(double accidental, double natural, boolean legacy, SystemLayout.StaffLines lines) {
        public Spacing(double accidental, double natural, boolean legacy) {
            this(accidental, natural, legacy, SystemLayout.StaffLines.DEFAULT);
        }
        static Spacing musicXml(SystemLayout.StaffLines lines) {
            return lines.equals(SystemLayout.StaffLines.DEFAULT) ? DEFAULT : new Spacing(DEFAULT.accidental, DEFAULT.natural, false, lines);
        }
        public Spacing(double accidental, double natural) { this(accidental, natural, false); }
        static final Spacing DEFAULT = new Spacing(.3, .4);

        public Spacing {
            Objects.requireNonNull(lines);
            if (!(accidental >= 0 && natural >= 0 && Double.isFinite(accidental + natural)))
                throw new IllegalArgumentException("Invalid key spacing");
        }

        static Spacing nativeScore(Element root, boolean legacy, SystemLayout.StaffLines lines) {
            for (var style : children(root, "Style")) {
                double a = decimal(style, "keysigAccidentalDistance", DEFAULT.accidental);
                double n = decimal(style, "keysigNaturalDistance", DEFAULT.natural);
                if (a >= 0 && n >= 0 && Double.isFinite(a + n)) return new Spacing(a, n, legacy, lines);
            }
            return new Spacing(DEFAULT.accidental, DEFAULT.natural, legacy, lines);
        }

        double adjustment() { return accidental - DEFAULT.accidental; }

        // Older scores use wider flats. The gap between signs is independent
        // of that advance and still follows the authored style.
        double advance(boolean sharp) {
            double base = legacy ? (sharp ? 1.11 : 1.20) : (sharp ? 1.10 : 1.11);
            return base + adjustment();
        }

        double meterDistance(boolean sharp, Score.MeterSymbol symbol) {
            if (legacy) return sharp ? 2 : 1.89;
            double gap = sharp ? 1.92 : 1.76;
            return symbol == Score.MeterSymbol.COMMON || symbol == Score.MeterSymbol.CUT ? gap + .055 : gap;
        }
    }

    /** One-based position in the current or cancelling signature, in printed order. */
    public record Octave(int number, int octave, boolean cancel) {
        public Octave {
            if (number < 1 || octave < 0 || octave > 9) throw new IllegalArgumentException("Invalid key octave");
        }
    }

    public enum Naturals { DEFAULT, BEFORE, AFTER, BEFORE_BARLINE }

    public KeySignature(int fifths) { this(fifths, Naturals.DEFAULT, null); }

    public KeySignature(int fifths, Naturals naturals, Integer cancelled) {
        this(fifths, naturals, cancelled, List.of());
    }

    public KeySignature(int fifths, Naturals naturals, Integer cancelled, List<KeyStep> steps) {
        this(fifths, naturals, cancelled, steps, false);
    }

    public KeySignature(int fifths, Naturals naturals, Integer cancelled, List<KeyStep> steps, boolean hidden) {
        this(fifths, naturals, cancelled, steps, hidden, List.of());
    }

    Integer octave(int number, boolean cancel) {
        for (Octave position : octaves)
            if (position.number == number && position.cancel == cancel) return position.octave;
        return null;
    }

    // Visibility and cancellation policy do not reset accidental state.
    boolean sameKey(KeySignature other) {
        return this == other || other != null && fifths == other.fifths && steps.equals(other.steps);
    }

    public KeySignature {
        steps = List.copyOf(steps);
        octaves = List.copyOf(octaves);
        Objects.requireNonNull(naturals);
        Objects.requireNonNull(spacing);
        if (fifths < -7 || fifths > 7 || cancelled != null && (cancelled < -7 || cancelled > 7))
            throw new IllegalArgumentException("Unsupported key signature");
    }

    static KeySignature nativeScore(int fifths, int style) {
        return nativeScore(fifths, style, null);
    }

    static KeySignature nativeScore(int fifths, int style, Element item) {
        return nativeScore(fifths, style, item, Spacing.DEFAULT);
    }

    static KeySignature nativeScore(int fifths, int style, Element item, Spacing spacing) {
        var mode = switch (style) {
            case 1 -> Naturals.BEFORE;
            case 2 -> Naturals.AFTER;
            default -> Naturals.DEFAULT;
        };
        boolean hidden = item != null && "0".equals(text(item, "visible"));
        if (item != null && has(item, "CustDef"))
            return new KeySignature(0, mode, null, KeyStep.nativeScore(item, fifths), hidden, List.of(), spacing);
        return new KeySignature(fifths, mode, null, List.of(), hidden, List.of(), spacing);
    }

    static KeySignature musicXml(Element key, Spacing spacing) {
        boolean hidden = "no".equals(key.getAttribute("print-object"));
        if (has(key, "key-step")) return new KeySignature(0, Naturals.DEFAULT, null, KeyStep.musicXml(key), hidden, List.of(), spacing);
        int fifths = number(key, "fifths", 0);
        var octaves = new ArrayList<Octave>();
        for (Element item : children(key, "key-octave"))
            octaves.add(new Octave(Integer.parseInt(item.getAttribute("number")),
                    Integer.parseInt(item.getTextContent().strip()), "yes".equals(item.getAttribute("cancel"))));
        for (Element cancel : children(key, "cancel")) {
            var mode = switch (cancel.getAttribute("location")) {
                case "right" -> Naturals.AFTER;
                case "before-barline" -> Naturals.BEFORE_BARLINE;
                default -> Naturals.BEFORE;
            };
            return new KeySignature(fifths, mode, Integer.parseInt(cancel.getTextContent().strip()),
                    List.of(), hidden, octaves, spacing);
        }
        return new KeySignature(fifths, Naturals.DEFAULT, null, List.of(), hidden, octaves, spacing);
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
