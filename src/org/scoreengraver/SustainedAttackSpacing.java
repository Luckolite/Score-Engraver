package org.scoreengraver;

import java.util.List;
import java.util.function.DoubleUnaryOperator;
import static org.scoreengraver.Score.*;

/** Natural spacing of an isolated, sustained pitched attack in a measure. */
final class SustainedAttackSpacing {
    private SustainedAttackSpacing() {}

    static double width(List<List<Chord>> staves, Time duration, int beatUnit, double staffScale,
                        double opening, double stretch, DoubleUnaryOperator pulse) {
        if (staffScale < .5 || staffScale > 1.5) return 0;
        double widest = 0;
        // Each written dot contributes the duration of its own subdivision. A note
        // filling the measure also needs clearance for the printed dot group.
        for (var chords : staves) for (Chord chord : chords) {
            Event note = chord.event();
            if (!ordinary(chord, duration)) return 0;
            double base = 4.0 * note.style().writtenType().wholeNotes() / note.value();
            int dots = note.dots();
            int unit = note.value() * (1 << dots) / note.style().writtenType().wholeNotes();
            boolean subdividedLongDot = base == 4 && dots == 1 && beatUnit == 4;
            if (dots > 0 && (!DotStyle.of(note).equals(DotStyle.NATIVE) || beatUnit != unit && !subdividedLongDot
                    || staffScale != 1 && (base > 2 || dots > 1))) return 0;
            double leading = accidentalOpening(note, staffScale, opening);
            if (leading < 0) return 0;
            double physicalOpening = leading;
            // Enlarged ordinary heads reduce the opening spring; the physical
            // note and dot floors below still grow with their printed contours.
            if (staffScale > 1 && base <= 4) leading -= .65 * staffScale * (staffScale - 1);
            double beat = pulse.applyAsDouble(base);
            double span = beat;
            if (dots > 0) {
                double half = subdividedLongDot ? 2 * pulse.applyAsDouble(1) : pulse.applyAsDouble(base / 2);
                span += half;
                if (base <= 2) span = Math.max(span, beat + (base == 1 ? .824 + 1.93 * staffScale : 2.59));
                if (dots == 2) {
                    double dotted = beat + half;
                    span = dotted + pulse.applyAsDouble(base / 4);
                    span = Math.max(span, dotted + (base == 1 ? 3.026 : base == 2 ? 2.754 : 2.59));
                }
            }
            // The wide open heads require extra horizontal clearance at the bar rule.
            double head = base == 4 ? (staffScale > 1 ? .192 : .096) : base == 8 ? .426 : 0;
            double natural = leading + span * stretch + head * staffScale;
            // Each ordinary head and printed dot group retains a physical floor
            // when the author asks for unusually dense rhythmic springs.
            natural = Math.max(natural, physicalOpening + minimumSpan(base, dots, staffScale));
            widest = Math.max(widest, natural);
        }
        return widest;
    }

    private static double minimumSpan(double base, int dots, double scale) {
        if (dots == 0) {
            if (base <= 2) return 2.05 * scale + .75;
            return (base == 4 ? 2.992 : 3.652) * scale;
        }
        if (dots == 1) {
            if (base == 1) return 4.775 * scale + .83;
            return base == 2 ? 5.44 * scale : 7.072;
        }
        return base == 1 ? 8.126 : base == 2 ? 7.694 : 8.083;
    }

    private static double accidentalOpening(Event note, double scale, double opening) {
        if (note.accidental().isEmpty()) return opening;
        Accidental sign = note.sign();
        AccidentalSpacing spacing = AccidentalSpacing.of(note);
        if (scale != 1 || !spacing.authored() || sign.magnification() != 1 || !sign.offset().equals(Offset.ZERO)
                || sign.display() != Accidental.Display.AUTO && sign.display() != Accidental.Display.PLAIN) return -1;
        // Native ink measurements for the ordinary pitch signs, in staff spaces.
        double ink = switch (sign.code()) {
            case 0xe260 -> .812;
            case 0xe261 -> .684;
            case 0xe262 -> .976;
            case 0xe263 -> 1.100;
            case 0xe264 -> 1.484;
            default -> 0;
        };
        return ink > 0 ? Math.max(opening, spacing.barGap() + ink + spacing.noteGap()) : -1;
    }

    private static boolean ordinary(Chord chord, Time duration) {
        Event note = chord.event();
        var style = note.style();
        int dots = note.dots();
        if (note.step() == null || note.grace() || !note.visible() || !note.onset().equals(Time.ZERO)
                || !note.duration().equals(duration) || note.value() > 4 || dots > 2 || dots < 0
                || style.head() != Notehead.NORMAL || style.unpitched() || style.headType() != style.writtenType()
                || style.writtenType() != HeadType.AUTO && style.writtenType() != HeadType.BREVE
                || style.writtenType() == HeadType.BREVE && dots != 0 || chord.heads().size() != 1 || note.headScale() != 1
                || note.chordScale() != 1 || !note.marks().isEmpty()
                || !style.lyrics().isEmpty() || !style.endpoints().isEmpty() || style.roll() != null
                || style.tremolo() != null || style.bend() != null || style.headLabel() != null
                || !style.parentheses().equals(HeadParentheses.NONE) || note.accidental().isEmpty() && chord.before() != 0)
            return false;
        var placement = style.placement();
        if (!placement.chord().equals(Offset.ZERO) || !placement.head().equals(Offset.ZERO)
                || !placement.stem().equals(Offset.ZERO) || placement.fixedLine() != null
                || placement.dots().stream().anyMatch(p -> !p.equals(Offset.ZERO))
                || note.printedDots() != dots) return false;
        int denominator = 1 << dots;
        return duration.equals(new Time(4L * style.writtenType().wholeNotes() * (2 * denominator - 1),
                note.value() * denominator));
    }

}
