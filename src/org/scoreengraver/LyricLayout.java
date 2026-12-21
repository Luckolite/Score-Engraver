package org.scoreengraver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.function.IntFunction;
import java.util.TreeMap;
import static org.scoreengraver.Scene.*;
import static org.scoreengraver.Score.*;

/** One state machine per staff. An open word or melisma survives system and page turns. */
final class LyricLayout {
    record Lane(String verse, String voice, boolean above, boolean shared, int variant) {
        Lane(String verse, String voice, boolean above, boolean shared) {
            this(verse, voice, above, shared, 0);
        }

        Lane(String voice, Lyric lyric) { this(lyric.verse(), voice, lyric.above(), false); }

        int number() {
            try { return Integer.parseInt(verse); }
            catch (NumberFormatException e) { return Integer.MAX_VALUE; }
        }
    }
    /** Chord members may redundantly carry the same lyric in MusicXML.
     * Keep exact duplicates as one printed syllable and give conflicting words independent rows. */
    private static final class ChordLyrics {
        private record Position(Time onset, int graceIndex, boolean grace, String voice, String verse, boolean above) {}
        private record Occurrence(int event, int lyric) {}
        private final Map<Position, Map<Lyric, Integer>> words = new LinkedHashMap<>();
        private final Map<Occurrence, Integer> variants = new LinkedHashMap<>();

        int add(int eventIndex, int lyricIndex, Event event, Lyric lyric) {
            var key = new Position(event.onset(), event.graceIndex(), event.grace(), event.voice(), lyric.verse(), lyric.above());
            var row = words.computeIfAbsent(key, ignored -> new LinkedHashMap<>());
            int next = row.size();
            int variant = row.putIfAbsent(lyric, next) == null ? next : -1;
            if (variant != 0) variants.put(new Occurrence(eventIndex, lyricIndex), variant);
            return variant;
        }

        boolean empty() { return variants.isEmpty(); }
        int variant(int event, int lyric) { return empty() ? 0 : variants.getOrDefault(new Occurrence(event, lyric), 0); }
    }

    /** Source verse grouping and timing are shared by horizontal fitting and lyric painting.
     * Distinct voices can share a verse when syllables and voice-specific melismas do not overlap. */
    private static final class SourceRows {
        private record Verse(String number, boolean above) {
            Verse(Lyric lyric) { this(lyric.verse(), lyric.above()); }
        }
        private record Attack(int bar, Time onset) implements Comparable<Attack> {
            @Override public int compareTo(Attack other) {
                int byBar = Integer.compare(bar, other.bar);
                return byBar != 0 ? byBar : onset.compareTo(other.onset);
            }
        }
        private record TimedSyllable(Verse verse, String voice, Attack onset, Attack end) {}

        private static final SourceRows EMPTY = new SourceRows(List.of(), false, false, false, ignored -> Time.ZERO);
        private final Set<Verse> shared;
        private final Map<Integer, ChordLyrics> chordVariants = new LinkedHashMap<>();
        private final Map<String, Attack> lastAttacks = new LinkedHashMap<>();
        private final Map<String, NavigableMap<Attack, Set<Verse>>> voiceAttacks = new LinkedHashMap<>();
        private final Map<Verse, NavigableMap<Attack, String>> sharedSyllables = new LinkedHashMap<>();

        private final Map<Lane, NavigableMap<Attack, Time>> implicitXml = new LinkedHashMap<>();

