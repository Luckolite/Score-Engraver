package org.scoreengraver;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.scoreengraver.HorizontalLayout.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Scene.*;

/** Composes measured systems into continuous scenes or printable pages. */
public final class Layout {
    /** Default width for continuous scrolling in staff spaces. */
    public static final double DEFAULT_WIDTH = 114;
    private final Paper basePaper;
    private final PageAreas pageAreas;
    private final double staffDistance;
    private final List<Ink> ink = new ArrayList<>();
    private final List<Anchor> anchors = new ArrayList<>();
    private final Score score;
    private final RestGroups rests;
    private final SystemDirections systemDirections;
    private final Set<String> nativePedalBreakEnds;
    private final StaffGroups.Columns groups;
    private final CrossBeams cross = new CrossBeams();
    private final Arpeggios arpeggios = new Arpeggios();
    private final List<Pagination.SystemBox> boxes = new ArrayList<>();

    public static List<Pagination.Page> pages(Score score, double width, double height) {
        return pages(score, new Paper(width, height, 4, 4, 6, 6, Paper.LETTER.spaceMm()));
    }

    public static List<Pagination.Page> pages(Score score, Paper paper) {
        return pages(score, paper, Pagination.Fill.SOURCE);
    }

    public static List<Pagination.Page> pages(Score score, Paper paper, Pagination.Fill fill) {
        return pages(score, paper, fill, Pagination.Turns.SOURCE);
    }

    public static List<Pagination.Page> pages(Score score, Paper paper, Pagination.Fill fill, Pagination.Turns turns) {
        var windows = turns == Pagination.Turns.RESTS ? TurnWindows.measure(score) : TurnWindows.NONE;
        return prepare(score, paper, fill, windows).pages(fill, windows);
    }

    record Prepared(Scene scene, List<Pagination.SystemBox> boxes, Paper paper, Numbering numbering, SystemLayout hints) {
        List<Pagination.Page> pages() { return pages(Pagination.Fill.SOURCE); }
        List<Pagination.Page> pages(Pagination.Fill fill) {
            return pages(fill, TurnWindows.NONE);
        }
        List<Pagination.Page> pages(Pagination.Fill fill, TurnWindows windows) {
            return Pagination.fit(scene, boxes, paper, numbering, hints, fill, windows);
        }
    }

    static Prepared prepare(Score score, Paper paper) {
        return prepare(score, paper, Pagination.Fill.SOURCE, TurnWindows.NONE);
    }

    private static Score framePaper(Score score, Paper paper) {
        var hints = score.systemLayout().forPageSpace(score.paper().spaceMm(), paper.spaceMm());
        if (hints == score.systemLayout()) return score;
        return new Score(score.staves(), score.groups(), score.joinedBarlines(), score.paper(), score.form(),
                score.credits(), score.numbering(), score.names(), score.visibility(), score.spacingRatio(),
                score.lastSystemFillLimit(), hints, score.mensurstriche(), score.horizontalStyle(), score.forwardExtents());
    }

    static Prepared prepare(Score score, Paper paper, Pagination.Fill fill, TurnWindows windows) {
        score = framePaper(score, paper);
        PageAreas areas = PageAreas.resolve(score, paper);
        Prepared full = prepare(score, paper, areas);
        while (areas.local()) {
            PageAreas resolved = areas.finish(full.pages(fill, windows));
            if (resolved == areas) break;
            areas = resolved;
            full = prepare(score, paper, areas);
        }
        return full;
    }

    private static Prepared prepare(Score score, Paper paper, PageAreas areas) {
        Prepared full = prepare(score, paper, areas, null);
        if (score.visibility() != StaffVisibility.FIT || score.staves().size() == 1) return full;
        BitSet compact = Pagination.overfull(full.boxes(), paper, score.numbering().pageNumbers());
        return compact.isEmpty() ? full : prepare(score, paper, areas, compact);
    }

    private static Prepared prepare(Score score, Paper paper, PageAreas areas, BitSet compact) {
        Layout layout = new Layout(score, 10, paper.systemArea(), areas);
        Scene scene = layout.systems(paper.width(), true, null, null, compact);
        var adjustments = Pagination.staffAdjustments(layout.boxes, paper, score.systemLayout(), layout.staffDistance - 4, score.numbering().pageNumbers());
        var minimums = EnsembleSpacing.measurements(layout.boxes, paper, score.systemLayout(), score.numbering().pageNumbers(), adjustments);
        if (minimums != null) {
            var measured = new Layout(score, 10, paper.systemArea(), areas);
            var measurement = measured.systems(paper.width(), true, null, minimums, compact);
            var weighted = EnsembleSpacing.adjustments(measured.boxes, paper, score.systemLayout(), score.numbering().pageNumbers(), adjustments);
            if (weighted != null) {
                layout = measured;
                scene = measurement;
                adjustments = weighted;
            }
        }
        double[] compression = null;
        for (int pass = 0; pass < 2; pass++) {
            compression = Pagination.compression(layout.boxes, paper, score.systemLayout(), compression, score.numbering().pageNumbers());
            if (compression == null && (pass > 0 || adjustments == null)) break;
            layout = new Layout(score, 10, paper.systemArea(), areas);
            scene = layout.systems(paper.width(), true, compression, adjustments, compact);
        }
        var prepared = new Prepared(scene, List.copyOf(layout.boxes), paper, score.numbering(), score.systemLayout());
        return spreadFixed(prepared, score, paper, areas, compact, adjustments, compression);
    }

    private static Prepared spreadFixed(Prepared original, Score score, Paper paper, PageAreas areas, BitSet compact,
                                        Pagination.StaffAdjustment[] adjustments, double[] compression) {
        if (!EnsembleSpacing.fixedEligible(original.boxes(), paper)) return original;
        var turns = Pagination.sourceTurns(original.boxes(), paper, score.numbering(), score.systemLayout());
        var plan = EnsembleSpacing.fixedPlan(original.boxes(), turns, paper, score.systemLayout());
        var minimum = EnsembleSpacing.measurements(original.boxes(), paper, plan, adjustments);
        if (minimum == null) return original;
        var measured = new Layout(score, 10, paper.systemArea(), areas);
        measured.systems(paper.width(), true, null, minimum, compact);
        if (measured.boxes.size() != original.boxes().size()) return original;
        for (int i = 0; i < measured.boxes.size(); i++) {
            var row = measured.boxes.get(i);
            var prior = original.boxes().get(i);
            if (row.first() != prior.first() || row.end() != prior.end()) return original;
        }
        var spread = EnsembleSpacing.adjustments(measured.boxes, paper, score.systemLayout(),
                score.numbering().pageNumbers(), plan, adjustments);
        if (spread == null) return original;
        var expanded = new Layout(score, 10, paper.systemArea(), areas);
        double[] retained = compression == null ? null : compression.clone();
        if (retained != null) for (int i = 0; i < retained.length; i++)
            if (spread[i] != null && spread[i].spreadLevel() != null) retained[i] = 0;
        var expandedScene = expanded.systems(paper.width(), true, retained, spread, compact);
        var candidate = new Prepared(expandedScene, List.copyOf(expanded.boxes), paper, score.numbering(), score.systemLayout());
        return turns.equals(Pagination.sourceTurns(candidate.boxes(), paper, score.numbering(), score.systemLayout())) ? candidate : original;
    }

    private Layout(Score score, double staffDistance, Paper paper, PageAreas pages) {
        this.basePaper = paper;
        this.pageAreas = pages;
        this.score = score;
        rests = new RestGroups(score);
        systemDirections = new SystemDirections(score);
        nativePedalBreakEnds = NativePedal.linkedDownbeatEnds(score);
        groups = new StaffGroups.Columns(score.groups(), score.staves().size());
        this.staffDistance = staffDistance;
    }

    public static Scene engrave(Score score, double width) {
        score = framePaper(score, Paper.LETTER);
        return new Layout(score, 16, Paper.LETTER, PageAreas.resolve(score, Paper.LETTER)).systems(width, false, null, null, null);
    }

