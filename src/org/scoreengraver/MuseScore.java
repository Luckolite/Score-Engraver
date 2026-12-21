package org.scoreengraver;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.scoreengraver.InstrumentTrack.Instrument;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.NativeNotes.*;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Native measure and voice import, including legacy direct measure events. */
final class MuseScore {
    private MuseScore() {}

    static Score read(Element root, Element style) throws SAXException {
        return read(root, style, java.util.Map.of());
    }

    static Score read(Element root, Element style, java.util.Map<String, String> sourceMacros) throws SAXException {
        return read(root, style, sourceMacros, RasterSources.NONE);
    }

    static Score read(Element root, Element style, java.util.Map<String, String> sourceMacros,
                      RasterSources.Resolver images) throws SAXException {
        List<Element> scores = children(root, "Score");
        if (scores.isEmpty()) throw new SAXException("Missing Score");
        List<List<Bar>> staves = new ArrayList<>();
        Element score = scores.get(0);
        var sections = SectionBreaks.nativeScore(score);
        StaffMoves moves = new StaffMoves();
        Element styles = style == null ? score : style;
        Paper paper = Paper.nativeStyle(styles);
        FormReader form = new FormReader(EndingStyle.Defaults.nativeScore(styles));
        NativeSpanners spanners = new NativeSpanners(styles);
        var harmonyDefaults = Harmony.Defaults.read(styles, root.getAttribute("version"));
        var directionStyle = Directions.NativeStyle.read(styles, root);
        var tupletDefaults = TupletAppearance.Native.read(styles, root.getAttribute("version").startsWith("4.")
                && !text(root, "programVersion").isEmpty());
        var lyricFonts = LyricFonts.Native.read(styles);
        var figureDefaults = NativeFigures.Defaults.read(styles);
        boolean concert = children(styles, "Style").stream().anyMatch(s -> number(s, "concertPitch", 0) != 0);
        int keyNaturals = children(styles, "Style").stream().mapToInt(s -> number(s, "keySigNaturals", 0))
                .findFirst().orElse(0);
        boolean legacy = root.getAttribute("version").startsWith("2.");
        var lines = SystemLayout.StaffLines.nativeScore(styles, legacy);
        var keySpacing = KeySignature.Spacing.nativeScore(styles, legacy, lines);
        boolean firstTabOnly = children(styles, "Style").stream()
                .noneMatch(s -> number(s, "hideTabClefAfterFirst", 1) == 0);
        var courtesy = new Courtesy(true, true, true);
        for (Element s : children(styles, "Style"))
            courtesy = new Courtesy(number(s, "genCourtesyClef", 1) != 0, number(s, "genCourtesyKeysig", 1) != 0,
                    number(s, "genCourtesyTimesig", 1) != 0);
        var definitions = children(score, "Part").stream().flatMap(p -> children(p, "Staff").stream()).collect(JavaCompat.immutableList());
        var sources = children(score, "Staff");
        var spacers = new StaffSpacers.Reader();
        var frames = new java.util.HashMap<Integer, List<SystemLayout.Frame>>();
        var horizontalFrames = new java.util.HashMap<Integer, List<HorizontalFrame>>();
        var sizes = new java.util.HashMap<Integer, java.util.NavigableMap<Integer, Double>>();
        var rules = new java.util.HashMap<Integer, java.util.NavigableMap<Integer, StaffRules>>();
        double cueScale = spacing(styles, "smallNoteMag", .1, 2, NoteSize.DEFAULT_CUE);
        Placement defaults = Placement.DEFAULT.withStemWidth(StemWidths.nativeScore(styles, root.getAttribute("version")))
                .withDotStyle(DotStyle.nativeScore(styles, root.getAttribute("version")))
                .withAccidentalSpacing(AccidentalSpacing.nativeScore(styles, root.getAttribute("version")));
        BeamShape beamDefaults = BeamShape.nativeDefaults(styles, root.getAttribute("version"));
        TremoloAppearance tremoloAppearance = TremoloAppearance.nativeScore(styles, root.getAttribute("version"));
        MarkAppearance.NativeArticulation articulationAppearance = MarkAppearance.NativeArticulation.read(styles);
        Fermata.Native fermataAppearance = Fermata.Native.read(styles, root.getAttribute("version"));
        double clefScale = spacing(styles, "smallClefMag", .1, 2, Clef.DEFAULT_CHANGE_SCALE);
        var meterStyle = MeterStyle.nativeScore(styles);
        double smallStaff = .7;
        for (Element s : children(styles, "Style")) smallStaff = decimal(s, "smallStaffMag", smallStaff);
        int division = number(score, "Division", 480);
        var changes = new IdentityHashMap<Element, InstrumentTrack>();
        var nativeProfiles = new java.util.HashMap<Integer, java.util.NavigableMap<Integer, Boolean>>();
        // A change can follow the affected notes in file order (another voice or staff).
        // Only scan staves containing changes, using the regular rhythmic cursor.
        for (int i = 0; i < sources.size(); i++) {
            Element source = sources.get(i);
            if (source.getElementsByTagName("InstrumentChange").getLength() == 0) continue;
            Element part = i < definitions.size() ? (Element) definitions.get(i).getParentNode() : source;
            var scan = new Staff(moves, i, harmonyDefaults, directionStyle, spanners, lyricFonts, figureDefaults, tupletDefaults, root.getAttribute("version").isBlank());
            scan.division = division;
            scan.recording = true;
            scan.changes = changes.computeIfAbsent(part, ignored -> new InstrumentTrack());
            for (Element measure : children(source, "Measure"))
                if (!has(measure, "multiMeasureRest")) scan.bar(measure);
        }
        for (Element staff : sources) {
            var state = new Staff(moves, staves.size(), harmonyDefaults, directionStyle, spanners, lyricFonts, figureDefaults, tupletDefaults, root.getAttribute("version").isBlank());
            state.division = division;
            state.images = images;
            state.paper = paper;
            state.cueScale = cueScale;
            state.placementDefaults = defaults;
            state.beamDefaults = beamDefaults;
            state.tremoloAppearance = tremoloAppearance;
            state.articulationAppearance = articulationAppearance;
            state.fermataAppearance = fermataAppearance;
            if (legacy)
                state.spanners.legacySlurs = LegacySlurs.read(staff);
            state.track.defaults = courtesy;
            state.track.firstTabOnly = firstTabOnly;
            state.track.clefScale = clefScale;
            state.track.meterStyle(meterStyle);
            state.concert = concert;
            state.keyNaturals = keyNaturals;
            state.keySpacing = keySpacing;
            state.changes = changes.get(staff);
            if (staves.size() < definitions.size()) {
                Element definition = definitions.get(staves.size());
                spacers.staff(staves.size(), definition);
                String initial = text(definition, "defaultClef");
                Clef defaultClef = initial.isEmpty() ? null : clef(initial);
                boolean percussion = initial.startsWith("PERC");
                for (var type : children(definition, "StaffType")) {
                    state.staffType(type, styles);
                    staffAppearance(type, staves.size(), 0, smallStaff, rules, sizes);
                    if (number(type, "barlines", 1) == 0) form.hideBarlines(staves.size());
                    if ("tablature".equals(type.getAttribute("group"))) {
                        if (defaultClef == null || !defaultClef.tablature()) defaultClef = clef("TAB");
                    } else if ("percussion".equals(type.getAttribute("group"))) {
                        percussion = true;
                    }
                }
                if (defaultClef != null) state.track.clef(Time.ZERO, defaultClef);
                var part = (Element) definition.getParentNode();
                var instruments = children(part, "Instrument");
                Element instrument = instruments.isEmpty() ? part : instruments.get(0);
                state.initialInstrument = Instrument.read(instrument, percussion);
                state.changes = changes.get(part);
                if (state.initialInstrument.drums() != null && (defaultClef == null || !defaultClef.percussion()))
                    state.track.clef(Time.ZERO, Clef.percussion(false));
            }
            List<Bar> bars = new ArrayList<>();
            for (Element measure : children(staff, null)) {
                String tag = measure.getTagName();
                if (tag.equals("HBox")) {
                    if (staff == sources.get(0) && !text(measure, "visible").equals("0")) {
                        var horizontal = horizontalFrames.computeIfAbsent(bars.size(), k -> new ArrayList<>());
                        int order = horizontal.size() + frames.getOrDefault(bars.size(), List.of()).size();
                        var frame = HorizontalFrame.read(measure, styles, images, paper).withSourcePosition(state.before, order);
                        horizontal.add(frame);
                        state.before = frame.breakAfter().forced() ? frame.breakAfter() : state.before.combine(frame.breakAfter());
                    }
                    continue;
                }
                if (tag.equals("VBox") || tag.equals("TBox")) {
                    if (staff == sources.get(0) && !text(measure, "visible").equals("0")) {
                        var vertical = frames.computeIfAbsent(bars.size(), k -> new ArrayList<>());
                        var horizontal = horizontalFrames.get(bars.size());
                        int order = vertical.size() + (horizontal == null ? 0 : horizontal.size());
                        if (horizontal != null && !horizontal.isEmpty()) {
                            int last = horizontal.size() - 1;
                            var preceding = horizontal.get(last);
                            if (preceding.sourceOrder() == order - 1 && !preceding.breakAfter().forced()) {
                                horizontal.set(last, preceding.withBreakAfter(Break.SYSTEM));
                                state.before = state.before.combine(Break.SYSTEM);
                            }
                        }
                        var frame = Credits.nativeFrame(measure, styles, state.before == Break.PAGE, images, paper).withSourceOrder(order);
                        vertical.add(frame);
                        if (frame.pageAfter()) state.before = Break.PAGE;
                        else if (!bars.isEmpty()) state.before = state.before.combine(Break.SYSTEM);
                    }
                    continue;
                }
                if (!tag.equals("Measure")) continue;
                // MuseScore inserts a display measure after the first real bar of a rest run.
                if (has(measure, "multiMeasureRest")) {
                    form.rest(bars.size() - 1, number(measure, "multiMeasureRest", 0));
                    continue;
                }
                spacers.measure(staves.size(), bars.size(), measure);
                for (Element change : children(measure, "StaffTypeChange"))
                    for (Element type : children(change, "StaffType")) {
                        String group = type.getAttribute("group");
                        boolean wasTab = state.track.tablatureAt(Time.ZERO);
                        state.staffType(type, styles);
                        int staffId = staves.size(), barId = bars.size();
                        nativeProfiles.computeIfAbsent(staffId, key -> new java.util.TreeMap<>()).put(barId,
                                number(type, "barlines", 1) != 0);
                        staffAppearance(type, staffId, barId, smallStaff, rules, sizes);
                        if ("tablature".equals(group) && !wasTab) state.track.clef(Time.ZERO, clef("TAB"));
                        else if (wasTab && !"tablature".equals(group))
                            state.track.clef(Time.ZERO, "percussion".equals(group) ? Clef.percussion(false) : clef("G"));
                    }
                if (sections.at(bars.size())) state.before = state.before.combine(Break.SYSTEM);
                var parsed = state.bar(measure);
                form.nativeMeasure(measure, bars.size(), staves.size(), parsed, state.inlineRules);
                bars.add(parsed);
            }
            state.tuplets.checkClosed();
            MeasureRepeats.nativeStaff(staff, bars);
            staves.add(bars);
        }
        moves.apply(staves);
        var automaticVisibility = StaffVisibility.nativeStyle(styles);
        var staffVisibility = NativeStaffVisibility.read(definitions, root.getAttribute("version"), automaticVisibility);
        var layout = new SystemLayout(Map.of(), Map.of(), frames, staffVisibility.cutaways(staves), sizes, spacers.build(),
                SystemLayout.OpeningRules.nativeScore(styles, legacy, definitions), lines, SlurStyle.nativeScore(styles, "slur"),
                rules, SlurStyle.nativeScore(styles, "tie"), staffVisibility, nativeProfiles, horizontalFrames, SystemDividers.nativeScore(styles), sections);
        return new Score(staves, StaffGroups.nativeGroups(definitions, staves.size(), styles, legacy),
                StaffGroups.nativeBarlines(definitions, staves.size()), paper,
                form.nativeForm(staves, styles, legacy), Credits.nativeScore(score, layout.framesAt(0)),
                Numbering.nativeScore(score, styles, root, sourceMacros, sections),
                PartNames.nativeScore(score, styles, staves.size(), changes, sections),
                staffVisibility.rules().isEmpty() ? automaticVisibility : StaffVisibility.NATIVE,
                spacing(styles, "measureSpacing", 1, 2, Score.DEFAULT_SPACING_RATIO),
                spacing(styles, "lastSystemFillLimit", 0, 1, Score.DEFAULT_LAST_SYSTEM_FILL), layout,
                java.util.Set.of(), HorizontalStyle.nativeScore(styles));
    }

