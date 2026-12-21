package org.scoreengraver;

import java.util.List;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** A staff header or a compact change before the corresponding note column. */
record Signatures(Signature previous, Signature current, boolean system, double height, boolean tab,
                  boolean repeatClef, boolean repeatKey, Clef lateClef, double ruleSpacing) {
    Signatures(Signature previous, Signature current, boolean system, double height, boolean tab, double ruleSpacing) {
        this(previous, current, system, height, tab, true, true, null, ruleSpacing);
    }
    Signatures(Signature previous, Signature current, boolean system, double height, boolean tab) {
        this(previous, current, system, height, tab, 1);
    }

    static final double GAP = .5;
    // Keep a common planning width for aligned meters and courtesy changes.
    private static final double KEY_SLOT = 1.1;
    private static final double CLEF_COLUMN = 4.5;
    // The seven signs occupy a contiguous diatonic register. Its lowest
    // staff step depends on the bottom line's letter, indexed C through B.
    private static final int[] SHARP_LOW = {3, 2, 3, 2, 1, 2, 3};
    private static final int[] FLAT_LOW = {0, 2, 1, 0, -1, 2, 1};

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
            start = new Signature(prior.clef(), start.key(), start.meter(), start.additional(), start.ambitus());
        }
        return new Signatures(prior, start, system, b.height(), b.tab(),
                rules.repeatClef(), rules.repeatKey() || changedKey, late, b.ruleSpacing());
    }

    static Signatures entry(List<Bar> bars, int index) {
        Bar bar = bars.get(index);
        return new Signatures(null, bar.opening(), true, bar.height(), bar.tab(), bar.ruleSpacing());
    }

    static Signatures start(Score score, int staff, int index) {
        var bars = score.staves().get(staff);
        if (StaffSections.reentry(score, staff, index)) return entry(bars, index);
        var rules = score.systemLayout().openingRules();
        if (index > 0 && score.systemLayout().sections().at(index)) {
            Bar bar = bars.get(index);
            Signature old = bars.get(index - 1).closing(), now = bar.opening();
            boolean changedKey = !old.key().sameKey(now.key());
            // Restate the system signatures without inherited cancellation naturals.
            // An unchanged time signature is not repeated merely for a section break.
            old = new Signature(old.clef(), now.key(), old.meter());
            return new Signatures(old, now, true, bar.height(), bar.tab(),
                    rules.repeatClef(), rules.repeatKey() || changedKey, null, bar.ruleSpacing());
        }
        return opening(bars, index, true, rules);
    }

    private static Signatures preview(List<Bar> bars, int end) {
        Bar next = bars.get(end);
        Signature old = bars.get(end - 1).closing(), now = next.opening();
        Courtesy show = next.courtesy();
        Signature visible = new Signature(show.clef() && !show.clefAfterBarline() ? now.clef() : old.clef(),
                show.key() ? now.key() : old.key(), show.meter() ? now.meter() : old.meter());
        return new Signatures(old, visible, false, next.height(), next.tab(), next.ruleSpacing());
    }

    /** Shared columns on either side of a barline, including end-of-system warnings. */
    record Boundary(double before, double keys, double ambitus, double time, boolean doubleRule, double entry, double naturals,
                    double afterClef, double repeat, BarlineStyle strokes) {
        static final Boundary EMPTY = new Boundary(0, 0, 0, 0, false, 0, 0, 0, 0, BarlineStyle.DEFAULT);

        static Boundary at(Score score, int end, boolean warning) {
            if (end == 0 || end == score.staves().get(0).size() || warning && score.systemLayout().sections().at(end)) return EMPTY;
            double before = 0, keys = 0, ambitus = 0, time = 0, entryWidth = 0, naturals = 0, afterClef = 0;
            for (int staff = 0; staff < score.staves().size(); staff++) {
                var bars = score.staves().get(staff);
                double factor = warning ? score.systemLayout().staffSizeBeforeEnd(staff, end - 1, score.measureDuration(end - 1))
                        : score.systemLayout().staffSize(staff, end);
                if (!warning && StaffSections.reentry(score, staff, end)) {
                    entryWidth = Math.max(entryWidth, Signatures.entry(bars, end).width() * factor);
                    continue;
                }
                Signatures s = warning ? preview(bars, end) : opening(bars, end, false);
                double early = s.earlyCues();
                before = Math.max(before, (s.clefWidth() + early) * factor);
                afterClef = Math.max(afterClef, (s.lateWidth() - early) * factor);
                double leading = s.beforeBarline() ? s.naturalWidth() : 0;
                if (leading > 0) naturals = Math.max(naturals, (leading + GAP) * factor);
                keys = Math.max(keys, (s.keyWidth() - leading) * factor);
                ambitus = Math.max(ambitus, s.ambitusWidth() * factor);
                time = Math.max(time, s.meterWidth() * factor);
            }
            if (before + naturals + keys + ambitus + time + entryWidth + afterClef == 0) return EMPTY;
            Form form = score.form();
            boolean extra = warning && !form.rules().containsKey(end)
                    && (keys > 0 && form.doubleKeyWarnings() || time > 0 && form.doubleMeterWarnings());
            return new Boundary(before + naturals + (extra ? form.strokes().doubleSpace() : 0), keys, ambitus, time, extra, entryWidth,
                    naturals, afterClef, Barlines.opening(form, end), form.strokes());
        }

        // Only the clef is staff-local. A double rule still occupies every staff.
        double clefSpace() { return before - naturals - (doubleRule ? strokes.doubleSpace() : 0); }

        boolean warnsClef(List<Bar> bars, int end) {
            return clefSpace() > 0 && preview(bars, end).clef();
        }

        // The meter already includes both side bearings. A terminal warning
        // needs no extra space for a following attack.
        private double warningInset() { return keys > 0 ? .8 : 0; }

        double after() {
            if (time > 0) return warningInset() + keys + ambitus + time;
            return keys + ambitus > 0 ? warningInset() + keys + ambitus + GAP : 0;
        }

        double beforeRepeat() { return this == EMPTY ? 0 : before + keys + ambitus + time + GAP + entry; }
        double width() { return beforeRepeat() + afterClef; }

        void reentry(List<Ink> ink, List<Bar> bars, int bar, double left, double top, double factor) {
            reentryWithMeter(ink, bars, bar, left, top, factor);
        }

        Double reentryWithMeter(List<Ink> ink, List<Bar> bars, int bar, double left, double top, double factor) {
            return Signatures.entry(bars, bar).drawWithMeter(ink, (left + before + keys + ambitus + time + GAP) / factor, top);
        }

        void warning(List<Ink> ink, List<Bar> bars, int end, double right, double closing, double top, double factor) {
            // The last measure reserves the authored closing rule before the trailer.
            // Its clef and any pre-barline naturals need that same offset.
            if (this != EMPTY) draw(ink, preview(bars, end), right - closing, right + before + warningInset(), top, factor, 0, closing);
        }

        void interior(List<Ink> ink, List<Bar> bars, int bar, double left, double closing, double top, double factor) {
            interiorWithMeter(ink, bars, bar, left, closing, top, factor);
        }

        Double interiorWithMeter(List<Ink> ink, List<Bar> bars, int bar, double left, double closing, double top, double factor) {
            return draw(ink, opening(bars, bar, false), left - closing, left + before + GAP,
                    top, factor, left + beforeRepeat() + repeat, closing);
        }

        private Double draw(List<Ink> ink, Signatures s, double clef, double key, double top, double factor,
                          double late, double closing) {
            if (s.clef()) {
                // Balance compact clefs against the following barline while
                // preserving the planned column and the shared attack positions.
                double inset = switch (s.current.clef().glyph()) {
                    case 0xe050, 0xe051, 0xe052, 0xe053, 0xe054 -> .51;
                    case 0xe062, 0xe063, 0xe064, 0xe065, 0xe066 -> .435;
                    default -> .35;
                };
                if (doubleRule || closing == strokes.doubleSpace())
                    inset -= strokes.paired() / (2 * factor);
                s.placeClef(ink, clef / factor + inset, top);
            }
            if (!s.current.additional().isEmpty()) {
                double x = clef / factor + s.clefWidth();
                for (var cue : s.current.additional()) if (!cue.afterBarline()) {
                    ink.add(cue.glyph(x, top));
                    x += cue.width();
                }
            }
            if (s.beforeBarline()) {
                s.drawNaturals(ink, (clef + clefSpace()) / factor + GAP / 2, top);
                s.drawFifths(ink, key / factor, top);
            } else s.drawKey(ink, key / factor, top);
            s.drawAmbitus(ink, (key + keys) / factor, top);
            Double anchor = s.drawMeter(ink, (key + keys + ambitus) / factor, top);
            s.drawLateClef(ink, late / factor, top, true);
            return anchor;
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
        return 3.1 + 2.8 * (clef.changeScale() - Clef.DEFAULT_CHANGE_SCALE)
                + HistoricalClefs.extraWidth(clef.glyph()) * clef.changeScale();
    }

    private double clefWidth() {
        if (!clef()) return 0;
        return system ? CLEF_COLUMN + HistoricalClefs.extraWidth(current.clef().glyph()) : smallWidth(current.clef());
    }

    private double earlyCues() {
        double width = 0;
        for (var cue : current.additional()) if (!cue.afterBarline()) width += cue.width();
        return width;
    }

    double lateWidth() {
        double width = lateClef == null ? 0 : smallWidth(lateClef);
        for (var extra : current.additional()) width += extra.width();
        return width;
    }

    /** A hidden clef leaves the key and meter in their shared system columns. */
    static final class Header {
        private final Signatures[] signs;
        private final SystemLayout.HeaderSpacing spacing;
        private boolean hasClef;
        private boolean trebleOnly = true;
        private double clefExtra, ambitusColumn;
        private double late;

        Header(Score score, int first, java.util.BitSet opening) {
            // During line breaking the set of printed staves is not yet known.
            signs = new Signatures[score.staves().size()];
            spacing = score.systemLayout().openingRules().spacing();
            for (int staff = 0; staff < signs.length; staff++) {
                Signatures sign = signs[staff] = start(score, staff, first);
                if ((opening == null || opening.get(staff)) && sign.clef()) {
                    hasClef = true;
                    int glyph = sign.current.clef().glyph();
                    trebleOnly &= glyph >= 0xe050 && glyph <= 0xe054;
                    clefExtra = Math.max(clefExtra, HistoricalClefs.extraWidth(glyph));
                }
                if (opening == null || opening.get(staff)) ambitusColumn = Math.max(ambitusColumn, sign.ambitusWidth());
                late = Math.max(late, sign.lateWidth() * score.systemLayout().staffSize(staff, first));
            }
        }

        Signatures at(int staff) { return signs[staff]; }
        double lateColumn() { return late; }

        double width(int staff) {
            Signatures s = at(staff);
            double space = s.width() - s.lateWidth() + ambitusColumn - s.ambitusWidth();
            boolean key = s.keyWidth() > 0;
            if (!s.clef()) {
                if (!s.meter() && !key && s.current.ambitus() == null) return space;
                space += hasClef ? CLEF_COLUMN + clefExtra : .68;
            } else {
                space += clefExtra - HistoricalClefs.extraWidth(s.current.clef().glyph());
            }
            if (s.meter()) return space + spacing.timeShift(hasClef, key);
            return space + (key ? spacing.keyShift(hasClef) : spacing.clefShift());
        }

        void draw(int staff, List<Ink> ink, double left, double top, boolean rule, boolean multiple, double late) {
            drawWithMeter(staff, ink, left, top, rule, multiple, late);
        }

        Double drawWithMeter(int staff, List<Ink> ink, double left, double top, boolean rule, boolean multiple, double late) {
            Signatures s = at(staff);
            Double anchor = s.drawHeader(ink, left, top, rule, multiple, hasClef, trebleOnly, clefExtra, ambitusColumn, spacing);
            s.drawLateClef(ink, late, top, false);
            return anchor;
        }
    }

    double width() {
        if (!clef() && !meter() && !key() && lateClef == null && current.additional().isEmpty() && current.ambitus() == null) return 0;
        return clefWidth() + keyWidth() + ambitusWidth() + meterWidth() + lateWidth() + GAP;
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
        int count = Math.abs(current.fifths());
        var spacing = current.key().spacing();
        double shift = spacing.legacy() ? spacing.advance(current.fifths() > 0) - KEY_SLOT : spacing.adjustment();
        double signs = ruleSpacing == 1 && height == 4 && current.key().steps().isEmpty() && current.key().octaves().isEmpty()
                ? KEY_SLOT * count + Math.max(0, count - 1) * shift
                : drawFifths(null, 0, 0);
        return naturalWidth() + signs;
    }

    private double naturalWidth() {
        if (previous == null) return 0;
        return drawNaturals(null, 0, 0);
    }
    private double ambitusWidth() {
        Ambitus range = current.ambitus();
        return range == null ? 0 : range.width(current, height, ruleSpacing) + (system && !meter() ? .5 : 0);
    }

    private void drawAmbitus(List<Ink> ink, double x, double top) {
        Ambitus range = current.ambitus();
        if (range != null) range.draw(ink, current, x, top, height, ruleSpacing);
    }

    private double meterWidth() {
        return meter() ? MeterLayout.width(current.meter()) : 0;
    }

    private void drawLateClef(List<Ink> ink, double left, double top, boolean boundary) {
        if (lateClef != null) {
            double y = tab ? top + height / 2 : ruleSpacing == 1 ? top + 5 - lateClef.line() : top + (5 - lateClef.line()) * ruleSpacing;
            y += HistoricalClefs.verticalOffset(lateClef.glyph()) * ruleSpacing;
            ink.add(new Glyph(lateClef.glyph(), left + .25, y, lateClef.changeScale()));
            left += smallWidth(lateClef);
        }
        for (var extra : current.additional()) {
            if (boundary && !extra.afterBarline()) continue;
            ink.add(extra.glyph(left, top));
            left += extra.width();
        }
    }

    /** Set the printed bearings inside the planned header, preserving rhythmic anchors. */
    private Double drawHeader(List<Ink> ink, double left, double top, boolean rule, boolean multiple, boolean hasClef,
                            boolean trebleOnly, double clefExtra, double ambitusColumn, SystemLayout.HeaderSpacing spacing) {
        double edge = left + (rule ? .18 : 0);
        double origin = edge + .75;
        if (clef()) placeClef(ink, origin + spacing.clefShift(), top);
        double keyLeft = hasClef ? origin + (trebleOnly ? 3.31 : 3.41) + clefExtra : edge + .5;
        drawKey(ink, keyLeft + spacing.keyShift(hasClef), top);
        if (current.ambitus() != null) {
            double x = keyWidth() > 0 ? keyLeft + spacing.keyShift(hasClef) + keyWidth() + .4
                    : hasClef ? origin + 3.06 + clefExtra + spacing.clefShift() : edge + .5;
            drawAmbitus(ink, x, top);
        }
        if (!meter()) return null;
        double meterLeft;
        if (keyWidth() == 0) {
            if (!hasClef) meterLeft = edge + .6;
            else if (multiple) meterLeft = origin + 3.6 + clefExtra;
            else meterLeft = origin + clefExtra + switch (current.clef().glyph()) {
                case 0xe050 -> 3.58;
                case 0xe069 -> 2.38;
                case 0xe06a -> 2.19;
                case 0xe06d -> 2.7;
                case 0xe06e -> 2.12;
                case 0xf40b -> 2.95;
                case 0xf40d -> 2.30;
                default -> 3.6;
            };
        } else if (current.fifths() != 0 && cancellations() == 0) {
            boolean sharp = current.fifths() > 0;
            var distances = current.key().spacing();
            meterLeft = keyLeft + (Math.abs(current.fifths()) - 1) * distances.advance(sharp)
                    + distances.meterDistance(sharp, current.meter().symbol());
        } else meterLeft = keyLeft + keyWidth() + .75;
        meterLeft += ambitusColumn + spacing.timeShift(hasClef, keyWidth() > 0);
        return MeterLayout.draw(ink, current.meter(), meterLeft - .6, top + height / 2);
    }

    void draw(List<Ink> ink, double left, double top) {
        drawWithMeter(ink, left, top);
    }

    Double drawWithMeter(List<Ink> ink, double left, double top) {
        drawClef(ink, left, top);
        double x = left + clefWidth();
        drawKey(ink, system && clef() ? x - .16 : x, top);
        drawAmbitus(ink, x + keyWidth(), top);
        Double anchor = drawMeter(ink, x + keyWidth() + ambitusWidth(), top);
        if (!current.additional().isEmpty()) drawLateClef(ink, x + keyWidth() + ambitusWidth() + meterWidth(), top, false);
        return anchor;
    }

    private void drawClef(List<Ink> ink, double left, double top) {
        if (clef()) placeClef(ink, left + (system ? .8 : .35), top);
    }

    private void placeClef(List<Ink> ink, double x, double top) {
        Clef c = current.clef();
        double y = tab ? top + height / 2 : ruleSpacing == 1 ? top + 5 - c.line() : top + (5 - c.line()) * ruleSpacing;
        y += HistoricalClefs.verticalOffset(c.glyph()) * ruleSpacing;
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
        var spacing = current.key().spacing();
        if (current.fifths() != 0 && current.key().trailing(previous.fifths())) {
            // When naturals follow a reduced signature, the two groups share
            // a wider gap. A rising interval lets the second sign nest.
            int last = Math.abs(current.fifths()) - 1;
            double left = traditionalHeight(current.fifths(), last, current.key().octave(last + 1, false));
            double right = traditionalHeight(old, first, current.key().octave(1, true));
            double adjustment = (current.fifths() > 0 ? .48 : .30) + 2 * spacing.adjustment();
            if (left - right >= 1.5 && left < height + ruleSpacing && right > -ruleSpacing)
                adjustment -= Math.min(.55, 2 * spacing.accidental());
            else adjustment = Math.max(-.1, adjustment);
            x += adjustment;
        }
        double priorY = Double.NaN;
        for (int i = first; i < Math.abs(old); i++) {
            Integer octave = current.key().octave(i - first + 1, true);
            if (octave == null && old == previous.fifths()) octave = previous.key().octave(i + 1, false);
            double y = traditionalHeight(old, i, octave);
            if (i > first) {
                // A rising fifth leaves room for the stems to interlock.
                // Limit the overlap for tightly spaced natural signs.
                double kern = priorY - y >= 2 && y > -ruleSpacing && priorY < height + ruleSpacing ? .55 : 0;
                x += Math.max(.33, Accidental.advance(0xe261) + spacing.natural() - kern);
            }
            x += drawSign(ink, 0xe261, x, top, y);
            priorY = y;
        }
        if (current.fifths() != 0 && !beforeBarline() && !current.key().trailing(previous.fifths())) {
            double next = traditionalHeight(current.fifths(), 0, current.key().octave(1, false));
            boolean nestSharp = current.fifths() > 0 && priorY - next >= 2 && priorY < height + ruleSpacing && next > -ruleSpacing;
            return x + Accidental.advance(0xe261) + Math.max(0, 2 * spacing.accidental() - (nestSharp ? .18 : 0));
        }
        return x + KEY_SLOT;
    }

    private double drawFifths(List<Ink> ink, double x, double top) {
        boolean sharp = current.fifths() > 0;
        int code = sharp ? 0xe262 : 0xe260;
        double step = current.key().spacing().advance(sharp);
        int count = Math.abs(current.fifths());
        for (int i = 0; i < count; i++) {
            Integer octave = current.key().octave(i + 1, false);
            x += drawSign(ink, code, x, top, traditionalHeight(current.fifths(), i, octave));
            x += i + 1 < count ? step : Accidental.advance(code) + (sharp ? .1 : .2);
        }
        for (KeyStep mark : current.key().steps()) {
            x += drawSign(ink, mark.glyph(), x, top, keyHeight(mark));
            x += mark.width();
        }
        return x;
    }

    private double traditionalHeight(int fifths, int index, Integer octave) {
        int degree = Math.floorMod(fifths > 0 ? 3 + 4 * index : 6 - 4 * index, 7);
        if (octave == null) return keyHeight(degree, fifths > 0);
        return (4 - (octave * 7 + degree - current.clef().bottomStep()) * .5) * ruleSpacing;
    }

    // Measurement and painting use the same bearings for out-of-staff signs.
    private double drawSign(List<Ink> ink, int glyph, double x, double top, double y) {
        var lines = current.key().spacing().lines();
        double pad = y <= -ruleSpacing || y >= height + ruleSpacing ? lines.extension() : 0;
        if (ink != null) {
            double end = x + Accidental.advance(glyph) + 2 * pad;
            for (int n = 1; -n * ruleSpacing >= y - 1e-8; n++)
                ink.add(Line.ledger(x, end, top - n * ruleSpacing, lines.ledger()));
            for (int n = 1; height + n * ruleSpacing <= y + 1e-8; n++)
                ink.add(Line.ledger(x, end, top + (height + n * ruleSpacing), lines.ledger()));
            ink.add(new Glyph(glyph, x + pad + Microtone.origin(glyph), top + y, 1));
        }
        return 2 * pad;
    }

    private double keyHeight(KeyStep mark) {
        if (mark.octave() != null)
            return (4 - (mark.octave() * 7 + mark.degree() - current.clef().bottomStep()) * .5) * ruleSpacing;
        return keyHeight(mark.degree(), mark.alteration() >= 0) + 3.5 * mark.octaveShift() * ruleSpacing;
    }

    private double meterInset() {
        return system && previous == null && keyWidth() == 0 ? CLEF_TO_METER_INSET : 0;
    }

    private Double drawMeter(List<Ink> ink, double x, double top) {
        return meter() ? MeterLayout.draw(ink, current.meter(), x - meterInset(), top + height / 2) : null;
    }

    private double keyHeight(int degree, boolean sharp) {
        int bottom = Math.floorMod(current.clef().bottomStep(), 7);
        int low = (sharp ? SHARP_LOW : FLAT_LOW)[bottom];
        int step = low + Math.floorMod(degree - bottom - low, 7);
        return (4 - step * .5) * ruleSpacing;
    }
}