    private void measure(Bar bar, Grid grid, double scale, double origin, double span, double measureStart,
                         int staff, int i, double top, LyricLayout lyrics, Expressions marks, TupletLayout tuplets,
                         Barlines barlines, Curves curves, double factor, BarlineGroups joins, boolean first, List<Direction> directions, StaffSections sections,
                         Map<Time, Double> meterAnchors) {
        boolean timed = sections.timed(staff);
        boolean timedSize = score.systemLayout().timedStaffSize().hasStaff(staff);
        Time writtenDuration = timedSize ? score.measureDuration(i) : grid.duration();
        var runs = timed ? sections.runs(staff, i) : List.<TimedStaffDisplay.Run>of();
        int noteStart = anchors.size();
        if (bar.repeat() != null) {
            int signStart = ink.size();
            double boundary = barlines.center(i + 1, false, staff) / factor;
            MeasureRepeats.draw(ink, anchors, bar, staff, i, top, origin / factor, span / factor, boundary);
            if (timedSize) {
                Time printTime = bar.repeat().length() == 1 ? bar.opening().meter().duration().scaled(1, 2) : writtenDuration;
                double relative = score.systemLayout().staffSizeAtEvent(staff, i, printTime, writtenDuration) / factor;
                double center = bar.repeat().length() == 1 ? (origin + span / 2) / factor : boundary;
                var coordinates = new StaffCoordinates(center, top, relative);
                for (int index = signStart; index < ink.size(); index++) ink.set(index, coordinates.ink(ink.get(index)));
                for (int index = noteStart; index < anchors.size(); index++) {
                    var anchor = anchors.get(index);
                    Time onset = bar.events().get(anchor.index()).onset();
                    var eventCoordinates = new StaffCoordinates(anchor.x(), top, score.systemLayout().staffSizeAtEvent(staff, i, onset, writtenDuration) / factor);
                    anchors.set(index, eventCoordinates.anchor(anchor));
                }
            }
            if (timed) {
                boolean signVisible = bar.repeat().length() == 1
                        ? sections.printsAtEvent(staff, i, bar.opening().meter().duration().scaled(1, 2))
                        : sections.boundary(staff, i + 1);
                if (!signVisible) ink.subList(signStart, ink.size()).clear();
            }
        } else {
            var tabDurations = bar.tab() ? TabDurations.start(bar.tabStyle(), score.staves().get(staff), i, first) : null;
            if (tabDurations != null && timed && !first && !sections.printsBeforeEnd(staff, i - 1))
                tabDurations.restart();
            new Notation(ink, anchors, staff, i, top, cross, tuplets, curves, factor, joins, score.systemLayout().lines(),
                    score.systemLayout().rulesAt(staff, i),
                    tabDurations)
                    .draw(bar, grid.chords().get(staff),
                    (origin + span / 2) / factor, (origin + span) / factor,
                    event -> (origin + grid.offsets().get(new Column(event)).at(scale)) / factor, runs,
                    timedSize ? event -> score.systemLayout().staffSizeAtEvent(staff, i, bar.printTime(event), writtenDuration) / factor : null);
        }
        var notes = anchors.subList(noteStart, anchors.size());
        if (bar.repeat() == null) lyrics.measure(bar, notes, grid.duration(),
                time -> !timed || sections.printsAtEvent(staff, i, time), factor, pageAreas.at(i).spaceMm());
        Set<Column> emittedSideFingerings = Fingering.hasSide(bar) ? new java.util.HashSet<>() : Set.of();
        for (Direction d : directions) {
            if (timed && !spanDirection(d) && !sections.printsAtEvent(staff, i, d.time())) continue;
            if (Fingering.sideAttached(d.mark())) {
                if (d.eventIndex() < 0 || bar.repeat() != null) continue;
                Event event = bar.events().get(d.eventIndex());
                Column column = new Column(event);
                if (!emittedSideFingerings.add(column)) continue;
                int eventIndex = d.eventIndex();
                Anchor target = notes.stream().filter(note -> note.index() == eventIndex).findFirst().orElse(null);
                if (target == null) continue;
                var coordinates = new StaffCoordinates(target.x(), top, target.staffScale());
                for (var mark : Fingering.sidePlan(bar, grid.chords().get(staff), column,
                        target.staffScale() * factor, pageAreas.at(i).spaceMm()))
                    ink.add(coordinates.ink(mark.label(target.x(), top)));
                continue;
            }
            double at = (origin + grid.position(d.time(), scale, span)) / factor;
            double beatAt = at;
            double labelAnchor = Double.NaN;
            boolean nativeExpression = d.mark() == Mark.EXPRESSION && d.placement().minimumDistance() != null;
            boolean nativeTempo = d.mark() == Mark.TEMPO && d.placement().minimumDistance() != null;
            Double tempoMeter = nativeTempo ? meterAnchors.get(d.time()) : null;
            boolean noteAnchoredText = d.mark() == Mark.NAVIGATION_WORDS || nativeExpression || nativeTempo
                    || d.mark() != Mark.TEMPO && (d.content().hasNativeMusic() || NativeTextSymbol.of(d) != null);
            if (d.mark() == Mark.OCTAVE_END && d.time().equals(Time.ZERO)) {
                // Stop inside the previous bar, before any courtesy clef or repeat sign.
                double previous = origin - Barlines.opening(score.form(), i) - grid.prefix().width()
                        - Barlines.closing(score.form(), i);
                at = previous / factor - .45;
            } else if (Navigation.closing(d.mark()) && (d.time().equals(Time.ZERO) || d.time().compareTo(grid.duration()) >= 0)) {
                at = barlines.center(i + 1, false, staff) / factor;
            } else if (Navigation.opening(d.mark()) && d.time().equals(Time.ZERO)) {
                at = (first && d.mark() == Mark.REPEAT_OPEN_MARKER ? measureStart : barlines.center(i, true, staff)) / factor;
            } else if (d.mark() == Mark.BREATH) {
                at = (origin + grid.breath(Column.afterPause(bar, d), scale, span)) / factor;
            } else if (d.mark() == Mark.LEFT_FERMATA || d.mark() == Mark.RIGHT_FERMATA) {
                boolean opening = d.mark() == Mark.LEFT_FERMATA;
                at = barlines.center(opening ? i : i + 1, opening, staff) / factor;
            } else if (d.mark() == Mark.FREE_SYMBOL && d.eventIndex() >= 0) {
                Anchor note = null;
                for (Anchor anchor : notes) if (anchor.index() == d.eventIndex()) {
                    note = anchor;
                    break;
                }
                if (note == null) continue;
                at = NativeSymbol.noteLeft(bar, bar.events().get(note.index()), note);
                d = NativeSymbol.atNote(d, note, top);
            } else if (tempoMeter != null) {
                labelAnchor = tempoMeter;
            } else if (d.mark() == Mark.FREE_SYMBOL || noteAnchoredText || !bar.tab() && (d.mark() == Mark.INSTRUMENT_CHANGE
                    || d.mark() == Mark.REHEARSAL && d.placement().minimumDistance() != null
                    && !d.time().equals(Time.ZERO))) {
                double firstHead = Double.POSITIVE_INFINITY;
                for (Anchor anchor : notes) {
                    Event note = bar.events().get(anchor.index());
                    if (note.visible() && !note.grace() && note.onset().equals(d.time())) {
                        if ((d.mark() == Mark.FREE_SYMBOL || noteAnchoredText) && (note.step() != null || !bar.tab()))
                            firstHead = Math.min(firstHead, NativeSymbol.noteLeft(bar, note, anchor));
                        else if (note.step() != null)
                            firstHead = Math.min(firstHead, anchor.headX() - note.printedHeadRadius() * note.headScale());
                    }
                }
                if (Double.isFinite(firstHead))
                    at = firstHead + (noteAnchoredText ? 0 : switch (d.mark()) {
                        case FREE_SYMBOL -> 0;
                        case REHEARSAL -> Expressions.REHEARSAL_NOTE_OFFSET;
                        default -> .5;
                    });
                if (nativeExpression || nativeTempo) {
                    labelAnchor = at;
                    at = beatAt;
                }
            } else if (d.mark() == Mark.STICKING && d.eventIndex() < 0) {
                for (Anchor anchor : notes) {
                    Event event = bar.events().get(anchor.index());
                    if (event.visible() && !event.grace() && event.onset().equals(d.time())) {
                        at = anchor.headX();
                        break;
                    }
                }
            } else if (d.mark() == Mark.FERMATA && d.eventIndex() < 0) {
                // Native fermatas precede the event at the cursor. A full rest
                // has a printed centre independent of its playback column.
                for (Anchor anchor : notes) {
                    Event event = bar.events().get(anchor.index());
                    if (event.visible() && !event.grace() && event.onset().equals(d.time())) {
                        at = anchor.headX();
                        d = d.withStyle(d.style().withSize(d.style().size() * event.chordScale()));
                        break;
                    }
                }
            } else if (d.eventIndex() >= 0 && d.extension() != null && d.extension().action().closes()) {
                // A MusicXML wavy-line stop includes the note it is attached to.
                var event = bar.events().get(d.eventIndex());
                at = (origin + grid.position(event.onset().plus(event.duration()), scale, span)) / factor;
            } else if (d.eventIndex() >= 0) {
                for (Anchor anchor : notes) {
                    if (anchor.index() != d.eventIndex()) continue;
                    at = anchor.headX();
                    if (d.mark() == Mark.FERMATA) {
                        Event event = bar.events().get(anchor.index());
                        d = d.withStyle(d.style().withSize(d.style().size() * event.chordScale()));
                    }
                    break;
                }
            }
            barlines.direction(marks, directionAtStaff(d, staff, i, factor, writtenDuration), at, measureStart, i, staff, score, factor, labelAnchor);
        }
    }

