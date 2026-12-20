package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** A staff header or a compact change before the corresponding note column. */
record Signatures(Signature previous, Signature current, boolean system, double height, boolean tab,
                  boolean repeatClef, boolean repeatKey, Clef lateClef) {
    Signatures(Signature previous, Signature current, boolean system, double height, boolean tab) {
        this(previous, current, system, height, tab, true, true, null);
    }

    static final double GAP = .5;
    // Keep a common planning width for aligned meters and courtesy changes.
    private static final double KEY_SLOT = 1.1;
    private static final double CLEF_COLUMN = 4.5;
    static final double KEY_LEDGER_PAD = .3;
    private static final int[] SHARPS = {8, 5, 9, 6, 3, 7, 4};
    private static final int[] FLATS = {4, 7, 3, 6, 2, 5, 1};

    static Signatures opening(List<Bar> bars, int index, boolean system) {
        return opening(bars, index, system, SystemLayout.OpeningRules.DEFAULT);
    }

    private static Signatures opening(List<Bar> bars, int index, boolean system, SystemLayout.OpeningRules rules) {
        Bar b = bars.get(index);
        Signature prior = index == 0 ? null : bars.get(index - 1).closing();
        boolean changedKey = prior != null && !prior.key().sameKey(b.opening().key());
        if (system && changedKey && b.courtesy().key()) {
            // Cancellation naturals already appeared at the previous line end.
            prior = new Signature(prior.clef(), b.opening().key(), prior.meter());
        }
        // The incoming clef takes effect after the header, including after a
        // system break. Place the preceding key signs against the outgoing clef.
        Signature start = b.opening();
        Clef late = null;
        if (prior != null && b.courtesy().clefAfterBarline() && !start.clef().hidden()
                && !prior.clef().equals(start.clef())) {
            late = start.clef();
            start = new Signature(prior.clef(), start.key(), start.meter());
        }
        return new Signatures(prior, start, system, b.height(), b.tab(),
                rules.repeatClef(), rules.repeatKey() || changedKey, late);
    }

    static Signatures entry(List<Bar> bars, int index) {
        Bar bar = bars.get(index);
        return new Signatures(null, bar.opening(), true, bar.height(), bar.tab());
    }

    static Signatures start(Score score, int staff, int index) {
        var bars = score.staves().get(staff);
        return StaffSections.reentry(score, staff, index) ? entry(bars, index)
                : opening(bars, index, true, score.systemLayout().openingRules());
    }

    private static Signatures preview(List<Bar> bars, int end) {
        Bar next = bars.get(end);
        Signature old = bars.get(end - 1).closing(), now = next.opening();
        Courtesy show = next.courtesy();
        Signature visible = new Signature(show.clef() && !show.clefAfterBarline() ? now.clef() : old.clef(),
                show.key() ? now.key() : old.key(), show.meter() ? now.meter() : old.meter());
        return new Signatures(old, visible, false, next.height(), next.tab());
    }

    /** Shared columns on either side of a barline, including end-of-system warnings. */
    record Boundary(double before, double keys, double time, boolean doubleRule, double entry, double naturals,
                    double afterClef, double repeat) {
        static final Boundary EMPTY = new Boundary(0, 0, 0, false, 0, 0, 0, 0);

        static Boundary at(Score score, int end, boolean warning) {
            if (end == 0 || end == score.staves().get(0).size()) return EMPTY;
            double before = 0, keys = 0, time = 0, entryWidth = 0, naturals = 0, afterClef = 0;
            for (int staff = 0; staff < score.staves().size(); staff++) {
                var bars = score.staves().get(staff);
                double factor = score.systemLayout().staffSize(staff, warning ? end - 1 : end);
                if (!warning && StaffSections.reentry(score, staff, end)) {
                    entryWidth = Math.max(entryWidth, Signatures.entry(bars, end).width() * factor);
                    continue;
                }
                Signatures s = warning ? preview(bars, end) : opening(bars, end, false);
                before = Math.max(before, s.clefWidth() * factor);
                afterClef = Math.max(afterClef, s.lateWidth() * factor);
                double leading = s.beforeBarline() ? s.naturalWidth() : 0;
                if (leading > 0) naturals = Math.max(naturals, (leading + GAP) * factor);
                keys = Math.max(keys, (s.keyWidth() - leading) * factor);
                time = Math.max(time, s.meterWidth() * factor);
            }
            if (before + naturals + keys + time + entryWidth + afterClef == 0) return EMPTY;
            Form form = score.form();
            boolean extra = warning && !form.rules().containsKey(end)
                    && (keys > 0 && form.doubleKeyWarnings() || time > 0 && form.doubleMeterWarnings());
            return new Boundary(before + naturals + (extra ? Barlines.DOUBLE_SPACE : 0), keys, time, extra, entryWidth,
                    naturals, afterClef, Barlines.opening(score.form(), end));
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

        double beforeRepeat() { return this == EMPTY ? 0 : before + keys + time + GAP + entry; }
        double width() { return beforeRepeat() + afterClef; }

        void reentry(List<Ink> ink, List<Bar> bars, int bar, double left, double top, double factor) {
            Signatures.entry(bars, bar).draw(ink, (left + before + keys + time + GAP) / factor, top);
        }

        void warning(List<Ink> ink, List<Bar> bars, int end, double right, double closing, double top, double factor) {
            // The last measure reserves the authored closing rule before the trailer.
            // Its clef and any pre-barline naturals need that same offset.
            if (this != EMPTY) draw(ink, preview(bars, end), right - closing, right + before + warningInset(), top, factor, 0);
        }

        void interior(List<Ink> ink, List<Bar> bars, int bar, double left, double closing, double top, double factor) {
            draw(ink, opening(bars, bar, false), left - closing, left + before + GAP,
                    top, factor, left + beforeRepeat() + repeat);
        }

        private void draw(List<Ink> ink, Signatures s, double clef, double key, double top, double factor,
                          double late) {
            s.drawClef(ink, clef / factor, top);
            if (s.beforeBarline()) {
                s.drawNaturals(ink, (clef + clefSpace()) / factor + GAP / 2, top);
                s.drawFifths(ink, key / factor, top);
            } else s.drawKey(ink, key / factor, top);
            s.drawMeter(ink, (key + keys) / factor, top);
            s.drawLateClef(ink, late / factor, top);
        }
    }

    private boolean clef() {
        Clef clef = current.clef();
        return !clef.hidden() && (previous == null || system && repeatClef && clef.repeat() || !clef.equals(previous.clef()));
    }
    private boolean meter() {
        return !current.meter().hidden() && (previous == null || !current.meter().equals(previous.meter()));
    }
    private boolean key() {
        return !tab && !current.clef().percussion() && !current.key().hidden()
                && (system && repeatKey || previous == null || previous.key().hidden() || !current.key().sameKey(previous.key())
                || !current.key().octaves().equals(previous.key().octaves()));
    }

    private int cancellations() {
        if (previous == null || !key()) return 0;
        if (previous.key().hidden() && current.key().cancelled() == null) return 0;
        if (!current.key().steps().isEmpty()) return 0;
        if (!previous.key().steps().isEmpty() && current.key().cancelled() == null) {
            if (current.fifths() != 0) return 0;
            int count = 0;
            for (KeyStep mark : previous.key().steps()) if (mark.alteration() != 0) count++;
            return count;
        }
        return current.key().cancellationCount(previous.fifths());
    }

    private boolean beforeBarline() {
        return current.key().naturals() == KeySignature.Naturals.BEFORE_BARLINE && cancellations() > 0;
    }

    private static double smallWidth(Clef clef) {
        return 3.1 + 2.8 * (clef.changeScale() - Clef.DEFAULT_CHANGE_SCALE);
    }

    private double clefWidth() {
        if (!clef()) return 0;
        return system ? CLEF_COLUMN : smallWidth(current.clef());
    }

    double lateWidth() { return lateClef == null ? 0 : smallWidth(lateClef); }

    /** A hidden clef leaves the key and meter in their shared system columns. */
    static final class Header {
        private final Signatures[] signs;
        private final SystemLayout.HeaderSpacing spacing;
        private boolean hasClef;
        private double late;

        Header(Score score, int first, java.util.BitSet opening) {
            // During line breaking the set of printed staves is not yet known.
            signs = new Signatures[score.staves().size()];
            spacing = score.systemLayout().openingRules().spacing();
            for (int staff = 0; staff < signs.length; staff++) {
                Signatures sign = signs[staff] = start(score, staff, first);
                if (opening == null || opening.get(staff)) hasClef |= sign.clef();
                late = Math.max(late, sign.lateWidth() * score.systemLayout().staffSize(staff, first));
            }
        }

        Signatures at(int staff) { return signs[staff]; }
        double lateColumn() { return late; }

        double width(int staff) {
            Signatures s = at(staff);
            double space = s.width() - s.lateWidth();
            boolean key = s.keyWidth() > 0;
            if (!s.clef()) {
                if (!s.meter() && !key) return space;
                space += hasClef ? CLEF_COLUMN : .68;
            }
            if (s.meter()) return space + spacing.timeShift(hasClef, key);
            return space + (key ? spacing.keyShift(hasClef) : spacing.clefShift());
        }

        void draw(int staff, List<Ink> ink, double left, double top, boolean rule, boolean multiple, double late) {
            Signatures s = at(staff);
            s.drawHeader(ink, left, top, rule, multiple, hasClef, spacing);
            s.drawLateClef(ink, late, top);
        }
    }

    double width() {
        if (!clef() && !meter() && !key() && lateClef == null) return 0;
        return clefWidth() + keyWidth() + meterWidth() + lateWidth() + GAP;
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
        double signs = current.key().steps().isEmpty() && current.key().octaves().isEmpty()
                ? KEY_SLOT * Math.abs(current.fifths()) : drawFifths(null, 0, 0);
        return naturalWidth() + signs;
    }

    private double naturalWidth() {
        if (previous == null) return 0;
        if (previous.key().steps().isEmpty() && previous.key().octaves().isEmpty() && current.key().octaves().isEmpty())
            return KEY_SLOT * cancellations();
        return drawNaturals(null, 0, 0);
    }
    private double meterWidth() {
        return meter() ? MeterLayout.width(current.meter()) : 0;
    }

    private void drawLateClef(List<Ink> ink, double left, double top) {
        if (lateClef == null) return;
        double y = tab ? top + height / 2 : top + 5 - lateClef.line();
        ink.add(new Glyph(lateClef.glyph(), left + .25, y, lateClef.changeScale()));
    }

    /** Set the printed bearings inside the planned header, preserving rhythmic anchors. */
    private void drawHeader(List<Ink> ink, double left, double top, boolean rule, boolean multiple, boolean hasClef,
                            SystemLayout.HeaderSpacing spacing) {
        double edge = left + (rule ? .18 : 0);
        double origin = edge + .75;
        if (clef()) placeClef(ink, origin + spacing.clefShift(), top);
        boolean soloTreble = !multiple && current.clef().glyph() == 0xe050;
        double keyLeft = hasClef ? origin + (soloTreble ? 3.31 : 3.41) : edge + .5;
        drawKey(ink, keyLeft + spacing.keyShift(hasClef), top);
        if (!meter()) return;
        double meterLeft;
        if (keyWidth() == 0) {
            if (!hasClef) meterLeft = edge + .6;
            else if (multiple) meterLeft = origin + 3.6;
            else meterLeft = origin + switch (current.clef().glyph()) {
                case 0xe050 -> 3.58;
                case 0xe069 -> 2.38;
                case 0xe06a -> 2.19;
                case 0xe06d -> 2.7;
                case 0xe06e -> 2.12;
                default -> 3.6;
            };
        } else if (current.fifths() != 0 && cancellations() == 0) {
            boolean sharp = current.fifths() > 0;
            meterLeft = keyLeft + (Math.abs(current.fifths()) - 1) * (sharp ? 1.1 : 1.11)
                    + (sharp ? 1.92 : 1.76);
        } else meterLeft = keyLeft + keyWidth() + .75;
        meterLeft += spacing.timeShift(hasClef, keyWidth() > 0);
        MeterLayout.draw(ink, current.meter(), meterLeft - .6, top + height / 2);
    }

    void draw(List<Ink> ink, double left, double top) {
        drawClef(ink, left, top);
        double x = left + clefWidth();
        drawKey(ink, system && clef() ? x - .16 : x, top);
        drawMeter(ink, x + keyWidth(), top);
    }

    private void drawClef(List<Ink> ink, double left, double top) {
        if (clef()) placeClef(ink, left + (system ? .8 : .35), top);
    }

    private void placeClef(List<Ink> ink, double x, double top) {
        Clef c = current.clef();
        double y = tab ? top + height / 2 : top + 5 - c.line();
        ink.add(new Glyph(c.glyph(), x, y, system ? 1 : c.changeScale()));
    }

    private void drawKey(List<Ink> ink, double x, double top) {
        if (!key()) return;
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
                if (mark.alteration() == 0) continue;
                x += drawSign(ink, 0xe261, x, top, keyHeight(mark));
                x += KEY_SLOT;
            }
            return x;
        }
        int old = explicit == null ? previous.fifths() : explicit;
        int first = Math.abs(old) - count;
        for (int i = first; i < Math.abs(old); i++) {
            Integer octave = current.key().octave(i - first + 1, true);
            if (octave == null && old == previous.fifths()) octave = previous.key().octave(i + 1, false);
            x += drawSign(ink, 0xe261, x, top, traditionalHeight(old, i, octave));
            x += KEY_SLOT;
        }
        return x;
    }

    private double drawFifths(List<Ink> ink, double x, double top) {
        boolean sharp = current.fifths() > 0;
        int code = sharp ? 0xe262 : 0xe260;
        double step = Accidental.advance(code) + (sharp ? .1 : .2);
        for (int i = 0; i < Math.abs(current.fifths()); i++) {
            Integer octave = current.key().octave(i + 1, false);
            x += drawSign(ink, code, x, top, traditionalHeight(current.fifths(), i, octave));
            x += step;
        }
        for (KeyStep mark : current.key().steps()) {
            x += drawSign(ink, mark.glyph(), x, top, keyHeight(mark));
            x += mark.width();
        }
        return x;
    }

    private double traditionalHeight(int fifths, int index, Integer octave) {
        if (octave == null) return keyHeight(current.clef(), fifths, index);
        int degree = Math.floorMod(fifths > 0 ? 3 + 4 * index : 6 - 4 * index, 7);
        return 4 - (octave * 7 + degree - current.clef().bottomStep()) * .5;
    }

    // Measurement and painting use the same bearings for out-of-staff signs.
    private static double drawSign(List<Ink> ink, int glyph, double x, double top, double y) {
        double pad = y <= -1 || y >= 5 ? KEY_LEDGER_PAD : 0;
        if (ink != null) {
            double end = x + Accidental.advance(glyph) + 2 * pad;
            for (int line = -1; line >= y; line--)
                ink.add(new Line(x, top + line, end, top + line, .16));
            for (int line = 5; line <= y; line++)
                ink.add(new Line(x, top + line, end, top + line, .16));
            ink.add(new Glyph(glyph, x + pad + Microtone.origin(glyph), top + y, 1));
        }
        return 2 * pad;
    }

    private double keyHeight(KeyStep mark) {
        if (mark.octave() != null)
            return 4 - (mark.octave() * 7 + mark.degree() - current.clef().bottomStep()) * .5;
        int index = mark.alteration() < 0 ? 6 - mark.degree() : mark.degree() - 3;
        return keyHeight(current.clef(), mark.alteration() < 0 ? -1 : 1, Math.floorMod(2 * index, 7))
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