        SourceRows(List<Bar> staff, boolean timed, boolean hyphens, boolean xml, IntFunction<Time> duration) {
            Map<Verse, Set<String>> voices = new LinkedHashMap<>();
            Set<Verse> separate = new HashSet<>();
            Map<Verse, NavigableMap<Attack, String>> attacks = new LinkedHashMap<>();
            Map<String, NavigableSet<Attack>> pitched = new LinkedHashMap<>();
            Map<Lane, NavigableMap<Attack, Lyric>> xmlEvents = new LinkedHashMap<>();
            var timedSyllables = new ArrayList<TimedSyllable>();
            for (int measure = 0; measure < staff.size(); measure++) {
                var events = staff.get(measure).events();
                var chordLyrics = new ChordLyrics();
                for (int eventIndex = 0; eventIndex < events.size(); eventIndex++) {
                    Event event = events.get(eventIndex);
                    var attack = new Attack(measure, event.onset());
                    Set<Verse> verses = null;
                    if (!event.grace() && (timed || hyphens || xml)) {
                        if ((timed || xml) && event.visible()) {
                            if (timed) lastAttacks.merge(event.voice(), attack, (a, b) -> a.compareTo(b) >= 0 ? a : b);
                            if (event.step() != null) pitched.computeIfAbsent(event.voice(), ignored -> new TreeSet<>()).add(attack);
                        }
                        if (hyphens) verses = voiceAttacks.computeIfAbsent(event.voice(), ignored -> new TreeMap<>())
                                .computeIfAbsent(attack, ignored -> new HashSet<>());
                    }
                    var lyrics = event.style().lyrics();
                    for (int lyricIndex = 0; lyricIndex < lyrics.size(); lyricIndex++) {
                        Lyric lyric = lyrics.get(lyricIndex);
                        if (chordLyrics.add(eventIndex, lyricIndex, event, lyric) < 0) continue;
                        var verse = new Verse(lyric);
                        if (xml && !event.grace() && !lyric.melisma().nativeStyle()
                                && (!lyric.text().isEmpty() || lyric.extension() == Lyric.Extension.STOP))
                            xmlEvents.computeIfAbsent(new Lane(event.voice(), lyric), ignored -> new TreeMap<>())
                                    .putIfAbsent(attack, lyric);
                        if (verses != null && !lyric.text().isEmpty()) verses.add(verse);
                        var row = attacks.computeIfAbsent(verse, ignored -> new TreeMap<>());
                        boolean coincident = row.putIfAbsent(attack, event.voice()) != null;
                        boolean nativeTimed = !event.grace() && lyric.extension() == Lyric.Extension.TIMED && lyric.melisma().nativeStyle()
                                && !lyric.text().isEmpty() && lyric.span().compareTo(Time.ZERO) > 0;
                        if (lyric.position().wordGap() == null || lyric.extension() != Lyric.Extension.NONE && !nativeTimed
                                || coincident) {
                            separate.add(verse);
                        } else if (nativeTimed) {
                            Attack end = endpoint(attack, lyric.span(), staff.size(), duration);
                            if (end == null) separate.add(verse);
                            else timedSyllables.add(new TimedSyllable(verse, event.voice(), attack, end));
                        }
                        voices.computeIfAbsent(verse, ignored -> new HashSet<>()).add(event.voice());
                    }
                }
                if (!chordLyrics.empty()) chordVariants.put(measure, chordLyrics);
            }
            for (var syllable : timedSyllables) {
                // Before another voice uses a shared row, resolve the line endpoint
                // at a real attack of the originating voice, even across measures.
                var notes = pitched.get(syllable.voice);
                Attack stop = notes == null ? null : notes.ceiling(syllable.end);
                if (stop == null || attacks.get(syllable.verse).subMap(syllable.onset, false, stop, true)
                        .values().stream().anyMatch(voice -> !voice.equals(syllable.voice)))
                    separate.add(syllable.verse);
            }
            for (var row : xmlEvents.entrySet()) {
                var notes = pitched.get(row.getKey().voice);
                for (var entry : row.getValue().entrySet()) {
                    if (entry.getValue().extension() != Lyric.Extension.START || entry.getValue().text().isEmpty()) continue;
                    var next = row.getValue().higherEntry(entry.getKey());
                    if (next != null && next.getValue().extension() == Lyric.Extension.STOP) continue;
                    // Older and incomplete MusicXML can omit a stop. Its extent
                    // ends at the last sounding attack before the next syllable.
                    Attack end = notes == null || notes.isEmpty() ? null
                            : next == null ? notes.last() : notes.lower(next.getKey());
                    Time span = end == null || end.compareTo(entry.getKey()) <= 0 ? Time.ZERO
                            : distance(entry.getKey(), end, duration);
                    implicitXml.computeIfAbsent(row.getKey(), ignored -> new TreeMap<>()).put(entry.getKey(), span);
                }
            }
            shared = new HashSet<>();
            voices.forEach((verse, sources) -> {
                if (sources.size() > 1 && !separate.contains(verse)) shared.add(verse);
            });
            if (!shared.isEmpty()) voiceAttacks.forEach((voice, events) -> events.forEach((attack, verses) -> {
                for (var verse : verses) if (shared.contains(verse))
                    sharedSyllables.computeIfAbsent(verse, ignored -> new TreeMap<>()).put(attack, voice);
            }));
        }