    private static void staffAppearance(Element type, int staff, int bar, double smallStaff,
                                        Map<Integer, java.util.NavigableMap<Integer, StaffRules>> rules,
                                        Map<Integer, java.util.NavigableMap<Integer, Double>> sizes) {
        boolean invisible = number(type, "invisible", 0) != 0;
        if (invisible || rules.containsKey(staff))
            rules.computeIfAbsent(staff, key -> new java.util.TreeMap<>()).put(bar,
                    invisible ? StaffRules.NONE : StaffRules.DEFAULT);
        double mag = decimal(type, "mag", 1);
        if (number(type, "small", 0) != 0) mag *= smallStaff;
        if (mag > 0 && Double.isFinite(mag) && (mag != 1 || sizes.containsKey(staff)))
            sizes.computeIfAbsent(staff, key -> new java.util.TreeMap<>()).put(bar, mag);
    }

    private static double spacing(Element styles, String name, double min, double max, double fallback) {
        for (Element style : children(styles, "Style")) {
            double value = decimal(style, name, fallback);
            if (value >= min && value <= max) return value;
        }
        return fallback;
    }

    private static final class Staff {
        RasterSources.Resolver images = RasterSources.NONE;
        Paper paper = Paper.LETTER;
        private final StaffMoves moves;
        private final int staff;
        private final java.util.Set<String> ottavas = new java.util.HashSet<>();
        private int barIndex;
        private int keyNaturals;
        private KeySignature.Spacing keySpacing = KeySignature.Spacing.DEFAULT;

