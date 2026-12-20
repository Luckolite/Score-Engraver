package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** A staff header or a compact change before the corresponding note column. */
record Signatures(Signature previous, Signature current, boolean system, double height, boolean tab) {
    static final double GAP = .5;
    // Keep a common planning width for aligned meters and courtesy changes.
    private static final double KEY_SLOT = 1.1;
    private static final int[] SHARPS = {8, 5, 9, 6, 3, 7, 4};
    private static final int[] FLATS = {4, 7, 3, 6, 2, 5, 1};

    static Signatures opening(List<Bar> bars, int index, boolean system) {
        Bar b = bars.get(index);
        Signature prior = index == 0 ? null : bars.get(index - 1).closing();
        if (system && prior != null && b.courtesy().key() && !prior.key().sameKey(b.opening().key())) {
            // Cancellation naturals already appeared at the previous line end.
            prior = new Signature(prior.clef(), b.opening().key(), prior.meter());
        }
        return new Signatures(prior, b.opening(), system, b.height(), b.tab());
    }

    static Signatures entry(List<Bar> bars, int index) {
        Bar bar = bars.get(index);
        return new Signatures(null, bar.opening(), true, bar.height(), bar.tab());
    }

    static Signatures start(Score score, int staff, int index) {
        var bars = score.staves().get(staff);
        return StaffSections.reentry(score, staff, index) ? entry(bars, index) : opening(bars, index, true);
    }

    private static Signatures preview(List<Bar> bars, int end) {
        Bar next = bars.get(end);
        Signature old = bars.get(end - 1).closing(), now = next.opening();
        Courtesy show = next.courtesy();
        Signature visible = new Signature(show.clef() ? now.clef() : old.clef(),
                show.key() ? now.key() : old.key(), show.meter() ? now.meter() : old.meter());
        return new Signatures(old, visible, false, next.height(), next.tab());
    }

    /** Shared columns on either side of a barline, including end-of-system warnings. */
    record Boundary(double before, double keys, double time, boolean doubleRule, double entry, double naturals) {
        static final Boundary EMPTY = new Boundary(0, 0, 0, false, 0, 0);

        static Boundary at(Score score, int end, boolean warning) {
            if (end == 0 || end == score.staves().get(0).size()) return EMPTY;
            double before = 0, keys = 0, time = 0, entryWidth = 0, naturals = 0;
            for (int staff = 0; staff < score.staves().size(); staff++) {
                var bars = score.staves().get(staff);
                double factor = score.systemLayout().staffSize(staff, warning ? end - 1 : end);
                if (!warning && StaffSections.reentry(score, staff, end)) {
                    entryWidth = Math.max(entryWidth, Signatures.entry(bars, end).width() * factor);
                    continue;
                }
                Signatures s = warning ? preview(bars, end) : opening(bars, end, false);
                before = Math.max(before, s.clefWidth() * factor);
                double leading = s.beforeBarline() ? KEY_SLOT * s.cancellations() : 0;
                if (leading > 0) naturals = Math.max(naturals, (leading + GAP) * factor);
                keys = Math.max(keys, (s.keyWidth() - leading) * factor);
                time = Math.max(time, s.meterWidth() * factor);
            }
            if (before + naturals + keys + time + entryWidth == 0) return EMPTY;
            boolean extra = warning && keys > 0 && !score.form().rules().containsKey(end);
            return new Boundary(before + naturals + (extra ? Barlines.DOUBLE_SPACE : 0), keys, time, extra, entryWidth, naturals);
        }

        // Only the clef is staff-local. A double rule still occupies every staff.
        double clefSpace() { return before - naturals - (doubleRule ? Barlines.DOUBLE_SPACE : 0); }

        boolean warnsClef(List<Bar> bars, int end) {
            return clefSpace() > 0 && preview(bars, end).clef();
        }

        // The meter already includes both side bearings. A terminal warning
        // needs no extra space for a following attack.
        private double warningInset() { return keys > 0 ? .8 : 0; }

