package org.scoreengraver;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.TabStyle.Minim;

/** Dots and half-note strokes on tablature. Shorter notes continue to the beam planner. */
final class TabRhythm {
    private TabRhythm() {}

    record Attack(Score.Event note, double x, double high, double low, List<StemAttachment> attachments) {}

    // BeamPlan already validates the two written attacks, including native
    // implicit and MusicXML explicit stops. A TAB pair may have no stems.
    static Set<Integer> pairs(List<Chord> chords) {
        Set<Integer> starts = null, paired = null;
        for (Chord chord : chords) {
            var mark = chord.event().style().tremolo();
            if (mark != null && mark.paired()) {
                if (starts == null) starts = new HashSet<>();
                starts.add(chord.group());
            } else if (starts != null && starts.contains(chord.group())) {
                if (paired == null) paired = new HashSet<>();
                paired.add(chord.group());
            }
        }
        return paired == null ? Set.of() : paired;
    }

    static void pair(List<Ink> ink, TabStyle tab, Attack a, Attack b, double top, double bottom) {
        int sign = tab.stemless() ? -1 : tab.direction(a.note.stem());
        boolean through = tab.stemsThrough() || tab.stemless();
        double baseA = tab.stemStart(top, bottom, a.high, a.low, sign, through);
        double baseB = tab.stemStart(top, bottom, b.high, b.low, sign, through);
        double tipA = baseA - sign * tab.reach(baseA, sign, sign > 0 ? top : bottom, through);
        double tipB = baseB - sign * tab.reach(baseB, sign, sign > 0 ? top : bottom, through);
        double delta = Math.max(-.5, Math.min(.5, ((sign > 0 ? b.high - a.high : b.low - a.low) * .5)));
        double yA = sign > 0 ? Math.min(tipA, tipB - delta) : Math.max(tipA, tipB - delta);
        double yB = yA + delta;
        TremoloLayout.tabPair(ink, a.note.style().tremolo(), a.x, yA, b.x, yB, sign);
        pairedStem(ink, tab, a, sign, top, bottom, baseA, yA);
        pairedStem(ink, tab, b, sign, top, bottom, baseB, yB);
    }

    private static void pairedStem(List<Ink> ink, TabStyle tab, Attack attack, int sign,
                                   double top, double bottom, double base, double tip) {
        Score.Event note = attack.note;
        boolean half = note.value() == 2;
        boolean stemmed = !tab.stemless() && !note.style().placement().stemless() && note.value() > 1;
        if (half && !tab.stemsThrough() && tab.minim() == Minim.SHORT) base -= sign * 1.5;
        drawDots(ink, tab, note, sign, attack.x, base, attack.high, stemmed);
        if (!stemmed || half && tab.minim() == Minim.NONE) return;
        ink.add(Line.stem(attack.x, base, tip, Chord.stemWidth(note), note));
        attach(ink, note, sign, attack.x, base, tip, attack.attachments, true, top, bottom, tab.distance());
        if (half && tab.minim() == Minim.SLASHED) slashes(ink, tab, attack.x, tip, sign, top);
    }

    static boolean draw(List<Ink> ink, TabStyle tab, Score.Event note, int sign, double x,
                        double top, double bottom, double base, double high, double low, boolean stemmed,
                        List<StemAttachment> attachments) {
        boolean half = note.value() == 2;
        if (half && !tab.stemsThrough() && tab.minim() == Minim.SHORT) base -= sign * 1.5;
        drawDots(ink, tab, note, sign, x, base, high, stemmed);
        if (!stemmed || half && tab.minim() == Minim.NONE) {
            int freeDirection = tab.stemless() || note.style().placement().stemless() ? -1 : sign;
            TremoloLayout.tabSingle(ink, note, x, freeDirection < 0 ? low : high, base,
                    freeDirection, false, false, 1);
            return true;
        }
        if (!half) return false;
        double length;
        if (tab.minim() == Minim.STANDARD) length = 1.75;
        else if (tab.minim() == Minim.SHORT && !tab.stemsThrough()) length = 1.5;
        else length = tab.reach(base, sign, sign > 0 ? top : bottom);
        double end = base - sign * length;
        ink.add(Line.stem(x, base, end, Chord.stemWidth(note), note));
        attach(ink, note, sign, x, base, end, attachments, false, top, bottom, tab.distance());
        TremoloLayout.tabSingle(ink, note, x, low, end, sign, true, false, 1);
        if (tab.minim() == Minim.SLASHED) slashes(ink, tab, x, end, sign, top);
        return true;
    }

    private static void attach(List<Ink> ink, Score.Event note, int sign, double x, double base, double tip,
                               List<StemAttachment> attachments, boolean beamed, double top, double bottom, double spacing) {
        if (attachments.isEmpty()) return;
        var stem = new Notation.Stem(x - sign * Chord.stemOffset(note), base, base, sign, 1, note,
                false, note, 0, false, null, attachments);
        StemAttachment.draw(ink, stem, tip, beamed, top, bottom - top, spacing);
    }

    private static void drawDots(List<Ink> ink, TabStyle tab, Score.Event note, int sign, double x,
                                 double base, double high, boolean stemmed) {
        boolean half = note.value() == 2;
        if (note.printedDots() > 0) {
            if (tab.minim() == Minim.STANDARD && stemmed) {
                dots(ink, note, x + .65, base - sign * 1.4, Chord.DOT_ADVANCE);
            } else if (tab.stemsThrough() && tab.minim() != Minim.STANDARD) {
                int length = note.style().head() == Notehead.CROSS ? 1 : tab.label(note.style().fret().number()).length();
                dots(ink, note, x + 1.03 + .7 * (length - 1),
                        high - (tab.onLines() ? tab.distance() / 2 : 0), .75);
            } else if (stemmed && (!half || tab.minim() == Minim.SHORT)) {
                dots(ink, note, x + .75, base - sign * .6, .65);
            }
        }
    }

    private static void slashes(List<Ink> ink, TabStyle tab, double x, double end, int sign, double top) {
        double center = end + sign * 1.5;
        if (tab.stemsThrough()) {
            double step = tab.distance() / 2;
            center = top + Math.rint((center - top) / step) * step;
        }
        for (int i = 0; i < 2; i++) {
            double y = center - .2 + i * .8;
            ink.add(new Beam(x - .6, y, x + .6, y - .8, .4, Stroke.TAB_HALF));
        }
    }

    private static void dots(List<Ink> ink, Score.Event note, double x, double y, double step) {
        for (int i = 0; i < note.printedDots(); i++)
            ink.add(new Glyph(0xe1e7, x + i * step, y, 1, note.style().colors().dot(i)));
    }
}