        private final Harmony.Defaults harmonyDefaults;
        private final Directions.NativeStyle directionStyle;
        private final LyricFonts.Native lyricFonts;
        private final NativeFigures.Defaults figureDefaults;

        Staff(StaffMoves moves, int staff, Harmony.Defaults harmonyDefaults, Directions.NativeStyle directionStyle,
              NativeSpanners spanners, LyricFonts.Native lyricFonts, NativeFigures.Defaults figureDefaults,
              TupletAppearance.Native tupletDefaults, boolean implicitMeterVisible) {
            this.track = new SignatureTrack(implicitMeterVisible);
            this.figureDefaults = figureDefaults;
            this.tuplets = new Tuplets(tupletDefaults);
            this.lyricFonts = lyricFonts;
            this.spanners = spanners;
            this.directionStyle = directionStyle;
            this.harmonyDefaults = harmonyDefaults;
            this.moves = moves;
            this.staff = staff;
        }

        private final NativeSpanners spanners;
        Instrument initialInstrument = Instrument.DEFAULT;
        InstrumentTrack changes;
        boolean recording, concert;

        Instrument instrument(Time time) {
            return changes == null ? initialInstrument : changes.at(barIndex, time, initialInstrument);
        }

        final SignatureTrack track;
        int staffLines, division;
        String headScheme = "";
        double cueScale;
        Placement placementDefaults = Placement.DEFAULT;
        BeamShape beamDefaults = BeamShape.AUTO;
        TremoloAppearance tremoloAppearance = TremoloAppearance.STANDARD;
        MarkAppearance.NativeArticulation articulationAppearance = MarkAppearance.NativeArticulation.STANDARD;
        Fermata.Native fermataAppearance = Fermata.Native.STANDARD;
        Fingering.Visibility fingers = Fingering.Visibility.ALL;
        Time measureStart = Time.ZERO;
        final Tuplets tuplets;
        final List<Direction> directions = new ArrayList<>();
        final List<Direction> pendingFigures = new ArrayList<>();
        final List<Form.InlineRule> inlineRules = new ArrayList<>();
        final List<Harmony.Nashville> numbers = new ArrayList<>();
        Break before = Break.AUTO;

