package org.scoreengraver;

import java.util.BitSet;
import java.util.List;
import java.util.Map;
import static org.scoreengraver.Score.*;

/** Keep displaced voices clear of neighboring isolated flag and stem ink. */
final class VoiceClearance {
    private VoiceClearance() {}

    static double shafts(Bar bar, Chord chord, List<Chord> chords, List<Integer> column, int count,
                         Map<Integer, Integer> members, BitSet separate, double dx) {
        double initial = dx;
        double previous;
        Scene.Line movingStem = members.get(chord.group()) == 1 ? Notation.isolatedShaft(bar, chord) : null;
        Scene.Glyph movingFlag = members.get(chord.group()) == 1 ? Notation.isolatedFlag(bar, chord) : null;
        do {
            previous = dx;
            for (int k = 0; k < count; k++) {
                int priorIndex = column.get(k);
                Chord other = chords.get(priorIndex);
                Scene.Line priorStem = members.get(other.group()) == 1 ? Notation.isolatedShaft(bar, other) : null;
                if (priorStem != null && movingStem != null && other.direction() == chord.direction()
                        && Math.abs(priorStem.x() - movingStem.x() - dx) < .001) continue;
                if (separate.get(priorIndex)) dx = VoiceMarks.clearSplitSigns(bar, other, chord, movingFlag, dx);
                if (priorStem != null) dx = clearHeadsFromStem(bar, chord, priorStem, dx, true);
                if (movingStem != null) dx = clearHeadsFromStem(bar, other, movingStem, dx, false);
                Scene.Glyph priorFlag = members.get(other.group()) == 1 ? Notation.isolatedFlag(bar, other) : null;
                if (priorFlag != null) {
                    Scene.Line shaft = movingStem == null ? Notation.isolatedShaft(bar, chord) : movingStem;
                    if (shaft != null) dx = clearShaftFromFlag(priorFlag, shaft, dx);
                }
                if (priorFlag != null && movingFlag != null && movingFlag.y() - movingFlag.reach(-1) < priorFlag.y() + priorFlag.reach(1)
                        && movingFlag.y() + movingFlag.reach(1) > priorFlag.y() - priorFlag.reach(-1)
                        && movingFlag.x() + dx < flagRight(priorFlag) && flagRight(movingFlag) + dx > priorFlag.x())
                    dx = flagRight(priorFlag) + .08 - movingFlag.x();
                if (dx > initial) {
                    dx = clearDisplacedHeads(bar, chord, other, dx);
                    if (movingFlag != null) {
                        dx = clearPriorHeads(bar, other, movingFlag, dx);
                        if (priorStem != null) dx = clearPriorShaft(bar, other, chord, movingFlag, dx);
                    }
                }
            }
        } while (dx > previous);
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

    static double clearPriorShaft(Bar bar, Chord other, Chord moving, Scene.Glyph flag, double dx) {
        Scene.Line shaft = Notation.isolatedShaft(bar, other);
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