        private static Attack endpoint(Attack onset, Time span, int measures, IntFunction<Time> duration) {
            int bar = onset.bar;
            Time remaining = onset.onset.plus(span);
            while (bar < measures) {
                Time length = duration.apply(bar);
                if (remaining.compareTo(length) < 0) return new Attack(bar, remaining);
                remaining = remaining.plus(length.scaled(-1, 1));
                bar++;
            }
            return null;
        }

        private static Time distance(Attack first, Attack last, IntFunction<Time> duration) {
            Time result = last.onset.plus(first.onset.scaled(-1, 1));
            for (int bar = first.bar; bar < last.bar; bar++) result = result.plus(duration.apply(bar));
            return result;
        }

        int variant(int bar, int event, int lyric) {
            var chords = chordVariants.get(bar);
            return chords == null ? 0 : chords.variant(event, lyric);
        }

        Lane lane(String voice, Lyric lyric) {
            return shared.contains(new Verse(lyric)) ? new Lane(lyric.verse(), "", lyric.above(), true)
                    : new Lane(voice, lyric);
        }

        boolean implicitMelisma(int bar, Event event, Lyric lyric) {
            if (!lyric.hyphen() || !lyric.melisma().nativeStyle()) return false;
            var attack = new Attack(bar, event.onset());
            var verse = new Verse(lyric);
            // A hyphenated syllable sustained over an intervening attack uses the source
            // melisma alignment without changing its printed word-connection type.
            for (var voice : voiceAttacks.values()) {
                var next = voice.higherEntry(attack);
                if (next != null && next.getValue().contains(verse)) return false;
            }
            return true;
        }

        Lyric rendered(int bar, Event event, Lyric lyric) {
            var timeline = lyric.hyphen() ? sharedSyllables.get(new Verse(lyric)) : null;
            if (timeline != null) {
                var next = timeline.higherEntry(new Attack(bar, event.onset()));
                // A shared verse passes to another source voice without a word-connection stroke.
                if (next != null && !next.getValue().equals(event.voice())) return lyric.withoutRenderingHyphen();
            }
            if (lyric.extension() == Lyric.Extension.START && !lyric.melisma().nativeStyle()) {
                var spans = implicitXml.get(new Lane(event.voice(), lyric));
                Time span = spans == null ? null : spans.get(new Attack(bar, event.onset()));
                if (span != null) return span.equals(Time.ZERO) ? lyric.withoutRenderingExtension() : lyric.withRenderingSpan(span);
            }
            if (lyric.extension() != Lyric.Extension.TIMED || !lyric.melisma().nativeStyle()) return lyric;
            var last = lastAttacks.get(event.voice());
            boolean later = last != null && last.compareTo(new Attack(bar, event.onset())) > 0;
            // A native melisma must reach at least the next possible onset.
            // Keep its serialized span, but a sub-event or terminal span prints as an ordinary lyric.
            return !later || lyric.span().compareTo(event.duration()) < 0 ? lyric.withoutRenderingExtension() : lyric;
        }
    }

    private record Item(double x, Time time, String voice, Lyric lyric, boolean printed, double headOffset, double headRadius, boolean implicitMelisma, Lane lane) {}
    private record Link(double x, boolean hyphen, Time until, boolean single, Lyric.Position position,
                        Lyric.DashStyle dash, double height, Lyric.MelismaStyle melisma, int color, double size, String voice) {
        Link(double x, boolean hyphen, Time until, boolean single, Lyric lyric, String voice) {
            this(x, hyphen, until, single, lyric.position(), lyric.dash(), lyric.dash().height(lyric.size()), lyric.melisma(), lyric.lineColor(), lyric.size(), voice);
        }

        Link moved(double x) { return new Link(x, hyphen, until, single, position, dash, height, melisma, color, size, voice); }
    }
    private final Map<Lane, Link> links = new LinkedHashMap<>();
    private final List<Item> items = new ArrayList<>();
    private final boolean active, below;
    private final SourceRows sourceRows;

