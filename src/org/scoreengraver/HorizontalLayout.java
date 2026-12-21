package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import static org.scoreengraver.Score.*;

/**
 * Measures all voices on a shared rhythmic grid, chooses system breaks, then
 * justifies each chosen line. A grid belongs to one layout pass: justification
 * can replace offsets after the break search has finished.
 */
final class HorizontalLayout {
    private final Score score;
    private final PageAreas pages;
    private final RestGroups rests;
    private final Arpeggios arpeggios;
    private final StaffGroups.Columns brackets;
    private final double spacingExponent;
    private final HorizontalStyle style;
    private final List<LyricLayout> lyricRows;
    private final BitSet chordBars = new BitSet();
    private final BitSet naturalWidthBars = new BitSet();
    private final BitSet centeredRestBars = new BitSet();

    HorizontalLayout(Score score, PageAreas pages, RestGroups rests, Arpeggios arpeggios, StaffGroups.Columns brackets) {
        this(score, pages, rests, arpeggios, brackets,
                LyricLayout.forScore(score));
    }

    HorizontalLayout(Score score, PageAreas pages, RestGroups rests, Arpeggios arpeggios, StaffGroups.Columns brackets,
                     List<LyricLayout> lyricRows) {
        this.score = score;
        this.pages = pages;
        this.rests = rests;
        this.arpeggios = arpeggios;
        this.brackets = brackets;
        spacingExponent = Math.log(score.spacingRatio()) / Math.log(2);
        style = score.horizontalStyle();
        this.lyricRows = lyricRows;
    }