        double after() {
            if (time > 0) return warningInset() + keys + time;
            return keys > 0 ? warningInset() + keys + GAP : 0;
        }

        double width() { return this == EMPTY ? 0 : before + keys + time + GAP + entry; }

        void reentry(List<Ink> ink, List<Bar> bars, int bar, double left, double top, double factor) {
            Signatures.entry(bars, bar).draw(ink, (left + before + keys + time + GAP) / factor, top);
        }

        void warning(List<Ink> ink, List<Bar> bars, int end, double right, double top, double factor) {
            if (this != EMPTY) draw(ink, preview(bars, end), right, right + before + warningInset(), top, factor);
        }

        void interior(List<Ink> ink, List<Bar> bars, int bar, double left, double closing, double top, double factor) {
            draw(ink, opening(bars, bar, false), left - closing, left + before + GAP, top, factor);
        }

        private void draw(List<Ink> ink, Signatures s, double clef, double key, double top, double factor) {
            s.drawClef(ink, clef / factor, top);
            if (s.beforeBarline()) {
                s.drawNaturals(ink, (clef + clefSpace()) / factor + GAP / 2, top);
                s.drawFifths(ink, key / factor, top);
            } else s.drawKey(ink, key / factor, top);
            s.drawMeter(ink, (key + keys) / factor, top);
        }
    }

    private boolean clef() {
        Clef clef = current.clef();
        return !clef.hidden() && (previous == null || system && clef.repeat() || !clef.equals(previous.clef()));
    }
    private boolean meter() {
        return !current.meter().hidden() && (previous == null || !current.meter().equals(previous.meter()));
    }
    private boolean key() {
        return !tab && !current.clef().percussion() && !current.key().hidden()
                && (system || previous == null || previous.key().hidden() || !current.key().sameKey(previous.key()));
    }

    private int cancellations() {
        if (previous == null || !key()) return 0;
        if (previous.key().hidden() && current.key().cancelled() == null) return 0;
        if (!current.key().steps().isEmpty()) return 0;
        if (!previous.key().steps().isEmpty() && current.key().cancelled() == null) {
            if (current.fifths() != 0) return 0;
            int count = 0;
            for (KeyStep mark : previous.key().steps()) if (mark.quarterSteps() != 0) count++;
            return count;
        }
        return current.key().cancellationCount(previous.fifths());
    }

    private boolean beforeBarline() {
        return current.key().naturals() == KeySignature.Naturals.BEFORE_BARLINE && cancellations() > 0;
    }

    private double clefWidth() { return clef() ? system ? 4.5 : 3.1 : 0; }

    double width() {
        if (!clef() && !meter() && !key()) return 0;
        return clefWidth() + keyWidth() + meterWidth() + GAP;
    }

    private static final double CLEF_TO_METER_INSET = .55;

    // A full opening meter already includes a right bearing. A later
    // change of meter keeps the wider gap to distinguish the new pulse.
    double openingSpace() {
        if (!system) return 0;
        if (meter()) {
            if (previous != null) return 0;
            if (meterWidth() > 4) return -.8;
            return -.25 - meterInset();
        }
        if (keyWidth() == 0) return 0;
        double overhang = current.fifths() > 0 ? Accidental.advance(0xe262) - Accidental.advance(0xe260) : 0;
        return GAP + overhang;
    }

    // An unaccompanied clef has more blank space on its right than a
    // key or meter. Protect the printed signs on every staff.
    double openingInset() {
        return meter() || keyWidth() > 0 ? .8 : 1.1;
    }

    private double keyWidth() {
        if (!key()) return 0;
        double width = KEY_SLOT * (cancellations() + Math.abs(current.fifths()));
        for (KeyStep mark : current.key().steps()) width += mark.width();
        return width;
    }
    private double meterWidth() {
        return meter() ? MeterLayout.width(current.meter()) : 0;
    }