    static List<LyricLayout> forScore(Score score) {
        return score.staves().stream().map(staff -> new LyricLayout(staff, score::measureDuration))
                .collect(JavaCompat.immutableList());
    }

    private LyricLayout(List<Bar> staff, IntFunction<Time> duration) {
        var syllables = staff.stream().flatMap(bar -> bar.events().stream()).flatMap(e -> e.style().lyrics().stream())
                .collect(JavaCompat.immutableList());
        active = !syllables.isEmpty();
        sourceRows = active ? new SourceRows(staff, syllables.stream().anyMatch(lyric ->
                lyric.extension() == Lyric.Extension.TIMED && lyric.melisma().nativeStyle()),
                syllables.stream().anyMatch(lyric -> lyric.hyphen() && lyric.melisma().nativeStyle()),
                syllables.stream().anyMatch(lyric -> lyric.extension() == Lyric.Extension.START && !lyric.melisma().nativeStyle()),
                duration) : SourceRows.EMPTY;
        below = syllables.stream().anyMatch(lyric -> !lyric.above());
    }

    private Time start = Time.ZERO;

    Lane lane(String voice, Lyric lyric) { return sourceRows.lane(voice, lyric); }
    Lyric rendered(int bar, Event event, Lyric lyric) { return sourceRows.rendered(bar, event, lyric); }
    boolean implicitMelisma(int bar, Event event, Lyric lyric) { return sourceRows.implicitMelisma(bar, event, lyric); }
    boolean active() { return active; }
    boolean below() { return below; }

    boolean continues() { return !links.isEmpty(); }

    boolean continuesExtension(Lane lane) {
        Link link = links.get(lane);
        return link != null && !link.hyphen;
    }

    void measure(Bar bar, List<Anchor> notes, Time duration) {
        measure(bar, notes, duration, time -> true);
    }

    void measure(Bar bar, List<Anchor> notes, Time duration, java.util.function.Predicate<Time> visibility) {
        measure(bar, notes, duration, visibility, 1, TextMetrics.NATIVE_REFERENCE_SPACE_MM);
    }

    void measure(Bar bar, List<Anchor> notes, Time duration, java.util.function.Predicate<Time> visibility,
                 double staffScale, double spaceMm) {
        if (!active) return;
        for (var a : notes) {
            var event = bar.events().get(a.index());
            if (!event.visible() && event.style().lyrics().isEmpty()) continue;
            var time = start.plus(event.onset());
            double axis = bar.centeredRest(event) ? a.headX() : a.x();
            double headOffset = a.headX() - axis;
            double radius = event.inkHeadRadius() * event.headScale() * a.staffScale();
            if (event.step() != null && !event.grace())
                items.add(new Item(a.x(), time, event.voice(), null, visibility.test(event.onset()), headOffset, radius, false, null));
            var lyrics = event.style().lyrics();
            for (int lyricIndex = 0; lyricIndex < lyrics.size(); lyricIndex++) {
                Lyric lyric = lyrics.get(lyricIndex);
                int variant = sourceRows.variant(a.bar(), a.index(), lyricIndex);
                if (variant < 0) continue;
                Lyric local = rendered(a.bar(), event, lyric);
                var row = lane(event.voice(), local);
                if (variant > 0) {
                    row = new Lane(row.verse(), event.voice(), row.above(), false, variant);
                    // A conflicting lyric on one chord has no uniquely assigned
                    // next word. Avoid joining it to an unrelated primary syllable.
                    local = local.withoutRenderingExtension().withoutRenderingHyphen();
                }
                items.add(new Item(axis, time, event.voice(), local.atRowStaff(staffScale, staffScale * a.staffScale(), spaceMm),
                        visibility.test(event.onset()), headOffset, radius, variant == 0 && implicitMelisma(a.bar(), event, lyric), row));
            }
        }
        start = start.plus(duration);
    }