        void staffType(Element type, Element styles) {
            double distance = decimal(type, "lineDistance", 1);
            track.pitchedSpacing = distance > 0 && Double.isFinite(distance) ? distance : 1;
            headScheme = text(type, "noteheadScheme");
            track.staffSigns(number(type, "clef", 1) != 0,
                    number(type, "keysig", 1) != 0, number(type, "timesig", 1) != 0);
            if ("tablature".equals(type.getAttribute("group"))) {
                staffLines = 6;
                track.tabStyle = TabStyle.nativeScore(type, styles);
                fingers = number(type, "showTabFingering", 0) != 0
                        ? Fingering.Visibility.TAB : Fingering.Visibility.NONE;
            } else {
                staffLines = 5;
                track.tabStyle = TabStyle.STANDARD;
                fingers = Fingering.Visibility.ALL;
            }
            staffLines = number(type, "lines", staffLines);
        }

        Bar bar(Element measure) throws SAXException {
            inlineRules.clear();
            List<Event> events = new ArrayList<>();
            int voice = 0;
            for (Element layer : children(measure, "voice"))
                voice(layer, Integer.toString(++voice), measure.getAttribute("len"), events);
            if (voice == 0) voice(measure, "1", measure.getAttribute("len"), events);
            else {
                // Markers and jumps may be siblings of the voice layers.
                for (Element item : children(measure, null))
                    if (item.getTagName().equals("Marker") || item.getTagName().equals("Jump"))
                        Directions.nativeItem(item, Time.ZERO, directions, directionStyle);
            }
            String length = measure.getAttribute("len");
            Time duration = length.isEmpty() ? track.openingMeter().duration() : fraction(length);
            measureStart = measureStart.plus(duration);
            double stretch = decimal(measure, "userStretch", decimal(measure, "stretch", 1));
            Bar bar = track.finish(before, staffLines, events, directions, tuplets.finish(events), stretch);
            if (!numbers.isEmpty()) {
                for (var number : numbers) number.resolve(bar, directions);
                bar = bar.withDirections(directions);
                numbers.clear();
            }
            if (NativeFigures.advance(directions, pendingFigures, duration)) bar = bar.withDirections(directions);
            directions.clear();
            before = Break.AUTO;
            for (Element b : children(measure, "LayoutBreak")) {
                before = before.combine(switch (text(b, "subtype")) {
                    case "page" -> Break.PAGE;
                    case "nobreak" -> Break.KEEP;
                    default -> Break.SYSTEM;
                });
            }
            barIndex++;
            return bar;
        }

