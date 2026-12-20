package org.scoreengraver;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.scoreengraver.InstrumentTrack.Interval;
import org.scoreengraver.InstrumentTrack.Instrument;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import static org.scoreengraver.Score.*;
import static org.scoreengraver.Xml.*;

/** Native measure and voice import, including legacy direct measure events. */
final class MuseScore {
    private MuseScore() {}

    static Score read(Element root, Element style) throws SAXException {
        List<Element> scores = children(root, "Score");
        if (scores.isEmpty()) throw new SAXException("Missing Score");
        List<List<Bar>> staves = new ArrayList<>();
        Element score = scores.get(0);
        FormReader form = new FormReader();
        StaffMoves moves = new StaffMoves();
        NativeSpanners spanners = new NativeSpanners();
        Element styles = style == null ? score : style;
        var diagramDefaults = DiagramReader.Defaults.read(styles);
        var directionStyle = Directions.NativeStyle.read(styles);
        var lyricFonts = LyricFonts.Native.read(styles);
        boolean concert = children(styles, "Style").stream().anyMatch(s -> number(s, "concertPitch", 0) != 0);
        int keyNaturals = children(styles, "Style").stream().mapToInt(s -> number(s, "keySigNaturals", 0))
                .findFirst().orElse(0);
        boolean firstTabOnly = children(styles, "Style").stream()
                .noneMatch(s -> number(s, "hideTabClefAfterFirst", 1) == 0);
        var courtesy = new Courtesy(true, true, true);
        for (Element s : children(styles, "Style"))
            courtesy = new Courtesy(number(s, "genCourtesyClef", 1) != 0, number(s, "genCourtesyKeysig", 1) != 0,
                    number(s, "genCourtesyTimesig", 1) != 0);
        var definitions = children(score, "Part").stream().flatMap(p -> children(p, "Staff").stream()).toList();
        var sources = children(score, "Staff");
        var spacers = new StaffSpacers.Reader();
        var frames = new java.util.HashMap<Integer, List<SystemLayout.Frame>>();
        var sizes = new java.util.HashMap<Integer, java.util.NavigableMap<Integer, Double>>();
        double cueScale = spacing(styles, "smallNoteMag", .1, 2, NoteSize.DEFAULT_CUE);
        double smallStaff = .7;
        for (Element s : children(styles, "Style")) smallStaff = decimal(s, "smallStaffMag", smallStaff);
        int division = number(score, "Division", 480);
        var changes = new IdentityHashMap<Element, InstrumentTrack>();
        // A change can follow the affected notes in file order (another voice or staff).
        // Only scan staves containing changes, using the regular rhythmic cursor.
        for (int i = 0; i < sources.size(); i++) {
            Element source = sources.get(i);
            if (source.getElementsByTagName("InstrumentChange").getLength() == 0) continue;
            Element part = i < definitions.size() ? (Element) definitions.get(i).getParentNode() : source;
            var scan = new Staff(moves, i, diagramDefaults, directionStyle, spanners, lyricFonts);
            scan.division = division;
            scan.recording = true;
            scan.changes = changes.computeIfAbsent(part, ignored -> new InstrumentTrack());
            for (Element measure : children(source, "Measure"))
                if (!has(measure, "multiMeasureRest")) scan.bar(measure);
        }
        for (Element staff : sources) {
            var state = new Staff(moves, staves.size(), diagramDefaults, directionStyle, spanners, lyricFonts);
            state.division = division;
            state.cueScale = cueScale;
            if (root.getAttribute("version").startsWith("2."))
                state.spanners.legacySlurs = LegacySlurs.read(staff);
            state.track.defaults = courtesy;
            state.track.firstTabOnly = firstTabOnly;
            state.concert = concert;
            state.keyNaturals = keyNaturals;
            state.changes = changes.get(staff);
            if (staves.size() < definitions.size()) {
                Element definition = definitions.get(staves.size());
                spacers.staff(staves.size(), definition);
                String initial = text(definition, "defaultClef");
                if (!initial.isEmpty()) state.track.clef(Time.ZERO, clef(initial));
                boolean percussion = initial.startsWith("PERC");
                for (var type : children(definition, "StaffType")) {
                    double mag = decimal(type, "mag", 1);
                    if (number(type, "small", 0) != 0) mag *= smallStaff;
                    if (mag > 0 && Double.isFinite(mag) && mag != 1)
                        sizes.computeIfAbsent(staves.size(), key -> new java.util.TreeMap<>()).put(0, mag);
                    if ("tablature".equals(type.getAttribute("group"))) {
                        state.staffLines = number(type, "lines", 6);
                        state.track.clef(Time.ZERO, clef("TAB"));
                    } else if ("percussion".equals(type.getAttribute("group"))) {
                        percussion = true;
                        state.staffLines = number(type, "lines", 5);
                    }
                }
                var part = (Element) definition.getParentNode();
                var instruments = children(part, "Instrument");
                Element instrument = instruments.isEmpty() ? part : instruments.get(0);
                state.initialInstrument = Instrument.read(instrument, percussion);
                state.changes = changes.get(part);
                if (state.initialInstrument.drums() != null) state.track.clef(Time.ZERO, clef("PERC"));
            }
            List<Bar> bars = new ArrayList<>();
            for (Element measure : children(staff, null)) {
                String tag = measure.getTagName();
                if (tag.equals("VBox") || tag.equals("TBox")) {
                    if (staff == sources.get(0) && !text(measure, "visible").equals("0")) {
                        frames.computeIfAbsent(bars.size(), k -> new ArrayList<>()).add(Credits.nativeFrame(measure, styles));
                        if (!bars.isEmpty()) state.before = state.before.combine(Break.SYSTEM);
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
                form.nativeMeasure(measure, bars.size());
                bars.add(state.bar(measure));
            }
            state.tuplets.checkClosed();
            MeasureRepeats.nativeStaff(staff, bars);
            staves.add(bars);
        }
        moves.apply(staves);
        var layout = new SystemLayout(Map.of(), Map.of(), frames, Map.of(), sizes, spacers.build());
        return new Score(staves, StaffGroups.nativeGroups(definitions, staves.size()),
                StaffGroups.nativeBarlines(definitions, staves.size()), Paper.nativeStyle(styles),
                form.nativeForm(staves, styles), Credits.nativeScore(score, layout.framesAt(0)),
                Numbering.nativeScore(score, styles),
                PartNames.nativeScore(score, styles, staves.size(), changes), StaffVisibility.nativeStyle(styles),
                spacing(styles, "measureSpacing", 1, 2, Score.DEFAULT_SPACING_RATIO),
                spacing(styles, "lastSystemFillLimit", 0, 1, Score.DEFAULT_LAST_SYSTEM_FILL), layout);
    }

    private static double spacing(Element styles, String name, double min, double max, double fallback) {
        for (Element style : children(styles, "Style")) {
            double value = decimal(style, name, fallback);
            if (value >= min && value <= max) return value;
        }
        return fallback;
    }

    private static final class Staff {
        private final StaffMoves moves;
        private final int staff;
        private final java.util.Set<String> ottavas = new java.util.HashSet<>();
        private int barIndex;
        private int keyNaturals;

        private final DiagramReader.Defaults diagramDefaults;
        private final Directions.NativeStyle directionStyle;
        private final LyricFonts.Native lyricFonts;

        Staff(StaffMoves moves, int staff, DiagramReader.Defaults diagramDefaults, Directions.NativeStyle directionStyle,
              NativeSpanners spanners, LyricFonts.Native lyricFonts) {
            this.lyricFonts = lyricFonts;
            this.spanners = spanners;
            this.directionStyle = directionStyle;
            this.diagramDefaults = diagramDefaults;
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

        Interval interval(Time time) {
            return instrument(time).displayed(concert);
        }

        final SignatureTrack track = new SignatureTrack();
        int staffLines, division;
        double cueScale;
        Time measureStart = Time.ZERO;
        final Tuplets tuplets = new Tuplets();
        final List<Direction> directions = new ArrayList<>();
        Break before = Break.AUTO;

        Bar bar(Element measure) throws SAXException {
            List<Event> events = new ArrayList<>();
            int voice = 0;
            for (Element layer : children(measure, "voice"))
                voice(layer, Integer.toString(++voice), measure.getAttribute("len"), events);
            if (voice == 0) voice(measure, "1", measure.getAttribute("len"), events);
            else {
                // Markers and jumps may be siblings of the voice layers.
                for (Element item : children(measure, null))
                    if (item.getTagName().equals("Marker") || item.getTagName().equals("Jump"))
                        Directions.nativeItem(item, Time.ZERO, directions);
            }
            String length = measure.getAttribute("len");
            measureStart = measureStart.plus(length.isEmpty() ? track.openingMeter().duration() : fraction(length));
            double stretch = decimal(measure, "userStretch", decimal(measure, "stretch", 1));
            Bar bar = track.finish(before, staffLines, events, directions, tuplets.finish(events), stretch);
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
            Time cursor = Time.ZERO;
            int graceIndex = 0;
            Element pendingBeam = null;
            Map<Element, List<String>> beams = recording ? Map.of() : LegacyBeams.read(layer);
            for (Element item : children(layer, null)) {
                switch (item.getTagName()) {
                    case "InstrumentChange" -> {
                        if (recording) changes.change(barIndex, cursor, item);
                        else Directions.nativeItem(item, cursor, directions);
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
                        boolean grace = children(item, null).stream().map(Element::getTagName)
                                .anyMatch(n -> n.startsWith("grace") || n.equals("acciaccatura")
                                        || n.equals("appoggiatura"));
                        graceIndex = grace ? graceIndex + 1 : 0;
                        String type = text(item, "durationType");
                        if (type.isEmpty() && item.getTagName().contains("Repeat")) type = "measure";
                        int value = Durations.value(type);
                        int dots = number(item, "dots", 0);
                        if (dots < 0 || dots > 4) throw new SAXException("Invalid dots");
                        Time duration = Durations.length(value, dots);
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
                        if (visible(item)) {
                            int start = directions.size();
                            for (Element mark : children(item, null))
                                if (mark.getTagName().equals("Articulation") || mark.getTagName().equals("Ornament"))
                                    Directions.nativeItem(mark, cursor, directions);
                            Directions.attach(directions, start, events.size());
                        }
                        String voice = has(item, "track")
                                ? Integer.toString(number(item, "track", 0) % 4 + 1) : id;
                        int direction = direction(text(item, "StemDirection"));
                        BeamShape shape = BeamShape.AUTO;
                        if (pendingBeam != null) {
                            if (!pendingBeam.hasAttribute("id") || pendingBeam.getAttribute("id").equals(text(item, "Beam"))) {
                                shape = BeamShape.nativeBeam(pendingBeam);
                                int groupDirection = direction(text(pendingBeam, "StemDirection"));
                                if (groupDirection != 0) direction = groupDirection;
                            }
                            pendingBeam = null;
                        }
                        if (!item.getTagName().equals("Chord")) {
                            Placement placed = notePlacement(item, Placement.DEFAULT, dots);
                            NoteSize size = NoteSize.nativeSize(item, null, cueScale);
                            BeamMode mode = beamMode(item);
                            Style rest = placed == Placement.DEFAULT && size == NoteSize.NORMAL && mode == BeamMode.AUTO
                                    && shape == BeamShape.AUTO ? Style.DEFAULT
                                    : new Style(mode, false, List.of(), null, List.of(), null, null, Notehead.NORMAL,
                                            false, placed, null, null, size, HeadParentheses.NONE, shape);
                            events.add(new Event(cursor, duration, voice, null, 0, "", value, dots,
                                    direction, false, 0, visible(item), beams.getOrDefault(item, List.of()), List.of(), rest));
                        } else {
                            boolean first = true;
                            var marks = marks(item);
                            var tremolo = Tremolo.nativeChord(item);
                            Placement placement = placement(item);
                            var active = instrument(cursor);
                            var drums = active.drums();
                            var parens = HeadParentheses.groups(item);
                            int noteIndex = 0;
                            for (Element note : children(item, "Note")) {
                                if (visible(item) && visible(note)) {
                                    int start = directions.size();
                                    for (Element finger : children(note, "Fingering"))
                                        Directions.nativeItem(finger, cursor, directions);
                                    Directions.attach(directions, start, events.size());
                                }
                                DrumMap.Hit hit = drums == null ? null :
                                        drums.lookup(number(note, "pitch", -1), staffLines == 0 ? 5 : staffLines, value);
                                Pitch p = hit == null ? pitch(note, active.displayed(concert), concert) : new Pitch(hit.step(), 0);
                                if (first && hit != null && direction == 0) direction = hit.stem();
                                var sign = hit == null ? Accidental.nativeNote(note) : Accidental.NONE;
                                var endpoints = spanners.read(first ? item : null, note,
                                        staff * 4 + Integer.parseInt(voice) - 1, barIndex, cursor, graceIndex);
                                events.add(new Event(cursor, duration, voice, p.step, p.alter,
                                        sign, value, dots, direction, grace, graceIndex,
                                        visible(item) && visible(note), beams.getOrDefault(item, List.of()), marks,
                                        style(item, note, first, hit, placement, dots, tremolo, endpoints, lyricFonts,
                                                cueScale, parens.get(noteIndex++), shape)));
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
            if (item.getTagName().equals("Spanner") && item.getAttribute("type").equals("TextLine")) {
                spanners.textLine(item, staff * 4 + Integer.parseInt(voice) - 1, barIndex, cursor, directions,
                        directionStyle.lines());
                return;
            }
            switch (item.getTagName()) {
                case "Harmony", "FretDiagram" -> Harmony.nativeItem(item, cursor, directions, diagramDefaults);
                case "Jump", "Marker", "Breath", "Fermata", "Tempo", "StaffText", "SystemText", "Expression", "RehearsalMark", "Dynamic", "Spanner" ->
                        Directions.nativeItem(item, cursor, directions, directionStyle);
                case "Ottava" -> {
                    ottavas.add(item.getAttribute("id"));
                    Directions.nativeItem(item, cursor, directions, directionStyle);
                }
                case "endSpanner" -> {
                    if (ottavas.remove(item.getAttribute("id")))
                        directions.add(new Direction(cursor, Mark.OCTAVE_END, "stop", false));
                }
                case "Clef" -> {
                    track.showClef(cursor, number(item, "showCourtesyClef", 1) != 0);
                    String sign = interval(cursor).chromatic() != 0 ? text(item, "transposingClefType") : "";
                    Clef clef = clef(sign.isEmpty() ? text(item, "concertClefType") : sign);
                    track.clef(cursor, number(item, "visible", 1) == 0 ? clef.hide() : clef);
                }
                case "KeySig" -> {
                    track.showKey(cursor, number(item, "showCourtesySig", 1) != 0);
                    int key = number(item, "concertKey", number(item, "accidental", 0));
                    // Equal written and concert signatures omit actualKey, even for a transposing part.
                    int written = interval(cursor).chromatic() == 0 ? key : number(item, "actualKey", key);
                    track.key(cursor, KeySignature.nativeScore(written, keyNaturals, item));
                }
            }
        }

    }

    private static Clef clef(String type) throws SAXException {
        return switch (type) {
            case "PERC", "PERC2" -> Clef.of("percussion", 3, 0);
            case "TAB", "TAB4" -> Clef.of("TAB", 5, 0);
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

    private record Pitch(int step, int alter) {}
    private static final int[] NATURAL = {0, 2, 4, 5, 7, 9, 11};
    private static final int[] DEFAULT_TPC = {14, 21, 16, 11, 18, 13, 20, 15, 10, 17, 12, 19};

    /** Native pitches are sounding MIDI. Written spelling uses the inverse instrument interval. */
    private static Pitch pitch(Element note, Interval written, boolean concert) throws SAXException {
        int midi = number(note, "pitch", -1);
        if (midi < 0 || midi > 127) throw new SAXException("Invalid MIDI pitch");
        int tpc = number(note, "tpc", DEFAULT_TPC[midi % 12]);
        int inferred = tpc + written.fifths();
        int spelling = concert ? tpc : number(note, "tpc2", inferred);
        midi -= written.chromatic();
        int degree = Harmony.degree(spelling);
        int alter = Harmony.alteration(spelling);
        int c = midi - alter - NATURAL[degree];
        // A saved written spelling can survive moving an instrument change.
        // Keep that note on its written line, using MIDI only to choose the nearest octave.
        if (c % 12 != 0 && spelling == inferred) throw new SAXException("Inconsistent tonal pitch class");
        return new Pitch(7 * (Math.floorDiv(c + 6, 12) - 1) + degree, alter);
    }

    private static Offset offset(Element parent) {
        // Legacy MSCX stored the same staff-space displacement as pos.
        Element legacy = null;
        for (var node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element child)) continue;
            if (child.getTagName().equals("offset")) return point(child);
            if (child.getTagName().equals("pos")) legacy = child;
        }
        return legacy == null ? Offset.ZERO : point(legacy);
    }

    private static Offset point(Element item) {
        double x = item.hasAttribute("x") ? Double.parseDouble(item.getAttribute("x")) : 0;
        double y = item.hasAttribute("y") ? Double.parseDouble(item.getAttribute("y")) : 0;
        return x == 0 && y == 0 ? Offset.ZERO : new Offset(x, y);
    }

    private static Placement placement(Element chord) {
        Offset group = offset(chord), stem = Offset.ZERO, roll = Offset.ZERO;
        double extension = 0;
        for (var node = chord.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element child)) continue;
            switch (child.getTagName()) {
                case "Stem" -> {
                    stem = offset(child);
                    extension = decimal(child, "userLen", 0);
                }
                case "Arpeggio" -> roll = offset(child);
            }
        }
        if (group == Offset.ZERO && stem == Offset.ZERO && roll == Offset.ZERO && extension == 0)
            return Placement.DEFAULT;
        return new Placement(group, Offset.ZERO, stem, roll, List.of(), HeadSide.AUTO, DotSide.AUTO, extension);
    }

    private static Placement notePlacement(Element note, Placement placement, int dotCount) {
        Offset position = offset(note);
        List<Offset> dots = dotCount == 0 ? List.of()
                : children(note, "NoteDot").stream().limit(dotCount).map(MuseScore::offset).toList();
        HeadSide side = switch (text(note, "mirror")) {
            case "left" -> HeadSide.LEFT;
            case "right" -> HeadSide.RIGHT;
            default -> HeadSide.AUTO;
        };
        DotSide dotSide = dotCount == 0 ? DotSide.AUTO : switch (text(note, "dotPosition")) {
            case "up" -> DotSide.ABOVE;
            case "down" -> DotSide.BELOW;
            default -> DotSide.AUTO;
        };
        return placement.note(position, dots, side, dotSide);
    }

    private static BeamMode beamMode(Element chord) {
        return switch (text(chord, "BeamMode")) {
            case "begin" -> BeamMode.START;
            case "mid" -> BeamMode.JOIN;
            case "no" -> BeamMode.SINGLE;
            case "begin16" -> BeamMode.BREAK_SECONDARY;
            case "begin32" -> BeamMode.BREAK_TERTIARY;
            default -> BeamMode.AUTO;
        };
    }

    private static Style style(Element chord, Element note, boolean first, DrumMap.Hit hit,
                               Placement placement, int dotCount, Tremolo tremolo,
                               List<Endpoint> endpoints, LyricFonts.Native lyricFonts, double cueScale,
                               HeadParentheses group, BeamShape beamShape) throws SAXException {
        placement = notePlacement(note, placement, dotCount);
        Integer line = number(note, "fixed", 0) == 1 ? number(note, "fixedLine", 0) : null;
        placement = placement.withRhythm(number(chord, "noStem", 0) == 1, line);
        BeamMode mode = beamMode(chord);
        Roll roll = null;
        for (Element arpeggio : children(chord, "Arpeggio")) {
            if (visible(arpeggio)) {
                // Native spans count voice tracks inclusively, four tracks per staff.
                int tracks = Math.max(1, number(arpeggio, "span", 1));
                RollStyle shape = switch (text(arpeggio, "subtype")) {
                    case "1" -> RollStyle.UP;
                    case "2" -> RollStyle.DOWN;
                    case "3" -> RollStyle.BRACKET;
                    case "4" -> RollStyle.STRAIGHT_UP;
                    case "5" -> RollStyle.STRAIGHT_DOWN;
                    default -> RollStyle.NORMAL;
                };
                roll = new Roll(-1, 1, 1 + (tracks - 1) / 4, shape);
            }
        }
        int string = number(note, "string", -1), fret = number(note, "fret", -1);
        String name = text(note, "head");
        Notehead head = hit != null && (name.isEmpty() || name.equals("auto") || name.equals("custom")) ? hit.head() : Notehead.parse(name);
        return new Style(mode, has(chord, "acciaccatura"), endpoints,
                string >= 0 && fret >= 0 ? new Fret(string + 1, fret) : null,
                first && visible(chord) && visible(note) ? Lyric.nativeScore(chord, lyricFonts) : List.of(),
                roll, null, head, hit != null, placement, tremolo, Bend.nativeNote(note),
                NoteSize.nativeSize(chord, note, cueScale), HeadParentheses.nativeNote(note, group), beamShape);
    }

    static int direction(String value) {
        return switch (value) {
            case "up" -> 1;
            case "down" -> -1;
            default -> 0;
        };
    }

    private static boolean visible(Element item) {
        return !"0".equals(text(item, "visible"));
    }

    private static List<String> marks(Element chord) {
        List<String> result = new ArrayList<>();
        for (Element item : children(chord, null)) {
            if (item.getTagName().equals("ChordLine") && visible(item)) {
                String mark = ChordLine.nativeMark(item);
                if (mark != null) result.add(mark);
                continue;
            }
            if (!item.getTagName().equals("Articulation") && !item.getTagName().equals("Ornament")) continue;
            if (!visible(item)) continue;
            String type = text(item, "subtype").replace("Above", "").replace("Below", "");
            String mark = switch (type) {
                case "articAccent" -> "accent";
                case "articMarcato" -> "strong-accent";
                case "articTenuto" -> "tenuto";
                case "articStaccato" -> "staccato";
                case "articStaccatissimo" -> "staccatissimo";
                case "prall", "ornamentShortTrill" -> "inverted-mordent";
                case "ornamentMordent", "mordent" -> "mordent";
                case "ornamentTurn", "turn" -> "turn";
                case "ornamentTurnInverted", "reverseturn" -> "inverted-turn";
                case "ornamentTurnSlash" -> "slashed-turn";
                case "ornamentTurnUp" -> "vertical-turn";
                case "ornamentTurnUpS", "ornamentTurnUpInverted" -> "inverted-vertical-turn";
                case "ornamentTremblement" -> "long-inverted-mordent";
                default -> Articulations.nativeMark(type);
            };
            if (mark != null) result.add(Articulations.placed(mark, text(item, "direction")));
        }
        return result;
    }
}