    void draw(List<Ink> ink, double left, double top) {
        drawClef(ink, left, top);
        double x = left + clefWidth();
        drawKey(ink, x, top);
        drawMeter(ink, x + keyWidth(), top);
    }

    private void drawClef(List<Ink> ink, double left, double top) {
        Clef c = current.clef();
        if (clef()) {
            double y = tab ? top + height / 2 : top + 5 - c.line();
            ink.add(new Glyph(c.glyph(), left + (system ? .8 : .35), y, system ? 1 : .75));
        }
    }

    private void drawKey(List<Ink> ink, double x, double top) {
        if (!key()) return;
        // Use the spare bearing after a full clef, leaving inline changes
        // and warnings aligned with their barline columns.
        if (system) x -= .16;
        if (previous != null && current.key().trailing(previous.fifths())) {
            drawNaturals(ink, drawFifths(ink, x, top), top);
        } else {
            drawFifths(ink, drawNaturals(ink, x, top), top);
        }
    }

    private double drawNaturals(List<Ink> ink, double x, double top) {
        int count = cancellations();
        if (count == 0) return x;
        Integer explicit = current.key().cancelled();
        if (explicit == null && !previous.key().steps().isEmpty()) {
            for (KeyStep mark : previous.key().steps()) {
                if (mark.quarterSteps() == 0) continue;
                drawMark(ink, 0xe261, x, top, mark);
                x += KEY_SLOT;
            }
            return x;
        }
        int old = explicit == null ? previous.fifths() : explicit;
        for (int i = Math.abs(old) - count; i < Math.abs(old); i++) {
            ink.add(new Glyph(0xe261, x, top + keyHeight(current.clef(), old, i), 1));
            x += KEY_SLOT;
        }
        return x;
    }

    private double drawFifths(List<Ink> ink, double x, double top) {
        boolean sharp = current.fifths() > 0;
        int code = sharp ? 0xe262 : 0xe260;
        double step = Accidental.advance(code) + (sharp ? .1 : .2);
        for (int i = 0; i < Math.abs(current.fifths()); i++) {
            ink.add(new Glyph(code, x, top + keyHeight(current.clef(), current.fifths(), i), 1));
            x += step;
        }
        for (KeyStep mark : current.key().steps()) {
            drawMark(ink, mark.glyph(), x, top, mark);
            x += mark.width();
        }
        return x;
    }

    private void drawMark(List<Ink> ink, int glyph, double x, double top, KeyStep mark) {
        double y = keyHeight(mark);
        double end = x + Accidental.advance(glyph) + .3;
        for (int line = -1; line >= y; line--)
            ink.add(new Line(x - .3, top + line, end, top + line, .16));
        for (int line = 5; line <= y; line++)
            ink.add(new Line(x - .3, top + line, end, top + line, .16));
        ink.add(new Glyph(glyph, x, top + y, 1));
    }

    private double keyHeight(KeyStep mark) {
        if (mark.octave() != null)
            return 4 - (mark.octave() * 7 + mark.degree() - current.clef().bottomStep()) * .5;
        int index = mark.quarterSteps() < 0 ? 6 - mark.degree() : mark.degree() - 3;
        return keyHeight(current.clef(), mark.quarterSteps() < 0 ? -1 : 1, Math.floorMod(2 * index, 7))
                + 3.5 * mark.octaveShift();
    }

    private double meterInset() {
        return system && previous == null && keyWidth() == 0 ? CLEF_TO_METER_INSET : 0;
    }

    private void drawMeter(List<Ink> ink, double x, double top) {
        if (meter()) MeterLayout.draw(ink, current.meter(), x - meterInset(), top + height / 2);
    }

    private static double keyHeight(Clef clef, int fifths, int i) {
        int nominal = (fifths > 0 ? SHARPS : FLATS)[i];
        int shift = Math.floorMod(30 - clef.bottomStep() + 3, 7) - 3;
        int step = nominal + shift;
        if (step > 9) step -= 7;
        if (step < 0) step += 7;
        return 4 - step * .5;
    }
}