        void voice(Element layer, String id, String length, List<Event> events) throws SAXException {
            Time cursor = Time.ZERO, ownerOnset = Time.ZERO;
            int graceIndex = 0;
            Element pendingBeam = null;
            GraceOrder.NativeVoice order = GraceOrder.nativeVoice(layer);
            Map<Element, List<String>> beams = recording ? Map.of() : LegacyBeams.read(layer, order);
            for (Element item : order.items()) {
                switch (item.getTagName()) {
                    case "BarLine" -> {
                        if (!recording) {
                            var rule = FormReader.nativeInline(item, staff, cursor);
                            if (rule != null) inlineRules.add(rule);
                        }
                    }
                    case "InstrumentChange" -> {
                        if (recording) changes.change(barIndex, cursor, item);
                        else Directions.nativeItem(item, cursor, directions, directionStyle);
                    }
                    case "tick" -> {
                        Time absolute = new Time(Long.parseLong(item.getTextContent().trim()), division);
                        cursor = absolute.plus(new Time(-measureStart.numerator(), measureStart.denominator()));
                    }
                    case "TimeSig" -> {
                        track.meter(cursor, MeterReader.nativeScore(item, track.openingMeter()));
                        track.showMeter(cursor, number(item, "showCourtesySig", 1) != 0);
                    }
                    case "location" -> {
                        if (has(item, "fractions")) cursor = cursor.plus(fraction(text(item, "fractions")));
                    }
                    case "Beam" -> pendingBeam = item;
                    case "Tuplet" -> tuplets.begin(item, cursor, id);
                    case "endTuplet" -> tuplets.end(cursor, id);
                    case "Chord", "Rest", "MeasureRepeat", "RepeatMeasure" -> {
                        GraceOrder.Kind graceKind = GraceOrder.nativeKind(item);
                        boolean grace = graceKind != GraceOrder.Kind.REGULAR;
                        boolean afterGrace = graceKind == GraceOrder.Kind.AFTER;
                        if (!grace) ownerOnset = cursor;
                        Time sourceOnset = afterGrace ? ownerOnset : cursor;
                        graceIndex = grace ? graceIndex + 1 : 0;
                        int sourceGraceIndex = order.index(item, graceIndex);
                        String type = text(item, "durationType");
                        if (type.isEmpty() && item.getTagName().contains("Repeat")) type = "measure";
                        int value = Durations.value(type);
                        int dots = number(item, "dots", 0);
                        if (dots < 0 || dots > 4) throw new SAXException("Invalid dots");
                        Time duration = Durations.length(value, dots);
                        HeadType writtenType = HeadType.duration(type);
                        if (writtenType != HeadType.AUTO) duration = duration.scaled(writtenType.wholeNotes(), 1);
                        if (type.equals("measure"))
                            duration = length.isEmpty() ? track.openingMeter().duration() : fraction(length);
                        for (Element encoded : children(item, "duration")) {
                            if (encoded.hasAttribute("z") && encoded.hasAttribute("n"))
                                duration = fraction(encoded.getAttribute("z") + "/" + encoded.getAttribute("n"));
                            else duration = fraction(encoded.getTextContent().trim());
                        }
                        if (grace) duration = Time.ZERO;
                        duration = tuplets.scale(duration, id);
                        if (recording) {
                            cursor = cursor.plus(duration);
                            continue;
                        }
                        int firstEvent = events.size();
                        TabStyle.Visibility tabVisibility = track.tabVisibilityAt(cursor);
                        if (visible(item)) {
                            int start = directions.size();
                            for (Element mark : children(item, null))
                                if ((mark.getTagName().equals("Articulation") || mark.getTagName().equals("Ornament"))
                                        && tabVisibility.shows(mark))
                                    Directions.nativeItem(mark, cursor, directions, Directions.NativeStyle.DEFAULT, articulationAppearance, fermataAppearance,
                                            NoteSize.nativeSize(item, null, cueScale).chord() * (grace ? NoteSize.GRACE_SCALE : 1));
                            Directions.attach(directions, start, events.size());
                        }
                        String voice = has(item, "track")
                                ? Integer.toString(number(item, "track", 0) % 4 + 1) : id;
                        int direction = direction(text(item, "StemDirection"));
                        BeamShape shape = beamDefaults;
                        if (pendingBeam != null) {
                            if (!pendingBeam.hasAttribute("id") || pendingBeam.getAttribute("id").equals(text(item, "Beam"))) {
                                shape = BeamShape.nativeBeam(pendingBeam, beamDefaults);
                                int groupDirection = direction(text(pendingBeam, "StemDirection"));
                                if (groupDirection != 0) direction = groupDirection;
                            }
                            pendingBeam = null;
                        }
                        if (!item.getTagName().equals("Chord")) {
                            Placement placed = notePlacement(item, placementDefaults, dots);
                            NoteSize size = NoteSize.nativeSize(item, null, cueScale);
                            BeamMode mode = beamMode(item);
                            NoteColors colors = NoteColors.nativeScore(item, item);
                            List<Lyric> lyrics = visible(item) ? Lyric.nativeScore(item, lyricFonts) : List.of();
                            Style rest = writtenType == HeadType.AUTO && colors == NoteColors.DEFAULT && lyrics.isEmpty()
                                    && placed == Placement.DEFAULT && size == NoteSize.NORMAL
                                    && mode == BeamMode.AUTO && shape == BeamShape.AUTO ? Style.DEFAULT
                                    : new Style(mode, false, List.of(), null, lyrics, null, null, Notehead.NORMAL,
                                            false, placed, null, null, size, HeadParentheses.NONE, shape, colors,
                                            writtenType, writtenType);
                            events.add(new Event(cursor, duration, voice, null, 0, "", value, dots,
                                    direction, false, 0, visible(item) && track.tabStyle.showRests(),
                                    beams.getOrDefault(item, List.of()), List.of(), rest));
                        } else {
                            boolean first = true;
                            var marks = marks(item, track.tablatureAt(cursor), articulationAppearance, tabVisibility);
                            var tremolo = Tremolo.nativeChord(item, tremoloAppearance);
                            Placement placement = placement(item, placementDefaults);
                            var active = instrument(sourceOnset);
                            var drums = active.drums();
                            var parens = HeadParentheses.groups(item);
                            int noteIndex = 0;
                            for (Element note : children(item, "Note")) {
                                if (visible(item) && visible(note)) {
                                    Directions.nativeNote(note, cursor, directions, events.size(), fingers, directionStyle);
                                }
                                DrumMap.Hit hit = drums == null ? null :
                                        drums.lookup(number(note, "pitch", -1), staffLines == 0 ? 5 : staffLines, value);
                                Pitch p = hit == null ? pitch(note, active.displayed(concert), concert) : new Pitch(hit.step(), 0, 0);
                                if (first && hit != null && direction == 0) direction = hit.stem();
                                var sign = hit == null ? Accidental.nativeNote(note, cueScale) : Accidental.NONE;
                                var endpoints = spanners.read(first ? item : null, note, noteIndex,
                                        staff * 4 + Integer.parseInt(voice) - 1, barIndex, sourceOnset, sourceGraceIndex, tabVisibility);
                                events.add(new Event(cursor, duration, voice, p.step(), p.alter(),
                                        sign, value, dots, direction, grace, graceIndex,
                                        visible(item) && visible(note), beams.getOrDefault(item, List.of()), marks,
                                        style(item, note, first, hit, Notehead.scheme(note, p.tpc(), track, sourceOnset, headScheme),
                                                HeadType.nativeScore(note, writtenType), writtenType, placement, dots, tremolo, endpoints, lyricFonts,
                                                cueScale, parens.get(noteIndex++), shape, afterGrace)));
                                first = false;
                            }
                        }
                        int move = number(item, "staffMove", number(item, "move", 0));
                        if (move != 0) moves.add(barIndex, staff, move, firstEvent, events.size());
                        cursor = cursor.plus(duration);
                    }
                    default -> {
                        if (!recording) annotation(item, cursor, id);
                    }
                }
            }
        }