    List<Grid> measure() {
        int count = score.staves().get(0).size();
        List<Grid> grids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            var grid = grid(i, true);
            grids.add(pages.generatedTurn(i) ? grid.withBreak(Break.PAGE) : grid);
        }
        return grids;
    }

    record Column(Time onset, int grace) implements Comparable<Column> {
        Column(Event e) { this(e.onset(), e.graceIndex()); }
        static Column afterPause(Bar bar, Direction d) {
            int grace = d.eventIndex() < 0 ? 0 : bar.events().get(d.eventIndex()).graceIndex();
            return new Column(d.time(), grace + 1);
        }

        @Override public int compareTo(Column other) {
            int order = onset.compareTo(other.onset);
            if (order != 0) return order;
            return Integer.compare(grace == 0 ? Integer.MAX_VALUE : grace,
                    other.grace == 0 ? Integer.MAX_VALUE : other.grace);
        }
    }

    /** Only rhythmic gaps stretch during justification. Glyph bearings stay at print size. */
    record Space(double fixed, double rhythmic, double reserve, double graceReserve, double ledgerWeight) {
        Space(double fixed, double rhythmic, double reserve) { this(fixed, rhythmic, reserve, 0, 0); }
        Space shift(double extra) { return new Space(fixed + extra, rhythmic, reserve, graceReserve, ledgerWeight); }
        Space withRhythmic(double value) { return new Space(fixed, value, reserve, graceReserve, ledgerWeight); }
        Space interpolate(Space next, double fraction) {
            return new Space(fixed + fraction * (next.fixed - fixed), rhythmic + fraction * (next.rhythmic - rhythmic),
                    reserve + fraction * (next.reserve - reserve), graceReserve + fraction * (next.graceReserve - graceReserve),
                    ledgerWeight + fraction * (next.ledgerWeight - ledgerWeight));
        }
        Space(double fixed, double rhythmic) { this(fixed, rhythmic, 0); }
        // Retain the original clearance for the final courtesy-clef check.
        Space compact() { return new Space(fixed + reserve, rhythmic - reserve, reserve, 0, ledgerWeight / LEDGER_BIAS); }
        // Keep the grace floor. Give shared ledger lines more of the spare
        // width under compression, with no change at either endpoint.
        double at(double scale) {
            return fixed + rhythmic * scale + (graceReserve + ledgerWeight * scale) * Math.max(0, 1 - scale);
        }
    }

    /** Separate spacing columns from playback anchors, including HIDE-only attacks. */
    record Grid(NavigableMap<Column, Space> spacingOffsets, List<List<Chord>> chords,
                        Map<Time, Space> changes, Map<Column, Double> pauseInsets,
                        Signatures.Boundary prefix, Space width, Time duration, Break before, Underlay words,
                        double minimumScale, double spacingCredit, Set<Column> hiddenAttacks,
                        Map<Column, Double> durationSprings, NavigableMap<Column, Space> offsets) {
        Grid(NavigableMap<Column, Space> spacingOffsets, List<List<Chord>> chords, Map<Time, Space> changes,
             Map<Column, Double> pauseInsets, Signatures.Boundary prefix, Space width, Time duration, Break before,
             Underlay words, double minimumScale, double spacingCredit) {
            this(spacingOffsets, chords, changes, pauseInsets, prefix, width, duration, before, words, minimumScale,
                    spacingCredit, Set.of());
        }

        Grid(NavigableMap<Column, Space> spacingOffsets, List<List<Chord>> chords, Map<Time, Space> changes,
             Map<Column, Double> pauseInsets, Signatures.Boundary prefix, Space width, Time duration, Break before,
             Underlay words, double minimumScale, double spacingCredit, Set<Column> hiddenAttacks) {
            this(spacingOffsets, chords, changes, pauseInsets, prefix, width, duration, before, words, minimumScale,
                    spacingCredit, hiddenAttacks, Map.of());
        }

        Grid(NavigableMap<Column, Space> spacingOffsets, List<List<Chord>> chords, Map<Time, Space> changes,
             Map<Column, Double> pauseInsets, Signatures.Boundary prefix, Space width, Time duration, Break before,
             Underlay words, double minimumScale, double spacingCredit, Set<Column> hiddenAttacks,
             Map<Column, Double> durationSprings) {
            this(spacingOffsets, chords, changes, pauseInsets, prefix, width, duration, before, words, minimumScale, spacingCredit,
                    hiddenAttacks, durationSprings, anchorPositions(spacingOffsets, width, duration, hiddenAttacks));
        }

        Grid withBreak(Break value) {
            return new Grid(spacingOffsets, chords, changes, pauseInsets, prefix, width, duration, value, words, minimumScale,
                    spacingCredit, hiddenAttacks, durationSprings);
        }

        Grid withInlineClefs(Map<Time, ClefSpace> clefs) {
            var fit = Underlay.withClefs(words, spacingOffsets, width, clefs);
            return new Grid(spacingOffsets, chords, changes, pauseInsets, prefix, width, duration, before, fit,
                    minimumScale, spacingCredit, hiddenAttacks);
        }

        Grid compact() {
            spacingOffsets.replaceAll((column, space) -> space.compact());
            changes.replaceAll((time, space) -> space.compact());
            // Compact lines have no text constraints and never expand short gaps.
            return new Grid(spacingOffsets, chords, changes, pauseInsets, prefix, width.compact(), duration, before, null, 0,
                    spacingCredit, hiddenAttacks);
        }

        // HIDE-only timing anchors are interpolated after each spacing pass,
        // so that even densely written hidden subdivisions cannot add spacing constraints.
        private static NavigableMap<Column, Space> anchorPositions(NavigableMap<Column, Space> offsets,
                                                                   Space width, Time duration, Set<Column> hidden) {
            if (hidden.isEmpty()) return offsets;
            var anchors = new TreeMap<>(offsets);
            for (Column column : hidden) {
                var before = offsets.floorEntry(column);
                var after = offsets.ceilingEntry(column);
                Space start = before == null ? new Space(0, 0) : before.getValue();
                Space end = after == null ? width : after.getValue();
                Time startTime = before == null ? Time.ZERO : before.getKey().onset;
                Time endTime = after == null ? duration : after.getKey().onset;
                double length = endTime.quarters() - startTime.quarters();
                double fraction = length <= 0 ? 0 : Math.max(0, Math.min(1,
                        (column.onset.quarters() - startTime.quarters()) / length));
                anchors.put(column, start.interpolate(end, fraction));
            }
            return anchors;
        }

        // At a single rule, the padding after the last beat can stretch
        // with the pulse. Aim the beat at the stem side of the notehead,
        // keeping enough room for the final column even on a tight line.
        double endAdjustment(double scale, double light) {
            if (spacingOffsets.size() < 2 || words != null && words.hasMarks()) return 0;
            Space last = spacingOffsets.lastEntry().getValue();
            double tail = (width.rhythmic - last.rhythmic) * scale;
            double free = Math.max(0, tail - Math.max(width.reserve - last.reserve, 1.45));
            double elastic = BAR_PADDING - light / 2;
            double stemOffset = Chord.STEM_OFFSET;
            for (var staff : chords) {
                if (staff.isEmpty()) continue;
                stemOffset += (Chord.STEM_WIDTH - Chord.stemWidth(staff.get(0).event())) / 2;
                break;
            }
            return Math.max(-free, Math.min(BAR_PADDING, elastic * (scale - 1) - stemOffset));
        }

        // A final double rule already provides a visual stop. Keep the last
        // head's minimum clearance and any bearings for dots, flags or text.
        double finalTrim(double scale, double rule) {
            if (rule == 0 || spacingOffsets.size() < 2 || (words != null && words.hasMarks())) return 0;
            Space last = spacingOffsets.lastEntry().getValue();
            double free = BAR_PADDING + (width.rhythmic - last.rhythmic) * scale
                    - (width.reserve - last.reserve);
            return Math.max(0, Math.min(free, rule + BAR_PADDING * scale));
        }

        double breath(Column release, double scale, double span) {
            var next = spacingOffsets.ceilingEntry(release);
            double right = next == null ? span : next.getValue().at(scale);
            return right - pauseInsets.get(next == null ? new Column(release.onset, 0) : next.getKey());
        }

        /** At an attack use its leading edge; within a beat interpolate from the last written head. */
        double staffBoundary(Time time, double scale, double span) {
            return staffBoundary(time, scale, span, Map.of());
        }

        double staffBoundary(Time time, double scale, double span, Map<Time, Double> ruleWidths) {
            if (time.compareTo(Time.ZERO) <= 0) return 0;
            if (time.compareTo(duration) >= 0) return span;
            var column = new Column(time, 1);
            var before = spacingOffsets.lowerEntry(column);
            var after = spacingOffsets.ceilingEntry(column);
            if (after != null && after.getKey().onset.equals(time)) return attackEdge(time, scale, span, ruleWidths);
            Time start = before == null ? Time.ZERO : before.getKey().onset;
            Time end = after == null ? duration : after.getKey().onset;
            double left = before == null ? 0 : Math.max(0, Math.min(span, before.getValue().at(scale)));
            double right = after == null ? span : attackEdge(end, scale, span, ruleWidths);
            double length = end.quarters() - start.quarters();
            if (length <= 0) return left;
            double fraction = (time.quarters() - start.quarters()) / length;
            return left + fraction * (right - left);
        }

        private double attackEdge(Time time, double scale, double span, Map<Time, Double> ruleWidths) {
            var column = new Column(time, 1);
            var before = spacingOffsets.lowerEntry(column);
            var attack = spacingOffsets.ceilingEntry(column);
            double left = before == null ? 0 : before.getValue().at(scale);
            double right = attack.getValue().at(scale);
            double edge = (left + right) / 2;
            Double rule = ruleWidths.get(time);
            if (rule != null && changes.containsKey(time))
                edge = changes.get(time).at(scale) + Barlines.INLINE_CLEARANCE / 2 + rule / 2;
            return Math.max(0, Math.min(span, Math.max(left, Math.min(right, edge))));
        }
        double position(Time time, double scale, double span) {
            var column = new Column(time, 0);
            var before = spacingOffsets.floorEntry(column);
            var after = spacingOffsets.ceilingEntry(column);
            if (before == null) return after == null ? FIRST_ATTACK : after.getValue().at(scale);
            double x = before.getValue().at(scale);
            if (before.getKey().onset.equals(time)) return x;
            double start = before.getKey().onset.quarters();
            double end = after == null ? duration.quarters() : after.getKey().onset.quarters();
            double target = after == null ? span : after.getValue().at(scale);
            if (end <= start) return target;
            double ratio = Math.min(1, (time.quarters() - start) / (end - start));
            return x + ratio * (target - x);
        }
    }

    /** Shared bearings and earliest release of the voices in one rhythmic column. */
    private static final class ColumnMetrics {
        private static final int ABOVE = 1, BELOW = 2;
        double before, after, tremoloGap, rollWidth, flagEnd, sideMarkBefore, sideMarkAfter;
        double sideMarkSamePitchBefore, sideMarkSamePitchAfter;
        double highest = Double.POSITIVE_INFINITY, lowest = Double.NEGATIVE_INFINITY;
        boolean pitchEligible = true;
        int sideMarkBeforeSides, sideMarkAfterSides, stemSides;
        Time release;
        boolean dotted, accidental, dotRelaxed, separateGrace;
        double graceRadius;
        private double ordinaryAfter;
        private List<ConditionalAfter> conditionalAfter;
        private BitSet ledgers;

        private record ConditionalAfter(Column next, double full) {}

        // Each staff has two independent rows, one for each side.
        private void ledger(int row) {
            if (ledgers == null) ledgers = new BitSet();
            ledgers.set(row);
        }

        boolean sharesLedger(ColumnMetrics other) {
            return ledgers != null && other.ledgers != null && ledgers.intersects(other.ledgers);
        }

        int firstStaff = Integer.MAX_VALUE, lastStaff = -1;

        void include(int staff, Time end) {
            firstStaff = Math.min(firstStaff, staff);
            lastStaff = Math.max(lastStaff, staff);
            if (release == null || end.compareTo(release) < 0) release = end;
        }

        /** Reserve visible marks and report whether a slide starts in this column. */
        boolean reserveMarks(Event note, Chord chord, boolean tab, double size, double noteY) {
            boolean startsSlide = false;
            for (String mark : note.marks()) {
                var attached = StemAttachment.read(mark);
                if (attached != null) {
                    double axis = (tab ? 0 : chord.direction() * Chord.stemOffset(note) * chord.size())
                            + attached.appearance().position().x();
                    double scale = chord.size() * attached.appearance().scale();
                    reserveBefore(Math.max(0, -axis - attached.sign().left() * scale) * size);
                    reserveAfter(Math.max(0, axis + attached.sign().right() * scale) * size);
                    continue;
                }
                if (tab) continue;
                var ornament = Articulations.beside(mark);
                if (ornament != null) {
                    if (ornament.incoming()) reserveBefore(ornament.reserve(chord) * size);
                    else reserveAfter(ornament.reserve(chord) * size);
                    continue;
                }
                var line = ChordLine.read(mark);
                if (line == null) continue;
                double reach = line.reach(chord) * size;
                double samePitch = line.samePitchReach(chord) * size;
                int side = line.upper() ? ABOVE : BELOW;
                reserveSideMark(line.incoming(), reach, samePitch, side);
            }
            if (note.style().bend() != null) {
                var reach = BendLayout.reserve(note, tab, noteY);
                if (reach.before() > 0) {
                    double before = (chord.before() + reach.before()) * size;
                    reserveSideMark(true, before, before, ABOVE | BELOW);
                }
                if (reach.after() > 0) {
                    double after = (chord.after() + reach.after()) * size;
                    reserveSideMark(false, after, after, ABOVE | BELOW);
                }
            }
            for (Endpoint endpoint : note.style().endpoints()) {
                if (endpoint.kind() == CurveKind.LET_RING) {
                    double extension = TieFit.RING_LENGTH + (chord.heads().size() > 1 ? .65 : 0);
                    reserveAfter((chord.after() + extension) * size);
                    continue;
                }
                if (endpoint.kind() == CurveKind.BEND) {
                    if (endpoint.start()) reserveAfter((chord.after() + 1.65) * size);
                    else if (note.onset().equals(Time.ZERO)) reserveBefore(1.5 * size);
                    continue;
                }
                if (!endpoint.kind().connectsHeads()) continue;
                if (!endpoint.start()) {
                    if (note.onset().equals(Time.ZERO) && !note.grace())
                        reserveBefore((chord.before() + 1.5) * size);
                    continue;
                }
                startsSlide = true;
                double extra = note.grace() ? 1.15 : 0;
                if (endpoint.slide().wavy() && endpoint.slide().captionStyle() == null) extra = Math.max(extra, 1);
                String label = endpoint.slide().label();
                if (!label.isBlank() && endpoint.slide().captionStyle() == null)
                    extra = Math.max(extra, Math.min(12, TextMetrics.ems(label) * 1.45));
                if (extra > 0) reserveAfter((chord.after() + extra) * size);
            }
            return startsSlide;
        }

        void reserveBefore(double width) { before = Math.max(before, width); }
        void reserveAfter(double width) {
            after = Math.max(after, width);
            ordinaryAfter = Math.max(ordinaryAfter, width);
        }

        void reserveAfter(double width, PolyphonicDotSpacing.Share share, double size, double extra) {
            if (share == null) { reserveAfter(width); return; }
            after = Math.max(after, width);
            ordinaryAfter = Math.max(ordinaryAfter, share.trailing() * size + extra);
            if (conditionalAfter == null) conditionalAfter = new ArrayList<>();
            conditionalAfter.add(new ConditionalAfter(share.next(), width));
        }

        void settleAfter(Column next) {
            double original = after;
            after = ordinaryAfter;
            for (var share : conditionalAfter) if (!share.next().equals(next)) after = Math.max(after, share.full());
            dotRelaxed = after < original;
        }

        private void reserveSideMark(boolean incoming, double reach, double samePitch, int sides) {
            if (incoming) {
                sideMarkBefore = Math.max(sideMarkBefore, reach);
                sideMarkSamePitchBefore = Math.max(sideMarkSamePitchBefore, samePitch);
                sideMarkBeforeSides |= sides;
            } else {
                sideMarkAfter = Math.max(sideMarkAfter, reach);
                sideMarkSamePitchAfter = Math.max(sideMarkSamePitchAfter, samePitch);
                sideMarkAfterSides |= sides;
            }
        }

        void includePitch(Chord chord) {
            highest = Math.min(highest, chord.high());
            lowest = Math.max(lowest, chord.low());
            Event note = chord.event();
            pitchEligible &= note.step() != null && !note.style().unpitched() && note.style().head() == Notehead.NORMAL
                    && note.headValue() >= 4 && note.headScale() <= 1 && chord.heads().size() == 1;
            if (note.stemmedValue()) stemSides |= chord.direction() > 0 ? ABOVE : BELOW;
        }

        double sideMarkGap(ColumnMetrics previous) {
            if (previous.sideMarkAfter == 0 && sideMarkBefore == 0) return 0;
            // Account for the rhythmic bearings once. Opposing marks need their full
            // reach; short rough glyphs clear ordinary same-pitch heads more narrowly.
            double right = previous.sideMarkAfter, left = sideMarkBefore;
            boolean samePitch = pitchEligible && previous.pitchEligible && firstStaff == lastStaff
                    && firstStaff == previous.firstStaff && previous.firstStaff == previous.lastStaff
                    && highest == lowest && previous.highest == previous.lowest && highest == previous.highest;
            if (samePitch && left == 0 && (previous.sideMarkAfterSides & stemSides) == 0)
                right = previous.sideMarkSamePitchAfter;
            if (samePitch && right == 0 && (sideMarkBeforeSides & previous.stemSides) == 0)
                left = sideMarkSamePitchBefore;
            double rightInk = Math.max(previous.after + Chord.STANDARD_RADIUS, right);
            double leftInk = Math.max(before + Chord.STANDARD_RADIUS, left);
            return rightInk + leftInk + .15 - previous.after - before;
        }
    }

    private boolean reservesTimedInk(int staff, int bar, Time time, Time end) {
        var layout = score.systemLayout();
        var display = time.compareTo(end) >= 0 ? layout.displayBeforeEnd(staff, bar, end)
                : layout.displayAt(staff, bar, time);
        return display != SystemLayout.StaffDisplay.HIDE;
    }

    private static boolean isFullMeasureRest(List<List<Chord>> chords, Time duration) {
        boolean found = false;
        for (var staff : chords) for (Chord chord : staff) {
            Event event = chord.event();
            if (event.step() != null || !event.onset().equals(Time.ZERO) || event.headValue() != 1
                    || !event.duration().equals(duration)) return false;
            found = true;
        }
        return found;
    }

    private static boolean reservesNote(Bar measure, Chord chord) {
        if (chord.event().reservesSpacing()) return true;
        for (var head : chord.heads())
            if (measure.events().get(head.index()).reservesSpacing()) return true;
        return false;
    }

    private double widthScale(int staff, double staffScale) {
        return score.systemLayout().timedStaffSize().hasStaff(staff) ? staffScale : Math.max(1, staffScale);
    }

    private void reserveHarmony(Underlay.Builder underlay, Column column, int staff, int bar, Direction direction, double staffScale) {
        double factor = widthScale(staff, staffScale);
        boolean physical = direction.harmonyStructure().fixedFont()
                || direction.diagram() != null && direction.diagram().position().gridBottom();
        if (physical || direction.placement().scoreRelative())
            direction = HarmonySizing.atStaff(direction, staffScale, pages.at(bar).spaceMm());
        if (physical) factor = staffScale;
        underlay.harmony(column, staff, direction, factor);
    }

    private Grid grid(int bar, boolean spaceChords) {
        if (rests.interior(bar))
            return new Grid(new TreeMap<>(), List.of(), Map.of(), Map.of(), Signatures.Boundary.EMPTY, new Space(0, 0), Time.ZERO, Break.AUTO, null, 0, 0);
        var columns = new TreeMap<Column, ColumnMetrics>();
        TreeSet<Column> hiddenAttacks = null;
        var upFlags = new java.util.HashSet<Time>();
        var slides = new java.util.HashSet<Column>();
        var underlay = new Underlay.Builder();
        List<List<Chord>> plans = new ArrayList<>();
        var widths = new TreeMap<Time, Double>();
        var ruleWidths = Barlines.inlineWidths(score.form(), bar);
        ruleWidths.forEach((time, width) -> {
            widths.put(time, width + Barlines.INLINE_CLEARANCE);
            columns.computeIfAbsent(new Column(time, 0), key -> new ColumnMetrics());
        });
        Map<Column, Double> pauses = null;
        var prefix = Signatures.Boundary.at(score, bar, false);
        double stretch = 1, minimumWidth = style.minimumMeasureWidth(), minimumScale = 0, restScale = 0, attackScale = 0;
        boolean simpleAttack = true;
        int beatUnit = score.staves().get(0).get(bar).opening().meter().unit();
        Break before = Break.AUTO;
        Time duration = score.forwardExtent(bar);
        Time timedDuration = StaffSections.authored(score) && !score.systemLayout().timedStaffDisplay().isEmpty()
                ? TimedStaffDisplay.measureDuration(score, bar) : Time.ZERO;
        var isolatedBridges = timedDuration.equals(Time.ZERO) ? Map.<Integer, Set<CrossBeamVisibility.Attack>>of()
                : CrossBeamVisibility.isolatedFlags(score, bar, timedDuration);
        for (int staff = 0; staff < score.staves().size(); staff++) {
            Bar measure = score.staves().get(staff).get(bar);
            simpleAttack &= !measure.tab() && measure.directions().isEmpty() && measure.tuplets().isEmpty()
                    && measure.opening().meter().unit() == beatUnit;
            boolean timed = StaffSections.timed(score, staff);
            boolean timedSize = score.systemLayout().timedStaffSize().hasStaff(staff);
            double openingScale = score.systemLayout().staffSize(staff, bar);
            double openingWidth = widthScale(staff, openingScale);
            Time scaleDuration = timedSize ? score.measureDuration(bar) : Time.ZERO;
            if (measure.stretch() != 1) stretch = measure.stretch();
            before = before.combine(measure.before());
            if (bar > 0) {
                Bar prior = score.staves().get(staff).get(bar - 1);
                int priorLines = prior.hasLineProfiles() ? prior.linesAt(prior.priorTime(score.measureDuration(bar - 1))) : prior.lines();
                if (measure.lines() != priorLines && !(measure.tab() && prior.tab())
                        && !score.systemLayout().nativeProfile(staff, bar))
                    before = before.combine(Break.SYSTEM);
            }
            for (var change : measure.signatures().tailMap(Time.ZERO, false).entrySet()) {
                Time time = change.getKey();
                if (timed && !reservesTimedInk(staff, bar, time, timedDuration)) continue;
                double ruleWidth = ruleWidths.containsKey(time) ? ruleWidths.get(time) + Barlines.INLINE_CLEARANCE : 0;
                double size = timedSize ? score.systemLayout().staffSizeAtEvent(staff, bar, time, scaleDuration) : openingWidth;
                widths.merge(time, inline(measure, time).width() * size + ruleWidth, Math::max);
                columns.computeIfAbsent(new Column(time, 0), key -> new ColumnMetrics());
            }
            // Reserve attack spacing for aligned chord names and centered diagrams or figures.
            for (Direction d : measure.directions()) {
                double staffScale = timedSize ? score.systemLayout().staffSizeAtEvent(staff, bar, d.time(), scaleDuration) : openingScale;
                double size = timedSize ? staffScale : openingWidth;
                if (timed && !SystemDirections.routed(d) && !reservesTimedInk(staff, bar, d.time(), timedDuration)) continue;
                if (Navigation.closing(d.mark()) || Navigation.nativeMark(d.mark())) {
                    Direction label = Navigation.nativeMark(d.mark()) ? NativeTextSizing.atStaff(d, staffScale, pages.at(bar).spaceMm()) : d;
                    minimumWidth = Math.max(minimumWidth, (Navigation.width(label) + .6) * size);
                }
                if (d.mark() == Mark.BREATH) {
                    if (pauses == null) pauses = new TreeMap<>();
                    // The widest simultaneous mark reserves space once across the ensemble.
                    pauses.merge(Column.afterPause(measure, d),
                            (Breath.from(d).width * MarkAppearance.symbolScale(d) + Math.abs(d.placement().x())) * size, Math::max);
                }
                if (d.diagram() == null && d.mark() != Mark.FIGURED_BASS
                        && (!spaceChords || d.mark() != Mark.HARMONY)) continue;
                if (d.mark() == Mark.HARMONY && d.diagram() == null) chordBars.set(bar);
                Column column = new Column(d.time(), 0);
                columns.computeIfAbsent(column, key -> new ColumnMetrics());
                if (SystemDirections.routed(d)) {
                    // A system-scoped chord may appear on any printed staff. Reserve its
                    // bearings against local harmonies even before visibility is resolved.
                    for (int target = 0; target < score.staves().size(); target++)
                        reserveHarmony(underlay, column, target, bar, d, score.systemLayout().staffSizeAtEvent(target, bar, d.time(),
                                score.systemLayout().timedStaffSize().hasStaff(target) ? score.measureDuration(bar) : Time.ZERO));
                } else reserveHarmony(underlay, column, staff, bar, d, staffScale);
            }
            if (measure.repeat() != null) {
                double size = timedSize ? score.systemLayout().staffSizeAtEvent(staff, bar, measure.opening().meter().duration().scaled(1, 2), scaleDuration)
                        : openingWidth;
                if (!timed || reservesTimedInk(staff, bar, Time.ZERO, timedDuration))
                    minimumWidth = Math.max(minimumWidth, 4.5 * size);
                if (measure.repeat().offset() > 0) before = before.combine(Break.KEEP);
                plans.add(List.of());
                Time length = measure.opening().meter().duration();
                if (length.compareTo(duration) > 0) duration = length;
                columns.computeIfAbsent(new Column(Time.ZERO, 0), key -> new ColumnMetrics());
                continue;
            }
            var staffFlags = timed ? new java.util.HashSet<Time>() : upFlags;
            var displayRuns = timed ? score.systemLayout().displayRuns(staff, bar, timedDuration)
                    : List.<TimedStaffDisplay.Run>of();
            var bridgeFlags = isolatedBridges.getOrDefault(staff, Set.of());
            var chords = Chord.plan(measure, staffFlags, null, displayRuns, bridgeFlags);
            var dotShares = timed || timedSize ? Map.<Integer, PolyphonicDotSpacing.Share>of()
                    : PolyphonicDotSpacing.shares(measure, chords, openingWidth);
            var hookBearings = BeamHookReserve.bearings(measure, chords);
            int[] groupMembers = Chord.groupMembers(chords, displayRuns);
            boolean sideFingerings = Fingering.hasSide(measure);
            var sidePlans = sideFingerings ? new HashMap<Column, List<Fingering.Side>>() : null;
            plans.add(chords);
            for (int i = 0; i < chords.size(); i++) {
                Chord chord = chords.get(i);
                Column column = new Column(chord.event());
                double staffScale = timedSize ? score.systemLayout().staffSizeAtEvent(staff, bar, measure.printTime(chord.event()), scaleDuration) : openingScale;
                double size = timedSize ? staffScale : openingWidth;
                Time end = chord.event().onset().plus(chord.event().duration());
                if (end.compareTo(duration) > 0) duration = end;
                if (!reservesNote(measure, chord)) {
                    if (hiddenAttacks == null) hiddenAttacks = new TreeSet<>();
                    hiddenAttacks.add(column);
                    continue;
                }
                if (timed) {
                    Time onset = chord.event().onset();
                    if (!reservesTimedInk(staff, bar, onset, timedDuration)) {
                        if (hiddenAttacks == null) hiddenAttacks = new TreeSet<>();
                        hiddenAttacks.add(column);
                        continue;
                    }
                    if (staffFlags.contains(onset)) upFlags.add(onset);
                }
                ColumnMetrics metrics = columns.computeIfAbsent(column, key -> new ColumnMetrics());
                metrics.include(staff, end);
                if (chord.event().step() == null) restScale = Math.max(restScale, staffScale);
                else {
                    simpleAttack &= attackScale == 0 || attackScale == staffScale;
                    attackScale = Math.max(attackScale, staffScale);
                }
                boolean bridgeFlag = !bridgeFlags.isEmpty() && chord.event().style().bridge() != null
                        && bridgeFlags.contains(CrossBeamVisibility.Attack.of(chord.event()));
                if (chord.event().grace()) {
                    metrics.separateGrace |= measure.tab() || groupMembers[i] == 1
                            && Notation.isolatedFlag(measure, chord, bridgeFlag) != null;
                    metrics.graceRadius = Math.max(metrics.graceRadius, Chord.STANDARD_RADIUS * chord.size() * size);
                }
                if (!measure.tab() && !chord.event().grace() && chord.direction() > 0
                        && chord.event().value() >= 8 && (groupMembers[i] == 1 || bridgeFlag)) {
                    var flag = Notation.isolatedFlag(measure, chord, bridgeFlag);
                    if (flag != null) metrics.flagEnd = Math.max(metrics.flagEnd, VoiceClearance.flagRight(flag) * size);
                }
                var tremolo = chord.event().style().tremolo();
                if (tremolo != null && tremolo.paired() && tremolo.appearance().nativeGeometry()
                        && (measure.tab() || !chord.event().stemmedValue()
                        || tremolo.appearance().pairMode() == TremoloAppearance.PairMode.DETACHED))
                    metrics.tremoloGap = Math.max(metrics.tremoloGap, 3 * chord.size() * size);
                if (chord.event().style().bridge() != null && tremolo != null && tremolo.paired()
                        && chord.direction() > 0 && chord.event().stemmedValue()) {
                    // Two inward-facing shafts consume a head width. Leave room
                    // for the inset strokes between them on a crowded line.
                    metrics.tremoloGap = Math.max(metrics.tremoloGap, (Chord.SECOND_GAP + 2) * size);
                }
                for (var head : chord.heads()) {
                    Event note = measure.events().get(head.index());
                    for (Lyric lyric : note.style().lyrics()) {
                        var rows = lyricRows.get(staff);
                        var local = rows.rendered(bar, note, lyric).atNativeStaff(staffScale, pages.at(bar).spaceMm());
                        double factor = local == lyric && lyric.position().wordGap() == null ? size : staffScale;
                        double radius = note.inkHeadRadius() * note.headScale();
                        boolean implicit = rows.implicitMelisma(bar, note, lyric);
                        double offset = local.centerOffset(head.offset(), radius, implicit);
                        underlay.lyric(column, staff, rows.lane(note.voice(), local), local, factor, offset);
                        if (measure.centeredRest(note) && !local.text().isEmpty()) {
                            // The printed rest and its words are centered in the measure, independent of the onset.
                            double reach = local.halfWidth() + Math.abs(local.centerOffset(0, radius, implicit));
                            minimumWidth = Math.max(minimumWidth, 2 * reach * factor + local.position().wordGap(.85));
                        }
                    }
                    if (!measure.tab() && note.printedLedger()) {
                        if (head.y() <= measure.ruleInsetAt(note.onset()) - 1) metrics.ledger(2 * staff);
                        if (head.y() >= measure.firstLowerLedgerAt(note.onset())) metrics.ledger(2 * staff + 1);
                    }
                    if (note.printedDots() > 0) metrics.dotted = true;
                    if (head.accidental() != 0) metrics.accidental = true;
                    if (!note.visible()) continue;
                    Roll roll = note.style().roll();
                    if (roll != null) {
                        var position = roll.position();
                        double shift = position.x() + (position.measureX() == null ? 0 : position.measureX());
                        metrics.rollWidth = Math.max(metrics.rollWidth, Arpeggios.width(roll.style()) + Math.max(0, -shift) * size);
                    }
                    if (metrics.reserveMarks(note, chord, measure.tab(), size, head.y())) slides.add(column);
                }
                double extraBearing = (size - 1) * 1.1;
                metrics.includePitch(chord);
                metrics.reserveBefore(chord.before() * size + extraBearing);
                metrics.reserveAfter(chord.after() * size + extraBearing, dotShares.get(i), size, extraBearing);
                if (sideFingerings) {
                    var fingering = sidePlans.computeIfAbsent(column, key -> Fingering.sidePlan(measure, chords, key,
                            staffScale, pages.at(bar).spaceMm()));
                    for (var mark : fingering) {
                        metrics.reserveBefore(Math.max(0, -mark.left()) * size);
                        if (mark.direction().mark() == Mark.STYLED_FINGERING)
                            metrics.reserveAfter(Math.max(0, mark.right()) * size);
                    }
                }
                var hook = hookBearings.get(chord);
                if (hook != null) {
                    metrics.reserveBefore(hook.before() * size);
                    metrics.reserveAfter(hook.after() * size);
                }
            }
        }
        if (score.systemLayout().sizeChange(bar)) before = before.combine(Break.SYSTEM);
        // Resolve each release against all voices, including grace notes at the same beat.
        Map<Column, Double> pauseWidths = pauses == null ? Map.of() : new TreeMap<>();
        Map<Column, Double> pauseInsets = pauses == null ? Map.of() : new TreeMap<>();
        if (pauses != null) for (var pause : pauses.entrySet()) {
            Time time = pause.getKey().onset;
            Column next = columns.ceilingKey(pause.getKey());
            if (next == null || !next.onset.equals(time)) {
                next = new Column(time, 0);
                if (time.compareTo(duration) < 0) columns.computeIfAbsent(next, key -> new ColumnMetrics());
            }
            pauseWidths.merge(next, pause.getValue(), Math::max);
        }
        if (hiddenAttacks != null) {
            hiddenAttacks.removeAll(columns.keySet());
            // A fully unprinted measure still needs a minimal grid for its anchors.
            if (!hiddenAttacks.isEmpty() && columns.isEmpty()) {
                var start = new Column(Time.ZERO, 0);
                columns.computeIfAbsent(start, key -> new ColumnMetrics());
                hiddenAttacks.remove(start);
            }
        }
        // Written silence before the first attack occupies elapsed rhythmic space,
        // even when its duration is carried only by a forward or hidden notes.
        if (!columns.isEmpty() && columns.firstKey().onset.compareTo(Time.ZERO) > 0)
            columns.put(new Column(Time.ZERO, 0), new ColumnMetrics());
        NavigableMap<Column, Space> offsets = new TreeMap<>();
        Map<Time, Space> changes = new TreeMap<>();
        Map<Column, Double> durationSprings = null;
        double fixed = style.initialAttack(FIRST_ATTACK), rhythmic = 0, reserve = 0, graceReserve = 0, ledgerWeight = 0, spacingCredit = 0;
        Column last = null;
        ColumnMetrics previous = null;
        boolean sideMarkConstraints = false;
        Column finalColumn = columns.isEmpty() ? null : columns.lastKey();
        for (var entry : columns.entrySet()) {
            Column current = entry.getKey();
            ColumnMetrics metrics = entry.getValue();
            if (metrics.conditionalAfter != null) metrics.settleAfter(columns.higherKey(current));
            if (last == null) metrics.reserveBefore(Math.max(0, metrics.sideMarkBefore - Chord.STANDARD_RADIUS));
            if (current.equals(finalColumn)) metrics.reserveAfter(Math.max(0, metrics.sideMarkAfter - Chord.STANDARD_RADIUS));
            if (last != null) {
                double span = current.onset.quarters() - last.onset.quarters();
                if (last.grace > 0) {
                    boolean consecutive = current.grace > 0 && current.onset.equals(last.onset)
                            && !previous.separateGrace && !metrics.separateGrace;
                    double minimum = consecutive ? Math.max(GRACE_INTERNAL_GAP,
                            previous.graceRadius + metrics.graceRadius + style.noteDistance()) : GRACE_GAP;
                    fixed += Math.max(minimum, metrics.sideMarkGap(previous));
                }
                else {
                    double pulse = pulse(span);
                    fixed += style.noteClearance(pulse);
                    double gap = Math.max(1.7, pulse);
                    boolean floorLimited = pulse < gap;
                    // A short note needs room for its head even in a tight
                    // system. Longer values can give up more of their width.
                    boolean sharesStaff = previous.lastStaff >= metrics.firstStaff && metrics.lastStaff >= previous.firstStaff;
                    double minimum = minimumGap(gap, span, (previous.dotRelaxed || previous.dotted && span < .25) && sharesStaff ? 1.65 : 1.45);
                    // When another voice enters before any note in this column
                    // ends, give it the elapsed fraction of the shortest note's
                    // width. A dot can share the gap with that other voice.
                    if (previous.release != null && current.onset.compareTo(previous.release) < 0) {
                        double length = previous.release.quarters() - last.onset.quarters();
                        gap = rhythm(length) * (span / length);
                        floorLimited = false;
                        if (previous.dotted && metrics.release != null
                                && (previous.lastStaff < metrics.firstStaff || metrics.lastStaff < previous.firstStaff))
                            minimum -= .5 * Math.min(previous.after, Chord.DOT_ADVANCE);
                    }
                    if (upFlags.contains(last.onset)) {
                        // Allow the free flag, the next head and a narrow gap.
                        // The ordinary rhythmic spacing already covers most longer values.
                        double room = Chord.FLAG_GAP - previous.after - metrics.before;
                        if (span <= .25 && previous.flagEnd > 0 && sharesStaff)
                            room = Math.max(room, previous.flagEnd + .8 - previous.after);
                        minimum = Math.max(minimum, room);
                    }
                    // A clipped slide still needs a visible stroke between the
                    // head bearings. An upward flag projects beyond its head.
                    if (slides.contains(last))
                        minimum = Math.max(minimum, upFlags.contains(last.onset) ? 3.65 : 2.8);
                    double sideMarkFloor = metrics.sideMarkGap(previous);
                    minimum = Math.max(minimum, previous.tremoloGap);
                    double ideal = Math.max(minimum, gap * stretch);
                    double credit = sharedGap(ideal - minimum, span, previous.after, metrics.before);
                    double natural = ideal - credit;
                    if (current.grace > 0) {
                        // The first grace note leads into this beat. Share its fixed
                        // gap with the previous beat, retaining the full collision
                        // floor when a tight line switches to compact spacing.
                        double shared = Math.min(GRACE_GAP, natural - minimum);
                        fixed -= shared;
                        minimum += shared;
                        graceReserve += minimum;
                        spacingCredit += shared;
                    } else if (upFlags.contains(last.onset) || previous.tremoloGap > 0) {
                        underlay.protectedGap(current, natural, minimum);
                    } else if (metrics.accidental && previous.after == 0 && span >= .25
                            && !slides.contains(last) && metrics.before > 0) {
                        underlay.accidentalGap(current, natural, ideal, minimum, metrics.before);
                    } else if (natural < 2.4 && previous.sharesLedger(metrics)) {
                        // Keep the weight within the scalable width in either mode.
                        ledgerWeight += Math.min(natural, LEDGER_BIAS * (natural - minimum));
                    }
                    // Free flags and slides need the full gap for their own ink.
                    if (span < .25 && current.grace == 0 && previous.tremoloGap == 0
                            && !upFlags.contains(last.onset) && !slides.contains(last))
                        underlay.shortGap(current, natural, Math.min(gap, pulse) * stretch, minimum);
                    double collisionReserve = minimum;
                    if (sideMarkFloor > 0) {
                        // Protect this interval independently without widening every
                        // other rhythmic gap to the mark's collision minimum.
                        sideMarkConstraints = true;
                        double extra = Math.max(0, sideMarkFloor - natural);
                        fixed += extra;
                        collisionReserve = Math.max(minimum, sideMarkFloor - extra);
                        underlay.protectedGap(current, natural, collisionReserve);
                    }
                    // A justification pass can restore an ordinary duration spring
                    // once the printed line has enough room for its collision floor.
                    if (style.density() > 1 && floorLimited && current.grace == 0 && credit == 0
                            && collisionReserve == 1.45 && pulse * stretch > 0 && pulse * stretch < natural) {
                        if (durationSprings == null) durationSprings = new HashMap<>();
                        durationSprings.put(current, pulse * stretch);
                    }
                    spacingCredit += credit;
                    minimumScale = Math.max(minimumScale, minimum / natural);
                    reserve += collisionReserve;
                    rhythmic += natural;
                }
            }
            // Fix the gap before grace notes, inline signatures and accidentals.
            // Store its centre relative to the next attack so lyric fitting and
            // system justification can move the column without losing the mark.
            Double pause = pauseWidths.get(current);
            if (pause != null) fixed += pause + .85;
            double boundary = fixed;
            Double change = widths.remove(current.onset);
            if (change != null) {
                changes.put(current.onset, new Space(fixed - .65, rhythmic, reserve, graceReserve, ledgerWeight));
                fixed += change;
            }
            if (metrics.rollWidth > 0) {
                arpeggios.reserve(bar, current.onset, current.grace, metrics.before);
                fixed += metrics.rollWidth;
            }
            fixed += metrics.before;
            if (pause != null) pauseInsets.put(current, fixed - boundary + pause / 2 + .95);
            offsets.put(current, new Space(fixed, rhythmic, reserve, graceReserve, ledgerWeight));
            fixed += metrics.after;
            previous = metrics;
            last = current;
        }
        for (var pause : pauseWidths.entrySet()) {
            if (pauseInsets.containsKey(pause.getKey())) continue;
            fixed += pause.getValue() + .85;
            pauseInsets.put(pause.getKey(), pause.getValue() / 2 + .55);
        }
        double remaining = last == null ? 0 : duration.quarters() - last.onset.quarters();
        double tail = last == null ? 1.25 : Math.max(1.2, rhythm(remaining) - BAR_PADDING);
        boolean silent = columns.size() <= 1 && plans.stream().flatMap(List::stream)
                .allMatch(c -> c.event().step() == null);
        double minimumTail = silent ? Math.min(tail, 2.35) : minimumGap(tail, remaining, 1.1);
        // The last system can give back the bar padding during final trimming.
        if (last != null && upFlags.contains(last.onset) && bar + 1 == score.staves().get(0).size())
            minimumTail = Math.max(minimumTail, Chord.STEM_OFFSET + Chord.FLAG_WIDTH + .2
                    - previous.after);
        double endGap = Math.max(minimumTail, tail * stretch);
        if (last != null) {
            double credit = sharedGap(endGap - minimumTail, remaining, previous.after, 0);
            endGap -= credit;
            spacingCredit += credit;
        }
        if (score.form().at(bar + 1).light()) {
            // The single stroke is centered on the boundary. Its inner half
            // occupies some of the space after the last attack.
            endGap += score.form().strokes().light() / 2;
            spacingCredit -= score.form().strokes().light() / 2;
        }
        if (sideMarkConstraints)
            minimumScale = Math.max(minimumScale, Math.min(1, (reserve + minimumTail) / (rhythmic + endGap)));
        Space width = new Space(fixed + BAR_PADDING, rhythmic + endGap, reserve + minimumTail, graceReserve, ledgerWeight);
        int count = rests.count(bar);
        double naturalAttack = 0;
        if (count == 0 && simpleAttack && attackScale > 0 && columns.size() == 1 && !silent && widths.isEmpty()
                && pauseWidths.isEmpty() && changes.isEmpty() && minimumScale == 0 && (hiddenAttacks == null || hiddenAttacks.isEmpty())) {
            double opening = style.barNoteDistance() * (1 + attackScale) / 2;
            // Uniformly magnified sustained notes retain their native duration spring
            // independent of the density setting used by ordinary full-size attacks.
            double density = attackScale == 1 ? 1 : style.density();
            naturalAttack = SustainedAttackSpacing.width(plans, duration, beatUnit, attackScale, opening, stretch,
                    quarters -> pulse(quarters) * RAGGED_SCALE * density);
        }
        if (count > 0) {
            width = new Space(rests.minWidth(bar), 4 + Math.min(8, Math.sqrt(count) * 3), 3);
            spacingCredit = 0;
        } else if (naturalAttack > 0 || silent && restScale > 0 && isFullMeasureRest(plans, duration)) {
            // A centered measure rest or sustained attack has no internal rhythmic columns.
            // Preserve the collision floor while measuring its independent duration spring.
            naturalWidthBars.set(bar);
            if (naturalAttack == 0) centeredRestBars.set(bar);
            double opening = style.barNoteDistance() * (1 + Math.max(restScale, attackScale)) / 2 + score.form().strokes().light();
            double natural = naturalAttack > 0 ? naturalAttack + score.form().strokes().light()
                    : opening + pulse(duration.quarters()) * RAGGED_SCALE * stretch;
            boolean freeRestSpring = naturalAttack == 0 && natural >= minimumWidth;
            natural = Math.max(minimumWidth, natural);
            double floor = Math.min(natural, Math.max(minimumWidth, width.fixed + width.reserve));
            double naturalReserve = Math.min(width.reserve, floor);
            // The minimum measure width is a compression floor. A freely spaced
            // centered rest should retain its duration spring when justified.
            if (freeRestSpring)
                naturalReserve = Math.max(naturalReserve, floor - width.fixed);
            double naturalFixed = floor - naturalReserve;
            width = new Space(naturalFixed, (natural - naturalFixed) / RAGGED_SCALE, naturalReserve);
            spacingCredit = 0;
        }
        // Short bars must still hold their repeat symbol or closing instruction.
        if (minimumWidth > width.fixed + width.reserve) {
            double extra = minimumWidth - width.reserve - width.fixed;
            if (columns.size() == 1 && last != null && last.grace == 0 && !silent && count == 0)
                width = new Space(width.fixed + extra, Math.max(width.reserve, width.rhythmic - extra),
                        width.reserve, width.graceReserve, width.ledgerWeight);
            else width = width.shift(extra);
        }
        return new Grid(offsets, plans, changes, pauseInsets, prefix, width, duration, before,
                underlay.build(offsets, width), minimumScale, spacingCredit,
                hiddenAttacks == null || hiddenAttacks.isEmpty() ? Set.of() : Set.copyOf(hiddenAttacks),
                durationSprings == null || naturalWidthBars.get(bar) ? Map.of() : Map.copyOf(durationSprings));
    }

    private record UnderlayFit(double padding, double terminalChordExtra, double terminalChordAllowance) {}

    private UnderlayFit fitUnderlay(List<Grid> grids, int first, int end, double scale,
                                      double header, List<LyricLayout> lanes, boolean apply, double share) {
        // Planning later systems has no live continuation state. Reserve the header there.
        var cursor = lanes.isEmpty() && first != 0
                ? new Underlay.Cursor(0, lanes, header) : new Underlay.Cursor(header, lanes);
        double padding = 0;
        for (int i = first; i < end; i++) {
            Grid grid = grids.get(i);
            cursor.advance(i == first ? openingFrameWidth(i) : frameWidth(i) + frameHeaderWidth(i));
            if (grid.words == null) {
                cursor.advance(grid.width.at(scale));
                continue;
            }
            var offsets = apply ? new TreeMap<Column, Space>() : null;
            boolean permitOverhang = i + 1 < end && frameWidth(i + 1) == 0 && frameHeaderWidth(i + 1) == 0;
            double extra = grid.words.fit(scale, cursor, offsets, apply ? grid.changes : null,
                    i + 1 == end ? share : 0, permitOverhang);
            padding += extra;
            if (apply) {
                Space width = grid.width.shift(extra);
                grids.set(i, new Grid(offsets, grid.chords, grid.changes, grid.pauseInsets, grid.prefix, width,
                        grid.duration, grid.before, null, 0, grid.spacingCredit, grid.hiddenAttacks));
            }
        }
        double trailingLyrics = cursor.trailingLyricPadding(share);
        if (trailingLyrics > 0) {
            padding += trailingLyrics;
            if (apply) {
                int last = end - 1;
                while (rests.interior(last)) last--;
                Grid grid = grids.get(last);
                grids.set(last, new Grid(grid.spacingOffsets, grid.chords, grid.changes, grid.pauseInsets, grid.prefix,
                        grid.width.shift(trailingLyrics), grid.duration, grid.before, grid.words, grid.minimumScale,
                        grid.spacingCredit, grid.hiddenAttacks, grid.durationSprings));
            }
        }
        return new UnderlayFit(padding, trailingLyrics > 0 ? 0 : cursor.terminalChordExtra(),
                trailingLyrics > 0 ? 0 : cursor.terminalChordAllowance());
    }

    record Justification(double scale, double terminalChordTrim, double raggedTrim) {
        Justification(double scale, double terminalChordTrim) { this(scale, terminalChordTrim, 0); }
    }

    Justification justify(List<Grid> grids, int first, int end, SystemPlan plan,
                           double header, List<LyricLayout> lanes, double[] shared, boolean raggedEnd) {
        double target = plan.padding, fixed = 0, rhythmic = 0, graceReserve = 0, ledgerWeight = 0;
        double allowance = 0, expansionCredit = 0;
        boolean fitColumns = false;
        for (int i = first; i < end; i++) {
            Grid grid = grids.get(i);
            if (!grid.changes.isEmpty()) {
                var inline = inlineClefs(i, grid);
                if (!inline.isEmpty()) {
                    for (ClefSpace clef : inline.values()) allowance += clef.width;
                    grid = grid.withInlineClefs(inline);
                    grids.set(i, grid);
                }
            }
            if (grid.words != null) {
                fitColumns = true;
                expansionCredit += grid.words.expansionCredit();
                allowance += grid.words.bearings();
            }
            target += grid.width.fixed + grid.width.rhythmic * plan.scale;
            graceReserve += grid.width.graceReserve;
            ledgerWeight += grid.width.ledgerWeight;
            fixed += grid.width.fixed;
            rhythmic += grid.width.rhythmic;
        }
        var clefs = new ArrayList<ClefSpace>();
        for (int i = first + 1; i <= end; i++) {
            var boundary = i == end ? plan.trailer : grids.get(i).prefix;
            if (boundary.clefSpace() <= 0 || (i == end ? !score.systemLayout().openingFrames(i).isEmpty() : hasFrameBefore(i))
                    || !score.systemLayout().horizontalAfter(i, grids.size()).isEmpty()) continue;
            var clef = clefSpace(grids.get(i - 1), i, boundary, i == end);
            if (clef == null) continue;
            allowance += clef.width;
            clefs.add(clef);
        }
        double scaleHint = plan.scale;
        if (!plan.compact && end < grids.size() && plan.trailer == Signatures.Boundary.EMPTY
                && score.form().at(end).light() && clefs.isEmpty() && rhythmic > 0) {
            double shift = grids.get(end - 1).endAdjustment(scaleHint, score.form().strokes().light());
            target -= shift;
            scaleHint -= shift / rhythmic;
        }
        if (clefs.isEmpty() && !fitColumns && scaleHint >= 1) {
            if (style.density() > 1 && !plan.compact && !raggedEnd && graceReserve == 0 && ledgerWeight == 0)
                scaleHint = JustifiedDurationSpacing.restore(grids, first, end, target - fixed, rhythmic, scaleHint);
            return new Justification(scaleHint, 0);
        }
        if (clefs.isEmpty() && !fitColumns && ledgerWeight == 0) {
            if (graceReserve == 0) return new Justification(scaleHint, 0);
            if (target <= fixed + graceReserve) throw new StaffFit.NoRoom("Grace notes exceed system width");
            return new Justification((target - fixed - graceReserve) / (rhythmic - graceReserve), 0);
        }
        Space line = new Space(fixed, rhythmic, 0, graceReserve, ledgerWeight);
        if (raggedEnd && clefs.isEmpty() && fitColumns && lyricsOnly(first, end)) {
            double used = line.at(scaleHint) + fitUnderlay(grids, first, end, scaleHint, header, lanes, false, 0).padding();
            if (used <= target + .001) {
                fitUnderlay(grids, first, end, scaleHint, header, lanes, true, 0);
                return new Justification(scaleHint, 0, Math.max(0, target - used));
            }
        }
        double low = 0, high = (target - fixed + allowance) / (rhythmic - expansionCredit);
        for (int step = 0; step < 30; step++) {
            double scale = (low + high) / 2;
            double used = line.at(scale);
            for (ClefSpace clef : clefs) {
                shared[clef.bar] = clef.shared(scale);
                used -= shared[clef.bar];
            }
            // Underlay padding never decreases between a chord and the end
            // of its measure. The unpadded clearance is a safe lower bound.
            if (fitColumns) used += fitUnderlay(grids, first, end, scale, header, lanes, false, shared[end - 1]).padding();
            if (used > target) high = scale;
            else low = scale;
        }
        if (low == 0) throw new StaffFit.NoRoom(fitColumns ? "Text or signatures exceed system width"
                : "Grace notes exceed system width");
        for (ClefSpace clef : clefs) shared[clef.bar] = clef.shared(low);
        var fit = fitColumns ? fitUnderlay(grids, first, end, low, header, lanes, true, shared[end - 1]) : new UnderlayFit(0, 0, 0);
        double spareTail = grids.get(end - 1).finalTrim(low, Barlines.closing(score.form(), end));
        return new Justification(low, Math.min(fit.terminalChordAllowance(), fit.terminalChordExtra() + spareTail));
    }

    private boolean lyricsOnly(int first, int end) {
        boolean found = false;
        for (var staff : score.staves()) {
            for (int bar = first; bar < end; bar++) {
                var measure = staff.get(bar);
                if (measure.directions().stream().anyMatch(d -> d.mark() == Mark.HARMONY || d.mark() == Mark.FIGURED_BASS))
                    return false;
                for (var event : measure.events()) for (var lyric : event.style().lyrics()) {
                    if (lyric.text().isEmpty()) continue;
                    found = true;
                }
            }
        }
        return found;
    }

    // The fixed bearings already include accidentals and dots. Let them
    // occupy part of the flexible gap, retaining the full collision floor.
    // Intervals longer than a quarter can absorb more of the first dot.
    // Use the next attack on any staff, even when the dotted note sustains.
    private static double sharedGap(double flexible, double span, double trailing, double leading) {
        double share = span > 1 ? .75 : .5;
        return Math.min(flexible, .5 * leading + share * Math.min(Chord.DOT_ADVANCE, trailing));
    }

    // A flatter spacing curve gives brief notes more room at normal density.
    // Their glyphs still fit at the same minimum on a crowded written line.
    private static double minimumGap(double gap, double quarters, double bearing) {
        return quarters <= .25 ? bearing : Math.max(bearing, .55 * gap);
    }

    private static final double MIN_AUTO_SCALE = .83;
    private static final double MIN_WRITTEN_SCALE = .68;
    private static final double MIN_ATTACK_SPACE = 2;
    private static final double LEDGER_BIAS = 3;
    private static final double GRACE_GAP = 2.05, GRACE_INTERNAL_GAP = 1.25;
    private static final double FIRST_ATTACK = 1.6;
    private static final double BAR_PADDING = 1;
    private static final double QUARTER_SPACE = 4.8;
    private static final double RAGGED_SCALE = 3.5 / QUARTER_SPACE;

    private double rhythm(double quarters) {
        return Math.max(1.7, pulse(quarters));
    }

    private double pulse(double quarters) {
        // Anchor the quarter note. Each doubling multiplies its gap by the score's spacing ratio.
        return QUARTER_SPACE * Math.pow(quarters, spacingExponent) / style.density();
    }

    static Signatures inline(Bar bar, Time time) {
        return new Signatures(bar.signatures().lowerEntry(time).getValue(), bar.at(time),
                false, bar.heightAt(time), bar.tab(), bar.ruleSpacing());
    }

    record SystemPlan(int end, double left, double header, double scale, double right, boolean compact,
                              double padding, Signatures.Boundary trailer) {
        SystemPlan withRight(double value) {
            return new SystemPlan(end, left, header, scale, value, compact, padding, trailer);
        }
    }

    static boolean changesClef(List<Bar> bars, int end) {
        return !bars.get(end - 1).closing().clef().equals(bars.get(end).opening().clef());
    }

    // A clef occupies only the staff that changes. Check its
    // clearance at the actual scale, including compressed ledger gaps.
    record ClefSpace(int bar, double width, Space end, List<Space> edges) {
        double shared(double scale) {
            double right = end.at(scale);
            double spare = width;
            for (Space edge : edges) spare = Math.min(spare, right - edge.at(scale));
            return Math.max(0, spare);
        }
    }

    // A voice on another staff can keep its rhythm through a clef change.
    // Never borrow the same space twice across successive signatures.
    private Map<Time, ClefSpace> inlineClefs(int index, Grid grid) {
        var result = new TreeMap<Time, ClefSpace>();
        Time from = Time.ZERO;
        for (var entry : grid.changes.entrySet()) {
            Time time = entry.getKey();
            var edges = new ArrayList<Space>();
            double width = 0;
            for (int staff = 0; staff < grid.chords.size(); staff++) {
                Bar bar = score.staves().get(staff).get(index);
                boolean timed = StaffSections.timed(score, staff);
                if (!bar.signatures().containsKey(time) || timed && !reservesTimedInk(staff, index, time, grid.duration)) continue;
                Signatures change = inline(bar, time);
                if (change.current().clef().equals(change.previous().clef())
                        || !change.current().key().sameKey(change.previous().key())
                        || !change.current().meter().equals(change.previous().meter())) {
                    width = 0;
                    break;
                }
                double size = widthScale(staff, score.systemLayout().staffSizeAtEvent(staff, index, time, grid.duration));
                width = Math.max(width, change.width() * size);
                for (Chord chord : grid.chords.get(staff)) {
                    Time onset = chord.event().onset();
                    if (onset.compareTo(from) < 0 || onset.compareTo(time) >= 0 || !reservesNote(bar, chord)
                            || timed && !reservesTimedInk(staff, index, onset, grid.duration)) continue;
                    Space pos = grid.spacingOffsets.get(new Column(chord.event()));
                    double noteSize = widthScale(staff, score.systemLayout().staffSizeAtEvent(staff, index, onset, grid.duration));
                    edges.add(pos.shift((chord.after() + 1.55) * noteSize));
                }
            }
            if (width > 0 && !edges.isEmpty()) result.put(time, new ClefSpace(index, width, entry.getValue(), edges));
            from = time;
        }
        return result;
    }

    private ClefSpace clefSpace(Grid grid, int end, Signatures.Boundary trailer, boolean terminal) {
        if (!terminal && (trailer.entry() > 0 || !score.form().at(end).light()
                || score.form().forwards().contains(end))) return null;
        double width = trailer.clefSpace();
        if (width <= 0 || grid.spacingOffsets.isEmpty() || rests.count(end - 1) != 0 || rests.interior(end - 1))
            return null;
        double minimum = grid.width.reserve - grid.spacingOffsets.lastEntry().getValue().reserve;
        var edges = new ArrayList<Space>();
        for (int staff = 0; staff < grid.chords.size(); staff++) {
            var bars = score.staves().get(staff);
            boolean changed = terminal ? trailer.warnsClef(bars, end) : changesClef(bars, end);
            if (!changed) continue;
            boolean timed = StaffSections.timed(score, staff);
            for (Chord chord : grid.chords.get(staff)) {
                if (!reservesNote(bars.get(end - 1), chord)
                        || timed && !reservesTimedInk(staff, end - 1, chord.event().onset(), grid.duration)) continue;
                Space pos = grid.spacingOffsets.get(new Column(chord.event()));
                double noteSize = score.systemLayout().timedStaffSize().hasStaff(staff)
                        ? score.systemLayout().staffSizeAtEvent(staff, end - 1, chord.event().onset(), grid.duration) : 1;
                edges.add(pos.shift(chord.after() * noteSize + BAR_PADDING + minimum));
            }
        }
        return new ClefSpace(end - 1, width, grid.width, edges);
    }

    boolean hasFrameBefore(int measure) { return !score.systemLayout().horizontalBefore(measure).isEmpty(); }

    double frameWidth(int measure) {
        return HorizontalFrame.span(score.systemLayout().horizontalBefore(measure));
    }

    double openingFrameWidth(int measure) {
        return HorizontalFrame.span(score.systemLayout().openingFrames(measure));
    }

    boolean frameHeader(int measure) {
        var frames = score.systemLayout().horizontalBefore(measure);
        return !frames.isEmpty() && frames.get(frames.size() - 1).header();
    }

    double frameHeaderWidth(int measure) {
        if (!frameHeader(measure)) return 0;
        var header = new Signatures.Header(score, measure, null);
        double width = 0;
        for (int staff = 0; staff < score.staves().size(); staff++)
            width = Math.max(width, header.width(staff) * score.systemLayout().staffSize(staff, measure));
        return width + header.lateColumn();
    }

    private double frameAfter(int boundary, int measures) {
        return HorizontalFrame.span(score.systemLayout().horizontalAfter(boundary, measures));
    }

    private record Opening(double width, double adjustment) {}

    private Opening systemOpening(int first, Grid grid) {
        double header = 0, preferred = 0, minimumHeader = 0;
        var signs = new Signatures.Header(score, first, null);
        for (int staff = 0; staff < score.staves().size(); staff++) {
            var signature = signs.at(staff);
            double factor = score.systemLayout().staffSize(staff, first);
            // The late clef follows a possible opening repeat on every staff.
            double measured = signs.width(staff) * factor;
            header = Math.max(header, measured);
            preferred = Math.max(preferred, measured + signature.openingSpace() * factor);
            minimumHeader = Math.max(minimumHeader, measured - signature.openingInset() * factor);
        }
        var opening = grid.spacingOffsets;
        // Let leading symbols use the open space beside the signatures.
        // A repeat sign needs its own column before those symbols.
        var openingNote = opening.firstEntry();
        double lead = openingNote == null ? 0 : Math.max(0, openingNote.getValue().fixed - FIRST_ATTACK);
        if (openingNote != null && openingNote.getKey().grace > 0) lead += GRACE_GAP;
        if (Barlines.opening(score.form(), first) > 0) minimumHeader = header;
        double adjustment = Math.max(minimumHeader, preferred - lead) - header;
        return new Opening(header + signs.lateColumn(), adjustment);
    }

    private static double breakPenalty(double spare, boolean compact, boolean written, int first, int end,
                                       Signatures.Boundary[] trailers, int[] crossings) {
        double penalty = spare * spare * (spare < 0 ? 2 : 1);
        // If the written line fits at its minimum, splitting it
        // costs more than compressing even a long run of rests.
        if (compact) penalty = Math.min(penalty, .95);
        // Prefer opening a line with a new meter. A lone changed bar
        // followed by another warning meter crowds the end of a line.
        // Keep this preference weaker than adding a system.
        if (written) return penalty;
        if (end > first + 1 && trailers[end].time() > 0) {
            // A meter boundary can absorb a little extra white space.
            if (spare > 0) penalty *= .25;
            penalty += trailers[end - 1].time() > 0 ? .1 : -.1;
        }
        // A slightly loose final line is preferable to a crowded ending.
        if (end == trailers.length - 1) penalty *= spare > 0 ? .75 : 1.25;
        // When two lines fit similarly, prefer the end of a phrase. Cap the
        // cost so tied chords in a large ensemble cannot dominate spacing.
        return penalty + .01 * Math.min(3, crossings[end]);
    }

    /**
     * Work backwards so each candidate can include the best suffix starting at end.
     * Minimize broken keeps first, then line count plus density and phrase penalties.
     * Equal costs favor the later break. Interior bars of grouped rests have no plan.
     */
    SystemPlan[] planSystems(List<Grid> grids, double width, int[] crossings, BarlineGroups.Index groups) {
        int count = grids.size();
        var plans = new SystemPlan[count];
        var costs = new double[count + 1];
        var splitKeeps = new int[count + 1];
        var splitGroups = new int[count + 1];
        var trailers = new Signatures.Boundary[count + 1];
        for (int end = 1; end <= count; end++) trailers[end] = Signatures.Boundary.at(score, end, true);
        int writtenEnd = count, writtenColumns = 0;
        double writtenMinimum = 0;
        for (int first = count - 1; first >= 0; first--) {
            Paper paper = pages.systemArea(first);
            double availableWidth = pages.local() ? paper.width() : width;
            if (first + 1 < count && grids.get(first + 1).before.forced()) {
                writtenEnd = first + 1;
                writtenColumns = 0;
                writtenMinimum = 0;
            }
            if (rests.interior(first)) continue;
            var opening = systemOpening(first, grids.get(first));
            double header = opening.width();
            var insets = score.systemLayout().at(first);
            double printable = availableWidth - paper.left() - paper.right() - insets.right();
            // A part name can scale down. Give the first indivisible measure
            // its minimum clearance before allocating the label margin.
            Grid single = grids.get(first);
            double rules = Barlines.opening(score.form(), first) + Barlines.closing(score.form(), first + 1)
                    + trailers[first + 1].before() + trailers[first + 1].after()
                    + openingFrameWidth(first) + frameAfter(first + 1, count);
            double labelShift = brackets.labelShift(score.names().hasLabel(first));
            double margin = printable - labelShift - header - rules - single.width.fixed - single.width.reserve;
            double indent = Math.min(score.names().indent(first, printable - labelShift, paper), Math.max(0, margin));
            if (score.names().above(first, Math.max(insets.left() - labelShift, indent), paper)) {
                indent = 0;
                labelShift = brackets.labelShift(false);
            }
            double firstIndent = first == 0 || score.systemLayout().sections().at(first) ? Math.min(style.firstSystemIndent(), Math.max(0, margin + labelShift)) : 0;
            double left = paper.left() + Math.max(firstIndent, Math.max(insets.left(), labelShift + indent));
            double capacity = availableWidth - left - paper.right() - insets.right() - header;
            // A written line can clear every individual head yet be too dense
            // to read. Keep the longest readable prefix on its original system.
            // Leave ordinary automatic wrapping and indivisible bars alone.
            writtenColumns += single.spacingOffsets.size();
            writtenMinimum += single.width.fixed + single.width.reserve + openingFrameWidth(first);
            boolean denseLine = (first == 0 ? writtenEnd < count : single.before.forced())
                    && writtenMinimum <= capacity && writtenColumns * MIN_ATTACK_SPACE > capacity;
            // A measure cannot split across lines. On a very narrow staff let chord names
            // use more than one row, while keeping lyric, diagram and figure clearance.
            if (chordBars.get(first) && single.words != null) {
                double room = capacity - rules;
                double required = single.width.at(MIN_WRITTEN_SCALE) + single.words.fit(MIN_WRITTEN_SCALE,
                        new Underlay.Cursor(0, List.of(), header), null, null, 0);
                if (required > room) grids.set(first, grid(first, false));
            }
            double fixed = 0, rhythmic = 0, reserve = 0, spacingCredit = 0;
            Underlay.Cursor underlay = null;
            double padding = 0, leading = 0, minimumScale = 0;
            boolean isolated = true;
            boolean changedMeter = false, framedLine = false;
            int paddedBars = 0, columns = 0;
            costs[first] = Double.POSITIVE_INFINITY;
            splitKeeps[first] = Integer.MAX_VALUE;
            for (int i = first; i < count; i++) {
                Grid next = grids.get(i);
                if (i != first && next.before.forced()) break;
                changedMeter |= next.prefix.time() > 0;
                columns += next.spacingOffsets.size();
                double gap = i == first ? openingFrameWidth(i) : frameWidth(i);
                framedLine |= i == first ? !score.systemLayout().openingFrames(i).isEmpty() : hasFrameBefore(i);
                double headerAfterFrame = i == first ? 0 : frameHeaderWidth(i);
                double prefixWidth = i == first ? 0 : frameHeader(i) ? headerAfterFrame : next.prefix.width();
                fixed += next.width.fixed + gap + prefixWidth
                        + Barlines.opening(score.form(), i) + Barlines.closing(score.form(), i + 1);
                if (underlay == null) leading += gap + headerAfterFrame;
                else underlay.advance(gap + headerAfterFrame);
                rhythmic += next.width.rhythmic;
                spacingCredit += next.spacingCredit;
                reserve += next.width.reserve;
                minimumScale = Math.max(minimumScale, next.minimumScale);
                // Cost the candidate as one line so a new verse can use space
                // before the barline without stealing it from a continuing word.
                if (next.words != null && next.words.hasMarks()) {
                    if (underlay == null) {
                        underlay = new Underlay.Cursor(0, List.of(), header);
                        underlay.advance(leading);
                    }
                    double extra = next.words.fit(MIN_WRITTEN_SCALE, underlay, null, null, 0);
                    padding += extra;
                    fixed += extra;
                } else if (underlay == null) leading += next.width.at(MIN_WRITTEN_SCALE);
                else underlay.advance(next.width.at(MIN_WRITTEN_SCALE));
                if (rests.count(i) == 0) paddedBars++;
                isolated &= next.spacingOffsets.size() == 1 && rests.count(i) == 0 && !naturalWidthBars.get(i);
                if (fixed >= capacity) break;
                int end = i + 1;
                if (rests.interior(end)) continue;
                var trailer = trailers[end];
                double available = capacity - trailer.before() - trailer.after() - frameAfter(end, count);
                if (fixed >= available) continue;
                double scale = (available - fixed) / rhythmic;
                // Keep an authored final line under the same rules as earlier lines.
                boolean written = end < count ? grids.get(end).before.forced()
                        : grids.get(first).before.forced();
                // Only squeeze the part of each gap above its collision minimum.
                // Automatic lines retain some of that flexibility for visual separation.
                double flexible = rhythmic - reserve;
                double room = available - fixed - reserve;
                // Avoid crowding runs of short notes. A complete meter passage
                // can use more of the flexible space to keep its bars together.
                boolean completeMeter = changedMeter && trailer.time() > 0 && trailers[i].time() == 0;
                double fraction = rhythmic < columns * QUARTER_SPACE ? .30 : .20;
                double breathingRoom = completeMeter ? Math.max(.10 * flexible, .075 * reserve)
                        : Math.max(fraction * flexible, .15 * reserve);
                // A single bar cannot break any further. Protect its head
                // clearance even if no extra breathing room remains.
                boolean indivisible = i == first && scale < minimumScale;
                boolean prefix = denseLine && !written && available >= MIN_ATTACK_SPACE * columns;
                boolean compact = underlay == null && scale < Math.max(MIN_AUTO_SCALE, minimumScale) && flexible > 0
                        && room >= (written || indivisible || prefix ? 0 : breathingRoom);
                if (i > first && !compact && scale < (written ? MIN_WRITTEN_SCALE : MIN_AUTO_SCALE)) {
                    if (scale < MIN_WRITTEN_SCALE && fixed + reserve > capacity) break;
                    continue;
                }
                // Compare densities before sharing space with neighboring symbols.
                double spare = (available - fixed - rhythmic - spacingCredit) / available;
                double penalty = breakPenalty(spare, compact, written, first, end, trailers, crossings);
                double trim = 0;
                if ((end == count || score.systemLayout().sections().at(end)) && scale > 1) {
                    // Include instrument labels and signatures in the occupied fraction.
                    // Exclude the header gap, bar-end padding and closing rule.
                    double occupied = left - paper.left() + header - Signatures.GAP + fixed - paddedBars * BAR_PADDING
                            - Barlines.closing(score.form(), end);
                    boolean singleAttacks = isolated && underlay == null;
                    double ragged = Math.max(RAGGED_SCALE, minimumScale);
                    occupied += singleAttacks ? reserve : rhythmic * ragged;
                    // A frame occupies print width even when there are no
                    // attacks alongside it. Compare the full ragged footprint,
                    // including a trailing frame outside the last staff rule.
                    double raggedScale = singleAttacks
                            ? Math.max(MIN_WRITTEN_SCALE, Math.min(1, rhythm(2) * paddedBars / rhythmic)) : ragged;
                    double raggedTrim = underlay == null ? next.finalTrim(raggedScale, Barlines.closing(score.form(), end)) : 0;
                    if (centeredRestBars.get(i) && underlay == null) {
                        // The entire centered-rest measure contributes to the fill
                        // decision. A conventional final rule fits inside its width.
                        if (score.form().at(end) == Form.Rule.FINAL)
                            raggedTrim = Math.min(Barlines.closing(score.form(), end), BarlineStyle.DEFAULT.endWidth());
                        occupied = left - paper.left() + header - Signatures.GAP + fixed + rhythmic * raggedScale
                                - raggedTrim;
                    }
                    if (framedLine || !score.systemLayout().horizontalAfter(end, count).isEmpty())
                        occupied = left - paper.left() + header + fixed + rhythmic * raggedScale - raggedTrim
                                + trailer.before() + trailer.after() + frameAfter(end, count);
                    // The compressed break-planning pad can disappear at natural rhythmic spacing.
                    double raggedPadding = underlay == null || !lyricsOnly(first, end) ? padding
                            : fitUnderlay(grids, first, end, raggedScale, header, List.of(), false, 0).padding();
                    occupied += raggedPadding - padding;
                    if (occupied < printable * score.lastSystemFillLimit()) {
                        scale = raggedScale;
                        trim = raggedTrim;
                    }
                }
                double cost = 1 + penalty + costs[end];
                if (compact && written && i > first && available < MIN_ATTACK_SPACE * columns) cost += 2;
                // First minimize violations of explicit keeps. A run too wide for one
                // system can still split at its best feasible boundary.
                int splits = splitKeeps[end];
                if (end < count && grids.get(end).before == Break.KEEP) splits++;
                // A beam or tremolo loses its connecting strokes at a line break.
                // Keep authored constraints first, then minimize lost connections.
                int lost = splitGroups[end] + (groups.crosses(end) ? 1 : 0);
                if (splits < splitKeeps[first] || splits == splitKeeps[first]
                        && (lost < splitGroups[first] || lost == splitGroups[first] && (prefix || cost <= costs[first]))) {
                    splitGroups[first] = lost;
                    splitKeeps[first] = splits;
                    costs[first] = cost;
                    double right = left + header + fixed + rhythmic * scale - trim;
                    // Adjust only after choosing the break. Give unused header
                    // space back to the rhythmic gaps, keeping the right edge.
                    double floor = Math.max(minimumScale, MIN_WRITTEN_SCALE);
                    double surplus = compact ? room : Math.max(0, scale - floor) * rhythmic;
                    double extra = trim == 0 ? Math.min(opening.adjustment(), surplus) : 0;
                    if (compact) scale = (room - extra) / flexible;
                    else scale -= extra / rhythmic;
                    plans[first] = new SystemPlan(end, left, header + extra, scale, right, compact, padding, trailer);
                }
            }
            if (plans[first] == null) throw new StaffFit.NoRoom("Measure too wide for page");
        }
        return plans;
    }
}