    Expressions.Extent draw(List<Ink> ink, Expressions.Extent extent, double left, double right,
                            double staffTop, double staffBottom) {
        return draw(ink, extent, left, right, staffTop, staffBottom, List.of());
    }

    Expressions.Extent draw(List<Ink> ink, Expressions.Extent extent, double left, double right,
                            double staffTop, double staffBottom, List<Glyph> header) {
        if (!active) return extent;
        Map<Lane, Double> lanes = new LinkedHashMap<>();
        links.forEach((lane, link) -> lanes.put(lane, link.size));
        for (var item : items)
            if (item.lyric != null) lanes.merge(item.lane,
                    item.lyric.size(), Math::max);
        if (lanes.isEmpty()) {
            items.clear();
            return extent;
        }
        items.sort(Comparator.comparing(Item::time).thenComparingDouble(Item::x));
        double top = extent.top(), bottom = extent.bottom();
        double nextAbove = Double.POSITIVE_INFINITY;
        double nextBelow = Double.NEGATIVE_INFINITY;
        int previousBelowVerse = 0;
        Integer previousAboveVerse = null;
        var aboveRows = new VerseSpacing(true, mixedSizes(lanes, true));
        var belowRows = new VerseSpacing(false, mixedSizes(lanes, false));
        var order = Comparator.comparingInt(Lane::number).thenComparing(Lane::verse).thenComparing(Lane::voice);
        var belowOrder = order.thenComparingInt(Lane::variant);
        var aboveOrder = order.reversed().thenComparingInt(Lane::variant);
        for (Lane lane : lanes.keySet().stream().sorted((a, b) -> {
            if (a.above != b.above) return Boolean.compare(a.above, b.above);
            return a.above ? aboveOrder.compare(a, b) : belowOrder.compare(a, b);
        }).collect(JavaCompat.immutableList())) {
            double size = lanes.get(lane);
            int first = ink.size();
            var placements = new ArrayList<Lyric.Position>();
            drawLane(ink, lane, 0, left, right, placements);
            if (first == ink.size()) continue;
            boolean above = lane.above;
            var rows = above ? aboveRows : belowRows;
            boolean nativeVerse = lane.number() != Integer.MAX_VALUE && placements.stream()
                    .allMatch(placement -> placement.wordGap() != null);
            boolean mixed = nativeVerse && rows.mixed && placements.stream().allMatch(placement ->
                    placement.coordinates().automatic() && placement.coordinates().staffY() != null);
            double nominal = above ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
            double y = mixed ? nominal : above ? nextAbove : nextBelow;
            double fixed = Double.NaN;
            double height = staffBottom - staffTop;
            double lineHeight = 0, lastLineOffset = 0, inkTop = Double.POSITIVE_INFINITY, inkBottom = Double.NEGATIVE_INFINITY;
            // Align the automatic syllables of a verse to a common baseline,
            // accounting for the actual lyric ink and the notation beneath it.
            for (int i = first; i < ink.size(); i++) {
                Ink item = ink.get(i);
                var placement = placements.get(i - first);
                var bounds = lyricBounds(item);
                double edge = above ? extent.lyricSkyline().upper(bounds.left, bounds.right)
                        : extent.lyricSkyline().lower(bounds.left, bounds.right);
                double natural = above ? edge - placement.musicGap() - bounds.bottom
                        : edge + placement.musicGap() - bounds.top;
                if (item instanceof Caption && placement.wordGap() != null) {
                    for (var clef : header) {
                        if (bounds.left >= clef.x() + clef.clefWidth() || bounds.right <= clef.x()) continue;
                        // Native lyric auto-placement uses the clef's optical extent, not its full outline box.
                        double opticalTop = clef.y() - clef.reach(-1) + (clef.code() == 0xe050 ? .35 * clef.verticalScale() : 0);
                        double opticalBottom = clef.y() + clef.reach(1) - (clef.code() == 0xe050 ? .15 * clef.verticalScale() : 0);
                        double required = above ? opticalTop - placement.musicGap() - bounds.bottom
                                : opticalBottom + placement.musicGap() - bounds.top;
                        natural = above ? Math.min(natural, required) : Math.max(natural, required);
                    }
                }
                var coordinates = placement.coordinates();
                double requested = coordinates.baseline(natural, staffTop, height, !above, 0, 0);
                if (coordinates.automatic()) {
                    y = above ? Math.min(y, requested) : Math.max(y, requested);
                    double authored = coordinates.baseline(above ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY,
                            staffTop, height, !above, 0, 0);
                    nominal = above ? Math.min(nominal, authored) : Math.max(nominal, authored);
                } else if (!Double.isFinite(fixed)) fixed = requested;
                lineHeight = Math.max(lineHeight, placement.lineHeight());
                inkTop = Math.min(inkTop, bounds.top);
                inkBottom = Math.max(inkBottom, bounds.bottom);
                if (item instanceof Caption caption) lastLineOffset = Math.max(lastLineOffset,
                        Lyric.lastLineOffset(caption.content(), caption.size()));
            }
            double step = Lyric.lineStep(size) * lineHeight;
            if (above && !mixed && Double.isFinite(nextAbove)) y = Math.min(y, nextAbove - lastLineOffset);
            if (mixed) {
                y = rows.fit(lane.number(), y, nominal, step, inkTop, inkBottom);
            } else if (nativeVerse && Double.isFinite(y)) {
                // Native verse numbers include intentionally empty rows. Above the staff
                // the highest present verse is nearest, while below verse one is nearest.
                if (above && previousAboveVerse != null) {
                    int skipped = Math.max(0, previousAboveVerse - lane.number() - 1);
                    y = Math.min(y, nextAbove - lastLineOffset - skipped * step);
                } else if (!above) {
                    int skipped = Math.max(0, lane.number() - previousBelowVerse - 1);
                    if (previousBelowVerse == 0 && Double.isFinite(nominal)) y = Math.max(y, nominal + skipped * step);
                    else if (previousBelowVerse != 0) y = Math.max(y, nextBelow + skipped * step);
                }
            }
            if (nativeVerse) {
                if (above) previousAboveVerse = lane.number();
                else previousBelowVerse = lane.number();
            }
            if (!Double.isFinite(y)) y = fixed;
            double outer = y;
            for (int i = first; i < ink.size(); i++) {
                Ink item = ink.get(i);
                var bounds = lyricBounds(item);
                var coordinates = placements.get(i - first).coordinates();
                double baseline = coordinates.automatic() ? y : coordinates.baseline(y, staffTop, height, !above, 0, 0);
                ink.set(i, StaffShift.shift(item, 0, baseline));
                if (above) extent.skyline().include(bounds.left, bounds.right, baseline + bounds.top, baseline + bounds.bottom);
                else extent.skyline().includeLyric(bounds.left, bounds.right, baseline + bounds.top, baseline + bounds.bottom,
                        placements.get(i - first).outerGap());
                top = Math.min(top, baseline + bounds.top);
                bottom = Math.max(bottom, baseline + bounds.bottom);
                double last = item instanceof Caption caption ? Lyric.lastLineOffset(caption.content(), caption.size()) : 0;
                outer = above ? Math.min(outer, baseline) : Math.max(outer, baseline + last);
                if (rows.mixed) rows.include(baseline + (above ? bounds.top : bounds.bottom));
            }
            if (above) nextAbove = outer - step;
            else nextBelow = outer + step;
        }
        items.clear();
        return new Expressions.Extent(top, bottom, extent.skyline());
    }