    private Direction directionAtStaff(Direction direction, int staff, int measure, double factor, Time duration) {
        double effective = score.systemLayout().timedStaffSize().hasStaff(staff)
                ? score.systemLayout().staffSizeAtEvent(staff, measure, direction.time(), duration) : factor;
        return StaffDirectionSizing.atRow(direction, factor, effective, pageAreas.at(measure).spaceMm());
    }

    private void scaleLocalInk(int first, double relative) {
        if (relative == 1) return;
        var coordinates = new StaffCoordinates(0, 0, relative);
        for (int i = first; i < ink.size(); i++) ink.set(i, coordinates.ink(ink.get(i)));
    }

    private static boolean spanDirection(Direction direction) {
        return direction.extension() != null || switch (direction.mark()) {
            case CRESCENDO, DIMINUENDO, STOP, WEDGE_CONTINUE, OCTAVE, OCTAVE_END, OCTAVE_CONTINUE -> true;
            default -> false;
        };
    }

    private static double staffBoundary(Grid grid, Time time, Time duration, double scale, double span, java.util.Map<Time, Double> ruleWidths) {
        if (grid.duration().equals(Time.ZERO) || grid.spacingOffsets().isEmpty())
            return duration.equals(Time.ZERO) ? 0 : span * time.quarters() / duration.quarters();
        return grid.staffBoundary(time, scale, span, ruleWidths);
    }

    private static void appendRules(List<Ink> ink, Bar bar, StaffRules pattern, double left, double right,
                                    double top, double thickness) {
        appendRules(ink, bar, pattern, Time.ZERO, left, right, top, thickness);
    }

    private static void appendRules(List<Ink> ink, Bar bar, StaffRules pattern, Time time, double left, double right,
                                    double top, double thickness) {
        appendRules(ink, bar, pattern, time, left, right, top, thickness, 1);
    }

    private static void appendRules(List<Ink> ink, Bar bar, StaffRules pattern, Time time, double left, double right,
                                    double top, double thickness, double factor) {
        int count = bar.linesAt(time);
        pattern = bar.lineRulesAt(time, pattern);
        for (int i = 0; i < count; i++) {
            int numberFromBottom = count - i;
            double stroke = pattern.width(numberFromBottom, thickness);
            if (stroke == 0) continue;
            double line = top + (bar.ruleInsetAt(time) + i * bar.ruleSpacing()) * factor;
            var style = pattern.patterns().getOrDefault(numberFromBottom, StrokePattern.SOLID);
            if (factor != 1 && !style.solid()) style = new StrokePattern(style.ink() * factor, style.gap() * factor, style.cap());
            ink.add(new Line(left, line, right, line, stroke * factor, LineRole.STAFF, style));
        }
    }

    private static void endRules(List<Ink> ink, int from, double right) {
        for (int i = from; i < ink.size(); i++) {
            Line rule = (Line) ink.get(i);
            ink.set(i, new Line(rule.x(), rule.y(), right, rule.endY(), rule.thickness(), rule.role(), rule.stroke()));
        }
    }

    private int ordinaryStaves(int first, int end, BitSet occupied, boolean sourcePaper) {
        int count = score.staves().size();
        if (!sourcePaper || count != occupied.cardinality()) return 0;
        var hints = score.systemLayout();
        if (count > 1 && (!hints.gaps().isEmpty() || hints.hasStaffSizes() || !hints.spacers().isEmpty())) return 0;
        for (var staff : score.staves())
            if (staff.subList(first, end).stream().anyMatch(bar -> bar.lines() != 5 || bar.tab() || bar.hasLineChanges())) return 0;
        return count;
    }

    private static boolean currentSectionHasHeaderMarks(List<Bar> bars, int first, int end) {
        for (int i = first; i < end; i++) {
            Bar bar = bars.get(i);
            for (Signature signature : bar.signatures().values())
                if (signature.ambitus() != null) return true;
            for (Direction direction : bar.directions())
                if (direction.mark() == Mark.REHEARSAL && direction.time().equals(Time.ZERO)
                        && direction.placement().minimumDistance() != null) return true;
        }
        return false;
    }

    private double maxHeight(List<Bar> bars, int staff, int first, int end, double factor) {
        double height = 0;
        boolean timed = score.systemLayout().timedStaffSize().hasStaff(staff);
        for (int i = first; i < end; i++) {
            Bar bar = bars.get(i);
            double current = timed ? StaffLineRuns.maxHeight(bar,
                    score.systemLayout().staffSizeRuns(staff, i, score.measureDuration(i))) / factor
                    : bar.hasLineProfiles() ? bar.maxHeight(score.measureDuration(i)) : bar.height();
            height = Math.max(height, current);
        }
        return height;
    }

    private Expressions.Extent finishSection(List<Bar> bars, int staff, StaffSections sections, int first, int end, boolean rowEnd,
                                              double left, double right, double top, double width, double tempoRight, double tieLeft,
                                              double factor, int inkStart, int expressionStart, int headerStart, double headerPadding, int anchorStart, double nativeChordLeft, double nativeChordRight, boolean preciseSkyline, TupletLayout tuplets,
                                              Expressions marks, LyricLayout lyrics, Curves curves) {
        Bar start = bars.get(first);
        double height = maxHeight(bars, staff, first, end, factor);
        tuplets.draw(ink, inkStart, top, height, left, right);
        var line = new Curves.SystemLine(left, right, top, height, start.ruleSpacing(),
                anchors.subList(anchorStart, anchors.size()), new ArrayList<>(ink.subList(inkStart, ink.size())), tieLeft);
        curves.draw(line, first, end, ink, marks, cross.slurRecorder(staff, factor), factor, pageAreas.at(first).spaceMm());
        // Closing directions at the next downbeat belong to the previous fragment.
        if (end < bars.size()) {
            for (Direction d : systemDirections.at(staff, end, sections))
                if (d.time().equals(Time.ZERO) && (d.mark() == Mark.STOP || d.mark() == Mark.OCTAVE_END
                        || d.eventIndex() < 0 && d.extension() != null
                        && d.extension().action().closes()
                        && !(rowEnd && NativePedal.linkedClose(d, nativePedalBreakEnds)
                                && StaffSections.sourceAttack(score, staff, end, Time.ZERO))))
                    marks.add(score.systemLayout().timedStaffSize().hasStaff(staff)
                            ? StaffDirectionSizing.atRow(d, factor, score.systemLayout().staffSizeBeforeEnd(staff, end - 1, score.measureDuration(end - 1)),
                                    pageAreas.at(end - 1).spaceMm()) : d, right - .45);
        }
        if (headerStart < expressionStart) marks.numberHeader(ink.subList(headerStart, Math.min(inkStart, expressionStart)));
        var extent = marks.finish(ink, expressionStart, left, right, top, height, width, tempoRight, headerPadding, lyrics.active(), nativeChordLeft, nativeChordRight, preciseSkyline, factor, pageAreas.at(first).spaceMm());
        var lyricHeader = lyrics.active() && headerStart < expressionStart
                ? ink.subList(headerStart, Math.min(inkStart, expressionStart)).stream()
                        .filter(Glyph.class::isInstance).map(Glyph.class::cast).filter(g -> g.clefWidth() > 0)
                        .collect(JavaCompat.immutableList()) : java.util.List.<Glyph>of();
        return lyrics.draw(ink, extent, left, right, top, top + height, lyricHeader);
    }

