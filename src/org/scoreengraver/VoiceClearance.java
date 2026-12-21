package org.scoreengraver;

import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.scoreengraver.Score.*;

/** Reserve space between simultaneous voices before final stems and beams are drawn. */
final class VoiceClearance {
    private VoiceClearance() {}

    private record Group(int beam, int segment) {}

    /** Provisional voice geometry follows the same visible beam fragments as the final renderer. */
    static final class Flags {
        private final List<TimedStaffDisplay.Run> runs;
        private final Set<CrossBeamVisibility.Attack> bridgeFlags;
        private final Map<Integer, Integer> original = new HashMap<>();
        private final Map<Group, Integer> printed;
        private final Map<Integer, Double> originalTips = new HashMap<>();
        private final Map<Group, Double> printedTips;

        Flags(Bar bar, List<Chord> chords, List<TimedStaffDisplay.Run> runs,
              Set<CrossBeamVisibility.Attack> bridgeFlags) {
            this.runs = runs;
            this.bridgeFlags = bridgeFlags;
            printed = runs.isEmpty() ? Map.of() : new HashMap<>();
            printedTips = runs.isEmpty() ? Map.of() : new HashMap<>();
            for (Chord chord : chords) {
                original.merge(chord.group(), 1, Integer::sum);
                int segment = segment(chord);
                if (segment >= 0) printed.merge(new Group(chord.group(), segment), 1, Integer::sum);
            }
            for (Chord chord : chords) {
                if (original.get(chord.group()) < 2) continue;
                Scene.Line shaft = Notation.voiceShaft(bar, chord);
                if (shaft == null) continue;
                // Keep original preview geometry for reserved hidden notation;
                // printed fragments get their own independent beam preview.
                double outer = shaft.endY() - chord.direction() * 2;
                originalTips.merge(chord.group(), outer, chord.direction() > 0 ? Math::min : Math::max);
                int segment = segment(chord);
                if (segment >= 0 && !singleton(chord))
                    printedTips.merge(new Group(chord.group(), segment), outer, chord.direction() > 0 ? Math::min : Math::max);
            }
        }

        private int segment(Chord chord) {
            return runs.isEmpty() ? -1 : StaffSections.printedRun(runs, chord.event().onset());
        }

        private boolean bridgeFlag(Chord chord) {
            return !bridgeFlags.isEmpty() && chord.event().style().bridge() != null
                    && bridgeFlags.contains(CrossBeamVisibility.Attack.of(chord.event()));
        }

        boolean singleton(Chord chord) {
            if (bridgeFlag(chord)) return true;
            int segment = segment(chord);
            return (segment < 0 ? original.get(chord.group()) : printed.get(new Group(chord.group(), segment))) == 1;
        }

        Scene.Glyph flag(Bar bar, Chord chord) {
            return singleton(chord) ? Notation.isolatedFlag(bar, chord, bridgeFlag(chord)) : null;
        }

        Scene.Line rawShaft(Bar bar, Chord chord) {
            return Notation.voiceShaft(bar, chord, bridgeFlag(chord));
        }

        Scene.Line shaft(Bar bar, Chord chord) {
            Scene.Line shaft = rawShaft(bar, chord);
            int segment = segment(chord);
            Double outer = singleton(chord) ? null : segment < 0 ? originalTips.get(chord.group())
                    : printedTips.get(new Group(chord.group(), segment));
            if (shaft == null || outer == null) return shaft;
            return new Scene.Line(shaft.x(), shaft.y(), shaft.endX(), outer, shaft.thickness(),
                    shaft.role(), shaft.stroke(), shaft.argb());
        }
    }