    private static boolean mixedSizes(Map<Lane, Double> lanes, boolean above) {
        return lanes.entrySet().stream().filter(e -> e.getKey().above == above)
                .map(Map.Entry::getValue).distinct().count() > 1;
    }

    /** Different native verse fonts use their own ordinal spacing about a common
     * first-verse displacement. Preserve ample ink clearance for overlapping rows. */
    private static final class VerseSpacing {
        final boolean above, mixed;
        private Integer firstVerse;
        private double displacement, outerInk;

        VerseSpacing(boolean above, boolean mixed) {
            this.above = above;
            this.mixed = mixed;
            outerInk = above ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
        }

        double fit(int verse, double y, double nominal, double step, double inkTop, double inkBottom) {
            int ordinal = above ? firstVerse == null ? 0 : firstVerse - verse : verse - 1;
            double target = nominal + (above ? -ordinal : ordinal) * step;
            if (firstVerse == null) {
                firstVerse = verse;
                y = outside(y, target);
                displacement = y - target;
            } else {
                y = outside(y, target + displacement);
            }
            if (Double.isFinite(outerInk)) {
                double gap = Math.max(.25, step - (inkBottom - inkTop));
                y = outside(y, above ? outerInk - gap - inkBottom : outerInk + gap - inkTop);
            }
            return y;
        }