    private double frameBox(int measure, SystemLayout.FrameGroup group, double top, double width, Paper paper) {
        int firstInk = ink.size(), firstAnchor = anchors.size();
        double bottom = Heading.standalone(ink, group.frames(), top, paper, width);
        boxes.add(new Pagination.SystemBox(measure, measure, group.pageBefore(), top, bottom, 2,
                firstInk, ink.size(), firstAnchor, firstAnchor, 0, 0, 0, 0, false, 0, null, StaffSpacers.Edge.NONE,
                pageAreas.local() ? pageAreas.at(measure) : null));
        return bottom;
    }

    private double horizontalBox(int measure, SystemLayout.HorizontalGroup group, double top,
                                 double left, double width, Paper paper) {
        int firstInk = ink.size(), firstAnchor = anchors.size();
        double rowTop = top;
        if (!group.leadingFrames().isEmpty()) {
            rowTop = Heading.standalone(ink, group.leadingFrames(), top, paper, width);
            var last = group.leadingFrames().get(group.leadingFrames().size() - 1);
            if (!last.nativeGaps()) rowTop += Math.max(0, last.interFrameGap() - last.bottomGap());
        }
        int bar = Math.min(measure, score.staves().get(0).size() - 1);
        int count = score.staves().size();
        var shown = new BitSet(count);
        for (int staff = 0; staff < count; staff++)
            if (score.systemLayout().display(staff, bar, bar + 1) == SystemLayout.StaffDisplay.SHOW) shown.set(staff);
        if (shown.isEmpty()) shown.set(0);
        double[] tops = new double[count], bottoms = new double[count];
        double bottom = rowTop;
        int previous = -1;
        for (int staff = shown.nextSetBit(0); staff >= 0; staff = shown.nextSetBit(staff + 1)) {
            if (previous >= 0) {
                var spacing = paper.spacing().staves();
                double gap = spacing == null ? Math.max(2, staffDistance - (bottoms[previous] - tops[previous]))
                        : spacing.gap(score.braced(previous, staff), 0);
                bottom += gap;
            }
            tops[staff] = bottom;
            bottom += score.staves().get(staff).get(bar).height() * score.systemLayout().staffSize(staff, bar);
            bottoms[staff] = bottom;
            previous = staff;
        }
        for (var frame : group.frames()) bottom = Math.max(bottom, rowTop + frame.naturalHeight(paper));
        double labelEdge = left - groups.labelShift(score.names().hasLabel(measure));
        score.names().draw(ink, measure, labelEdge, labelEdge - paper.left(), tops, bottoms, shown, paper);
        new HorizontalFrame.Placement(group.frames(), left).draw(ink, rowTop, bottom, paper, paper.left(), width - paper.right());
        // A horizontal-only row has normal system spacing and no playback anchors.
        boxes.add(new Pagination.SystemBox(measure, measure, group.pageBefore(), top, bottom, 2,
                firstInk, ink.size(), firstAnchor, firstAnchor, 1, rowTop - top, 0, 0, false, 0,
                group.leadingFrames(), StaffSpacers.Edge.NONE, pageAreas.local() ? pageAreas.at(measure) : null));
        return bottom;
    }