    static double shafts(Bar bar, Chord chord, List<Chord> chords, List<Integer> column, int count,
                         Flags flags, BitSet separate, double dx) {
        double initial = dx;
        double previous;
        Scene.Line movingStem = flags.shaft(bar, chord);
        Scene.Glyph movingFlag = flags.flag(bar, chord);
        do {
            previous = dx;
            for (int k = 0; k < count; k++) {
                int priorIndex = column.get(k);
                Chord other = chords.get(priorIndex);
                Scene.Line priorStem = flags.shaft(bar, other);
                Scene.Glyph priorFlag = flags.flag(bar, other);
                if (movingFlag != null) dx = clearFlagLedgers(bar, other, movingFlag, dx, true);
                if (priorFlag != null) dx = clearFlagLedgers(bar, chord, priorFlag, dx, false);
                if (priorStem != null && movingStem != null && other.direction() == chord.direction()
                        && Math.abs(priorStem.x() - movingStem.x() - dx) < .001
                        && Math.abs(priorStem.thickness() - movingStem.thickness()) < .001
                        && priorStem.argb() == movingStem.argb()) continue;
                if (separate.get(priorIndex)) dx = VoiceMarks.clearSplitSigns(bar, other, chord, movingFlag, dx);
                if (priorStem != null) dx = clearHeadsFromStem(bar, chord, priorStem, dx, true);
                if (movingStem != null) dx = clearHeadsFromStem(bar, other, movingStem, dx, false);

                if (priorFlag != null && movingStem != null) dx = clearShaftFromFlag(priorFlag, movingStem, dx);

                if (priorFlag != null && movingFlag != null && movingFlag.y() - movingFlag.reach(-1) < priorFlag.y() + priorFlag.reach(1)
                        && movingFlag.y() + movingFlag.reach(1) > priorFlag.y() - priorFlag.reach(-1)
                        && movingFlag.x() + dx < flagRight(priorFlag) && flagRight(movingFlag) + dx > priorFlag.x())
                    dx = flagRight(priorFlag) + .08 - movingFlag.x();
                if (dx > initial) {
                    dx = clearDisplacedHeads(bar, chord, other, dx);
                    if (movingFlag != null) {
                        dx = clearPriorHeads(bar, other, movingFlag, dx);
                        if (priorStem != null) dx = clearPriorShaft(bar, other, chord, movingFlag, flags, dx);
                    }
                }
            }
        } while (dx > previous);
        return dx;
    }

    private static double clearFlagLedgers(Bar bar, Chord chord, Scene.Glyph flag, double dx, boolean flagMoves) {
        if ((flag.code() & 1) != 0) return dx;
        double spacing = bar.ruleSpacing();
        double top = flag.y() - flag.reach(-1), bottom = flag.y() + flag.reach(1);
        double flagEnd = flagRight(flag);
        double chordY = chord.event().style().placement().chord().y();
        double extension = SystemLayout.StaffLines.DEFAULT.extension();
        for (Chord.Head head : chord.heads()) {
            Event note = bar.events().get(head.index());
            if (!note.visible() || !note.printedLedger()) continue;
            double x = chord.origin(0) + head.offset() + note.style().placement().headX();
            double reach = (Chord.STANDARD_RADIUS + extension + Chord.extraRadius(note)) * note.headScale();
            double left = x - reach, right = x + reach;
            if (flagMoves ? flag.x() + dx >= right || flagEnd + dx <= left
                    : flag.x() >= right + dx || flagEnd <= left + dx) continue;
            double start, end;
            double inset = bar.ruleInsetAt(note.onset()), lower = bar.firstLowerLedgerAt(note.onset());
            if (head.y() <= inset - spacing) {
                start = inset - Math.floor((inset - head.y()) / spacing) * spacing;
                end = inset - spacing;
            } else if (head.y() >= lower) {
                start = lower;
                end = start + Math.floor((head.y() - start) / spacing) * spacing;
            } else continue;
            for (double ledger = start; ledger <= end + 1e-8; ledger += spacing) {
                if (ledger + chordY > bottom || ledger + chordY < top) continue;
                dx = Math.max(dx, flagMoves ? right + .08 - flag.x() : flagEnd + .08 - left);
                break;
            }
        }
        return dx;
    }

    private static double clearDisplacedHeads(Bar bar, Chord moving, Chord prior, double dx) {
        for (Chord.Head head : moving.heads()) {
            Event note = bar.events().get(head.index());
            if (!note.visible()) continue;
            double x = moving.origin(0) + head.offset() + note.style().placement().headX();
            double y = head.y() + note.style().placement().headY() + moving.event().style().placement().chord().y();
            int code = note.style().head().glyph(note.headValue(), moving.direction());
            double scale = note.headScale() * Notehead.opticalScaleForGlyph(code);
            double radius = note.inkHeadRadius() * note.headScale();
            for (Chord.Head previous : prior.heads()) {
                Event other = bar.events().get(previous.index());
                if (!other.visible()) continue;
                double px = prior.origin(0) + previous.offset() + other.style().placement().headX();
                double py = previous.y() + other.style().placement().headY() + prior.event().style().placement().chord().y();
                if (Math.abs(x + dx - px) < .001) continue;
                int fixedCode = other.style().head().glyph(other.headValue(), prior.direction());
                double fixedScale = other.headScale() * Notehead.opticalScaleForGlyph(fixedCode);
                double otherRadius = other.inkHeadRadius() * other.headScale();
                if (y - Notehead.verticalReach(code, -1) * scale >= py + Notehead.verticalReach(fixedCode, 1) * fixedScale
                        || y + Notehead.verticalReach(code, 1) * scale <= py - Notehead.verticalReach(fixedCode, -1) * fixedScale) continue;
                if (x + dx - radius < px + otherRadius && x + dx + radius > px - otherRadius)
                    dx = px + otherRadius + radius + .08 - x;
            }
        }
        return dx;
    }