        void include(double ink) { outerInk = outside(outerInk, ink); }
        private double outside(double a, double b) { return above ? Math.min(a, b) : Math.max(a, b); }
    }

    private record Bounds(double left, double right, double top, double bottom) {}

    private static Bounds lyricBounds(Ink item) {
        if (item instanceof Caption caption) {
            double half = caption.halfWidth();
            var frame = caption.lyricFrame();
            if (frame != null) {
                double stroke = caption.frameStroke() / 2;
                return new Bounds(caption.x() - half, caption.x() + half, -frame.ascent() - stroke,
                        frame.height() - frame.ascent() + stroke);
            }
            var lines = Lyric.lines(caption.content());
            double leading = Lyric.lineStep(caption.size()), top = 0, bottom = 0;
            for (int i = 0; i < lines.size(); i++) {
                var bounds = TextMetrics.inkBounds(lines.get(i), caption.size());
                top = Math.min(top, i * leading - bounds.rise());
                bottom = Math.max(bottom, i * leading + bounds.drop() + .03);
            }
            return new Bounds(caption.x() - half, caption.x() + half, top, bottom);
        }
        Line line = (Line) item;
        return new Bounds(line.x(), line.endX(), line.y() - .1, line.y() + .1);
    }

    private void drawLane(List<Ink> ink, Lane lane, double y, double left, double right, List<Lyric.Position> placements) {
        Link link = links.remove(lane);
        // A stop marks the last sung note. Wait for the next syllable before
        // drawing, since its left edge can reach back over that note.
        double stop = Double.POSITIVE_INFINITY, lastSungEdge = Double.NaN, beforeSungEdge = Double.NaN;
        Time lastSungTime = null;
        boolean incomingHyphen = link != null && link.hyphen;
        if (link != null) link = link.moved(left);
        for (var item : items) {
            if (!lane.shared && !item.voice.equals(lane.voice)) continue;
            var lyric = item.lyric;
            if (lyric == null) {
                if (Double.isFinite(stop) || lane.shared && link != null && link.until != null
                        && !item.voice.equals(link.voice)) continue;
                if (link != null && link.until != null) {
                    int relative = item.time.compareTo(link.until);
                    double edge = item.x + (link.melisma.nativeStyle() ? item.headOffset + item.headRadius : .55);
                    if (link.melisma.nativeStyle()) {
                        if (relative <= 0) {
                            if (!item.time.equals(lastSungTime)) beforeSungEdge = lastSungEdge;
                            lastSungTime = item.time;
                            lastSungEdge = edge;
                        }
                        if (relative >= 0) stop = Double.isFinite(lastSungEdge) ? lastSungEdge : link.x;
                    } else if (relative >= 0) stop = edge;
                } else if (link != null && link.single && item.x > link.x) {
                    stop = item.x - .65;
                } else if (link != null && !link.hyphen && !link.melisma.nativeStyle()) {
                    // MusicXML can omit the stop before the next syllable.
                    // Keep the previous sounding attack available as its endpoint.
                    if (!item.time.equals(lastSungTime)) beforeSungEdge = lastSungEdge;
                    lastSungTime = item.time;
                    lastSungEdge = item.x + .55;
                }
                continue;
            }
            if (!item.lane.equals(lane)) continue;
            if (lyric.text().isEmpty()) {
                if (!Double.isFinite(stop) && link != null && !link.hyphen && lyric.extension() == Lyric.Extension.STOP) {
                    stop = item.x + (link.melisma.nativeStyle() ? item.headOffset + item.headRadius : .55);
                }
                continue;
            }
            double half = lyric.halfWidth();
            double center = item.x + lyric.centerOffset(item.headOffset, item.headRadius, item.implicitMelisma);
            if (link != null) {
                if (link.until != null && link.melisma.nativeStyle() && link.until.compareTo(item.time) > 0) {
                    double prior = item.time.equals(lastSungTime) ? beforeSungEdge : lastSungEdge;
                    stop = Double.isFinite(prior) ? Math.min(stop, prior) : link.x;
                }
                if (!Double.isFinite(stop) && !link.hyphen && !link.melisma.nativeStyle() && !link.single && link.until == null) {
                    double prior = item.time.equals(lastSungTime) ? beforeSungEdge : lastSungEdge;
                    stop = Double.isFinite(prior) ? prior : link.x;
                }
                double limit = center - half - (link.hyphen ? link.dash.padding() : link.melisma.padding());
                double end = Math.min(stop, limit);
                // A carried hyphen can sit under the signature with its
                // syllable. Keep later dashes between their two syllables.
                double carry = Math.min(.6, link.dash.maximumLength());
                if (incomingHyphen && end - left < carry) link = link.moved(end - carry);
                connect(ink, link, end, limit, y, placements);
            }
            incomingHyphen = false;
            stop = Double.POSITIVE_INFINITY;
            if (item.printed) {
                ink.add(new Caption(Credits.Role.LYRIC, lyric.content(), center, y, lyric.size(), Align.CENTER,
                        lyric.renderEnclosure(), Lyric.frameStroke(lyric.content(), lyric.position().enclosure()), half));
                placements.add(lyric.position());
            }
            double from = center + half;
            lastSungTime = item.time;
            beforeSungEdge = Double.NaN;
            lastSungEdge = item.x + item.headOffset + item.headRadius;
            link = switch (lyric.extension()) {
                case TIMED -> new Link(from + lyric.melisma().padding(), false, item.time.plus(lyric.span()), false, lyric, item.voice);
                case START -> new Link(from + lyric.melisma().padding(), false, null, false, lyric, item.voice);
                case SINGLE -> new Link(from + lyric.melisma().padding(), false, null, true, lyric, item.voice);
                default -> lyric.hyphen() ? new Link(from + lyric.dash().padding(), true, null, false, lyric, item.voice) : null;
            };
        }
        if (link != null) {
            // A fractional native endpoint between attacks belongs to the last sung note,
            // including a target in the last beat before a system turn.
            if (!Double.isFinite(stop) && link.until != null && link.melisma.nativeStyle()
                    && link.until.compareTo(start) < 0)
                stop = Double.isFinite(lastSungEdge) ? lastSungEdge : link.x;
            connect(ink, link, Math.min(stop, right - .25), right - .25, y, placements);
            if (!link.single && !Double.isFinite(stop)) links.put(lane, link);
        }
    }