    private Scene systems(double sourceWidth, boolean paged, double[] compression, Pagination.StaffAdjustment[] adjustments,
                          BitSet compact) {
        if (!Double.isFinite(sourceWidth) || sourceWidth < 30) throw new StaffFit.NoRoom("Page too narrow");
        var lyrics = LyricLayout.forScore(score);
        var horizontal = new HorizontalLayout(score, pageAreas, rests, arpeggios, groups, lyrics);
        var grids = horizontal.measure();
        // With written turns, give spare height to the space between systems.
        // Automatic pagination uses the roomier clearance when costing page breaks.
        boolean sourcePaper = basePaper.equals(score.paper().systemArea());
        boolean fixedPages = paged && basePaper.spacing().staves() == null
                && grids.stream().skip(1).anyMatch(grid -> grid.before() == Break.PAGE);
        var bridges = new CrossSlurs(score);
        var crossTuplets = new CrossTuplets(score);
        var curves = bridges.local;
        var groupIndex = new BarlineGroups.Index(grids, score);
        SystemPlan[] plans = horizontal.planSystems(grids, sourceWidth, bridges.crossings(grids.size()), groupIndex);
        double[] shared = new double[grids.size()];
        double[] origins = score.systemLayout().hasStaffSizes() ? new double[grids.size()] : null;
        double y = 10, previousBottom = 0, previousRule = 0;
        Skyline previous = null;
        int count = score.staves().size();
        boolean writtenSoloLyrics = sourcePaper && paged && count == 1 && lyrics.get(0).below()
                && grids.stream().skip(1).anyMatch(grid -> grid.before() == Break.PAGE);
        List<Expressions> expressions = new ArrayList<>();
        for (int i = 0; i < count; i++) expressions.add(new Expressions());
        Paper priorArea = null;
        Heading heading = null;
        for (int first = 0; first < grids.size();) {
            Paper sheet = pageAreas.at(first);
            Paper paper = pageAreas.local() ? pageAreas.systemArea(first) : basePaper;
            double width = pageAreas.local() ? paper.width() : sourceWidth;
            if (!paper.equals(priorArea)) {
                if (priorArea != null) previous = null;
                heading = new Heading(score.credits(), paper, width);
                priorArea = paper;
            }
            var frameGroups = score.systemLayout().frameGroups(first, false);
            boolean horizontalRows = !score.systemLayout().horizontalIndependent(first, grids.size()).isEmpty();
            var attachedFrames = paged || horizontalRows ? frameGroups.attached() : score.systemLayout().framesAt(first);
            for (var row : score.systemLayout().independentFrames(first, false)) {
                if (row instanceof SystemLayout.FrameGroup group) {
                    if (!paged && !horizontalRows) continue;
                    previousBottom = frameBox(first, group, Math.max(y, previousBottom + 2), width, paper);
                } else if (row instanceof SystemLayout.HorizontalGroup group) {
                    previousBottom = horizontalBox(first, group, Math.max(y, previousBottom + 2), plans[first].left(), width, paper);
                }
                if (horizontalRows) {
                    previousRule = previousBottom;
                    previous = null;
                }
                y = previousBottom + 4;
            }
            int firstInk = ink.size(), firstAnchor = anchors.size();
            Pagination.FrameInk frameInk = null;
            double inkTop = y, minimumGap = 0, placementGap = 0, lyricSpread = 0;
            int flexibleGaps = 0;
            var adjustment = adjustments == null ? null : adjustments[boxes.size()];
            boolean measuredHeader = adjustment != null && adjustment.measuredHeader();
            boolean preciseSkyline = writtenSoloLyrics || measuredHeader && (score.paper().spacing().continuationClearance() != null
                    || adjustment != null && adjustment.spreadLevel() != null);
            double headerPadding = measuredHeader ? 1 : Expressions.HEADER_PADDING;
            double tighten = compression == null ? 0 : compression[boxes.size()];
            SystemPlan plan = plans[first];
            int end = plan.end();
            if (plan.compact()) {
                for (int i = first; i < end; i++)
                    if (!rests.interior(i)) grids.set(i, grids.get(i).compact());
            }
            double left = plan.left() + horizontal.openingFrameWidth(first), header = plan.header();
            var horizontalPlacements = new ArrayList<HorizontalFrame.Placement>();
            var openingFrames = score.systemLayout().openingFrames(first);
            if (!openingFrames.isEmpty()) horizontalPlacements.add(new HorizontalFrame.Placement(openingFrames, plan.left()));
            double printableRight = width - paper.right() - score.systemLayout().at(first).right();
            boolean raggedEnd = (end == grids.size() || score.systemLayout().sections().at(end))
                    && plan.right() < printableRight - .5 && plan.trailer() == Signatures.Boundary.EMPTY
                    && score.systemLayout().horizontalAfter(end, grids.size()).isEmpty();
            var justified = horizontal.justify(grids, first, end, plan, header, lyrics, shared, raggedEnd);
            double scale = justified.scale();
            double nativeChordTrim = raggedEnd ? justified.terminalChordTrim() : 0;
            double trim = nativeChordTrim + justified.raggedTrim();
            if (trim > 0) plan = plan.withRight(plan.right() - trim);
            java.util.function.IntFunction<Time> duration = bar -> {
                Time gridDuration = grids.get(bar).duration();
                return gridDuration.equals(Time.ZERO) ? TimedStaffDisplay.measureDuration(score, bar) : gridDuration;
            };
            var visible = score.visibility().select(score, first, end, curves, expressions, lyrics, duration);
            if (compact != null && first > 0 && compact.get(boxes.size()))
                score.visibility().collapse(score, first, end, curves, expressions, lyrics, visible);
            var required = new BitSet(count);
            bridges.show(required, first, end);
            crossTuplets.show(required, first, end);
            visible.or(required);
            var sections = new StaffSections(score, first, end, visible, required, duration);
            systemDirections.beginSystem(expressions, sections, first, end);
            var opening = sections.opening();
            int openingCount = opening.cardinality();
            boolean openingRule = score.systemLayout().openingRules().show(openingCount);
            var occupied = (java.util.BitSet) visible.clone();
            boolean authored = StaffSections.authored(score);
            if (authored) {
                for (int staff = 0; staff < count; staff++) {
                    if (sections.coverage(staff) == SystemLayout.StaffDisplay.CUTAWAY)
                        occupied.set(staff);
                }
            }
            if (occupied.isEmpty()) occupied.set(0);
            int leading = occupied.nextSetBit(0);
            var systemSpacers = score.systemLayout().spacers().edge(leading, occupied.length() - 1, first, end);
            double[] tops = new double[count], bottoms = new double[count];
            var signs = new Signatures.Header(score, first, opening);
            double startRule = left + header - signs.lateColumn();
            double lateClef = startRule + Barlines.opening(score.form(), first);
            var barlines = new Barlines(score.form(), first, end, startRule, plan.trailer().doubleRule());
            double ruleEnd = plan.right() + plan.trailer().before();
            double staffEnd = ruleEnd + plan.trailer().after();
            double bottomLine = y;
            for (int staff = 0; staff < count; staff++) {
                double top = occupied.get(staff) || staff < leading ? y : tops[occupied.previousSetBit(staff)];
                int rowStart = ink.size();
                bridges.startRow(staff, rowStart);
                cross.startRow(staff, rowStart);
                var bars = score.staves().get(staff);
                Bar start = bars.get(first);
                double factor = score.systemLayout().staffSize(staff, first);
                boolean timedSize = score.systemLayout().timedStaffSize().hasStaff(staff);
                double clearance = fixedPages ? .5 : 2 - tighten;
                if (staff > leading && occupied.get(staff)) {
                    Double gap = score.systemLayout().staffGap(first, staff);
                    int above = occupied.previousSetBit(staff - 1);
                    var spacing = adjustment != null && adjustment.spacingOverride() != null
                            ? adjustment.spacingOverride() : paper.spacing().staves();
                    boolean braced = score.braced(above, staff);
                    boolean flexible = gap == null && !braced;
                    if (flexible) flexibleGaps++;
                    if (gap != null) gap -= tighten;
                    else if (spacing != null) {
                        double reduction = adjustment == null ? 0 : adjustment.reduction();
                        gap = spacing.gap(braced, Math.max(tighten, reduction));
                        // The rule gap and the minimum distance between facing ink
                        // are independent. The skyline already includes the header.
                        clearance = spacing.clearance();
                    }
                    if (adjustment != null && adjustment.spreadLevel() != null)
                        gap = EnsembleSpacing.gap(score, above, staff, paper.spacing(), Math.max(spacing.minimum(), adjustment.spreadLevel() - tighten));
                    if (flexible && adjustment != null && adjustment.ordinaryFloor() > 0)
                        gap = Math.max(gap == null ? 0 : gap, adjustment.ordinaryFloor());
                    var prior = score.staves().get(above).get(first);
                    var layout = score.systemLayout();
                    double inset = start.lineRulesAt(Time.ZERO, layout.rulesAt(staff, first)).inset(start, true) * factor
                            + prior.lineRulesAt(Time.ZERO, layout.rulesAt(above, first)).inset(prior, false) * layout.staffSize(above, first);
                    boolean timedGap = timedSize || layout.timedStaffSize().hasStaff(above)
                            || StaffGapGeometry.varies(score, staff, first, end)
                            || StaffGapGeometry.varies(score, above, first, end);
                    double gapOrigin = timedGap ? tops[above] + StaffGapGeometry.offset(score, sections, above, staff, first, end)
                            : bottoms[above] - inset;
                    var spacers = score.systemLayout().spacers();
                    if (!spacers.isEmpty()) {
                        double base = gap == null ? top - gapOrigin : gap;
                        var adjusted = spacers.gap(above, staff, first, end, base);
                        if (adjusted != null) {
                            gap = adjusted;
                            clearance = Math.max(.5, Math.min(clearance, gap - 2 * Expressions.HEADER_PADDING));
                        }
                    }
                    if (gap != null) top = timedGap ? gapOrigin + gap : bottoms[above] + gap - inset;
                }
                top /= factor;
                int anchorStart = anchors.size();
                double right = plan.right() + (plan.trailer().warnsClef(bars, end) ? 0 : plan.trailer().clefSpace());
                Expressions marks = expressions.get(staff);
                var measureNumbers = new ArrayList<MeasureNumbers.Placed>();
                double x = left + header;
                var extent = new Expressions.Extent(top - headerPadding,
                        top + start.height() + headerPadding, new Skyline(width / factor, top, top + start.height(), preciseSkyline ? .055 : .75, preciseSkyline));
                for (int section = first; section < end;) {
                    int stop = sections.runEnd(staff, section);
                    boolean printed = sections.prints(staff, section);
                    double lineStart = section == first ? left : x + horizontal.frameWidth(section);
                    double sectionLeft = section == first ? left + header : lineStart;
                    int sectionInk = ink.size(), sectionAnchor = anchors.size();
                    var ruleInk = new ArrayList<Ink>();
                    Bar profile = bars.get(section);
                    StaffRules pattern = profile.lineRulesAt(Time.ZERO, score.systemLayout().rulesAt(staff, section));
                    boolean partial = sections.partiallyPrinted(staff, section, stop);
                    boolean segmented = partial || timedSize || bars.subList(section, stop).stream().anyMatch(Bar::hasLineChanges);
                    var windows = partial ? new TimedStaffInk() : null;
                    if (!segmented) appendRules(ruleInk, profile, pattern, lineStart / factor, staffEnd / factor,
                            top, score.systemLayout().lines().staff());
                    int lastRuleRun = 0;
                    Double openingMeter = null;
                    if (section == first && (!partial || sections.prints(staff, first, Time.ZERO))) openingMeter = signs.drawWithMeter(staff, ink, left / factor, top, openingRule,
                            openingCount > 1, lateClef / factor);
                    int inkStart = ink.size();
                    if (stop == end && (!partial || sections.printsBeforeEnd(staff, end - 1))) {
                        double effective = timedSize ? score.systemLayout().staffSizeBeforeEnd(staff, end - 1, score.measureDuration(end - 1)) : factor;
                        double relative = effective / factor;
                        int priorInk = ink.size();
                        plan.trailer().warning(ink, bars, end, plan.right(), Barlines.closing(score.form(), end), top / relative, effective);
                        scaleLocalInk(priorInk, relative);
                    }
                    var tuplets = new TupletLayout();
                    var joins = groupIndex.section(staff, section, stop, sections);
                    for (int i = section; i < stop; i++) {
                        Bar current = bars.get(i);
                        StaffRules currentPattern = current.lineRulesAt(Time.ZERO, score.systemLayout().rulesAt(staff, i));
                        boolean framed = i != first && horizontal.hasFrameBefore(i);
                        double frameGap = framed ? horizontal.frameWidth(i) : 0;
                        if (framed) {
                            if (staff == leading)
                                horizontalPlacements.add(new HorizontalFrame.Placement(score.systemLayout().horizontalBefore(i), x));
                            if (!segmented && i > section) {
                                endRules(ruleInk, lastRuleRun, x / factor);
                                lastRuleRun = ruleInk.size();
                                appendRules(ruleInk, current, currentPattern, (x + frameGap) / factor, staffEnd / factor,
                                        top, score.systemLayout().lines().staff());
                                profile = current;
                                pattern = currentPattern;
                            }
                            x += frameGap;
                        } else if (!segmented && i > section && (current.lines() != profile.lines() || current.ruleSpacing() != profile.ruleSpacing()
                                || current.ruleInset() != profile.ruleInset() || !currentPattern.equals(pattern))) {
                            endRules(ruleInk, lastRuleRun, x / factor);
                            lastRuleRun = ruleInk.size();
                            appendRules(ruleInk, current, currentPattern, x / factor, staffEnd / factor,
                                    top, score.systemLayout().lines().staff());
                            profile = current;
                            pattern = currentPattern;
                        }
                        Grid grid = grids.get(i);
                        double measureStart = i == first ? left : x;
                        Double meterAnchor = i == first ? openingMeter : null;
                        if (i != first && horizontal.frameHeader(i)) {
                            var renewed = new Signatures.Header(score, i, visible);
                            double renewedWidth = horizontal.frameHeaderWidth(i);
                            double late = x + renewedWidth - renewed.lateColumn() + Barlines.opening(score.form(), i);
                            if (!partial || sections.prints(staff, i, Time.ZERO)) {
                                double effective = timedSize ? score.systemLayout().staffSize(staff, i) : factor;
                                double relative = effective / factor;
                                int priorInk = ink.size();
                                meterAnchor = renewed.drawWithMeter(staff, ink, x / effective, top / relative, false, openingCount > 1, late / effective);
                                if (meterAnchor != null) meterAnchor *= relative;
                                scaleLocalInk(priorInk, relative);
                            }
                            x += renewedWidth;
                            if (i == section) sectionLeft = x;
                        } else if (i != first && grid.prefix() != Signatures.Boundary.EMPTY) {
                            if (!partial || sections.prints(staff, i, Time.ZERO)) {
                                double effective = timedSize ? score.systemLayout().staffSize(staff, i) : factor;
                                double relative = effective / factor;
                                int priorInk = ink.size();
                                if (StaffSections.reentry(score, staff, i) && !sections.printsBeforeEnd(staff, i - 1))
                                    meterAnchor = grid.prefix().reentryWithMeter(ink, bars, i, x, top / relative, effective);
                                else meterAnchor = grid.prefix().interiorWithMeter(ink, bars, i, x, framed ? 0 : barlines.closingWidthAfterClef(i), top / relative, effective);
                                if (meterAnchor != null) meterAnchor *= relative;
                                scaleLocalInk(priorInk, relative);
                            }
                            x += grid.prefix().width();
                            if (i == section) sectionLeft = x;
                        }
                        Map<Time, Double> meterAnchors = null;
                        if (meterAnchor != null) {
                            meterAnchors = new HashMap<>();
                            meterAnchors.put(Time.ZERO, meterAnchor);
                        }
                        if (framed && staff == leading) barlines.frameAt(i, x);
                        x += Barlines.opening(score.form(), i);
                        var ruleWidths = Barlines.inlineWidths(score.form(), i);
                        if (staff == leading) for (var rule : ruleWidths.entrySet()) {
                            double rightEdge = x + grid.changes().get(rule.getKey()).at(scale)
                                    + Barlines.INLINE_CLEARANCE / 2 + rule.getValue();
                            barlines.inlineAt(i, rule.getKey(), rightEdge);
                        }
                        for (Time time : bars.get(i).signatures().tailMap(Time.ZERO, false).keySet()) {
                            double ruleWidth = ruleWidths.containsKey(time) ? ruleWidths.get(time) + Barlines.INLINE_CLEARANCE : 0;
                            if (!partial || sections.prints(staff, i, time)) {
                                double at = (x + grid.changes().get(time).at(scale) + ruleWidth) / factor;
                                int signStart = ink.size();
                                Double inlineMeter = inline(bars.get(i), time).drawWithMeter(ink, at, top);
                                if (timedSize) {
                                    double relative = score.systemLayout().staffSize(staff, i, time) / factor;
                                    var coordinates = new StaffCoordinates(at, top, relative);
                                    for (int index = signStart; index < ink.size(); index++) ink.set(index, coordinates.ink(ink.get(index)));
                                    if (inlineMeter != null) inlineMeter = at + (inlineMeter - at) * relative;
                                }
                                if (inlineMeter != null) {
                                    if (meterAnchors == null) meterAnchors = new HashMap<>();
                                    meterAnchors.put(time, inlineMeter);
                                }
                            }
                        }
                        double origin = x;
                        if (factor != 1) origins[i] = origin;
                        double span = grid.width().at(scale);
                        if (i + 1 == end)
                            span = right - x - Barlines.closing(score.form(), end);
                        int restCount = rests.count(i);
                        if (printed && (!partial || sections.prints(staff, i, Time.ZERO))) for (var number : score.numbering().marks(i, i == first, restCount, staff, occupied)) {
                            double effective = timedSize ? score.systemLayout().staffSize(staff, i) : factor;
                            var appearance = number.appearance();
                            double numberAnchor = appearance.anchor(measureStart, i == first ? origin : measureStart,
                                    origin + span + Barlines.closing(score.form(), i + Math.max(1, restCount)));
                            var placed = appearance.place(number.label(), numberAnchor, top * factor,
                                    bars.get(i).height() * effective, effective, paper);
                            if (i == first && appearance.automaticPosition()) {
                                boolean below = appearance.below();
                                double openingEdge;
                                if (timedSize) {
                                    var profileEdge = StaffBoundaryProfile.at(score, staff, first, Time.ZERO);
                                    openingEdge = below ? profileEdge.bottom() : profileEdge.top();
                                } else {
                                    double inset = (start.height() == 0 ? -2 : Math.min(1, start.ruleInset())) * effective;
                                    openingEdge = below ? maxHeight(bars, staff, first, end, factor) * factor - inset : inset;
                                }
                                double gap = appearance.xmlCoordinates() ? .35 : appearance.minimumDistance() * effective;
                                // The native upper bracket hook tapers into the number's left bearing.
                                if (!below && !appearance.xmlCoordinates()) gap = Math.max(0, gap - .15);
                                double limit = groups.numberLimit(staff, left, top * factor + openingEdge, placed.bounds(), opening, below, gap);
                                placed = placed.clear(limit, top * factor + (below ? bars.get(i).height() * effective : 0), below);
                            }
                            int numberIndex = measureNumbers.size();
                            measureNumbers.add(placed);
                            marks.reserveNumber(measureNumbers, numberIndex, appearance, factor, effective,
                                    top * factor, bars.get(i).height() * effective);
                        }
                        int next = i + Math.max(1, restCount);
                        x += span + Barlines.closing(score.form(), next);
                        if (next < end && shared[i] > 0) {
                            // Move the boundary on every staff. Only the staff
                            // printing the clef loses usable measure width.
                            x -= shared[i];
                            if (changesClef(bars, next)) span -= shared[i];
                        }
                        if (segmented) {
                            Time measureDuration = duration.apply(i);
                            var ruleRuns = timedSize ? StaffLineRuns.printed(current, sections.runs(staff, i),
                                    score.systemLayout().staffSizeRuns(staff, i, measureDuration))
                                    : StaffLineRuns.printed(current, sections.runs(staff, i)).stream()
                                            .map(run -> new StaffLineRuns.ScaledRun(run.from(), run.to(), factor)).collect(JavaCompat.immutableList());
                            for (var run : ruleRuns) {
                                boolean fromStart = run.from().equals(Time.ZERO), toEnd = run.to().equals(measureDuration);
                                double from = fromStart ? measureStart : origin + staffBoundary(grid, run.from(), measureDuration, scale, span, ruleWidths);
                                double to = toEnd ? (next == end ? staffEnd : x) : origin + staffBoundary(grid, run.to(), measureDuration, scale, span, ruleWidths);
                                if (to <= from) continue;
                                appendRules(ruleInk, current, currentPattern, run.from(), from / factor, to / factor,
                                        top, score.systemLayout().lines().staff(), run.size() / factor);
                                if (partial) {
                                    double clipFrom = i == first && fromStart ? 0 : from / factor;
                                    double clipTo = next == end && toEnd ? width / factor : to / factor;
                                    windows.add(clipFrom, clipTo);
                                }
                            }
                        }
                        if (staff == leading) barlines.set(next, next == end ? ruleEnd : x,
                                next == end || horizontal.hasFrameBefore(next) ? Signatures.Boundary.EMPTY : grids.get(next).prefix());
                        if (restCount > 0) {
                            double effective = timedSize ? score.systemLayout().staffSize(staff, i) : factor;
                            double relative = effective / factor;
                            int restInk = ink.size(), restAnchor = anchors.size();
                            rests.draw(ink, anchors, bars, staff, i, origin / effective, top / relative, span / effective);
                            if (relative != 1) {
                                scaleLocalInk(restInk, relative);
                                for (int index = restAnchor; index < anchors.size(); index++) {
                                    var anchor = anchors.get(index);
                                    anchors.set(index, new Anchor(anchor.staff(), anchor.bar(), anchor.index(), anchor.x() * relative,
                                            anchor.y() * relative, anchor.top() * relative, anchor.headX() * relative, anchor.stem(),
                                            relative, anchor.stemX() * relative, anchor.stemWidth() * relative));
                                }
                            }
                            for (Direction d : systemDirections.at(staff, i, sections)) {
                                double at = d.mark() == Mark.REPEAT_OPEN_MARKER
                                        ? (i == first ? measureStart : barlines.center(i, true, staff)) / factor
                                        : origin / factor + rests.margin() * relative;
                                Double meter = d.mark() == Mark.TEMPO && d.placement().minimumDistance() != null && meterAnchors != null
                                        ? meterAnchors.get(d.time()) : null;
                                barlines.direction(marks, directionAtStaff(d, staff, i, factor, grid.duration()),
                                        at, measureStart, i, staff, score, factor, meter == null ? Double.NaN : meter);
                            }
                            i += restCount - 1;
                        } else {
                            measure(bars.get(i), grid, scale, origin, span, measureStart, staff, i, top, lyrics.get(staff), marks,
                                    tuplets, barlines, curves.get(staff), factor, joins, i == first,
                                    systemDirections.at(staff, i, sections), sections, meterAnchors == null ? Map.of() : meterAnchors);
                        }
                    }
                    if (segmented) StaffLineRuns.joinAdjacent(ruleInk);
                    else if (stop < end) endRules(ruleInk, lastRuleRun, x / factor);
                    ink.addAll(sectionInk, ruleInk);
                    int afterRules = sectionInk + ruleInk.size();
                    inkStart += ruleInk.size();
                    if (printed || authored) {
                        // A short final staff can leave most of the printable row empty.
                        // Tempo instructions may use that space without extending the staff.
                        double tempoRight = stop == bars.size()
                                ? width - paper.right() - score.systemLayout().at(first).right()
                                : stop == end ? right : x;
                        double tieLeft = sectionLeft / factor;
                        if (section == first && curves.get(staff).continues() && Barlines.opening(score.form(), first) == 0)
                            tieLeft = TieFit.entry(ink, afterRules, inkStart, tieLeft);
                        var fragment = finishSection(bars, staff, sections, section, stop, stop == end, sectionLeft / factor, (stop == end ? right : x) / factor,
                                top, width / factor, tempoRight / factor, tieLeft, factor, inkStart, measuredHeader || currentSectionHasHeaderMarks(bars, section, stop) ? afterRules : inkStart, afterRules, headerPadding, sectionAnchor,
                                (section == first ? left : sectionLeft) / factor,
                                (stop == end ? right + nativeChordTrim : x) / factor, preciseSkyline, tuplets, marks, lyrics.get(staff), curves.get(staff));
                        if (partial && printed) windows.apply(ink, inkStart);
                        if (printed && section == first && stop == end) extent = fragment;
                        else if (printed) {
                            extent.skyline().merge(fragment.skyline());
                            extent = new Expressions.Extent(Math.min(extent.top(), fragment.top()),
                                    Math.max(extent.bottom(), fragment.bottom()), extent.skyline());
                        }
                    }
                    if (!printed) ink.subList(sectionInk, ink.size()).clear();
                    section = stop;
                }
                if (factor != 1) {
                    var row = ink.subList(rowStart, ink.size());
                    if (!row.isEmpty()) {
                        var scaled = new Scaled(0, 0, factor, row);
                        row.clear();
                        ink.add(scaled);
                    }
                    // Keep the exact system column. Dividing by a small-staff
                    // scale and multiplying back can split simultaneous events.
                    anchors.subList(anchorStart, anchors.size()).replaceAll(a -> {
                        Bar bar = bars.get(a.bar());
                        double column = a.x() * factor;
                        if (bar.repeat() == null && rests.count(a.bar()) == 0 && !rests.interior(a.bar())) {
                            var event = bar.events().get(a.index());
                            column = origins[a.bar()] + grids.get(a.bar()).offsets().get(new Column(event)).at(scale);
                        }
                        double head = a.headX() == a.x() ? column : a.headX() * factor;
                        double shaft = a.stemX() * factor + (head - a.headX() * factor);
                        return new Anchor(a.staff(), a.bar(), a.index(), column, a.y() * factor,
                                a.top() * factor, head, a.stem(), factor * a.staffScale(), shaft, a.stemWidth() * factor);
                    });
                    extent.skyline().scale(factor);
                    extent = new Expressions.Extent(extent.top() * factor, extent.bottom() * factor, extent.skyline());
                    top *= factor;
                }
                if (!occupied.get(staff)) continue;
                Skyline skyline = extent.skyline();
                double edge = extent.top();
                double bottomEdge = extent.bottom();
                for (var number : measureNumbers) {
                    ink.add(number.caption());
                    var bounds = number.bounds();
                    edge = Math.min(edge, number.systemTop());
                    bottomEdge = Math.max(bottomEdge, bounds.bottom());
                    skyline.include(bounds.left(), bounds.right(), bounds.top(), bounds.bottom());
                }
                int endingTop = sections.topAt(first);
                edge = barlines.endings(ink, skyline, edge, staff, leading, endingTop < 0 ? leading : endingTop, sections);
                if (staff == leading) {
                    if (score.names().above(first, left - groups.labelShift(score.names().hasLabel(first)) - paper.left(), paper)) {
                        edge = score.names().drawAbove(ink, first, left, width - paper.right(), edge, paper);
                        skyline.include(0, width, edge, top);
                    }
                    if (!attachedFrames.isEmpty()) {
                        var openingCredits = first == 0 && (!paged || frameGroups.independent().isEmpty())
                                ? score.credits() : List.<Credits.Entry>of();
                        int frameStart = ink.size();
                        double staffClearance = top - edge;
                        double frameClearance = Heading.frameInkClearance(attachedFrames, openingCredits, staffClearance, paper, width);
                        edge = Heading.frames(ink, attachedFrames, edge, paper, width, openingCredits, staffClearance);
                        if (attachedFrames.get(0).nativeGaps())
                            frameInk = new Pagination.FrameInk(frameStart, ink.size(), frameClearance);
                        skyline.include(0, width, edge, top);
                    } else if (first == 0 && (!paged || frameGroups.independent().isEmpty()))
                        edge = heading.above(ink, edge);
                    if (previous != null) {
                        double extra = previous.separation(skyline) - (edge - previousBottom);
                        // Adjacent envelopes can interlock wherever their ink clears.
                        double padding = previousBottom - previousRule + top - edge;
                        Double fixed = boxes.isEmpty() ? null : boxes.get(boxes.size() - 1).edge().fixed();
                        double ruleFloor = fixed == null ? 7 - tighten : Math.min(7 - tighten, fixed);
                        minimumGap = Math.max(ruleFloor - padding, Math.max(.65, 1.5 - tighten) - extra);
                        var sourceSpacing = paper.spacing().staves();
                        Double authoredDistance = score.systemLayout().at(first).distance();
                        double requested = authoredDistance == null ? paper.spacing().systemGap() : authoredDistance;
                        double placementFloor = Math.min(ruleFloor, Math.max(0, requested - tighten));
                        double systemClearance = sourceSpacing == null ? .5 : sourceSpacing.clearance();
                        placementGap = Math.max(placementFloor - padding, Math.max(.1, systemClearance - tighten) - extra);
                        if (writtenSoloLyrics) {
                            double lyricGap = edge - previousBottom - previous.lyricSeparation(skyline);
                            lyricSpread = Math.max(0, lyricGap - Math.max(placementGap, requested - padding));
                            placementGap = Math.max(placementGap, lyricGap);
                        }
                        minimumGap = Math.max(minimumGap, placementGap);
                    }
                }
                double needed;
                if (staff == leading) needed = previousBottom + 4 - edge;
                else if (adjustment != null && adjustment.spreadLevel() != null)
                    needed = clearance - previous.separation(skyline);
                else needed = previous.staffShift(skyline, tighten, clearance);
                // On compressed pages even sixteenth-space rounding can add a page.
                // Keep exact clearance when moving the complete staff and its anchors.
                needed = Math.max(needed, cross.clearance(staff, tops, sections));
                if (staff != leading) needed = cross.obstacleClearance(staff, tops, sections, top, needed, ink, firstInk, rowStart);
                double shift = Math.max(0, tighten > 0 ? needed : Math.ceil(16 * needed) / 16);
                if (shift > 0) {
                    StaffShift.move(ink.subList(rowStart, ink.size()), anchors.subList(staff == leading ? firstAnchor : anchorStart, anchors.size()), shift);
                    top += shift;
                }
                if (staff == leading) {
                    inkTop = edge + shift;
                }
                bottomLine = top + maxHeight(bars, staff, first, end, factor) * factor;
                tops[staff] = top;
                bottoms[staff] = bottomLine;
                skyline.move(shift);
                previous = skyline;
                previousBottom = bottomEdge + shift;
                y = top + staffDistance - tighten;
            }
            bridges.startRow(count, ink.size());
            var crossMarks = cross.draw(ink, tops, sections);
            inkTop = Math.min(inkTop, crossMarks.top());
            previousBottom = Math.max(previousBottom, crossMarks.bottom());
            int beforeCrossTuplets = ink.size();
            crossTuplets.draw(first, end, left + header, plan.right(), tops, anchors.subList(firstAnchor, anchors.size()), ink, bridges, sections);
            for (int i = beforeCrossTuplets; i < ink.size(); i++) {
                var mark = (TupletMark) ink.get(i);
                inkTop = Math.min(inkTop, mark.top());
                previousBottom = Math.max(previousBottom, mark.bottom());
            }
            int beforeBridges = ink.size();
            bridges.draw(score, first, end, left + header, plan.right(), tops,
                    anchors.subList(firstAnchor, anchors.size()), ink, sections);
            for (int i = beforeBridges; i < ink.size(); i++) {
                if (ink.get(i) instanceof Slide slide) {
                    double label = slide.captionClearance();
                    inkTop = Math.min(inkTop, Math.min(slide.y(), slide.endY()) - slide.clearance() - label);
                    previousBottom = Math.max(previousBottom, Math.max(slide.y(), slide.endY()) + slide.clearance());
                    continue;
                }
                Curve curve = (Curve) ink.get(i);
                for (int j = 0; j <= 16; j++) {
                    double at = curve.yAt(j / 16.0);
                    inkTop = Math.min(inkTop, at - curve.thickness());
                    previousBottom = Math.max(previousBottom, at + curve.thickness());
                }
            }
            arpeggios.draw(score, anchors.subList(firstAnchor, anchors.size()), first, end, ink, sections);
            // Barlines use the conceptual staff origins; group labels below may use adjusted openings.
            barlines.draw(ink, tops, score, occupied, sections);
            for (int staff = 0; staff < count; staff++) {
                if (score.systemLayout().timedStaffSize().hasStaff(staff)) continue;
                var bar = score.staves().get(staff).get(first);
                double inset = (bar.height() == 0 ? -2 : Math.min(1, bar.ruleInset()))
                        * score.systemLayout().staffSize(staff, first);
                tops[staff] += inset;
                bottoms[staff] -= inset;
            }
            double[] openingTops = tops, openingBottoms = bottoms;
            if (!score.systemLayout().timedStaffSize().isEmpty()) {
                openingTops = tops.clone();
                openingBottoms = bottoms.clone();
                for (int staff = 0; staff < count; staff++) {
                    if (!score.systemLayout().timedStaffSize().hasStaff(staff)) continue;
                    var edge = StaffBoundaryProfile.at(score, staff, first, Time.ZERO);
                    openingTops[staff] = tops[staff] + edge.top();
                    openingBottoms[staff] = tops[staff] + edge.bottom();
                }
            }
            var closingFrames = score.systemLayout().horizontalAfter(end, grids.size());
            if (!closingFrames.isEmpty()) horizontalPlacements.add(new HorizontalFrame.Placement(closingFrames, staffEnd));
            int horizontalInk = ink.size();
            for (var placement : horizontalPlacements)
                placement.draw(ink, tops[leading], bottoms[occupied.length() - 1], paper, paper.left(), width - paper.right(), true);
            for (int i = horizontalInk; i < ink.size(); i++) {
                if (ink.get(i) instanceof PageFrame frame) {
                    inkTop = Math.min(inkTop, frame.top());
                    previousBottom = Math.max(previousBottom, frame.bottom());
                    if (previous != null) previous.include(frame.left(), frame.right(), frame.top(), frame.bottom());
                    continue;
                }
                if (!(ink.get(i) instanceof Caption c)) continue;
                var optical = NativeFrameMetrics.richBounds(c.content(), c.size());
                if (optical == null) continue;
                double wide = c.content().width(c.size());
                double x = switch (c.align()) {
                    case LEFT -> c.x();
                    case CENTER -> c.x() - wide / 2;
                    case RIGHT -> c.x() - wide;
                };
                double top = c.y() - optical.rise(), bottom = c.y() + optical.drop();
                inkTop = Math.min(inkTop, top);
                previousBottom = Math.max(previousBottom, bottom);
                if (previous != null) previous.include(x, x + wide, top, bottom);
            }
            double labelEdge = left - groups.labelShift(score.names().hasLabel(first));
            score.names().draw(ink, first, labelEdge, labelEdge - paper.left(), openingTops, openingBottoms, opening, paper);
            groups.draw(ink, left, openingTops, openingBottoms, opening);
            // A cutaway gap interrupts the opening rule. Collapsed staves
            // occupy no slot, so the rule continues across their neighbors.
            int run = -1, lastPrinted = -1;
            for (int staff = openingRule ? leading : -1; staff >= 0; staff = occupied.nextSetBit(staff + 1)) {
                if (opening.get(staff)) {
                    if (score.systemLayout().openingRules().hidden().contains(staff)) {
                        if (run >= 0) {
                            ink.add(new Line(left, openingTops[run], left, openingTops[staff], score.form().strokes().light()));
                            run = -1;
                        }
                    } else {
                        if (run < 0) run = staff;
                        lastPrinted = staff;
                    }
                } else if (run >= 0) {
                    ink.add(new Line(left, openingTops[run], left, openingBottoms[lastPrinted], score.form().strokes().light()));
                    run = -1;
                }
            }
            if (run >= 0) ink.add(new Line(left, openingTops[run], left, openingBottoms[lastPrinted], score.form().strokes().light()));
            if (end == grids.size()) {
                boolean horizontalTail = !score.systemLayout().horizontalIndependent(end, grids.size()).isEmpty();
                var trailing = paged || horizontalTail ? score.systemLayout().frameGroups(end, true).attached()
                        : score.systemLayout().framesAt(end);
                previousBottom = Heading.trailing(ink, trailing, previousBottom, paper, width);
                if (!(paged && score.numbering().running().suppliesRights(score.numbering().pageNumbers().side(0))))
                    previousBottom = heading.below(ink, previousBottom);
            }
            boxes.add(new Pagination.SystemBox(first, end, grids.get(first).before() == Break.PAGE,
                    inkTop, previousBottom, minimumGap, firstInk, ink.size(), firstAnchor, anchors.size(), occupied.cardinality(),
                    tops[leading] - inkTop, previousBottom - bottoms[occupied.length() - 1], flexibleGaps,
                    first > 0 && grids.get(first).before() == Break.AUTO,
                    ordinaryStaves(first, end, occupied, sourcePaper), null, systemSpacers, pageAreas.local() ? sheet : null,
                    frameInk, placementGap, EnsembleSpacing.profile(score, occupied, first, end, sourcePaper, tops, bottoms,
                            adjustment == null ? null : adjustment.spreadLevel()), lyricSpread));
            previousRule = bottomLine;
            y = bottomLine + 16;
            if (end == grids.size()) {
                boolean horizontalTail = !score.systemLayout().horizontalIndependent(end, grids.size()).isEmpty();
                for (var row : score.systemLayout().independentFrames(end, true)) {
                    if (row instanceof SystemLayout.FrameGroup group) {
                        if (!paged && !horizontalTail) continue;
                        previousBottom = frameBox(end, group, Math.max(y, previousBottom + 2), width, paper);
                    } else if (row instanceof SystemLayout.HorizontalGroup group) {
                        previousBottom = horizontalBox(end, group, Math.max(y, previousBottom + 2), plan.left(), width, paper);
                    }
                    y = previousBottom + 6;
                }
            }
            first = end;
        }
        return new Scene(pageAreas.local() ? pageAreas.maxWidth() : sourceWidth, Math.max(y - 6, previousBottom + 4), ink, anchors);
    }

}
