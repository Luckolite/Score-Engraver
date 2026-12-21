package org.scoreengraver;

import java.util.HashMap;
import java.util.BitSet;
import java.util.Map;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import org.w3c.dom.Element;
import static org.scoreengraver.Xml.*;

/** Layout hints in staff spaces. Frames are anchored before a zero-based measure. */
public record SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                           Map<Integer, List<Frame>> frames,
                           Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                           Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                           StaffSpacers spacers, OpeningRules openingRules, StaffLines lines, SlurStyle slurs,
                           Map<Integer, java.util.NavigableMap<Integer, StaffRules>> rules, SlurStyle ties,
                           NativeStaffVisibility nativeVisibility, Map<Integer, java.util.NavigableMap<Integer, Boolean>> nativeProfiles,
                           Map<Integer, List<HorizontalFrame>> horizontalFrames, SystemDividers dividers, SectionBreaks sections,
                           TimedStaffDisplay timedStaffDisplay, TimedStaffSize timedStaffSize) {
    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers, OpeningRules openingRules, StaffLines lines, SlurStyle slurs,
                        Map<Integer, java.util.NavigableMap<Integer, StaffRules>> rules, SlurStyle ties,
                        NativeStaffVisibility nativeVisibility, Map<Integer, java.util.NavigableMap<Integer, Boolean>> nativeProfiles,
                        Map<Integer, List<HorizontalFrame>> horizontalFrames, SystemDividers dividers, SectionBreaks sections,
                        TimedStaffDisplay timedStaffDisplay) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, openingRules, lines, slurs, rules, ties,
                nativeVisibility, nativeProfiles, horizontalFrames, dividers, sections, timedStaffDisplay, TimedStaffSize.EMPTY);
    }
    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers, OpeningRules openingRules, StaffLines lines, SlurStyle slurs,
                        Map<Integer, java.util.NavigableMap<Integer, StaffRules>> rules, SlurStyle ties,
                        NativeStaffVisibility nativeVisibility, Map<Integer, java.util.NavigableMap<Integer, Boolean>> nativeProfiles,
                        Map<Integer, List<HorizontalFrame>> horizontalFrames, SystemDividers dividers, SectionBreaks sections) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, openingRules, lines, slurs, rules, ties,
                nativeVisibility, nativeProfiles, horizontalFrames, dividers, sections, TimedStaffDisplay.EMPTY);
    }
    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers, OpeningRules openingRules, StaffLines lines, SlurStyle slurs,
                        Map<Integer, java.util.NavigableMap<Integer, StaffRules>> rules, SlurStyle ties,
                        NativeStaffVisibility nativeVisibility, Map<Integer, java.util.NavigableMap<Integer, Boolean>> nativeProfiles,
                        Map<Integer, List<HorizontalFrame>> horizontalFrames, SystemDividers dividers) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, openingRules, lines, slurs, rules, ties,
                nativeVisibility, nativeProfiles, horizontalFrames, dividers, SectionBreaks.NONE);
    }
    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers, OpeningRules openingRules, StaffLines lines, SlurStyle slurs,
                        Map<Integer, java.util.NavigableMap<Integer, StaffRules>> rules, SlurStyle ties,
                        NativeStaffVisibility nativeVisibility, Map<Integer, java.util.NavigableMap<Integer, Boolean>> nativeProfiles,
                        Map<Integer, List<HorizontalFrame>> horizontalFrames) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, openingRules, lines, slurs, rules, ties,
                nativeVisibility, nativeProfiles, horizontalFrames, SystemDividers.NONE);
    }

    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers, OpeningRules openingRules, StaffLines lines, SlurStyle slurs,
                        Map<Integer, java.util.NavigableMap<Integer, StaffRules>> rules, SlurStyle ties,
                        NativeStaffVisibility nativeVisibility, Map<Integer, java.util.NavigableMap<Integer, Boolean>> nativeProfiles) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, openingRules, lines, slurs, rules, ties,
                nativeVisibility, nativeProfiles, Map.of());
    }
    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers, OpeningRules openingRules, StaffLines lines, SlurStyle slurs,
                        Map<Integer, java.util.NavigableMap<Integer, StaffRules>> rules, SlurStyle ties,
                        NativeStaffVisibility nativeVisibility) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, openingRules, lines, slurs, rules, ties,
                nativeVisibility, Map.of());
    }
    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers, OpeningRules openingRules, StaffLines lines, SlurStyle slurs,
                        Map<Integer, java.util.NavigableMap<Integer, StaffRules>> rules, SlurStyle ties) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, openingRules, lines, slurs, rules, ties,
                NativeStaffVisibility.EMPTY);
    }
    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers, OpeningRules openingRules, StaffLines lines, SlurStyle slurs,
                        Map<Integer, java.util.NavigableMap<Integer, StaffRules>> rules) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, openingRules, lines, slurs, rules, SlurStyle.DEFAULT);
    }

    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers, OpeningRules openingRules, StaffLines lines, SlurStyle slurs) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, openingRules, lines, slurs, Map.of());
    }

    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers, OpeningRules openingRules, StaffLines lines) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, openingRules, lines, SlurStyle.DEFAULT);
    }

    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers, OpeningRules openingRules) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, openingRules, StaffLines.DEFAULT);
    }

    /** Width of staff rules and ledgers, and the extension beyond each head edge. */
    public record StaffLines(double staff, double ledger, double extension) {
        static final StaffLines DEFAULT = new StaffLines(.11, .16, .33);
        static final StaffLines LEGACY = new StaffLines(.08, .16, .38);

        public StaffLines {
            if (!(staff > 0 && ledger > 0 && extension >= 0) || !Double.isFinite(staff + ledger + extension))
                throw new IllegalArgumentException("Invalid staff line style");
        }

        static StaffLines nativeScore(Element styles, boolean legacy) {
            var base = legacy ? LEGACY : DEFAULT;
            for (Element style : children(styles, "Style"))
                return new StaffLines(decimal(style, "staffLineWidth", base.staff),
                        decimal(style, "ledgerLineWidth", base.ledger),
                        decimal(style, "ledgerLineLength", base.extension));
            return base;
        }
    }

    /** Left bearings and spaces between the clef, key and time signature. */
    public record HeaderSpacing(double clef, double key, double time, double clefKey, double clefTime, double keyTime) {
        static final HeaderSpacing DEFAULT = new HeaderSpacing(.75, .5, .63, .75, 1, 1);
        static final HeaderSpacing LEGACY = new HeaderSpacing(.64, .5, .63, 1, 1, 1);

        public HeaderSpacing {
            if (!(clef >= 0 && key >= 0 && time >= 0 && clefKey >= 0 && clefTime >= 0 && keyTime >= 0)
                    || !Double.isFinite(clef + key + time + clefKey + clefTime + keyTime))
                throw new IllegalArgumentException("Invalid signature spacing");
        }

        HeaderSpacing withOverrides(Element style) {
            return new HeaderSpacing(distance(style, "clefLeftMargin", clef),
                    distance(style, "keysigLeftMargin", key), distance(style, "timesigLeftMargin", time),
                    distance(style, "clefKeyDistance", clefKey), distance(style, "clefTimesigDistance", clefTime),
                    distance(style, "keyTimesigDistance", keyTime));
        }

        private static double distance(Element style, String name, double fallback) {
            double value = decimal(style, name, fallback);
            return Double.isFinite(value) && value >= 0 ? value : fallback;
        }

        // Preserve the glyph-specific optical bearings of the default layout.
        double clefShift() { return clef - DEFAULT.clef; }
        double keyShift(boolean hasClef) {
            return hasClef ? clefShift() + (clefKey - DEFAULT.clefKey) : key - DEFAULT.key;
        }
        double timeShift(boolean hasClef, boolean hasKey) {
            if (hasKey) return keyShift(hasClef) + (keyTime - DEFAULT.keyTime);
            return hasClef ? clefShift() + (clefTime - DEFAULT.clefTime) : time - DEFAULT.time;
        }
    }

    /** Start rules depend on the printed staves. Repeat settings affect inherited signs only. */
    public record OpeningRules(boolean single, boolean multiple, boolean repeatClef, boolean repeatKey,
                               HeaderSpacing spacing, Set<Integer> hidden) {
        public OpeningRules {
            java.util.Objects.requireNonNull(spacing);
            hidden = Set.copyOf(hidden);
        }
        public OpeningRules(boolean single, boolean multiple, boolean repeatClef, boolean repeatKey, HeaderSpacing spacing) {
            this(single, multiple, repeatClef, repeatKey, spacing, Set.of());
        }
        public OpeningRules(boolean single, boolean multiple, boolean repeatClef, boolean repeatKey) {
            this(single, multiple, repeatClef, repeatKey, HeaderSpacing.DEFAULT);
        }
        public OpeningRules(boolean single, boolean multiple) { this(single, multiple, true, true); }
        static final OpeningRules DEFAULT = new OpeningRules(false, true);

        static OpeningRules nativeScore(Element styles, boolean legacy, List<Element> definitions) {
            HeaderSpacing spacing = legacy ? HeaderSpacing.LEGACY : HeaderSpacing.DEFAULT;
            var hidden = new HashSet<Integer>();
            for (int staff = 0; staff < definitions.size(); staff++)
                if (number(definitions.get(staff), "hideSystemBarLine", 0) != 0) hidden.add(staff);
            for (Element style : children(styles, "Style"))
                return new OpeningRules(number(style, "startBarlineSingle", 0) != 0,
                        number(style, "startBarlineMultiple", 1) != 0,
                        number(style, "genClef", 1) != 0, number(style, "genKeysig", 1) != 0,
                        spacing.withOverrides(style), hidden);
            return new OpeningRules(false, true, true, true, spacing, hidden);
        }

        boolean show(int printed) { return printed > 1 ? multiple : printed == 1 && single; }
    }

    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes,
                        StaffSpacers spacers) {
        this(systems, gaps, frames, staffDisplay, staffSizes, spacers, OpeningRules.DEFAULT);
    }

    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay,
                        Map<Integer, java.util.NavigableMap<Integer, Double>> staffSizes) {
        this(systems, gaps, frames, staffDisplay, staffSizes, StaffSpacers.EMPTY);
    }

    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames,
                        Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> staffDisplay) {
        this(systems, gaps, frames, staffDisplay, Map.of());
    }
    /** Authored visibility, independent of the score-wide empty-staff policy. */
    public enum StaffDisplay { SHOW, HIDE, CUTAWAY }

    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps,
                        Map<Integer, List<Frame>> frames) {
        this(systems, gaps, frames, Map.of());
    }
    public enum FrameGapMode { GENERIC, LEGACY, VERSION_THREE, VERSION_FOUR }

    /** Height and gaps follow staff size. Frame margins stay in millimetres. */
    public record Frame(double height, double topGap, double bottomGap, boolean autoSize,
                        Paper.Margins marginsMm, List<Credits.Entry> entries,
                        boolean pageBefore, boolean pageAfter, List<FrameImage> images, List<HorizontalFrame> horizontalChildren,
                        int sourceOrder, double interFrameGap, FrameGapMode gapMode) {
        public Frame(double height, double topGap, double bottomGap, boolean autoSize,
                     Paper.Margins marginsMm, List<Credits.Entry> entries, boolean pageBefore, boolean pageAfter,
                     List<FrameImage> images, List<HorizontalFrame> horizontalChildren, int sourceOrder, double interFrameGap) {
            this(height, topGap, bottomGap, autoSize, marginsMm, entries, pageBefore, pageAfter, images,
                    horizontalChildren, sourceOrder, interFrameGap, FrameGapMode.GENERIC);
        }

        public Frame(double height, double topGap, double bottomGap, boolean autoSize,
                     Paper.Margins marginsMm, List<Credits.Entry> entries, boolean pageBefore, boolean pageAfter,
                     List<FrameImage> images, List<HorizontalFrame> horizontalChildren, int sourceOrder) {
            this(height, topGap, bottomGap, autoSize, marginsMm, entries, pageBefore, pageAfter, images,
                    horizontalChildren, sourceOrder, 0);
        }
        public Frame(double height, double topGap, double bottomGap, boolean autoSize,
                     Paper.Margins marginsMm, List<Credits.Entry> entries, boolean pageBefore, boolean pageAfter,
                     List<FrameImage> images, List<HorizontalFrame> horizontalChildren) {
            this(height, topGap, bottomGap, autoSize, marginsMm, entries, pageBefore, pageAfter, images, horizontalChildren, -1);
        }

        Frame withSourceOrder(int order) {
            return new Frame(height, topGap, bottomGap, autoSize, marginsMm, entries, pageBefore, pageAfter,
                    images, horizontalChildren, order, interFrameGap, gapMode);
        }

        Frame withInterFrameGap(double gap, FrameGapMode mode) {
            return new Frame(height, topGap, bottomGap, autoSize, marginsMm, entries, pageBefore, pageAfter,
                    images, horizontalChildren, sourceOrder, gap, mode);
        }

        boolean positionedText() {
            return images.isEmpty() && horizontalChildren.isEmpty()
                    && entries.stream().anyMatch(entry -> entry.framePosition() != null);
        }

        Frame forPageSpace(double from, double to) {
            if (!positionedText() || from == to) return this;
            double adjustedGap = bottomGap + 7 * Credits.FramePosition.REFERENCE_SPACE_MM * (1 / to - 1 / from);
            return new Frame(height * from / to, topGap, Math.max(0, adjustedGap), autoSize,
                    marginsMm, entries, pageBefore, pageAfter, images, horizontalChildren, sourceOrder, interFrameGap, gapMode);
        }

        boolean separateGaps() { return gapMode == FrameGapMode.LEGACY; }
        boolean modernGaps() { return gapMode == FrameGapMode.VERSION_THREE || gapMode == FrameGapMode.VERSION_FOUR; }
        boolean nativeGaps() { return gapMode != FrameGapMode.GENERIC; }

        double gapToNext(Frame next) {
            return switch (gapMode) {
                case LEGACY, VERSION_THREE -> bottomGap;
                case VERSION_FOUR -> Math.max(0, bottomGap - next.topGap);
                case GENERIC -> Math.max(bottomGap, interFrameGap - next.topGap);
            };
        }
        public Frame(double height, double topGap, double bottomGap, boolean autoSize,
                     Paper.Margins marginsMm, List<Credits.Entry> entries, boolean pageBefore, boolean pageAfter,
                     List<FrameImage> images) {
            this(height, topGap, bottomGap, autoSize, marginsMm, entries, pageBefore, pageAfter, images, List.of());
        }
        public Frame(double height, double topGap, double bottomGap, boolean autoSize,
                     Paper.Margins marginsMm, List<Credits.Entry> entries, boolean pageBefore, boolean pageAfter) {
            this(height, topGap, bottomGap, autoSize, marginsMm, entries, pageBefore, pageAfter, List.of());
        }
        public Frame(double height, double topGap, double bottomGap, boolean autoSize,
                     Paper.Margins marginsMm, List<Credits.Entry> entries) {
            this(height, topGap, bottomGap, autoSize, marginsMm, entries, false, false);
        }
        public Frame {
            checkDistance(height);
            checkDistance(topGap);
            checkDistance(bottomGap);
            checkDistance(interFrameGap);
            java.util.Objects.requireNonNull(gapMode);
            checkDistance(marginsMm.left());
            checkDistance(marginsMm.right());
            checkDistance(marginsMm.top());
            checkDistance(marginsMm.bottom());
            entries = List.copyOf(entries);
            images = List.copyOf(images);
            horizontalChildren = List.copyOf(horizontalChildren);
        }
    }

    public record FrameImage(RasterMark image, Double x, double y) {
        public FrameImage {
            if (image == null || x != null && !Double.isFinite(x) || !Double.isFinite(y))
                throw new IllegalArgumentException("Invalid frame image position");
        }
    }

    public SystemLayout(Map<Integer, Insets> systems, Map<Position, Double> gaps) {
        this(systems, gaps, Map.of());
    }

    SystemLayout forPageSpace(double from, double to) {
        if (from == to || frames.isEmpty()) return this;
        Map<Integer, List<Frame>> scaled = new HashMap<>();
        boolean changed = false;
        for (var entry : frames.entrySet()) {
            var list = entry.getValue().stream().map(frame -> frame.forPageSpace(from, to)).collect(JavaCompat.immutableList());
            if (!list.equals(entry.getValue())) changed = true;
            scaled.put(entry.getKey(), list);
        }
        if (!changed) return this;
        return new SystemLayout(systems, gaps, scaled, staffDisplay, staffSizes, spacers, openingRules,
                lines, slurs, rules, ties, nativeVisibility, nativeProfiles, horizontalFrames, dividers, sections, timedStaffDisplay, timedStaffSize);
    }

    public List<Frame> framesAt(int measure) { return frames.getOrDefault(measure, List.of()); }

    public List<HorizontalFrame> horizontalBefore(int measure) {
        var items = horizontalFrames.getOrDefault(measure, List.of());
        if (items.isEmpty()) return items;
        int start = 0;
        for (int i = 0; i < items.size(); i++) {
            if (i > 0 && items.get(i).breakBefore().forced()) start = i;
            if (items.get(i).breakAfter().forced()) start = i + 1;
        }
        return items.subList(start, items.size());
    }

    public List<HorizontalFrame> openingFrames(int measure) {
        var frames = horizontalBefore(measure);
        return frames.stream().anyMatch(HorizontalFrame::interiorOnly)
                ? frames.stream().filter(frame -> !frame.interiorOnly()).collect(JavaCompat.immutableList()) : frames;
    }

    public List<HorizontalFrame> horizontalAfter(int boundary, int measures) {
        var items = horizontalFrames.getOrDefault(boundary, List.of());
        if (items.isEmpty() || boundary == 0 || items.get(0).breakBefore().forced()) return List.of();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0 && items.get(i).breakBefore().forced()) return items.subList(0, i);
            if (items.get(i).breakAfter().forced()) return items.subList(0, i + 1);
        }
        return boundary == measures ? items : List.of();
    }

    sealed interface FrameRow permits FrameGroup, HorizontalGroup {
        int order();
    }

    record HorizontalGroup(List<HorizontalFrame> frames, boolean pageBefore, List<Frame> leadingFrames) implements FrameRow {
        HorizontalGroup(List<HorizontalFrame> frames, boolean pageBefore) { this(frames, pageBefore, List.of()); }
        @Override public int order() { return frames.get(0).sourceOrder(); }
    }

    List<HorizontalGroup> horizontalIndependent(int boundary, int measures) {
        var items = horizontalFrames.getOrDefault(boundary, List.of());
        if (items.isEmpty()) return List.of();
        int first = horizontalAfter(boundary, measures).size();
        int end = items.size() - (boundary == measures ? 0 : horizontalBefore(boundary).size());
        if (first >= end) return List.of();
        var groups = new java.util.ArrayList<HorizontalGroup>();
        for (int start = first; start < end;) {
            int stop = start + 1;
            while (stop < end && !items.get(stop - 1).breakAfter().forced()
                    && !items.get(stop).breakBefore().forced()) stop++;
            boolean pageBefore = items.get(start).breakBefore() == Score.Break.PAGE
                    || start > 0 && items.get(start - 1).breakAfter() == Score.Break.PAGE;
            groups.add(new HorizontalGroup(items.subList(start, stop), pageBefore));
            start = stop;
        }
        return List.copyOf(groups);
    }

    record FrameGroup(List<Frame> frames, boolean pageBefore) implements FrameRow {
        @Override public int order() { return frames.get(0).sourceOrder(); }
    }
    record FrameGroups(List<FrameGroup> independent, List<Frame> attached) {
        static final FrameGroups EMPTY = new FrameGroups(List.of(), List.of());
    }

    FrameGroups frameGroups(int measure, boolean trailing) {
        var frames = framesAt(measure);
        if (frames.isEmpty()) return FrameGroups.EMPTY;
        var independent = new java.util.ArrayList<FrameGroup>();
        var horizontal = horizontalIndependent(measure, trailing ? measure : measure + 1);
        int start = 0;
        for (int i = 0; i < frames.size(); i++) {
            int order = frames.get(i).sourceOrder();
            int nextOrder = i + 1 < frames.size() ? frames.get(i + 1).sourceOrder() : Integer.MAX_VALUE;
            boolean beforeHorizontal = order >= 0 && horizontal.stream()
                    .anyMatch(row -> row.order() > order && row.order() < nextOrder);
            if (!frames.get(i).pageAfter() && !beforeHorizontal) continue;
            independent.add(new FrameGroup(frames.subList(start, i + 1), frames.get(start).pageBefore()));
            start = i + 1;
        }
        if (trailing && start < frames.size() && frames.get(start).pageBefore()) {
            independent.add(new FrameGroup(frames.subList(start, frames.size()), true));
            start = frames.size();
        }
        return new FrameGroups(List.copyOf(independent), frames.subList(start, frames.size()));
    }

    List<FrameRow> independentFrames(int measure, boolean trailing) {
        if (!frames.containsKey(measure) && !horizontalFrames.containsKey(measure)) return List.of();
        var rows = new java.util.ArrayList<FrameRow>();
        rows.addAll(frameGroups(measure, trailing).independent());
        rows.addAll(horizontalIndependent(measure, trailing ? measure : measure + 1));
        rows.sort(java.util.Comparator.comparingInt(FrameRow::order));
        var combined = new java.util.ArrayList<FrameRow>();
        for (FrameRow row : rows) {
            if (row instanceof HorizontalGroup horizontal && !horizontal.pageBefore() && !combined.isEmpty()
                    && combined.get(combined.size() - 1) instanceof FrameGroup vertical
                    && !vertical.frames().get(vertical.frames().size() - 1).pageAfter()) {
                combined.remove(combined.size() - 1);
                combined.add(new HorizontalGroup(horizontal.frames(), vertical.pageBefore(), vertical.frames()));
            } else combined.add(row);
        }
        return List.copyOf(combined);
    }

    List<Frame> attachedFramesAt(int measure) { return frameGroups(measure, false).attached(); }

    public static final SystemLayout EMPTY = new SystemLayout(Map.of(), Map.of());
    /** Zero-based measure and staff indices use -1 for score-wide defaults. */
    public static final int DEFAULT = -1;

    public record Position(int measure, int staff) {}
    public record Insets(double left, double right, Double top, Double distance) {
        public Insets {
            checkDistance(left);
            checkDistance(right);
            if (top != null) checkDistance(top);
            if (distance != null) checkDistance(distance);
        }

        static final Insets NONE = new Insets(0, 0, null, null);
    }

    public SystemLayout {
        java.util.Objects.requireNonNull(dividers);
        java.util.Objects.requireNonNull(sections);
        java.util.Objects.requireNonNull(nativeVisibility);
        var profiles = new java.util.HashMap<Integer, java.util.NavigableMap<Integer, Boolean>>();
        nativeProfiles.forEach((staff, changes) -> profiles.put(staff,
                java.util.Collections.unmodifiableNavigableMap(new java.util.TreeMap<>(changes))));
        nativeProfiles = Map.copyOf(profiles);
        var horizontal = new HashMap<Integer, List<HorizontalFrame>>();
        horizontalFrames.forEach((bar, items) -> horizontal.put(bar, List.copyOf(items)));
        horizontalFrames = Map.copyOf(horizontal);
        java.util.Objects.requireNonNull(timedStaffDisplay);
        java.util.Objects.requireNonNull(timedStaffSize);
        java.util.Objects.requireNonNull(lines);
        java.util.Objects.requireNonNull(slurs);
        java.util.Objects.requireNonNull(ties);
        java.util.Objects.requireNonNull(spacers);
        java.util.Objects.requireNonNull(openingRules);
        systems = Map.copyOf(systems);
        gaps = Map.copyOf(gaps);
        if (frames.isEmpty()) frames = Map.of();
        else {
            var copy = new HashMap<Integer, List<Frame>>();
            frames.forEach((index, list) -> copy.put(index, List.copyOf(list)));
            frames = Map.copyOf(copy);
        }
        gaps.values().forEach(SystemLayout::checkDistance);
        var displays = new HashMap<Integer, java.util.NavigableMap<Integer, StaffDisplay>>();
        staffDisplay.forEach((staff, changes) -> displays.put(staff,
                java.util.Collections.unmodifiableNavigableMap(new java.util.TreeMap<>(changes))));
        staffDisplay = Map.copyOf(displays);
        var sizes = new HashMap<Integer, java.util.NavigableMap<Integer, Double>>();
        staffSizes.forEach((staff, changes) -> {
            for (double scale : changes.values())
                if (!(scale > 0) || !Double.isFinite(scale)) throw new IllegalArgumentException("Invalid staff size");
            sizes.put(staff, java.util.Collections.unmodifiableNavigableMap(new java.util.TreeMap<>(changes)));
        });
        staffSizes = Map.copyOf(sizes);
        var linesByStaff = new HashMap<Integer, java.util.NavigableMap<Integer, StaffRules>>();
        rules.forEach((staff, changes) -> linesByStaff.put(staff,
                java.util.Collections.unmodifiableNavigableMap(new java.util.TreeMap<>(changes))));
        rules = Map.copyOf(linesByStaff);
    }

    private static void checkDistance(double value) {
        if (value < 0 || !Double.isFinite(value)) throw new IllegalArgumentException("Invalid layout distance");
    }

    public Insets at(int measure) {
        return systems.getOrDefault(measure, systems.getOrDefault(DEFAULT, Insets.NONE));
    }

    public Double staffGap(int measure, int staff) {
        if (gaps.isEmpty()) return null;
        Double gap = gaps.get(new Position(measure, staff));
        if (gap == null) gap = gaps.get(new Position(DEFAULT, staff));
        return gap == null ? gaps.get(new Position(DEFAULT, DEFAULT)) : gap;
    }

    double staffSize(int staff, int measure) {
        return staffSize(staff, measure, Score.Time.ZERO);
    }

    double staffSize(int staff, int measure, Score.Time time) {
        var changes = staffSizes.get(staff);
        if (timedStaffSize.hasStaff(staff)) return timedStaffSize.at(staff, measure, time, changes);
        var entry = changes == null ? null : changes.floorEntry(measure);
        return entry == null ? 1 : entry.getValue();
    }

    double staffSizeBeforeEnd(int staff, int measure, Score.Time duration) {
        return timedStaffSize.beforeEnd(staff, measure, duration, staffSizes.get(staff));
    }

    double staffSizeAtEvent(int staff, int measure, Score.Time time, Score.Time duration) {
        return time.compareTo(duration) >= 0 && duration.compareTo(Score.Time.ZERO) > 0
                ? staffSizeBeforeEnd(staff, measure, duration) : staffSize(staff, measure, time);
    }

    List<TimedStaffSize.Run> staffSizeRuns(int staff, int measure, Score.Time duration) {
        return timedStaffSize.runs(staff, measure, duration, staffSizes.get(staff));
    }

    java.util.NavigableMap<Score.Time, Double> staffSizeChanges(int staff, int measure) {
        return timedStaffSize.atMeasure(staff, measure);
    }

    double maxStaffSize(int staff, int measure, Score.Time duration) {
        double maximum = staffSize(staff, measure);
        for (var run : staffSizeRuns(staff, measure, duration)) maximum = Math.max(maximum, run.size());
        return maximum;
    }

    boolean hasStaffSizes() { return !staffSizes.isEmpty() || !timedStaffSize.isEmpty(); }

    StaffRules rulesAt(int staff, int measure) {
        var changes = rules.get(staff);
        if (changes == null) return StaffRules.DEFAULT;
        var entry = changes.floorEntry(measure);
        return entry == null ? StaffRules.DEFAULT : entry.getValue();
    }

    boolean nativeProfile(int staff, int measure) {
        var changes = nativeProfiles.get(staff);
        return changes != null && changes.containsKey(measure);
    }

    boolean barlinesVisible(int staff, int measure, boolean fallback) {
        var changes = nativeProfiles.get(staff);
        var entry = changes == null ? null : changes.floorEntry(measure);
        return entry == null ? fallback : entry.getValue();
    }

    boolean sizeChange(int measure) {
        if (measure <= 0) return false;
        for (int staff : rules.keySet())
            if (!nativeProfile(staff, measure) && !rulesAt(staff, measure).equals(rulesAt(staff, measure - 1)))
                return true;
        for (var entry : staffSizes.entrySet()) {
            var opening = entry.getValue();
            if (!opening.containsKey(measure)) continue;
            double prior = timedStaffSize.at(entry.getKey(), measure, Score.Time.ZERO, opening.headMap(measure, false));
            if (opening.get(measure) != prior) return true;
        }
        return false;
    }

    StaffDisplay displayAt(int staff, int bar, Score.Time time) {
        return timedStaffDisplay.at(staff, bar, time, staffDisplay.get(staff));
    }

    StaffDisplay displayBeforeEnd(int staff, int bar, Score.Time duration) {
        return timedStaffDisplay.beforeEnd(staff, bar, duration, staffDisplay.get(staff));
    }

    List<TimedStaffDisplay.Run> displayRuns(int staff, int bar, Score.Time duration) {
        return timedStaffDisplay.runs(staff, bar, duration, staffDisplay.get(staff));
    }

    StaffDisplay display(int staff, int first, int end, java.util.function.IntFunction<Score.Time> duration) {
        return timedStaffDisplay.hasStaff(staff)
                ? timedStaffDisplay.coverage(staff, first, end, staffDisplay.get(staff), duration)
                : display(staff, first, end);
    }

    StaffDisplay display(int staff, int first, int end) {
        var changes = staffDisplay.get(staff);
        if (changes == null) return StaffDisplay.SHOW;
        var initial = changes.floorEntry(first);
        if (initial == null || initial.getValue() == StaffDisplay.SHOW) return StaffDisplay.SHOW;
        StaffDisplay result = initial.getValue();
        for (var setting : changes.subMap(first, false, end, false).values()) {
            if (setting == StaffDisplay.SHOW) return setting;
            if (setting == StaffDisplay.CUTAWAY) result = setting;
        }
        return result;
    }

    static final class Reader {
        private final Map<Integer, Insets> systems = new HashMap<>();
        private final Map<Position, Double> gaps = new HashMap<>();
        private final Map<Integer, Double> legacyGaps = new HashMap<>();
        private final Map<Integer, java.util.NavigableMap<Integer, StaffDisplay>> displays = new HashMap<>();
        private final Map<Integer, BitSet> exportedEmptySystems = new HashMap<>();
        private final boolean museScoreExport;
        private final Map<Integer, java.util.NavigableMap<TimedStaffDisplay.Position, StaffDisplay>> timedDisplays = new HashMap<>();
        private final Map<Integer, java.util.NavigableMap<Integer, Double>> sizes = new HashMap<>();
        private final Map<Integer, java.util.NavigableMap<Integer, java.util.NavigableMap<Score.Time, Double>>> timedSizes = new HashMap<>();

        private final Map<Integer, java.util.NavigableMap<Integer, StaffRules>> rules = new HashMap<>();
        private final Map<Integer, List<HorizontalFrame>> measureDistances = new HashMap<>();
        private SystemDividers.Pair defaultDividers = SystemDividers.Pair.NONE;
        private final Map<Integer, SystemDividers.Pair> dividerOverrides = new HashMap<>();

        void staffDetails(Element attributes, int measure, int firstStaff, int count, Score.Time time) {
            boolean opening = time.equals(Score.Time.ZERO);
            for (Element detail : children(attributes, "staff-details")) {
                // An explicit percentage overrides the staff type. Other
                // details, such as tuning, leave the current scale alone.
                double implied = switch (text(detail, "staff-type")) {
                    case "cue", "ossia", "editorial" -> 70;
                    case "regular", "alternate" -> 100;
                    default -> -1;
                };
                double size = decimal(detail, "staff-size", implied) / 100;
                StaffDisplay display = !"no".equals(detail.getAttribute("print-object")) ? StaffDisplay.SHOW
                        : !"no".equals(detail.getAttribute("print-spacing")) ? StaffDisplay.CUTAWAY : StaffDisplay.HIDE;
                int number = attributeNumber(detail);
                StaffRules pattern = has(detail, "staff-lines") ? StaffRules.musicXml(detail) : null;
                for (int staff = 0; staff < count; staff++) {
                    if (number != 0 && number != staff + 1) continue;
                    if (opening && pattern != null && (pattern != StaffRules.DEFAULT || rules.containsKey(firstStaff + staff)))
                        rules.computeIfAbsent(firstStaff + staff, key -> new java.util.TreeMap<>()).put(measure, pattern);
                    if (detail.hasAttribute("print-object")) {
                        if (opening) {
                            int index = firstStaff + staff;
                            displays.computeIfAbsent(index, key -> new java.util.TreeMap<>()).put(measure, display);
                            if (museScoreExport && display == StaffDisplay.CUTAWAY && !detail.hasAttribute("print-spacing"))
                                exportedEmptySystems.computeIfAbsent(index, key -> new BitSet()).set(measure);
                            else if (exportedEmptySystems.containsKey(index)) exportedEmptySystems.get(index).clear(measure);
                        } else timedDisplays.computeIfAbsent(firstStaff + staff, key -> new java.util.TreeMap<>())
                                .put(new TimedStaffDisplay.Position(measure, time), display);
                    }
                    if (size > 0 && Double.isFinite(size)) {
                        int index = firstStaff + staff;
                        if (opening) sizes.computeIfAbsent(index, key -> new java.util.TreeMap<>()).put(measure, size);
                        else timedSizes.computeIfAbsent(index, key -> new java.util.TreeMap<>())
                                .computeIfAbsent(measure, key -> new java.util.TreeMap<>()).put(time, size);
                    }
                }
            }
        }

        private static Double distance(Element element, String tag, Double fallback) {
            double tenths = decimal(element, tag, -1);
            if (tenths < 0 || !Double.isFinite(tenths)) return fallback;
            return tenths / 10;
        }

        private SlurStyle slurs = SlurStyle.DEFAULT, ties = SlurStyle.DEFAULT;
        private StaffLines lines = StaffLines.DEFAULT;
        private BarlineStyle strokes = BarlineStyle.DEFAULT;

        Reader(Element root) {
            museScoreExport = children(root, "identification").stream()
                    .flatMap(id -> children(id, "encoding").stream())
                    .flatMap(encoding -> children(encoding, "software").stream())
                    .anyMatch(software -> software.getTextContent().strip().startsWith("MuseScore"));
            for (Element defaults : children(root, "defaults")) {
                read(defaults, DEFAULT, 0, null);
                for (Element appearance : children(defaults, "appearance")) readWidths(appearance);
            }
        }

        private void readWidths(Element appearance) {
            double staff = lines.staff(), ledger = lines.ledger();
            double tieTip = ties.tip(), tieMiddle = ties.middle();
            double tip = slurs.tip(), middle = slurs.middle();
            double light = strokes.light(), heavy = strokes.heavy();
            for (Element item : children(appearance, "line-width")) {
                double width = Double.parseDouble(item.getTextContent().strip()) / 10;
                if (!Double.isFinite(width) || width <= 0) continue;
                switch (item.getAttribute("type")) {
                    case "tie tip" -> tieTip = width;
                    case "tie middle" -> tieMiddle = width;
                    case "slur tip" -> tip = width;
                    case "slur middle" -> middle = width;
                    case "staff" -> staff = width;
                    case "leger", "ledger" -> ledger = width;
                    case "light barline" -> light = width;
                    case "heavy barline" -> heavy = width;
                }
            }
            ties = new SlurStyle(tieTip, tieMiddle, ties.dotted());
            slurs = new SlurStyle(tip, middle, slurs.dotted());
            lines = new StaffLines(staff, ledger, lines.extension());
            strokes = new BarlineStyle(light, heavy, light, strokes.pairGap(), strokes.endGap(), strokes.dotGap());
        }

        BarlineStyle strokes() { return strokes; }
        StaffLines lines() { return lines; }

        void read(Element source, int measure, int firstStaff, PartPlacement placement) {
            boolean newSystem = "yes".equals(source.getAttribute("new-system"))
                    || "yes".equals(source.getAttribute("new-page"));
            if (placement != null && newSystem) placement.newSystem();
            String legacy = source.getAttribute("staff-spacing");
            if (placement != null && !legacy.isBlank()) {
                double gap = Double.parseDouble(legacy) / 10;
                if (Double.isFinite(gap) && gap >= 0) {
                    legacyGaps.put(measure, gap);
                    placement.legacyDistance(gap);
                }
            }
            if (measure > 0 && !newSystem) {
                for (Element layout : children(source, "measure-layout")) {
                    Double gap = distance(layout, "measure-distance", null);
                    if (gap == null || gap == 0) continue;
                    double width = Math.max(gap, HorizontalFrame.span(measureDistances.getOrDefault(measure, List.of())));
                    measureDistances.put(measure, List.of(HorizontalFrame.measureDistance(width)));
                }
            }
            for (Element layout : children(source, "system-layout")) {
                for (Element item : children(layout, "system-dividers")) {
                    var pair = SystemDividers.Pair.xml(item);
                    if (measure == DEFAULT) defaultDividers = pair;
                    else dividerOverrides.put(measure, pair);
                }
                Insets base = systems.getOrDefault(measure, systems.getOrDefault(DEFAULT, Insets.NONE));
                double left = base.left, right = base.right;
                for (Element margins : children(layout, "system-margins")) {
                    left = distance(margins, "left-margin", left);
                    right = distance(margins, "right-margin", right);
                }
                systems.put(measure, new Insets(left, right, distance(layout, "top-system-distance", base.top),
                        distance(layout, "system-distance", base.distance)));
            }
            for (Element layout : children(source, "staff-layout")) {
                int number = attributeNumber(layout);
                int staff = number == 0 && measure == DEFAULT ? DEFAULT : firstStaff + Math.max(0, number - 1);
                Double gap = distance(layout, "staff-distance", null);
                if (gap == null) continue;
                gaps.put(new Position(measure, staff), gap);
                if (placement != null) placement.distance(staff - firstStaff, gap);
            }
        }

        // A print can precede the attributes declaring the number of staves. Resolve after the part.
        void finishPart(int firstStaff, int count) {
            for (var gap : legacyGaps.entrySet())
                for (int staff = 1; staff < count; staff++)
                    gaps.putIfAbsent(new Position(gap.getKey(), firstStaff + staff), gap.getValue());
            legacyGaps.clear();
        }

        private static int attributeNumber(Element layout) {
            String number = layout.getAttribute("number");
            return number.isBlank() ? 0 : Integer.parseInt(number);
        }

        // MuseScore exports a hidden empty staff at the opening of each omitted
        // system, without emitting a matching print-object="yes" on reentry.
        // Honor that system-local choice only if the affected source system is
        // empty. Explicit cutaway spacing and other authored display changes
        // retain their ordinary persistent or timed scope.
        StaffVisibility musicXmlVisibility(List<List<Score.Bar>> staves) {
            if (exportedEmptySystems.isEmpty()) return StaffVisibility.AUTHORED;
            int hints = exportedEmptySystems.values().stream().mapToInt(BitSet::cardinality).sum();
            boolean onlyEmptyHints = timedDisplays.isEmpty()
                    && displays.values().stream().mapToInt(Map::size).sum() == hints;
            int restored = 0;
            BitSet boundaries = new BitSet();
            boundaries.set(0);
            for (var bars : staves) {
                boundaries.set(bars.size());
                for (int i = 1; i < bars.size(); i++) if (bars.get(i).before().forced()) boundaries.set(i);
            }
            for (var entry : exportedEmptySystems.entrySet()) {
                int staff = entry.getKey();
                var bars = staves.get(staff);
                var changes = displays.get(staff);
                BitSet exported = entry.getValue();
                for (int first = exported.nextSetBit(0); first >= 0 && first < bars.size(); first = exported.nextSetBit(first + 1)) {
                    if (!boundaries.get(first) || changes.get(first) != StaffDisplay.CUTAWAY) continue;
                    int end = Math.min(bars.size(), boundaries.nextSetBit(first + 1));
                    var prior = changes.lowerEntry(first);
                    if (prior != null && !exported.get(prior.getKey()) && prior.getValue() != StaffDisplay.SHOW) continue;
                    var explicit = changes.higherEntry(first);
                    if (explicit != null && explicit.getKey() < end) continue;
                    var timed = timedDisplays.get(staff);
                    var nextTimed = timed == null ? null : timed.ceilingKey(new TimedStaffDisplay.Position(first, Score.Time.ZERO));
                    if (nextTimed != null && nextTimed.measure() < end) continue;
                    boolean active = bars.subList(first, end).stream().flatMap(bar -> bar.events().stream())
                            .anyMatch(event -> event.step() != null && event.visible());
                    if (active) continue;
                    restored++;
                    changes.put(first, StaffDisplay.HIDE);
                    if (end < bars.size()) changes.putIfAbsent(end, StaffDisplay.SHOW);
                }
            }
            // If every display change is an exported empty-system hint, recover
            // the original score-wide empty-staff policy. It also covers omitted
            // hints in the first system and adapts correctly to automatic breaks.
            if (onlyEmptyHints && restored == hints) {
                displays.clear();
                return StaffVisibility.HIDE_EMPTY;
            }
            return StaffVisibility.AUTHORED;
        }

        SystemLayout finish() {
            return systems.isEmpty() && gaps.isEmpty() && displays.isEmpty() && timedDisplays.isEmpty() && sizes.isEmpty() && timedSizes.isEmpty()
                    && lines.equals(StaffLines.DEFAULT) && slurs.equals(SlurStyle.DEFAULT)
                    && ties.equals(SlurStyle.DEFAULT) && rules.isEmpty() && measureDistances.isEmpty() && !defaultDividers.visible() && dividerOverrides.isEmpty()
                    ? EMPTY : new SystemLayout(systems, gaps, Map.of(), displays, sizes, StaffSpacers.EMPTY, OpeningRules.DEFAULT,
                            lines, slurs, rules, ties, NativeStaffVisibility.EMPTY, Map.of(), measureDistances, new SystemDividers(defaultDividers, dividerOverrides),
                            SectionBreaks.NONE, new TimedStaffDisplay(timedDisplays),
                            timedSizes.isEmpty() ? TimedStaffSize.EMPTY : new TimedStaffSize(timedSizes));
        }
    }
}