    private static void connect(List<Ink> ink, Link link, double end, double limit, double baseline,
                                List<Lyric.Position> placements) {
        double length = end - link.x;
        if (!link.hyphen) {
            if (link.melisma.nativeStyle() && link.melisma.force()) {
                end = Math.min(limit, Math.max(end, link.x + link.melisma.minimumLength()));
                length = end - link.x;
            }
            if (length < .32) return;
            double y = baseline + link.melisma.baselineOffset();
            ink.add(new Line(link.x, y, end, y, link.melisma.thickness(), LineRole.PLAIN, StrokePattern.SOLID, link.color));
            placements.add(link.position);
            return;
        }
        var dash = link.dash;
        if (length <= 0 || !dash.force() && length < dash.minimumLength()) return;
        // Half end gaps center one dash in each interval; full end gaps leave both edges empty.
        int intervals = Math.max(1, (int) Math.ceil(length / dash.maximumDistance()));
        int count = Math.max(1, Math.min(dash.maximumCount(), dash.halfEnds() ? intervals : intervals - 1));
        double step = length / (dash.halfEnds() ? count : count + 1);
        double radius = .5 * Math.min(dash.maximumLength(), step);
        for (int i = 0; i < count; i++) {
            double mid = link.x + (i + (dash.halfEnds() ? .5 : 1)) * step;
            ink.add(new Line(mid - radius, baseline - link.height, mid + radius, baseline - link.height, dash.thickness(),
                    LineRole.PLAIN, StrokePattern.SOLID, link.color));
            placements.add(link.position);
        }
    }
}
