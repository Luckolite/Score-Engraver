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
    record PlacedAttack(Attack attack, StaffCoordinates coordinates, double bottom) {}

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
        double delta = a.note.style().tremolo().appearance().nativeGeometry() ? 0
                : Math.max(-.5, Math.min(.5, ((sign > 0 ? b.high - a.high : b.low - a.low) * .5)));
        double yA = sign > 0 ? Math.min(tipA, tipB - delta) : Math.max(tipA, tipB - delta);
        double yB = yA + delta;
        TremoloLayout.tabPair(ink, a.note, b.note, tab, a.x, yA, b.x, yB, sign);
        pairedStem(ink, tab, a, sign, top, bottom, baseA, yA);
        pairedStem(ink, tab, b, sign, top, bottom, baseB, yB);
    }

    /** A TAB tremolo joins both physical stems even when the two attacks have different staff sizes. */
    static void pairScaled(List<Ink> ink, TabStyle tab, PlacedAttack first, PlacedAttack last, double top) {
        Attack a = first.attack(), b = last.attack();
        StaffCoordinates ca = first.coordinates(), cb = last.coordinates();
        if (ca.factor() == 1 && cb.factor() == 1 && first.bottom() == last.bottom()) {
            pair(ink, tab, a, b, top, first.bottom());
            return;
        }
        int sign = tab.stemless() ? -1 : tab.direction(a.note.stem());
        boolean through = tab.stemsThrough() || tab.stemless();
        double baseA = tab.stemStart(top, first.bottom(), a.high, a.low, sign, through);
        double baseB = tab.stemStart(top, last.bottom(), b.high, b.low, sign, through);
        double tipA = ca.y(baseA - sign * tab.reach(baseA, sign, sign > 0 ? top : first.bottom(), through));
        double tipB = cb.y(baseB - sign * tab.reach(baseB, sign, sign > 0 ? top : last.bottom(), through));
        double difference = sign > 0 ? cb.y(b.high) - ca.y(a.high) : cb.y(b.low) - ca.y(a.low);
        double limit = .5 * Math.max(ca.factor(), cb.factor());
        double delta = a.note.style().tremolo().appearance().nativeGeometry() ? 0
                : Math.max(-limit, Math.min(limit, difference * .5));
        double yA = sign > 0 ? Math.min(tipA, tipB - delta) : Math.max(tipA, tipB - delta);
        double yB = yA + delta;
        TremoloLayout.tabPair(ink, a.note, b.note, tab, ca.x(a.x), yA, cb.x(b.x), yB, sign,
                ca.factor(), cb.factor());
        scaledPairedStem(ink, tab, first, sign, top, baseA, yA);
        scaledPairedStem(ink, tab, last, sign, top, baseB, yB);
    }

    private static void scaledPairedStem(List<Ink> ink, TabStyle tab, PlacedAttack placed, int sign,
                                         double top, double localBase, double tip) {
        var coordinates = placed.coordinates();
        double localTip = top + (tip - top) / coordinates.factor();
        var local = new java.util.ArrayList<Ink>();
        pairedStem(local, tab, placed.attack(), sign, top, placed.bottom(), localBase, localTip);
        for (Ink item : local) ink.add(coordinates.ink(item));
    }

    private static void pairedStem(List<Ink> ink, TabStyle tab, Attack attack, int sign,
                                   double top, double bottom, double base, double tip) {
        Score.Event note = attack.note;
        boolean half = note.value() == 2;
        boolean stemmed = !tab.stemless() && !note.style().placement().stemless() && note.value() > 1;
        if (half && !tab.stemsThrough() && tab.minim() == Minim.SHORT) base -= sign * 1.5;
        drawDots(ink, tab, note, sign, attack.x, base, attack.high, stemmed, false);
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
        if (!deferred(tab, note, stemmed)) drawDots(ink, tab, note, sign, x, base, high, stemmed, false);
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

    private static boolean deferred(TabStyle tab, Score.Event note, boolean stemmed) {
        return stemmed && !tab.stemsThrough() && tab.minim() != Minim.STANDARD
                && DotStyle.of(note).authored() && note.value() >= 8 && note.printedDots() > 0;
    }

    static void deferredDots(List<Ink> ink, TabStyle tab, Notation.Stem stem, boolean freeFlag) {
        if (deferred(tab, stem.note(), true))
            drawDots(ink, tab, stem.note(), stem.direction(), stem.axis(), stem.base(), stem.high(), true, freeFlag,
                    stem.staffScale());
    }

    static double beamLength(Score.Bar bar, Notation.Stem stem, double top, double beamSize,
                             int levels, BeamShape shape, boolean beamed) {
        double scale = stem.staffScale();
        int sign = stem.direction();
        double localEdge = sign > 0 ? top : top + bar.heightAt(stem.note().onset());
        double localHead = top + (stem.edge(sign) - top) / scale;
        double reach = bar.tabStyle().reach(localHead, sign, localEdge) * scale;
        double beamReach = shape.wide() || shape.expanded() ? 1.85 * scale + shape.depth(levels, beamSize)
                : (2.35 + .75 * (levels - 1)) * scale;
        return Math.max(Math.max(reach, beamReach), TremoloLayout.tabMinimum(stem.note(), beamed) * scale);
    }

    private static double outsideDotX(Score.Event note, int direction, boolean freeFlag) {
        if (!freeFlag) return .75;
        // Exact Bravura flag ink widths at the shaft, including the down-stem flag's longer curl.
        int flag = Integer.numberOfTrailingZeros(note.value()) - 3;
        double width = direction > 0 ? switch (flag) {
            case 0 -> 1.056;
            case 1 -> 1.116;
            case 2, 3, 4 -> 1.044;
            case 5 -> 1.056;
            default -> 1.06;
        } : switch (flag) {
            case 0 -> 1.224;
            case 1 -> 1.164;
            case 2, 3, 4 -> 1.092;
            case 5 -> 1.196;
            case 6 -> 1.2;
            default -> 1.204;
        };
        return Math.max(.75, width - Chord.stemWidth(note) / 2 + DotStyle.of(note).gap());
    }

    private static double fretDotX(TabStyle tab, Score.Event note) {
        int length = note.style().head() == Notehead.CROSS ? 1 : tab.label(note.style().fret().number()).length();
        return 1.03 + .7 * (length - 1);
    }

    private static void drawDots(List<Ink> ink, TabStyle tab, Score.Event note, int sign, double x,
                                 double base, double high, boolean stemmed, boolean freeFlag) {
        drawDots(ink, tab, note, sign, x, base, high, stemmed, freeFlag, 1);
    }

    private static void drawDots(List<Ink> ink, TabStyle tab, Score.Event note, int sign, double x,
                                 double base, double high, boolean stemmed, boolean freeFlag, double scale) {
        boolean half = note.value() == 2;
        DotStyle style = DotStyle.of(note);
        if (note.printedDots() > 0) {
            if (tab.minim() == Minim.STANDARD && stemmed) {
                dots(ink, note, x + .65 * scale, base - sign * 1.4 * scale, Chord.DOT_ADVANCE * scale, scale);
            } else if (tab.stemsThrough() && tab.minim() != Minim.STANDARD) {
                dots(ink, note, x + fretDotX(tab, note) * scale,
                        high - (tab.onLines() ? tab.distance() / 2 * scale : 0), .75 * scale, style.magnification() * scale);
            } else if (stemmed && (!half || tab.minim() == Minim.SHORT)) {
                dots(ink, note, x + outsideDotX(note, sign, freeFlag) * scale, base - sign * .6 * scale,
                        (style.authored() ? style.advance() : .65) * scale, scale);
            }
        }
    }

    static void reserveDots(TabStyle tab, List<Chord> chords) {
        if (chords.isEmpty() || !DotStyle.of(chords.get(0).event()).authored() || tab.minim() == Minim.STANDARD) return;
        var counts = new java.util.HashMap<Integer, Integer>();
        for (Chord chord : chords) counts.merge(chord.group(), 1, Integer::sum);
        for (int i = 0; i < chords.size(); i++) {
            Chord chord = chords.get(i);
            Score.Event note = chord.event();
            if (note.step() == null || !note.visible() || note.printedDots() == 0) continue;
            DotStyle style = DotStyle.of(note);
            double reach;
            if (tab.stemsThrough()) reach = fretDotX(tab, note) + .75 * (note.printedDots() - 1)
                    + .4 * style.magnification();
            else {
                if (tab.stemless() || note.style().placement().stemless() || note.value() == 1
                        || note.value() == 2 && tab.minim() != Minim.SHORT) continue;
                boolean free = note.value() >= 8 && counts.get(chord.group()) == 1;
                reach = outsideDotX(note, tab.direction(note.stem()), free) + style.advance() * (note.printedDots() - 1) + .4;
            }
            double after = reach - Chord.STANDARD_RADIUS;
            if (after > chord.after()) chords.set(i, chord.withMarks(chord.heads(), chord.before(), after));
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

    private static void dots(List<Ink> ink, Score.Event note, double x, double y, double step, double scale) {
        for (int i = 0; i < note.printedDots(); i++)
            ink.add(new Glyph(0xe1e7, x + i * step, y, scale, note.style().colors().dot(i)));
    }
}