    private static double clearHeadsFromStem(Bar bar, Chord chord, Scene.Line stem, double dx, boolean movingHeads) {
        double top = Math.min(stem.y(), stem.endY()), bottom = Math.max(stem.y(), stem.endY());
        double left = stem.x() - stem.thickness() / 2, right = stem.x() + stem.thickness() / 2;
        for (Chord.Head head : chord.heads()) {
            Event note = bar.events().get(head.index());
            if (!note.visible()) continue;
            var placement = note.style().placement();
            double y = head.y() + placement.headY() + chord.event().style().placement().chord().y();
            double half = .55 * note.headScale();
            if (y + half <= top || y - half >= bottom) continue;
            double x = chord.origin(0) + head.offset() + placement.headX();
            double radius = note.inkHeadRadius() * note.headScale();
            if (movingHeads) {
                if (x + dx - radius < right && x + dx + radius > left) dx = right + radius + .08 - x;
            } else if (left + dx < x + radius && right + dx > x - radius) dx = x + radius + .08 - left;
        }
        return dx;
    }

    private static double clearShaftFromFlag(Scene.Glyph flag, Scene.Line stem, double dx) {
        double top = Math.min(stem.y(), stem.endY());
        double bottom = Math.max(stem.y(), stem.endY());
        double half = stem.thickness() / 2;
        if (top < flag.y() + flag.reach(1) && bottom > flag.y() - flag.reach(-1)
                && stem.x() + dx + half > flag.x() && stem.x() + dx - half < flagRight(flag))
            return flagRight(flag) + half + .08 - stem.x();
        return dx;
    }

    static double clearPriorHeads(Bar bar, Chord chord, Scene.Glyph flag, double dx) {
        for (Chord.Head head : chord.heads()) {
            Event note = bar.events().get(head.index());
            if (!note.visible()) continue;
            var placement = note.style().placement();
            double y = head.y() + placement.headY() + chord.event().style().placement().chord().y();
            if (!flagOverlap(flag, y, .55 * note.headScale())) continue;
            double x = chord.origin(0) + head.offset() + placement.headX();
            double radius = note.inkHeadRadius() * note.headScale();
            if (flag.x() + dx < x + radius && flagRight(flag) + dx > x - radius)
                dx = x + radius + .08 - flag.x();
        }
        return dx;
    }

    static double clearPriorShaft(Bar bar, Chord other, Chord moving, Scene.Glyph flag, Flags flags, double dx) {
        Scene.Line shaft = flags.rawShaft(bar, other);
        if (shaft == null) return dx;
        double movingAxis = flag.x() + Chord.stemWidth(moving.stemNote(bar)) * moving.size() / 2 + dx;
        if (other.direction() == moving.direction() && Math.abs(shaft.x() - movingAxis) < .001) return dx;
        double left = shaft.x() - shaft.thickness() / 2, right = shaft.x() + shaft.thickness() / 2;
        double top = Math.min(shaft.y(), shaft.endY()), bottom = Math.max(shaft.y(), shaft.endY());
        if (bottom > flag.y() - flag.reach(-1) && top < flag.y() + flag.reach(1)
                && flag.x() + dx < right && flagRight(flag) + dx > left) dx = right + .08 - flag.x();
        for (Chord.Head head : moving.heads()) {
            Event note = bar.events().get(head.index());
            if (!note.visible()) continue;
            var placement = note.style().placement();
            double y = head.y() + placement.headY() + moving.event().style().placement().chord().y();
            if (y + .55 * note.headScale() <= top || y - .55 * note.headScale() >= bottom) continue;
            double x = moving.origin(0) + head.offset() + placement.headX();
            double radius = note.inkHeadRadius() * note.headScale();
            if (x + dx - radius < right && x + dx + radius > left) dx = right + radius + .08 - x;
        }
        return dx;
    }

    static boolean flagOverlap(Scene.Glyph flag, double y, double radius) {
        return y + radius > flag.y() - flag.reach(-1) && y - radius < flag.y() + flag.reach(1);
    }

    static double flagRight(Scene.Glyph flag) {
        double width = (flag.code() & 1) == 0 ? Chord.FLAG_WIDTH : 1.224;
        return flag.x() + width * flag.scale();
    }

}