        private void annotation(Element item, Time cursor, String voice) throws SAXException {
            TabStyle.Visibility tabVisibility = track.tabVisibilityAt(cursor);
            if (item.getTagName().equals("Spanner") && spanners.directionLine(item,
                    staff * 4 + Integer.parseInt(voice) - 1, barIndex, cursor, directions, directionStyle, tabVisibility, track.tablatureAt(cursor))) return;
            if (!tabVisibility.shows(item)) return;
            switch (item.getTagName()) {
                case "FiguredBass" -> NativeFigures.read(item, cursor, division, directions, figureDefaults);
                case "Image" -> {
                    var image = RasterMark.nativeItem(item, images, paper);
                    if (image != null) directions.add(Direction.raster(cursor, text(item, "placement").equals("below"),
                            image, LabelPlacement.nativeItem(item)));
                }
                case "Ambitus" -> {
                    var range = Ambitus.nativeScore(item);
                    if (range != null) track.ambitus(cursor, range);
                }
                case "StringTunings" -> StringTunings.nativeItem(item, cursor, directions);
                case "TremoloBar" -> {
                    var graph = TremoloBar.nativeScore(item, paper);
                    if (graph != null) directions.add(Direction.tremoloBar(cursor, graph));
                }
                case "Harmony", "FretDiagram" -> Harmony.nativeItem(item, cursor, directions, harmonyDefaults, numbers);
                case "Symbol", "HarpPedalDiagram", "Jump", "Marker", "Breath", "Fermata", "Tempo", "StaffText", "Sticking", "PlayTechAnnotation", "SystemText", "Expression", "RehearsalMark", "Dynamic", "Spanner" ->
                        Directions.nativeItem(item, cursor, directions, directionStyle, articulationAppearance, fermataAppearance, 1);
                case "Ottava" -> {
                    String id = item.getAttribute("id");
                    ottavas.add(id);
                    Directions.nativeOctave(item, cursor, directions, directionStyle, id, number(item, "visible", 1) != 0);
                }
                case "endSpanner" -> {
                    String id = item.getAttribute("id");
                    if (ottavas.remove(id))
                        directions.add(new Direction(cursor, Mark.OCTAVE_END, "stop", false)
                                .withOctaveSpan(new OctaveSpan(id, "", 0, true)));
                }
                case "Clef" -> {
                    track.showClef(cursor, number(item, "showCourtesyClef", 1) != 0);
                    track.afterBarline(cursor, number(item, "clefToBarlinePos", 0) == 2);
                    String sign = text(item, concert ? "concertClefType" : "transposingClefType");
                    if (sign.isEmpty()) sign = text(item, concert ? "transposingClefType" : "concertClefType");
                    Clef clef = clef(sign);
                    track.clef(cursor, number(item, "visible", 1) == 0 ? clef.hide() : clef);
                }
                case "KeySig" -> {
                    track.showKey(cursor, number(item, "showCourtesySig", 1) != 0);
                    int key = number(item, "concertKey", number(item, "accidental", 0));
                    // Saved written signatures can differ even after a change to a unison instrument.
                    int written = concert ? key : number(item, "actualKey", key);
                    track.key(cursor, KeySignature.nativeScore(written, keyNaturals, item, keySpacing));
                }
            }
        }

    }

    private static Clef clef(String type) throws SAXException {
        Clef historical = HistoricalClefs.nativeType(type);
        if (historical != null) return historical;
        return switch (type) {
            case "PERC", "PERC2" -> Clef.percussion(type.equals("PERC2"));
            case "C4_8VB" -> Clef.of("C", 4, -1);
            case "TAB", "TAB2", "TAB4", "TAB4_SERIF" -> Clef.of(type, 5, 0);
            case "G", "G8va", "G8vb", "G15ma", "G15mb", "F", "F8va", "F8vb", "F15ma", "F15mb" ->
                    Clef.of(type.substring(0, 1), type.startsWith("G") ? 2 : 4, switch (type.substring(1)) {
                        case "8va" -> 1;
                        case "8vb" -> -1;
                        case "15ma" -> 2;
                        case "15mb" -> -2;
                        default -> 0;
                    });
            case "G1", "F3", "F5", "C1", "C2", "C3", "C4", "C5" ->
                    Clef.of(type.substring(0, 1), type.charAt(1) - '0', 0);
            default -> throw new SAXException("Unsupported clef " + type);
        };
    }

    static Time fraction(String value) throws SAXException {
        String[] parts = value.split("/");
        if (parts.length != 2) throw new SAXException("Invalid fraction");
        return new Time(Math.multiplyExact(4L, Long.parseLong(parts[0])), Long.parseLong(parts[1]));
    }

    static int direction(String value) {
        return switch (value) {
            case "up" -> 1;
            case "down" -> -1;
            default -> 0;
        };
    }
}
